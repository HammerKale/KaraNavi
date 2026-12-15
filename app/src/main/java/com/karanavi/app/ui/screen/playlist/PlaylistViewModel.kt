package com.karanavi.app.ui.screen.playlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.karanavi.app.data.db.dao.CategoryWithCount
import com.karanavi.app.data.db.dao.PlaylistWithCount
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.data.repository.FavoriteRepository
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
    private val repository: FavoriteRepository
) : ViewModel() {

    val playlists: StateFlow<List<PlaylistWithCount>> =
        repository.getAllPlaylistsWithCount()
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
            if (id == null) flowOf(emptyList()) else repository.getSongsInPlaylist(id)
        }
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
            repository.createPlaylist(trimmed)
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            repository.renamePlaylist(playlistId, trimmed)
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            repository.deletePlaylist(playlistId)
            if (_selectedPlaylistId.value == playlistId) {
                _selectedPlaylistId.value = null
            }
        }
    }

    fun removeSongFromCurrentPlaylist(songId: Long) {
        val playlistId = _selectedPlaylistId.value ?: return
        viewModelScope.launch {
            repository.removeSongFromPlaylist(playlistId, songId)
        }
    }

    fun addSongToPlaylist(playlistId: Long, songId: Long, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.addSongsToPlaylist(playlistId, listOf(songId))
            onDone()
        }
    }

    fun createPlaylistAndAddSong(name: String, songId: Long, onDone: () -> Unit = {}) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val id = repository.createPlaylist(trimmed)
            repository.addSongsToPlaylist(id, listOf(songId))
            onDone()
        }
    }

    fun toggleStarred(song: SongItem) {
        viewModelScope.launch {
            repository.toggleStarred(song.id, song.isStarred)
        }
    }

    fun deleteSong(songId: Long) {
        viewModelScope.launch {
            repository.deleteSong(songId)
        }
    }

    fun recordPlay(songId: Long) {
        viewModelScope.launch {
            repository.recordPlayHistory(songId)
        }
    }

    suspend fun getCategoryIdsForSong(songId: Long): List<Long> =
        repository.getCategoryIdsForSong(songId)

    suspend fun getCategoriesForFolder(mediaId: Long): List<CategoryWithCount> =
        repository.getCategoriesWithCountForFolderOnce(mediaId)

    fun createCategoryForFolder(mediaId: Long, name: String, onCreated: (Long, List<CategoryWithCount>) -> Unit) {
        if (mediaId <= 0L) return
        viewModelScope.launch {
            val id = repository.createIpCategory(mediaId, name)
            val updated = repository.getCategoriesWithCountForFolderOnce(mediaId)
            onCreated(id, updated)
        }
    }

    fun updateSong(
        songId: Long,
        songName: String,
        artist: String?,
        language: String,
        categoryIds: List<Long>
    ) {
        viewModelScope.launch {
            repository.updateSongDetails(songId, songName, artist, language, categoryIds)
        }
    }
}
