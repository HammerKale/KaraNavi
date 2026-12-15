package com.karanavi.app.data.repository

import android.util.Log
import androidx.room.withTransaction
import com.karanavi.app.data.api.ApiClient
import com.karanavi.app.data.api.BiliPassportClient
import com.karanavi.app.data.api.BiliPlayUrlResolver
import com.karanavi.app.data.api.BiliSearchClient
import com.karanavi.app.data.api.BiliSearchVideoItem
import com.karanavi.app.data.api.BilibiliApi
import com.karanavi.app.data.api.ai.AiBatchCleaner
import com.karanavi.app.data.api.ai.AiCleanedSong
import com.karanavi.app.data.api.ai.SongToClean
import com.karanavi.app.data.api.model.FavFolderInfo
import com.karanavi.app.data.api.model.FavMediaItem
import com.karanavi.app.data.api.model.FavUpper
import com.karanavi.app.data.api.model.VideoPageItem
import com.karanavi.app.data.db.AppDatabase
import com.karanavi.app.data.db.dao.CategoryWithCount
import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.data.db.dao.PendingRemovalVideoItem
import com.karanavi.app.data.db.dao.PlaylistWithCount
import com.karanavi.app.data.db.entity.CategoryEntity
import com.karanavi.app.data.db.entity.FavoriteFolderEntity
import com.karanavi.app.data.db.entity.PlayHistoryEntity
import com.karanavi.app.data.db.entity.PlaylistEntity
import com.karanavi.app.data.db.entity.PlaylistSongJoin
import com.karanavi.app.data.db.entity.SongCategoryJoin
import com.karanavi.app.data.db.entity.SongEntity
import com.karanavi.app.data.db.entity.TagEntity
import com.karanavi.app.data.db.entity.VideoEntity
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.domain.classifier.ArtistExtractor
import com.karanavi.app.domain.classifier.IdolmasterCatalog
import com.karanavi.app.domain.classifier.IdolmasterMatchResult
import com.karanavi.app.domain.classifier.LanguageClassifier
import com.karanavi.app.domain.classifier.ParsedSongResult
import com.karanavi.app.domain.classifier.VocalSplitDetector
import com.karanavi.app.domain.dedup.AllFoldersAggregator
import com.karanavi.app.domain.dedup.DuplicateGroupAssigner
import com.karanavi.app.domain.dedup.DuplicateKeyItem
import com.karanavi.app.domain.model.SongLanguage
import com.karanavi.app.domain.sync.ExistingVideoSnapshot
import com.karanavi.app.domain.sync.FetchedVideoData
import com.karanavi.app.domain.sync.LibraryExportBundle
import com.karanavi.app.domain.sync.SyncAiConfig
import com.karanavi.app.domain.sync.SyncPipeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

data class AiConfig(
    val apiKey: String = "",
    val baseUrl: String = UserPreferencesRepository.DEFAULT_AI_BASE_URL,
    val model: String = UserPreferencesRepository.DEFAULT_AI_MODEL
)

data class SyncState(
    val isSyncing: Boolean = false,
    val current: Int = 0,
    val total: Int = 0,
    val message: String = "",
    val error: String? = null
)

data class LocalRecleanResult(
    val folderCount: Int,
    val totalSongs: Int,
    val updatedCount: Int,
    val skippedManualCount: Int,
    val catalogDirectHitCount: Int,
    val aiCalledCount: Int,
    val aiSuccessCount: Int,
    val lastAiError: String? = null
)

data class AccountFavFolder(
    val id: Long,
    val title: String,
    val mediaCount: Int,
    val isPrivate: Boolean,
    val creatorName: String,
    val creatorMid: Long,
    val coverUrl: String = "",
    val isCollected: Boolean = false
) {
    fun toFavFolderInfo(): FavFolderInfo = FavFolderInfo(
        id = id,
        title = title,
        mediaCount = mediaCount,
        upper = com.karanavi.app.data.api.model.FavUpper(
            mid = creatorMid,
            name = creatorName
        ),
        cover = coverUrl
    )
}

data class AccountFavFoldersResult(
    val created: List<AccountFavFolder>,
    val collected: List<AccountFavFolder>
)

data class ImportResult(
    val totalVideos: Int,
    val totalSongs: Int,
    val insertedCount: Int,
    val updatedCount: Int,
    val skippedManualCount: Int
)

data class PromptBatch(
    val batchIndex: Int,
    val totalBatches: Int,
    val itemCount: Int,
    val promptText: String
)

data class ManualLlmPromptSummary(
    val totalSongs: Int,
    val skippedCount: Int,
    val candidateCount: Int,
    val batches: List<PromptBatch>,
    val fullExportText: String
)

data class ManualAiImportResult(
    val totalParsedCount: Int,
    val appliedCount: Int,
    val skippedManualCount: Int,
    val unmatchedCount: Int
)

data class RemoteFavDealResult(
    val succeededCount: Int = 0,
    val failedCount: Int = 0,
    val skippedMultiPartCount: Int = 0,
    val authExpired: Boolean = false,
    val errorMessage: String? = null
)

data class BiliVideoPreviewData(
    val item: BiliSearchVideoItem,
    val aid: Long,
    val title: String,
    val upperName: String,
    val upperMid: Long,
    val coverUrl: String,
    val totalDuration: Int,
    val description: String,
    val pages: List<VideoPageItem>,
    val tags: List<String>,
    val vocalSplit: ParsedSongResult?,
    val cleanSongName: String,
    val existingFolderIds: Set<Long>
)

class FavoriteRepository(
    private val db: AppDatabase,
    private val api: BilibiliApi = ApiClient.bilibiliApi,
    private val catalogProvider: () -> IdolmasterCatalog? = { null },
    private val onPossibleAuthError: (suspend () -> Unit)? = null,
    private val onCookieExpired: (() -> Unit)? = null
) {
    companion object {
        private const val TAG = "KaraNaviSync"

        private val _globalSyncState = MutableStateFlow(SyncState())
        val globalSyncState = _globalSyncState.asStateFlow()
        private val syncRunning = AtomicBoolean(false)

        /**
         * 解析用户输入的收藏夹链接或ID
         * 支持:
         * - https://www.bilibili.com/medialist/detail/ml123456789
         * - https://www.bilibili.com/medialist/play/ml123456789
         * - ml123456789
         * - 123456789
         */
        fun parseMediaId(input: String): Long? = SyncPipeline.parseMediaId(input)
    }

    private val folderDao = db.favoriteFolderDao()
    private val videoDao = db.videoDao()
    private val songDao = db.songDao()
    private val categoryDao = db.categoryDao()
    private val playlistDao = db.playlistDao()
    private val playHistoryDao = db.playHistoryDao()

    val syncState = globalSyncState

    fun clearSyncFeedback() {
        _globalSyncState.update { state ->
            if (state.isSyncing) state else SyncState()
        }
    }

    // ===== 收藏夹管理与跨收藏夹汇总 =====
    fun getAllFoldersWithStats(): Flow<List<FolderWithStats>> =
        folderDao.getAllFoldersWithStats().distinctUntilChanged()

    fun getAllFolderIdsFlow(): Flow<List<Long>> =
        folderDao.getAllFolderIdsFlow().distinctUntilChanged()

    suspend fun ensureLegacyFolderIfNeeded(mediaId: Long) = withContext(Dispatchers.IO) {
        if (mediaId <= 0L) return@withContext
        val existing = folderDao.getFolderById(mediaId)
        if (existing == null) {
            folderDao.upsertFolder(
                FavoriteFolderEntity(
                    mediaId = mediaId,
                    title = "收藏夹ml$mediaId"
                )
            )
        }
    }

    suspend fun getAllFoldersOnce(): List<FavoriteFolderEntity> = withContext(Dispatchers.IO) {
        folderDao.getAllFoldersOnce()
    }

    suspend fun previewFavoriteFolder(mediaInput: String): Result<FavFolderInfo> =
        withContext(Dispatchers.IO) {
            val mediaId = parseMediaId(mediaInput)
                ?: return@withContext Result.failure(IllegalArgumentException("无法识别该收藏夹链接或编号"))
            runCatching {
                SyncPipeline.fetchFavoriteFolderPreview(api, mediaId)
            }
        }

    /**
     * 拉取当前登录 B 站账号创建的收藏夹（含私密）与订阅的公开收藏夹列表
     */
    suspend fun fetchAccountFavoriteFolders(
        knownMid: Long = 0L,
        knownUserName: String = ""
    ): Result<AccountFavFoldersResult> = withContext(Dispatchers.IO) {
        runCatching {
            val navResp = api.getNavInfo()
            val nav = navResp.data
            if (navResp.code != 0 || nav == null || !nav.isLogin || nav.mid <= 0L) {
                error("登录态已失效或未登录，请先在设置页重新登录Bilibili账号")
            }
            val mid = knownMid.takeIf { it > 0L } ?: nav.mid
            val selfName = nav.uname.trim().ifBlank { knownUserName.trim().ifBlank { "UID $mid" } }

            val createdResp = api.getCreatedFavFolders(upMid = mid)
            if (createdResp.code != 0) {
                error(createdResp.message.ifBlank { "获取自建收藏夹失败 (code=${createdResp.code})" })
            }
            val createdList = createdResp.data?.list.orEmpty().map { item ->
                AccountFavFolder(
                    id = item.id,
                    title = item.title.trim().ifBlank { "收藏夹ml${item.id}" },
                    mediaCount = item.mediaCount,
                    isPrivate = item.isPrivate,
                    creatorName = item.upper?.name?.trim()?.ifBlank { selfName } ?: selfName,
                    creatorMid = item.upper?.mid?.takeIf { it > 0L } ?: mid,
                    coverUrl = item.cover.trim(),
                    isCollected = false
                )
            }

            val collectedList = mutableListOf<AccountFavFolder>()
            val seenIds = createdList.map { it.id }.toMutableSet()
            var page = 1
            var hasMore = true
            while (hasMore && page <= 5) {
                val resp = runCatching { api.getCollectedFavFolders(upMid = mid, pageNum = page, pageSize = 20) }
                    .getOrNull() ?: break
                if (resp.code != 0) break
                val items = resp.data?.list.orEmpty()
                for (item in items) {
                    // type == 11 为标准收藏夹（可使用 x/v3/fav/resource/list 同步），过滤掉视频合集等其他类型
                    if (item.type != 11 || item.id <= 0L || !seenIds.add(item.id)) continue
                    collectedList.add(
                        AccountFavFolder(
                            id = item.id,
                            title = item.title.trim().ifBlank { "收藏夹ml${item.id}" },
                            mediaCount = item.mediaCount,
                            isPrivate = false,
                            creatorName = item.upper?.name?.trim().orEmpty(),
                            creatorMid = item.upper?.mid ?: item.mid,
                            coverUrl = item.cover.trim(),
                            isCollected = true
                        )
                    )
                }
                hasMore = resp.data?.hasMore == true && items.isNotEmpty()
                page++
            }

            AccountFavFoldersResult(
                created = createdList,
                collected = collectedList
            )
        }
    }

    suspend fun upsertFolderFromInfo(info: FavFolderInfo, updateSyncTime: Long? = null) =
        withContext(Dispatchers.IO) {
            val existing = folderDao.getFolderById(info.id)
            val resolvedTitle = info.title.trim().ifBlank {
                existing?.title?.takeIf { it.isNotBlank() } ?: "收藏夹ml${info.id}"
            }
            val resolvedCreator = info.upper?.name?.trim()?.takeIf { it.isNotEmpty() }
                ?: existing?.creatorName.orEmpty()
            val resolvedMid = info.upper?.mid?.takeIf { it > 0L }
                ?: existing?.creatorMid ?: 0L
            val resolvedCount = info.mediaCount.takeIf { it >= 0 }
                ?: existing?.remoteMediaCount ?: 0

            folderDao.upsertFolder(
                FavoriteFolderEntity(
                    mediaId = info.id,
                    title = resolvedTitle,
                    creatorName = resolvedCreator,
                    creatorMid = resolvedMid,
                    remoteMediaCount = resolvedCount,
                    lastSyncTime = updateSyncTime ?: existing?.lastSyncTime ?: 0L,
                    createdAt = existing?.createdAt ?: System.currentTimeMillis()
                )
            )
        }

    suspend fun clearFolderCache(mediaId: Long) = withContext(Dispatchers.IO) {
        db.withTransaction {
            videoDao.deleteVideosByMediaId(mediaId)
            categoryDao.deleteCategoriesByMediaId(mediaId)
            folderDao.resetFolderSyncStats(mediaId)
        }
    }

    suspend fun deleteFolder(
        mediaId: Long,
        deletePlaylistsAndHistory: Boolean = false
    ) = withContext(Dispatchers.IO) {
        db.withTransaction {
            if (deletePlaylistsAndHistory) {
                videoDao.deleteVideosByMediaId(mediaId)
            } else {
                // 仅删除未被自建歌单或点歌历史引用的曲目与视频；保留下来的视频重置 lastSyncTime=0，
                // 避免后续重新添加同一收藏夹时跳过其余分P的同步，同时保留原 songId 不破坏歌单与历史。
                songDao.deleteUnreferencedSongsByMediaId(mediaId)
                videoDao.deleteVideosWithoutSongsByMediaId(mediaId)
                videoDao.resetLastSyncTimeByMediaId(mediaId)
            }
            categoryDao.deleteCategoriesByMediaId(mediaId)
            folderDao.deleteFolderById(mediaId)
        }
    }

    fun getAllDedupedSongs(): Flow<List<SongItem>> = songDao.getAllSongItems()
        .map { songs -> AllFoldersAggregator.deduplicateSongsAcrossFolders(songs) }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()

    // ===== 歌曲查询与编辑（支持单收藏夹与「全部收藏夹」汇总视图） =====
    fun getAllSongs(): Flow<List<SongItem>> = songDao.getAllSongItems().distinctUntilChanged()

    fun getSongsForFolder(folderId: Long): Flow<List<SongItem>> = when {
        folderId == UserPreferencesRepository.NO_FOLDER_ID -> flowOf(emptyList())
        folderId == UserPreferencesRepository.ALL_FOLDERS_ID -> getAllDedupedSongs()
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
    }

    suspend fun keepAllPendingRemovalVideos(mediaId: Long) = withContext(Dispatchers.IO) {
        if (mediaId > 0L) videoDao.clearAllPendingRemoval(mediaId)
    }

    suspend fun removePendingRemovalVideo(mediaId: Long, bvid: String) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val video = videoDao.getVideoByBvid(mediaId, bvid)
            if (video != null && DuplicateGroupAssigner.isInvalidPlaceholderTitle(video.title)) {
                // 失效视频保留屏蔽占位记录（isInvalid = 1）并清除歌曲，后续同步遇到同 bvid 失效视频不再重新出现
                songDao.deleteSongsByBvid(mediaId, bvid)
                videoDao.markVideoDismissedInvalid(mediaId, bvid)
            } else {
                videoDao.deleteVideosByBvids(mediaId, listOf(bvid))
            }
        }
    }

    fun getCategoriesWithCountForFolder(folderId: Long): Flow<List<CategoryWithCount>> =
        if (folderId > 0L) categoryDao.getCategoriesWithCountByMediaId(folderId).distinctUntilChanged() else flowOf(emptyList())

    suspend fun getCategoriesWithCountForFolderOnce(mediaId: Long): List<CategoryWithCount> =
        withContext(Dispatchers.IO) {
            if (mediaId > 0L) categoryDao.getCategoriesWithCountByMediaIdOnce(mediaId) else emptyList()
        }

    fun getAllCategoriesFlow(): Flow<List<CategoryEntity>> = categoryDao.getAllCategoriesFlow().distinctUntilChanged()

    fun getAllSongCategoryJoinsFlow(): Flow<List<SongCategoryJoin>> = categoryDao.getAllSongCategoryJoinsFlow().distinctUntilChanged()

    suspend fun getCategoryIdsForSong(songId: Long): List<Long> =
        withContext(Dispatchers.IO) { categoryDao.getCategoryIdsForSongOnce(songId) }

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

    suspend fun createIpCategory(mediaId: Long, name: String, parentId: Long? = null): Long = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        val existing = categoryDao.findByNameAndParent(mediaId, cleanName, parentId)
        existing?.id ?: categoryDao.insertCategory(
            CategoryEntity(mediaId = mediaId, name = cleanName, type = "ip", parentId = parentId)
        )
    }

    suspend fun mergeCategories(sourceIds: List<Long>, targetId: Long, targetName: String? = null) =
        withContext(Dispatchers.IO) {
            db.withTransaction {
                val mediaId = categoryDao.getCategoryById(targetId)?.mediaId
                categoryDao.mergeCategories(sourceIds, targetId, targetName)
                if (mediaId != null) {
                    songDao.refreshMinCategoryNameForMedia(mediaId)
                }
            }
        }

    suspend fun renameIpCategory(categoryId: Long, newName: String) = withContext(Dispatchers.IO) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return@withContext
        db.withTransaction {
            val current = categoryDao.getCategoryById(categoryId) ?: return@withTransaction
            if (current.name == trimmed) return@withTransaction

            val existingSibling = categoryDao.findByNameAndParent(current.mediaId, trimmed, current.parentId)
            if (existingSibling != null && existingSibling.id != categoryId) {
                // 同级已存在同名分类时，直接合并过去，避免产生两个同名分类
                categoryDao.mergeCategories(
                    sourceIds = listOf(categoryId, existingSibling.id),
                    targetId = existingSibling.id,
                    targetName = trimmed
                )
                songDao.refreshMinCategoryNameForMedia(current.mediaId)
            } else {
                categoryDao.renameCategory(categoryId, trimmed)
                categoryDao.lockCategoryJoinsAsManual(categoryId)
                songDao.refreshMinCategoryNameForCategory(categoryId)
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

    /**
     * 将旧库中落在根目录的高达子条目（如「机动战士Z高达」「机动战士高达G之复国运动」）自动收纳到「机动战士高达」母条目下，
     * 并刷新其播出时间顺序 sortOrder（不改写已嵌套子条目的用户自定义名称）。
     */
    suspend fun reconcileGundamHierarchy(mediaId: Long) = withContext(Dispatchers.IO) {
        if (mediaId <= 0L) return@withContext
        val allCats = categoryDao.getCategoriesByMediaIdOnce(mediaId)
        if (allCats.isEmpty()) return@withContext

        val orphanGundamSubs = allCats.filter { cat ->
            cat.parentId == null &&
                cat.type == "ip" &&
                com.karanavi.app.domain.classifier.IpClassifier.resolveGundamSubSeries(cat.name) != null
        }

        val existingRoot = allCats.firstOrNull {
            it.parentId == null && it.type == "ip" && it.name == "机动战士高达"
        }

        val hasSameNameDuplicates = run {
            val ipCats = allCats.filter { it.type == "ip" }
            val hasSiblingDup = ipCats
                .groupingBy { it.parentId to it.name.trim().lowercase(java.util.Locale.ROOT) }
                .eachCount()
                .any { it.value > 1 }
            if (hasSiblingDup) {
                true
            } else {
                val nestedNames = ipCats.filter { it.parentId != null }
                    .mapTo(HashSet()) { it.name.trim().lowercase(java.util.Locale.ROOT) }
                ipCats.any { it.parentId == null && it.name.trim().lowercase(java.util.Locale.ROOT) in nestedNames }
            }
        }

        if (orphanGundamSubs.isEmpty() && existingRoot == null && !hasSameNameDuplicates) return@withContext

        // 快速路径：无孤立子条目且无同名重复，若所有子条目 sortOrder 已正确则零写入退出
        if (orphanGundamSubs.isEmpty() && !hasSameNameDuplicates && existingRoot != null) {
            val staleOrders = allCats.filter { it.parentId == existingRoot.id }.mapNotNull { child ->
                val order = com.karanavi.app.domain.classifier.IpClassifier.getSubCategoryChronologicalOrder("机动战士高达", child.name)
                if (order != null && child.sortOrder != order) child.id to order else null
            }
            if (staleOrders.isEmpty()) return@withContext
            db.withTransaction {
                for ((catId, order) in staleOrders) {
                    categoryDao.updateCategorySortOrder(catId, order)
                }
            }
            return@withContext
        }

        if (orphanGundamSubs.isEmpty() && existingRoot == null && hasSameNameDuplicates) {
            db.withTransaction {
                deduplicateSameNameCategoriesInternal(mediaId)
            }
            return@withContext
        }

        db.withTransaction {
            var gundamRoot = existingRoot
            if (gundamRoot == null) {
                val rootId = categoryDao.insertCategory(
                    CategoryEntity(mediaId = mediaId, name = "机动战士高达", type = "ip", parentId = null, sortOrder = 0)
                )
                gundamRoot = CategoryEntity(id = rootId, mediaId = mediaId, name = "机动战士高达", type = "ip", parentId = null, sortOrder = 0)
            }

            val root = gundamRoot
            val existingChildren = allCats.filter { it.parentId == root.id }.toMutableList()

            for (orphan in orphanGundamSubs) {
                val (canonicalName, order) = com.karanavi.app.domain.classifier.IpClassifier.resolveGundamSubSeries(orphan.name)
                    ?: continue
                val matchedChild = existingChildren.firstOrNull { child ->
                    child.name.equals(canonicalName, ignoreCase = true) ||
                        child.name.equals(orphan.name, ignoreCase = true) ||
                        com.karanavi.app.domain.classifier.IpClassifier.resolveGundamSubSeries(child.name)?.first == canonicalName
                }
                if (matchedChild != null) {
                    categoryDao.mergeCategories(
                        sourceIds = listOf(orphan.id, matchedChild.id),
                        targetId = matchedChild.id,
                        targetName = matchedChild.name
                    )
                    categoryDao.updateCategorySortOrder(matchedChild.id, order)
                } else {
                    categoryDao.updateCategoryParent(orphan.id, root.id)
                    categoryDao.updateCategorySortOrder(orphan.id, order)
                    categoryDao.copySongJoinsAsManual(orphan.id, root.id)
                    existingChildren.add(orphan.copy(parentId = root.id, sortOrder = order))
                }
            }

            // 同步刷新已有高达子条目的播出顺序权重，并清理同收藏夹内潜在同名重复分类
            val finalChildren = categoryDao.getCategoriesByMediaIdOnce(mediaId).filter { it.parentId == root.id }
            for (child in finalChildren) {
                val order = com.karanavi.app.domain.classifier.IpClassifier.getSubCategoryChronologicalOrder("机动战士高达", child.name)
                if (order != null && child.sortOrder != order) {
                    categoryDao.updateCategorySortOrder(child.id, order)
                }
            }
            deduplicateSameNameCategoriesInternal(mediaId)
            songDao.refreshMinCategoryNameForMedia(mediaId)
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

                    // 正常曲目（含重复组全部删除或剔除的多余版本）：软删除进回收站并屏蔽后续同步
                    if (normalSongIds.isNotEmpty()) {
                        val now = System.currentTimeMillis()
                        normalSongIds.chunked(500).forEach { chunk ->
                            songDao.softDeleteSongsByIds(chunk, now)
                        }
                    }

                    // 已失效视频：物理清歌并后台静默屏蔽（不占回收站）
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

    // ===== 歌单与播放历史 =====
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

    fun getRecentHistory(limit: Int = 100): Flow<List<SongItem>> =
        playHistoryDao.getRecentPlayedSongs(limit).distinctUntilChanged()

    suspend fun recordPlayHistory(songId: Long) = withContext(Dispatchers.IO) {
        playHistoryDao.recordPlayDedup(songId)
    }

    suspend fun deletePlayHistory(songId: Long) = withContext(Dispatchers.IO) {
        playHistoryDao.deleteBySongId(songId)
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        playHistoryDao.clearHistory()
    }

    suspend fun countRemainingActiveSongsForBvid(
        mediaId: Long,
        bvid: String,
        excludingSongIds: List<Long>
    ): Int = withContext(Dispatchers.IO) {
        if (mediaId <= 0L || bvid.isBlank()) return@withContext 0
        val safeExclude = excludingSongIds.ifEmpty { listOf(-1L) }
        songDao.countRemainingActiveSongsForBvid(mediaId, bvid, safeExclude)
    }

    /**
     * 按视频维度过滤可安全从 B 站原收藏夹移出的 bvid 列表：
     * 仅当某视频下所有有效分P曲目都在本次删除范围内时才允许移出，避免误删多P合集中的其余歌曲。
     */
    suspend fun partitionRemovableBvids(
        mediaId: Long,
        targetSongs: List<SongItem>
    ): Pair<List<String>, Int> = withContext(Dispatchers.IO) {
        if (mediaId <= 0L || targetSongs.isEmpty()) return@withContext emptyList<String>() to 0
        val deletingCountByBvid = targetSongs
            .filter { it.mediaId == mediaId && it.bvid.isNotBlank() }
            .groupingBy { it.bvid }
            .eachCount()
        if (deletingCountByBvid.isEmpty()) return@withContext emptyList<String>() to 0

        val totalActiveByBvid = HashMap<String, Int>(deletingCountByBvid.size)
        deletingCountByBvid.keys.toList().chunked(500).forEach { chunk ->
            songDao.getActiveSongCountsForBvidsOnce(mediaId, chunk).forEach { row ->
                totalActiveByBvid[row.bvid] = row.songCount
            }
        }

        val safeBvids = ArrayList<String>(deletingCountByBvid.size)
        var skippedMultiPart = 0
        for ((bvid, delCount) in deletingCountByBvid) {
            val activeTotal = totalActiveByBvid[bvid] ?: 0
            if (delCount >= activeTotal) {
                safeBvids.add(bvid)
            } else {
                skippedMultiPart++
            }
        }
        safeBvids to skippedMultiPart
    }

    suspend fun removeVideosFromRemoteFavorite(
        mediaId: Long,
        bvids: List<String>,
        skippedMultiPartCount: Int = 0
    ): RemoteFavDealResult = withContext(Dispatchers.IO) {
        val uniqueBvids = bvids.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (mediaId <= 0L || uniqueBvids.isEmpty()) {
            return@withContext RemoteFavDealResult(skippedMultiPartCount = skippedMultiPartCount)
        }
        val csrf = BiliPassportClient.extractCsrfToken(ApiClient.cookieHeader)
        if (csrf.isNullOrBlank()) {
            return@withContext RemoteFavDealResult(
                failedCount = uniqueBvids.size,
                skippedMultiPartCount = skippedMultiPartCount,
                errorMessage = "当前Cookie缺少bili_jct，无法修改Bilibili收藏夹"
            )
        }

        var succeeded = 0
        var failed = 0
        var lastError: String? = null
        for (bvid in uniqueBvids) {
            val aid = BiliPlayUrlResolver.bv2av(bvid)
            if (aid == null || aid <= 0L) {
                failed++
                lastError = "无法解析视频编号 ($bvid)"
                continue
            }
            val outcome = runCatching {
                api.dealFavoriteResource(
                    aid = aid,
                    type = 2,
                    delMediaIds = mediaId.toString(),
                    csrf = csrf
                )
            }
            val resp = outcome.getOrNull()
            if (resp != null && resp.code == 0) {
                succeeded++
            } else if (resp != null && (resp.code == -101 || resp.code == -111)) {
                onCookieExpired?.invoke()
                return@withContext RemoteFavDealResult(
                    succeededCount = succeeded,
                    failedCount = uniqueBvids.size - succeeded,
                    skippedMultiPartCount = skippedMultiPartCount,
                    authExpired = true,
                    errorMessage = "Bilibili登录已过期，请重新扫码登录"
                )
            } else {
                failed++
                lastError = resp?.message?.ifBlank { "错误码 ${resp.code}" }
                    ?: outcome.exceptionOrNull()?.message
                    ?: "网络请求失败"
            }
        }
        RemoteFavDealResult(
            succeededCount = succeeded,
            failedCount = failed,
            skippedMultiPartCount = skippedMultiPartCount,
            errorMessage = lastError
        )
    }

    suspend fun searchBiliKaraokeVideos(query: String): Result<List<BiliSearchVideoItem>> =
        BiliSearchClient.searchKaraokeVideos(api = api, rawQuery = query, limit = 10)

    suspend fun fetchVideoPreviewDetail(item: BiliSearchVideoItem): Result<BiliVideoPreviewData> =
        withContext(Dispatchers.IO) {
            runCatching {
                val bundleResp = runCatching { api.getVideoViewDetailBundle(item.bvid) }.getOrNull()
                val viewData = bundleResp?.data?.view?.takeIf { bundleResp.code == 0 }
                    ?: api.getVideoDetail(item.bvid).let { resp ->
                        if (resp.code == 0 && resp.data != null) resp.data!!
                        else error(resp.message.ifBlank { "获取视频详情失败 (code=${resp.code})" })
                    }
                val tags = bundleResp?.data?.tags.orEmpty()
                    .map { it.tagName.trim() }
                    .filter { it.isNotEmpty() }
                val rawPages = viewData.pages.orEmpty()
                val pages = rawPages.ifEmpty {
                    listOf(
                        VideoPageItem(
                            cid = 0L,
                            page = 1,
                            part = viewData.title.ifBlank { item.title },
                            duration = viewData.duration.takeIf { it > 0 } ?: item.durationSeconds
                        )
                    )
                }
                val resolvedTitle = viewData.title.ifBlank { item.title }
                val resolvedAid = viewData.aid.takeIf { it > 0L }
                    ?: item.aid.takeIf { it > 0L }
                    ?: BiliPlayUrlResolver.bv2av(item.bvid)
                    ?: 0L
                val vocalSplit = VocalSplitDetector.parsePages(resolvedTitle, pages).firstOrNull()
                val resolvedUpperName = viewData.owner?.name?.ifBlank { item.author } ?: item.author
                val cleanName = ArtistExtractor.extract(
                    rawTitle = resolvedTitle,
                    videoTitle = resolvedTitle,
                    tags = tags,
                    upperName = resolvedUpperName
                ).songName.ifBlank { resolvedTitle }
                val existingFolderIds = videoDao.getMediaIdsContainingBvidOnce(item.bvid).toSet()

                BiliVideoPreviewData(
                    item = item,
                    aid = resolvedAid,
                    title = resolvedTitle,
                    upperName = resolvedUpperName,
                    upperMid = viewData.owner?.mid ?: 0L,
                    coverUrl = viewData.pic.ifBlank { item.coverUrl },
                    totalDuration = viewData.duration.takeIf { it > 0 } ?: item.durationSeconds,
                    description = viewData.desc,
                    pages = pages,
                    tags = tags,
                    vocalSplit = vocalSplit,
                    cleanSongName = cleanName,
                    existingFolderIds = existingFolderIds
                )
            }
        }

    /**
     * 一键收藏到本人指定的 B 站收藏夹，并将该单条视频清洗写入本地对应收藏夹曲库（不重扫整个收藏夹）。
     */
    suspend fun collectAndImportVideoToFolder(
        mediaId: Long,
        preview: BiliVideoPreviewData
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            require(mediaId > 0L) { "无效的目标收藏夹" }
            val csrf = BiliPassportClient.extractCsrfToken(ApiClient.cookieHeader)
                ?: error("当前未登录或Cookie缺少bili_jct，请重新登录Bilibili")
            val aid = preview.aid.takeIf { it > 0L }
                ?: BiliPlayUrlResolver.bv2av(preview.item.bvid)
                ?: error("无法解析该视频的av编号")

            val dealResp = api.dealFavoriteResource(
                aid = aid,
                type = 2,
                addMediaIds = mediaId.toString(),
                csrf = csrf
            )
            if (dealResp.code == -101 || dealResp.code == -111) {
                onCookieExpired?.invoke()
                error("Bilibili登录已过期，请重新扫码登录")
            }
            if (dealResp.code != 0) {
                error(dealResp.message.ifBlank { "收藏失败 (code=${dealResp.code})" })
            }

            val nowSec = System.currentTimeMillis() / 1000L
            val fetched = FetchedVideoData(
                media = FavMediaItem(
                    id = aid,
                    title = preview.title,
                    cover = preview.coverUrl,
                    intro = preview.description,
                    page = preview.pages.size.coerceAtLeast(1),
                    duration = preview.totalDuration,
                    upper = FavUpper(mid = preview.upperMid, name = preview.upperName),
                    bvid = preview.item.bvid,
                    fav_time = nowSec
                ),
                pages = preview.pages,
                tags = preview.tags
            )

            val existingSongsByKey = songDao.getAllSongsByMediaIdOnce(mediaId)
                .associateBy { it.bvid to it.pageNum }
            val manualKeys = existingSongsByKey.filterValues { it.isManuallyEdited }.keys
            val result = SyncPipeline.processFetchedVideos(
                mediaId = mediaId,
                fetchedVideos = listOf(fetched),
                catalog = catalogProvider(),
                aiConfig = SyncAiConfig(),
                manualOverrideKeys = manualKeys,
                skipDuplicateDetection = true,
                collectTraces = false
            )

            val syncNow = System.currentTimeMillis()
            db.withTransaction {
                persistExportBundleInternal(
                    bundle = result.bundle,
                    targetMediaId = mediaId,
                    existingSongsByKey = existingSongsByKey,
                    reconcileFullLibraryDuplicates = true,
                    syncTimestamp = syncNow
                )
                persistVideoTags(mediaId, listOf(fetched))
            }
            result.bundle.songs.size
        }
    }

    suspend fun clearDatabase() = withContext(Dispatchers.IO) {
        db.clearAllTables()
    }

    // ===== 收藏夹并发增量同步 =====
    suspend fun syncFavoriteBatch(mediaIds: List<Long>, aiConfig: AiConfig = AiConfig()) = withContext(Dispatchers.IO) {
        val uniqueIds = mediaIds.filter { it > 0L }.distinct()
        if (uniqueIds.isEmpty()) return@withContext
        if (uniqueIds.size == 1) {
            syncFavorites(uniqueIds.first(), aiConfig)
            return@withContext
        }
        if (!syncRunning.compareAndSet(false, true)) return@withContext

        try {
            var successCount = 0
            val failedNames = mutableListOf<String>()

            uniqueIds.forEachIndexed { idx, mediaId ->
                val folderTitle = folderDao.getFolderById(mediaId)?.title?.takeIf { it.isNotBlank() } ?: "ml$mediaId"
                val prefix = "[${idx + 1}/${uniqueIds.size} $folderTitle] "
                val result = syncSingleFolderInternal(mediaId, aiConfig, progressPrefix = prefix)
                if (result.isSuccess) {
                    successCount++
                } else {
                    failedNames.add(folderTitle)
                }
            }

            _globalSyncState.value = if (failedNames.isEmpty()) {
                SyncState(
                    isSyncing = false,
                    current = uniqueIds.size,
                    total = uniqueIds.size,
                    message = "批量同步完成：共完成 $successCount 个收藏夹"
                )
            } else {
                SyncState(
                    isSyncing = false,
                    current = successCount,
                    total = uniqueIds.size,
                    error = "批量同步完成（成功 $successCount / 失败 ${failedNames.size}：${failedNames.joinToString("、")}）"
                )
            }
        } finally {
            syncRunning.set(false)
        }
    }

    suspend fun syncFavorites(mediaId: Long, aiConfig: AiConfig = AiConfig()) = withContext(Dispatchers.IO) {
        if (!syncRunning.compareAndSet(false, true)) return@withContext
        try {
            val result = syncSingleFolderInternal(mediaId, aiConfig, progressPrefix = "")
            result.fold(
                onSuccess = { (count, completionMessage) ->
                    _globalSyncState.value = SyncState(
                        isSyncing = false,
                        current = count,
                        total = count,
                        message = completionMessage
                    )
                },
                onFailure = { e ->
                    Log.e(TAG, "syncFavorites error: ${e.message}", e)
                    _globalSyncState.value = SyncState(
                        isSyncing = false,
                        error = "同步出错: ${e.message}"
                    )
                    if (ApiClient.cookieHeader.isNotBlank()) {
                        runCatching { onPossibleAuthError?.invoke() }
                    }
                }
            )
        } finally {
            syncRunning.set(false)
        }
    }

    private suspend fun syncSingleFolderInternal(
        mediaId: Long,
        aiConfig: AiConfig,
        progressPrefix: String
    ): Result<Pair<Int, String>> {
        _globalSyncState.value = SyncState(
            isSyncing = true,
            current = 0,
            total = 0,
            message = "${progressPrefix}正在拉取收藏夹列表..."
        )

        return runCatching {
            val songCountsByBvid = songDao.getSongCountsByBvidOnce(mediaId).associate { it.bvid to it.songCount }
            val localVideos = videoDao.getVideosByMediaIdOnce(mediaId)
            val currentlyPendingBvids = localVideos
                .filter { it.pendingRemovalReview }
                .mapTo(HashSet()) { it.bvid }
            val localSnapshots = localVideos.associate { v ->
                v.bvid to ExistingVideoSnapshot(
                    bvid = v.bvid,
                    title = v.title,
                    pageCount = v.pageCount,
                    totalDuration = v.totalDuration,
                    songCount = if (v.lastSyncTime <= 0L) 0 else (songCountsByBvid[v.bvid] ?: 0),
                    mediaId = v.mediaId,
                    isInvalid = v.isInvalid
                )
            }

            val listResult = SyncPipeline.fetchAllFavoriteMediasWithMeta(
                api = api,
                mediaId = mediaId,
                onProgress = { current, total, msg ->
                    _globalSyncState.value = SyncState(
                        isSyncing = true,
                        current = current,
                        total = total,
                        message = "$progressPrefix$msg"
                    )
                }
            )

            val syncNow = System.currentTimeMillis()
            val resolvedFolderInfo = listResult.folderInfo ?: FavFolderInfo(
                id = mediaId,
                mediaCount = listResult.reportedTotalCount
            )
            upsertFolderFromInfo(resolvedFolderInfo, updateSyncTime = syncNow)

            val remoteMedias = listResult.medias
            val diff = SyncPipeline.classifyFavoriteDiff(
                remoteMedias = remoteMedias,
                localSnapshots = localSnapshots,
                targetMediaId = mediaId
            )

            // 仅清除原本确实处于 pendingRemovalReview 状态的远端活跃视频，避免 0 变更同步无谓触发 videos 写表与全库失效
            if (currentlyPendingBvids.isNotEmpty()) {
                val activeValidToClear = (diff.unchangedMedias + diff.changedOrNewMedias)
                    .filter { !isInvalidRemoteMedia(it) && it.bvid in currentlyPendingBvids }
                    .map { it.bvid }
                activeValidToClear.chunked(500).forEach { chunk ->
                    videoDao.clearPendingRemoval(mediaId, chunk)
                }
            }

            // 仅当收藏夹拉取完整有效时，将已取消收藏的本地视频标记为“待确认”（默认保留，等待用户确认）
            val removedBvids = if (remoteMedias.isNotEmpty() || listResult.reportedTotalCount == 0) {
                diff.removedBvids
            } else {
                emptyList()
            }
            if (removedBvids.isNotEmpty()) {
                db.withTransaction {
                    removedBvids.chunked(500).forEach { chunk ->
                        videoDao.markVideosPendingRemoval(mediaId, chunk)
                    }
                }
            }

            val invalidChangedOrNewBvids = diff.changedOrNewMedias
                .filter { isInvalidRemoteMedia(it) }
                .map { it.bvid }
                .distinct()

            val skippedCount = diff.unchangedMedias.size
            val removedSuffix = if (removedBvids.isNotEmpty()) {
                "，检测到 ${removedBvids.size} 个取消收藏视频待确认"
            } else {
                ""
            }

            if (diff.changedOrNewMedias.isEmpty()) {
                val msg = if (skippedCount > 0) {
                    "同步完成：无新增或改动视频（跳过 $skippedCount 个未变动视频$removedSuffix）"
                } else {
                    "同步完成：收藏夹暂无视频$removedSuffix"
                }
                return@runCatching remoteMedias.size to msg
            }

            val fetchedVideos = SyncPipeline.fetchVideoDetailsForMedias(
                api = api,
                medias = diff.changedOrNewMedias,
                onProgress = { current, total, msg ->
                    _globalSyncState.update {
                        it.copy(
                            isSyncing = true,
                            current = current,
                            total = total,
                            message = "$progressPrefix$msg"
                        )
                    }
                }
            )

            // 加载当前收藏夹已有歌曲，以 (bvid, pageNum) 匹配，确保同步不丢失用户标星、人工改名、歌单与历史
            val existingSongsByKey = songDao.getAllSongsByMediaIdOnce(mediaId).associateBy { it.bvid to it.pageNum }
            val manualKeys = existingSongsByKey
                .filterValues { it.isManuallyEdited }
                .keys

            val catalog = catalogProvider()
            val result = SyncPipeline.processFetchedVideos(
                mediaId = mediaId,
                fetchedVideos = fetchedVideos,
                catalog = catalog,
                aiConfig = SyncAiConfig(
                    apiKey = aiConfig.apiKey,
                    baseUrl = aiConfig.baseUrl,
                    model = aiConfig.model
                ),
                manualOverrideKeys = manualKeys,
                skipDuplicateDetection = true,
                folderInfo = listResult.folderInfo,
                collectTraces = false,
                onAiProgress = { current, total, msg ->
                    _globalSyncState.update {
                        it.copy(
                            isSyncing = true,
                            current = current,
                            total = total,
                            message = "$progressPrefix$msg"
                        )
                    }
                },
                logger = { line -> Log.d(TAG, line) }
            )

            _globalSyncState.update { it.copy(message = "${progressPrefix}正在写入本地曲库...") }
            db.withTransaction {
                persistExportBundleInternal(
                    bundle = result.bundle,
                    targetMediaId = mediaId,
                    existingSongsByKey = existingSongsByKey,
                    reconcileFullLibraryDuplicates = true,
                    syncTimestamp = syncNow
                )
                persistVideoTags(mediaId, fetchedVideos)
                if (invalidChangedOrNewBvids.isNotEmpty()) {
                    invalidChangedOrNewBvids.chunked(500).forEach { chunk ->
                        videoDao.markVideosPendingRemoval(mediaId, chunk)
                    }
                }
            }

            val stats = result.bundle.stats
            val skipSuffix = if (skippedCount > 0) "，跳过 $skippedCount 个未变动视频" else ""
            val hitSuffix = if (result.catalogDirectHitCount > 0) "，曲库直出 ${result.catalogDirectHitCount} 首" else ""
            val completionMessage = when {
                aiConfig.apiKey.isBlank() || aiConfig.baseUrl.isBlank() || aiConfig.model.isBlank() || result.aiCalledCount == 0 ->
                    "本地清洗完成：新增/更新 ${stats.totalSongs} 首曲目$skipSuffix$hitSuffix$removedSuffix"
                result.aiSuccessCount > 0 ->
                    "AI清洗完成：新增/更新 ${stats.totalSongs} 首（AI精洗 ${result.aiSuccessCount} 首$hitSuffix$skipSuffix$removedSuffix）"
                else ->
                    "本地清洗完成：新增/更新 ${stats.totalSongs} 首（AI接口异常: ${result.lastAiError ?: "调用失败"}，已回退本地规则$hitSuffix$skipSuffix$removedSuffix）"
            }

            fetchedVideos.size to completionMessage
        }
    }

    private fun isInvalidRemoteMedia(media: com.karanavi.app.data.api.model.FavMediaItem): Boolean {
        return SyncPipeline.isInvalidRemoteMedia(media)
    }

    /**
     * 从导出 JSON 束增量导入到本地对应收藏夹（不存在则自动注册），保留已有标星、手动编辑、歌单与播放历史
     */
    suspend fun importExportBundle(
        bundle: LibraryExportBundle,
        clearBeforeImport: Boolean = false
    ): ImportResult = withContext(Dispatchers.IO) {
        db.withTransaction {
            if (clearBeforeImport) {
                db.clearAllTables()
            }
            val targetMediaId = bundle.mediaId.takeIf { it > 0L }
                ?: bundle.videos.firstOrNull { it.mediaId > 0L }?.mediaId
                ?: 0L
            val importNow = System.currentTimeMillis()
            if (targetMediaId > 0L) {
                val existingFolder = folderDao.getFolderById(targetMediaId)
                folderDao.upsertFolder(
                    FavoriteFolderEntity(
                        mediaId = targetMediaId,
                        title = bundle.folderTitle.trim().ifBlank {
                            existingFolder?.title?.takeIf { it.isNotBlank() } ?: "收藏夹ml$targetMediaId"
                        },
                        creatorName = bundle.creatorName.trim().ifBlank { existingFolder?.creatorName.orEmpty() },
                        creatorMid = bundle.creatorMid.takeIf { it > 0L } ?: existingFolder?.creatorMid ?: 0L,
                        remoteMediaCount = bundle.folderMediaCount.takeIf { it > 0 }
                            ?: existingFolder?.remoteMediaCount?.takeIf { it > 0 }
                            ?: bundle.videos.size,
                        lastSyncTime = importNow,
                        createdAt = existingFolder?.createdAt ?: importNow
                    )
                )
            }
            val existingSongsByKey = songDao.getAllSongsByMediaIdOnce(targetMediaId).associateBy { it.bvid to it.pageNum }
            persistExportBundleInternal(
                bundle = bundle,
                targetMediaId = targetMediaId,
                existingSongsByKey = existingSongsByKey,
                reconcileFullLibraryDuplicates = false,
                syncTimestamp = importNow
            )
        }
    }

    private suspend fun persistExportBundleInternal(
        bundle: LibraryExportBundle,
        targetMediaId: Long,
        existingSongsByKey: Map<Pair<String, Int>, SongEntity>,
        reconcileFullLibraryDuplicates: Boolean,
        syncTimestamp: Long
    ): ImportResult {
        val videoEntities = bundle.videos.map { v ->
            val resolvedMediaId = targetMediaId.takeIf { it > 0L } ?: v.mediaId
            VideoEntity(
                bvid = v.bvid,
                aid = v.aid,
                title = v.title,
                description = v.description,
                coverUrl = v.coverUrl,
                upperName = v.upperName,
                upperMid = v.upperMid,
                totalDuration = v.totalDuration,
                pageCount = v.pageCount,
                tid = 0,
                tname = "",
                favTime = v.favTime,
                lastSyncTime = syncTimestamp,
                mediaId = resolvedMediaId,
                pendingRemovalReview = false
            )
        }

        // 1. Upsert 视频表，并在内存中比对计算需清理的过时分 P（彻底消除逐视频 DELETE 循环）
        if (videoEntities.isNotEmpty()) {
            videoDao.upsertVideos(videoEntities)
            if (existingSongsByKey.isNotEmpty()) {
                val syncedBvids = videoEntities.mapTo(HashSet(videoEntities.size * 2)) { it.bvid }
                val validKeys = bundle.songs.mapTo(HashSet(bundle.songs.size * 2)) { it.bvid to it.pageNum }
                val obsoleteIds = existingSongsByKey.values
                    .filter {
                        it.bvid in syncedBvids &&
                            !it.isManuallyEdited &&
                            !it.isDeleted &&
                            (it.bvid to it.pageNum) !in validKeys
                    }
                    .map { it.id }
                obsoleteIds.chunked(500).forEach { chunk ->
                    songDao.deleteSongsByIds(chunk)
                }
            }
        }

        val songsToUpdate = mutableListOf<SongEntity>()
        val updateBundleIndices = mutableListOf<Int>()
        val songsToInsert = mutableListOf<SongEntity>()
        val insertBundleIndices = mutableListOf<Int>()
        var skippedManualCount = 0

        bundle.songs.forEachIndexed { idx, record ->
            val existing = existingSongsByKey[record.bvid to record.pageNum]
            if (existing != null && (existing.isManuallyEdited || existing.isDeleted)) {
                skippedManualCount++
                return@forEachIndexed
            }

            val resolvedDupGroupId = if (existing != null) {
                // 已存在的歌曲保持用户解决/忽略状态，不被反复标重
                existing.duplicateGroupId
            } else {
                record.duplicateGroupId
            }

            val entity = SongEntity(
                id = existing?.id ?: 0L,
                mediaId = targetMediaId,
                bvid = record.bvid,
                pageNum = record.pageNum,
                cid = record.cid,
                partTitle = record.partTitle,
                duration = record.duration,
                cleanSongName = record.cleanSongName,
                cleanArtist = record.cleanArtist,
                language = record.language,
                isManuallyEdited = existing?.isManuallyEdited ?: false,
                duplicateGroupId = resolvedDupGroupId,
                isStarred = existing?.isStarred ?: false,
                hasVocalVariants = record.hasVocalVariants,
                offVocalPageNum = record.offVocalPageNum,
                onVocalPageNum = record.onVocalPageNum,
                minCategoryName = existing?.minCategoryName
            )

            if (existing != null && existing.id > 0L) {
                songsToUpdate.add(entity)
                updateBundleIndices.add(idx)
            } else {
                songsToInsert.add(entity)
                insertBundleIndices.add(idx)
            }
        }

        // 2. 分离更新与新增歌曲，拿到所有歌曲对应的准确数据库 ID
        if (songsToUpdate.isNotEmpty()) {
            songDao.updateSongs(songsToUpdate)
        }
        val insertedIds = if (songsToInsert.isNotEmpty()) {
            songDao.insertSongs(songsToInsert)
        } else {
            emptyList()
        }

        val songIdToIpPaths = LinkedHashMap<Long, List<List<String>>>(songsToUpdate.size + songsToInsert.size)
        updateBundleIndices.forEachIndexed { listPos, bundleIdx ->
            songIdToIpPaths[songsToUpdate[listPos].id] = bundle.songs[bundleIdx].ipPaths
        }
        insertBundleIndices.forEachIndexed { listPos, bundleIdx ->
            val sId = insertedIds.getOrElse(listPos) { 0L }
            if (sId > 0L) {
                songIdToIpPaths[sId] = bundle.songs[bundleIdx].ipPaths
            }
        }

        // 3. 批量写入所属收藏夹的 IP 分类并刷新 minCategoryName（消除 N+1 查询与逐行写）
        if (songIdToIpPaths.isNotEmpty()) {
            batchAssignAutoIpCategories(targetMediaId, songIdToIpPaths)
        }

        // 4. 增量同步完成后，仅在当前收藏夹内部对账重复分组（保留之前已全部忽略的旧组合，不跨收藏夹串扰）
        if (reconcileFullLibraryDuplicates && songIdToIpPaths.isNotEmpty() && targetMediaId > 0L) {
            reconcileLibraryDuplicates(targetMediaId, songIdToIpPaths.keys)
        }

        return ImportResult(
            totalVideos = bundle.videos.size,
            totalSongs = bundle.songs.size,
            insertedCount = songsToInsert.size,
            updatedCount = songsToUpdate.size,
            skippedManualCount = skippedManualCount
        )
    }

    /**
     * 从本地曲库导出待清洗的对话式 LLM 提示词分批列表（支持按指定收藏夹导出或全库导出）
     */
    suspend fun prepareManualLlmPromptBatches(
        targetMediaId: Long? = null,
        includeCatalogDirectHits: Boolean = false,
        batchSize: Int = 200
    ): ManualLlmPromptSummary = withContext(Dispatchers.IO) {
        val allSongs = if (targetMediaId != null && targetMediaId > 0L) {
            songDao.getAllSongsByMediaIdOnce(targetMediaId)
        } else {
            songDao.getAllSongsOnce()
        }
        val videos = if (targetMediaId != null && targetMediaId > 0L) {
            videoDao.getVideosByMediaIdOnce(targetMediaId)
        } else {
            videoDao.getAllVideosOnce()
        }
        val videosByKey = videos.associateBy { it.mediaId to it.bvid }
        val tagsByKey = (if (targetMediaId != null && targetMediaId > 0L) {
            videoDao.getTagsByMediaIdOnce(targetMediaId)
        } else {
            videoDao.getAllTagsOnce()
        }).groupBy({ it.mediaId to it.bvid }, { it.tagName })
        val catalog = if (includeCatalogDirectHits) null else catalogProvider()

        val validSongs = allSongs.filter { song ->
            val video = videosByKey[song.mediaId to song.bvid]
            video != null && !video.isInvalid && !song.isDeleted
        }

        val candidates = mutableListOf<SongToClean>()
        var skippedCount = 0

        for (song in validSongs) {
            if (song.isManuallyEdited) {
                skippedCount++
                continue
            }
            val video = videosByKey[song.mediaId to song.bvid] ?: continue
            val tags = tagsByKey[song.mediaId to song.bvid].orEmpty()
            val catalogMatch = catalog?.match(
                partTitle = song.partTitle,
                videoTitle = video.title,
                tags = tags
            )
            if (!includeCatalogDirectHits && catalogMatch != null && !catalogMatch.isCover) {
                skippedCount++
                continue
            }
            candidates.add(
                SongToClean(
                    id = song.id,
                    rawTitle = SyncPipeline.buildRawTitleForAi(song.partTitle, video.title),
                    tags = tags
                )
            )
        }

        val effectiveBatchSize = batchSize.coerceAtLeast(1)
        val rawChunks = candidates.chunked(effectiveBatchSize)
        val batches = rawChunks.mapIndexed { idx, chunk ->
            PromptBatch(
                batchIndex = idx + 1,
                totalBatches = rawChunks.size,
                itemCount = chunk.size,
                promptText = AiBatchCleaner.buildCleaningPrompt(chunk)
            )
        }

        val fullExportText = when {
            batches.isEmpty() -> ""
            batches.size == 1 -> batches.first().promptText
            else -> batches.joinToString("\n\n") { batch ->
                "==================== 第 ${batch.batchIndex}/${batch.totalBatches} 批（共 ${batch.itemCount} 首） ====================\n\n${batch.promptText}"
            }
        }

        ManualLlmPromptSummary(
            totalSongs = validSongs.size,
            skippedCount = skippedCount,
            candidateCount = candidates.size,
            batches = batches,
            fullExportText = fullExportText
        )
    }

    /**
     * 将外部对话式 LLM 返回的清洗条目写回本地曲库，并按各自所属收藏夹刷新 IP 分类与多版本重复组
     */
    suspend fun applyAiCleanedSongs(cleanedItems: List<AiCleanedSong>): ManualAiImportResult =
        withContext(Dispatchers.IO) {
            if (cleanedItems.isEmpty()) {
                return@withContext ManualAiImportResult(
                    totalParsedCount = 0,
                    appliedCount = 0,
                    skippedManualCount = 0,
                    unmatchedCount = 0
                )
            }

            // 若多次粘贴或同一批次内存在重复 id，保留最后一条有效结果
            val latestById = linkedMapOf<Long, AiCleanedSong>()
            var unmatchedCount = 0
            for (item in cleanedItems) {
                if (item.id <= 0L) {
                    unmatchedCount++
                    continue
                }
                latestById[item.id] = item
            }
            if (latestById.isEmpty()) {
                return@withContext ManualAiImportResult(
                    totalParsedCount = cleanedItems.size,
                    appliedCount = 0,
                    skippedManualCount = 0,
                    unmatchedCount = unmatchedCount
                )
            }

            // 仅按需加载本批次命中的歌曲及其所属收藏夹的视频/标签，避免全库扫描
            val songsById = latestById.keys.toList().chunked(500)
                .flatMap { songDao.getSongsByIds(it) }
                .associateBy { it.id }
            val affectedMediaIds = songsById.values.mapTo(HashSet()) { it.mediaId }
            val videosByKey = HashMap<Pair<Long, String>, VideoEntity>()
            val tagsByKey = HashMap<Pair<Long, String>, MutableList<String>>()
            for (mId in affectedMediaIds) {
                videoDao.getVideosByMediaIdOnce(mId).forEach { v -> videosByKey[v.mediaId to v.bvid] = v }
                videoDao.getTagsByMediaIdOnce(mId).forEach { t ->
                    tagsByKey.getOrPut(t.mediaId to t.bvid) { mutableListOf() }.add(t.tagName)
                }
            }
            val catalog = catalogProvider()

            val updatedEntities = mutableListOf<SongEntity>()
            val ipPathsByMedia = linkedMapOf<Long, LinkedHashMap<Long, List<List<String>>>>()
            val touchedByMediaId = linkedMapOf<Long, MutableSet<Long>>()
            var skippedManualCount = 0

            for ((songId, cleaned) in latestById) {
                val existing = songsById[songId]
                if (existing == null) {
                    unmatchedCount++
                    continue
                }
                if (existing.isManuallyEdited) {
                    skippedManualCount++
                    continue
                }

                val video = videosByKey[existing.mediaId to existing.bvid]
                val videoTitle = video?.title ?: existing.partTitle
                val tags = tagsByKey[existing.mediaId to existing.bvid].orEmpty()
                val catalogMatch = catalog?.match(
                    partTitle = existing.partTitle,
                    videoTitle = videoTitle,
                    tags = tags
                )

                val isCoverHit = catalogMatch != null && catalogMatch.isCover
                val newSongName = if (catalogMatch != null && catalogMatch.isCover) {
                    catalogMatch.songName
                } else {
                    cleaned.song.trim().ifBlank { existing.cleanSongName }
                }
                val newArtist = cleaned.artist?.trim()?.ifBlank { null } ?: existing.cleanArtist
                val newLanguage = SongLanguage.normalizeLabel(cleaned.lang) ?: existing.language
                val aiIpForPath = if (isCoverHit) null else cleaned.ip

                val (_, prunedPaths) = SyncPipeline.resolvePrunedIpPaths(
                    partTitle = existing.partTitle,
                    videoTitle = videoTitle,
                    tags = tags,
                    catalogMatch = catalogMatch,
                    aiIp = aiIpForPath,
                    description = video?.description.orEmpty(),
                    cleanArtist = newArtist
                )

                updatedEntities.add(
                    existing.copy(
                        cleanSongName = newSongName,
                        cleanArtist = newArtist,
                        language = newLanguage
                    )
                )
                ipPathsByMedia.getOrPut(existing.mediaId) { linkedMapOf() }[songId] = prunedPaths
                touchedByMediaId.getOrPut(existing.mediaId) { HashSet() }.add(songId)
            }

            if (updatedEntities.isNotEmpty()) {
                db.withTransaction {
                    songDao.updateSongs(updatedEntities)
                    for ((mediaId, songIdToPaths) in ipPathsByMedia) {
                        batchAssignAutoIpCategories(mediaId, songIdToPaths)
                    }
                    for ((mediaId, touchedIds) in touchedByMediaId) {
                        reconcileLibraryDuplicates(mediaId, touchedIds)
                    }
                }
            }

            ManualAiImportResult(
                totalParsedCount = cleanedItems.size,
                appliedCount = updatedEntities.size,
                skippedManualCount = skippedManualCount,
                unmatchedCount = unmatchedCount
            )
        }

    /**
     * 基于本地已抓取的视频、分P与标签缓存重新执行 AI / 本地规则清洗，
     * 完全不访问 Bilibili 接口，避免测试或更换模型时反复抓取收藏夹触发风控。
     */
    suspend fun recleanLocalLibrary(
        targetMediaId: Long?,
        aiConfig: AiConfig,
        onProgress: (current: Int, total: Int, message: String) -> Unit = { _, _, _ -> }
    ): Result<LocalRecleanResult> = withContext(Dispatchers.IO) {
        if (!syncRunning.compareAndSet(false, true)) {
            return@withContext Result.failure(IllegalStateException("当前正在同步或清洗曲库，请稍候再试"))
        }
        try {
            runCatching {
                val targetMediaIds = if (targetMediaId != null && targetMediaId > 0L) {
                    listOf(targetMediaId)
                } else {
                    folderDao.getAllFoldersOnce().map { it.mediaId }
                }
                if (targetMediaIds.isEmpty()) {
                    error("本地暂无收藏夹可清洗")
                }

                onProgress(0, 0, "正在读取本地曲库缓存...")

                data class RecleanEntry(
                    val song: SongEntity,
                    val video: VideoEntity,
                    val tags: List<String>,
                    val rawTitleForAi: String,
                    val catalogMatch: IdolmasterMatchResult?
                )

                val catalog = catalogProvider()
                val entries = mutableListOf<RecleanEntry>()
                var skippedManualCount = 0
                var catalogDirectHitCount = 0

                for (mediaId in targetMediaIds) {
                    val activeSongs = songDao.getActiveSongsByMediaIdOnce(mediaId)
                    if (activeSongs.isEmpty()) continue
                    val videosByBvid = videoDao.getVideosByMediaIdOnce(mediaId).associateBy { it.bvid }
                    val tagsByBvid = videoDao.getTagsByMediaIdOnce(mediaId).groupBy({ it.bvid }, { it.tagName })

                    for (song in activeSongs) {
                        val video = videosByBvid[song.bvid] ?: continue
                        if (video.isInvalid) continue
                        if (song.isManuallyEdited) {
                            skippedManualCount++
                            continue
                        }
                        val tags = tagsByBvid[song.bvid].orEmpty()
                        val match = catalog?.match(
                            partTitle = song.partTitle,
                            videoTitle = video.title,
                            tags = tags
                        )
                        if (match != null && !match.isCover) {
                            catalogDirectHitCount++
                        }
                        entries.add(
                            RecleanEntry(
                                song = song,
                                video = video,
                                tags = tags,
                                rawTitleForAi = SyncPipeline.buildRawTitleForAi(song.partTitle, video.title),
                                catalogMatch = match
                            )
                        )
                    }
                }

                if (entries.isEmpty()) {
                    return@runCatching LocalRecleanResult(
                        folderCount = targetMediaIds.size,
                        totalSongs = skippedManualCount,
                        updatedCount = 0,
                        skippedManualCount = skippedManualCount,
                        catalogDirectHitCount = 0,
                        aiCalledCount = 0,
                        aiSuccessCount = 0
                    )
                }

                val indicesForAi = entries.indices.filter { idx ->
                    val match = entries[idx].catalogMatch
                    match == null || match.isCover
                }
                val aiResultMap = ConcurrentHashMap<Long, AiCleanedSong>()
                val aiSuccessCount = AtomicInteger(0)
                val lastAiError = AtomicReference<String?>(null)
                val trimmedConfig = SyncAiConfig(
                    apiKey = aiConfig.apiKey.trim(),
                    baseUrl = aiConfig.baseUrl.trim(),
                    model = aiConfig.model.trim()
                )
                val canCallAi = trimmedConfig.apiKey.isNotBlank() &&
                    trimmedConfig.baseUrl.isNotBlank() &&
                    trimmedConfig.model.isNotBlank()
                val aiCalledCount = if (canCallAi) indicesForAi.size else 0

                if (canCallAi && indicesForAi.isNotEmpty()) {
                    SyncPipeline.runAiBatchCleaning(
                        aiConfig = trimmedConfig,
                        indices = indicesForAi,
                        getRawTitle = { idx -> entries[idx].rawTitleForAi },
                        getTags = { idx -> entries[idx].tags },
                        aiResultMap = aiResultMap,
                        aiSuccessCount = aiSuccessCount,
                        lastAiError = lastAiError,
                        onProgress = onProgress,
                        logger = { line -> Log.d(TAG, line) }
                    )
                } else {
                    onProgress(0, entries.size, "正在使用本地规则重新清洗...")
                }

                val updatedEntities = ArrayList<SongEntity>(entries.size)
                val ipPathsByMedia = linkedMapOf<Long, LinkedHashMap<Long, List<List<String>>>>()
                val touchedByMediaId = linkedMapOf<Long, MutableSet<Long>>()

                entries.forEachIndexed { idx, entry ->
                    val song = entry.song
                    val video = entry.video
                    val tags = entry.tags
                    val catalogMatch = entry.catalogMatch
                    val aiCleaned = aiResultMap[idx.toLong()]

                    val cleanSongName: String
                    val cleanArtist: String?
                    val identifiedIp: String?

                    if (catalogMatch != null && !catalogMatch.isCover) {
                        cleanSongName = catalogMatch.songName
                        cleanArtist = catalogMatch.originalArtist ?: ArtistExtractor.extract(
                            rawTitle = song.partTitle,
                            videoTitle = video.title,
                            tags = tags,
                            upperName = video.upperName
                        ).artist
                        identifiedIp = null
                    } else if (catalogMatch != null && catalogMatch.isCover) {
                        cleanSongName = catalogMatch.songName
                        cleanArtist = aiCleaned?.artist
                            ?: IdolmasterCatalog.extractCoverArtist(song.partTitle, video.title, catalogMatch.songName)
                        identifiedIp = null
                    } else if (aiCleaned != null && aiCleaned.song.isNotBlank()) {
                        cleanSongName = aiCleaned.song
                        cleanArtist = aiCleaned.artist
                        identifiedIp = aiCleaned.ip
                    } else {
                        val extracted = ArtistExtractor.extract(
                            rawTitle = song.partTitle,
                            videoTitle = video.title,
                            tags = tags,
                            upperName = video.upperName
                        )
                        cleanSongName = extracted.songName
                        cleanArtist = extracted.artist
                        identifiedIp = null
                    }

                    val (_, prunedPaths) = SyncPipeline.resolvePrunedIpPaths(
                        partTitle = song.partTitle,
                        videoTitle = video.title,
                        tags = tags,
                        catalogMatch = catalogMatch,
                        aiIp = identifiedIp,
                        description = video.description,
                        cleanArtist = cleanArtist
                    )

                    val lang: String = when {
                        catalogMatch != null && !catalogMatch.isCover -> LanguageClassifier.classify(
                            partTitle = song.partTitle,
                            videoTitle = video.title,
                            tags = tags,
                            defaultLanguage = catalogMatch.language,
                            matchedIpPaths = prunedPaths,
                            cleanArtist = cleanArtist
                        )
                        catalogMatch != null && catalogMatch.isCover -> SongLanguage.normalizeLabel(aiCleaned?.lang)
                            ?: LanguageClassifier.classify(
                                partTitle = song.partTitle,
                                videoTitle = video.title,
                                tags = tags,
                                defaultLanguage = catalogMatch.language,
                                matchedIpPaths = prunedPaths,
                                cleanArtist = cleanArtist
                            )
                        aiCleaned != null && aiCleaned.song.isNotBlank() -> SongLanguage.normalizeLabel(aiCleaned.lang)
                            ?: LanguageClassifier.classify(
                                partTitle = song.partTitle,
                                videoTitle = video.title,
                                tags = tags,
                                matchedIpPaths = prunedPaths,
                                cleanArtist = cleanArtist
                            )
                        else -> LanguageClassifier.classify(
                            partTitle = song.partTitle,
                            videoTitle = video.title,
                            tags = tags,
                            matchedIpPaths = prunedPaths,
                            cleanArtist = cleanArtist
                        )
                    }

                    updatedEntities.add(
                        song.copy(
                            cleanSongName = cleanSongName,
                            cleanArtist = cleanArtist,
                            language = lang
                        )
                    )
                    ipPathsByMedia.getOrPut(song.mediaId) { linkedMapOf() }[song.id] = prunedPaths
                    touchedByMediaId.getOrPut(song.mediaId) { HashSet() }.add(song.id)
                }

                onProgress(entries.size, entries.size, "正在写回本地曲库与分类...")
                db.withTransaction {
                    songDao.updateSongs(updatedEntities)
                    for ((mediaId, songIdToPaths) in ipPathsByMedia) {
                        batchAssignAutoIpCategories(mediaId, songIdToPaths)
                    }
                    for ((mediaId, touchedIds) in touchedByMediaId) {
                        reconcileLibraryDuplicates(mediaId, touchedIds)
                    }
                }

                LocalRecleanResult(
                    folderCount = targetMediaIds.size,
                    totalSongs = entries.size + skippedManualCount,
                    updatedCount = updatedEntities.size,
                    skippedManualCount = skippedManualCount,
                    catalogDirectHitCount = catalogDirectHitCount,
                    aiCalledCount = aiCalledCount,
                    aiSuccessCount = aiSuccessCount.get(),
                    lastAiError = lastAiError.get()
                )
            }
        } finally {
            syncRunning.set(false)
        }
    }

    private suspend fun persistVideoTags(mediaId: Long, fetchedVideos: List<FetchedVideoData>) {
        val bvids = fetchedVideos.map { it.media.bvid }.distinct()
        if (bvids.isEmpty()) return
        bvids.chunked(500).forEach { chunk ->
            videoDao.deleteTagsForBvids(mediaId, chunk)
        }
        val tagEntities = fetchedVideos.flatMap { video ->
            video.tags.distinct().map { tagName ->
                TagEntity(
                    mediaId = mediaId,
                    bvid = video.media.bvid,
                    tagId = 0L,
                    tagName = tagName
                )
            }
        }
        tagEntities.chunked(300).forEach { chunk ->
            videoDao.insertTags(chunk)
        }
    }

    /**
     * 批量分配自动 IP 分类并刷新 songs.minCategoryName：
     * 预加载当前收藏夹全部 categories 到内存缓存（按 parentId + 去空白小写名去重），
     * 单批删除旧自动关联并批量写入新关联，最后自动合并同类同名重复分类。
     */
    private suspend fun batchAssignAutoIpCategories(
        mediaId: Long,
        songIdToPaths: Map<Long, List<List<String>>>
    ) {
        if (songIdToPaths.isEmpty()) return
        val songIds = songIdToPaths.keys.toList()
        val catCache = HashMap<Pair<Long?, String>, CategoryEntity>()
        for (cat in categoryDao.getCategoriesByMediaIdOnce(mediaId).sortedBy { it.id }) {
            catCache.putIfAbsent(cat.parentId to cat.name.trim().lowercase(java.util.Locale.ROOT), cat)
        }

        songIds.chunked(500).forEach { chunk ->
            categoryDao.deleteAutoAssignedCategoriesForSongs(chunk)
        }

        val joins = ArrayList<SongCategoryJoin>(songIdToPaths.size * 2)
        for ((songId, ipPaths) in songIdToPaths) {
            for (path in ipPaths) {
                var parentNodeId: Long? = null
                var parentNodeName: String? = null
                for (rawStep in path) {
                    val stepName = rawStep.trim()
                    if (stepName.isEmpty()) continue
                    val desiredSortOrder = if (parentNodeName != null) {
                        com.karanavi.app.domain.classifier.IpClassifier.getSubCategoryChronologicalOrder(
                            parentName = parentNodeName,
                            childName = stepName
                        ) ?: 0
                    } else {
                        0
                    }
                    val cacheKey = parentNodeId to stepName.lowercase(java.util.Locale.ROOT)
                    val existingCat = catCache[cacheKey]
                    val nodeId = if (existingCat != null) {
                        if (desiredSortOrder > 0 && existingCat.sortOrder != desiredSortOrder) {
                            categoryDao.updateCategorySortOrder(existingCat.id, desiredSortOrder)
                            catCache[cacheKey] = existingCat.copy(sortOrder = desiredSortOrder)
                        }
                        existingCat.id
                    } else {
                        val newEntity = CategoryEntity(
                            mediaId = mediaId,
                            name = stepName,
                            type = "ip",
                            parentId = parentNodeId,
                            sortOrder = desiredSortOrder
                        )
                        val insertedId = categoryDao.insertCategory(newEntity)
                        catCache[cacheKey] = newEntity.copy(id = insertedId)
                        insertedId
                    }
                    joins.add(SongCategoryJoin(songId = songId, categoryId = nodeId, isAutoAssigned = true))
                    parentNodeId = nodeId
                    parentNodeName = stepName
                }
            }
        }
        joins.chunked(500).forEach { chunk ->
            categoryDao.insertSongCategoryJoins(chunk)
        }
        deduplicateSameNameCategoriesInternal(mediaId)
        songIds.chunked(500).forEach { chunk ->
            songDao.refreshMinCategoryNameForSongs(chunk)
        }
    }

    /**
     * 合并同一收藏夹内因历史导入或大小写/父级差异产生的同名重复 IP 分类：
     * 1. 同级（同 parentId）下名称（去空白忽略大小写）相同的分类自动合并；
     * 2. 根目录（parentId == null）与已嵌套子分类（parentId != null）存在完全同名 IP 时，将孤立根分类合并到子分类。
     */
    private suspend fun deduplicateSameNameCategoriesInternal(mediaId: Long) {
        val allCats = categoryDao.getCategoriesByMediaIdOnce(mediaId)
            .filter { it.type == "ip" }
            .sortedBy { it.id }
        if (allCats.size <= 1) return

        var mergedAny = false
        // 1. 同级同名去重
        val groupedBySibling = allCats.groupBy { it.parentId to it.name.trim().lowercase(java.util.Locale.ROOT) }
        for ((_, group) in groupedBySibling) {
            if (group.size <= 1) continue
            val target = group.first()
            categoryDao.mergeCategories(
                sourceIds = group.map { it.id },
                targetId = target.id,
                targetName = target.name.trim()
            )
            mergedAny = true
        }

        // 2. 孤立根分类与已嵌套同名子分类去重（如根目录遗留的「偶像大师 百万现场」与「偶像大师 / 偶像大师 百万现场」）
        val refreshed = if (mergedAny) {
            categoryDao.getCategoriesByMediaIdOnce(mediaId).filter { it.type == "ip" }.sortedBy { it.id }
        } else {
            allCats
        }
        val nestedByLowerName = refreshed
            .filter { it.parentId != null }
            .groupBy { it.name.trim().lowercase(java.util.Locale.ROOT) }
        val roots = refreshed.filter { it.parentId == null }
        for (root in roots) {
            val lower = root.name.trim().lowercase(java.util.Locale.ROOT)
            val nestedCandidates = nestedByLowerName[lower].orEmpty()
            // 仅当存在唯一同名子分类且该根分类不是该子分类自己的父节点时合并
            if (nestedCandidates.size == 1 && nestedCandidates.first().parentId != root.id) {
                val targetChild = nestedCandidates.first()
                categoryDao.mergeCategories(
                    sourceIds = listOf(root.id, targetChild.id),
                    targetId = targetChild.id,
                    targetName = targetChild.name.trim()
                )
                mergedAny = true
            }
        }

        if (mergedAny) {
            songDao.refreshMinCategoryNameForMedia(mediaId)
        }
    }

    private suspend fun reconcileLibraryDuplicates(mediaId: Long, touchedSongIds: Set<Long>) {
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

    // ===== 本地曲库完整备份与恢复（支持多收藏夹单文件/分文件导出与跨设备无损合并） =====
    suspend fun exportBackupBundle(
        selectedMediaIds: List<Long>,
        includePlaylistsAndHistory: Boolean = true
    ): KaraNaviBackupBundle = withContext(Dispatchers.IO) {
        val targetIds = selectedMediaIds.filter { it > 0L }.distinct().toSet()
        val allFolders = folderDao.getAllFoldersOnce()
        val exportedFolders = allFolders.filter { it.mediaId in targetIds }
        val isAllSelected = exportedFolders.size == allFolders.size && allFolders.isNotEmpty()

        val songRefById = HashMap<Long, Triple<Long, String, Int>>()
        val folderRecords = exportedFolders.map { folder ->
            val videos = videoDao.getVideosByMediaIdOnce(folder.mediaId)
            val songs = songDao.getAllSongsByMediaIdOnce(folder.mediaId)
            val categoriesById = categoryDao.getCategoriesByMediaIdOnce(folder.mediaId).associateBy { it.id }
            val tags = videoDao.getTagsByMediaIdOnce(folder.mediaId)
            val categoryJoinsBySong = categoryDao.getSongCategoryJoinsByMediaIdOnce(folder.mediaId).groupBy { it.songId }
            val pathCache = HashMap<Long, List<String>?>(categoriesById.size * 2)

            fun resolveCategoryPath(categoryId: Long): List<String>? {
                if (pathCache.containsKey(categoryId)) return pathCache[categoryId]
                val parts = mutableListOf<String>()
                var currId: Long? = categoryId
                val visited = mutableSetOf<Long>()
                while (currId != null && visited.add(currId)) {
                    val cat = categoriesById[currId] ?: break
                    parts.add(cat.name)
                    currId = cat.parentId
                }
                val resolved = parts.asReversed().takeIf { it.isNotEmpty() }
                pathCache[categoryId] = resolved
                return resolved
            }

            val songRecords = songs.map { song ->
                songRefById[song.id] = Triple(song.mediaId, song.bvid, song.pageNum)
                val catPaths = categoryJoinsBySong[song.id].orEmpty()
                    .mapNotNull { resolveCategoryPath(it.categoryId) }
                    .distinct()
                BackupSongRecord(
                    bvid = song.bvid,
                    pageNum = song.pageNum,
                    cid = song.cid,
                    partTitle = song.partTitle,
                    duration = song.duration,
                    cleanSongName = song.cleanSongName,
                    cleanArtist = song.cleanArtist,
                    language = song.language,
                    isManuallyEdited = song.isManuallyEdited,
                    duplicateGroupId = song.duplicateGroupId,
                    isStarred = song.isStarred,
                    hasVocalVariants = song.hasVocalVariants,
                    offVocalPageNum = song.offVocalPageNum,
                    onVocalPageNum = song.onVocalPageNum,
                    isDeleted = song.isDeleted,
                    deletedAt = song.deletedAt,
                    categoryPaths = catPaths
                )
            }

            BackupFolderRecord(
                mediaId = folder.mediaId,
                title = folder.title,
                creatorName = folder.creatorName,
                creatorMid = folder.creatorMid,
                remoteMediaCount = folder.remoteMediaCount,
                lastSyncTime = folder.lastSyncTime,
                videos = videos.map { v ->
                    BackupVideoRecord(
                        bvid = v.bvid,
                        aid = v.aid,
                        title = v.title,
                        description = v.description,
                        coverUrl = v.coverUrl,
                        upperName = v.upperName,
                        upperMid = v.upperMid,
                        totalDuration = v.totalDuration,
                        pageCount = v.pageCount,
                        tid = v.tid,
                        tname = v.tname,
                        favTime = v.favTime,
                        isInvalid = v.isInvalid,
                        lastSyncTime = v.lastSyncTime,
                        pendingRemovalReview = v.pendingRemovalReview
                    )
                },
                songs = songRecords,
                tags = tags.map { t -> BackupTagRecord(bvid = t.bvid, tagName = t.tagName) }.distinct()
            )
        }

        val playlistRecords = if (includePlaylistsAndHistory) {
            val allPlaylists = playlistDao.getAllPlaylistsOnce()
            val joinsByPlaylist = playlistDao.getAllPlaylistSongJoinsOnce().groupBy { it.playlistId }
            allPlaylists.mapNotNull { pl ->
                val refs = joinsByPlaylist[pl.id].orEmpty().mapNotNull { join ->
                    val key = songRefById[join.songId] ?: return@mapNotNull null
                    BackupPlaylistSongRef(
                        mediaId = key.first,
                        bvid = key.second,
                        pageNum = key.third,
                        sortOrder = join.sortOrder,
                        addedAt = join.addedAt
                    )
                }
                if (refs.isEmpty() && !isAllSelected) {
                    null
                } else {
                    BackupPlaylistRecord(
                        name = pl.name,
                        description = pl.description,
                        createdAt = pl.createdAt,
                        updatedAt = pl.updatedAt,
                        items = refs
                    )
                }
            }
        } else {
            emptyList()
        }

        val historyRecords = if (includePlaylistsAndHistory) {
            playHistoryDao.getAllHistoryOnce().mapNotNull { h ->
                val key = songRefById[h.songId] ?: return@mapNotNull null
                BackupHistoryRecord(
                    mediaId = key.first,
                    bvid = key.second,
                    pageNum = key.third,
                    playedAt = h.playedAt
                )
            }
        } else {
            emptyList()
        }

        val isoNow = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.format(java.util.Date())

        KaraNaviBackupBundle(
            backupVersion = 2,
            exportedAtIso = isoNow,
            folders = folderRecords,
            playlists = playlistRecords,
            playHistory = historyRecords
        )
    }

    suspend fun restoreBackupBundle(bundle: KaraNaviBackupBundle): BackupRestoreSummary = withContext(Dispatchers.IO) {
        db.withTransaction {
            var totalFolders = 0
            var totalVideos = 0
            var totalSongs = 0
            var firstMediaId: Long? = null

            for (folder in bundle.folders) {
                if (folder.mediaId <= 0L) continue
                totalFolders++
                if (firstMediaId == null) firstMediaId = folder.mediaId

                val existingFolder = folderDao.getFolderById(folder.mediaId)
                folderDao.upsertFolder(
                    FavoriteFolderEntity(
                        mediaId = folder.mediaId,
                        title = folder.title.trim().ifBlank { existingFolder?.title ?: "收藏夹ml${folder.mediaId}" },
                        creatorName = folder.creatorName.trim().ifBlank { existingFolder?.creatorName.orEmpty() },
                        creatorMid = folder.creatorMid.takeIf { it > 0L } ?: existingFolder?.creatorMid ?: 0L,
                        remoteMediaCount = folder.remoteMediaCount.takeIf { it > 0 }
                            ?: existingFolder?.remoteMediaCount
                            ?: folder.videos.size,
                        lastSyncTime = folder.lastSyncTime.takeIf { it > 0L }
                            ?: existingFolder?.lastSyncTime
                            ?: System.currentTimeMillis(),
                        createdAt = existingFolder?.createdAt ?: System.currentTimeMillis()
                    )
                )

                if (folder.videos.isNotEmpty()) {
                    val videoEntities = folder.videos.map { v ->
                        VideoEntity(
                            bvid = v.bvid,
                            aid = v.aid,
                            title = v.title,
                            description = v.description,
                            coverUrl = v.coverUrl,
                            upperName = v.upperName,
                            upperMid = v.upperMid,
                            totalDuration = v.totalDuration,
                            pageCount = v.pageCount,
                            tid = v.tid,
                            tname = v.tname,
                            favTime = v.favTime,
                            isInvalid = v.isInvalid,
                            lastSyncTime = v.lastSyncTime,
                            mediaId = folder.mediaId,
                            pendingRemovalReview = v.pendingRemovalReview
                        )
                    }
                    videoDao.upsertVideos(videoEntities)
                    totalVideos += videoEntities.size
                }

                if (folder.tags.isNotEmpty()) {
                    val bvids = folder.tags.map { it.bvid }.distinct()
                    bvids.chunked(500).forEach { chunk -> videoDao.deleteTagsForBvids(folder.mediaId, chunk) }
                    val tagEntities = folder.tags.distinct().map { t ->
                        TagEntity(mediaId = folder.mediaId, bvid = t.bvid, tagId = 0L, tagName = t.tagName)
                    }
                    tagEntities.chunked(300).forEach { chunk -> videoDao.insertTags(chunk) }
                }

                val existingSongsByKey = songDao.getAllSongsByMediaIdOnce(folder.mediaId)
                    .associateBy { it.bvid to it.pageNum }
                val toUpdate = mutableListOf<SongEntity>()
                val toInsert = mutableListOf<Pair<SongEntity, BackupSongRecord>>()
                val updatedIdsToClearCats = mutableListOf<Long>()
                val restoredCategories = mutableListOf<Triple<Long, Boolean, List<List<String>>>>()

                for (sr in folder.songs) {
                    val existing = existingSongsByKey[sr.bvid to sr.pageNum]
                    if (existing != null) {
                        toUpdate.add(
                            existing.copy(
                                cid = sr.cid.takeIf { it > 0L } ?: existing.cid,
                                partTitle = sr.partTitle.ifBlank { existing.partTitle },
                                duration = sr.duration.takeIf { it > 0 } ?: existing.duration,
                                cleanSongName = sr.cleanSongName,
                                cleanArtist = sr.cleanArtist,
                                language = sr.language,
                                isManuallyEdited = sr.isManuallyEdited,
                                duplicateGroupId = sr.duplicateGroupId,
                                isStarred = sr.isStarred,
                                hasVocalVariants = sr.hasVocalVariants,
                                offVocalPageNum = sr.offVocalPageNum,
                                onVocalPageNum = sr.onVocalPageNum,
                                isDeleted = sr.isDeleted,
                                deletedAt = sr.deletedAt
                            )
                        )
                        updatedIdsToClearCats.add(existing.id)
                        restoredCategories.add(Triple(existing.id, sr.isManuallyEdited, sr.categoryPaths))
                    } else {
                        val entity = SongEntity(
                            mediaId = folder.mediaId,
                            bvid = sr.bvid,
                            pageNum = sr.pageNum,
                            cid = sr.cid,
                            partTitle = sr.partTitle,
                            duration = sr.duration,
                            cleanSongName = sr.cleanSongName,
                            cleanArtist = sr.cleanArtist,
                            language = sr.language,
                            isManuallyEdited = sr.isManuallyEdited,
                            duplicateGroupId = sr.duplicateGroupId,
                            isStarred = sr.isStarred,
                            hasVocalVariants = sr.hasVocalVariants,
                            offVocalPageNum = sr.offVocalPageNum,
                            onVocalPageNum = sr.onVocalPageNum,
                            isDeleted = sr.isDeleted,
                            deletedAt = sr.deletedAt
                        )
                        toInsert.add(entity to sr)
                    }
                    totalSongs++
                }

                if (toUpdate.isNotEmpty()) {
                    songDao.updateSongs(toUpdate)
                }
                if (toInsert.isNotEmpty()) {
                    val insertedIds = songDao.insertSongs(toInsert.map { it.first })
                    toInsert.forEachIndexed { idx, (_, sr) ->
                        val newId = insertedIds.getOrNull(idx) ?: return@forEachIndexed
                        if (newId > 0L) {
                            restoredCategories.add(Triple(newId, sr.isManuallyEdited, sr.categoryPaths))
                        }
                    }
                }

                if (updatedIdsToClearCats.isNotEmpty()) {
                    updatedIdsToClearCats.chunked(500).forEach { chunk ->
                        categoryDao.deleteCategoriesForSongs(chunk)
                    }
                }

                if (restoredCategories.isNotEmpty()) {
                    val catCache = HashMap<Pair<Long?, String>, CategoryEntity>()
                    for (cat in categoryDao.getCategoriesByMediaIdOnce(folder.mediaId).sortedBy { it.id }) {
                        catCache.putIfAbsent(cat.parentId to cat.name.trim().lowercase(java.util.Locale.ROOT), cat)
                    }
                    val joins = ArrayList<SongCategoryJoin>(restoredCategories.size * 2)
                    val touchedSongIds = ArrayList<Long>(restoredCategories.size)
                    for ((songId, isManual, paths) in restoredCategories) {
                        touchedSongIds.add(songId)
                        for (path in paths) {
                            var parentId: Long? = null
                            var leafId: Long? = null
                            for (stepName in path) {
                                val cleanStep = stepName.trim()
                                if (cleanStep.isEmpty()) continue
                                val cacheKey = parentId to cleanStep.lowercase(java.util.Locale.ROOT)
                                val existingCat = catCache[cacheKey]
                                val nodeId = existingCat?.id ?: run {
                                    val entity = CategoryEntity(
                                        mediaId = folder.mediaId,
                                        name = cleanStep,
                                        type = "ip",
                                        parentId = parentId
                                    )
                                    val id = categoryDao.insertCategory(entity)
                                    catCache[cacheKey] = entity.copy(id = id)
                                    id
                                }
                                parentId = nodeId
                                leafId = nodeId
                            }
                            if (leafId != null) {
                                joins.add(SongCategoryJoin(songId = songId, categoryId = leafId, isAutoAssigned = !isManual))
                            }
                        }
                    }
                    joins.chunked(500).forEach { chunk ->
                        categoryDao.insertSongCategoryJoins(chunk)
                    }
                    deduplicateSameNameCategoriesInternal(folder.mediaId)
                    touchedSongIds.chunked(500).forEach { chunk ->
                        songDao.refreshMinCategoryNameForSongs(chunk)
                    }
                }
            }

            // 仅在需要恢复歌单或播放历史时才构建全局索引
            val songIdByNaturalKey = if (bundle.playlists.isNotEmpty() || bundle.playHistory.isNotEmpty()) {
                songDao.getAllSongsOnce().associate {
                    Triple(it.mediaId, it.bvid, it.pageNum) to it.id
                }
            } else {
                emptyMap()
            }

            var restoredPlaylists = 0
            for (pl in bundle.playlists) {
                val cleanName = pl.name.trim()
                if (cleanName.isEmpty()) continue
                val existingPl = playlistDao.findPlaylistByName(cleanName)
                val playlistId = existingPl?.id ?: playlistDao.createPlaylist(
                    PlaylistEntity(
                        name = cleanName,
                        description = pl.description,
                        createdAt = pl.createdAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
                        updatedAt = pl.updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
                    )
                )
                val joins = pl.items.mapNotNull { item ->
                    val sid = songIdByNaturalKey[Triple(item.mediaId, item.bvid, item.pageNum)] ?: return@mapNotNull null
                    PlaylistSongJoin(
                        playlistId = playlistId,
                        songId = sid,
                        sortOrder = item.sortOrder,
                        addedAt = item.addedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
                    )
                }
                if (joins.isNotEmpty()) {
                    joins.chunked(500).forEach { chunk ->
                        playlistDao.addSongsToPlaylist(chunk)
                    }
                }
                restoredPlaylists++
            }

            val latestHistoryBySong = LinkedHashMap<Long, Long>()
            for (h in bundle.playHistory) {
                val sid = songIdByNaturalKey[Triple(h.mediaId, h.bvid, h.pageNum)] ?: continue
                val prev = latestHistoryBySong[sid]
                if (prev == null || h.playedAt > prev) {
                    latestHistoryBySong[sid] = h.playedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
                }
            }
            if (latestHistoryBySong.isNotEmpty()) {
                val historyEntities = latestHistoryBySong.entries.map { (sid, playedAt) ->
                    PlayHistoryEntity(songId = sid, playedAt = playedAt)
                }
                historyEntities.chunked(500).forEach { chunk ->
                    playHistoryDao.recordPlays(chunk)
                }
            }

            BackupRestoreSummary(
                folderCount = totalFolders,
                videoCount = totalVideos,
                songCount = totalSongs,
                playlistCount = restoredPlaylists,
                historyCount = latestHistoryBySong.size,
                firstMediaId = firstMediaId
            )
        }
    }
}
