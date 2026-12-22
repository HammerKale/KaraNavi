package com.karanavi.app.data.repository

import android.util.Log
import androidx.room.withTransaction
import com.karanavi.app.data.api.BiliSessionStore
import com.karanavi.app.data.db.AppDatabase
import com.karanavi.app.data.db.entity.FavoriteFolderEntity
import com.karanavi.app.data.db.entity.SongEntity
import com.karanavi.app.data.db.entity.TagEntity
import com.karanavi.app.data.db.entity.VideoEntity
import com.karanavi.app.domain.classifier.IdolmasterCatalog
import com.karanavi.app.domain.model.UserErrorFormatter
import com.karanavi.app.domain.sync.AiSongCleanerGateway
import com.karanavi.app.domain.sync.ExistingVideoSnapshot
import com.karanavi.app.domain.sync.FavoriteRemoteGateway
import com.karanavi.app.domain.sync.FetchedVideoData
import com.karanavi.app.domain.sync.LibraryExportBundle
import com.karanavi.app.domain.sync.RemoteFolderInfo
import com.karanavi.app.domain.sync.RemoteMediaItem
import com.karanavi.app.domain.sync.SyncAiConfig
import com.karanavi.app.domain.sync.SyncPipeline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference

/**
 * 曲库并发增量同步编排器：协调远端拉取、SyncPipeline 清洗、事务写库与同步进度广播。
 */
class LibrarySyncOrchestrator(
    private val db: AppDatabase,
    private val favoriteGateway: FavoriteRemoteGateway,
    private val aiCleaner: AiSongCleanerGateway,
    private val sessionStore: BiliSessionStore,
    private val syncStateHolder: SyncStateHolder,
    private val folderRepository: FolderRepository,
    private val songRepository: SongRepository,
    private val categoryRepository: CategoryRepository,
    private val preferencesStore: AppPreferencesStore? = null,
    private val catalogProvider: () -> IdolmasterCatalog? = { null },
    private val onPossibleAuthError: (suspend () -> Unit)? = null
) {
    private val folderDao = db.favoriteFolderDao()
    private val videoDao = db.videoDao()
    private val songDao = db.songDao()
    private val activeJobRef = AtomicReference<Job?>(null)

    val syncState: StateFlow<SyncState> = syncStateHolder.syncState

    fun clearSyncFeedback() {
        syncStateHolder.clearFeedback()
    }

    fun cancelActiveSync() {
        activeJobRef.getAndSet(null)?.cancel(CancellationException("用户取消同步"))
    }

    suspend fun syncFavoriteBatch(mediaIds: List<Long>, aiConfig: AiConfig = AiConfig()): Boolean = withContext(Dispatchers.IO) {
        val uniqueIds = mediaIds.filter { it > 0L }.distinct()
        if (uniqueIds.isEmpty()) return@withContext false
        if (uniqueIds.size == 1) {
            return@withContext syncFavorites(uniqueIds.first(), aiConfig)
        }
        if (!syncStateHolder.tryAcquireSyncLock()) {
            syncStateHolder.setState(
                SyncState(isSyncing = false, error = "当前正在同步或清洗曲库，请稍候再试")
            )
            return@withContext false
        }

        val currentJob = currentCoroutineContext()[Job]
        activeJobRef.set(currentJob)
        try {
            var successCount = 0
            val failedDetails = mutableListOf<String>()

            uniqueIds.forEachIndexed { idx, mediaId ->
                val folderTitle = folderDao.getFolderById(mediaId)?.title?.takeIf { it.isNotBlank() } ?: "ml$mediaId"
                val prefix = "[${idx + 1}/${uniqueIds.size} $folderTitle] "
                val result = syncSingleFolderInternal(mediaId, aiConfig, progressPrefix = prefix)
                if (result.isSuccess) {
                    successCount++
                } else {
                    val err = result.exceptionOrNull()
                    if (err is CancellationException) throw err
                    failedDetails.add(folderTitle)
                }
            }

            syncStateHolder.setState(
                if (failedDetails.isEmpty()) {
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
                        error = "批量同步完成（成功 $successCount / 失败 ${failedDetails.size}：${failedDetails.joinToString("、")}）"
                    )
                }
            )
            true
        } catch (_: CancellationException) {
            syncStateHolder.setState(
                SyncState(isSyncing = false, message = "已取消曲库同步")
            )
            false
        } finally {
            activeJobRef.compareAndSet(currentJob, null)
            syncStateHolder.releaseSyncLock()
        }
    }

    suspend fun syncFavorites(mediaId: Long, aiConfig: AiConfig = AiConfig()): Boolean = withContext(Dispatchers.IO) {
        if (!syncStateHolder.tryAcquireSyncLock()) {
            syncStateHolder.setState(
                SyncState(isSyncing = false, error = "当前正在同步或清洗曲库，请稍候再试")
            )
            return@withContext false
        }
        val currentJob = currentCoroutineContext()[Job]
        activeJobRef.set(currentJob)
        try {
            val result = syncSingleFolderInternal(mediaId, aiConfig, progressPrefix = "")
            result.fold(
                onSuccess = { (count, completionMessage) ->
                    syncStateHolder.setState(
                        SyncState(
                            isSyncing = false,
                            current = count,
                            total = count,
                            message = completionMessage
                        )
                    )
                },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    Log.e(TAG, "syncFavorites error: ${e.message}", e)
                    syncStateHolder.setState(
                        SyncState(
                            isSyncing = false,
                            error = "同步失败：${UserErrorFormatter.formatThrowable(e, "请检查网络后重试")}"
                        )
                    )
                    if (sessionStore.isLoggedIn) {
                        runCatching { onPossibleAuthError?.invoke() }
                    }
                }
            )
            true
        } catch (_: CancellationException) {
            syncStateHolder.setState(
                SyncState(isSyncing = false, message = "已取消曲库同步")
            )
            false
        } finally {
            activeJobRef.compareAndSet(currentJob, null)
            syncStateHolder.releaseSyncLock()
        }
    }

    private suspend fun syncSingleFolderInternal(
        mediaId: Long,
        aiConfig: AiConfig,
        progressPrefix: String
    ): Result<Pair<Int, String>> {
        syncStateHolder.setState(
            SyncState(
                isSyncing = true,
                current = 0,
                total = 0,
                message = "${progressPrefix}正在拉取收藏夹列表..."
            )
        )

        return try {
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
                gateway = favoriteGateway,
                mediaId = mediaId,
                isLoggedIn = sessionStore.isLoggedIn,
                onProgress = { current, total, msg ->
                    syncStateHolder.setState(
                        SyncState(
                            isSyncing = true,
                            current = current,
                            total = total,
                            message = "$progressPrefix$msg"
                        )
                    )
                }
            )

            val syncNow = System.currentTimeMillis()
            val resolvedFolderInfo = listResult.folderInfo ?: RemoteFolderInfo(
                id = mediaId,
                mediaCount = listResult.reportedTotalCount
            )
            folderRepository.upsertFolderFromInfo(resolvedFolderInfo, updateSyncTime = syncNow)

            val remoteMedias = listResult.medias
            val diff = SyncPipeline.classifyFavoriteDiff(
                remoteMedias = remoteMedias,
                localSnapshots = localSnapshots,
                targetMediaId = mediaId
            )

            val presentRemoteBvids = (diff.unchangedMedias + diff.changedOrNewMedias)
                .filter { !isInvalidRemoteMedia(it) }
                .map { it.bvid }
            if (presentRemoteBvids.isNotEmpty()) {
                preferencesStore?.unmarkIgnoredRemovals(mediaId, presentRemoteBvids)
            }

            if (currentlyPendingBvids.isNotEmpty()) {
                val activeValidToClear = presentRemoteBvids.filter { it in currentlyPendingBvids }
                activeValidToClear.chunked(500).forEach { chunk ->
                    videoDao.clearPendingRemoval(mediaId, chunk)
                }
            }

            val ignoredRemovals = preferencesStore?.getIgnoredRemovalBvids(mediaId).orEmpty()
            val removedBvids = if (remoteMedias.isNotEmpty() || listResult.reportedTotalCount == 0) {
                diff.removedBvids.filterNot { it in ignoredRemovals }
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
            val pendingNoticeCount = removedBvids.size + invalidChangedOrNewBvids.size
            val removedSuffix = if (pendingNoticeCount > 0) {
                "，检测到 $pendingNoticeCount 个取消收藏或失效视频待确认"
            } else {
                ""
            }

            if (diff.changedOrNewMedias.isEmpty()) {
                val msg = if (skippedCount > 0) {
                    "同步完成：无新增或改动视频（跳过 $skippedCount 个未变动视频$removedSuffix）"
                } else {
                    "同步完成：收藏夹暂无视频$removedSuffix"
                }
                return Result.success(remoteMedias.size to msg)
            }

            val fetchedVideos = SyncPipeline.fetchVideoDetailsForMedias(
                gateway = favoriteGateway,
                medias = diff.changedOrNewMedias,
                isLoggedIn = sessionStore.isLoggedIn,
                onProgress = { current, total, msg ->
                    syncStateHolder.updateState {
                        it.copy(
                            isSyncing = true,
                            current = current,
                            total = total,
                            message = "$progressPrefix$msg"
                        )
                    }
                }
            )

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
                aiCleaner = aiCleaner,
                manualOverrideKeys = manualKeys,
                skipDuplicateDetection = true,
                folderInfo = listResult.folderInfo,
                collectTraces = false,
                onAiProgress = { current, total, msg ->
                    syncStateHolder.updateState {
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

            syncStateHolder.updateState { it.copy(message = "${progressPrefix}正在写入本地曲库...") }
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

            Result.success(fetchedVideos.size to completionMessage)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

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

    internal suspend fun persistExportBundleInternal(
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

        if (songIdToIpPaths.isNotEmpty()) {
            categoryRepository.batchAssignAutoIpCategories(targetMediaId, songIdToIpPaths)
        }

        if (reconcileFullLibraryDuplicates && songIdToIpPaths.isNotEmpty() && targetMediaId > 0L) {
            songRepository.reconcileLibraryDuplicates(targetMediaId, songIdToIpPaths.keys)
        }

        return ImportResult(
            totalVideos = bundle.videos.size,
            totalSongs = bundle.songs.size,
            insertedCount = songsToInsert.size,
            updatedCount = songsToUpdate.size,
            skippedManualCount = skippedManualCount
        )
    }

    internal suspend fun persistVideoTags(mediaId: Long, fetchedVideos: List<FetchedVideoData>) {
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

    private fun isInvalidRemoteMedia(media: RemoteMediaItem): Boolean =
        SyncPipeline.isInvalidRemoteMedia(media)

    companion object {
        private const val TAG = "KaraNaviSync"
    }
}
