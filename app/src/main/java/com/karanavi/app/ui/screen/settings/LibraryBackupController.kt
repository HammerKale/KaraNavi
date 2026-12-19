package com.karanavi.app.ui.screen.settings

import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.data.repository.AppPreferencesStore
import com.karanavi.app.data.repository.FolderRepository
import com.karanavi.app.data.repository.LibraryBackupManager
import com.karanavi.app.data.repository.NamedBackupFile
import com.karanavi.app.data.repository.SongRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 封装设置页曲库备份导出/恢复、回收站管理与清库状态机。
 */
class LibraryBackupController(
    private val folderRepository: FolderRepository,
    private val songRepository: SongRepository,
    private val backupManager: LibraryBackupManager,
    private val preferencesStore: AppPreferencesStore,
    private val scope: CoroutineScope
) {
    private val _importFeedback = MutableStateFlow<TestFeedback?>(null)
    val importFeedback: StateFlow<TestFeedback?> = _importFeedback.asStateFlow()

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _isExportingBackup = MutableStateFlow(false)
    val isExportingBackup: StateFlow<Boolean> = _isExportingBackup.asStateFlow()

    private val _trashFolderTarget = MutableStateFlow<FolderWithStats?>(null)
    val trashFolderTarget: StateFlow<FolderWithStats?> = _trashFolderTarget.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val trashSongsForTarget: StateFlow<List<SongItem>> = _trashFolderTarget
        .flatMapLatest { folder ->
            if (folder == null) flowOf(emptyList()) else songRepository.getTrashSongsForFolder(folder.mediaId)
        }
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun clearFeedback() {
        _importFeedback.value = null
    }

    fun openFolderTrash(folder: FolderWithStats) {
        _trashFolderTarget.value = folder
    }

    fun closeFolderTrash() {
        _trashFolderTarget.value = null
    }

    fun restoreTrashSong(songId: Long, onDone: () -> Unit = {}) {
        scope.launch {
            songRepository.restoreTrashSong(songId)
            onDone()
        }
    }

    fun restoreAllTrashSongs(mediaId: Long, onDone: () -> Unit = {}) {
        scope.launch {
            songRepository.restoreAllTrashSongs(mediaId)
            onDone()
        }
    }

    fun allowResyncTrashSong(songId: Long, onDone: () -> Unit = {}) {
        scope.launch {
            songRepository.allowResyncTrashSong(songId)
            onDone()
        }
    }

    fun allowResyncAllTrashSongs(mediaId: Long, onDone: () -> Unit = {}) {
        scope.launch {
            songRepository.allowResyncAllTrashSongs(mediaId)
            onDone()
        }
    }

    fun clearFolderCache(mediaId: Long, onDone: () -> Unit) {
        scope.launch {
            folderRepository.clearFolderCache(mediaId)
            onDone()
        }
    }

    fun clearDatabase(onDone: () -> Unit) {
        scope.launch {
            folderRepository.clearDatabase()
            preferencesStore.setActiveFolderId(AppPreferencesStore.NO_FOLDER_ID)
            preferencesStore.setMediaInput("")
            onDone()
        }
    }

    fun setBackupFeedback(feedback: TestFeedback) {
        _importFeedback.value = feedback
    }

    suspend fun buildMergedBackupFile(
        selectedMediaIds: List<Long>,
        includePlaylistsAndHistory: Boolean
    ): Result<NamedBackupFile> {
        _isExportingBackup.value = true
        return try {
            backupManager.buildMergedBackupFile(selectedMediaIds, includePlaylistsAndHistory)
        } finally {
            _isExportingBackup.value = false
        }
    }

    suspend fun buildSplitBackupFiles(
        selectedMediaIds: List<Long>,
        includePlaylistsAndHistory: Boolean
    ): Result<List<NamedBackupFile>> {
        _isExportingBackup.value = true
        return try {
            backupManager.buildSplitBackupFiles(selectedMediaIds, includePlaylistsAndHistory)
        } finally {
            _isExportingBackup.value = false
        }
    }

    fun importBackupFiles(jsonTexts: List<String>) {
        if (jsonTexts.isEmpty()) return
        importBackupStreams(fileCount = jsonTexts.size) { index -> jsonTexts[index] }
    }

    fun importBackupStreams(fileCount: Int, readJsonTextAt: suspend (Int) -> String) {
        if (_isImporting.value || fileCount <= 0) return
        scope.launch {
            _isImporting.value = true
            _importFeedback.value = null
            try {
                val summary = backupManager.importBackupStreams(fileCount, readJsonTextAt)

                if (summary.firstMediaId != null && preferencesStore.activeFolderId.value <= 0L) {
                    preferencesStore.setActiveFolderId(summary.firstMediaId)
                }

                _importFeedback.value = when {
                    summary.totalFolders > 0 -> {
                        val extras = buildList {
                            if (summary.totalPlaylists > 0) add("歌单 ${summary.totalPlaylists} 个")
                            if (summary.totalHistory > 0) add("历史 ${summary.totalHistory} 条")
                            if (summary.unrecognizedFiles > 0) add("跳过无效文件 ${summary.unrecognizedFiles} 个")
                        }
                        val extraStr = if (extras.isNotEmpty()) "（${extras.joinToString("，")}）" else ""
                        TestFeedback(
                            isSuccess = true,
                            message = "恢复完成：共导入 ${summary.totalFolders} 个收藏夹、${summary.totalSongs} 首曲目$extraStr"
                        )
                    }
                    summary.appliedAiCount > 0 -> TestFeedback(
                        isSuccess = true,
                        message = "已应用 ${summary.appliedAiCount} 首AI清洗结果"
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
}
