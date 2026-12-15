package com.karanavi.app.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.karanavi.app.data.db.entity.FavoriteFolderEntity
import kotlinx.coroutines.flow.Flow

data class FolderWithStats(
    val mediaId: Long,
    val title: String,
    val creatorName: String,
    val creatorMid: Long,
    val remoteMediaCount: Int,
    val lastSyncTime: Long,
    val createdAt: Long,
    val videoCount: Int,
    val songCount: Int,
    val trashCount: Int = 0
)

@Dao
interface FavoriteFolderDao {
    @Upsert
    suspend fun upsertFolder(folder: FavoriteFolderEntity)

    @Query("SELECT * FROM favorite_folders WHERE mediaId = :mediaId LIMIT 1")
    suspend fun getFolderById(mediaId: Long): FavoriteFolderEntity?

    @Query("SELECT * FROM favorite_folders ORDER BY createdAt ASC")
    suspend fun getAllFoldersOnce(): List<FavoriteFolderEntity>

    @Query("SELECT mediaId FROM favorite_folders ORDER BY createdAt ASC")
    fun getAllFolderIdsFlow(): Flow<List<Long>>

    @Query("""
        WITH v_stats AS (
            SELECT mediaId, COUNT(*) AS videoCount
            FROM videos
            WHERE isInvalid = 0
            GROUP BY mediaId
        ),
        s_stats AS (
            SELECT
                s.mediaId,
                SUM(CASE WHEN s.isDeleted = 0 THEN 1 ELSE 0 END) AS songCount,
                SUM(CASE WHEN s.isDeleted = 1 THEN 1 ELSE 0 END) AS trashCount
            FROM songs s
            INNER JOIN videos v ON s.mediaId = v.mediaId AND s.bvid = v.bvid
            WHERE v.isInvalid = 0
            GROUP BY s.mediaId
        )
        SELECT
            f.mediaId,
            f.title,
            f.creatorName,
            f.creatorMid,
            f.remoteMediaCount,
            f.lastSyncTime,
            f.createdAt,
            COALESCE(vs.videoCount, 0) AS videoCount,
            COALESCE(ss.songCount, 0) AS songCount,
            COALESCE(ss.trashCount, 0) AS trashCount
        FROM favorite_folders f
        LEFT JOIN v_stats vs ON vs.mediaId = f.mediaId
        LEFT JOIN s_stats ss ON ss.mediaId = f.mediaId
        ORDER BY f.createdAt ASC
    """)
    fun getAllFoldersWithStats(): Flow<List<FolderWithStats>>

    @Query("UPDATE favorite_folders SET lastSyncTime = :syncTime WHERE mediaId = :mediaId")
    suspend fun updateLastSyncTime(mediaId: Long, syncTime: Long)

    @Query("UPDATE favorite_folders SET lastSyncTime = 0, remoteMediaCount = 0 WHERE mediaId = :mediaId")
    suspend fun resetFolderSyncStats(mediaId: Long)

    @Query("DELETE FROM favorite_folders WHERE mediaId = :mediaId")
    suspend fun deleteFolderById(mediaId: Long)
}
