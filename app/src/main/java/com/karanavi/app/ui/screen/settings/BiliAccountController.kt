package com.karanavi.app.ui.screen.settings

import com.karanavi.app.domain.model.QrPollOutcome
import com.karanavi.app.domain.model.UserErrorFormatter
import com.karanavi.app.data.repository.BiliAuthRepository
import com.karanavi.app.ui.components.QrLoginUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 封装设置页 Bilibili 账号扫码登录、Cookie 校验与退出状态机。
 */
class BiliAccountController(
    private val authRepository: BiliAuthRepository,
    private val onAuthChanged: () -> Unit,
    private val scope: CoroutineScope
) {
    val biliCookie: StateFlow<String> = authRepository.biliCookie
    val biliUserSummary: StateFlow<String> = authRepository.biliUserSummary
    val biliUserMid: StateFlow<Long> = authRepository.biliUserMid
    val biliUserName: StateFlow<String> = authRepository.biliUserName
    val biliUserAvatar: StateFlow<String> = authRepository.biliUserAvatar
    val isCookieExpired: StateFlow<Boolean> = authRepository.isCookieExpired

    private val _qrLoginState = MutableStateFlow(QrLoginUiState())
    val qrLoginState: StateFlow<QrLoginUiState> = _qrLoginState.asStateFlow()

    private val _isVerifyingCookie = MutableStateFlow(false)
    val isVerifyingCookie: StateFlow<Boolean> = _isVerifyingCookie.asStateFlow()

    private val _cookieVerifyError = MutableStateFlow<String?>(null)
    val cookieVerifyError: StateFlow<String?> = _cookieVerifyError.asStateFlow()

    private val _accountFeedback = MutableStateFlow<TestFeedback?>(null)
    val accountFeedback: StateFlow<TestFeedback?> = _accountFeedback.asStateFlow()

    private var qrPollJob: Job? = null

    fun clearFeedback() {
        _accountFeedback.value = null
    }

    fun verifyCurrentLoginSilently() {
        scope.launch {
            authRepository.verifyBiliLoginSilently(force = true)
        }
    }

    fun startQrLogin(onLoginSuccess: (String) -> Unit = {}) {
        qrPollJob?.cancel()
        qrPollJob = scope.launch {
            _qrLoginState.value = QrLoginUiState(
                isGenerating = true,
                statusText = "正在生成Bilibili授权二维码..."
            )
            val qrResult = authRepository.generateQrCode()
            val qrData = qrResult.getOrElse { err ->
                _qrLoginState.value = QrLoginUiState(
                    errorText = "生成二维码失败：${UserErrorFormatter.format(err, "网络异常，请稍后重试")}"
                )
                return@launch
            }

            _qrLoginState.value = QrLoginUiState(
                qrUrl = qrData.url,
                qrcodeKey = qrData.qrcodeKey,
                statusText = "等待扫码或点击下方唤起Bilibili客户端确认..."
            )

            var consecutiveFailures = 0
            while (isActive) {
                delay(2_000L)
                val pollResult = authRepository.pollQrCode(qrData.qrcodeKey)
                val outcome = pollResult.getOrNull()
                if (outcome == null) {
                    consecutiveFailures++
                    if (consecutiveFailures >= MAX_CONSECUTIVE_POLL_FAILURES) {
                        val errMsg = pollResult.exceptionOrNull()?.let {
                            UserErrorFormatter.format(it, "网络连接不稳定")
                        } ?: "网络连接不稳定"
                        _qrLoginState.value = _qrLoginState.value.copy(
                            errorText = "轮询扫码状态失败（$errMsg），请检查网络后刷新重试"
                        )
                        break
                    }
                    continue
                }
                consecutiveFailures = 0
                when (outcome) {
                    QrPollOutcome.WaitingScan -> {
                        _qrLoginState.value = _qrLoginState.value.copy(
                            statusText = "等待扫码或点击下方唤起Bilibili客户端确认...",
                            isExpired = false,
                            errorText = null
                        )
                    }
                    QrPollOutcome.WaitingConfirm -> {
                        _qrLoginState.value = _qrLoginState.value.copy(
                            statusText = "已扫码！请在Bilibili客户端点击确认登录...",
                            isExpired = false,
                            errorText = null
                        )
                    }
                    QrPollOutcome.Expired -> {
                        _qrLoginState.value = _qrLoginState.value.copy(
                            isExpired = true,
                            statusText = "二维码已过期，请点击刷新"
                        )
                        break
                    }
                    is QrPollOutcome.Failed -> {
                        _qrLoginState.value = _qrLoginState.value.copy(
                            errorText = UserErrorFormatter.formatMessage(outcome.message, "扫码授权失败，请重试")
                        )
                        break
                    }
                    is QrPollOutcome.Success -> {
                        _qrLoginState.value = _qrLoginState.value.copy(
                            statusText = "正在校验登录态..."
                        )
                        authRepository.verifyAndApplyCookie(outcome.cookieHeader).fold(
                            onSuccess = { summary ->
                                onAuthChanged()
                                _qrLoginState.value = QrLoginUiState()
                                _accountFeedback.value = TestFeedback(
                                    isSuccess = true,
                                    message = "扫码登录成功：$summary"
                                )
                                onLoginSuccess(summary)
                            },
                            onFailure = { err ->
                                _qrLoginState.value = _qrLoginState.value.copy(
                                    errorText = UserErrorFormatter.format(err, "扫码成功但校验登录态失败")
                                )
                            }
                        )
                        break
                    }
                }
            }
        }
    }

    fun cancelQrLogin() {
        qrPollJob?.cancel()
        qrPollJob = null
        _qrLoginState.value = QrLoginUiState()
    }

    fun clearCookieVerifyError() {
        _cookieVerifyError.value = null
    }

    fun verifyAndSaveCookie(rawCookie: String, onSuccess: (String) -> Unit = {}) {
        val normalized = authRepository.normalizeCookieInput(rawCookie)
        if (normalized.isBlank() || !normalized.contains("SESSDATA=", ignoreCase = true)) {
            _cookieVerifyError.value = "未识别到有效的SESSDATA字段，请粘贴完整Cookie或SESSDATA值"
            return
        }
        scope.launch {
            _isVerifyingCookie.value = true
            _cookieVerifyError.value = null
            try {
                val result = authRepository.verifyAndApplyCookie(normalized)
                result.fold(
                    onSuccess = { summary ->
                        onAuthChanged()
                        _accountFeedback.value = TestFeedback(
                            isSuccess = true,
                            message = "Cookie验证通过：$summary"
                        )
                        onSuccess(summary)
                    },
                    onFailure = { err ->
                        _cookieVerifyError.value = UserErrorFormatter.format(err, "Cookie验证失败，请检查是否有效或过期")
                    }
                )
            } finally {
                _isVerifyingCookie.value = false
            }
        }
    }

    fun logout() {
        authRepository.clearBiliAuth()
        onAuthChanged()
        _accountFeedback.value = TestFeedback(
            isSuccess = true,
            isWarning = true,
            message = "已退出Bilibili登录"
        )
    }

    fun clear() {
        qrPollJob?.cancel()
    }

    companion object {
        private const val MAX_CONSECUTIVE_POLL_FAILURES = 5
    }
}
