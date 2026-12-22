package com.karanavi.app.data.repository

import androidx.room.withTransaction
import com.karanavi.app.data.db.AppDatabase
import com.karanavi.app.data.db.dao.PlaylistWithCount
import com.karanavi.app.data.db.entity.PlaylistEntity
import com.karanavi.app.data.db.entity.PlaylistSongJoin
import com.karanavi.app.data.db.model.SongItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

/**
 * 自建歌单仓储。
 */
class PlaylistRepository(
    private val db: AppDatabase
) {
    private val playlistDao = db.playlistDao()

    fun getAllPlaylistsWithCount(): Flow<List<PlaylistWithCount>> =
        playlistDao.getAllPlaylistsWithCount().distinctUntilChanged()

    fun getSongsInPlaylist(playlistId: Long): Flow<List<SongItem>> =
        playlistDao.getSongsInPlaylist(playlistId).distinctUntilChanged()

    suspend fun createPlaylist(name: String): Long = withContext(Dispatchers.IO) {
        playlistDao.createPlaylist(PlaylistEntity(name = name.trim()))
    }

    suspend fun renamePlaylist(playlistId: Long, newName: String) = withContext(Dispatchers.IO) {
        playlistDao.renamePlaylist(playlistId, newName.trim())
    }

    suspend fun deletePlaylist(playlistId: Long) = withContext(Dispatchers.IO) {
        playlistDao.deletePlaylistById(playlistId)
    }

    suspend fun addSongsToPlaylist(playlistId: Long, songIds: List<Long>) = withContext(Dispatchers.IO) {
        if (songIds.isEmpty()) return@withContext
        val joins = songIds.map { songId ->
            PlaylistSongJoin(playlistId = playlistId, songId = songId)
        }
        joins.chunked(500).forEach { chunk ->
            playlistDao.addSongsToPlaylist(chunk)
        }
    }

    suspend fun removeSongFromPlaylist(playlistId: Long, songId: Long) = withContext(Dispatchers.IO) {
        playlistDao.removeSongFromPlaylist(playlistId, songId)
    }

    suspend fun reorderPlaylistSongs(playlistId: Long, orderedSongIds: List<Long>) = withContext(Dispatchers.IO) {
        if (orderedSongIds.isEmpty()) return@withContext
        db.withTransaction {
            orderedSongIds.forEachIndexed { index, songId ->
                playlistDao.updateSongSortOrder(playlistId, songId, index + 1)
            }
        }
    }
}
