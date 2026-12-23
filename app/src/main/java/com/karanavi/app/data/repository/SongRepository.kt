package com.karanavi.app.data.repository

import androidx.room.withTransaction
import com.karanavi.app.data.db.AppDatabase
import com.karanavi.app.data.db.dao.PendingRemovalVideoItem
import com.karanavi.app.data.db.entity.SongEntity
import com.karanavi.app.data.db.entity.VideoEntity
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.domain.dedup.DuplicateGroupAssigner
import com.karanavi.app.domain.dedup.DuplicateKeyItem
import com.karanavi.app.domain.model.VideoPageInfo
import com.karanavi.app.domain.sync.FavoriteRemoteGateway
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * 曲目核心仓储：负责歌曲多维查询、标星/编辑/批量操作、回收站、待确认移除视频及重复组决策。
 */
class SongRepository(
    private val db: AppDatabase,
    private val preferencesStore: AppPreferencesStore? = null,
    private val favoriteGateway: FavoriteRemoteGateway? = null
) {
    private val videoDao = db.videoDao()
    private val songDao = db.songDao()
    private val categoryDao = db.categoryDao()

    fun getAllDedupedSongs(): Flow<List<SongItem>> = songDao.getAllSongItems()
        .map { songs -> AllFoldersAggregator.deduplicateSongsAcrossFolders(songs) }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()

    fun getAllSongs(): Flow<List<SongItem>> = songDao.getAllSongItems().distinctUntilChanged()

    fun getSongsForFolder(folderId: Long): Flow<List<SongItem>> = when {
        folderId == AppPreferencesStore.NO_FOLDER_ID -> flowOf(emptyList())
        folderId == AppPreferencesStore.ALL_FOLDERS_ID -> getAllDedupedSongs()
        else -> songDao.getSongItemsByMediaId(folderId).distinctUntilChanged()
    }

    fun getSongsByCategoryIds(categoryIds: List<Long>): Flow<List<SongItem>> =
        if (categoryIds.isEmpty()) flowOf(emptyList())
        else songDao.getSongsByCategoryIds(categoryIds).distinctUntilChanged()

    fun getUncategorizedSongsForFolder(folderId: Long): Flow<List<SongItem>> =
        if (folderId > 0L) songDao.getUncategorizedSongsByMediaId(folderId).distinctUntilChanged() else flowOf(emptyList())

    fun getDuplicateSongsForFolder(folderId: Long): Flow<List<SongItem>> =
        if (folderId > 0L) songDao.getDuplicateSongsByMediaId(folderId).distinctUntilChanged() else flowOf(emptyList())

    fun getPendingRemovalVideosForFolder(folderId: Long): Flow<List<PendingRemovalVideoItem>> =
        if (folderId > 0L) videoDao.getPendingRemovalVideosByMediaId(folderId).distinctUntilChanged() else flowOf(emptyList())

    suspend fun keepPendingRemovalVideo(mediaId: Long, bvid: String) = withContext(Dispatchers.IO) {
        videoDao.clearPendingRemoval(mediaId, listOf(bvid))
        preferencesStore?.markIgnoredRemovals(mediaId, listOf(bvid))
    }

    suspend fun keepAllPendingRemovalVideos(mediaId: Long) = withContext(Dispatchers.IO) {
        if (mediaId > 0L) {
            val pendingBvids = videoDao.getVideosByMediaIdOnce(mediaId)
                .filter { it.pendingRemovalReview }
                .map { it.bvid }
            videoDao.clearAllPendingRemoval(mediaId)
            preferencesStore?.markIgnoredRemovals(mediaId, pendingBvids)
        }
    }

    suspend fun removePendingRemovalVideo(mediaId: Long, bvid: String) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val video = videoDao.getVideoByBvid(mediaId, bvid)
            if (video != null && DuplicateGroupAssigner.isInvalidPlaceholderTitle(video.title)) {
                songDao.deleteSongsByBvid(mediaId, bvid)
                videoDao.markVideoDismissedInvalid(mediaId, bvid)
            } else {
                videoDao.deleteVideosByBvids(mediaId, listOf(bvid))
            }
        }
        preferencesStore?.unmarkIgnoredRemovals(mediaId, listOf(bvid))
    }

    suspend fun toggleStarred(songId: Long, currentStarred: Boolean) {
        withContext(Dispatchers.IO) {
            songDao.updateStarred(songId, !currentStarred)
        }
    }

    suspend fun deleteSong(songId: Long) {
        withContext(Dispatchers.IO) {
            songDao.softDeleteSongsByIds(listOf(songId), System.currentTimeMillis())
        }
    }

    suspend fun deleteSongs(songIds: List<Long>) {
        if (songIds.isEmpty()) return
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            songIds.chunked(500).forEach { chunk ->
                songDao.softDeleteSongsByIds(chunk, now)
            }
        }
    }

    fun getTrashSongsForFolder(mediaId: Long): Flow<List<SongItem>> =
        if (mediaId > 0L) songDao.getDeletedSongsByMediaId(mediaId).distinctUntilChanged() else flowOf(emptyList())

    suspend fun restoreTrashSong(songId: Long) = withContext(Dispatchers.IO) {
        songDao.restoreSongsByIds(listOf(songId))
    }

    suspend fun restoreAllTrashSongs(mediaId: Long) = withContext(Dispatchers.IO) {
        if (mediaId > 0L) songDao.restoreAllDeletedSongsForFolder(mediaId)
    }

    suspend fun allowResyncTrashSong(songId: Long) = withContext(Dispatchers.IO) {
        songDao.deleteSongsByIds(listOf(songId))
    }

    suspend fun allowResyncAllTrashSongs(mediaId: Long) = withContext(Dispatchers.IO) {
        if (mediaId > 0L) songDao.deleteAllSoftDeletedSongsForFolder(mediaId)
    }

    suspend fun updateSongDetails(
        songId: Long,
        songName: String,
        artist: String?,
        language: String,
        categoryIds: List<Long>
    ) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val song = songDao.getSongById(songId) ?: return@withTransaction
            val updated = song.copy(
                cleanSongName = songName.trim(),
                cleanArtist = artist?.trim()?.ifBlank { null },
                language = language,
                isManuallyEdited = true
            )
            songDao.updateSong(updated)
            categoryDao.updateSongCategories(songId, categoryIds)
            songDao.refreshMinCategoryNameForSongs(listOf(songId))
        }
    }

    suspend fun fetchVideoPages(bvid: String): List<VideoPageInfo> = withContext(Dispatchers.IO) {
        val trimmed = bvid.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()
        favoriteGateway?.fetchVideoPages(trimmed).orEmpty()
    }

    suspend fun updateVocalPageBinding(
        songId: Long,
        offVocalPageNum: Int,
        onVocalPageNum: Int,
        fetchedPageCount: Int = 0
    ) = withContext(Dispatchers.IO) {
        if (offVocalPageNum <= 0 || onVocalPageNum <= 0 || offVocalPageNum == onVocalPageNum) return@withContext
        db.withTransaction {
            val song = songDao.getSongById(songId) ?: return@withTransaction
            val updated = song.copy(
                hasVocalVariants = true,
                offVocalPageNum = offVocalPageNum,
                onVocalPageNum = onVocalPageNum,
                isManuallyEdited = true
            )
            songDao.updateSong(updated)
            val video = videoDao.getVideoByBvid(song.mediaId, song.bvid)
            val maxPage = maxOf(fetchedPageCount, offVocalPageNum, onVocalPageNum)
            if (video != null && maxPage > video.pageCount) {
                videoDao.upsertVideo(video.copy(pageCount = maxPage))
            }
        }
    }

    suspend fun batchSwapSongAndArtist(songIds: List<Long>): Int = withContext(Dispatchers.IO) {
        if (songIds.isEmpty()) return@withContext 0
        db.withTransaction {
            val songs = songIds.chunked(500).flatMap { songDao.getSongsByIds(it) }
            val toUpdate = ArrayList<SongEntity>(songs.size)
            songs.forEach { song ->
                val currentArtist = song.cleanArtist?.trim()
                if (!currentArtist.isNullOrEmpty()) {
                    toUpdate.add(
                        song.copy(
                            cleanSongName = currentArtist,
                            cleanArtist = song.cleanSongName.trim(),
                            isManuallyEdited = true
                        )
                    )
                }
            }
            if (toUpdate.isNotEmpty()) {
                songDao.updateSongs(toUpdate)
            }
            toUpdate.size
        }
    }

    suspend fun batchUpdateCategoriesAndLanguage(
        songIds: List<Long>,
        categoryIds: List<Long>,
        replaceCategories: Boolean,
        language: String?
    ) = withContext(Dispatchers.IO) {
        if (songIds.isEmpty()) return@withContext
        db.withTransaction {
            if (replaceCategories || categoryIds.isNotEmpty()) {
                categoryDao.batchUpdateCategories(songIds, categoryIds, replaceCategories)
                songIds.chunked(500).forEach { chunk ->
                    songDao.refreshMinCategoryNameForSongs(chunk)
                }
            }
            if (!language.isNullOrBlank()) {
                songIds.chunked(500).forEach { chunk ->
                    songDao.updateSongsLanguage(chunk, language)
                }
            }
        }
    }

    suspend fun renameArtistCategory(songIds: List<Long>, newArtistName: String) = withContext(Dispatchers.IO) {
        val trimmed = newArtistName.trim()
        if (trimmed.isEmpty() || songIds.isEmpty()) return@withContext
        db.withTransaction {
            songIds.chunked(500).forEach { chunk ->
                songDao.updateSongsArtist(chunk, trimmed)
            }
        }
    }

    suspend fun resolveDuplicateGroup(keepIds: List<Long>, discardIds: List<Long>) =
        withContext(Dispatchers.IO) {
            db.withTransaction {
                if (keepIds.isNotEmpty()) {
                    keepIds.chunked(500).forEach { chunk ->
                        songDao.clearDuplicateGroupForSongs(chunk)
                    }
                }
                if (discardIds.isNotEmpty()) {
                    val discardedSongs = discardIds.chunked(500).flatMap { songDao.getSongsByIds(it) }
                    val invalidSongIds = mutableListOf<Long>()
                    val normalSongIds = mutableListOf<Long>()
                    val invalidVideosToMute = linkedSetOf<Pair<Long, String>>()

                    val videoMap = HashMap<Pair<Long, String>, VideoEntity>()
                    discardedSongs.groupBy { it.mediaId }.forEach { (mId, songsInMedia) ->
                        songsInMedia.map { it.bvid }.distinct().chunked(500).forEach { bvidChunk ->
                            videoDao.getVideosByBvids(mId, bvidChunk).forEach { v ->
                                videoMap[v.mediaId to v.bvid] = v
                            }
                        }
                    }

                    for (song in discardedSongs) {
                        val key = song.mediaId to song.bvid
                        val video = videoMap[key]
                        val isInvalidSong = (video != null && DuplicateGroupAssigner.isInvalidPlaceholderTitle(video.title)) ||
                            DuplicateGroupAssigner.isInvalidPlaceholderTitle(song.cleanSongName.ifBlank { song.partTitle })
                        if (isInvalidSong) {
                            invalidSongIds.add(song.id)
                            invalidVideosToMute.add(key)
                        } else {
                            normalSongIds.add(song.id)
                        }
                    }

                    if (normalSongIds.isNotEmpty()) {
                        val now = System.currentTimeMillis()
                        normalSongIds.chunked(500).forEach { chunk ->
                            songDao.softDeleteSongsByIds(chunk, now)
                        }
                    }

                    if (invalidSongIds.isNotEmpty()) {
                        invalidSongIds.chunked(500).forEach { chunk ->
                            songDao.deleteSongsByIds(chunk)
                        }
                    }
                    for ((mId, bvid) in invalidVideosToMute) {
                        songDao.deleteSongsByBvid(mId, bvid)
                        videoDao.markVideoDismissedInvalid(mId, bvid)
                    }
                }
            }
        }

    suspend fun ignoreAllDuplicates(mediaId: Long) = withContext(Dispatchers.IO) {
        if (mediaId > 0L) songDao.clearAllDuplicateGroups(mediaId)
    }

    internal suspend fun reconcileLibraryDuplicates(mediaId: Long, touchedSongIds: Set<Long>) {
        if (touchedSongIds.isEmpty()) return
        val allSongs = songDao.getActiveSongsByMediaIdOnce(mediaId)
        val reconciledGroupIds = DuplicateGroupAssigner.reconcileGroupIds(
            items = allSongs.map { DuplicateKeyItem(it.cleanSongName, it.partTitle) },
            existingGroupIds = allSongs.map { it.duplicateGroupId },
            touchedFlags = allSongs.map { touchedSongIds.contains(it.id) }
        )
        val changed = ArrayList<SongEntity>()
        allSongs.forEachIndexed { idx, song ->
            val newGroupId = reconciledGroupIds[idx]
            if (song.duplicateGroupId != newGroupId) {
                changed.add(song.copy(duplicateGroupId = newGroupId))
            }
        }
        if (changed.isNotEmpty()) {
            songDao.updateSongs(changed)
        }
    }
}
