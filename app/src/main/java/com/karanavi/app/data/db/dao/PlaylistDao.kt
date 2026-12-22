package com.karanavi.app.data.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.karanavi.app.data.db.entity.PlaylistEntity
import com.karanavi.app.data.db.entity.PlaylistSongJoin
import com.karanavi.app.data.db.model.SongItem
import kotlinx.coroutines.flow.Flow

data class PlaylistWithCount(
    val id: Long,
    val name: String,
    val description: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val songCount: Int
)

@Dao
interface PlaylistDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun createPlaylist(playlist: PlaylistEntity): Long

    @Update
    suspend fun updatePlaylist(playlist: PlaylistEntity)

    @Query("UPDATE playlists SET name = :name, updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun renamePlaylist(playlistId: Long, name: String, updatedAt: Long = System.currentTimeMillis())

    @Delete
    suspend fun deletePlaylist(playlist: PlaylistEntity)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylistById(playlistId: Long)

    @Query("""
        WITH p_counts AS (
            SELECT ps.playlistId, COUNT(*) AS songCount
            FROM playlist_songs ps
            INNER JOIN songs s ON ps.songId = s.id
            INNER JOIN videos v ON s.mediaId = v.mediaId AND s.bvid = v.bvid
            WHERE v.isInvalid = 0 AND s.isDeleted = 0
            GROUP BY ps.playlistId
        )
        SELECT p.*, COALESCE(pc.songCount, 0) AS songCount
        FROM playlists p
        LEFT JOIN p_counts pc ON pc.playlistId = p.id
        ORDER BY p.updatedAt DESC
    """)
    fun getAllPlaylistsWithCount(): Flow<List<PlaylistWithCount>>

    @Query("SELECT * FROM playlists")
    suspend fun getAllPlaylistsOnce(): List<PlaylistEntity>

    @Query("SELECT * FROM playlists WHERE name = :name LIMIT 1")
    suspend fun findPlaylistByName(name: String): PlaylistEntity?

    @Query("SELECT * FROM playlist_songs")
    suspend fun getAllPlaylistSongJoinsOnce(): List<PlaylistSongJoin>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addSongToPlaylist(join: PlaylistSongJoin)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addSongsToPlaylist(joins: List<PlaylistSongJoin>)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun removeSongFromPlaylist(playlistId: Long, songId: Long)

    @Query("UPDATE playlist_songs SET sortOrder = :sortOrder WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun updateSongSortOrder(playlistId: Long, songId: Long, sortOrder: Int)

    @Query("""
        SELECT 
            s.id, s.mediaId, s.bvid, s.pageNum, s.cid, s.partTitle, s.duration,
            s.cleanSongName, s.cleanArtist, s.language,
            s.isManuallyEdited, s.duplicateGroupId, s.isStarred,
            s.hasVocalVariants, s.offVocalPageNum, s.onVocalPageNum,
            v.title AS videoTitle, v.coverUrl AS videoCoverUrl,
            v.upperName, v.pageCount, v.favTime, v.lastSyncTime AS videoLastSyncTime,
            s.minCategoryName
        FROM songs s
        INNER JOIN videos v ON s.mediaId = v.mediaId AND s.bvid = v.bvid
        INNER JOIN playlist_songs ps ON s.id = ps.songId
        WHERE v.isInvalid = 0 AND s.isDeleted = 0 AND ps.playlistId = :playlistId
        ORDER BY ps.sortOrder ASC, ps.addedAt DESC
    """)
    fun getSongsInPlaylist(playlistId: Long): Flow<List<SongItem>>
}
