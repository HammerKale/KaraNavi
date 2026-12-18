package com.karanavi.app.data.repository

import com.karanavi.app.data.api.BiliPassportClient
import com.karanavi.app.data.api.BiliPlayUrlResolver
import com.karanavi.app.data.api.BiliSessionStore
import com.karanavi.app.data.api.BilibiliApi
import com.karanavi.app.data.api.model.QrCodeGenerateData
import com.karanavi.app.domain.model.QrPollOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

/**
 * 统一管理 Bilibili 账号授权、扫码登录、Cookie 校验、静默体检与远端写权限判断。
 */
class BiliAuthRepository(
    private val preferencesStore: AppPreferencesStore,
    private val sessionStore: BiliSessionStore,
    private val passportClient: BiliPassportClient,
    private val playUrlResolver: BiliPlayUrlResolver,
    private val bilibiliApiProvider: () -> BilibiliApi
) {
    val biliCookie: StateFlow<String> = preferencesStore.biliCookie
    val biliUserSummary: StateFlow<String> = preferencesStore.biliUserSummary
    val biliUserMid: StateFlow<Long> = preferencesStore.biliUserMid
    val biliUserName: StateFlow<String> = preferencesStore.biliUserName
    val biliUserAvatar: StateFlow<String> = preferencesStore.biliUserAvatar
    val isCookieExpired: StateFlow<Boolean> = preferencesStore.isCookieExpired
    val isExpiryBannerDismissed: StateFlow<Boolean> = preferencesStore.isExpiryBannerDismissed

    private val lastSilentLoginCheckMs = AtomicLong(0L)

    init {
        sessionStore.updateCookie(preferencesStore.biliCookie.value)
    }

    suspend fun generateQrCode(): Result<QrCodeGenerateData> = withContext(Dispatchers.IO) {
        passportClient.generateQrCode()
    }

    suspend fun pollQrCode(qrcodeKey: String): Result<QrPollOutcome> = withContext(Dispatchers.IO) {
        passportClient.pollQrCode(qrcodeKey)
    }

    fun normalizeCookieInput(rawCookie: String): String =
        BiliPassportClient.normalizeCookieInput(rawCookie)

    suspend fun verifyAndApplyCookie(normalizedCookie: String): Result<String> = withContext(Dispatchers.IO) {
        val previousCookie = preferencesStore.biliCookie.value
        sessionStore.updateCookie(normalizedCookie)
        playUrlResolver.invalidateWbiCache()
        val verifyResult = passportClient.verifyAccount(bilibiliApiProvider())
        verifyResult.fold(
            onSuccess = { info ->
                if (!info.isLogin) {
                    sessionStore.updateCookie(previousCookie)
                    playUrlResolver.invalidateWbiCache()
                    Result.failure(IllegalStateException("Cookie无效或已过期，未能识别到已登录的Bilibili账号"))
                } else {
                    val summary = info.formatSummary().ifBlank { "UID ${info.mid}" }
                    preferencesStore.saveBiliAuth(
                        cookie = normalizedCookie,
                        userSummary = summary,
                        mid = info.mid,
                        userName = info.uname,
                        avatarUrl = info.face
                    )
                    sessionStore.updateCookie(normalizedCookie)
                    playUrlResolver.invalidateWbiCache()
                    Result.success(summary)
                }
            },
            onFailure = { err ->
                sessionStore.updateCookie(previousCookie)
                playUrlResolver.invalidateWbiCache()
                Result.failure(IllegalStateException("校验失败：${err.message ?: "网络异常"}"))
            }
        )
    }

    fun clearBiliAuth() {
        preferencesStore.saveBiliAuth("", "", 0L, "", "")
        sessionStore.updateCookie("")
        playUrlResolver.invalidateWbiCache()
    }

    fun markCookieExpired(expired: Boolean) {
        preferencesStore.saveCookieExpired(expired)
    }

    fun dismissExpiryBanner() {
        preferencesStore.dismissExpiryBanner()
    }

    /**
     * 静默检测 B 站登录态：
     * - 未配置 Cookie 时直接重置过期标志；
     * - 网络超时或断开时保持原状态，绝不误判为过期；
     * - 明确收到 isLogin == false 时持久化标记过期，供点歌页横幅与设置页提示重新扫码。
     */
    suspend fun verifyBiliLoginSilently(force: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        val cookie = preferencesStore.biliCookie.value
        if (cookie.isBlank()) {
            markCookieExpired(false)
            return@withContext true
        }
        val now = System.currentTimeMillis()
        if (!force && now - lastSilentLoginCheckMs.get() < LOGIN_CHECK_THROTTLE_MS) {
            return@withContext !preferencesStore.isCookieExpired.value
        }
        lastSilentLoginCheckMs.set(now)
        sessionStore.updateCookie(cookie)
        val result = passportClient.verifyAccount(bilibiliApiProvider())
        result.fold(
            onSuccess = { info ->
                if (info.isLogin) {
                    markCookieExpired(false)
                    preferencesStore.saveBiliProfile(
                        mid = info.mid,
                        userName = info.uname,
                        avatarUrl = info.face
                    )
                    true
                } else {
                    markCookieExpired(true)
                    false
                }
            },
            onFailure = { !preferencesStore.isCookieExpired.value }
        )
    }

    fun canModifyRemoteFolder(creatorMid: Long): Boolean = canModifyRemoteFolder(
        folderCreatorMid = creatorMid,
        cookie = preferencesStore.biliCookie.value,
        currentUserMid = preferencesStore.biliUserMid.value,
        isCookieExpired = preferencesStore.isCookieExpired.value
    )

    companion object {
        private const val LOGIN_CHECK_THROTTLE_MS = 5 * 60 * 1000L

        /**
         * 判断当前账号是否有权写入目标 B 站收藏夹：
         * 必须同时满足已登录未过期、Cookie 含有效 bili_jct、且收藏夹创建者为当前登录账号本人。
         */
        fun canModifyRemoteFolder(
            folderCreatorMid: Long,
            cookie: String,
            currentUserMid: Long,
            isCookieExpired: Boolean
        ): Boolean {
            if (isCookieExpired) return false
            if (currentUserMid <= 0L || folderCreatorMid != currentUserMid) return false
            return !BiliPassportClient.extractCsrfToken(cookie).isNullOrBlank()
        }
    }
}
