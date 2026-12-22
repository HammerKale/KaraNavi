package com.karanavi.app.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.karanavi.app.data.db.entity.PlayHistoryEntity
import com.karanavi.app.data.db.model.SongItem
import kotlinx.coroutines.flow.Flow

data class PlayedSongTimestamp(
    val songId: Long,
    val playedAt: Long
)

@Dao
interface PlayHistoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun recordPlay(history: PlayHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun recordPlays(histories: List<PlayHistoryEntity>)

    @Query("DELETE FROM play_history WHERE songId = :songId")
    suspend fun deleteBySongId(songId: Long)

    suspend fun recordPlayDedup(songId: Long) {
        recordPlay(PlayHistoryEntity(songId = songId))
    }

    @Query("""
        SELECT 
            s.id, s.mediaId, s.bvid, s.pageNum, s.cid, s.partTitle, s.duration,
            s.cleanSongName, s.cleanArtist, s.language,
            s.isManuallyEdited, s.duplicateGroupId, s.isStarred,
            s.hasVocalVariants, s.offVocalPageNum, s.onVocalPageNum,
            v.title AS videoTitle, v.coverUrl AS videoCoverUrl,
            v.upperName, v.pageCount, v.favTime, v.lastSyncTime AS videoLastSyncTime,
            s.minCategoryName
        FROM play_history h
        INNER JOIN songs s ON h.songId = s.id
        INNER JOIN videos v ON s.mediaId = v.mediaId AND s.bvid = v.bvid
        WHERE v.isInvalid = 0 AND s.isDeleted = 0
        ORDER BY h.playedAt DESC
        LIMIT :limit
    """)
    fun getRecentPlayedSongs(limit: Int = 100): Flow<List<SongItem>>

    @Query("SELECT songId, playedAt FROM play_history ORDER BY playedAt DESC LIMIT :limit")
    fun getRecentPlayedTimestamps(limit: Int = 100): Flow<List<PlayedSongTimestamp>>

    @Query("SELECT * FROM play_history ORDER BY playedAt DESC")
    suspend fun getAllHistoryOnce(): List<PlayHistoryEntity>

    @Query("DELETE FROM play_history")
    suspend fun clearHistory()
}
