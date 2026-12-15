package com.karanavi.app.domain.dedup

import kotlin.math.max

data class DuplicateKeyItem(
    val cleanSongName: String,
    val partTitle: String
)

/**
 * 纯 Kotlin 重复曲目分组计算器，供 Android 客户端与 PC 工具共用同一查重算法
 */
object DuplicateGroupAssigner {
    private val invalidPlaceholderRegex = Regex(
        "(?i)^(已失效视频|已失效|失效视频|视频已失效|视频失效|已删除|已删除视频|deleted\\s*video|video\\s*unavailable|private\\s*video)$"
    )
    private val bracketStripRegex = Regex("[【\\[（(].*?[】\\]）)]")
    private val titleNoiseRegex = Regex("(?i)(MV|KTV|卡拉OK|伴奏|无损|原版|现场|完整版|4K|1080P)")
    private val titleSeparatorRegex = Regex("[\\s\\-_·•／/]+")

    fun isInvalidPlaceholderTitle(text: String): Boolean {
        val cleaned = text
            .replace(bracketStripRegex, "")
            .trim()
        if (cleaned.isEmpty()) return false
        return invalidPlaceholderRegex.matches(cleaned) || invalidPlaceholderRegex.matches(text.trim())
    }

    fun computeGroupIds(items: List<DuplicateKeyItem>): List<Int?> {
        if (items.size < 2) return List(items.size) { null }

        // 1. 归一化并按唯一标题去重归桶，避免相同标题之间的 O(k^2) 重复比较
        val uniqueIndexByNorm = HashMap<String, Int>(items.size)
        val uniqueNorms = ArrayList<String>(items.size)
        val uniqueCounts = ArrayList<Int>(items.size)
        val itemToUnique = IntArray(items.size) { -1 }

        for (i in items.indices) {
            val item = items[i]
            val rawName = item.cleanSongName.ifBlank { item.partTitle }
            val norm = if (isInvalidPlaceholderTitle(rawName) || isInvalidPlaceholderTitle(item.partTitle)) {
                ""
            } else {
                normalizeTitle(rawName)
            }
            if (norm.length < 2) continue
            val existingIdx = uniqueIndexByNorm[norm]
            if (existingIdx != null) {
                itemToUnique[i] = existingIdx
                uniqueCounts[existingIdx] = uniqueCounts[existingIdx] + 1
            } else {
                val uIdx = uniqueNorms.size
                uniqueIndexByNorm[norm] = uIdx
                uniqueNorms.add(norm)
                uniqueCounts.add(1)
                itemToUnique[i] = uIdx
            }
        }

        val uCount = uniqueNorms.size
        if (uCount == 0) return List(items.size) { null }

        // 2. 并查集（Union-Find）+ 长度分桶剪枝 + 复用缓冲的带状 Levenshtein
        val parent = IntArray(uCount) { it }
        val rank = IntArray(uCount)
        val mergedFlag = BooleanArray(uCount)

        fun find(x: Int): Int {
            var root = x
            while (parent[root] != root) {
                root = parent[root]
            }
            var cur = x
            while (parent[cur] != root) {
                val next = parent[cur]
                parent[cur] = root
                cur = next
            }
            return root
        }

        fun union(a: Int, b: Int) {
            mergedFlag[a] = true
            mergedFlag[b] = true
            val ra = find(a)
            val rb = find(b)
            if (ra == rb) return
            when {
                rank[ra] < rank[rb] -> parent[ra] = rb
                rank[ra] > rank[rb] -> parent[rb] = ra
                else -> {
                    parent[rb] = ra
                    rank[ra]++
                }
            }
        }

        // 按标题长度排序，仅对比长度差满足相似度 >= 0.80 下界的候选对
        val sortedByLen = IntArray(uCount) { it }
            .sortedBy { uniqueNorms[it].length }
            .toIntArray()

        var maxTitleLen = 0
        for (s in uniqueNorms) {
            if (s.length > maxTitleLen) maxTitleLen = s.length
        }
        var prevBuf = IntArray(maxTitleLen + 1)
        var currBuf = IntArray(maxTitleLen + 1)

        for (aPos in 0 until uCount) {
            val u1 = sortedByLen[aPos]
            val s1 = uniqueNorms[u1]
            val len1 = s1.length
            // 相似 >= 0.80 => (len2 - len1) <= 0.20 * len2 => len2 <= len1 / 0.80 = 1.25 * len1
            val maxOtherLen = (len1 * 5) / 4
            for (bPos in aPos + 1 until uCount) {
                val u2 = sortedByLen[bPos]
                val s2 = uniqueNorms[u2]
                val len2 = s2.length
                if (len2 > maxOtherLen) break

                val maxDist = (len2 * 0.20 + 1e-9).toInt()
                if (len2 - len1 > maxDist) continue
                if (find(u1) == find(u2)) continue

                val dist = bandedLevenshtein(s1, s2, maxDist, prevBuf, currBuf)
                if (dist <= maxDist && (1.0 - dist.toDouble() / len2) >= 0.80) {
                    union(u1, u2)
                }
            }
        }

        // 3. 仅为包含至少 2 首歌曲的连通分量分配稳定递增的 groupId
        val rootToGroupId = HashMap<Int, Int>()
        var nextGroupId = 1
        return List(items.size) { index ->
            val uIdx = itemToUnique[index]
            if (uIdx < 0) return@List null
            if (!mergedFlag[uIdx] && uniqueCounts[uIdx] < 2) return@List null
            val root = find(uIdx)
            rootToGroupId.getOrPut(root) { nextGroupId++ }
        }
    }

    /**
     * 增量同步后的全库去重对账：
     * - 至少包含一首“本次新增/更新”或“原本未忽略重复状态”的曲目簇，保留新分组编号
     * - 全部曲目都已存在于本地且用户先前已解决/忽略（existingGroupId == null）的簇，保持 null，不再打扰
     */
    fun reconcileGroupIds(
        items: List<DuplicateKeyItem>,
        existingGroupIds: List<Int?>,
        touchedFlags: List<Boolean>
    ): List<Int?> {
        require(items.size == existingGroupIds.size && items.size == touchedFlags.size) {
            "items, existingGroupIds, and touchedFlags must have the same size"
        }
        val rawGroups = computeGroupIds(items)
        val indicesByRawGroup = mutableMapOf<Int, MutableList<Int>>()
        rawGroups.forEachIndexed { idx, gid ->
            if (gid != null) {
                indicesByRawGroup.getOrPut(gid) { mutableListOf() }.add(idx)
            }
        }

        val finalGroups = MutableList<Int?>(items.size) { null }
        var nextGroupId = 1
        for (clusterIndices in indicesByRawGroup.values) {
            if (clusterIndices.size < 2) continue
            val needsReview = clusterIndices.any { idx ->
                touchedFlags[idx] || existingGroupIds[idx] != null
            }
            if (needsReview) {
                val assigned = nextGroupId++
                clusterIndices.forEach { idx -> finalGroups[idx] = assigned }
            }
        }
        return finalGroups
    }

    private fun normalizeTitle(text: String): String {
        return text
            .replace(bracketStripRegex, "")
            .replace(titleNoiseRegex, "")
            .replace(titleSeparatorRegex, "")
            .trim()
            .lowercase()
    }

    /**
     * 带上限剪枝的带状 Levenshtein（Ukkonen），复用调用方提供的行缓冲以零分配执行。
     * 若最小编辑距离超过 maxDist，直接返回 maxDist + 1 提前终止。
     */
    private fun bandedLevenshtein(
        lhs: CharSequence,
        rhs: CharSequence,
        maxDist: Int,
        bufA: IntArray,
        bufB: IntArray
    ): Int {
        val n = lhs.length
        val m = rhs.length
        if (kotlin.math.abs(n - m) > maxDist) return maxDist + 1
        if (n == 0) return m
        if (m == 0) return n

        val inf = maxDist + 1
        var prev = bufA
        var curr = bufB
        val initLimit = minOf(m, maxDist)
        for (j in 0..initLimit) prev[j] = j
        if (initLimit + 1 <= m) prev[initLimit + 1] = inf

        for (i in 1..n) {
            val jStart = max(1, i - maxDist)
            val jEnd = minOf(m, i + maxDist)
            if (jStart > jEnd) return inf

            curr[0] = i
            if (jStart > 1) curr[jStart - 1] = inf
            if (i + maxDist <= m) prev[i + maxDist] = inf

            var rowMin = inf
            val ci = lhs[i - 1]
            for (j in jStart..jEnd) {
                val cost = if (ci == rhs[j - 1]) 0 else 1
                val sub = prev[j - 1] + cost
                val del = prev[j] + 1
                val ins = curr[j - 1] + 1
                val best = minOf(sub, minOf(del, ins))
                curr[j] = best
                if (best < rowMin) rowMin = best
            }
            if (rowMin > maxDist) return inf

            val temp = prev
            prev = curr
            curr = temp
        }
        return prev[m]
    }
}
