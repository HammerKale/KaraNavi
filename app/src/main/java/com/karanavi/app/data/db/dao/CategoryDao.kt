package com.karanavi.app.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.karanavi.app.data.db.entity.CategoryEntity
import com.karanavi.app.data.db.entity.SongCategoryJoin
import kotlinx.coroutines.flow.Flow

data class CategoryWithCount(
    val id: Long,
    val name: String,
    val type: String,
    val parentId: Long?,
    val iconEmoji: String?,
    val sortOrder: Int,
    val songCount: Int,
    val mediaId: Long = 0L
)

@Dao
interface CategoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(category: CategoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategories(categories: List<CategoryEntity>): List<Long>

    @Query("SELECT * FROM categories WHERE parentId IS NULL ORDER BY sortOrder ASC, name ASC")
    fun getRootCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE parentId = :parentId ORDER BY sortOrder ASC, name ASC")
    fun getSubCategories(parentId: Long): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE type = :type ORDER BY sortOrder ASC, name ASC")
    fun getCategoriesByType(type: String): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE mediaId = :mediaId AND name = :name AND ((parentId IS NULL AND :parentId IS NULL) OR parentId = :parentId) LIMIT 1")
    suspend fun findByNameAndParent(mediaId: Long, name: String, parentId: Long?): CategoryEntity?

    @Query("""
        WITH valid_sc AS (
            SELECT sc.categoryId, sc.songId
            FROM song_categories sc
            INNER JOIN songs s ON sc.songId = s.id
            INNER JOIN videos v ON s.mediaId = v.mediaId AND s.bvid = v.bvid
            WHERE v.isInvalid = 0 AND s.isDeleted = 0
        ),
        cat_links AS (
            SELECT id AS rootId, id AS memberId FROM categories
            UNION ALL
            SELECT parentId AS rootId, id AS memberId FROM categories WHERE parentId IS NOT NULL
        ),
        counts AS (
            SELECT cl.rootId AS categoryId, COUNT(DISTINCT vs.songId) AS songCount
            FROM cat_links cl
            INNER JOIN valid_sc vs ON vs.categoryId = cl.memberId
            GROUP BY cl.rootId
        )
        SELECT c.*, COALESCE(cnt.songCount, 0) AS songCount
        FROM categories c
        LEFT JOIN counts cnt ON cnt.categoryId = c.id
        ORDER BY c.sortOrder ASC, songCount DESC, c.name ASC
    """)
    fun getAllCategoriesWithCount(): Flow<List<CategoryWithCount>>

    @Query("""
        WITH valid_sc AS (
            SELECT sc.categoryId, sc.songId
            FROM song_categories sc
            INNER JOIN songs s ON sc.songId = s.id
            INNER JOIN videos v ON s.mediaId = v.mediaId AND s.bvid = v.bvid
            WHERE s.mediaId = :mediaId AND v.isInvalid = 0 AND s.isDeleted = 0
        ),
        cat_links AS (
            SELECT id AS rootId, id AS memberId FROM categories WHERE mediaId = :mediaId
            UNION ALL
            SELECT parentId AS rootId, id AS memberId FROM categories WHERE mediaId = :mediaId AND parentId IS NOT NULL
        ),
        counts AS (
            SELECT cl.rootId AS categoryId, COUNT(DISTINCT vs.songId) AS songCount
            FROM cat_links cl
            INNER JOIN valid_sc vs ON vs.categoryId = cl.memberId
            GROUP BY cl.rootId
        )
        SELECT c.*, COALESCE(cnt.songCount, 0) AS songCount
        FROM categories c
        LEFT JOIN counts cnt ON cnt.categoryId = c.id
        WHERE c.mediaId = :mediaId
        ORDER BY c.sortOrder ASC, songCount DESC, c.name ASC
    """)
    fun getCategoriesWithCountByMediaId(mediaId: Long): Flow<List<CategoryWithCount>>

    @Query("""
        WITH valid_sc AS (
            SELECT sc.categoryId, sc.songId
            FROM song_categories sc
            INNER JOIN songs s ON sc.songId = s.id
            INNER JOIN videos v ON s.mediaId = v.mediaId AND s.bvid = v.bvid
            WHERE s.mediaId = :mediaId AND v.isInvalid = 0 AND s.isDeleted = 0
        ),
        cat_links AS (
            SELECT id AS rootId, id AS memberId FROM categories WHERE mediaId = :mediaId
            UNION ALL
            SELECT parentId AS rootId, id AS memberId FROM categories WHERE mediaId = :mediaId AND parentId IS NOT NULL
        ),
        counts AS (
            SELECT cl.rootId AS categoryId, COUNT(DISTINCT vs.songId) AS songCount
            FROM cat_links cl
            INNER JOIN valid_sc vs ON vs.categoryId = cl.memberId
            GROUP BY cl.rootId
        )
        SELECT c.*, COALESCE(cnt.songCount, 0) AS songCount
        FROM categories c
        LEFT JOIN counts cnt ON cnt.categoryId = c.id
        WHERE c.mediaId = :mediaId
        ORDER BY c.sortOrder ASC, songCount DESC, c.name ASC
    """)
    suspend fun getCategoriesWithCountByMediaIdOnce(mediaId: Long): List<CategoryWithCount>

    @Query("SELECT * FROM categories WHERE mediaId = :mediaId")
    suspend fun getCategoriesByMediaIdOnce(mediaId: Long): List<CategoryEntity>

    @Query("SELECT * FROM categories")
    fun getAllCategoriesFlow(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM song_categories")
    fun getAllSongCategoryJoinsFlow(): Flow<List<SongCategoryJoin>>

    @Query("SELECT * FROM song_categories")
    suspend fun getAllSongCategoryJoinsOnce(): List<SongCategoryJoin>

    @Query("""
        SELECT sc.* FROM song_categories sc
        INNER JOIN songs s ON sc.songId = s.id
        WHERE s.mediaId = :mediaId
    """)
    suspend fun getSongCategoryJoinsByMediaIdOnce(mediaId: Long): List<SongCategoryJoin>

    @Query("DELETE FROM categories WHERE mediaId = :mediaId")
    suspend fun deleteCategoriesByMediaId(mediaId: Long)

    @Query("""
        SELECT c.*, COUNT(sc.songId) AS songCount
        FROM categories c
        LEFT JOIN song_categories sc ON c.id = sc.categoryId
        WHERE c.type = :type
        GROUP BY c.id
        ORDER BY songCount DESC, c.name ASC
    """)
    fun getCategoriesByTypeWithCount(type: String): Flow<List<CategoryWithCount>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSongCategoryJoin(join: SongCategoryJoin)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSongCategoryJoins(joins: List<SongCategoryJoin>)

    @Query("DELETE FROM song_categories WHERE songId = :songId")
    suspend fun deleteCategoriesForSong(songId: Long)

    @Query("DELETE FROM song_categories WHERE songId = :songId AND isAutoAssigned = 1")
    suspend fun deleteAutoAssignedCategoriesForSong(songId: Long)

    @Query("DELETE FROM song_categories WHERE songId IN (:songIds) AND isAutoAssigned = 1")
    suspend fun deleteAutoAssignedCategoriesForSongs(songIds: List<Long>)

    @Transaction
    suspend fun updateSongCategories(songId: Long, categoryIds: List<Long>) {
        deleteCategoriesForSong(songId)
        if (categoryIds.isNotEmpty()) {
            insertSongCategoryJoins(
                categoryIds.map { catId -> SongCategoryJoin(songId = songId, categoryId = catId, isAutoAssigned = false) }
            )
        }
    }

    @Query("""
        SELECT c.* FROM categories c
        INNER JOIN song_categories sc ON c.id = sc.categoryId
        WHERE sc.songId = :songId
    """)
    fun getCategoriesForSong(songId: Long): Flow<List<CategoryEntity>>

    @Query("SELECT categoryId FROM song_categories WHERE songId = :songId")
    suspend fun getCategoryIdsForSongOnce(songId: Long): List<Long>

    @Query("DELETE FROM song_categories WHERE songId IN (:songIds)")
    suspend fun deleteCategoriesForSongs(songIds: List<Long>)

    @Transaction
    suspend fun batchUpdateCategories(songIds: List<Long>, categoryIds: List<Long>, replace: Boolean) {
        if (replace) {
            songIds.chunked(500).forEach { chunk ->
                deleteCategoriesForSongs(chunk)
            }
        }
        if (categoryIds.isNotEmpty()) {
            val joins = ArrayList<SongCategoryJoin>(songIds.size * categoryIds.size)
            for (songId in songIds) {
                for (catId in categoryIds) {
                    joins.add(SongCategoryJoin(songId = songId, categoryId = catId, isAutoAssigned = false))
                }
            }
            joins.chunked(500).forEach { chunk ->
                insertSongCategoryJoins(chunk)
            }
        }
    }

    @Query("SELECT * FROM categories WHERE id = :categoryId LIMIT 1")
    suspend fun getCategoryById(categoryId: Long): CategoryEntity?

    @Query("""
        INSERT OR IGNORE INTO song_categories (songId, categoryId, isAutoAssigned)
        SELECT songId, :targetId, 0 FROM song_categories WHERE categoryId = :sourceId
    """)
    suspend fun copySongJoinsAsManual(sourceId: Long, targetId: Long)

    @Query("""
        INSERT OR IGNORE INTO song_categories (songId, categoryId, isAutoAssigned)
        SELECT DISTINCT songId, :targetId, 0 FROM song_categories WHERE categoryId IN (:sourceIds)
    """)
    suspend fun copySongJoinsAsManualBulk(sourceIds: List<Long>, targetId: Long)

    @Query("UPDATE song_categories SET isAutoAssigned = 0 WHERE categoryId = :categoryId")
    suspend fun lockCategoryJoinsAsManual(categoryId: Long)

    @Query("DELETE FROM song_categories WHERE categoryId = :categoryId")
    suspend fun deleteJoinsForCategory(categoryId: Long)

    @Query("UPDATE categories SET parentId = :newParentId WHERE id = :categoryId")
    suspend fun updateCategoryParent(categoryId: Long, newParentId: Long?)

    @Query("UPDATE categories SET sortOrder = :sortOrder WHERE id = :categoryId")
    suspend fun updateCategorySortOrder(categoryId: Long, sortOrder: Int)

    @Query("UPDATE categories SET parentId = :targetId WHERE parentId = :sourceId AND id != :targetId")
    suspend fun reparentChildren(sourceId: Long, targetId: Long)

    @Query("DELETE FROM categories WHERE id IN (:categoryIds)")
    suspend fun deleteCategoriesByIds(categoryIds: List<Long>)

    @Query("UPDATE categories SET name = :newName WHERE id = :categoryId")
    suspend fun renameCategory(categoryId: Long, newName: String)

    @Transaction
    suspend fun mergeCategories(sourceIds: List<Long>, targetId: Long, targetName: String? = null) {
        val target = getCategoryById(targetId) ?: return
        val allInMedia = getCategoriesByMediaIdOnce(target.mediaId)
        val byId = allInMedia.associateBy { it.id }

        val toMerge = sourceIds.filter { it != targetId && byId.containsKey(it) }.toMutableSet()
        if (toMerge.isEmpty()) return

        // 1. 计算目标分类的最终父节点（沿祖先链跳过所有待删除节点，避免断链或形成环）
        var resolvedTargetParentId = target.parentId
        val visitedAncestors = mutableSetOf(targetId)
        while (resolvedTargetParentId != null &&
            (resolvedTargetParentId in toMerge || !visitedAncestors.add(resolvedTargetParentId))
        ) {
            resolvedTargetParentId = byId[resolvedTargetParentId]?.parentId
        }

        // 若重命名后的最终名称在同级已存在另一个分类，也一并吸收进来，避免同级重名分裂
        val trimmedName = targetName?.trim()?.takeIf { it.isNotEmpty() } ?: target.name
        allInMedia.firstOrNull {
            it.id != targetId &&
                it.id !in toMerge &&
                it.parentId == resolvedTargetParentId &&
                it.name.equals(trimmedName, ignoreCase = true)
        }?.let { duplicateSibling ->
            toMerge.add(duplicateSibling.id)
        }

        val childrenByParent = allInMedia.groupBy { it.parentId }

        // 2. 收集所有被合并分类及其子孙分类的 ID（排除 targetId 自身），确保源分类下的全部曲目无一遗漏
        fun collectSubtreeIds(rootId: Long): List<Long> {
            val res = mutableListOf<Long>()
            val queue = ArrayDeque<Long>()
            queue.add(rootId)
            val seen = mutableSetOf(rootId)
            while (queue.isNotEmpty()) {
                val curr = queue.removeFirst()
                if (curr != targetId) {
                    res.add(curr)
                }
                childrenByParent[curr].orEmpty().forEach { child ->
                    if (child.id != targetId && seen.add(child.id)) {
                        queue.add(child.id)
                    }
                }
            }
            return res
        }

        // 收集 targetId 的全部祖先链（合并到子分类时，必须同步把曲目补挂到父分类上）
        val targetAncestorIds = mutableListOf<Long>()
        var ancestorCursor = resolvedTargetParentId
        val ancestorSeen = mutableSetOf(targetId)
        while (ancestorCursor != null && ancestorSeen.add(ancestorCursor)) {
            targetAncestorIds.add(ancestorCursor)
            ancestorCursor = byId[ancestorCursor]?.parentId
        }

        // 3. 更新目标分类名称与父节点
        renameCategory(targetId, trimmedName)
        if (target.parentId != resolvedTargetParentId) {
            updateCategoryParent(targetId, resolvedTargetParentId)
        }

        // 4. 将源分类及其子孙分类的所有曲目完整迁入 targetId（并同步补挂到 targetId 的祖先链），锁定为手动关联
        val allSongSourceIds = toMerge.flatMap { collectSubtreeIds(it) }.distinct()
        if (allSongSourceIds.isNotEmpty()) {
            allSongSourceIds.chunked(500).forEach { chunk ->
                copySongJoinsAsManualBulk(chunk, targetId)
                for (ancestorId in targetAncestorIds) {
                    copySongJoinsAsManualBulk(chunk, ancestorId)
                }
            }
        }
        lockCategoryJoinsAsManual(targetId)

        // 5. 妥善安置被合并分类下未选中的子分类：
        //    - 若 targetId 为根分类，则挂到 targetId 下（处于可见的第 2 层）；
        //    - 若 targetId 本身已是子分类，则挂到 resolvedTargetParentId 下（避免沉到不可见的第 3 层），且绝不形成环路。
        val childNewParentId = if (resolvedTargetParentId == null) targetId else resolvedTargetParentId
        val protectedAncestorSet = targetAncestorIds.toSet() + targetId
        for (srcId in toMerge) {
            val directChildren = childrenByParent[srcId].orEmpty()
            for (child in directChildren) {
                if (child.id != targetId && child.id !in toMerge && child.id !in protectedAncestorSet) {
                    updateCategoryParent(child.id, childNewParentId)
                }
            }
        }

        toMerge.toList().chunked(500).forEach { chunk ->
            deleteCategoriesByIds(chunk)
        }
    }
}
