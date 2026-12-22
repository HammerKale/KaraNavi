package com.karanavi.app.data.api

import com.karanavi.app.data.api.model.SearchVideoItemDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

typealias BiliSearchVideoItem = com.karanavi.app.domain.model.BiliSearchVideoItem

/**
 * B 站站内伴奏直搜客户端：
 * - 若用户输入已含伴奏/KTV 词缀则按原词直搜（20 条）；
 * - 否则默认分别以「原词 + KTV」「原词 + 卡拉OK」「原词 + ニコカラ」并发三路 WBI 搜索，
 *   每组关键词拉取 20 条，按轮询顺序去重合并并展示全部剩余结果，确保中/日/韩等伴奏稿件均衡召回。
 */
class BiliSearchClient(
    private val playUrlResolver: BiliPlayUrlResolver
) {
    suspend fun searchKaraokeVideos(
        api: BilibiliApi,
        rawQuery: String,
        pageSizePerQuery: Int = DEFAULT_PAGE_SIZE_PER_QUERY,
        limit: Int = Int.MAX_VALUE
    ): Result<List<BiliSearchVideoItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val queries = buildSearchQueries(rawQuery)
            if (queries.isEmpty()) return@runCatching emptyList()

            playUrlResolver.ensureBuvid3(api)
            val effectivePageSize = pageSizePerQuery.coerceIn(1, 50)

            val outcomes = coroutineScope {
                queries.map { q ->
                    async {
                        runCatching { fetchSingleSearch(api, q, pageSize = effectivePageSize) }
                    }
                }.awaitAll()
            }

            val succeededLists = outcomes.mapNotNull { it.getOrNull() }
            if (succeededLists.isEmpty()) {
                val firstErr = outcomes.firstNotNullOfOrNull { it.exceptionOrNull() }
                throw firstErr ?: IllegalStateException("Bilibili搜索请求失败")
            }

            mergeAndDedupeTop(succeededLists, limit = limit)
        }
    }

    private suspend fun fetchSingleSearch(
        api: BilibiliApi,
        keyword: String,
        pageSize: Int,
        allowRetryOn403: Boolean = true
    ): List<BiliSearchVideoItem> {
        val mixinKey = playUrlResolver.getOrFetchMixinKey(api)
            ?: error("获取Bilibili搜索签名密钥失败")
        val params = mutableMapOf(
            "search_type" to "video",
            "keyword" to keyword,
            "page" to "1",
            "page_size" to pageSize.toString(),
            "order" to "totalrank"
        )
        val signed = WbiSignature.signParams(params, mixinKey)
        val resp = api.searchByType(signed)
        if (resp.code == -403 && allowRetryOn403) {
            playUrlResolver.invalidateWbiCache()
            return fetchSingleSearch(api, keyword, pageSize, allowRetryOn403 = false)
        }
        if (resp.code != 0) {
            error(resp.message.ifBlank { "Bilibili搜索失败 (code=${resp.code})" })
        }
        return resp.data?.result.orEmpty()
            .filter { it.bvid.isNotBlank() }
            .map { it.toDomainItem() }
    }

    private fun SearchVideoItemDto.toDomainItem(): BiliSearchVideoItem {
        val cleanTitle = stripHtmlAndEntities(title)
        val resolvedAid = aid.takeIf { it > 0L } ?: BiliPlayUrlResolver.bv2av(bvid) ?: 0L
        return BiliSearchVideoItem(
            aid = resolvedAid,
            bvid = bvid.trim(),
            title = cleanTitle.ifBlank { bvid.trim() },
            author = stripHtmlAndEntities(author),
            coverUrl = normalizePicUrl(pic),
            durationText = duration.trim(),
            durationSeconds = parseDurationToSeconds(duration),
            playCount = play.coerceAtLeast(0L),
            pubDate = pubdate.coerceAtLeast(0L)
        )
    }

    companion object {
    const val DEFAULT_PAGE_SIZE_PER_QUERY = 20

    private val htmlTagRegex = Regex("<[^>]+>")
    private val whitespaceRegex = Regex("\\s+")
    private val karaokeKeywordRegex = Regex(
        "(?i)(ktv|karaoke|卡拉\\s*ok|伴奏|纯伴奏|消音|off\\s*vocal|instrumental|ニコカラ|カラオケ|ビリカラ|노래방)"
    )

    private val defaultKaraokeSuffixes = listOf("KTV", "卡拉OK", "ニコカラ")

    fun hasKaraokeKeyword(query: String): Boolean =
        karaokeKeywordRegex.containsMatchIn(query)

    fun buildSearchQueries(rawQuery: String): List<String> {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (hasKaraokeKeyword(trimmed)) return listOf(trimmed)
        return defaultKaraokeSuffixes.map { suffix -> "$trimmed $suffix" }
    }

    fun stripHtmlAndEntities(raw: String): String {
        if (raw.isEmpty()) return ""
        val withoutTags = htmlTagRegex.replace(raw, "")
        return withoutTags
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
            .replace(whitespaceRegex, " ")
            .trim()
    }

    fun normalizePicUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("http://") -> "https://" + trimmed.substring(7)
            else -> trimmed
        }
    }

    fun parseDurationToSeconds(raw: String): Int {
        val parts = raw.trim().split(':').mapNotNull { it.toIntOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            1 -> parts[0]
            else -> 0
        }.coerceAtLeast(0)
    }

    fun mergeAndDedupeTop(
        resultLists: List<List<BiliSearchVideoItem>>,
        limit: Int = Int.MAX_VALUE
    ): List<BiliSearchVideoItem> {
        if (limit <= 0 || resultLists.isEmpty()) return emptyList()
        val totalApprox = resultLists.sumOf { it.size }.coerceAtMost(limit)
        if (totalApprox <= 0) return emptyList()
        val seenBvids = HashSet<String>((totalApprox * 2).coerceAtLeast(16))
        val merged = ArrayList<BiliSearchVideoItem>(totalApprox)
        val maxLen = resultLists.maxOfOrNull { it.size } ?: 0
        for (rank in 0 until maxLen) {
            for (list in resultLists) {
                if (rank >= list.size) continue
                val item = list[rank]
                val key = item.bvid.trim().lowercase()
                if (key.isEmpty() || !seenBvids.add(key)) continue
                merged.add(item)
                if (merged.size >= limit) return merged
            }
        }
        return merged
    }
    }
}
