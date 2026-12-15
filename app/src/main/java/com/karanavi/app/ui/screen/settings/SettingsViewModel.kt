package com.karanavi.app.ui.screen.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.karanavi.app.cast.CastQualityPreference
import com.karanavi.app.cast.DlnaDevice
import com.karanavi.app.cast.PlayTargetMode
import com.karanavi.app.data.api.ApiClient
import com.karanavi.app.data.api.BiliPassportClient
import com.karanavi.app.data.api.BiliPlayUrlResolver
import com.karanavi.app.data.api.QrPollOutcome
import com.karanavi.app.data.api.ai.AiBatchCleaner
import com.karanavi.app.data.api.ai.OpenAiCompatibleClient
import com.karanavi.app.data.api.model.FavFolderInfo
import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.data.repository.AiConfig
import com.karanavi.app.data.repository.KaraNaviBackupBundle
import com.karanavi.app.data.repository.FavoriteRepository
import com.karanavi.app.data.repository.ManualLlmPromptSummary
import com.karanavi.app.data.repository.NamedBackupFile
import com.karanavi.app.data.repository.UserPreferencesRepository
import com.karanavi.app.domain.model.ThemeMode
import com.karanavi.app.domain.sync.LibraryExportBundle
import com.karanavi.app.ui.common.AccountFoldersUiState
import com.karanavi.app.ui.common.FolderActionDelegate
import com.karanavi.app.ui.common.FolderPreviewUiState
import com.karanavi.app.ui.components.QrLoginUiState
import com.karanavi.app.ui.screen.home.SyncRequestParams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import androidx.compose.runtime.Immutable
import com.karanavi.app.data.db.model.SongItem

@Immutable
data class AiPreset(
    val name: String,
    val baseUrl: String,
    val defaultModel: String
)

@Immutable
data class TestFeedback(
    val isSuccess: Boolean,
    val isWarning: Boolean = false,
    val message: String
)

class SettingsViewModel(
    private val repository: FavoriteRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    val folderDelegate = FolderActionDelegate(repository, preferencesRepository, viewModelScope)
    val folders: StateFlow<List<FolderWithStats>> = folderDelegate.folders
    val activeFolderId: StateFlow<Long> = folderDelegate.activeFolderId
    val folderPreviewState: StateFlow<FolderPreviewUiState> = folderDelegate.previewState
    val accountFoldersState: StateFlow<AccountFoldersUiState> = folderDelegate.accountFoldersState
    val isBiliLoggedIn: StateFlow<Boolean> = folderDelegate.isBiliLoggedIn

    val themeMode: StateFlow<ThemeMode> = preferencesRepository.themeMode
    val showSongCovers: StateFlow<Boolean> = preferencesRepository.showSongCovers
    val aiConfig: StateFlow<AiConfig> = preferencesRepository.aiConfig
    val biliCookie: StateFlow<String> = preferencesRepository.biliCookie
    val biliUserSummary: StateFlow<String> = preferencesRepository.biliUserSummary
    val biliUserMid: StateFlow<Long> = preferencesRepository.biliUserMid
    val biliUserName: StateFlow<String> = preferencesRepository.biliUserName
    val biliUserAvatar: StateFlow<String> = preferencesRepository.biliUserAvatar
    val playTargetMode: StateFlow<PlayTargetMode> = preferencesRepository.playTargetMode
    val castQualityPreference: StateFlow<CastQualityPreference> = preferencesRepository.castQualityPreference
    val savedDlnaDevice: StateFlow<DlnaDevice?> = preferencesRepository.savedDlnaDevice
    val isCookieExpired: StateFlow<Boolean> = preferencesRepository.isCookieExpired

    private val _qrLoginState = MutableStateFlow(QrLoginUiState())
    val qrLoginState = _qrLoginState.asStateFlow()

    private val _isVerifyingCookie = MutableStateFlow(false)
    val isVerifyingCookie = _isVerifyingCookie.asStateFlow()

    private val _cookieVerifyError = MutableStateFlow<String?>(null)
    val cookieVerifyError = _cookieVerifyError.asStateFlow()

    private val _accountFeedback = MutableStateFlow<TestFeedback?>(null)
    val accountFeedback = _accountFeedback.asStateFlow()

    private var qrPollJob: Job? = null

    private val _testFeedback = MutableStateFlow<TestFeedback?>(null)
    val testFeedback = _testFeedback.asStateFlow()

    private val _isTesting = MutableStateFlow(false)
    val isTesting = _isTesting.asStateFlow()

    private val _availableModels = MutableStateFlow<List<String>>(emptyList())
    val availableModels = _availableModels.asStateFlow()

    private val _isFetchingModels = MutableStateFlow(false)
    val isFetchingModels = _isFetchingModels.asStateFlow()

    private val _isRecleaning = MutableStateFlow(false)
    val isRecleaning = _isRecleaning.asStateFlow()

    private val _recleanStatusText = MutableStateFlow("")
    val recleanStatusText = _recleanStatusText.asStateFlow()

    private val _importFeedback = MutableStateFlow<TestFeedback?>(null)
    val importFeedback = _importFeedback.asStateFlow()

    private val _isImporting = MutableStateFlow(false)
    val isImporting = _isImporting.asStateFlow()

    private val _isExportingBackup = MutableStateFlow(false)
    val isExportingBackup = _isExportingBackup.asStateFlow()

    private val _promptSummary = MutableStateFlow<ManualLlmPromptSummary?>(null)
    val promptSummary = _promptSummary.asStateFlow()

    private val _isPreparingPrompts = MutableStateFlow(false)
    val isPreparingPrompts = _isPreparingPrompts.asStateFlow()

    private val _manualAiFeedback = MutableStateFlow<TestFeedback?>(null)
    val manualAiFeedback = _manualAiFeedback.asStateFlow()

    private val _isApplyingManualAi = MutableStateFlow(false)
    val isApplyingManualAi = _isApplyingManualAi.asStateFlow()

    private val _trashFolderTarget = MutableStateFlow<FolderWithStats?>(null)
    val trashFolderTarget = _trashFolderTarget.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val trashSongsForTarget: StateFlow<List<SongItem>> = _trashFolderTarget
        .flatMapLatest { folder ->
            if (folder == null) flowOf(emptyList()) else repository.getTrashSongsForFolder(folder.mediaId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun openFolderTrash(folder: FolderWithStats) {
        _trashFolderTarget.value = folder
    }

    fun closeFolderTrash() {
        _trashFolderTarget.value = null
    }

    fun restoreTrashSong(songId: Long, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.restoreTrashSong(songId)
            onDone()
        }
    }

    fun restoreAllTrashSongs(mediaId: Long, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.restoreAllTrashSongs(mediaId)
            onDone()
        }
    }

    fun allowResyncTrashSong(songId: Long, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.allowResyncTrashSong(songId)
            onDone()
        }
    }

    fun allowResyncAllTrashSongs(mediaId: Long, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.allowResyncAllTrashSongs(mediaId)
            onDone()
        }
    }

    private val importJson = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    val presets = listOf(
        AiPreset("DeepSeek", "https://api.deepseek.com", "deepseek-chat"),
        AiPreset("Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-2.5-flash"),
        AiPreset("Kimi", "https://api.moonshot.cn/v1", "moonshot-v1-8k"),
        AiPreset("通义千问", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus"),
        AiPreset("智谱GLM", "https://open.bigmodel.cn/api/paas/v4", "glm-4-flash"),
        AiPreset("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini"),
        AiPreset("自定义", "", "")
    )

    fun selectFolder(folderId: Long) = folderDelegate.selectFolder(folderId)
    fun fetchFolderPreview(input: String) = folderDelegate.fetchPreview(input)
    fun resetFolderPreview() = folderDelegate.resetPreview()
    fun loadAccountFolders(forceRefresh: Boolean = false) = folderDelegate.loadAccountFolders(forceRefresh)
    fun deleteFolder(mediaId: Long, deletePlaylistsAndHistory: Boolean = false) =
        folderDelegate.deleteFolder(mediaId, deletePlaylistsAndHistory)

    fun confirmAddFolder(info: FavFolderInfo, onAdded: (SyncRequestParams) -> Unit) {
        folderDelegate.confirmAddFolder(info) { addedId ->
            onAdded(SyncRequestParams(mediaId = addedId, aiConfig = aiConfig.value))
        }
    }

    fun confirmAddFolders(infos: List<FavFolderInfo>, onAdded: (List<Long>, AiConfig) -> Unit) {
        folderDelegate.confirmAddFolders(infos) { addedIds ->
            onAdded(addedIds, aiConfig.value)
        }
    }

    fun clearFolderCache(mediaId: Long, onDone: () -> Unit) {
        viewModelScope.launch {
            repository.clearFolderCache(mediaId)
            onDone()
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        preferencesRepository.setThemeMode(mode)
    }

    fun setShowSongCovers(enabled: Boolean) {
        preferencesRepository.setShowSongCovers(enabled)
    }

    fun verifyCurrentLoginSilently() {
        viewModelScope.launch {
            preferencesRepository.verifyBiliLoginSilently(force = true)
        }
    }

    fun setPlayTargetMode(mode: PlayTargetMode) {
        preferencesRepository.setPlayTargetMode(mode)
    }

    fun setCastQualityPreference(pref: CastQualityPreference) {
        preferencesRepository.setCastQualityPreference(pref)
    }

    fun startQrLogin(onLoginSuccess: (String) -> Unit = {}) {
        qrPollJob?.cancel()
        qrPollJob = viewModelScope.launch {
            _qrLoginState.value = QrLoginUiState(
                isGenerating = true,
                statusText = "正在生成Bilibili授权二维码..."
            )
            val qrResult = withContext(Dispatchers.IO) { BiliPassportClient.generateQrCode() }
            val qrData = qrResult.getOrElse { err ->
                _qrLoginState.value = QrLoginUiState(
                    errorText = "生成二维码失败：${err.message ?: "网络异常"}"
                )
                return@launch
            }

            _qrLoginState.value = QrLoginUiState(
                qrUrl = qrData.url,
                qrcodeKey = qrData.qrcodeKey,
                statusText = "等待扫码或点击下方唤起Bilibili客户端确认..."
            )

            while (isActive) {
                delay(2_000L)
                val pollResult = withContext(Dispatchers.IO) {
                    BiliPassportClient.pollQrCode(qrData.qrcodeKey)
                }
                val outcome = pollResult.getOrNull() ?: continue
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
                            errorText = outcome.message
                        )
                        break
                    }
                    is QrPollOutcome.Success -> {
                        _qrLoginState.value = _qrLoginState.value.copy(
                            statusText = "正在校验登录态..."
                        )
                        verifyAndApplyCookie(outcome.cookieHeader).fold(
                            onSuccess = { summary ->
                                _qrLoginState.value = QrLoginUiState()
                                _accountFeedback.value = TestFeedback(
                                    isSuccess = true,
                                    message = "扫码登录成功：$summary"
                                )
                                onLoginSuccess(summary)
                            },
                            onFailure = { err ->
                                _qrLoginState.value = _qrLoginState.value.copy(
                                    errorText = err.message ?: "扫码成功但校验登录态失败"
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
        val normalized = BiliPassportClient.normalizeCookieInput(rawCookie)
        if (normalized.isBlank() || !normalized.contains("SESSDATA=", ignoreCase = true)) {
            _cookieVerifyError.value = "未识别到有效的SESSDATA字段，请粘贴完整Cookie或SESSDATA值"
            return
        }
        viewModelScope.launch {
            _isVerifyingCookie.value = true
            _cookieVerifyError.value = null
            val result = verifyAndApplyCookie(normalized)
            _isVerifyingCookie.value = false
            result.fold(
                onSuccess = { summary ->
                    _accountFeedback.value = TestFeedback(
                        isSuccess = true,
                        message = "Cookie验证通过：$summary"
                    )
                    onSuccess(summary)
                },
                onFailure = { err ->
                    _cookieVerifyError.value = err.message ?: "Cookie验证失败，请检查是否有效或过期"
                }
            )
        }
    }

    fun logoutBiliAccount() {
        preferencesRepository.clearBiliAuth()
        folderDelegate.resetAccountFoldersState()
        BiliPlayUrlResolver.invalidateWbiCache()
        _accountFeedback.value = TestFeedback(
            isSuccess = true,
            isWarning = true,
            message = "已退出Bilibili登录"
        )
    }

    private suspend fun verifyAndApplyCookie(normalizedCookie: String): Result<String> {
        val previousCookie = preferencesRepository.biliCookie.value
        ApiClient.cookieHeader = normalizedCookie
        BiliPlayUrlResolver.invalidateWbiCache()
        val verifyResult = BiliPassportClient.verifyAccount(ApiClient.bilibiliApi)
        return verifyResult.fold(
            onSuccess = { info ->
                if (!info.isLogin) {
                    ApiClient.cookieHeader = previousCookie
                    BiliPlayUrlResolver.invalidateWbiCache()
                    Result.failure(IllegalStateException("Cookie无效或已过期，未能识别到已登录的Bilibili账号"))
                } else {
                    val summary = info.formatSummary().ifBlank { "UID ${info.mid}" }
                    preferencesRepository.setBiliAuth(
                        cookie = normalizedCookie,
                        userSummary = summary,
                        mid = info.mid,
                        userName = info.uname,
                        avatarUrl = info.face
                    )
                    folderDelegate.resetAccountFoldersState()
                    BiliPlayUrlResolver.invalidateWbiCache()
                    Result.success(summary)
                }
            },
            onFailure = { err ->
                ApiClient.cookieHeader = previousCookie
                BiliPlayUrlResolver.invalidateWbiCache()
                Result.failure(IllegalStateException("校验失败：${err.message ?: "网络异常"}"))
            }
        )
    }

    override fun onCleared() {
        super.onCleared()
        qrPollJob?.cancel()
    }

    fun saveAiConfig(apiKey: String, baseUrl: String, model: String) {
        preferencesRepository.updateAiConfig(apiKey, baseUrl, model)
    }

    fun testConnection(apiKey: String, baseUrl: String, model: String) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isBlank()) {
            _testFeedback.value = TestFeedback(isSuccess = false, message = "请先填写API Key")
            return
        }
        saveAiConfig(trimmedKey, baseUrl, model)

        viewModelScope.launch {
            _isTesting.value = true
            _testFeedback.value = null
            val result = withContext(Dispatchers.IO) {
                OpenAiCompatibleClient.testConnection(
                    baseUrl = baseUrl.trim(),
                    apiKey = trimmedKey,
                    model = model.trim()
                )
            }
            _isTesting.value = false
            result.fold(
                onSuccess = { latency ->
                    _testFeedback.value = TestFeedback(
                        isSuccess = true,
                        message = "连通成功，延迟 ${latency}ms（模型: ${model.trim()}）"
                    )
                },
                onFailure = { error ->
                    _testFeedback.value = TestFeedback(
                        isSuccess = false,
                        message = "连通失败: ${error.message}"
                    )
                }
            )
        }
    }

    fun fetchModels(apiKey: String, baseUrl: String, model: String, onComplete: () -> Unit = {}) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isBlank()) {
            _testFeedback.value = TestFeedback(isSuccess = false, message = "请先填写API Key")
            return
        }
        saveAiConfig(trimmedKey, baseUrl, model)

        viewModelScope.launch {
            _isFetchingModels.value = true
            _testFeedback.value = null
            val result = withContext(Dispatchers.IO) {
                OpenAiCompatibleClient.fetchAvailableModels(
                    baseUrl = baseUrl.trim(),
                    apiKey = trimmedKey
                )
            }
            _isFetchingModels.value = false
            result.fold(
                onSuccess = { models ->
                    _availableModels.value = models
                    if (models.isNotEmpty()) {
                        _testFeedback.value = TestFeedback(
                            isSuccess = true,
                            message = "获取到 ${models.size} 个可用模型"
                        )
                        onComplete()
                    } else {
                        _testFeedback.value = TestFeedback(
                            isSuccess = false,
                            isWarning = true,
                            message = "服务商未返回模型列表，请手动输入模型名称"
                        )
                    }
                },
                onFailure = { error ->
                    _testFeedback.value = TestFeedback(
                        isSuccess = false,
                        message = "获取模型失败: ${error.message}"
                    )
                }
            )
        }
    }

    fun recleanLocalLibrary(apiKey: String, baseUrl: String, model: String) {
        if (_isRecleaning.value) return
        val trimmedKey = apiKey.trim()
        val trimmedBaseUrl = baseUrl.trim()
        val trimmedModel = model.trim()
        saveAiConfig(trimmedKey, trimmedBaseUrl, trimmedModel)

        viewModelScope.launch {
            _isRecleaning.value = true
            _recleanStatusText.value = "正在准备清洗..."
            _testFeedback.value = null
            val targetMediaId = preferencesRepository.activeFolderId.value.takeIf { it > 0L }
            val result = repository.recleanLocalLibrary(
                targetMediaId = targetMediaId,
                aiConfig = AiConfig(
                    apiKey = trimmedKey,
                    baseUrl = trimmedBaseUrl,
                    model = trimmedModel
                ),
                onProgress = { _, _, msg ->
                    _recleanStatusText.value = msg
                }
            )
            _isRecleaning.value = false
            _recleanStatusText.value = ""

            result.fold(
                onSuccess = { res ->
                    if (res.updatedCount == 0) {
                        _testFeedback.value = TestFeedback(
                            isSuccess = true,
                            isWarning = true,
                            message = if (res.skippedManualCount > 0) {
                                "没有需要重新清洗的曲目（已跳过 ${res.skippedManualCount} 首手动编辑条目）"
                            } else {
                                "当前范围内暂无已同步的本地曲目"
                            }
                        )
                    } else {
                        val extras = buildList {
                            if (res.aiSuccessCount > 0) add("AI精洗 ${res.aiSuccessCount} 首")
                            if (res.catalogDirectHitCount > 0) add("曲库直出 ${res.catalogDirectHitCount} 首")
                            if (res.skippedManualCount > 0) add("跳过手动编辑 ${res.skippedManualCount} 首")
                        }
                        val extraText = if (extras.isNotEmpty()) "（${extras.joinToString("，")}）" else ""
                        _testFeedback.value = when {
                            res.aiCalledCount > 0 && res.aiSuccessCount == 0 -> TestFeedback(
                                isSuccess = true,
                                isWarning = true,
                                message = "已按本地规则重新清洗 ${res.updatedCount} 首（AI调用失败：${res.lastAiError ?: "未返回有效结果"}）$extraText"
                            )
                            res.aiCalledCount > 0 && res.lastAiError != null -> TestFeedback(
                                isSuccess = true,
                                isWarning = true,
                                message = "重新清洗完成：共更新 ${res.updatedCount} 首$extraText，部分批次异常：${res.lastAiError}"
                            )
                            else -> TestFeedback(
                                isSuccess = true,
                                message = "重新清洗完成：共更新 ${res.updatedCount} 首$extraText"
                            )
                        }
                    }
                },
                onFailure = { err ->
                    _testFeedback.value = TestFeedback(
                        isSuccess = false,
                        message = "重新清洗失败：${err.message ?: "请稍后重试"}"
                    )
                }
            )
        }
    }

    fun clearDatabase(onDone: () -> Unit) {
        viewModelScope.launch {
            repository.clearDatabase()
            preferencesRepository.setActiveFolderId(UserPreferencesRepository.NO_FOLDER_ID)
            preferencesRepository.setMediaInput("")
            onDone()
        }
    }

    fun setBackupFeedback(feedback: TestFeedback) {
        _importFeedback.value = feedback
    }

    suspend fun buildMergedBackupFile(
        selectedMediaIds: List<Long>,
        includePlaylistsAndHistory: Boolean
    ): Result<NamedBackupFile> = withContext(Dispatchers.IO) {
        _isExportingBackup.value = true
        try {
            val bundle = repository.exportBackupBundle(
                selectedMediaIds = selectedMediaIds,
                includePlaylistsAndHistory = includePlaylistsAndHistory
            )
            if (bundle.folders.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("所选收藏夹暂无可导出数据"))
            }
            val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.US).format(java.util.Date())
            val fileName = if (bundle.folders.size == 1) {
                val f = bundle.folders.first()
                "karanavi_${sanitizeFileName(f.title)}_ml${f.mediaId}_$stamp.json"
            } else {
                "karanavi_backup_${bundle.folders.size}folders_$stamp.json"
            }
            val jsonText = importJson.encodeToString(KaraNaviBackupBundle.serializer(), bundle)
            val totalSongs = bundle.folders.sumOf { it.songs.size }
            Result.success(
                NamedBackupFile(
                    fileName = fileName,
                    jsonContent = jsonText,
                    folderCount = bundle.folders.size,
                    songCount = totalSongs
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            _isExportingBackup.value = false
        }
    }

    suspend fun buildSplitBackupFiles(
        selectedMediaIds: List<Long>,
        includePlaylistsAndHistory: Boolean
    ): Result<List<NamedBackupFile>> = withContext(Dispatchers.IO) {
        _isExportingBackup.value = true
        try {
            val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.US).format(java.util.Date())
            val files = mutableListOf<NamedBackupFile>()
            for (mediaId in selectedMediaIds.distinct()) {
                val bundle = repository.exportBackupBundle(
                    selectedMediaIds = listOf(mediaId),
                    includePlaylistsAndHistory = includePlaylistsAndHistory
                )
                val folder = bundle.folders.firstOrNull() ?: continue
                val fileName = "karanavi_${sanitizeFileName(folder.title)}_ml${folder.mediaId}_$stamp.json"
                val jsonText = importJson.encodeToString(KaraNaviBackupBundle.serializer(), bundle)
                files.add(
                    NamedBackupFile(
                        fileName = fileName,
                        jsonContent = jsonText,
                        folderCount = 1,
                        songCount = folder.songs.size
                    )
                )
            }
            if (files.isEmpty()) {
                Result.failure(IllegalStateException("所选收藏夹暂无可导出数据"))
            } else {
                Result.success(files)
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            _isExportingBackup.value = false
        }
    }

    fun importBackupFiles(jsonTexts: List<String>) {
        if (jsonTexts.isEmpty()) return
        importBackupStreams(fileCount = jsonTexts.size) { index -> jsonTexts[index] }
    }

    /**
     * 逐文件流式读取并导入备份，避免多选大文件时一次性将全部 JSON 文本常驻堆内存。
     */
    fun importBackupStreams(fileCount: Int, readJsonTextAt: suspend (Int) -> String) {
        if (_isImporting.value || fileCount <= 0) return
        viewModelScope.launch {
            _isImporting.value = true
            _importFeedback.value = null
            try {
                var totalFolders = 0
                var totalSongs = 0
                var totalPlaylists = 0
                var totalHistory = 0
                var appliedAiCount = 0
                var firstMediaId: Long? = null
                var unrecognizedFiles = 0

                for (index in 0 until fileCount) {
                    val jsonText = withContext(Dispatchers.IO) { readJsonTextAt(index) }
                    val v2Bundle = withContext(Dispatchers.Default) {
                        runCatching {
                            importJson.decodeFromString(KaraNaviBackupBundle.serializer(), jsonText)
                        }.getOrNull()
                    }
                    if (v2Bundle != null && v2Bundle.folders.isNotEmpty()) {
                        val summary = repository.restoreBackupBundle(v2Bundle)
                        totalFolders += summary.folderCount
                        totalSongs += summary.songCount
                        totalPlaylists += summary.playlistCount
                        totalHistory += summary.historyCount
                        if (firstMediaId == null) firstMediaId = summary.firstMediaId
                        continue
                    }

                    // 兼容旧版导出格式（LibraryExportBundle）
                    val legacyBundle = withContext(Dispatchers.Default) {
                        runCatching {
                            importJson.decodeFromString(LibraryExportBundle.serializer(), jsonText)
                        }.getOrNull()
                    }
                    if (legacyBundle != null && (legacyBundle.videos.isNotEmpty() || legacyBundle.songs.isNotEmpty())) {
                        val result = repository.importExportBundle(legacyBundle, clearBeforeImport = false)
                        totalFolders += 1
                        totalSongs += result.totalSongs
                        if (firstMediaId == null && legacyBundle.mediaId > 0L) firstMediaId = legacyBundle.mediaId
                        continue
                    }

                    // 兼容对话式 LLM 清洗结果 JSON
                    val cleanedItems = withContext(Dispatchers.Default) {
                        AiBatchCleaner.parseAiJsonSafely(jsonText)
                    }
                    if (cleanedItems.isNotEmpty()) {
                        val result = repository.applyAiCleanedSongs(cleanedItems)
                        appliedAiCount += result.appliedCount
                        continue
                    }

                    unrecognizedFiles++
                }

                if (firstMediaId != null && preferencesRepository.activeFolderId.value <= 0L) {
                    preferencesRepository.setActiveFolderId(firstMediaId)
                }

                _importFeedback.value = when {
                    totalFolders > 0 -> {
                        val extras = buildList {
                            if (totalPlaylists > 0) add("歌单 $totalPlaylists 个")
                            if (totalHistory > 0) add("历史 $totalHistory 条")
                            if (unrecognizedFiles > 0) add("跳过无效文件 $unrecognizedFiles 个")
                        }
                        val extraStr = if (extras.isNotEmpty()) "（${extras.joinToString("，")}）" else ""
                        TestFeedback(
                            isSuccess = true,
                            message = "恢复完成：共导入 $totalFolders 个收藏夹、$totalSongs 首曲目$extraStr"
                        )
                    }
                    appliedAiCount > 0 -> TestFeedback(
                        isSuccess = true,
                        message = "已应用 $appliedAiCount 首AI清洗结果"
                    )
                    else -> TestFeedback(
                        isSuccess = false,
                        isWarning = true,
                        message = "未识别到有效的 KaraNavi 备份文件（请确认选择了导出的 .json 备份）"
                    )
                }
            } catch (e: Exception) {
                _importFeedback.value = TestFeedback(
                    isSuccess = false,
                    message = "恢复失败：${e.message ?: "文件内容格式无效"}"
                )
            } finally {
                _isImporting.value = false
            }
        }
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw.trim()
            .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
            .trim('_')
        return cleaned.take(28).ifBlank { "folder" }
    }

    fun loadManualLlmPrompts(
        includeCatalogDirectHits: Boolean = false,
        batchSize: Int = 200
    ) {
        if (_isPreparingPrompts.value) return
        viewModelScope.launch {
            _isPreparingPrompts.value = true
            try {
                val targetMediaId = preferencesRepository.activeFolderId.value.takeIf { it > 0L }
                _promptSummary.value = repository.prepareManualLlmPromptBatches(
                    targetMediaId = targetMediaId,
                    includeCatalogDirectHits = includeCatalogDirectHits,
                    batchSize = batchSize
                )
            } finally {
                _isPreparingPrompts.value = false
            }
        }
    }

    fun applyManualAiText(rawText: String, onApplied: () -> Unit = {}) {
        if (_isApplyingManualAi.value) return
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) {
            _manualAiFeedback.value = TestFeedback(
                isSuccess = false,
                isWarning = true,
                message = "请先粘贴AI返回的JSON结果"
            )
            return
        }
        viewModelScope.launch {
            _isApplyingManualAi.value = true
            _manualAiFeedback.value = null
            try {
                val parsed = withContext(Dispatchers.Default) {
                    AiBatchCleaner.parseAiJsonSafely(trimmed)
                }
                if (parsed.isEmpty()) {
                    _manualAiFeedback.value = TestFeedback(
                        isSuccess = false,
                        message = "未在文本中识别到有效的清洗结果（需包含 {\"items\": [...]} 或 [...] JSON）"
                    )
                    return@launch
                }
                val result = repository.applyAiCleanedSongs(parsed)
                _manualAiFeedback.value = formatManualAiResultFeedback(result)
                if (result.appliedCount > 0) {
                    onApplied()
                }
            } catch (e: Exception) {
                _manualAiFeedback.value = TestFeedback(
                    isSuccess = false,
                    message = "回填失败：${e.message ?: "解析异常"}"
                )
            } finally {
                _isApplyingManualAi.value = false
            }
        }
    }

    private fun formatManualAiResultFeedback(result: com.karanavi.app.data.repository.ManualAiImportResult): TestFeedback {
        val extras = buildList {
            if (result.skippedManualCount > 0) add("跳过人工编辑 ${result.skippedManualCount} 首")
            if (result.unmatchedCount > 0) add("未匹配ID ${result.unmatchedCount} 条")
        }
        val extraText = if (extras.isNotEmpty()) "（${extras.joinToString("，")}）" else ""
        return if (result.appliedCount > 0) {
            TestFeedback(
                isSuccess = true,
                message = "已应用 ${result.appliedCount} 首清洗结果（共解析 ${result.totalParsedCount} 条）$extraText"
            )
        } else {
            TestFeedback(
                isSuccess = false,
                isWarning = true,
                message = "解析到 ${result.totalParsedCount} 条结果，但未匹配到可更新的本地曲目$extraText，请确认保留了原id"
            )
        }
    }
}
