package com.karanavi.app.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.karanavi.app.data.db.entity.TagEntity
import com.karanavi.app.data.db.entity.VideoEntity
import kotlinx.coroutines.flow.Flow

data class PendingRemovalVideoItem(
    val bvid: String,
    val title: String,
    val upperName: String,
    val coverUrl: String,
    val totalDuration: Int,
    val pageCount: Int,
    val mediaId: Long,
    val songCount: Int
)

@Dao
interface VideoDao {
    /**
     * 使用 Upsert 避免 REPLACE 触发外键 CASCADE 删除关联歌曲与用户编辑数据
     */
    @Upsert
    suspend fun upsertVideos(videos: List<VideoEntity>)

    @Upsert
    suspend fun upsertVideo(video: VideoEntity)

    @Query("SELECT * FROM videos WHERE mediaId = :mediaId AND isInvalid = 0 ORDER BY favTime DESC")
    fun getVideosByMediaId(mediaId: Long): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE mediaId = :mediaId")
    suspend fun getVideosByMediaIdOnce(mediaId: Long): List<VideoEntity>

    @Query("SELECT * FROM videos")
    suspend fun getAllVideosOnce(): List<VideoEntity>

    @Query("SELECT * FROM videos")
    fun getAllVideosFlow(): Flow<List<VideoEntity>>

    @Query("""
        SELECT v.bvid, v.title, v.upperName, v.coverUrl, v.totalDuration, v.pageCount, v.mediaId,
               COUNT(s.id) AS songCount
        FROM videos v
        LEFT JOIN songs s ON s.mediaId = v.mediaId AND s.bvid = v.bvid AND s.isDeleted = 0
        WHERE v.pendingRemovalReview = 1 AND v.isInvalid = 0 AND v.mediaId = :mediaId
        GROUP BY v.mediaId, v.bvid
        ORDER BY v.favTime DESC
    """)
    fun getPendingRemovalVideosByMediaId(mediaId: Long): Flow<List<PendingRemovalVideoItem>>

    @Query("UPDATE videos SET pendingRemovalReview = 1 WHERE mediaId = :mediaId AND bvid IN (:bvids)")
    suspend fun markVideosPendingRemoval(mediaId: Long, bvids: List<String>)

    @Query("UPDATE videos SET isInvalid = 1, pendingRemovalReview = 0 WHERE mediaId = :mediaId AND bvid = :bvid")
    suspend fun markVideoDismissedInvalid(mediaId: Long, bvid: String)

    @Query("UPDATE videos SET pendingRemovalReview = 0 WHERE mediaId = :mediaId AND pendingRemovalReview = 1 AND bvid IN (:bvids)")
    suspend fun clearPendingRemoval(mediaId: Long, bvids: List<String>)

    @Query("UPDATE videos SET pendingRemovalReview = 0 WHERE mediaId = :mediaId AND pendingRemovalReview = 1")
    suspend fun clearAllPendingRemoval(mediaId: Long)

    @Query("DELETE FROM videos WHERE mediaId = :mediaId AND bvid IN (:bvids)")
    suspend fun deleteVideosByBvids(mediaId: Long, bvids: List<String>)

    @Query("DELETE FROM videos WHERE mediaId = :mediaId")
    suspend fun deleteVideosByMediaId(mediaId: Long)

    @Query("""
        DELETE FROM videos
        WHERE mediaId = :mediaId
          AND bvid NOT IN (SELECT DISTINCT bvid FROM songs WHERE mediaId = :mediaId)
    """)
    suspend fun deleteVideosWithoutSongsByMediaId(mediaId: Long)

    @Query("UPDATE videos SET lastSyncTime = 0 WHERE mediaId = :mediaId")
    suspend fun resetLastSyncTimeByMediaId(mediaId: Long)

    @Query("UPDATE videos SET lastSyncTime = :timestamp WHERE mediaId = :mediaId AND bvid IN (:bvids)")
    suspend fun updateVideoSyncTimestamp(mediaId: Long, bvids: List<String>, timestamp: Long)

    @Query("SELECT * FROM videos WHERE mediaId = :mediaId AND bvid = :bvid LIMIT 1")
    suspend fun getVideoByBvid(mediaId: Long, bvid: String): VideoEntity?

    @Query("SELECT * FROM videos WHERE mediaId = :mediaId AND bvid IN (:bvids)")
    suspend fun getVideosByBvids(mediaId: Long, bvids: List<String>): List<VideoEntity>

    @Query("SELECT bvid FROM videos WHERE mediaId = :mediaId")
    suspend fun getAllBvids(mediaId: Long): List<String>

    @Query("""
        SELECT v.mediaId
        FROM videos v
        INNER JOIN favorite_folders f ON v.mediaId = f.mediaId
        WHERE v.bvid = :bvid AND v.isInvalid = 0
    """)
    suspend fun getMediaIdsContainingBvidOnce(bvid: String): List<Long>

    @Query("SELECT COUNT(*) FROM videos WHERE mediaId = :mediaId")
    fun getVideoCount(mediaId: Long): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTags(tags: List<TagEntity>)

    @Query("DELETE FROM tags WHERE mediaId = :mediaId AND bvid IN (:bvids)")
    suspend fun deleteTagsForBvids(mediaId: Long, bvids: List<String>)

    @Query("SELECT * FROM tags WHERE mediaId = :mediaId AND bvid = :bvid")
    suspend fun getTagsByBvid(mediaId: Long, bvid: String): List<TagEntity>

    @Query("SELECT * FROM tags WHERE mediaId = :mediaId")
    suspend fun getTagsByMediaIdOnce(mediaId: Long): List<TagEntity>

    @Query("SELECT * FROM tags")
    suspend fun getAllTagsOnce(): List<TagEntity>
}
