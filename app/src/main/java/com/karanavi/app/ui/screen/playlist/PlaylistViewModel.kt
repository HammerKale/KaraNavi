package com.karanavi.app.ui.screen.playlist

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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistViewModel(
    private val playlistRepository: PlaylistRepository,
    private val songRepository: SongRepository,
    private val categoryRepository: CategoryRepository,
    private val playHistoryRepository: PlayHistoryRepository
) : ViewModel() {

    private val songActionDelegate = SongActionDelegate(
        songRepository = songRepository,
        categoryRepository = categoryRepository,
        playlistRepository = playlistRepository,
        playHistoryRepository = playHistoryRepository,
        scope = viewModelScope
    )

    val playlists: StateFlow<List<PlaylistWithCount>> =
        playlistRepository.getAllPlaylistsWithCount()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedPlaylistId = MutableStateFlow<Long?>(null)
    val selectedPlaylistId = _selectedPlaylistId.asStateFlow()

    val selectedPlaylist: StateFlow<PlaylistWithCount?> = combine(
        playlists,
        _selectedPlaylistId
    ) { list, id ->
        id?.let { targetId -> list.firstOrNull { it.id == targetId } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val playlistSongs: StateFlow<List<SongItem>> = _selectedPlaylistId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else playlistRepository.getSongsInPlaylist(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allLibrarySongs: StateFlow<List<SongItem>> = songRepository.getAllDedupedSongs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun openPlaylist(playlistId: Long) {
        _selectedPlaylistId.value = playlistId
    }

    fun closePlaylist() {
        _selectedPlaylistId.value = null
    }

    fun createPlaylist(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            playlistRepository.createPlaylist(trimmed)
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            playlistRepository.renamePlaylist(playlistId, trimmed)
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            playlistRepository.deletePlaylist(playlistId)
            if (_selectedPlaylistId.value == playlistId) {
                _selectedPlaylistId.value = null
            }
        }
    }

    fun removeSongFromCurrentPlaylist(songId: Long) {
        val playlistId = _selectedPlaylistId.value ?: return
        viewModelScope.launch {
            playlistRepository.removeSongFromPlaylist(playlistId, songId)
        }
    }

    fun addSongsToCurrentPlaylist(songIds: List<Long>, onDone: () -> Unit = {}) {
        val playlistId = _selectedPlaylistId.value ?: return
        if (songIds.isEmpty()) return
        songActionDelegate.addSongsToPlaylist(playlistId, songIds, onDone)
    }

    fun moveSongInPlaylist(songId: Long, moveUp: Boolean) {
        val playlistId = _selectedPlaylistId.value ?: return
        val currentIds = playlistSongs.value.map { it.id }.distinct().toMutableList()
        val index = currentIds.indexOf(songId)
        if (index < 0) return
        val targetIndex = if (moveUp) index - 1 else index + 1
        if (targetIndex !in currentIds.indices) return
        val moved = currentIds.removeAt(index)
        currentIds.add(targetIndex, moved)
        viewModelScope.launch {
            playlistRepository.reorderPlaylistSongs(playlistId, currentIds)
        }
    }

    fun addSongToPlaylist(playlistId: Long, songId: Long, onDone: () -> Unit = {}) =
        songActionDelegate.addSongToPlaylist(playlistId, songId, onDone)

    fun createPlaylistAndAddSong(name: String, songId: Long, onDone: () -> Unit = {}) =
        songActionDelegate.createPlaylistAndAddSong(name, songId, onDone)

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
}
