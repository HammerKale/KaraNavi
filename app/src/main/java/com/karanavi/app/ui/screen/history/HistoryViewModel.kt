package com.karanavi.app.ui.screen.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.karanavi.app.data.db.dao.CategoryWithCount
import com.karanavi.app.data.db.dao.PlaylistWithCount
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.data.repository.CategoryRepository
import com.karanavi.app.data.repository.PlayHistoryRepository
import com.karanavi.app.data.repository.PlaylistRepository
import com.karanavi.app.data.repository.SongRepository
import com.karanavi.app.ui.common.SongActionDelegate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HistoryViewModel(
    private val playHistoryRepository: PlayHistoryRepository,
    private val playlistRepository: PlaylistRepository,
    private val songRepository: SongRepository,
    private val categoryRepository: CategoryRepository
) : ViewModel() {

    private val songActionDelegate = SongActionDelegate(
        songRepository = songRepository,
        categoryRepository = categoryRepository,
        playlistRepository = playlistRepository,
        playHistoryRepository = playHistoryRepository,
        scope = viewModelScope
    )

    val historySongs: StateFlow<List<SongItem>> =
        playHistoryRepository.getRecentHistory()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playedAtMap: StateFlow<Map<Long, Long>> =
        playHistoryRepository.getRecentPlayedAtMap()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val allPlaylists: StateFlow<List<PlaylistWithCount>> =
        playlistRepository.getAllPlaylistsWithCount()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun deleteHistoryEntry(songId: Long) {
        viewModelScope.launch {
            playHistoryRepository.deletePlayHistory(songId)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            playHistoryRepository.clearHistory()
        }
    }

    fun toggleStarred(song: SongItem) = songActionDelegate.toggleStarred(song)

    fun deleteSong(songId: Long) = songActionDelegate.deleteSong(songId)

    fun recordPlay(songId: Long) = songActionDelegate.recordPlay(songId)

    suspend fun getCategoryIdsForSong(songId: Long): List<Long> =
        songActionDelegate.getCategoryIdsForSong(songId)

    suspend fun getCategoriesForFolder(mediaId: Long): List<CategoryWithCount> =
        songActionDelegate.getCategoriesForFolder(mediaId)

    fun createCategoryForFolder(mediaId: Long, name: String, onCreated: (Long, List<CategoryWithCount>) -> Unit) =
        songActionDelegate.createCategoryAndReload(mediaId, name, onCreated)

    fun updateSong(
        songId: Long,
        songName: String,
        artist: String?,
        language: String,
        categoryIds: List<Long>
    ) = songActionDelegate.updateSong(songId, songName, artist, language, categoryIds)

    suspend fun fetchVideoPages(bvid: String) = songActionDelegate.fetchVideoPages(bvid)

    fun updateVocalPageBinding(
        songId: Long,
        offVocalPageNum: Int,
        onVocalPageNum: Int,
        fetchedPageCount: Int = 0,
        onDone: () -> Unit = {}
    ) = songActionDelegate.updateVocalPageBinding(
        songId = songId,
        offVocalPageNum = offVocalPageNum,
        onVocalPageNum = onVocalPageNum,
        fetchedPageCount = fetchedPageCount,
        onDone = onDone
    )

    fun addSongToPlaylist(playlistId: Long, songId: Long, onDone: () -> Unit = {}) =
        songActionDelegate.addSongToPlaylist(playlistId, songId, onDone)

    fun createPlaylistAndAddSong(name: String, songId: Long, onDone: () -> Unit = {}) =
        songActionDelegate.createPlaylistAndAddSong(name, songId, onDone)
}
