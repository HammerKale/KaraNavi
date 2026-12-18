package com.karanavi.app.ui.screen.home

import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.data.repository.FolderRepository
import com.karanavi.app.data.repository.SongRepository
import com.karanavi.app.ui.common.SongActionDelegate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 封装点歌页多选状态与批量曲目操作（批量改分类/语种、批量删除并同步移出远端收藏夹、同视频分P全选）。
 */
class SongSelectionDelegate(
    private val songRepository: SongRepository,
    private val folderRepository: FolderRepository,
    private val activeFolderIdProvider: () -> Long,
    private val canModifyActiveRemoteProvider: () -> Boolean,
    private val displayedSongsProvider: () -> List<SongItem>,
    private val scope: CoroutineScope
) {
    private val _isSelectionMode = MutableStateFlow(false)
    val isSelectionMode: StateFlow<Boolean> = _isSelectionMode.asStateFlow()

    private val _selectedSongIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedSongIds: StateFlow<Set<Long>> = _selectedSongIds.asStateFlow()

    fun toggleSelectionMode() {
        val next = !_isSelectionMode.value
        _isSelectionMode.value = next
        if (!next) {
            _selectedSongIds.value = emptySet()
        }
    }

    fun exitSelectionMode() {
        _isSelectionMode.value = false
        _selectedSongIds.value = emptySet()
    }

    fun toggleSongSelection(songId: Long) {
        _selectedSongIds.update { current ->
            if (current.contains(songId)) current - songId else current + songId
        }
    }

    fun removeFromSelection(songId: Long) {
        _selectedSongIds.update { it - songId }
    }

    fun selectAllDisplayed(songIds: List<Long>) {
        _selectedSongIds.value = songIds.toSet()
    }

    fun clearSelection() {
        _selectedSongIds.value = emptySet()
    }

    fun selectAllPartsForBvid(bvid: String, displayedSongs: List<SongItem>): Int {
        val partIds = displayedSongs.filter { it.bvid == bvid }.map { it.id }
        _selectedSongIds.update { it + partIds }
        return partIds.size
    }

    fun selectAllPartsForSelected(displayedSongs: List<SongItem>): Int {
        val selectedBvids = displayedSongs
            .filter { _selectedSongIds.value.contains(it.id) }
            .map { it.bvid }
            .toSet()
        if (selectedBvids.isEmpty()) return 0
        val allPartIds = displayedSongs.filter { selectedBvids.contains(it.bvid) }.map { it.id }
        _selectedSongIds.update { it + allPartIds }
        return allPartIds.size
    }

    fun batchUpdateCategoriesAndLanguage(
        categoryIds: List<Long>,
        replaceCategories: Boolean,
        language: String?,
        onDone: () -> Unit
    ) {
        val ids = _selectedSongIds.value.toList()
        if (ids.isEmpty()) return
        scope.launch {
            songRepository.batchUpdateCategoriesAndLanguage(ids, categoryIds, replaceCategories, language)
            exitSelectionMode()
            onDone()
        }
    }

    fun batchDeleteSelectedSongs(
        removeFromRemote: Boolean = false,
        onDone: (String) -> Unit
    ) {
        val selected = _selectedSongIds.value
        val ids = selected.toList()
        if (ids.isEmpty()) return
        val folderId = activeFolderIdProvider()
        val targetSongs = displayedSongsProvider().filter { it.id in selected }
        scope.launch {
            val shouldCheckRemote = removeFromRemote && canModifyActiveRemoteProvider() && folderId > 0L
            val (safeBvids, skippedMultiPart) = if (shouldCheckRemote) {
                folderRepository.partitionRemovableBvids(folderId, targetSongs)
            } else {
                emptyList<String>() to 0
            }

            songRepository.deleteSongs(ids)
            exitSelectionMode()

            val remoteResult = if (shouldCheckRemote) {
                folderRepository.removeVideosFromRemoteFavorite(folderId, safeBvids, skippedMultiPart)
            } else null

            onDone("已删除 ${ids.size} 首曲目${SongActionDelegate.formatRemoteDealSuffix(remoteResult)}")
        }
    }
}
