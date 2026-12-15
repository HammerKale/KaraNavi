package com.karanavi.app.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.karanavi.app.data.db.entity.SongEntity
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.data.db.model.SongWithCategories
import kotlinx.coroutines.flow.Flow

data class BvidSongCount(
    val bvid: String,
    val songCount: Int
)

@Dao
interface SongDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSongs(songs: List<SongEntity>): List<Long>

    @Update
    suspend fun updateSong(song: SongEntity)

    @Update
    suspend fun updateSongs(songs: List<SongEntity>)

    @Query("SELECT * FROM songs")
    suspend fun getAllSongsOnce(): List<SongEntity>

    @Query("SELECT * FROM songs WHERE mediaId = :mediaId")
    suspend fun getAllSongsByMediaIdOnce(mediaId: Long): List<SongEntity>

    @Query("SELECT * FROM songs WHERE mediaId = :mediaId AND isDeleted = 0")
    suspend fun getActiveSongsByMediaIdOnce(mediaId: Long): List<SongEntity>

    @Query("SELECT * FROM songs WHERE mediaId = :mediaId AND isDeleted = 1")
    suspend fun getDeletedSongsByMediaIdOnce(mediaId: Long): List<SongEntity>

    @Query("UPDATE songs SET isStarred = :isStarred WHERE id = :songId")
    suspend fun updateStarred(songId: Long, isStarred: Boolean)

    @Query("SELECT * FROM songs WHERE id = :id LIMIT 1")
    suspend fun getSongById(id: Long): SongEntity?

    @Query("SELECT * FROM songs WHERE mediaId = :mediaId AND bvid = :bvid ORDER BY pageNum ASC")
    fun getSongsByBvid(mediaId: Long, bvid: String): Flow<List<SongEntity>>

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
        INNER JOIN favorite_folders f ON s.mediaId = f.mediaId
        WHERE v.isInvalid = 0 AND s.isDeleted = 0
        ORDER BY v.favTime DESC, s.pageNum ASC
    """)
    fun getAllSongItems(): Flow<List<SongItem>>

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
        WHERE s.mediaId = :mediaId AND v.isInvalid = 0 AND s.isDeleted = 0
        ORDER BY v.favTime DESC, s.pageNum ASC
    """)
    fun getSongItemsByMediaId(mediaId: Long): Flow<List<SongItem>>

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
        INNER JOIN favorite_folders f ON s.mediaId = f.mediaId
        WHERE v.isInvalid = 0 AND s.isDeleted = 0
          AND (
               s.cleanSongName LIKE '%' || :query || '%'
               OR s.cleanArtist LIKE '%' || :query || '%'
               OR s.partTitle LIKE '%' || :query || '%'
               OR v.title LIKE '%' || :query || '%'
               OR v.upperName LIKE '%' || :query || '%'
          )
        ORDER BY v.favTime DESC, s.pageNum ASC
    """)
    fun searchSongs(query: String): Flow<List<SongItem>>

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
        INNER JOIN favorite_folders f ON s.mediaId = f.mediaId
        WHERE v.isInvalid = 0 AND s.isDeleted = 0 AND s.isStarred = 1
        ORDER BY v.favTime DESC, s.pageNum ASC
    """)
    fun getStarredSongs(): Flow<List<SongItem>>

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
        INNER JOIN song_categories sc ON s.id = sc.songId
        WHERE v.isInvalid = 0 AND s.isDeleted = 0 AND sc.categoryId = :categoryId
        ORDER BY v.favTime DESC, s.pageNum ASC
    """)
    fun getSongsByCategoryId(categoryId: Long): Flow<List<SongItem>>

    @Query("""
        SELECT DISTINCT
            s.id, s.mediaId, s.bvid, s.pageNum, s.cid, s.partTitle, s.duration,
            s.cleanSongName, s.cleanArtist, s.language,
            s.isManuallyEdited, s.duplicateGroupId, s.isStarred,
            s.hasVocalVariants, s.offVocalPageNum, s.onVocalPageNum,
            v.title AS videoTitle, v.coverUrl AS videoCoverUrl,
            v.upperName, v.pageCount, v.favTime, v.lastSyncTime AS videoLastSyncTime,
            s.minCategoryName
        FROM songs s
        INNER JOIN videos v ON s.mediaId = v.mediaId AND s.bvid = v.bvid
        INNER JOIN song_categories sc ON s.id = sc.songId
        WHERE v.isInvalid = 0 AND s.isDeleted = 0 AND sc.categoryId IN (:categoryIds)
        ORDER BY v.favTime DESC, s.pageNum ASC
    """)
    fun getSongsByCategoryIds(categoryIds: List<Long>): Flow<List<SongItem>>

    @Query("SELECT * FROM songs WHERE id IN (:songIds)")
    suspend fun getSongsByIds(songIds: List<Long>): List<SongEntity>

    @Query("UPDATE songs SET language = :language, isManuallyEdited = 1 WHERE id IN (:songIds)")
    suspend fun updateSongsLanguage(songIds: List<Long>, language: String)

    @Query("UPDATE songs SET cleanArtist = :artist, isManuallyEdited = 1 WHERE id IN (:songIds)")
    suspend fun updateSongsArtist(songIds: List<Long>, artist: String)

    @Query("UPDATE songs SET isStarred = :isStarred WHERE id IN (:songIds)")
    suspend fun updateSongsStarred(songIds: List<Long>, isStarred: Boolean)

    @Query("UPDATE songs SET duplicateGroupId = NULL WHERE id IN (:songIds)")
    suspend fun clearDuplicateGroupForSongs(songIds: List<Long>)

    @Query("UPDATE songs SET duplicateGroupId = NULL WHERE mediaId = :mediaId AND duplicateGroupId IS NOT NULL")
    suspend fun clearAllDuplicateGroups(mediaId: Long)

    @Query("UPDATE songs SET isDeleted = 1, deletedAt = :deletedAt, duplicateGroupId = NULL WHERE id IN (:songIds)")
    suspend fun softDeleteSongsByIds(songIds: List<Long>, deletedAt: Long)

    @Query("UPDATE songs SET isDeleted = 0, deletedAt = 0, duplicateGroupId = NULL WHERE id IN (:songIds)")
    suspend fun restoreSongsByIds(songIds: List<Long>)

    @Query("UPDATE songs SET isDeleted = 0, deletedAt = 0, duplicateGroupId = NULL WHERE mediaId = :mediaId AND isDeleted = 1")
    suspend fun restoreAllDeletedSongsForFolder(mediaId: Long)

    @Query("DELETE FROM songs WHERE id IN (:songIds)")
    suspend fun deleteSongsByIds(songIds: List<Long>)

    @Query("DELETE FROM songs WHERE mediaId = :mediaId AND isDeleted = 1")
    suspend fun deleteAllSoftDeletedSongsForFolder(mediaId: Long)

    @Query("DELETE FROM songs WHERE mediaId = :mediaId AND bvid = :bvid")
    suspend fun deleteSongsByBvid(mediaId: Long, bvid: String)

    @Query("""
        DELETE FROM songs
        WHERE mediaId = :mediaId
          AND (
              isDeleted = 1
              OR (id NOT IN (SELECT songId FROM playlist_songs)
                  AND id NOT IN (SELECT songId FROM play_history))
          )
    """)
    suspend fun deleteUnreferencedSongsByMediaId(mediaId: Long)

    @Query("SELECT bvid, COUNT(*) AS songCount FROM songs WHERE mediaId = :mediaId GROUP BY bvid")
    suspend fun getSongCountsByBvidOnce(mediaId: Long): List<BvidSongCount>

    @Query("DELETE FROM songs WHERE mediaId = :mediaId AND bvid = :bvid AND isManuallyEdited = 0 AND isDeleted = 0 AND pageNum NOT IN (:validPageNums)")
    suspend fun deleteObsoletePagesForVideo(mediaId: Long, bvid: String, validPageNums: List<Int>)

    @Query("DELETE FROM songs WHERE mediaId = :mediaId AND bvid = :bvid AND isManuallyEdited = 0 AND isDeleted = 0")
    suspend fun deleteNonManualSongsForVideo(mediaId: Long, bvid: String)

    @Query("UPDATE songs SET duplicateGroupId = :groupId WHERE id = :songId")
    suspend fun updateDuplicateGroupId(songId: Long, groupId: Int?)

    @Query("""
        UPDATE songs SET minCategoryName = (
            SELECT c.name FROM categories c
            INNER JOIN song_categories sc ON c.id = sc.categoryId
            WHERE sc.songId = songs.id AND c.type = 'ip'
            ORDER BY c.parentId DESC, c.id DESC LIMIT 1
        )
        WHERE id IN (:songIds)
    """)
    suspend fun refreshMinCategoryNameForSongs(songIds: List<Long>)

    @Query("""
        UPDATE songs SET minCategoryName = (
            SELECT c.name FROM categories c
            INNER JOIN song_categories sc ON c.id = sc.categoryId
            WHERE sc.songId = songs.id AND c.type = 'ip'
            ORDER BY c.parentId DESC, c.id DESC LIMIT 1
        )
        WHERE mediaId = :mediaId
    """)
    suspend fun refreshMinCategoryNameForMedia(mediaId: Long)

    @Query("""
        UPDATE songs SET minCategoryName = (
            SELECT c.name FROM categories c
            INNER JOIN song_categories sc ON c.id = sc.categoryId
            WHERE sc.songId = songs.id AND c.type = 'ip'
            ORDER BY c.parentId DESC, c.id DESC LIMIT 1
        )
        WHERE id IN (SELECT songId FROM song_categories WHERE categoryId = :categoryId)
    """)
    suspend fun refreshMinCategoryNameForCategory(categoryId: Long)

    @Query("""
        SELECT
            s.id, s.mediaId, s.bvid, s.pageNum, s.cid, s.partTitle, s.duration,
            s.cleanSongName, s.cleanArtist, s.language,
            s.isManuallyEdited, s.duplicateGroupId, s.isStarred,
            s.hasVocalVariants, s.offVocalPageNum, s.onVocalPageNum,
            v.title AS videoTitle, v.coverUrl AS videoCoverUrl,
            v.upperName, v.pageCount, v.favTime, v.lastSyncTime AS videoLastSyncTime,
            NULL AS minCategoryName
        FROM songs s
        INNER JOIN videos v ON s.mediaId = v.mediaId AND s.bvid = v.bvid
        WHERE s.mediaId = :mediaId
          AND v.isInvalid = 0
          AND s.isDeleted = 0
          AND NOT EXISTS (SELECT 1 FROM song_categories sc WHERE sc.songId = s.id)
        ORDER BY v.favTime DESC, s.pageNum ASC
    """)
    fun getUncategorizedSongsByMediaId(mediaId: Long): Flow<List<SongItem>>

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
        WHERE s.mediaId = :mediaId AND v.isInvalid = 0 AND s.isDeleted = 0 AND s.duplicateGroupId IS NOT NULL
        ORDER BY s.duplicateGroupId ASC, v.favTime DESC
    """)
    fun getDuplicateSongsByMediaId(mediaId: Long): Flow<List<SongItem>>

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
        WHERE s.mediaId = :mediaId AND v.isInvalid = 0 AND s.isDeleted = 1
        ORDER BY s.deletedAt DESC, v.favTime DESC, s.pageNum ASC
    """)
    fun getDeletedSongsByMediaId(mediaId: Long): Flow<List<SongItem>>

    @Query("SELECT COUNT(*) FROM songs WHERE isDeleted = 0")
    fun getTotalSongCount(): Flow<Int>

    @Query("""
        SELECT COUNT(*) FROM songs
        WHERE mediaId = :mediaId AND bvid = :bvid AND isDeleted = 0 AND id NOT IN (:excludingIds)
    """)
    suspend fun countRemainingActiveSongsForBvid(
        mediaId: Long,
        bvid: String,
        excludingIds: List<Long>
    ): Int

    @Query("""
        SELECT bvid, COUNT(*) AS songCount
        FROM songs
        WHERE mediaId = :mediaId AND bvid IN (:bvids) AND isDeleted = 0
        GROUP BY bvid
    """)
    suspend fun getActiveSongCountsForBvidsOnce(mediaId: Long, bvids: List<String>): List<BvidSongCount>

    @Transaction
    @Query("SELECT * FROM songs WHERE id = :songId")
    suspend fun getSongWithCategories(songId: Long): SongWithCategories?
}
