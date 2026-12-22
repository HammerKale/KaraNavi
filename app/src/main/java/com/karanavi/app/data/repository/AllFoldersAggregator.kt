package com.karanavi.app.data.repository

import com.karanavi.app.data.db.dao.CategoryWithCount
import com.karanavi.app.data.db.entity.CategoryEntity
import com.karanavi.app.data.db.entity.SongCategoryJoin
import com.karanavi.app.data.db.model.SongItem
import java.util.Locale

data class MergedFolderCategoryData(
    val categoriesWithCount: List<CategoryWithCount>,
    val uncategorizedSongs: List<SongItem>,
    val canonicalToRawCategoryIds: Map<Long, Set<Long>>,
    val songIdsByCanonicalCategoryId: Map<Long, Set<Long>> = emptyMap()
)

object AllFoldersAggregator {

    private data class FolderCopyRank(
        val mediaId: Long,
        val songs: List<SongItem>,
        val hasManual: Int,
        val starCount: Int,
        val syncTime: Long,
        val maxFavTime: Long
    ) : Comparable<FolderCopyRank> {
        override fun compareTo(other: FolderCopyRank): Int {
            if (hasManual != other.hasManual) return hasManual.compareTo(other.hasManual)
            if (starCount != other.starCount) return starCount.compareTo(other.starCount)
            if (syncTime != other.syncTime) return syncTime.compareTo(other.syncTime)
            if (maxFavTime != other.maxFavTime) return maxFavTime.compareTo(other.maxFavTime)
            return other.mediaId.compareTo(mediaId)
        }
    }

    /**
     * 汇总多收藏夹曲目，按 bvid 去重并仅保留优先级最高的一个收藏夹副本（同时保留该收藏夹内的手动拆分/删除结果）：
     * 优先级：含手动编辑 > 含必唱星标 > 视频最新同步时间 > 最新收藏时间 > 较小 mediaId
     */
    fun deduplicateSongsAcrossFolders(
        allSongs: List<SongItem>,
        videoLastSyncByKey: Map<Pair<Long, String>, Long> = emptyMap()
    ): List<SongItem> {
        if (allSongs.isEmpty()) return emptyList()

        val byBvid = allSongs.groupBy { it.bvid }
        val result = ArrayList<SongItem>(allSongs.size)

        for ((bvid, songsForBvid) in byBvid) {
            val firstMediaId = songsForBvid[0].mediaId
            var singleFolder = true
            for (i in 1 until songsForBvid.size) {
                if (songsForBvid[i].mediaId != firstMediaId) {
                    singleFolder = false
                    break
                }
            }
            if (singleFolder) {
                result.addAll(songsForBvid)
                continue
            }

            val byFolder = songsForBvid.groupBy { it.mediaId }
            var bestRank: FolderCopyRank? = null
            for ((mediaId, folderSongs) in byFolder) {
                var hasManual = 0
                var starCount = 0
                var maxSync = 0L
                var maxFav = Long.MIN_VALUE
                for (s in folderSongs) {
                    if (s.isManuallyEdited) hasManual = 1
                    if (s.isStarred) starCount++
                    if (s.videoLastSyncTime > maxSync) maxSync = s.videoLastSyncTime
                    if (s.favTime > maxFav) maxFav = s.favTime
                }
                val resolvedSync = if (videoLastSyncByKey.isNotEmpty()) {
                    videoLastSyncByKey[mediaId to bvid] ?: maxSync
                } else {
                    maxSync
                }
                val rank = FolderCopyRank(
                    mediaId = mediaId,
                    songs = folderSongs,
                    hasManual = hasManual,
                    starCount = starCount,
                    syncTime = resolvedSync,
                    maxFavTime = maxFav
                )
                if (bestRank == null || rank > bestRank) {
                    bestRank = rank
                }
            }
            if (bestRank != null) {
                val starredPages = HashSet<Int>()
                for (s in songsForBvid) {
                    if (s.isStarred) starredPages.add(s.pageNum)
                }
                if (starredPages.isEmpty()) {
                    result.addAll(bestRank.songs)
                } else {
                    for (s in bestRank.songs) {
                        result.add(if (!s.isStarred && s.pageNum in starredPages) s.copy(isStarred = true) else s)
                    }
                }
            }
        }

        return result.sortedWith(
            compareByDescending<SongItem> { it.favTime }
                .thenBy { it.pageNum }
                .thenBy { it.id }
        )
    }

    /**
     * 在「全部收藏夹」汇总模式下，按完整分类路径（type + path）动态合并来自各收藏夹的同名分类树，
     * 并仅统计去重后曲目集合中的真实曲目数，防止跨收藏夹重复视频被重复计数。
     */
    fun buildMergedCategoryData(
        dedupedSongs: List<SongItem>,
        allCategories: List<CategoryEntity>,
        allJoins: List<SongCategoryJoin>
    ): MergedFolderCategoryData {
        if (dedupedSongs.isEmpty()) {
            return MergedFolderCategoryData(
                categoriesWithCount = emptyList(),
                uncategorizedSongs = emptyList(),
                canonicalToRawCategoryIds = emptyMap()
            )
        }

        val catById = allCategories.associateBy { it.id }
        val dedupedSongIds = dedupedSongs.mapTo(HashSet(dedupedSongs.size * 2)) { it.id }

        data class PathKey(val type: String, val normalizedSteps: List<String>)

        val pathKeyByCatId = HashMap<Long, PathKey>(allCategories.size * 2)
        val displayStepsByPathKey = LinkedHashMap<PathKey, List<String>>()

        val pathCache = HashMap<Long, List<String>>(allCategories.size * 2)

        fun resolvePath(cat: CategoryEntity): List<String> {
            pathCache[cat.id]?.let { return it }
            val steps = mutableListOf<String>()
            val visited = HashSet<Long>()
            var current: CategoryEntity? = cat
            while (current != null && visited.add(current.id)) {
                steps.add(current.name.trim())
                current = current.parentId?.let { catById[it] }
            }
            steps.reverse()
            pathCache[cat.id] = steps
            return steps
        }

        for (cat in allCategories) {
            val steps = resolvePath(cat)
            if (steps.isEmpty()) continue
            val key = PathKey(
                type = cat.type,
                normalizedSteps = steps.map { it.lowercase(Locale.ROOT) }
            )
            pathKeyByCatId[cat.id] = key
            displayStepsByPathKey.putIfAbsent(key, steps)
        }

        // 将相同 (type, normalizedPath) 的各收藏夹分类聚合成统一逻辑分类节点
        val rawIdsByPathKey = LinkedHashMap<PathKey, MutableSet<Long>>()
        for ((rawId, pathKey) in pathKeyByCatId) {
            rawIdsByPathKey.getOrPut(pathKey) { LinkedHashSet() }.add(rawId)
        }

        val canonicalIdByPathKey = HashMap<PathKey, Long>(rawIdsByPathKey.size * 2)
        for ((pathKey, rawIds) in rawIdsByPathKey) {
            canonicalIdByPathKey[pathKey] = rawIds.min()
        }

        val songIdsByRawCatId = HashMap<Long, MutableSet<Long>>()
        val categorizedDedupedSongIds = HashSet<Long>()
        for (join in allJoins) {
            if (!dedupedSongIds.contains(join.songId)) continue
            if (!pathKeyByCatId.containsKey(join.categoryId)) continue
            categorizedDedupedSongIds.add(join.songId)
            songIdsByRawCatId.getOrPut(join.categoryId) { HashSet() }.add(join.songId)
        }

        val canonicalToRaw = LinkedHashMap<Long, Set<Long>>(rawIdsByPathKey.size)
        val songIdsByCanonical = HashMap<Long, Set<Long>>(rawIdsByPathKey.size * 2)
        val mergedCategories = ArrayList<CategoryWithCount>(rawIdsByPathKey.size)

        for ((pathKey, rawIds) in rawIdsByPathKey) {
            val canonicalId = canonicalIdByPathKey[pathKey] ?: continue
            val displaySteps = displayStepsByPathKey[pathKey] ?: continue
            val parentPathKey = if (pathKey.normalizedSteps.size > 1) {
                PathKey(pathKey.type, pathKey.normalizedSteps.dropLast(1))
            } else {
                null
            }
            val parentCanonicalId = parentPathKey?.let { canonicalIdByPathKey[it] }

            val mergedSongIds = HashSet<Long>()
            for (rawId in rawIds) {
                songIdsByRawCatId[rawId]?.let { mergedSongIds.addAll(it) }
            }

            val representative = catById[canonicalId]
            canonicalToRaw[canonicalId] = rawIds.toSet()
            songIdsByCanonical[canonicalId] = mergedSongIds
            mergedCategories.add(
                CategoryWithCount(
                    id = canonicalId,
                    name = displaySteps.last(),
                    type = pathKey.type,
                    parentId = parentCanonicalId,
                    iconEmoji = representative?.iconEmoji,
                    sortOrder = representative?.sortOrder ?: 0,
                    songCount = mergedSongIds.size,
                    mediaId = 0L
                )
            )
        }

        val sortedCategories = mergedCategories.sortedWith(
            compareBy<CategoryWithCount> { it.sortOrder }
                .thenByDescending { it.songCount }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )

        val uncategorizedSongs = dedupedSongs.filter { !categorizedDedupedSongIds.contains(it.id) }

        return MergedFolderCategoryData(
            categoriesWithCount = sortedCategories,
            uncategorizedSongs = uncategorizedSongs,
            canonicalToRawCategoryIds = canonicalToRaw,
            songIdsByCanonicalCategoryId = songIdsByCanonical
        )
    }

    fun filterSongsForCanonicalCategoryIds(
        canonicalCategoryIds: List<Long>,
        dedupedSongs: List<SongItem>,
        merged: MergedFolderCategoryData
    ): List<SongItem> {
        if (canonicalCategoryIds.isEmpty() || dedupedSongs.isEmpty()) return emptyList()
        val matchingSongIds = HashSet<Long>()
        for (cid in canonicalCategoryIds) {
            merged.songIdsByCanonicalCategoryId[cid]?.let { matchingSongIds.addAll(it) }
        }
        if (matchingSongIds.isEmpty()) return emptyList()
        return dedupedSongs.filter { matchingSongIds.contains(it.id) }
    }

    fun filterSongsForCategoryIds(
        targetRawCategoryIds: Set<Long>,
        dedupedSongs: List<SongItem>,
        allJoins: List<SongCategoryJoin>
    ): List<SongItem> {
        if (targetRawCategoryIds.isEmpty() || dedupedSongs.isEmpty()) return emptyList()
        val matchingSongIds = allJoins
            .asSequence()
            .filter { targetRawCategoryIds.contains(it.categoryId) }
            .mapTo(HashSet()) { it.songId }
        return dedupedSongs.filter { matchingSongIds.contains(it.id) }
    }
}
