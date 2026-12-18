package com.karanavi.app.data.repository

import androidx.room.withTransaction
import com.karanavi.app.data.db.AppDatabase
import com.karanavi.app.data.db.dao.CategoryWithCount
import com.karanavi.app.data.db.entity.CategoryEntity
import com.karanavi.app.data.db.entity.SongCategoryJoin
import com.karanavi.app.domain.classifier.IpClassifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * IP 分类仓储：负责分类查询、增改合并、自动 IP 路径落库、同名去重与层级整理。
 */
class CategoryRepository(
    private val db: AppDatabase
) {
    private val categoryDao = db.categoryDao()
    private val songDao = db.songDao()

    fun getCategoriesWithCountForFolder(folderId: Long): Flow<List<CategoryWithCount>> =
        if (folderId > 0L) categoryDao.getCategoriesWithCountByMediaId(folderId).distinctUntilChanged() else flowOf(emptyList())

    suspend fun getCategoriesWithCountForFolderOnce(mediaId: Long): List<CategoryWithCount> =
        withContext(Dispatchers.IO) {
            if (mediaId > 0L) categoryDao.getCategoriesWithCountByMediaIdOnce(mediaId) else emptyList()
        }

    fun getAllCategoriesFlow(): Flow<List<CategoryEntity>> =
        categoryDao.getAllCategoriesFlow().distinctUntilChanged()

    fun getAllSongCategoryJoinsFlow(): Flow<List<SongCategoryJoin>> =
        categoryDao.getAllSongCategoryJoinsFlow().distinctUntilChanged()

    suspend fun getCategoryIdsForSong(songId: Long): List<Long> =
        withContext(Dispatchers.IO) { categoryDao.getCategoryIdsForSongOnce(songId) }

    suspend fun createIpCategory(mediaId: Long, name: String, parentId: Long? = null): Long =
        withContext(Dispatchers.IO) {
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

    /**
     * 将旧库中落在根目录的高达子条目自动收纳到「机动战士高达」母条目下，并刷新其播出时间顺序 sortOrder。
     */
    suspend fun reconcileGundamHierarchy(mediaId: Long) = withContext(Dispatchers.IO) {
        if (mediaId <= 0L) return@withContext
        val allCats = categoryDao.getCategoriesByMediaIdOnce(mediaId)
        if (allCats.isEmpty()) return@withContext

        val orphanGundamSubs = allCats.filter { cat ->
            cat.parentId == null &&
                cat.type == "ip" &&
                IpClassifier.resolveGundamSubSeries(cat.name) != null
        }

        val existingRoot = allCats.firstOrNull {
            it.parentId == null && it.type == "ip" && it.name == "机动战士高达"
        }

        val hasSameNameDuplicates = run {
            val ipCats = allCats.filter { it.type == "ip" }
            val hasSiblingDup = ipCats
                .groupingBy { it.parentId to it.name.trim().lowercase(Locale.ROOT) }
                .eachCount()
                .any { it.value > 1 }
            if (hasSiblingDup) {
                true
            } else {
                val nestedNames = ipCats.filter { it.parentId != null }
                    .mapTo(HashSet()) { it.name.trim().lowercase(Locale.ROOT) }
                ipCats.any { it.parentId == null && it.name.trim().lowercase(Locale.ROOT) in nestedNames }
            }
        }

        if (orphanGundamSubs.isEmpty() && existingRoot == null && !hasSameNameDuplicates) return@withContext

        if (orphanGundamSubs.isEmpty() && !hasSameNameDuplicates && existingRoot != null) {
            val staleOrders = allCats.filter { it.parentId == existingRoot.id }.mapNotNull { child ->
                val order = IpClassifier.getSubCategoryChronologicalOrder("机动战士高达", child.name)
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
                val (canonicalName, order) = IpClassifier.resolveGundamSubSeries(orphan.name) ?: continue
                val matchedChild = existingChildren.firstOrNull { child ->
                    child.name.equals(canonicalName, ignoreCase = true) ||
                        child.name.equals(orphan.name, ignoreCase = true) ||
                        IpClassifier.resolveGundamSubSeries(child.name)?.first == canonicalName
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

            val finalChildren = categoryDao.getCategoriesByMediaIdOnce(mediaId).filter { it.parentId == root.id }
            for (child in finalChildren) {
                val order = IpClassifier.getSubCategoryChronologicalOrder("机动战士高达", child.name)
                if (order != null && child.sortOrder != order) {
                    categoryDao.updateCategorySortOrder(child.id, order)
                }
            }
            deduplicateSameNameCategoriesInternal(mediaId)
            songDao.refreshMinCategoryNameForMedia(mediaId)
        }
    }

    internal suspend fun batchAssignAutoIpCategories(
        mediaId: Long,
        songIdToPaths: Map<Long, List<List<String>>>
    ) {
        if (songIdToPaths.isEmpty()) return
        val songIds = songIdToPaths.keys.toList()
        val catCache = HashMap<Pair<Long?, String>, CategoryEntity>()
        for (cat in categoryDao.getCategoriesByMediaIdOnce(mediaId).sortedBy { it.id }) {
            catCache.putIfAbsent(cat.parentId to cat.name.trim().lowercase(Locale.ROOT), cat)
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
                        IpClassifier.getSubCategoryChronologicalOrder(
                            parentName = parentNodeName,
                            childName = stepName
                        ) ?: 0
                    } else {
                        0
                    }
                    val cacheKey = parentNodeId to stepName.lowercase(Locale.ROOT)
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

    internal suspend fun deduplicateSameNameCategoriesInternal(mediaId: Long) {
        val allCats = categoryDao.getCategoriesByMediaIdOnce(mediaId)
            .filter { it.type == "ip" }
            .sortedBy { it.id }
        if (allCats.size <= 1) return

        var mergedAny = false
        val groupedBySibling = allCats.groupBy { it.parentId to it.name.trim().lowercase(Locale.ROOT) }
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

        val refreshed = if (mergedAny) {
            categoryDao.getCategoriesByMediaIdOnce(mediaId).filter { it.type == "ip" }.sortedBy { it.id }
        } else {
            allCats
        }
        val nestedByLowerName = refreshed
            .filter { it.parentId != null }
            .groupBy { it.name.trim().lowercase(Locale.ROOT) }
        val roots = refreshed.filter { it.parentId == null }
        for (root in roots) {
            val lower = root.name.trim().lowercase(Locale.ROOT)
            val nestedCandidates = nestedByLowerName[lower].orEmpty()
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
}
