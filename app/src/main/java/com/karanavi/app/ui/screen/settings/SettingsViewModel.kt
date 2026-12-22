package com.karanavi.app.ui.screen.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.karanavi.app.domain.sync.RemoteFolderInfo
import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.data.repository.AiConfig
import com.karanavi.app.data.repository.AppPreferencesStore
import com.karanavi.app.data.repository.BiliAuthRepository
import com.karanavi.app.data.repository.CustomCatalogRepository
import com.karanavi.app.data.repository.FolderRepository
import com.karanavi.app.data.repository.LibraryAiCleanManager
import com.karanavi.app.data.repository.LibraryBackupManager
import com.karanavi.app.data.repository.ManualLlmPromptSummary
import com.karanavi.app.data.repository.NamedBackupFile
import com.karanavi.app.data.repository.SongRepository
import com.karanavi.app.domain.model.AppReleaseInfo
import com.karanavi.app.domain.model.AppUpdateGateway
import com.karanavi.app.domain.model.CastQualityPreference
import com.karanavi.app.domain.model.CustomCatalogInfo
import com.karanavi.app.domain.model.DefaultVocalTrack
import com.karanavi.app.domain.model.DlnaDevice
import com.karanavi.app.domain.model.PlayTargetMode
import com.karanavi.app.domain.model.ThemeMode
import com.karanavi.app.domain.model.UserErrorFormatter
import com.karanavi.app.ui.common.AccountFoldersUiState
import com.karanavi.app.ui.common.FolderActionDelegate
import com.karanavi.app.ui.common.FolderPreviewUiState
import com.karanavi.app.ui.common.SyncScheduler
import com.karanavi.app.ui.components.QrLoginUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    folderRepository: FolderRepository,
    songRepository: SongRepository,
    aiCleanManager: LibraryAiCleanManager,
    backupManager: LibraryBackupManager,
    private val customCatalogRepository: CustomCatalogRepository,
    private val appUpdateGateway: AppUpdateGateway,
    private val preferencesStore: AppPreferencesStore,
    authRepository: BiliAuthRepository,
    private val syncScheduler: SyncScheduler
) : ViewModel() {

    val folderDelegate = FolderActionDelegate(folderRepository, preferencesStore, authRepository, viewModelScope)
    val accountController = BiliAccountController(
        authRepository = authRepository,
        onAuthChanged = { folderDelegate.resetAccountFoldersState() },
        scope = viewModelScope
    )
    val aiController = AiMaintenanceController(
        aiCleanManager = aiCleanManager,
        preferencesStore = preferencesStore,
        scope = viewModelScope
    )
    val backupController = LibraryBackupController(
        folderRepository = folderRepository,
        songRepository = songRepository,
        backupManager = backupManager,
        preferencesStore = preferencesStore,
        scope = viewModelScope
    )

    val folders: StateFlow<List<FolderWithStats>> = folderDelegate.folders
    val activeFolderId: StateFlow<Long> = folderDelegate.activeFolderId
    val folderPreviewState: StateFlow<FolderPreviewUiState> = folderDelegate.previewState
    val accountFoldersState: StateFlow<AccountFoldersUiState> = folderDelegate.accountFoldersState
    val isBiliLoggedIn: StateFlow<Boolean> = folderDelegate.isBiliLoggedIn

    val themeMode: StateFlow<ThemeMode> = preferencesStore.themeMode
    val showSongCovers: StateFlow<Boolean> = preferencesStore.showSongCovers
    val defaultVocalTrack: StateFlow<DefaultVocalTrack> = preferencesStore.defaultVocalTrack
    val playTargetMode: StateFlow<PlayTargetMode> = preferencesStore.playTargetMode
    val castQualityPreference: StateFlow<CastQualityPreference> = preferencesStore.castQualityPreference
    val savedDlnaDevice: StateFlow<DlnaDevice?> = preferencesStore.savedDlnaDevice

    val aiConfig: StateFlow<AiConfig> = aiController.aiConfig
    val presets: List<AiPreset> = aiController.presets
    val testFeedback: StateFlow<TestFeedback?> = aiController.testFeedback
    val isTesting: StateFlow<Boolean> = aiController.isTesting
    val availableModels: StateFlow<List<String>> = aiController.availableModels
    val isFetchingModels: StateFlow<Boolean> = aiController.isFetchingModels
    val isRecleaning: StateFlow<Boolean> = aiController.isRecleaning
    val recleanStatusText: StateFlow<String> = aiController.recleanStatusText
    val recleanProgressCurrent: StateFlow<Int> = aiController.recleanProgressCurrent
    val recleanProgressTotal: StateFlow<Int> = aiController.recleanProgressTotal
    val recleanFeedback: StateFlow<TestFeedback?> = aiController.recleanFeedback
    val promptSummary: StateFlow<ManualLlmPromptSummary?> = aiController.promptSummary
    val isPreparingPrompts: StateFlow<Boolean> = aiController.isPreparingPrompts
    val manualAiFeedback: StateFlow<TestFeedback?> = aiController.manualAiFeedback
    val isApplyingManualAi: StateFlow<Boolean> = aiController.isApplyingManualAi

    val biliCookie: StateFlow<String> = accountController.biliCookie
    val biliUserSummary: StateFlow<String> = accountController.biliUserSummary
    val biliUserMid: StateFlow<Long> = accountController.biliUserMid
    val biliUserName: StateFlow<String> = accountController.biliUserName
    val biliUserAvatar: StateFlow<String> = accountController.biliUserAvatar
    val isCookieExpired: StateFlow<Boolean> = accountController.isCookieExpired
    val qrLoginState: StateFlow<QrLoginUiState> = accountController.qrLoginState
    val isVerifyingCookie: StateFlow<Boolean> = accountController.isVerifyingCookie
    val cookieVerifyError: StateFlow<String?> = accountController.cookieVerifyError
    val accountFeedback: StateFlow<TestFeedback?> = accountController.accountFeedback

    val importFeedback: StateFlow<TestFeedback?> = backupController.importFeedback
    val isImporting: StateFlow<Boolean> = backupController.isImporting
    val isExportingBackup: StateFlow<Boolean> = backupController.isExportingBackup
    val isClearingDb: StateFlow<Boolean> = backupController.isClearingDb
    val trashFolderTarget: StateFlow<FolderWithStats?> = backupController.trashFolderTarget
    val trashSongsForTarget: StateFlow<List<SongItem>> = backupController.trashSongsForTarget

    val customCatalogs: StateFlow<List<CustomCatalogInfo>> = customCatalogRepository.customCatalogs
    val builtInCatalogCount: StateFlow<Int> = customCatalogRepository.builtInSongCount

    private val _isImportingCatalog = MutableStateFlow(false)
    val isImportingCatalog: StateFlow<Boolean> = _isImportingCatalog.asStateFlow()

    private val _catalogFeedback = MutableStateFlow<TestFeedback?>(null)
    val catalogFeedback: StateFlow<TestFeedback?> = _catalogFeedback.asStateFlow()

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val _updateFeedback = MutableStateFlow<TestFeedback?>(null)
    val updateFeedback: StateFlow<TestFeedback?> = _updateFeedback.asStateFlow()

    private val _availableUpdateRelease = MutableStateFlow<AppReleaseInfo?>(null)
    val availableUpdateRelease: StateFlow<AppReleaseInfo?> = _availableUpdateRelease.asStateFlow()

    fun selectFolder(folderId: Long) = folderDelegate.selectFolder(folderId)
    fun fetchFolderPreview(input: String) = folderDelegate.fetchPreview(input)
    fun resetFolderPreview() = folderDelegate.resetPreview()
    fun loadAccountFolders(forceRefresh: Boolean = false) = folderDelegate.loadAccountFolders(forceRefresh)
    fun deleteFolder(mediaId: Long, deletePlaylistsAndHistory: Boolean = false) =
        folderDelegate.deleteFolder(mediaId, deletePlaylistsAndHistory)

    fun confirmAddFolderAndSync(info: RemoteFolderInfo) {
        folderDelegate.confirmAddFolder(info) { addedId ->
            syncScheduler.startSync(mediaId = addedId, aiConfig = aiConfig.value)
        }
    }

    fun confirmAddFoldersAndSync(infos: List<RemoteFolderInfo>, onStarted: (Int) -> Unit = {}) {
        folderDelegate.confirmAddFolders(infos) { addedIds ->
            syncScheduler.startBatchSync(mediaIds = addedIds, aiConfig = aiConfig.value)
            onStarted(addedIds.size)
        }
    }

    fun setThemeMode(mode: ThemeMode) = preferencesStore.setThemeMode(mode)
    fun setShowSongCovers(enabled: Boolean) = preferencesStore.setShowSongCovers(enabled)
    fun setDefaultVocalTrack(track: DefaultVocalTrack) = preferencesStore.setDefaultVocalTrack(track)
    fun setPlayTargetMode(mode: PlayTargetMode) = preferencesStore.setPlayTargetMode(mode)
    fun setCastQualityPreference(pref: CastQualityPreference) = preferencesStore.setCastQualityPreference(pref)
    fun clearSavedDlnaDevice() = preferencesStore.setSavedDlnaDevice(null)

    fun verifyCurrentLoginSilently() = accountController.verifyCurrentLoginSilently()
    fun startQrLogin(onLoginSuccess: (String) -> Unit = {}) = accountController.startQrLogin(onLoginSuccess)
    fun cancelQrLogin() = accountController.cancelQrLogin()
    fun clearCookieVerifyError() = accountController.clearCookieVerifyError()
    fun verifyAndSaveCookie(rawCookie: String, onSuccess: (String) -> Unit = {}) =
        accountController.verifyAndSaveCookie(rawCookie, onSuccess)
    fun logoutBiliAccount() = accountController.logout()

    fun saveAiConfig(apiKey: String, baseUrl: String, model: String) =
        aiController.saveAiConfig(apiKey, baseUrl, model)
    fun testConnection(apiKey: String, baseUrl: String, model: String) =
        aiController.testConnection(apiKey, baseUrl, model)
    fun fetchModels(apiKey: String, baseUrl: String, model: String, onComplete: () -> Unit = {}) =
        aiController.fetchModels(apiKey, baseUrl, model, onComplete)
    fun recleanLocalLibrary(apiKey: String, baseUrl: String, model: String) =
        aiController.recleanLocalLibrary(apiKey, baseUrl, model)
    fun cancelReclean() = aiController.cancelReclean()
    fun loadManualLlmPrompts(includeCatalogDirectHits: Boolean = false, batchSize: Int = 200) =
        aiController.loadManualLlmPrompts(includeCatalogDirectHits, batchSize)
    fun applyManualAiText(rawText: String, onApplied: () -> Unit = {}) =
        aiController.applyManualAiText(rawText, onApplied)

    fun openFolderTrash(folder: FolderWithStats) = backupController.openFolderTrash(folder)
    fun closeFolderTrash() = backupController.closeFolderTrash()
    fun restoreTrashSong(songId: Long, onDone: () -> Unit = {}) = backupController.restoreTrashSong(songId, onDone)
    fun restoreAllTrashSongs(mediaId: Long, onDone: () -> Unit = {}) = backupController.restoreAllTrashSongs(mediaId, onDone)
    fun allowResyncTrashSong(songId: Long, onDone: () -> Unit = {}) = backupController.allowResyncTrashSong(songId, onDone)
    fun allowResyncAllTrashSongs(mediaId: Long, onDone: () -> Unit = {}) = backupController.allowResyncAllTrashSongs(mediaId, onDone)
    fun clearFolderCache(mediaId: Long, onDone: () -> Unit) = backupController.clearFolderCache(mediaId, onDone)
    fun clearDatabase(onDone: () -> Unit) = backupController.clearDatabase(onDone)
    fun setBackupFeedback(feedback: TestFeedback) = backupController.setBackupFeedback(feedback)
    fun prepareMergedBackupForExport(
        selectedMediaIds: List<Long>,
        includePlaylistsAndHistory: Boolean,
        onReady: (String) -> Unit
    ) = backupController.prepareMergedBackupForExport(selectedMediaIds, includePlaylistsAndHistory, onReady)
    fun commitPendingMergedBackupWrite(writeFile: suspend (NamedBackupFile) -> Unit) =
        backupController.commitPendingMergedBackupWrite(writeFile)
    fun clearPendingMergedBackup() = backupController.clearPendingMergedBackup()
    fun prepareSplitBackupsForExport(
        selectedMediaIds: List<Long>,
        includePlaylistsAndHistory: Boolean,
        onReady: () -> Unit
    ) = backupController.prepareSplitBackupsForExport(selectedMediaIds, includePlaylistsAndHistory, onReady)
    fun commitPendingSplitBackupsWrite(writeFiles: suspend (List<NamedBackupFile>) -> Pair<Int, Int>) =
        backupController.commitPendingSplitBackupsWrite(writeFiles)
    fun clearPendingSplitBackups() = backupController.clearPendingSplitBackups()
    suspend fun buildMergedBackupFile(selectedMediaIds: List<Long>, includePlaylistsAndHistory: Boolean): Result<NamedBackupFile> =
        backupController.buildMergedBackupFile(selectedMediaIds, includePlaylistsAndHistory)
    suspend fun buildSplitBackupFiles(selectedMediaIds: List<Long>, includePlaylistsAndHistory: Boolean): Result<List<NamedBackupFile>> =
        backupController.buildSplitBackupFiles(selectedMediaIds, includePlaylistsAndHistory)
    fun importBackupFiles(jsonTexts: List<String>) = backupController.importBackupFiles(jsonTexts)
    fun importBackupStreams(fileCount: Int, readJsonTextAt: suspend (Int) -> String) =
        backupController.importBackupStreams(fileCount, readJsonTextAt)

    fun ensureBuiltInCatalogLoaded() {
        viewModelScope.launch {
            customCatalogRepository.ensureBuiltInCountLoaded()
        }
    }

    fun getCustomCatalogTemplateCsv(): String = customCatalogRepository.getTemplateCsvWithBom()

    fun setCatalogFeedback(feedback: TestFeedback?) {
        _catalogFeedback.value = feedback
    }

    fun importCustomCatalogCsvStreams(
        fileCount: Int,
        readEntryAt: suspend (Int) -> Pair<String, ByteArray>
    ) {
        if (fileCount <= 0 || _isImportingCatalog.value) return
        viewModelScope.launch {
            _isImportingCatalog.value = true
            _catalogFeedback.value = null
            var importedFiles = 0
            var totalSongs = 0
            val errors = mutableListOf<String>()
            try {
                for (idx in 0 until fileCount) {
                    val outcome = withContext(Dispatchers.IO) {
                        runCatching { readEntryAt(idx) }.fold(
                            onSuccess = { (name, bytes) ->
                                customCatalogRepository.importCsvBytes(name, bytes)
                            },
                            onFailure = { Result.failure(it) }
                        )
                    }
                    outcome.onSuccess { info ->
                        importedFiles++
                        totalSongs += info.songCount
                    }.onFailure { err ->
                        errors.add(UserErrorFormatter.format(err, "CSV 解析失败"))
                    }
                }
                _catalogFeedback.value = when {
                    importedFiles > 0 && errors.isEmpty() -> TestFeedback(
                        isSuccess = true,
                        message = "已导入 $importedFiles 个曲库（共 $totalSongs 首），同步或点击「重新清洗本地曲库」后生效"
                    )
                    importedFiles > 0 -> TestFeedback(
                        isSuccess = false,
                        isWarning = true,
                        message = "部分成功：已导入 $importedFiles 个曲库（$totalSongs 首），${errors.size} 个失败：${errors.first()}"
                    )
                    else -> TestFeedback(
                        isSuccess = false,
                        message = "导入失败：${errors.firstOrNull() ?: "未读取到有效 CSV 内容"}"
                    )
                }
            } finally {
                _isImportingCatalog.value = false
            }
        }
    }

    fun deleteCustomCatalog(id: String, displayName: String) {
        viewModelScope.launch {
            customCatalogRepository.deleteCatalog(id)
                .onSuccess {
                    _catalogFeedback.value = TestFeedback(
                        isSuccess = true,
                        message = "已移除自定义曲库「$displayName」"
                    )
                }
                .onFailure { err ->
                    _catalogFeedback.value = TestFeedback(
                        isSuccess = false,
                        message = "移除失败：${UserErrorFormatter.format(err, "请重试")}"
                    )
                }
        }
    }

    fun checkForUpdates(currentVersion: String) {
        if (_isCheckingUpdate.value) return
        viewModelScope.launch {
            _isCheckingUpdate.value = true
            _updateFeedback.value = null
            try {
                appUpdateGateway.checkLatestRelease(currentVersion)
                    .onSuccess { result ->
                        if (result.hasUpdate) {
                            _availableUpdateRelease.value = result.latestRelease
                        } else {
                            _updateFeedback.value = TestFeedback(
                                isSuccess = true,
                                message = "当前已是最新版本（v${currentVersion.removePrefix("v")}）"
                            )
                        }
                    }
                    .onFailure { err ->
                        _updateFeedback.value = TestFeedback(
                            isSuccess = false,
                            message = UserErrorFormatter.format(err, "检查更新失败，请检查网络后重试")
                        )
                    }
            } finally {
                _isCheckingUpdate.value = false
            }
        }
    }

    fun dismissUpdateDialog() {
        _availableUpdateRelease.value = null
    }

    fun clearTransientFeedback() {
        accountController.clearFeedback()
        aiController.clearFeedback()
        backupController.clearFeedback()
        _catalogFeedback.value = null
        _updateFeedback.value = null
    }

    override fun onCleared() {
        super.onCleared()
        accountController.clear()
        aiController.cancelReclean()
    }
}
