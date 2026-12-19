package com.karanavi.app.data.repository

import androidx.room.withTransaction
import com.karanavi.app.data.api.BiliPassportClient
import com.karanavi.app.data.api.BiliPlayUrlResolver
import com.karanavi.app.data.api.BiliSearchClient
import com.karanavi.app.data.api.BiliSessionStore
import com.karanavi.app.data.api.BilibiliApi
import com.karanavi.app.data.api.toDomain
import com.karanavi.app.data.db.AppDatabase
import com.karanavi.app.domain.classifier.ArtistExtractor
import com.karanavi.app.domain.classifier.IdolmasterCatalog
import com.karanavi.app.domain.classifier.VocalSplitDetector
import com.karanavi.app.domain.model.BiliSearchVideoItem
import com.karanavi.app.domain.model.VideoPageInfo
import com.karanavi.app.domain.sync.FetchedVideoData
import com.karanavi.app.domain.sync.RemoteMediaItem
import com.karanavi.app.domain.sync.RemoteUpperInfo
import com.karanavi.app.domain.sync.SyncAiConfig
import com.karanavi.app.domain.sync.SyncPipeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * B 站在线搜歌、视频详情预览解析与一键收藏入库仓储。
 */
class BiliDiscoveryRepository(
    private val db: AppDatabase,
    private val api: BilibiliApi,
    private val sessionStore: BiliSessionStore,
    private val searchClient: BiliSearchClient,
    private val syncOrchestrator: LibrarySyncOrchestrator,
    private val catalogProvider: () -> IdolmasterCatalog? = { null },
    private val onCookieExpired: (() -> Unit)? = null
) {
    private val videoDao = db.videoDao()
    private val songDao = db.songDao()

    suspend fun searchBiliKaraokeVideos(query: String): Result<List<BiliSearchVideoItem>> =
        searchClient.searchKaraokeVideos(
            api = api,
            rawQuery = query,
            pageSizePerQuery = BiliSearchClient.DEFAULT_PAGE_SIZE_PER_QUERY,
            limit = Int.MAX_VALUE
        )

    suspend fun fetchVideoPreviewDetail(item: BiliSearchVideoItem): Result<BiliVideoPreviewData> =
        withContext(Dispatchers.IO) {
            runCatching {
                val bundleResp = runCatching { api.getVideoViewDetailBundle(item.bvid) }.getOrNull()
                val viewData = bundleResp?.data?.view?.takeIf { bundleResp.code == 0 }
                    ?: api.getVideoDetail(item.bvid).let { resp ->
                        val data = resp.data
                        if (resp.code == 0 && data != null) data
                        else error(resp.message.ifBlank { "获取视频详情失败 (code=${resp.code})" })
                    }
                val tags = bundleResp?.data?.tags.orEmpty()
                    .map { it.tagName.trim() }
                    .filter { it.isNotEmpty() }
                val rawPages = viewData.pages.orEmpty().map { it.toDomain() }
                val pages = rawPages.ifEmpty {
                    listOf(
                        VideoPageInfo(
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

    suspend fun collectAndImportVideoToFolder(
        mediaId: Long,
        preview: BiliVideoPreviewData
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            require(mediaId > 0L) { "无效的目标收藏夹" }
            val csrf = BiliPassportClient.extractCsrfToken(sessionStore.cookieHeader)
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
                media = RemoteMediaItem(
                    id = aid,
                    title = preview.title,
                    cover = preview.coverUrl,
                    intro = preview.description,
                    page = preview.pages.size.coerceAtLeast(1),
                    duration = preview.totalDuration,
                    upper = RemoteUpperInfo(mid = preview.upperMid, name = preview.upperName),
                    bvid = preview.item.bvid,
                    favTime = nowSec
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
                syncOrchestrator.persistExportBundleInternal(
                    bundle = result.bundle,
                    targetMediaId = mediaId,
                    existingSongsByKey = existingSongsByKey,
                    reconcileFullLibraryDuplicates = true,
                    syncTimestamp = syncNow
                )
                syncOrchestrator.persistVideoTags(mediaId, listOf(fetched))
            }
            result.bundle.songs.size
        }
    }
}
