package com.karanavi.app.data.repository

import androidx.room.withTransaction
import com.karanavi.app.data.db.AppDatabase
import com.karanavi.app.data.db.entity.CategoryEntity
import com.karanavi.app.data.db.entity.FavoriteFolderEntity
import com.karanavi.app.data.db.entity.PlayHistoryEntity
import com.karanavi.app.data.db.entity.PlaylistEntity
import com.karanavi.app.data.db.entity.PlaylistSongJoin
import com.karanavi.app.data.db.entity.SongCategoryJoin
import com.karanavi.app.data.db.entity.SongEntity
import com.karanavi.app.data.db.entity.TagEntity
import com.karanavi.app.data.db.entity.VideoEntity
import com.karanavi.app.domain.sync.LibraryExportBundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 本地曲库备份导出与无损恢复管理器（包含 JSON 编解码与多格式兼容识别）。
 */
class LibraryBackupManager(
    private val db: AppDatabase,
    private val categoryRepository: CategoryRepository,
    private val syncOrchestrator: LibrarySyncOrchestrator,
    private val aiCleanManager: LibraryAiCleanManager
) {
    private val folderDao = db.favoriteFolderDao()
    private val videoDao = db.videoDao()
    private val songDao = db.songDao()
    private val categoryDao = db.categoryDao()
    private val playlistDao = db.playlistDao()
    private val playHistoryDao = db.playHistoryDao()

    private val backupJson = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    suspend fun buildMergedBackupFile(
        selectedMediaIds: List<Long>,
        includePlaylistsAndHistory: Boolean
    ): Result<NamedBackupFile> = withContext(Dispatchers.IO) {
        runCatching {
            val bundle = exportBackupBundle(
                selectedMediaIds = selectedMediaIds,
                includePlaylistsAndHistory = includePlaylistsAndHistory
            )
            if (bundle.folders.isEmpty()) {
                error("所选收藏夹暂无可导出数据")
            }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val fileName = if (bundle.folders.size == 1) {
                val f = bundle.folders.first()
                "karanavi_${sanitizeFileName(f.title)}_ml${f.mediaId}_$stamp.json"
            } else {
                "karanavi_backup_${bundle.folders.size}folders_$stamp.json"
            }
            val jsonText = backupJson.encodeToString(KaraNaviBackupBundle.serializer(), bundle)
            NamedBackupFile(
                fileName = fileName,
                jsonContent = jsonText,
                folderCount = bundle.folders.size,
                songCount = bundle.folders.sumOf { it.songs.size }
            )
        }
    }

    suspend fun buildSplitBackupFiles(
        selectedMediaIds: List<Long>,
        includePlaylistsAndHistory: Boolean
    ): Result<List<NamedBackupFile>> = withContext(Dispatchers.IO) {
        runCatching {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val files = mutableListOf<NamedBackupFile>()
            for (mediaId in selectedMediaIds.distinct()) {
                val bundle = exportBackupBundle(
                    selectedMediaIds = listOf(mediaId),
                    includePlaylistsAndHistory = includePlaylistsAndHistory
                )
                val folder = bundle.folders.firstOrNull() ?: continue
                val fileName = "karanavi_${sanitizeFileName(folder.title)}_ml${folder.mediaId}_$stamp.json"
                val jsonText = backupJson.encodeToString(KaraNaviBackupBundle.serializer(), bundle)
                files.add(
                    NamedBackupFile(
                        fileName = fileName,
                        jsonContent = jsonText,
                        folderCount = 1,
                        songCount = folder.songs.size
                    )
                )
            }
            if (files.isEmpty()) {
                error("所选收藏夹暂无可导出数据")
            }
            files
        }
    }

    suspend fun importBackupStreams(
        fileCount: Int,
        readJsonTextAt: suspend (Int) -> String
    ): BackupImportSummary = withContext(Dispatchers.IO) {
        var totalFolders = 0
        var totalSongs = 0
        var totalPlaylists = 0
        var totalHistory = 0
        var appliedAiCount = 0
        var firstMediaId: Long? = null
        var unrecognizedFiles = 0

        for (index in 0 until fileCount) {
            val jsonText = readJsonTextAt(index)
            val v2Bundle = withContext(Dispatchers.Default) {
                runCatching {
                    backupJson.decodeFromString(KaraNaviBackupBundle.serializer(), jsonText)
                }.getOrNull()
            }
            if (v2Bundle != null && v2Bundle.folders.isNotEmpty()) {
                val summary = restoreBackupBundle(v2Bundle)
                totalFolders += summary.folderCount
                totalSongs += summary.songCount
                totalPlaylists += summary.playlistCount
                totalHistory += summary.historyCount
                if (firstMediaId == null) firstMediaId = summary.firstMediaId
                continue
            }

            val legacyBundle = withContext(Dispatchers.Default) {
                runCatching {
                    backupJson.decodeFromString(LibraryExportBundle.serializer(), jsonText)
                }.getOrNull()
            }
            if (legacyBundle != null && (legacyBundle.videos.isNotEmpty() || legacyBundle.songs.isNotEmpty())) {
                val result = syncOrchestrator.importExportBundle(legacyBundle, clearBeforeImport = false)
                totalFolders += 1
                totalSongs += result.totalSongs
                if (firstMediaId == null && legacyBundle.mediaId > 0L) firstMediaId = legacyBundle.mediaId
                continue
            }

            val cleanedItems = aiCleanManager.parseAiJsonSafely(jsonText)
            if (cleanedItems.isNotEmpty()) {
                val result = aiCleanManager.applyAiCleanedSongs(cleanedItems)
                appliedAiCount += result.appliedCount
                continue
            }

            unrecognizedFiles++
        }

        BackupImportSummary(
            totalFolders = totalFolders,
            totalSongs = totalSongs,
            totalPlaylists = totalPlaylists,
            totalHistory = totalHistory,
            appliedAiCount = appliedAiCount,
            unrecognizedFiles = unrecognizedFiles,
            firstMediaId = firstMediaId
        )
    }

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

        val isoNow = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())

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
                        catCache.putIfAbsent(cat.parentId to cat.name.trim().lowercase(Locale.ROOT), cat)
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
                                val cacheKey = parentId to cleanStep.lowercase(Locale.ROOT)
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
                    categoryRepository.deduplicateSameNameCategoriesInternal(folder.mediaId)
                    touchedSongIds.chunked(500).forEach { chunk ->
                        songDao.refreshMinCategoryNameForSongs(chunk)
                    }
                }
            }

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

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw.trim()
            .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
            .trim('_')
        return cleaned.take(28).ifBlank { "folder" }
    }
}
