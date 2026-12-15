package com.karanavi.app.ui.screen.category

import androidx.compose.runtime.Immutable
import com.karanavi.app.data.db.dao.CategoryWithCount
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.domain.classifier.IpClassifier
import java.util.Locale

/**
 * 分类页根目录条目：IP 分类或从未分类曲目中自动聚合出的歌手分类。
 */
@Immutable
sealed interface CategoryDisplayEntry {
    val key: String
    val songCount: Int
    val sortName: String

    @Immutable
    data class IpCategory(
        val category: CategoryWithCount,
        override val songCount: Int
    ) : CategoryDisplayEntry {
        override val key: String = "ip_${category.id}"
        override val sortName: String = category.name
    }

    @Immutable
    data class ArtistCategory(
        val artistKey: String,
        val artistName: String,
        val songs: List<SongItem>
    ) : CategoryDisplayEntry {
        override val key: String = "artist_$artistKey"
        override val songCount: Int = songs.size
        override val sortName: String = artistName
    }
}

/**
 * 分类页聚合结果：混合排序后的根目录条目、歌手详情映射、预排序子分类表以及剩余未分类歌曲。
 */
@Immutable
data class CategorizedOverview(
    val rootEntries: List<CategoryDisplayEntry>,
    val artistBuckets: Map<String, CategoryDisplayEntry.ArtistCategory>,
    val remainingUncategorized: List<SongItem>,
    val subCategoriesByParentId: Map<Long, List<CategoryWithCount>> = emptyMap()
)

/**
 * 计算 IP 根分类用于展示和排序的有效曲目数。
 * 当父分类本身没有直连曲目但存在子分类时，累计子分类曲目数，与卡片展示一致。
 */
fun effectiveIpCategoryCount(
    category: CategoryWithCount,
    allCategories: List<CategoryWithCount>
): Int {
    val subCats = allCategories.filter { it.parentId == category.id }
    return if (subCats.isNotEmpty() && category.songCount == 0) {
        subCats.sumOf { it.songCount }
    } else {
        category.songCount
    }
}

/**
 * 规范化歌手键：对完整 `cleanArtist` 做 trim + 小写化，不做拆分。
 */
fun normalizeArtistBucketKey(cleanArtist: String?): String? {
    val trimmed = cleanArtist?.trim() ?: return null
    return trimmed.takeIf { it.isNotEmpty() }?.lowercase(Locale.ROOT)
}

/**
 * 从未分类曲目中提取满足以下任一条件的歌手，升格为独立歌手分类并移出“未分类”：
 * 1. 包含两个或以上不同视频（bvid）下的同歌手条目；
 * 2. 包含三个及以上（无论是否同视频分P）同歌手条目。
 * 最终将 IP 根分类与歌手分类混合，严格按曲目数降序排序（同曲目数按名称升序）。
 */
fun buildCategoryOverview(
    allCategories: List<CategoryWithCount>,
    uncategorizedSongs: List<SongItem>
): CategorizedOverview {
    val artistGroups = linkedMapOf<String, MutableList<SongItem>>()
    for (song in uncategorizedSongs) {
        val key = normalizeArtistBucketKey(song.cleanArtist) ?: continue
        artistGroups.getOrPut(key) { mutableListOf() }.add(song)
    }

    val promotedArtists = linkedMapOf<String, CategoryDisplayEntry.ArtistCategory>()
    for ((artistKey, groupSongs) in artistGroups) {
        val distinctBvids = groupSongs.mapTo(HashSet()) { it.bvid }.size
        if (distinctBvids >= 2 || groupSongs.size >= 3) {
            val displayName = pickDisplayArtistName(groupSongs)
            promotedArtists[artistKey] = CategoryDisplayEntry.ArtistCategory(
                artistKey = artistKey,
                artistName = displayName,
                songs = groupSongs
            )
        }
    }

    val remainingUncategorized = uncategorizedSongs.filter { song ->
        val key = normalizeArtistBucketKey(song.cleanArtist)
        key == null || !promotedArtists.containsKey(key)
    }

    val childrenByParent = allCategories.groupBy { it.parentId }
    val subCategoriesByParentId = HashMap<Long, List<CategoryWithCount>>()
    val ipEntries = childrenByParent[null].orEmpty()
        .mapNotNull { rootCat ->
            val rawChildren = childrenByParent[rootCat.id].orEmpty()
            val effectiveCount = if (rawChildren.isNotEmpty() && rootCat.songCount == 0) {
                rawChildren.sumOf { it.songCount }
            } else {
                rootCat.songCount
            }
            if (effectiveCount <= 0) return@mapNotNull null
            val visibleChildren = rawChildren.filter { it.songCount > 0 }
            if (visibleChildren.isNotEmpty()) {
                subCategoriesByParentId[rootCat.id] = sortSubCategoriesForParent(
                    parentName = rootCat.name,
                    children = visibleChildren
                )
            }
            CategoryDisplayEntry.IpCategory(
                category = rootCat,
                songCount = effectiveCount
            )
        }

    // 防止同名的自动升格歌手分类与已有 IP 根分类并列出现两张同名卡片
    val ipRootLowerNames = ipEntries.mapTo(HashSet()) { it.category.name.trim().lowercase(Locale.ROOT) }
    val uniquePromotedArtists = promotedArtists.filterKeys { it !in ipRootLowerNames }

    val rootEntries = (ipEntries + uniquePromotedArtists.values).sortedWith(
        compareByDescending<CategoryDisplayEntry> { it.songCount }
            .thenBy { it.sortName.lowercase(Locale.ROOT) }
    )

    return CategorizedOverview(
        rootEntries = rootEntries,
        artistBuckets = uniquePromotedArtists,
        remainingUncategorized = remainingUncategorized,
        subCategoriesByParentId = subCategoriesByParentId
    )
}

/**
 * 对某个父分类下的子分类排序：
 * - 若该父分类在 IpClassifier 中定义了播出时间顺序（如「机动战士高达」1979→2025），优先严格按播出时间顺序排列；
 * - 其余分类按 sortOrder 升序、曲目数降序、名称升序排列。
 */
fun sortSubCategoriesForParent(
    parentName: String,
    children: List<CategoryWithCount>
): List<CategoryWithCount> {
    if (children.size <= 1) return children
    return children.sortedWith(
        compareBy<CategoryWithCount> {
            IpClassifier.getSubCategoryChronologicalOrder(parentName, it.name) ?: Int.MAX_VALUE
        }
            .thenBy { if (it.sortOrder > 0) it.sortOrder else Int.MAX_VALUE }
            .thenByDescending { it.songCount }
            .thenBy { it.name.lowercase(Locale.ROOT) }
    )
}

private fun pickDisplayArtistName(songs: List<SongItem>): String {
    val trimmedNames = songs.mapNotNull { it.cleanArtist?.trim()?.takeIf(String::isNotEmpty) }
    return trimmedNames.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        ?: trimmedNames.first()
}
