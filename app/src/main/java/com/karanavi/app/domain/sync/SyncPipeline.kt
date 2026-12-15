package com.karanavi.app.domain.sync

import com.karanavi.app.data.api.BilibiliApi
import com.karanavi.app.data.api.ai.AiBatchCleaner
import com.karanavi.app.data.api.ai.AiCleanedSong
import com.karanavi.app.data.api.ai.SongToClean
import com.karanavi.app.data.api.model.FavFolderInfo
import com.karanavi.app.data.api.model.FavMediaItem
import com.karanavi.app.data.api.model.VideoPageItem
import com.karanavi.app.domain.classifier.ArtistExtractor
import com.karanavi.app.domain.classifier.IdolmasterCatalog
import com.karanavi.app.domain.classifier.IdolmasterMatchResult
import com.karanavi.app.domain.classifier.IpClassifier
import com.karanavi.app.domain.classifier.LanguageClassifier
import com.karanavi.app.domain.classifier.ParsedSongResult
import com.karanavi.app.domain.classifier.VocalSplitDetector
import com.karanavi.app.domain.dedup.DuplicateGroupAssigner
import com.karanavi.app.domain.dedup.DuplicateKeyItem
import com.karanavi.app.domain.model.SongLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

data class ExistingVideoSnapshot(
    val bvid: String,
    val title: String,
    val pageCount: Int,
    val totalDuration: Int,
    val songCount: Int,
    val mediaId: Long,
    val isInvalid: Boolean = false
)

data class FavoriteIncrementalDiff(
    val unchangedMedias: List<FavMediaItem>,
    val changedOrNewMedias: List<FavMediaItem>,
    val removedBvids: List<String>
)

data class FavoriteListFetchResult(
    val medias: List<FavMediaItem>,
    val reportedTotalCount: Int,
    val folderInfo: FavFolderInfo? = null
)

data class SyncPipelineResult(
    val bundle: LibraryExportBundle,
    val traces: List<SongProcessTrace>,
    val aiSuccessCount: Int,
    val aiCalledCount: Int,
    val aiCacheHitCount: Int,
    val catalogDirectHitCount: Int,
    val lastAiError: String?
)

/**
 * B 站收藏夹抓取与曲库清洗统一核心流水线（Android 与 PC 工具共用完全一致的算法与日志轨迹）
 */
object SyncPipeline {

    private val fidRegex = Regex("(?i)[?&]fid=(\\d+)")
    private val mlRegex = Regex("(?i)ml(\\d+)")
    private val medialistUrlRegex = Regex("medialist/(?:detail|play)/(\\d+)")
    private val imasSubBranchPrefixes = listOf("偶像大师 ", "偶像大师.", "学园偶像大师")

    fun parseMediaId(input: String): Long? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null

        val fidMatch = fidRegex.find(trimmed)
        if (fidMatch != null) {
            return fidMatch.groupValues[1].toLongOrNull()
        }

        val mlMatch = mlRegex.find(trimmed)
        if (mlMatch != null) {
            return mlMatch.groupValues[1].toLongOrNull()
        }

        val urlMatch = medialistUrlRegex.find(trimmed)
        if (urlMatch != null) {
            return urlMatch.groupValues[1].toLongOrNull()
        }

        return trimmed.toLongOrNull()
    }

    fun isInvalidRemoteMedia(media: FavMediaItem): Boolean {
        return media.attr == 9 || DuplicateGroupAssigner.isInvalidPlaceholderTitle(media.title)
    }

    /**
     * 对比远端收藏夹轻量化视频列表与本地基线：
     * - 已被用户在本地清理屏蔽的失效视频（local.isInvalid == true）若远端仍为失效状态，直接跳过，不再反复同步出现；
     * - 仅当 bvid 存在、标题一致、分P数一致、总时长(duration)一致且本地至少有一条对应歌曲时，视为未变动；
     * - 本地存在(归属于当前收藏夹且未被屏蔽)但远端收藏夹不再返回的 bvid 归入 removedBvids（待确认移除）。
     */
    fun classifyFavoriteDiff(
        remoteMedias: List<FavMediaItem>,
        localSnapshots: Map<String, ExistingVideoSnapshot>,
        targetMediaId: Long
    ): FavoriteIncrementalDiff {
        val distinctRemote = remoteMedias.distinctBy { it.bvid }
        val remoteBvids = HashSet<String>(distinctRemote.size * 2)
        val unchanged = mutableListOf<FavMediaItem>()
        val changedOrNew = mutableListOf<FavMediaItem>()

        for (media in distinctRemote) {
            remoteBvids.add(media.bvid)
            val local = localSnapshots[media.bvid]
            val isBlockedInvalid = local != null && local.isInvalid && isInvalidRemoteMedia(media)
            val isUnchanged = isBlockedInvalid || (
                local != null &&
                    !local.isInvalid &&
                    local.songCount > 0 &&
                    local.title == media.title &&
                    local.pageCount == media.page &&
                    local.totalDuration == media.duration
                )
            if (isUnchanged) {
                unchanged.add(media)
            } else {
                changedOrNew.add(media)
            }
        }

        val removedBvids = localSnapshots.values
            .filter { it.mediaId == targetMediaId && !it.isInvalid && !remoteBvids.contains(it.bvid) }
            .map { it.bvid }

        return FavoriteIncrementalDiff(
            unchangedMedias = unchanged,
            changedOrNewMedias = changedOrNew,
            removedBvids = removedBvids
        )
    }

    suspend fun fetchRawFavoriteVideos(
        api: BilibiliApi,
        mediaId: Long,
        onFavProgress: (current: Int, total: Int, message: String) -> Unit = { _, _, _ -> },
        onDetailProgress: (current: Int, total: Int, message: String) -> Unit = { _, _, _ -> }
    ): List<FetchedVideoData> = withContext(Dispatchers.IO) {
        val listResult = fetchAllFavoriteMediasWithMeta(api, mediaId, onFavProgress)
        fetchVideoDetailsForMedias(api, listResult.medias, onDetailProgress)
    }

    /**
     * 仅拉取第 1 页第 1 条用于校验公开收藏夹是否存在并预览标题、创建者与条目数
     */
    suspend fun fetchFavoriteFolderPreview(
        api: BilibiliApi,
        mediaId: Long
    ): FavFolderInfo = withContext(Dispatchers.IO) {
        val res = api.getFavoriteList(mediaId = mediaId, pageNum = 1, pageSize = 1)
        if (res.code != 0 || res.data == null) {
            val reason = res.message.ifBlank { "未知错误" }
            throw IllegalStateException("无法读取收藏夹（code=${res.code}: $reason），请确认其为公开收藏夹且编号正确")
        }
        res.data.info ?: FavFolderInfo(id = mediaId)
    }

    suspend fun fetchAllFavoriteMediasWithMeta(
        api: BilibiliApi,
        mediaId: Long,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> }
    ): FavoriteListFetchResult = withContext(Dispatchers.IO) {
        val pageSize = 20
        val firstRes = api.getFavoriteList(mediaId = mediaId, pageNum = 1, pageSize = pageSize)
        if (firstRes.code != 0 || firstRes.data == null) {
            throw IllegalStateException("获取收藏夹失败: code=${firstRes.code}, msg=${firstRes.message}")
        }
        val firstData = firstRes.data
        val folderInfo = firstData.info
        var totalCount = firstData.info?.mediaCount ?: 0
        val firstMedias = firstData.medias.orEmpty()
        val allMedias = ArrayList<FavMediaItem>(maxOf(firstMedias.size, totalCount))
        allMedias.addAll(firstMedias)
        onProgress(allMedias.size, totalCount, "正在拉取收藏夹 [${allMedias.size}/$totalCount]")

        if (!firstData.hasMore || firstMedias.isEmpty()) {
            return@withContext FavoriteListFetchResult(
                medias = allMedias,
                reportedTotalCount = totalCount,
                folderInfo = folderInfo
            )
        }

        val expectedTotalPages = if (totalCount > pageSize) {
            (totalCount + pageSize - 1) / pageSize
        } else {
            1
        }

        var nextPageNum = 2
        if (expectedTotalPages >= 2) {
            val pageCountToFetch = expectedTotalPages - 1
            val pageResults = arrayOfNulls<List<FavMediaItem>>(pageCountToFetch)
            val pageHasMoreFlags = BooleanArray(pageCountToFetch)
            val loadedCounter = AtomicInteger(firstMedias.size)
            val nextIdx = AtomicInteger(0)
            val concurrency = minOf(
                pageCountToFetch,
                if (com.karanavi.app.data.api.ApiClient.cookieHeader.isNotBlank()) 6 else 4
            )

            coroutineScope {
                repeat(concurrency) {
                    launch {
                        while (true) {
                            val slot = nextIdx.getAndIncrement()
                            if (slot >= pageCountToFetch) break
                            val pageNum = slot + 2
                            val res = api.getFavoriteList(mediaId = mediaId, pageNum = pageNum, pageSize = pageSize)
                            if (res.code != 0 || res.data == null) {
                                throw IllegalStateException("获取收藏夹失败: code=${res.code}, msg=${res.message}")
                            }
                            val medias = res.data.medias.orEmpty()
                            pageResults[slot] = medias
                            pageHasMoreFlags[slot] = res.data.hasMore
                            val loaded = loadedCounter.addAndGet(medias.size)
                            onProgress(loaded, totalCount, "正在拉取收藏夹 [$loaded/$totalCount]")
                        }
                    }
                }
            }

            for (slot in 0 until pageCountToFetch) {
                val medias = pageResults[slot].orEmpty()
                if (medias.isEmpty()) break
                allMedias.addAll(medias)
            }
            nextPageNum = expectedTotalPages + 1

            // 若拉取过程中远端总数增长导致最后一页仍 hasMore=true，顺序补拉剩余尾页
            var hasMoreTail = pageHasMoreFlags[pageCountToFetch - 1] && !pageResults[pageCountToFetch - 1].isNullOrEmpty()
            while (hasMoreTail) {
                val res = api.getFavoriteList(mediaId = mediaId, pageNum = nextPageNum, pageSize = pageSize)
                if (res.code != 0 || res.data == null) {
                    throw IllegalStateException("获取收藏夹失败: code=${res.code}, msg=${res.message}")
                }
                val data = res.data
                totalCount = data.info?.mediaCount ?: totalCount
                val medias = data.medias.orEmpty()
                if (medias.isEmpty()) break
                allMedias.addAll(medias)
                hasMoreTail = data.hasMore
                onProgress(allMedias.size, totalCount, "正在拉取收藏夹 [${allMedias.size}/$totalCount]")
                nextPageNum++
            }
        } else {
            var hasMore = true
            while (hasMore) {
                val res = api.getFavoriteList(mediaId = mediaId, pageNum = nextPageNum, pageSize = pageSize)
                if (res.code != 0 || res.data == null) {
                    throw IllegalStateException("获取收藏夹失败: code=${res.code}, msg=${res.message}")
                }
                val data = res.data
                totalCount = data.info?.mediaCount ?: totalCount
                val medias = data.medias.orEmpty()
                if (medias.isEmpty()) break
                allMedias.addAll(medias)
                hasMore = data.hasMore
                onProgress(allMedias.size, totalCount, "正在拉取收藏夹 [${allMedias.size}/$totalCount]")
                nextPageNum++
            }
        }

        FavoriteListFetchResult(
            medias = allMedias,
            reportedTotalCount = maxOf(totalCount, allMedias.size),
            folderInfo = folderInfo
        )
    }

    suspend fun fetchVideoDetailsForMedias(
        api: BilibiliApi,
        medias: List<FavMediaItem>,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> }
    ): List<FetchedVideoData> = withContext(Dispatchers.IO) {
        if (medias.isEmpty()) return@withContext emptyList()
        onProgress(0, medias.size, "正在解析分P与标签 [0/${medias.size}]")
        fetchVideoDetailsAndTags(api, medias, onProgress)
    }

    private suspend fun fetchVideoDetailsAndTags(
        api: BilibiliApi,
        allMedias: List<FavMediaItem>,
        onProgress: (Int, Int, String) -> Unit
    ): List<FetchedVideoData> = withContext(Dispatchers.IO) {
        val concurrency = minOf(
            allMedias.size,
            if (com.karanavi.app.data.api.ApiClient.cookieHeader.isNotBlank()) 6 else 4
        )
        val results = arrayOfNulls<FetchedVideoData>(allMedias.size)
        val nextIdx = AtomicInteger(0)
        val completedCount = AtomicInteger(0)

        coroutineScope {
            repeat(concurrency) {
                launch {
                    while (true) {
                        val idx = nextIdx.getAndIncrement()
                        if (idx >= allMedias.size) break
                        val media = allMedias[idx]
                        var pages: List<VideoPageItem> = emptyList()
                        var tags: List<String> = emptyList()

                        if (media.page > 1) {
                            // 优先用 view/detail 单次请求同时拿到分P和标签，请求数减半
                            val bundleResp = runCatching { api.getVideoViewDetailBundle(media.bvid) }.getOrNull()
                            val bundleData = if (bundleResp?.code == 0) bundleResp.data else null
                            if (bundleData != null && !bundleData.view?.pages.isNullOrEmpty()) {
                                pages = bundleData.view.pages.orEmpty()
                                tags = bundleData.tags.orEmpty()
                                    .map { it.tagName }
                                    .filter { it.isNotBlank() }
                            } else {
                                // 异常回退保持串行，避免风控高峰期并发数翻倍加剧 412
                                pages = runCatching { api.getVideoDetail(media.bvid).data?.pages.orEmpty() }
                                    .getOrDefault(emptyList())
                                tags = runCatching {
                                    api.getVideoTags(media.id).data.orEmpty()
                                        .map { it.tagName }
                                        .filter { it.isNotBlank() }
                                }.getOrDefault(emptyList())
                            }
                        } else {
                            tags = runCatching {
                                api.getVideoTags(media.id).data.orEmpty()
                                    .map { it.tagName }
                                    .filter { it.isNotBlank() }
                            }.getOrDefault(emptyList())
                        }

                        results[idx] = FetchedVideoData(media = media, pages = pages, tags = tags)
                        val done = completedCount.incrementAndGet()
                        onProgress(done, allMedias.size, "正在解析分P与标签 [$done/${allMedias.size}]")
                    }
                }
            }
        }

        results.map { it!! }
    }

    private data class RawSongEntry(
        val media: FavMediaItem,
        val songResult: ParsedSongResult,
        val tags: List<String>
    )

    fun buildRawTitleForAi(partTitle: String, videoTitle: String): String {
        val part = partTitle.trim()
        val video = videoTitle.trim()
        return if (part.isNotEmpty() && part != video) {
            "$video - $part"
        } else {
            video
        }
    }

    /**
     * 综合曲库匹配、本地 IP 规则与 AI 返回的 IP 字段，归一化并裁剪祖先路径
     */
    fun resolvePrunedIpPaths(
        partTitle: String,
        videoTitle: String,
        tags: List<String>,
        catalogMatch: IdolmasterMatchResult?,
        aiIp: String?,
        description: String = "",
        cleanArtist: String? = null
    ): Pair<List<List<String>>, List<List<String>>> {
        val ipRules = IpClassifier.matchIpPaths(
            partTitle = partTitle,
            videoTitle = videoTitle,
            tags = tags,
            description = description
        )
        val directPaths = linkedSetOf<List<String>>()
        if (catalogMatch != null) {
            directPaths.addAll(catalogMatch.ipPaths)
        }
        directPaths.addAll(ipRules)
        if (!aiIp.isNullOrBlank() &&
            !aiIp.equals("null", ignoreCase = true) &&
            !aiIp.equals("None", ignoreCase = true)
        ) {
            val normalizedAi = normalizeAiIpPath(aiIp)
            val isArtistEcho = normalizedAi.size == 1 &&
                !cleanArtist.isNullOrBlank() &&
                normalizedAi.first().equals(cleanArtist.trim(), ignoreCase = true) &&
                !IpClassifier.matchesKnownIpSegment(normalizedAi.first())
            if (normalizedAi.isNotEmpty() && !isArtistEcho) {
                directPaths.add(normalizedAi)
            }
        }
        return ipRules to pruneAncestorIpPaths(directPaths)
    }

    private fun prepareRawEntriesWithCatalog(
        fetchedVideos: List<FetchedVideoData>,
        catalog: IdolmasterCatalog?,
        manualOverrideKeys: Set<Pair<String, Int>>
    ): Pair<List<RawSongEntry>, List<IdolmasterMatchResult?>> {
        val rawSongList = fetchedVideos.flatMap { video ->
            val parsedSongs = VocalSplitDetector.parsePages(
                videoTitle = video.media.title,
                pages = video.pages
            )
            parsedSongs.map { songItem -> RawSongEntry(video.media, songItem, video.tags) }
        }

        val videoCache = IdolmasterCatalog.VideoMatchCache()
        val firstPassMatches: MutableList<IdolmasterMatchResult?> = rawSongList.map { entry ->
            val key = entry.media.bvid to entry.songResult.defaultPageNum
            if (manualOverrideKeys.contains(key)) {
                null
            } else {
                catalog?.matchWithCache(
                    partTitle = entry.songResult.partTitle,
                    videoTitle = entry.media.title,
                    tags = entry.tags,
                    videoCache = videoCache
                )
            }
        }.toMutableList()

        // 对包含多首曲目的合集视频：若已有 >=2 首命中偶像大师曲库，说明整条视频具备偶像大师上下文，
        // 借此为同视频下未命中的短曲名分 P 提供视频级上下文与主分支消歧提示（不跨曲传播 IP）
        if (catalog != null) {
            val indicesByBvid = rawSongList.indices.groupBy { rawSongList[it].media.bvid }
            for ((_, partIndices) in indicesByBvid) {
                if (partIndices.size < 2) continue
                val matchedInVideo = partIndices.mapNotNull { firstPassMatches[it] }
                if (matchedInVideo.size < 2) continue

                val branchCounts = mutableMapOf<String, Int>()
                for (m in matchedInVideo) {
                    val leafBranches = m.ipPaths.mapNotNull { it.lastOrNull() }.distinct()
                    if (leafBranches.size == 1) {
                        val b = leafBranches.first()
                        branchCounts[b] = (branchCounts[b] ?: 0) + 1
                    }
                }
                val topBranch = branchCounts.maxByOrNull { it.value }
                val dominantBranch = if (topBranch != null && topBranch.value * 10 >= matchedInVideo.size * 6) {
                    topBranch.key
                } else {
                    null
                }

                for (idx in partIndices) {
                    if (firstPassMatches[idx] != null) continue
                    val entry = rawSongList[idx]
                    val key = entry.media.bvid to entry.songResult.defaultPageNum
                    if (manualOverrideKeys.contains(key)) continue
                    firstPassMatches[idx] = catalog.matchWithCache(
                        partTitle = entry.songResult.partTitle,
                        videoTitle = entry.media.title,
                        tags = entry.tags,
                        extraVideoContext = true,
                        extraBranchHint = dominantBranch,
                        videoCache = videoCache
                    )
                }
            }
        }

        return rawSongList to firstPassMatches
    }

    /**
     * 提取在无 API Key 模式下需要人工喂给外部对话式 LLM 的待清洗条目（已跳过内置曲库直出及已有 AI 缓存条目）
     */
    fun collectAiPromptCandidates(
        fetchedVideos: List<FetchedVideoData>,
        catalog: IdolmasterCatalog?,
        aiCache: Map<String, AiCleanedSong>? = null,
        useAiCache: Boolean = true
    ): List<SongToClean> {
        val (rawSongList, catalogMatches) = prepareRawEntriesWithCatalog(
            fetchedVideos = fetchedVideos,
            catalog = catalog,
            manualOverrideKeys = emptySet()
        )
        return rawSongList.indices.mapNotNull { idx ->
            val match = catalogMatches[idx]
            if (match != null && !match.isCover) return@mapNotNull null
            val entry = rawSongList[idx]
            val rawTitle = buildRawTitleForAi(entry.songResult.partTitle, entry.media.title)
            val cacheKey = aiCacheKey(rawTitle, entry.tags)
            if (useAiCache && aiCache?.containsKey(cacheKey) == true) return@mapNotNull null
            SongToClean(
                id = idx.toLong(),
                rawTitle = rawTitle,
                tags = entry.tags
            )
        }
    }

    suspend fun processFetchedVideos(
        mediaId: Long,
        fetchedVideos: List<FetchedVideoData>,
        catalog: IdolmasterCatalog?,
        aiConfig: SyncAiConfig = SyncAiConfig(),
        manualOverrideKeys: Set<Pair<String, Int>> = emptySet(),
        aiCache: MutableMap<String, AiCleanedSong>? = null,
        useAiCache: Boolean = true,
        skipDuplicateDetection: Boolean = false,
        folderInfo: FavFolderInfo? = null,
        collectTraces: Boolean = true,
        onAiProgress: (current: Int, total: Int, message: String) -> Unit = { _, _, _ -> },
        logger: (String) -> Unit = {}
    ): SyncPipelineResult = withContext(Dispatchers.Default) {
        val (rawSongList, catalogMatches) = prepareRawEntriesWithCatalog(
            fetchedVideos = fetchedVideos,
            catalog = catalog,
            manualOverrideKeys = manualOverrideKeys
        )

        val catalogDirectHitCount = catalogMatches.count { it != null && !it.isCover }
        val catalogCoverHitCount = catalogMatches.count { it != null && it.isCover }

        val rawTitlesByIndex = Array(rawSongList.size) { idx ->
            val entry = rawSongList[idx]
            buildRawTitleForAi(entry.songResult.partTitle, entry.media.title)
        }

        val indicesNeedingAi = rawSongList.indices.filter { idx ->
            val entry = rawSongList[idx]
            val key = entry.media.bvid to entry.songResult.defaultPageNum
            val match = catalogMatches[idx]
            !manualOverrideKeys.contains(key) && (match == null || match.isCover)
        }

        val aiResultMap = ConcurrentHashMap<Long, AiCleanedSong>()
        val aiFromCacheIndices = mutableSetOf<Int>()
        val indicesToCallApi = mutableListOf<Int>()
        val cacheKeysByIndex = if (aiCache != null) HashMap<Int, String>(indicesNeedingAi.size) else null

        for (idx in indicesNeedingAi) {
            val entry = rawSongList[idx]
            val rawTitle = rawTitlesByIndex[idx]
            val cacheKey = if (aiCache != null) {
                aiCacheKey(rawTitle, entry.tags).also { cacheKeysByIndex?.put(idx, it) }
            } else {
                null
            }
            val cached = if (useAiCache && cacheKey != null) aiCache?.get(cacheKey) else null
            if (cached != null) {
                aiResultMap[idx.toLong()] = cached.copy(id = idx.toLong())
                aiFromCacheIndices.add(idx)
            } else {
                indicesToCallApi.add(idx)
            }
        }

        val aiSuccessCount = AtomicInteger(0)
        val lastAiError = AtomicReference<String?>(null)
        val canCallAiApi = aiConfig.apiKey.isNotBlank() &&
            aiConfig.baseUrl.isNotBlank() &&
            aiConfig.model.isNotBlank()

        if (canCallAiApi && indicesToCallApi.isNotEmpty()) {
            runAiBatchCleaning(
                aiConfig = aiConfig,
                indices = indicesToCallApi,
                getRawTitle = { idx -> rawTitlesByIndex[idx] },
                getTags = { idx -> rawSongList[idx].tags },
                aiResultMap = aiResultMap,
                aiSuccessCount = aiSuccessCount,
                lastAiError = lastAiError,
                onProgress = onAiProgress,
                logger = logger
            )
            if (aiCache != null && cacheKeysByIndex != null) {
                for (idx in indicesToCallApi) {
                    val cleaned = aiResultMap[idx.toLong()] ?: continue
                    val cacheKey = cacheKeysByIndex[idx] ?: continue
                    aiCache[cacheKey] = cleaned.copy(id = 0L)
                }
            }
        } else {
            onAiProgress(0, rawSongList.size, "正在本地清洗曲库...")
        }

        val videoRecords = fetchedVideos.map { video ->
            val media = video.media
            ExportVideoRecord(
                bvid = media.bvid,
                aid = media.id,
                title = media.title,
                description = media.intro,
                coverUrl = media.cover,
                upperName = media.upper?.name ?: "",
                upperMid = media.upper?.mid ?: 0L,
                totalDuration = media.duration,
                pageCount = media.page,
                favTime = media.fav_time,
                mediaId = mediaId
            )
        }

        val interimSongs = ArrayList<ExportSongRecord>(rawSongList.size)
        val songIpRuleMatchesList = if (collectTraces) ArrayList<List<List<String>>>(rawSongList.size) else null
        val aiTraceStatusList = if (collectTraces) ArrayList<AiTraceInfo>(rawSongList.size) else null
        var localFallbackCount = 0

        rawSongList.forEachIndexed { index, entry ->
            val media = entry.media
            val item = entry.songResult
            val tags = entry.tags
            val key = media.bvid to item.defaultPageNum
            val isManual = manualOverrideKeys.contains(key)
            val catalogMatch = catalogMatches[index]
            val aiCleaned = aiResultMap[index.toLong()]

            if (aiTraceStatusList != null) {
                val rawTitleSent = rawTitlesByIndex[index]
                val aiTrace = when {
                    isManual -> AiTraceInfo(status = "SKIPPED_MANUAL")
                    catalogMatch != null && !catalogMatch.isCover -> AiTraceInfo(status = "SKIPPED_CATALOG_DIRECT")
                    index in aiFromCacheIndices -> AiTraceInfo(
                        status = "CACHE_HIT",
                        rawTitleSent = rawTitleSent,
                        aiSong = aiCleaned?.song,
                        aiArtist = aiCleaned?.artist,
                        aiIp = aiCleaned?.ip,
                        aiLang = aiCleaned?.lang
                    )
                    aiConfig.apiKey.isBlank() -> AiTraceInfo(status = "SKIPPED_NO_API_KEY")
                    aiCleaned != null -> AiTraceInfo(
                        status = "AI_CALLED",
                        rawTitleSent = rawTitleSent,
                        aiSong = aiCleaned.song,
                        aiArtist = aiCleaned.artist,
                        aiIp = aiCleaned.ip,
                        aiLang = aiCleaned.lang
                    )
                    else -> AiTraceInfo(status = "AI_EMPTY_OR_FAILED", rawTitleSent = rawTitleSent)
                }
                aiTraceStatusList.add(aiTrace)
            }

            val cleanSongName: String
            val cleanArtist: String?
            val identifiedIp: String?

            if (isManual) {
                cleanSongName = item.partTitle
                cleanArtist = null
                identifiedIp = null
            } else if (catalogMatch != null && !catalogMatch.isCover) {
                cleanSongName = catalogMatch.songName
                cleanArtist = catalogMatch.originalArtist ?: ArtistExtractor.extract(
                    rawTitle = item.partTitle,
                    videoTitle = media.title,
                    tags = tags,
                    upperName = media.upper?.name.orEmpty()
                ).artist
                identifiedIp = null
            } else if (catalogMatch != null && catalogMatch.isCover) {
                cleanSongName = catalogMatch.songName
                cleanArtist = aiCleaned?.artist
                    ?: IdolmasterCatalog.extractCoverArtist(item.partTitle, media.title, catalogMatch.songName)
                identifiedIp = null
            } else if (aiCleaned != null && aiCleaned.song.isNotBlank()) {
                cleanSongName = aiCleaned.song
                cleanArtist = aiCleaned.artist
                identifiedIp = aiCleaned.ip
            } else {
                localFallbackCount++
                val extracted = ArtistExtractor.extract(
                    rawTitle = item.partTitle,
                    videoTitle = media.title,
                    tags = tags,
                    upperName = media.upper?.name.orEmpty()
                )
                cleanSongName = extracted.songName
                cleanArtist = extracted.artist
                identifiedIp = null
            }

            val (ipRules, prunedPaths) = resolvePrunedIpPaths(
                partTitle = item.partTitle,
                videoTitle = media.title,
                tags = tags,
                catalogMatch = catalogMatch,
                aiIp = identifiedIp,
                description = media.intro,
                cleanArtist = cleanArtist
            )
            songIpRuleMatchesList?.add(ipRules)

            val lang: String = when {
                isManual -> LanguageClassifier.classify(
                    partTitle = item.partTitle,
                    videoTitle = media.title,
                    tags = tags,
                    matchedIpPaths = prunedPaths
                )
                catalogMatch != null && !catalogMatch.isCover -> LanguageClassifier.classify(
                    partTitle = item.partTitle,
                    videoTitle = media.title,
                    tags = tags,
                    defaultLanguage = catalogMatch.language,
                    matchedIpPaths = prunedPaths,
                    cleanArtist = cleanArtist
                )
                catalogMatch != null && catalogMatch.isCover -> SongLanguage.normalizeLabel(aiCleaned?.lang)
                    ?: LanguageClassifier.classify(
                        partTitle = item.partTitle,
                        videoTitle = media.title,
                        tags = tags,
                        defaultLanguage = catalogMatch.language,
                        matchedIpPaths = prunedPaths,
                        cleanArtist = cleanArtist
                    )
                aiCleaned != null && aiCleaned.song.isNotBlank() -> SongLanguage.normalizeLabel(aiCleaned.lang)
                    ?: LanguageClassifier.classify(
                        partTitle = item.partTitle,
                        videoTitle = media.title,
                        tags = tags,
                        matchedIpPaths = prunedPaths,
                        cleanArtist = cleanArtist
                    )
                else -> LanguageClassifier.classify(
                    partTitle = item.partTitle,
                    videoTitle = media.title,
                    tags = tags,
                    matchedIpPaths = prunedPaths,
                    cleanArtist = cleanArtist
                )
            }

            interimSongs.add(
                ExportSongRecord(
                    bvid = media.bvid,
                    pageNum = item.defaultPageNum,
                    cid = item.cid,
                    partTitle = item.partTitle,
                    duration = media.duration,
                    cleanSongName = cleanSongName,
                    cleanArtist = cleanArtist,
                    language = lang,
                    duplicateGroupId = null,
                    hasVocalVariants = item.hasVocalVariants,
                    offVocalPageNum = item.offVocalPageNum,
                    onVocalPageNum = item.onVocalPageNum,
                    ipPaths = prunedPaths
                )
            )
        }

        val finalSongs = if (skipDuplicateDetection) {
            interimSongs
        } else {
            val groupIds = DuplicateGroupAssigner.computeGroupIds(
                interimSongs.map { DuplicateKeyItem(it.cleanSongName, it.partTitle) }
            )
            interimSongs.mapIndexed { idx, song ->
                val gid = groupIds[idx]
                if (gid == null) song else song.copy(duplicateGroupId = gid)
            }
        }

        val traces = if (collectTraces && aiTraceStatusList != null && songIpRuleMatchesList != null) {
            rawSongList.mapIndexed { idx, entry ->
                val match = catalogMatches[idx]
                val finalSong = finalSongs[idx]
                SongProcessTrace(
                    index = idx,
                    bvid = entry.media.bvid,
                    pageNum = entry.songResult.defaultPageNum,
                    videoTitle = entry.media.title,
                    partTitle = entry.songResult.partTitle,
                    tags = entry.tags,
                    hasVocalVariants = entry.songResult.hasVocalVariants,
                    offVocalPageNum = entry.songResult.offVocalPageNum,
                    onVocalPageNum = entry.songResult.onVocalPageNum,
                    catalog = if (match != null) {
                        CatalogTraceInfo(
                            matched = true,
                            matchType = match.matchType,
                            matchedCandidate = match.matchedCandidate,
                            hasImasContext = match.hasImasContext,
                            isCover = match.isCover,
                            songName = match.songName,
                            originalArtist = match.originalArtist,
                            catalogIpPaths = match.ipPaths,
                            catalogLanguage = match.language,
                            disambiguationDetail = match.disambiguationDetail
                        )
                    } else {
                        CatalogTraceInfo(matched = false)
                    },
                    ai = aiTraceStatusList[idx],
                    ipRuleMatches = songIpRuleMatchesList[idx],
                    finalSongName = finalSong.cleanSongName,
                    finalArtist = finalSong.cleanArtist,
                    finalLanguage = finalSong.language ?: "",
                    finalIpPaths = finalSong.ipPaths,
                    finalDuplicateGroupId = finalSong.duplicateGroupId
                )
            }
        } else {
            emptyList()
        }

        val actualAiCalledCount = if (canCallAiApi) indicesToCallApi.size else 0
        val stats = ExportStats(
            totalVideos = videoRecords.size,
            totalSongs = finalSongs.size,
            catalogDirectHits = catalogDirectHitCount,
            catalogCoverHits = catalogCoverHitCount,
            aiCalledCount = actualAiCalledCount,
            aiCacheHitCount = aiFromCacheIndices.size,
            aiSuccessCount = aiSuccessCount.get() + aiFromCacheIndices.size,
            localFallbackCount = localFallbackCount
        )

        val bundle = LibraryExportBundle(
            version = 1,
            mediaId = mediaId,
            folderTitle = folderInfo?.title.orEmpty(),
            creatorName = folderInfo?.upper?.name.orEmpty(),
            creatorMid = folderInfo?.upper?.mid ?: 0L,
            folderMediaCount = folderInfo?.mediaCount ?: videoRecords.size,
            exportedAtIso = Instant.now().toString(),
            stats = stats,
            videos = videoRecords,
            songs = finalSongs
        )

        SyncPipelineResult(
            bundle = bundle,
            traces = traces,
            aiSuccessCount = aiSuccessCount.get() + aiFromCacheIndices.size,
            aiCalledCount = actualAiCalledCount,
            aiCacheHitCount = aiFromCacheIndices.size,
            catalogDirectHitCount = catalogDirectHitCount,
            lastAiError = lastAiError.get()
        )
    }

    suspend fun runAiBatchCleaning(
        aiConfig: SyncAiConfig,
        indices: List<Int>,
        getRawTitle: (Int) -> String,
        getTags: (Int) -> List<String>,
        aiResultMap: ConcurrentHashMap<Long, AiCleanedSong>,
        aiSuccessCount: AtomicInteger,
        lastAiError: AtomicReference<String?>,
        onProgress: (Int, Int, String) -> Unit,
        logger: (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        val chunkSize = 50
        val chunks = indices.chunked(chunkSize)
        val aiSemaphore = Semaphore(3)
        val aiCompletedItems = AtomicInteger(0)
        val totalToClean = indices.size

        onProgress(0, totalToClean, "正在AI清洗曲库 [0/$totalToClean]")

        chunks.map { chunk ->
            async {
                aiSemaphore.withPermit {
                    val songsToClean = chunk.map { idx ->
                        SongToClean(
                            id = idx.toLong(),
                            rawTitle = getRawTitle(idx),
                            tags = getTags(idx)
                        )
                    }
                    try {
                        val cleaned = AiBatchCleaner.cleanBatch(
                            baseUrl = aiConfig.baseUrl,
                            apiKey = aiConfig.apiKey,
                            model = aiConfig.model,
                            items = songsToClean,
                            logger = logger
                        )
                        if (cleaned.isNotEmpty()) {
                            aiResultMap.putAll(cleaned)
                            aiSuccessCount.addAndGet(cleaned.size)
                        } else {
                            lastAiError.compareAndSet(null, "AI未返回有效条目")
                        }
                    } catch (e: Exception) {
                        lastAiError.set(e.message ?: "网络请求失败")
                        logger("AI Batch error: ${e.message}")
                    } finally {
                        val done = aiCompletedItems.addAndGet(chunk.size).coerceAtMost(totalToClean)
                        onProgress(done, totalToClean, "正在AI清洗曲库 [$done/$totalToClean]")
                    }
                }
            }
        }.awaitAll()
    }

    fun aiCacheKey(rawTitle: String, tags: List<String>): String {
        return "${rawTitle.trim()}|||${tags.joinToString("|") { it.trim() }}"
    }

    private fun pruneAncestorIpPaths(paths: Collection<List<String>>): List<List<String>> {
        val unique = linkedMapOf<List<String>, List<String>>()
        for (path in paths) {
            val cleaned = path.map { it.trim() }.filter { it.isNotEmpty() }
            if (cleaned.isEmpty()) continue
            val lowerKey = cleaned.map { it.lowercase() }
            unique.putIfAbsent(lowerKey, cleaned)
        }
        val entries = unique.entries.toList()
        return entries.filter { (candKey, _) ->
            entries.none { (otherKey, _) ->
                otherKey.size > candKey.size && otherKey.subList(0, candKey.size) == candKey
            }
        }.map { it.value }
    }

    private fun normalizeAiIpPath(rawIp: String): List<String> {
        val canonical = IpClassifier.resolveCanonicalPath(rawIp)
        if (canonical.isNotEmpty()) {
            return canonical
        }
        val trimmed = rawIp.trim()
        return if (trimmed.isEmpty()) emptyList() else listOf(trimmed)
    }
}
