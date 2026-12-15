package com.karanavi.app.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.karanavi.app.cast.CastQualityPreference
import com.karanavi.app.cast.DlnaDevice
import com.karanavi.app.cast.PlayTargetMode
import com.karanavi.app.data.api.ApiClient
import com.karanavi.app.data.api.BiliPassportClient
import com.karanavi.app.data.api.BiliPlayUrlResolver
import com.karanavi.app.domain.model.ThemeMode
import com.karanavi.app.domain.sync.SyncPipeline
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

/**
 * 全局应用配置单一数据源，替代在多个 ViewModel 中重复监听 SharedPreferences
 */
class UserPreferencesRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _themeMode = MutableStateFlow(loadThemeMode())
    val themeMode = _themeMode.asStateFlow()

    private val _mediaInput = MutableStateFlow(
        prefs.getString(KEY_MEDIA_INPUT, DEFAULT_MEDIA_INPUT) ?: DEFAULT_MEDIA_INPUT
    )
    val mediaInput = _mediaInput.asStateFlow()

    private val _activeFolderId = MutableStateFlow(loadInitialActiveFolderId())
    val activeFolderId = _activeFolderId.asStateFlow()

    private val _aiConfig = MutableStateFlow(loadAiConfig())
    val aiConfig = _aiConfig.asStateFlow()

    private val _biliCookie = MutableStateFlow(prefs.getString(KEY_BILI_COOKIE, "") ?: "")
    val biliCookie = _biliCookie.asStateFlow()

    private val _biliUserSummary = MutableStateFlow(prefs.getString(KEY_BILI_USER_SUMMARY, "") ?: "")
    val biliUserSummary = _biliUserSummary.asStateFlow()

    private val _biliUserMid = MutableStateFlow(prefs.getLong(KEY_BILI_USER_MID, 0L))
    val biliUserMid = _biliUserMid.asStateFlow()

    private val _biliUserName = MutableStateFlow(prefs.getString(KEY_BILI_USER_NAME, "") ?: "")
    val biliUserName = _biliUserName.asStateFlow()

    private val _biliUserAvatar = MutableStateFlow(prefs.getString(KEY_BILI_USER_AVATAR, "") ?: "")
    val biliUserAvatar = _biliUserAvatar.asStateFlow()

    private val _showSongCovers = MutableStateFlow(prefs.getBoolean(KEY_SHOW_SONG_COVERS, true))
    val showSongCovers = _showSongCovers.asStateFlow()

    private val _playTargetMode = MutableStateFlow(loadPlayTargetMode())
    val playTargetMode = _playTargetMode.asStateFlow()

    private val _castQualityPreference = MutableStateFlow(loadCastQualityPreference())
    val castQualityPreference = _castQualityPreference.asStateFlow()

    private val _isCookieExpired = MutableStateFlow(
        prefs.getBoolean(KEY_BILI_COOKIE_EXPIRED, false) && _biliCookie.value.isNotBlank()
    )
    val isCookieExpired = _isCookieExpired.asStateFlow()

    private val _isExpiryBannerDismissed = MutableStateFlow(false)
    val isExpiryBannerDismissed = _isExpiryBannerDismissed.asStateFlow()

    private val lastSilentLoginCheckMs = AtomicLong(0L)

    private val _savedDlnaDevice = MutableStateFlow(loadSavedDlnaDevice())
    val savedDlnaDevice = _savedDlnaDevice.asStateFlow()

    init {
        ApiClient.cookieHeader = _biliCookie.value
    }

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    fun setMediaInput(input: String) {
        val trimmed = input.trim()
        _mediaInput.value = trimmed
        prefs.edit().putString(KEY_MEDIA_INPUT, trimmed).apply()
    }

    fun setActiveFolderId(folderId: Long) {
        _activeFolderId.value = folderId
        val editor = prefs.edit().putLong(KEY_ACTIVE_FOLDER_ID, folderId)
        if (folderId > 0L) {
            val formatted = "ml$folderId"
            _mediaInput.value = formatted
            editor.putString(KEY_MEDIA_INPUT, formatted)
        }
        editor.apply()
    }

    fun updateAiConfig(apiKey: String, baseUrl: String, model: String) {
        val cleaned = AiConfig(
            apiKey = apiKey.trim(),
            baseUrl = baseUrl.trim(),
            model = model.trim()
        )
        _aiConfig.value = cleaned
        prefs.edit()
            .putString(KEY_AI_API_KEY, cleaned.apiKey)
            .putString(KEY_AI_BASE_URL, cleaned.baseUrl)
            .putString(KEY_AI_MODEL, cleaned.model)
            .apply()
    }

    fun setBiliAuth(
        cookie: String,
        userSummary: String,
        mid: Long = 0L,
        userName: String = "",
        avatarUrl: String = ""
    ) {
        val cleanedCookie = cookie.trim()
        val cleanedSummary = userSummary.trim()
        val cleanedName = userName.trim()
        val cleanedAvatar = avatarUrl.trim()
        _biliCookie.value = cleanedCookie
        _biliUserSummary.value = cleanedSummary
        _biliUserMid.value = mid
        _biliUserName.value = cleanedName
        _biliUserAvatar.value = cleanedAvatar
        _isCookieExpired.value = false
        _isExpiryBannerDismissed.value = false
        ApiClient.cookieHeader = cleanedCookie
        BiliPlayUrlResolver.invalidateWbiCache()
        prefs.edit()
            .putString(KEY_BILI_COOKIE, cleanedCookie)
            .putString(KEY_BILI_USER_SUMMARY, cleanedSummary)
            .putLong(KEY_BILI_USER_MID, mid)
            .putString(KEY_BILI_USER_NAME, cleanedName)
            .putString(KEY_BILI_USER_AVATAR, cleanedAvatar)
            .putBoolean(KEY_BILI_COOKIE_EXPIRED, false)
            .apply()
    }

    fun updateBiliProfile(mid: Long, userName: String, avatarUrl: String) {
        val cleanedName = userName.trim()
        val cleanedAvatar = avatarUrl.trim()
        val resolvedSummary = cleanedName.ifBlank { if (mid > 0L) "UID $mid" else _biliUserSummary.value }
        _biliUserMid.value = mid
        _biliUserName.value = cleanedName
        _biliUserAvatar.value = cleanedAvatar
        _biliUserSummary.value = resolvedSummary
        prefs.edit()
            .putLong(KEY_BILI_USER_MID, mid)
            .putString(KEY_BILI_USER_NAME, cleanedName)
            .putString(KEY_BILI_USER_AVATAR, cleanedAvatar)
            .putString(KEY_BILI_USER_SUMMARY, resolvedSummary)
            .apply()
    }

    fun clearBiliAuth() {
        setBiliAuth("", "", 0L, "", "")
    }

    fun setShowSongCovers(enabled: Boolean) {
        _showSongCovers.value = enabled
        prefs.edit().putBoolean(KEY_SHOW_SONG_COVERS, enabled).apply()
    }

    fun setPlayTargetMode(mode: PlayTargetMode) {
        _playTargetMode.value = mode
        prefs.edit().putString(KEY_PLAY_TARGET_MODE, mode.name).apply()
    }

    fun setCastQualityPreference(pref: CastQualityPreference) {
        _castQualityPreference.value = pref
        prefs.edit().putString(KEY_CAST_QUALITY_PREF, pref.name).apply()
    }

    fun markCookieExpired(expired: Boolean) {
        val effective = expired && _biliCookie.value.isNotBlank()
        _isCookieExpired.value = effective
        if (effective) {
            _isExpiryBannerDismissed.value = false
        }
        prefs.edit().putBoolean(KEY_BILI_COOKIE_EXPIRED, effective).apply()
    }

    fun dismissExpiryBanner() {
        _isExpiryBannerDismissed.value = true
    }

    /**
     * 静默检测 B 站登录态：
     * - 未配置 Cookie 时直接重置过期标志；
     * - 网络超时或断开时保持原状态，绝不误判为过期；
     * - 明确收到 isLogin == false 时持久化标记过期，供点歌页横幅与设置页提示重新扫码。
     */
    suspend fun verifyBiliLoginSilently(force: Boolean = false): Boolean {
        val cookie = _biliCookie.value
        if (cookie.isBlank()) {
            markCookieExpired(false)
            return true
        }
        val now = System.currentTimeMillis()
        if (!force && now - lastSilentLoginCheckMs.get() < LOGIN_CHECK_THROTTLE_MS) {
            return !_isCookieExpired.value
        }
        lastSilentLoginCheckMs.set(now)
        ApiClient.cookieHeader = cookie
        val result = BiliPassportClient.verifyAccount(ApiClient.bilibiliApi)
        return result.fold(
            onSuccess = { info ->
                if (info.isLogin) {
                    markCookieExpired(false)
                    updateBiliProfile(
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
            onFailure = { !_isCookieExpired.value }
        )
    }

    fun canModifyRemoteFolder(creatorMid: Long): Boolean = canModifyRemoteFolder(
        folderCreatorMid = creatorMid,
        cookie = _biliCookie.value,
        currentUserMid = _biliUserMid.value,
        isCookieExpired = _isCookieExpired.value
    )

    fun setSavedDlnaDevice(device: DlnaDevice?) {
        _savedDlnaDevice.value = device
        val editor = prefs.edit()
        if (device == null) {
            editor
                .remove(KEY_DLNA_UDN)
                .remove(KEY_DLNA_NAME)
                .remove(KEY_DLNA_LOCATION)
                .remove(KEY_DLNA_CONTROL_URL)
        } else {
            editor
                .putString(KEY_DLNA_UDN, device.udn)
                .putString(KEY_DLNA_NAME, device.friendlyName)
                .putString(KEY_DLNA_LOCATION, device.locationUrl)
                .putString(KEY_DLNA_CONTROL_URL, device.avTransportControlUrl)
        }
        editor.apply()
    }

    fun consumeLegacyMediaIdIfNeeded(): Long? {
        if (prefs.getBoolean(KEY_LEGACY_FOLDER_MIGRATED, false)) return null
        prefs.edit().putBoolean(KEY_LEGACY_FOLDER_MIGRATED, true).apply()
        val legacyInput = prefs.getString(KEY_MEDIA_INPUT, DEFAULT_MEDIA_INPUT).orEmpty()
        return SyncPipeline.parseMediaId(legacyInput)?.takeIf { it > 0L }
    }

    private fun loadInitialActiveFolderId(): Long {
        if (prefs.contains(KEY_ACTIVE_FOLDER_ID)) {
            return prefs.getLong(KEY_ACTIVE_FOLDER_ID, NO_FOLDER_ID)
        }
        val legacyInput = prefs.getString(KEY_MEDIA_INPUT, DEFAULT_MEDIA_INPUT).orEmpty()
        val parsed = SyncPipeline.parseMediaId(legacyInput) ?: NO_FOLDER_ID
        if (parsed > 0L) {
            prefs.edit().putLong(KEY_ACTIVE_FOLDER_ID, parsed).apply()
        }
        return parsed
    }

    private fun loadThemeMode(): ThemeMode {
        val raw = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name
        return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
    }

    private fun loadAiConfig(): AiConfig {
        return AiConfig(
            apiKey = prefs.getString(KEY_AI_API_KEY, "") ?: "",
            baseUrl = prefs.getString(KEY_AI_BASE_URL, DEFAULT_AI_BASE_URL) ?: DEFAULT_AI_BASE_URL,
            model = prefs.getString(KEY_AI_MODEL, DEFAULT_AI_MODEL) ?: DEFAULT_AI_MODEL
        )
    }

    private fun loadPlayTargetMode(): PlayTargetMode {
        val raw = prefs.getString(KEY_PLAY_TARGET_MODE, PlayTargetMode.DLNA_CAST.name)
            ?: PlayTargetMode.DLNA_CAST.name
        return PlayTargetMode.entries.firstOrNull { it.name == raw } ?: PlayTargetMode.DLNA_CAST
    }

    private fun loadCastQualityPreference(): CastQualityPreference {
        val raw = prefs.getString(KEY_CAST_QUALITY_PREF, CastQualityPreference.AUTO.name)
        return CastQualityPreference.fromStoredName(raw)
    }

    private fun loadSavedDlnaDevice(): DlnaDevice? {
        val controlUrl = prefs.getString(KEY_DLNA_CONTROL_URL, "") ?: ""
        if (controlUrl.isBlank()) return null
        return DlnaDevice(
            udn = prefs.getString(KEY_DLNA_UDN, "") ?: controlUrl,
            friendlyName = prefs.getString(KEY_DLNA_NAME, "已保存电视") ?: "已保存电视",
            locationUrl = prefs.getString(KEY_DLNA_LOCATION, controlUrl) ?: controlUrl,
            avTransportControlUrl = controlUrl
        )
    }

    companion object {
        private const val PREFS_NAME = "karanavi_prefs"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_MEDIA_INPUT = "saved_media_input"
        private const val KEY_ACTIVE_FOLDER_ID = "active_folder_id"
        private const val KEY_LEGACY_FOLDER_MIGRATED = "legacy_folder_migrated_v4"
        private const val KEY_AI_API_KEY = "ai_api_key"
        private const val KEY_AI_BASE_URL = "ai_base_url"
        private const val KEY_AI_MODEL = "ai_model"
        private const val KEY_BILI_COOKIE = "bili_cookie"
        private const val KEY_BILI_USER_SUMMARY = "bili_user_summary"
        private const val KEY_BILI_USER_MID = "bili_user_mid"
        private const val KEY_BILI_USER_NAME = "bili_user_name"
        private const val KEY_BILI_USER_AVATAR = "bili_user_avatar"
        private const val KEY_SHOW_SONG_COVERS = "show_song_covers"
        private const val KEY_PLAY_TARGET_MODE = "play_target_mode"
        private const val KEY_CAST_QUALITY_PREF = "cast_quality_pref"
        private const val KEY_BILI_COOKIE_EXPIRED = "bili_cookie_expired"
        private const val LOGIN_CHECK_THROTTLE_MS = 5 * 60 * 1000L
        private const val KEY_DLNA_UDN = "dlna_device_udn"
        private const val KEY_DLNA_NAME = "dlna_device_name"
        private const val KEY_DLNA_LOCATION = "dlna_device_location"
        private const val KEY_DLNA_CONTROL_URL = "dlna_device_control_url"

        const val ALL_FOLDERS_ID = -1L
        const val NO_FOLDER_ID = 0L

        const val DEFAULT_MEDIA_INPUT = ""
        const val DEFAULT_AI_BASE_URL = "https://api.deepseek.com"
        const val DEFAULT_AI_MODEL = "deepseek-chat"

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
