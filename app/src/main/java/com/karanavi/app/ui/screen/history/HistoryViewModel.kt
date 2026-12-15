package com.karanavi.app.ui.screen.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.karanavi.app.data.db.dao.CategoryWithCount
import com.karanavi.app.data.db.dao.PlaylistWithCount
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.data.repository.FavoriteRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HistoryViewModel(
    private val repository: FavoriteRepository
) : ViewModel() {

    val historySongs: StateFlow<List<SongItem>> =
        repository.getRecentHistory()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allPlaylists: StateFlow<List<PlaylistWithCount>> =
        repository.getAllPlaylistsWithCount()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun deleteHistoryEntry(songId: Long) {
        viewModelScope.launch {
            repository.deletePlayHistory(songId)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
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
}
