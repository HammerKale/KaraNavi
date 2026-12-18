package com.karanavi.app.data.repository

import androidx.room.withTransaction
import com.karanavi.app.data.api.BiliPassportClient
import com.karanavi.app.data.api.BiliPlayUrlResolver
import com.karanavi.app.data.api.BiliSessionStore
import com.karanavi.app.data.api.BilibiliApi
import com.karanavi.app.data.db.AppDatabase
import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.data.db.entity.FavoriteFolderEntity
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.domain.sync.FavoriteRemoteGateway
import com.karanavi.app.domain.sync.RemoteFolderInfo
import com.karanavi.app.domain.sync.SyncPipeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

/**
 * 收藏夹管理仓储：负责本地收藏夹元数据、统计流、清空/删除及 B 站远端收藏夹列表/移出操作。
 */
class FolderRepository(
    private val db: AppDatabase,
    private val api: BilibiliApi,
    private val favoriteGateway: FavoriteRemoteGateway,
    private val sessionStore: BiliSessionStore,
    private val onCookieExpired: (() -> Unit)? = null
) {
    private val folderDao = db.favoriteFolderDao()
    private val videoDao = db.videoDao()
    private val songDao = db.songDao()
    private val categoryDao = db.categoryDao()

    companion object {
        fun parseMediaId(input: String): Long? = SyncPipeline.parseMediaId(input)
    }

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

    suspend fun previewFavoriteFolder(mediaInput: String): Result<RemoteFolderInfo> =
        withContext(Dispatchers.IO) {
            val mediaId = parseMediaId(mediaInput)
                ?: return@withContext Result.failure(IllegalArgumentException("无法识别该收藏夹链接或编号"))
            runCatching {
                SyncPipeline.fetchFavoriteFolderPreview(favoriteGateway, mediaId)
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

    suspend fun upsertFolderFromInfo(info: RemoteFolderInfo, updateSyncTime: Long? = null) =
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
                songDao.deleteUnreferencedSongsByMediaId(mediaId)
                videoDao.deleteVideosWithoutSongsByMediaId(mediaId)
                videoDao.resetLastSyncTimeByMediaId(mediaId)
            }
            categoryDao.deleteCategoriesByMediaId(mediaId)
            folderDao.deleteFolderById(mediaId)
        }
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
        val csrf = BiliPassportClient.extractCsrfToken(sessionStore.cookieHeader)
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

    suspend fun clearDatabase() = withContext(Dispatchers.IO) {
        db.clearAllTables()
    }
}
