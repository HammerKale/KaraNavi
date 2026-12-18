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
import com.karanavi.app.data.repository.FolderRepository
import com.karanavi.app.data.repository.LibraryAiCleanManager
import com.karanavi.app.data.repository.LibraryBackupManager
import com.karanavi.app.data.repository.ManualLlmPromptSummary
import com.karanavi.app.data.repository.NamedBackupFile
import com.karanavi.app.data.repository.SongRepository
import com.karanavi.app.domain.model.CastQualityPreference
import com.karanavi.app.domain.model.DlnaDevice
import com.karanavi.app.domain.model.PlayTargetMode
import com.karanavi.app.domain.model.ThemeMode
import com.karanavi.app.ui.common.AccountFoldersUiState
import com.karanavi.app.ui.common.FolderActionDelegate
import com.karanavi.app.ui.common.FolderPreviewUiState
import com.karanavi.app.ui.common.SyncScheduler
import com.karanavi.app.ui.components.QrLoginUiState
import kotlinx.coroutines.flow.StateFlow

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
    val trashFolderTarget: StateFlow<FolderWithStats?> = backupController.trashFolderTarget
    val trashSongsForTarget: StateFlow<List<SongItem>> = backupController.trashSongsForTarget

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
    fun setPlayTargetMode(mode: PlayTargetMode) = preferencesStore.setPlayTargetMode(mode)
    fun setCastQualityPreference(pref: CastQualityPreference) = preferencesStore.setCastQualityPreference(pref)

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
    suspend fun buildMergedBackupFile(selectedMediaIds: List<Long>, includePlaylistsAndHistory: Boolean): Result<NamedBackupFile> =
        backupController.buildMergedBackupFile(selectedMediaIds, includePlaylistsAndHistory)
    suspend fun buildSplitBackupFiles(selectedMediaIds: List<Long>, includePlaylistsAndHistory: Boolean): Result<List<NamedBackupFile>> =
        backupController.buildSplitBackupFiles(selectedMediaIds, includePlaylistsAndHistory)
    fun importBackupFiles(jsonTexts: List<String>) = backupController.importBackupFiles(jsonTexts)
    fun importBackupStreams(fileCount: Int, readJsonTextAt: suspend (Int) -> String) =
        backupController.importBackupStreams(fileCount, readJsonTextAt)

    override fun onCleared() {
        super.onCleared()
        accountController.clear()
    }
}
