package com.karanavi.app.data.repository

import android.util.Log
import androidx.room.withTransaction
import com.karanavi.app.data.api.ai.AiBatchCleaner
import com.karanavi.app.data.api.ai.AiCleanedSong
import com.karanavi.app.data.api.ai.OpenAiCompatibleClient
import com.karanavi.app.data.api.ai.SongToClean
import com.karanavi.app.data.db.AppDatabase
import com.karanavi.app.data.db.entity.SongEntity
import com.karanavi.app.data.db.entity.VideoEntity
import com.karanavi.app.domain.classifier.ArtistExtractor
import com.karanavi.app.domain.classifier.IdolmasterCatalog
import com.karanavi.app.domain.classifier.IdolmasterMatchResult
import com.karanavi.app.domain.classifier.LanguageClassifier
import com.karanavi.app.domain.model.SongLanguage
import com.karanavi.app.domain.sync.SyncAiConfig
import com.karanavi.app.domain.sync.SyncPipeline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * AI 服务与曲库重洗管理器：收口 OpenAI 兼容连通测速、模型拉取、本地重洗与对话式 LLM Prompt 导出/回填。
 */
class LibraryAiCleanManager(
    private val db: AppDatabase,
    private val syncStateHolder: SyncStateHolder,
    private val songRepository: SongRepository,
    private val categoryRepository: CategoryRepository,
    private val openAiClient: OpenAiCompatibleClient,
    private val aiBatchCleaner: AiBatchCleaner,
    private val catalogProvider: () -> IdolmasterCatalog? = { null }
) {
    private val folderDao = db.favoriteFolderDao()
    private val videoDao = db.videoDao()
    private val songDao = db.songDao()

    suspend fun testConnection(
        baseUrl: String,
        apiKey: String,
        model: String
    ): Result<Long> = withContext(Dispatchers.IO) {
        openAiClient.testConnection(
            baseUrl = baseUrl.trim(),
            apiKey = apiKey.trim(),
            model = model.trim()
        )
    }

    suspend fun fetchAvailableModels(
        baseUrl: String,
        apiKey: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        openAiClient.fetchAvailableModels(
            baseUrl = baseUrl.trim(),
            apiKey = apiKey.trim()
        )
    }

    suspend fun parseAiJsonSafely(rawText: String): List<AiCleanedSong> = withContext(Dispatchers.Default) {
        AiBatchCleaner.parseAiJsonSafely(rawText)
    }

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

    suspend fun parseAndApplyManualAiText(rawText: String): ManualAiImportResult {
        val parsed = parseAiJsonSafely(rawText)
        if (parsed.isEmpty()) {
            return ManualAiImportResult(
                totalParsedCount = 0,
                appliedCount = 0,
                skippedManualCount = 0,
                unmatchedCount = 0
            )
        }
        return applyAiCleanedSongs(parsed)
    }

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
                        categoryRepository.batchAssignAutoIpCategories(mediaId, songIdToPaths)
                    }
                    for ((mediaId, touchedIds) in touchedByMediaId) {
                        songRepository.reconcileLibraryDuplicates(mediaId, touchedIds)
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

    suspend fun recleanLocalLibrary(
        targetMediaId: Long?,
        aiConfig: AiConfig,
        onProgress: (current: Int, total: Int, message: String) -> Unit = { _, _, _ -> }
    ): Result<LocalRecleanResult> = withContext(Dispatchers.IO) {
        if (!syncStateHolder.tryAcquireSyncLock()) {
            return@withContext Result.failure(IllegalStateException("当前正在同步或清洗曲库，请稍候再试"))
        }
        try {
            val outcome = runCatching {
                val targetMediaIds = if (targetMediaId != null && targetMediaId > 0L) {
                    listOf(targetMediaId)
                } else {
                    folderDao.getAllFoldersOnce().map { it.mediaId }
                }
                if (targetMediaIds.isEmpty()) {
                    error("本地暂无收藏夹可清洗")
                }

                currentCoroutineContext().ensureActive()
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
                    currentCoroutineContext().ensureActive()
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

                currentCoroutineContext().ensureActive()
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
                        aiCleaner = aiBatchCleaner,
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
                val reportStep = (entries.size / 20).coerceAtLeast(10)

                entries.forEachIndexed { idx, entry ->
                    if (idx % 25 == 0) currentCoroutineContext().ensureActive()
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
                        catalogMatch != null && !catalogMatch.isCover -> if (catalogMatch.isCustom && !catalogMatch.language.isNullOrBlank()) {
                            catalogMatch.language
                        } else {
                            LanguageClassifier.classify(
                                partTitle = song.partTitle,
                                videoTitle = video.title,
                                tags = tags,
                                defaultLanguage = catalogMatch.language ?: SongLanguage.MANDARIN.label,
                                matchedIpPaths = prunedPaths,
                                cleanArtist = cleanArtist
                            )
                        }
                        catalogMatch != null && catalogMatch.isCover -> SongLanguage.normalizeLabel(aiCleaned?.lang)
                            ?: LanguageClassifier.classify(
                                partTitle = song.partTitle,
                                videoTitle = video.title,
                                tags = tags,
                                defaultLanguage = catalogMatch.language ?: SongLanguage.MANDARIN.label,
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

                    if (!canCallAi && ((idx + 1) % reportStep == 0 || idx == entries.lastIndex)) {
                        onProgress(idx + 1, entries.size, "正在清洗本地曲目 (${idx + 1}/${entries.size})...")
                    }
                }

                currentCoroutineContext().ensureActive()
                onProgress(entries.size, entries.size, "正在写回本地曲库与分类...")
                db.withTransaction {
                    songDao.updateSongs(updatedEntities)
                    for ((mediaId, songIdToPaths) in ipPathsByMedia) {
                        categoryRepository.batchAssignAutoIpCategories(mediaId, songIdToPaths)
                    }
                    for ((mediaId, touchedIds) in touchedByMediaId) {
                        songRepository.reconcileLibraryDuplicates(mediaId, touchedIds)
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
            outcome.exceptionOrNull()?.let { if (it is CancellationException) throw it }
            outcome
        } finally {
            syncStateHolder.releaseSyncLock()
        }
    }

    companion object {
        private const val TAG = "KaraNaviSync"
    }
}
