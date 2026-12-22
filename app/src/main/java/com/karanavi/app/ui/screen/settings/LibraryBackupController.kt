package com.karanavi.app.ui.screen.settings

import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.data.repository.AppPreferencesStore
import com.karanavi.app.data.repository.FolderRepository
import com.karanavi.app.data.repository.LibraryBackupManager
import com.karanavi.app.data.repository.NamedBackupFile
import com.karanavi.app.data.repository.SongRepository
import com.karanavi.app.domain.model.UserErrorFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

    private val _isClearingDb = MutableStateFlow(false)
    val isClearingDb: StateFlow<Boolean> = _isClearingDb.asStateFlow()

    private val _trashFolderTarget = MutableStateFlow<FolderWithStats?>(null)
    val trashFolderTarget: StateFlow<FolderWithStats?> = _trashFolderTarget.asStateFlow()

    @Volatile
    private var pendingMergedBackupFile: NamedBackupFile? = null

    @Volatile
    private var pendingSplitBackupFiles: List<NamedBackupFile> = emptyList()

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
        if (_isClearingDb.value) return
        scope.launch {
            _isClearingDb.value = true
            try {
                folderRepository.clearDatabase()
                preferencesStore.setActiveFolderId(AppPreferencesStore.NO_FOLDER_ID)
                preferencesStore.setMediaInput("")
                onDone()
            } finally {
                _isClearingDb.value = false
            }
        }
    }

    fun setBackupFeedback(feedback: TestFeedback) {
        _importFeedback.value = feedback
    }

    fun prepareMergedBackupForExport(
        selectedMediaIds: List<Long>,
        includePlaylistsAndHistory: Boolean,
        onReady: (suggestedFileName: String) -> Unit
    ) {
        if (_isExportingBackup.value || _isImporting.value) return
        scope.launch {
            _isExportingBackup.value = true
            _importFeedback.value = null
            try {
                backupManager.buildMergedBackupFile(selectedMediaIds, includePlaylistsAndHistory).fold(
                    onSuccess = { file ->
                        pendingMergedBackupFile = file
                        onReady(file.fileName)
                    },
                    onFailure = { err ->
                        _importFeedback.value = TestFeedback(
                            isSuccess = false,
                            message = "准备备份失败：${UserErrorFormatter.format(err, "未知错误")}"
                        )
                    }
                )
            } finally {
                _isExportingBackup.value = false
            }
        }
    }

    fun commitPendingMergedBackupWrite(writeFile: suspend (NamedBackupFile) -> Unit) {
        val file = pendingMergedBackupFile
        pendingMergedBackupFile = null
        if (file == null) return
        scope.launch {
            _isExportingBackup.value = true
            try {
                val result = withContext(Dispatchers.IO) {
                    runCatching { writeFile(file) }
                }
                result.onSuccess {
                    _importFeedback.value = TestFeedback(
                        isSuccess = true,
                        message = "已导出备份文件（${file.folderCount} 个收藏夹 / ${file.songCount} 首曲目）"
                    )
                }.onFailure { err ->
                    _importFeedback.value = TestFeedback(
                        isSuccess = false,
                        message = "导出失败：${UserErrorFormatter.format(err, "无法写入目标文件")}"
                    )
                }
            } finally {
                _isExportingBackup.value = false
            }
        }
    }

    fun clearPendingMergedBackup() {
        pendingMergedBackupFile = null
    }

    fun prepareSplitBackupsForExport(
        selectedMediaIds: List<Long>,
        includePlaylistsAndHistory: Boolean,
        onReady: () -> Unit
    ) {
        if (_isExportingBackup.value || _isImporting.value) return
        scope.launch {
            _isExportingBackup.value = true
            _importFeedback.value = null
            try {
                backupManager.buildSplitBackupFiles(selectedMediaIds, includePlaylistsAndHistory).fold(
                    onSuccess = { files ->
                        pendingSplitBackupFiles = files
                        onReady()
                    },
                    onFailure = { err ->
                        _importFeedback.value = TestFeedback(
                            isSuccess = false,
                            message = "准备分文件备份失败：${UserErrorFormatter.format(err, "未知错误")}"
                        )
                    }
                )
            } finally {
                _isExportingBackup.value = false
            }
        }
    }

    fun commitPendingSplitBackupsWrite(writeFiles: suspend (List<NamedBackupFile>) -> Pair<Int, Int>) {
        val files = pendingSplitBackupFiles
        pendingSplitBackupFiles = emptyList()
        if (files.isEmpty()) return
        scope.launch {
            _isExportingBackup.value = true
            try {
                val result = withContext(Dispatchers.IO) {
                    runCatching { writeFiles(files) }
                }
                result.onSuccess { (fileCount, songCount) ->
                    _importFeedback.value = TestFeedback(
                        isSuccess = true,
                        message = "已按收藏夹分文件导出 $fileCount 个JSON文件（共 $songCount 首曲目）"
                    )
                }.onFailure { err ->
                    _importFeedback.value = TestFeedback(
                        isSuccess = false,
                        message = "分文件导出失败：${UserErrorFormatter.format(err, "所选目录不可写")}"
                    )
                }
            } finally {
                _isExportingBackup.value = false
            }
        }
    }

    fun clearPendingSplitBackups() {
        pendingSplitBackupFiles = emptyList()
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
                if (e is CancellationException) throw e
                _importFeedback.value = TestFeedback(
                    isSuccess = false,
                    message = "恢复失败：${UserErrorFormatter.format(e, "文件内容格式无效")}"
                )
            } finally {
                _isImporting.value = false
            }
        }
    }
}
