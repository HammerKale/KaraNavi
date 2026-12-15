package com.karanavi.app.domain.classifier

/**
 * 轻量级 Aho-Corasick 多模式自动机，用于将 O(P * L) 的批量子串扫描降为单遍 O(L)。
 * 每个节点仅保存最小模式索引（匹配优先级最高的模式，如按长度降序排列时的最长命中）。
 */
internal class AhoCorasickMatcher private constructor(
    private val transitions: Array<HashMap<Char, Int>>,
    private val fail: IntArray,
    private val bestMatchIndex: IntArray
) {
    /**
     * 判断文本中是否存在任意模式串（单遍 O(L)）
     */
    fun containsAny(text: CharSequence): Boolean {
        if (transitions.size <= 1 || text.isEmpty()) return false
        var state = 0
        for (i in 0 until text.length) {
            val ch = text[i]
            while (state != 0 && !transitions[state].containsKey(ch)) {
                state = fail[state]
            }
            state = transitions[state][ch] ?: 0
            if (bestMatchIndex[state] != -1) return true
        }
        return false
    }

    /**
     * 返回文本中命中的最小模式索引（未命中返回 -1）。
     * 若输入模式按优先级（如长度降序）排序，则等价于 linear firstOrNull 扫描。
     */
    fun findFirstPriorityMatch(text: CharSequence): Int {
        if (transitions.size <= 1 || text.isEmpty()) return -1
        var state = 0
        var best = Int.MAX_VALUE
        for (i in 0 until text.length) {
            val ch = text[i]
            while (state != 0 && !transitions[state].containsKey(ch)) {
                state = fail[state]
            }
            state = transitions[state][ch] ?: 0
            val hit = bestMatchIndex[state]
            if (hit != -1 && hit < best) {
                best = hit
                if (best == 0) return 0
            }
        }
        return if (best == Int.MAX_VALUE) -1 else best
    }

    companion object {
        fun build(patterns: List<String>): AhoCorasickMatcher {
            val nextList = ArrayList<HashMap<Char, Int>>(maxOf(16, patterns.size * 4))
            val matchList = ArrayList<Int>(maxOf(16, patterns.size * 4))
            nextList.add(HashMap())
            matchList.add(-1)

            for (pIdx in patterns.indices) {
                val pattern = patterns[pIdx]
                if (pattern.isEmpty()) continue
                var state = 0
                for (i in 0 until pattern.length) {
                    val ch = pattern[i]
                    val next = nextList[state][ch]
                    if (next != null) {
                        state = next
                    } else {
                        val newState = nextList.size
                        nextList[state][ch] = newState
                        nextList.add(HashMap(4))
                        matchList.add(-1)
                        state = newState
                    }
                }
                if (matchList[state] == -1 || pIdx < matchList[state]) {
                    matchList[state] = pIdx
                }
            }

            val nodeCount = nextList.size
            val fail = IntArray(nodeCount)
            val bestMatch = IntArray(nodeCount) { matchList[it] }
            val queue = IntArray(nodeCount)
            var head = 0
            var tail = 0

            for (child in nextList[0].values) {
                fail[child] = 0
                queue[tail++] = child
            }

            while (head < tail) {
                val u = queue[head++]
                for ((ch, v) in nextList[u]) {
                    var f = fail[u]
                    while (f != 0 && !nextList[f].containsKey(ch)) {
                        f = fail[f]
                    }
                    val targetFail = nextList[f][ch] ?: 0
                    fail[v] = targetFail
                    val inherited = bestMatch[targetFail]
                    if (inherited != -1 && (bestMatch[v] == -1 || inherited < bestMatch[v])) {
                        bestMatch[v] = inherited
                    }
                    queue[tail++] = v
                }
            }

            return AhoCorasickMatcher(
                transitions = nextList.toTypedArray(),
                fail = fail,
                bestMatchIndex = bestMatch
            )
        }
    }
}

/**
 * 支持单遍报告全部命中标签的 Aho-Corasick 自动机（带 dictionary suffix link），
 * 用于 IpClassifier 将数百条规则的 O(R * L) 全量扫描降为单遍 O(L)。
 */
internal class MultiAhoCorasickMatcher private constructor(
    private val transitions: Array<HashMap<Char, Int>>,
    private val fail: IntArray,
    private val dictLink: IntArray,
    private val outputs: Array<IntArray?>
) {
    inline fun forEachMatch(
        text: CharSequence,
        foldAsciiLower: Boolean = false,
        onMatch: (Int) -> Unit
    ) {
        if (transitions.size <= 1 || text.isEmpty()) return
        var state = 0
        for (i in 0 until text.length) {
            val raw = text[i]
            val ch = if (foldAsciiLower && raw in 'A'..'Z') (raw.code + 32).toChar() else raw
            while (state != 0 && !transitions[state].containsKey(ch)) {
                state = fail[state]
            }
            state = transitions[state][ch] ?: 0
            var outNode = if (outputs[state] != null) state else dictLink[state]
            while (outNode != 0) {
                val ids = outputs[outNode]!!
                for (id in ids) {
                    onMatch(id)
                }
                outNode = dictLink[outNode]
            }
        }
    }

    companion object {
        fun build(entries: List<Pair<String, Int>>): MultiAhoCorasickMatcher {
            val initialCap = maxOf(16, entries.size * 4)
            val nextList = ArrayList<HashMap<Char, Int>>(initialCap)
            val outputBuilders = ArrayList<LinkedHashSet<Int>?>(initialCap)
            nextList.add(HashMap())
            outputBuilders.add(null)

            for ((pattern, value) in entries) {
                if (pattern.isEmpty()) continue
                var state = 0
                for (i in 0 until pattern.length) {
                    val ch = pattern[i]
                    val next = nextList[state][ch]
                    if (next != null) {
                        state = next
                    } else {
                        val newState = nextList.size
                        nextList[state][ch] = newState
                        nextList.add(HashMap(4))
                        outputBuilders.add(null)
                        state = newState
                    }
                }
                val bucket = outputBuilders[state] ?: LinkedHashSet<Int>(2).also { outputBuilders[state] = it }
                bucket.add(value)
            }

            val nodeCount = nextList.size
            val fail = IntArray(nodeCount)
            val dictLink = IntArray(nodeCount)
            val outputs = Array<IntArray?>(nodeCount) { idx ->
                outputBuilders[idx]?.toIntArray()
            }
            val queue = IntArray(nodeCount)
            var head = 0
            var tail = 0

            for (child in nextList[0].values) {
                fail[child] = 0
                dictLink[child] = 0
                queue[tail++] = child
            }

            while (head < tail) {
                val u = queue[head++]
                for ((ch, v) in nextList[u]) {
                    var f = fail[u]
                    while (f != 0 && !nextList[f].containsKey(ch)) {
                        f = fail[f]
                    }
                    val targetFail = nextList[f][ch] ?: 0
                    fail[v] = targetFail
                    dictLink[v] = if (outputs[targetFail] != null) targetFail else dictLink[targetFail]
                    queue[tail++] = v
                }
            }

            return MultiAhoCorasickMatcher(
                transitions = nextList.toTypedArray(),
                fail = fail,
                dictLink = dictLink,
                outputs = outputs
            )
        }
    }
}
