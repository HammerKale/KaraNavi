package com.karanavi.app.domain.classifier

import com.karanavi.app.domain.model.CustomCatalogCsvPayload
import com.karanavi.app.domain.model.CustomCatalogParseSummary
import com.karanavi.app.domain.model.SongLanguage
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.Locale

data class IdolmasterSongEntry(
    val songName: String,
    val normalizedKey: String,
    val rawSinger: String,
    val formattedArtist: String?,
    val branches: List<String>,
    val ipPaths: List<List<String>>,
    val language: String?,
    val isCustom: Boolean = false,
    val entryContextTerms: Set<String> = emptySet()
)

data class IdolmasterMatchResult(
    val songName: String,
    val originalArtist: String?,
    val ipPaths: List<List<String>>,
    val language: String?,
    val isCover: Boolean,
    val matchType: String = "",
    val matchedCandidate: String = "",
    val hasImasContext: Boolean = false,
    val disambiguationDetail: String? = null,
    val isCustom: Boolean = false
)

/**
 * 本地曲库与角色-CV 映射匹配器（内置偶像大师曲库 + 用户自定义导入 CSV 曲库，线程安全只读索引）
 */
class IdolmasterCatalog private constructor(
    private val exactIndex: Map<String, List<IdolmasterSongEntry>>,
    private val longEntriesSorted: List<IdolmasterSongEntry>,
    private val longEntriesMatcher: AhoCorasickMatcher,
    private val customLongEntriesSorted: List<IdolmasterSongEntry>,
    private val customLongEntriesMatcher: AhoCorasickMatcher,
    private val contextTermsMatcher: AhoCorasickMatcher,
    private val customContextTermsMatcher: AhoCorasickMatcher,
    val size: Int,
    val builtInEntryCount: Int = size,
    val customEntryCount: Int = 0
) {

    internal data class TitleCandidate(
        val text: String,
        val normalizedKey: String,
        val isSingleWordSlice: Boolean = false
    )

    internal class VideoMatchCache {
        val candidatesByVideoTitle = HashMap<String, List<TitleCandidate>>()
        val normalizedVideoByTitle = HashMap<String, String>()
    }

    private data class MatchCandidateHit(
        val entries: List<IdolmasterSongEntry>,
        val matchType: String,
        val matchedCandidate: String,
        val disambiguationDetail: String?
    )

    fun match(
        partTitle: String,
        videoTitle: String,
        tags: List<String>,
        extraVideoContext: Boolean = false,
        extraBranchHint: String? = null
    ): IdolmasterMatchResult? = matchInternal(
        partTitle = partTitle,
        videoTitle = videoTitle,
        tags = tags,
        extraVideoContext = extraVideoContext,
        extraBranchHint = extraBranchHint,
        videoCache = null
    )

    internal fun matchWithCache(
        partTitle: String,
        videoTitle: String,
        tags: List<String>,
        extraVideoContext: Boolean = false,
        extraBranchHint: String? = null,
        videoCache: VideoMatchCache
    ): IdolmasterMatchResult? = matchInternal(
        partTitle = partTitle,
        videoTitle = videoTitle,
        tags = tags,
        extraVideoContext = extraVideoContext,
        extraBranchHint = extraBranchHint,
        videoCache = videoCache
    )

    private fun matchInternal(
        partTitle: String,
        videoTitle: String,
        tags: List<String>,
        extraVideoContext: Boolean,
        extraBranchHint: String?,
        videoCache: VideoMatchCache?
    ): IdolmasterMatchResult? {
        val fullContent = buildString {
            append(partTitle).append(' ')
            append(videoTitle).append(' ')
            if (tags.isNotEmpty()) append(tags.joinToString(" "))
            if (!extraBranchHint.isNullOrBlank()) {
                append(' ').append(extraBranchHint)
            }
        }
        val isCover = isCoverOrRemix(fullContent)
        val normalizedFullContent = normalizeKey(fullContent)
        val hasImasContext = extraVideoContext || hasImasContext(fullContent, normalizedFullContent)
        val hasCustomContext = customEntryCount > 0 && (
            extraVideoContext ||
                (normalizedFullContent.length >= 2 && customContextTermsMatcher.containsAny(normalizedFullContent))
            )

        // 1. 优先从分 P 标题候选做精确查表，其次再用视频主标题补充
        val partCandidates = buildCandidateStrings(partTitle)
        val exactFromPart = findExactMatch(
            candidates = partCandidates,
            fullContent = fullContent,
            normalizedFullContent = normalizedFullContent,
            hasImasContext = hasImasContext,
            extraVideoContext = extraVideoContext,
            matchType = "EXACT_PART"
        )
        if (exactFromPart != null) {
            return toMatchResult(exactFromPart, isCover, hasImasContext)
        }

        if (videoTitle.isNotBlank() && videoTitle != partTitle) {
            val videoCandidates = videoCache?.candidatesByVideoTitle?.getOrPut(videoTitle) {
                buildCandidateStrings(videoTitle)
            } ?: buildCandidateStrings(videoTitle)
            val exactFromVideo = findExactMatch(
                candidates = videoCandidates,
                fullContent = fullContent,
                normalizedFullContent = normalizedFullContent,
                hasImasContext = hasImasContext,
                extraVideoContext = extraVideoContext,
                matchType = "EXACT_VIDEO"
            )
            if (exactFromVideo != null) {
                return toMatchResult(exactFromVideo, isCover, hasImasContext)
            }
        }

        // 2. 具备明确上下文时，对包含较多噪声的长标题执行子串兜底匹配（自定义曲库优先于内置曲库）
        if (hasCustomContext || hasImasContext) {
            val normalizedPart = normalizeKey(ArtistExtractor.cleanNoise(partTitle))
            if (hasCustomContext) {
                val customSubPart = findCustomSubstringMatch(
                    normalizedText = normalizedPart,
                    fullContent = fullContent,
                    normalizedFullContent = normalizedFullContent,
                    extraVideoContext = extraVideoContext,
                    matchType = "SUBSTRING_PART"
                )
                if (customSubPart != null) {
                    return toMatchResult(customSubPart, isCover, hasImasContext)
                }
            }
            if (hasImasContext) {
                val subFromPart = findSubstringMatch(normalizedPart, fullContent, normalizedFullContent, "SUBSTRING_PART")
                if (subFromPart != null) {
                    return toMatchResult(subFromPart, isCover, hasImasContext)
                }
            }

            if (videoTitle.isNotBlank() && videoTitle != partTitle) {
                val normalizedVideo = videoCache?.normalizedVideoByTitle?.getOrPut(videoTitle) {
                    normalizeKey(ArtistExtractor.cleanNoise(videoTitle))
                } ?: normalizeKey(ArtistExtractor.cleanNoise(videoTitle))
                if (hasCustomContext) {
                    val customSubVideo = findCustomSubstringMatch(
                        normalizedText = normalizedVideo,
                        fullContent = fullContent,
                        normalizedFullContent = normalizedFullContent,
                        extraVideoContext = extraVideoContext,
                        matchType = "SUBSTRING_VIDEO"
                    )
                    if (customSubVideo != null) {
                        return toMatchResult(customSubVideo, isCover, hasImasContext)
                    }
                }
                if (hasImasContext) {
                    val subFromVideo = findSubstringMatch(normalizedVideo, fullContent, normalizedFullContent, "SUBSTRING_VIDEO")
                    if (subFromVideo != null) {
                        return toMatchResult(subFromVideo, isCover, hasImasContext)
                    }
                }
            }
        }

        return null
    }

    private fun findExactMatch(
        candidates: List<TitleCandidate>,
        fullContent: String,
        normalizedFullContent: String,
        hasImasContext: Boolean,
        extraVideoContext: Boolean,
        matchType: String
    ): MatchCandidateHit? {
        for (candidate in candidates) {
            val key = candidate.normalizedKey
            if (key.isEmpty() || key in metadataNoiseTokens) continue
            val entries = exactIndex[key] ?: continue

            // 短曲名/常见词（如 "i"、"花"、"雪"、"Roar"、"idol"）必须具备对应上下文才采信
            val isLongEnoughWithoutContext = if (isAsciiAlphaNum(key)) {
                key.length >= 10
            } else {
                key.length >= 6
            }
            val eligible = entries.filter { entry ->
                if (entry.isCustom) {
                    isLongEnoughWithoutContext ||
                        extraVideoContext ||
                        matchesEntryContext(entry, fullContent, normalizedFullContent)
                } else {
                    isLongEnoughWithoutContext || hasImasContext
                }
            }
            if (eligible.isNotEmpty()) {
                val (resolved, detail) = disambiguateEntries(eligible, fullContent, normalizedFullContent)
                return MatchCandidateHit(
                    entries = resolved,
                    matchType = matchType,
                    matchedCandidate = candidate.text,
                    disambiguationDetail = detail
                )
            }
        }
        return null
    }

    private fun findSubstringMatch(
        normalizedText: String,
        fullContent: String,
        normalizedFullContent: String,
        matchType: String
    ): MatchCandidateHit? {
        if (normalizedText.length < 4 || longEntriesSorted.isEmpty()) return null
        val matchedIdx = longEntriesMatcher.findFirstPriorityMatch(normalizedText)
        if (matchedIdx < 0) return null
        val entry = longEntriesSorted[matchedIdx]
        val allSameKey = (exactIndex[entry.normalizedKey] ?: listOf(entry)).filter { !it.isCustom }
        val (resolved, detail) = disambiguateEntries(allSameKey.ifEmpty { listOf(entry) }, fullContent, normalizedFullContent)
        return MatchCandidateHit(
            entries = resolved,
            matchType = matchType,
            matchedCandidate = entry.songName,
            disambiguationDetail = detail
        )
    }

    private fun findCustomSubstringMatch(
        normalizedText: String,
        fullContent: String,
        normalizedFullContent: String,
        extraVideoContext: Boolean,
        matchType: String
    ): MatchCandidateHit? {
        if (normalizedText.length < 4 || customLongEntriesSorted.isEmpty()) return null
        val matchedIdx = customLongEntriesMatcher.findFirstPriorityMatch(normalizedText)
        if (matchedIdx < 0) return null
        val entry = customLongEntriesSorted[matchedIdx]
        val sameKeyCustom = (exactIndex[entry.normalizedKey] ?: listOf(entry))
            .filter { it.isCustom && (extraVideoContext || matchesEntryContext(it, fullContent, normalizedFullContent)) }
        if (sameKeyCustom.isEmpty()) return null
        val (resolved, detail) = disambiguateEntries(sameKeyCustom, fullContent, normalizedFullContent)
        return MatchCandidateHit(
            entries = resolved,
            matchType = matchType,
            matchedCandidate = entry.songName,
            disambiguationDetail = detail
        )
    }

    private fun matchesEntryContext(
        entry: IdolmasterSongEntry,
        fullContent: String,
        normalizedFullContent: String
    ): Boolean {
        if (entry.entryContextTerms.isEmpty()) return false
        for (term in entry.entryContextTerms) {
            if (term.isNotEmpty() && normalizedFullContent.contains(term)) {
                return true
            }
        }
        for (branch in entry.branches) {
            if (branch.length >= 2 && matchesBranchHint(branch, fullContent)) {
                return true
            }
        }
        return false
    }

    private fun disambiguateEntries(
        entries: List<IdolmasterSongEntry>,
        fullContent: String,
        normalizedContent: String
    ): Pair<List<IdolmasterSongEntry>, String?> {
        if (entries.size <= 1) return entries to null
        val scored = entries.map { entry ->
            var score = 0
            for (branch in entry.branches) {
                if (matchesBranchHint(branch, fullContent)) score += 3
            }
            if (entry.isCustom && entry.entryContextTerms.any { it.isNotEmpty() && normalizedContent.contains(it) }) {
                score += 2
            }
            if (entry.formattedArtist != null) {
                entry.rawSinger.split('/').map { stripParenNote(it.trim()) }.forEach { token ->
                    val norm = normalizeKey(token)
                    if (norm.length >= 2 && normalizedContent.contains(norm)) score += 2
                }
            }
            entry to score
        }
        val summary = scored.joinToString(" | ") { (entry, score) ->
            "${entry.songName}[${entry.branches.joinToString("/")}](score=$score)"
        }
        val bestScore = scored.maxOf { it.second }
        if (bestScore > 0) {
            val winners = scored.filter { it.second == bestScore }.map { it.first }
            if (winners.size == 1) return winners to "已消歧: $summary"
            val customWinners = winners.filter { it.isCustom }
            if (customWinners.size == 1) return customWinners to "已消歧(自定义曲库优先): $summary"
        }
        val customOnly = entries.filter { it.isCustom }
        if (customOnly.size == 1 && entries.any { !it.isCustom }) {
            return customOnly to "自定义曲库优先: $summary"
        }
        return entries to "未完全消歧(保留多候选项): $summary"
    }

    private fun toMatchResult(
        hit: MatchCandidateHit,
        isCover: Boolean,
        hasImasContext: Boolean
    ): IdolmasterMatchResult {
        val matchedEntries = hit.entries
        val primary = matchedEntries.first()
        val artist = if (matchedEntries.size == 1) {
            primary.formattedArtist
        } else {
            // 同名多曲未能消歧时，若各版本演唱者一致才保留，否则避免错配
            val distinctArtists = matchedEntries.mapNotNull { it.formattedArtist }.distinct()
            if (distinctArtists.size == 1) distinctArtists.first() else null
        }
        val mergedPaths = matchedEntries.flatMap { it.ipPaths }.distinct()
        val isCustomHit = matchedEntries.all { it.isCustom }
        val lang = when {
            matchedEntries.any { it.language == SongLanguage.KOREAN.label } &&
                matchedEntries.all { it.language == SongLanguage.KOREAN.label } -> SongLanguage.KOREAN.label
            else -> primary.language
        }
        return IdolmasterMatchResult(
            songName = primary.songName,
            originalArtist = artist,
            ipPaths = if (isCustomHit) mergedPaths else mergedPaths.ifEmpty { listOf(listOf(ROOT_CATEGORY)) },
            language = lang,
            isCover = isCover,
            matchType = hit.matchType,
            matchedCandidate = hit.matchedCandidate,
            hasImasContext = hasImasContext,
            disambiguationDetail = hit.disambiguationDetail,
            isCustom = isCustomHit
        )
    }

    private fun hasImasContext(fullContent: String, normalized: String): Boolean {
        if (imasContextRegex.containsMatchIn(fullContent)) return true
        if (normalized.length < 3) return false
        return contextTermsMatcher.containsAny(normalized)
    }

    companion object {
        const val ROOT_CATEGORY = "偶像大师"
        const val SONGS_ASSET = "idolmaster_songs.csv"
        const val CV_ASSET = "idolmaster_cv.csv"

        private val imasContextRegex = Regex(
            "(?i)(アイマス|偶像大师|idolm@ster|idolmaster|im@s|1m@5|\\bimas\\b|ミリオン|ミリシタ|百万现场|million\\s*live|\\bml\\d+th\\b|" +
                "デレステ|デレマス|デレアニ|灰姑娘|灰灰|cinderella\\s*girls|\\bu149\\b|\\bss\\d+a\\b|シャニマス|shiny\\s*colors|闪耀色彩|\\bsc\\b|\\bsidem\\b|" +
                "学マス|学园偶像大师|学马仕|初星|gakumas|765\\s*pro|283\\s*pro|315\\s*pro|961\\s*pro|876\\s*pro|" +
                "765allstars|vα-liv|va-liv|ヴイアライヴ|xenoglossia|星耀季节|スターリット)"
        )

        private val coverOrRemixRegex = Regex(
            "(?i)(\\bcover\\b|\\bremix\\b|\\butau\\b|\\bvocaloid\\b|\\bsynthv\\b|\\bcevio\\b|" +
                "翻唱|歌ってみた|唱见|人力vocaloid|人力ボカロ|调教|调音|鬼畜|ai翻唱|初音ミク|初音未来|洛天依|星尘|重音テト)"
        )

        private val branchHintsMap: Map<String, Regex> = mapOf(
            "偶像大师" to Regex("(?i)(765|本家|allstars|as組)"),
            "偶像大师 百万现场" to Regex("(?i)(ミリオン|ミリシタ|million|百万|\\bml\\d+th\\b)"),
            "偶像大师 灰姑娘女孩" to Regex("(?i)(デレステ|デレマス|cinderella|灰姑娘|灰灰|cgss|\\bu149\\b|\\bss\\d+a\\b)"),
            "偶像大师 SideM" to Regex("(?i)(sidem|315|エムステ|サイスタ)"),
            "偶像大师 闪耀色彩" to Regex("(?i)(シャニマス|shiny|283|シャニソン|闪耀色彩|\\bsc\\b)"),
            "学园偶像大师" to Regex("(?i)(学マス|学园偶像大师|学马仕|初星|gakumas)"),
            "偶像大师 vα-liv" to Regex("(?i)(vα-liv|va-liv|ヴイアライヴ)"),
            "偶像大师.KR" to Regex("(?i)(idolmaster\\.kr|real\\s*girls\\s*project|rgp)"),
            "偶像大师 星耀季节" to Regex("(?i)(星耀季节|スターリット|スタマス|starlit)"),
            "偶像大师 XENOGLOSSIA" to Regex("(?i)(xenoglossia|ゼノグラシア)")
        )

        private val leadingRoleNoteRegex = Regex("^[（(][^）)]+[）)]\\s*(.+)$")
        private val outerParensOnlyRegex = Regex("^[（(]([^）)]+)[）)]$")
        private val bracketTagRegex = Regex("[【\\[][^】\\]]*[】\\]]")
        private val trailingVersionParenRegex = Regex("\\s*[（(](?:[^）)]*(?:ver\\.?|version|size|edit|mix|inst|off|on|live|solo|game|short|full|伴奏|原唱|纯享|高音质)[^）)]*)[）)]$", RegexOption.IGNORE_CASE)
        private val trailingAnyParenRegex = Regex("\\s*[（(〈<][^）)〉>]+[）)〉>]\\s*$")
        private val quoteExtractRegex = Regex("[《〈「『](.+?)[》〉」』]")
        private val letterAdjacentLeetRegex = Regex("(?<=[a-zA-Z])[0145]|[0145](?=[a-zA-Z])")
        private val nonWordNormalizeRegex = Regex("[^\\p{L}\\p{N}]+")
        private val parenNoteRegex = Regex("\\s*[（(][^）)]*[）)]")
        private val candidateDelimRegex = Regex("\\s*[-–—/／|｜_]+\\s*")
        private val whitespaceSplitRegex = Regex("\\s+")
        private val ordinalOrStageRegex = Regex("^(?i)(?:ml|ss|sc|cg|act|day|ep|vol|part|ver)?\\d+(?:st|nd|rd|th)?[ab]?(?:act\\d+|day\\d+)?$")
        private val rootOnlyPath: List<List<String>> = listOf(listOf(ROOT_CATEGORY))
        private val metadataNoiseTokens = setOf(
            "live", "ver", "version", "solo", "full", "short", "edit", "mix",
            "inst", "mv", "day1", "day2", "ktv", "karaoke", "cover", "remix"
        )

        private val customKeywordSplitRegex = Regex("[/／;；|｜、,，\\s]+")
        private val customIpSplitRegex = Regex("[/／;；|｜]+")
        private val customIpTierSplitRegex = Regex("\\s*(?:>|::|→)\\s*")

        fun loadFromStreams(
            songsStream: InputStream,
            cvStream: InputStream,
            customCsvPayloads: List<CustomCatalogCsvPayload> = emptyList()
        ): IdolmasterCatalog {
            val cvData = parseCvTable(cvStream)
            val builtInEntries = parseSongsTable(songsStream, cvData.cvMap)
            val customEntries = customCsvPayloads.flatMap { payload ->
                parseCustomCsvEntries(payload.csvContent, cvData.cvMap).first
            }
            return buildCatalog(
                builtInEntries = builtInEntries,
                customEntries = customEntries,
                builtInContextTerms = cvData.contextTerms
            )
        }

        fun loadCustomOnly(customCsvPayloads: List<CustomCatalogCsvPayload>): IdolmasterCatalog {
            val customEntries = customCsvPayloads.flatMap { payload ->
                parseCustomCsvEntries(payload.csvContent, emptyMap()).first
            }
            return buildCatalog(
                builtInEntries = emptyList(),
                customEntries = customEntries,
                builtInContextTerms = emptySet()
            )
        }

        /**
         * 校验并预解析用户上传的自定义 CSV 曲库，返回有效条目数与示例曲名
         */
        fun parseCustomCsvSummary(csvContent: String): CustomCatalogParseSummary {
            val (entries, detectedColumns) = parseCustomCsvEntries(csvContent, emptyMap())
            return CustomCatalogParseSummary(
                songCount = entries.size,
                sampleSongNames = entries.take(5).map { it.songName },
                detectedColumns = detectedColumns
            )
        }

        private fun buildCatalog(
            builtInEntries: List<IdolmasterSongEntry>,
            customEntries: List<IdolmasterSongEntry>,
            builtInContextTerms: Set<String>
        ): IdolmasterCatalog {
            val allEntries = ArrayList<IdolmasterSongEntry>(builtInEntries.size + customEntries.size)
            allEntries.addAll(builtInEntries)
            allEntries.addAll(customEntries)

            val exactMap = LinkedHashMap<String, MutableList<IdolmasterSongEntry>>(allEntries.size)
            for (entry in allEntries) {
                if (entry.normalizedKey.isNotEmpty()) {
                    exactMap.getOrPut(entry.normalizedKey) { mutableListOf() }.add(entry)
                }
            }
            // 为带尾注的版本曲名（如 "Kosmos, Cosmos〈MA09 Ver.〉"）补充基础别名索引
            for (entry in allEntries) {
                val stripped = entry.songName.replace(trailingAnyParenRegex, "").trim()
                if (stripped.length != entry.songName.length && stripped.isNotEmpty()) {
                    val aliasKey = normalizeKey(stripped)
                    if (aliasKey.length >= 6 && aliasKey != entry.normalizedKey && aliasKey !in exactMap) {
                        exactMap.getOrPut(aliasKey) { mutableListOf() }.add(entry)
                    }
                }
            }

            fun extractLongEntries(source: List<IdolmasterSongEntry>): List<IdolmasterSongEntry> = source
                .filter { entry ->
                    val k = entry.normalizedKey
                    if (isAsciiAlphaNum(k)) k.length >= 8 else k.length >= 5
                }
                .distinctBy { it.normalizedKey }
                .sortedByDescending { it.normalizedKey.length }

            val longEntries = extractLongEntries(builtInEntries)
            val customLongEntries = extractLongEntries(customEntries)
            val customContextTerms = HashSet<String>(customEntries.size * 2)
            for (entry in customEntries) {
                customContextTerms.addAll(entry.entryContextTerms)
            }

            val longEntriesMatcher = AhoCorasickMatcher.build(longEntries.map { it.normalizedKey })
            val customLongEntriesMatcher = AhoCorasickMatcher.build(customLongEntries.map { it.normalizedKey })
            val contextTermsMatcher = AhoCorasickMatcher.build(builtInContextTerms.toList())
            val customContextTermsMatcher = AhoCorasickMatcher.build(customContextTerms.toList())

            return IdolmasterCatalog(
                exactIndex = exactMap,
                longEntriesSorted = longEntries,
                longEntriesMatcher = longEntriesMatcher,
                customLongEntriesSorted = customLongEntries,
                customLongEntriesMatcher = customLongEntriesMatcher,
                contextTermsMatcher = contextTermsMatcher,
                customContextTermsMatcher = customContextTermsMatcher,
                size = allEntries.size,
                builtInEntryCount = builtInEntries.size,
                customEntryCount = customEntries.size
            )
        }

        private data class CustomCsvColumnMap(
            val hasHeader: Boolean,
            val songCol: Int,
            val singerCol: Int,
            val ipCol: Int,
            val langCol: Int,
            val keywordCol: Int,
            val cvCol: Int,
            val detectedLabels: List<String>
        )

        private fun detectCustomCsvColumns(firstRow: List<String>): CustomCsvColumnMap {
            val normalizedHeaders = firstRow.map { it.trim().lowercase(Locale.ROOT) }
            val songNames = setOf("曲名", "歌名", "歌曲名", "歌曲", "song", "songname", "song_name", "title", "name")
            val singerNames = setOf("演唱者", "歌手", "艺人", "原唱", "singer", "artist", "vocal")
            val ipNames = setOf("所属分支", "所属企划", "企划", "所属ip", "ip", "分类", "所属分类", "作品", "出处", "project", "branch", "category", "series")
            val langNames = setOf("语种", "语言", "lang", "language")
            val keywordNames = setOf("分支标签", "关键词", "上下文", "上下文关键词", "标签", "别名", "keywords", "keyword", "tags", "context", "alias", "aliases")
            val cvNames = setOf("cv", "声优", "聲優", "配音")

            var songCol = -1
            var singerCol = -1
            var ipCol = -1
            var langCol = -1
            var keywordCol = -1
            var cvCol = -1
            val detected = mutableListOf<String>()

            normalizedHeaders.forEachIndexed { idx, h ->
                when {
                    songCol < 0 && h in songNames -> { songCol = idx; detected.add("曲名") }
                    singerCol < 0 && h in singerNames -> { singerCol = idx; detected.add("演唱者") }
                    ipCol < 0 && h in ipNames -> { ipCol = idx; detected.add("所属企划") }
                    langCol < 0 && h in langNames -> { langCol = idx; detected.add("语种") }
                    keywordCol < 0 && h in keywordNames -> { keywordCol = idx; detected.add("关键词") }
                    cvCol < 0 && h in cvNames -> { cvCol = idx; detected.add("CV") }
                }
            }

            val hasHeader = detected.isNotEmpty()
            return if (hasHeader) {
                CustomCsvColumnMap(
                    hasHeader = true,
                    songCol = if (songCol >= 0) songCol else 0,
                    singerCol = singerCol,
                    ipCol = ipCol,
                    langCol = langCol,
                    keywordCol = keywordCol,
                    cvCol = cvCol,
                    detectedLabels = detected
                )
            } else {
                // 无表头 CSV：兼容默认位置列 [0]=曲名, [1]=演唱者, [2]=所属企划, [3]=语种, [4]=关键词
                CustomCsvColumnMap(
                    hasHeader = false,
                    songCol = 0,
                    singerCol = 1,
                    ipCol = 2,
                    langCol = 3,
                    keywordCol = 4,
                    cvCol = -1,
                    detectedLabels = listOf("曲名(第1列)", "演唱者(第2列)", "所属企划(第3列)")
                )
            }
        }

        private fun parseCustomCsvEntries(
            csvContent: String,
            builtInCvMap: Map<String, String>
        ): Pair<List<IdolmasterSongEntry>, List<String>> {
            val rawLines = csvContent.lineSequence()
                .mapIndexed { idx, line -> if (idx == 0) line.removePrefix("\uFEFF") else line }
                .filter { it.isNotBlank() }
                .toList()
            if (rawLines.isEmpty()) return emptyList<IdolmasterSongEntry>() to emptyList()

            val firstCols = parseCsvLine(rawLines.first())
            val colMap = detectCustomCsvColumns(firstCols)
            val startIndex = if (colMap.hasHeader) 1 else 0
            val entries = ArrayList<IdolmasterSongEntry>((rawLines.size - startIndex).coerceAtLeast(0))

            for (i in startIndex until rawLines.size) {
                val cols = parseCsvLine(rawLines[i])
                val songName = cols.getOrNull(colMap.songCol)?.trim().orEmpty()
                if (songName.isEmpty()) continue
                val normSongKey = normalizeKey(songName)
                if (normSongKey.isEmpty()) continue

                val rawSinger = if (colMap.singerCol >= 0) cols.getOrNull(colMap.singerCol)?.trim().orEmpty() else ""
                val rawCv = if (colMap.cvCol >= 0) cols.getOrNull(colMap.cvCol)?.trim().orEmpty() else ""
                val combinedSinger = when {
                    rawSinger.isNotEmpty() && rawCv.isNotEmpty() && !rawSinger.contains("CV", ignoreCase = true) ->
                        "$rawSinger(CV:$rawCv)"
                    else -> rawSinger
                }
                val formattedArtist = formatSingerWithCv(combinedSinger, builtInCvMap)

                val ipRaw = if (colMap.ipCol >= 0) cols.getOrNull(colMap.ipCol)?.trim().orEmpty() else ""
                val ipPaths = parseCustomIpPaths(ipRaw)
                val branches = ipPaths.mapNotNull { it.lastOrNull() }.distinct()

                val langRaw = if (colMap.langCol >= 0) cols.getOrNull(colMap.langCol)?.trim().orEmpty() else ""
                val resolvedLang = SongLanguage.normalizeLabel(langRaw)

                val keywordRaw = if (colMap.keywordCol >= 0) cols.getOrNull(colMap.keywordCol)?.trim().orEmpty() else ""
                val contextTerms = buildCustomEntryContextTerms(
                    rawSinger = combinedSinger,
                    ipPaths = ipPaths,
                    keywordRaw = keywordRaw
                )

                entries.add(
                    IdolmasterSongEntry(
                        songName = songName,
                        normalizedKey = normSongKey,
                        rawSinger = combinedSinger,
                        formattedArtist = formattedArtist,
                        branches = branches,
                        ipPaths = ipPaths,
                        language = resolvedLang,
                        isCustom = true,
                        entryContextTerms = contextTerms
                    )
                )
            }
            return entries to colMap.detectedLabels
        }

        private fun parseCustomIpPaths(ipRaw: String): List<List<String>> {
            if (ipRaw.isBlank()) return emptyList()
            val result = linkedSetOf<List<String>>()
            for (group in ipRaw.split(customIpSplitRegex)) {
                val trimmedGroup = group.trim()
                if (trimmedGroup.isEmpty()) continue
                val tiers = trimmedGroup.split(customIpTierSplitRegex)
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                if (tiers.isEmpty()) continue
                if (tiers.size == 1) {
                    val canonical = IpClassifier.resolveCanonicalPath(tiers.first())
                    result.add(if (canonical.isNotEmpty()) canonical else tiers)
                } else {
                    result.add(tiers)
                }
            }
            return result.toList()
        }

        private fun buildCustomEntryContextTerms(
            rawSinger: String,
            ipPaths: List<List<String>>,
            keywordRaw: String
        ): Set<String> {
            val terms = LinkedHashSet<String>()
            fun addToken(raw: String) {
                val cleaned = stripParenNote(raw).trim()
                val norm = normalizeKey(cleaned)
                if (norm.length >= 2) terms.add(norm)
                val rawNorm = normalizeKey(raw)
                if (rawNorm.length >= 2) terms.add(rawNorm)
            }
            for (path in ipPaths) {
                path.forEach { addToken(it) }
            }
            if (keywordRaw.isNotBlank()) {
                keywordRaw
                    .replace("[", " ")
                    .replace("]", " ")
                    .split(customKeywordSplitRegex)
                    .filter { it.isNotBlank() }
                    .forEach { addToken(it) }
            }
            if (rawSinger.isNotBlank()) {
                rawSinger.split('/', '／', '、', ',', '，')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .forEach { token ->
                        val stripped = leadingRoleNoteRegex.matchEntire(token)?.groupValues?.get(1)?.trim() ?: token
                        addToken(stripped)
                    }
            }
            return terms
        }

        /**
         * 针对命中标准曲名但属于翻唱/Remix 的条目，在无 AI 或 AI 未能给出结果时尽量抽出翻唱者
         */
        fun extractCoverArtist(
            partTitle: String,
            videoTitle: String,
            knownSongName: String
        ): String? {
            val normalizedKnown = normalizeKey(knownSongName)
            val candidates = listOf(partTitle, videoTitle)
                .filter { it.isNotBlank() }
                .flatMap { raw ->
                    val stripped = ArtistExtractor.cleanNoise(raw.replace(bracketTagRegex, " "))
                    listOf(stripped, raw)
                }
                .filter { it.isNotBlank() }
                .distinct()

            for (raw in candidates) {
                val extracted = ArtistExtractor.extract(raw)
                val extArtist = extracted.artist?.trim()
                val extSong = extracted.songName.trim()
                if (!extArtist.isNullOrBlank()) {
                    val normArtist = normalizeKey(extArtist)
                    val normSong = normalizeKey(extSong)
                    return when {
                        (normArtist == normalizedKnown || normArtist.contains(normalizedKnown)) &&
                            normSong.isNotEmpty() && normSong != normalizedKnown -> extSong
                        normArtist != normalizedKnown && !normArtist.contains(normalizedKnown) -> extArtist
                        else -> null
                    }
                }
            }
            return null
        }

        fun isCoverOrRemix(text: String): Boolean = coverOrRemixRegex.containsMatchIn(text)

        private data class CvTableData(
            val cvMap: Map<String, String>,
            val contextTerms: Set<String>
        )

        private fun parseCvTable(stream: InputStream): CvTableData {
            val cvMap = HashMap<String, String>(512)
            val contextTerms = HashSet<String>(512)

            BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).useLines { lines ->
                lines.forEachIndexed { lineIndex, rawLine ->
                    val line = if (lineIndex == 0) rawLine.removePrefix("\uFEFF") else rawLine
                    if (lineIndex == 0 || line.isBlank()) return@forEachIndexed

                    val cols = parseCsvLine(line)
                    val idolRaw = cols.getOrNull(0)?.trim().orEmpty()
                    val cvRaw = cols.getOrNull(1)?.trim().orEmpty()
                    if (idolRaw.isEmpty()) return@forEachIndexed

                    val idolKeys = expandIdolAliases(idolRaw)
                    for (alias in idolKeys) {
                        val normIdol = normalizeKey(alias)
                        if (normIdol.length >= 3) {
                            contextTerms.add(normIdol)
                        }
                        if (cvRaw.isNotEmpty() && normIdol.isNotEmpty()) {
                            cvMap[normIdol] = cvRaw
                        }
                    }

                    if (cvRaw.isNotEmpty()) {
                        val normCv = normalizeKey(cvRaw)
                        if (normCv.length >= 3) {
                            contextTerms.add(normCv)
                        }
                    }
                }
            }

            return CvTableData(cvMap = cvMap, contextTerms = contextTerms)
        }

        private fun expandIdolAliases(idolRaw: String): List<String> {
            val result = mutableListOf(idolRaw)
            if (idolRaw.contains('／') || idolRaw.contains('/')) {
                val parts = idolRaw.split('／', '/').map { it.trim() }.filter { it.isNotEmpty() }
                if (parts.size == 2) {
                    result.add(parts[0])
                    // 处理如 "双海亜美／真美" -> 展开为 "双海亜美" 与 "双海真美"
                    if (parts[0].length == 4 && parts[1].length == 2) {
                        result.add(parts[0].substring(0, 2) + parts[1])
                    } else {
                        result.add(parts[1])
                    }
                } else {
                    result.addAll(parts)
                }
            }
            return result
        }

        private fun parseSongsTable(
            stream: InputStream,
            cvMap: Map<String, String>
        ): List<IdolmasterSongEntry> {
            val branchPathPool = HashMap<String, List<String>>(16)
            val entries = ArrayList<IdolmasterSongEntry>(2200)
            BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).useLines { lines ->
                lines.forEachIndexed { lineIndex, rawLine ->
                    val line = if (lineIndex == 0) rawLine.removePrefix("\uFEFF") else rawLine
                    if (lineIndex == 0 || line.isBlank()) return@forEachIndexed

                    val cols = parseCsvLine(line)
                    val songName = cols.getOrNull(0)?.trim().orEmpty()
                    if (songName.isEmpty()) return@forEachIndexed

                    val rawSinger = cols.getOrNull(1)?.trim().orEmpty()
                    val branchRaw = cols.getOrNull(2)?.trim().orEmpty()
                    val branches = branchRaw.split('/')
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }

                    val ipPaths = buildIpPaths(branches, branchPathPool)
                    val formattedArtist = formatSingerWithCv(rawSinger, cvMap)
                    val language = if (branches.any { it.equals("偶像大师.KR", ignoreCase = true) }) {
                        SongLanguage.KOREAN.label
                    } else {
                        SongLanguage.JAPANESE.label
                    }

                    entries.add(
                        IdolmasterSongEntry(
                            songName = songName,
                            normalizedKey = normalizeKey(songName),
                            rawSinger = rawSinger,
                            formattedArtist = formattedArtist,
                            branches = branches,
                            ipPaths = ipPaths,
                            language = language
                        )
                    )
                }
            }
            return entries
        }

        private fun buildIpPaths(
            branches: List<String>,
            branchPathPool: HashMap<String, List<String>>
        ): List<List<String>> {
            if (branches.isEmpty()) return rootOnlyPath
            val subBranches = branches.filter { it != ROOT_CATEGORY }
            if (subBranches.isEmpty()) return rootOnlyPath
            return subBranches.map { branch ->
                branchPathPool.getOrPut(branch) { listOf(ROOT_CATEGORY, branch) }
            }.distinct()
        }

        internal fun formatSingerWithCv(
            rawSinger: String,
            cvMap: Map<String, String>
        ): String? {
            if (rawSinger.isBlank()) return null
            val tokens = rawSinger.split('/')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (tokens.isEmpty()) return null

            val formatted = tokens.mapNotNull { token ->
                val outerOnly = outerParensOnlyRegex.matchEntire(token)
                if (outerOnly != null) {
                    outerOnly.groupValues[1].trim().ifEmpty { null }
                } else {
                    val strippedPrefix = leadingRoleNoteRegex.matchEntire(token)?.groupValues?.get(1)?.trim()
                        ?: token
                    val baseName = stripParenNote(strippedPrefix)
                    val cv = cvMap[normalizeKey(baseName)]
                    if (cv != null) {
                        "$baseName(CV:$cv)"
                    } else {
                        strippedPrefix.ifEmpty { null }
                    }
                }
            }.distinct()

            return if (formatted.isEmpty()) null else formatted.joinToString("、")
        }

        private fun stripParenNote(text: String): String {
            return text.replace(parenNoteRegex, "").trim()
        }

        private fun decodeLeetspeak(text: String): String {
            return letterAdjacentLeetRegex.replace(text) { m ->
                when (m.value) {
                    "0" -> "o"
                    "1" -> "i"
                    "4" -> "a"
                    "5" -> "s"
                    else -> m.value
                }
            }
        }

        private fun buildCandidateStrings(rawTitle: String): List<TitleCandidate> {
            val map = LinkedHashMap<String, TitleCandidate>()

            fun register(s: String, isSingleWordSlice: Boolean, preNormalized: String? = null) {
                val t = s.trim()
                if (t.isEmpty()) return
                val prev = map[t]
                if (prev == null) {
                    map[t] = TitleCandidate(t, preNormalized ?: normalizeKey(t), isSingleWordSlice)
                } else if (prev.isSingleWordSlice && !isSingleWordSlice) {
                    map[t] = prev.copy(isSingleWordSlice = false)
                }
            }

            fun addWithVariantStripped(s: String, isSingleWordSlice: Boolean = false, preNormalized: String? = null) {
                val t = s.trim()
                if (t.isEmpty()) return
                register(t, isSingleWordSlice, preNormalized)
                val noVersion = t.replace(trailingVersionParenRegex, "").trim()
                if (noVersion.isNotEmpty() && noVersion != t) register(noVersion, isSingleWordSlice)
                val noTrailingParen = t.replace(trailingAnyParenRegex, "").trim()
                if (noTrailingParen.isNotEmpty() && noTrailingParen != t && noTrailingParen != noVersion) {
                    register(noTrailingParen, isSingleWordSlice)
                }
            }

            // 1. 书名号/引号中的曲名通常最准确
            quoteExtractRegex.findAll(rawTitle).forEach { m ->
                addWithVariantStripped(ArtistExtractor.cleanNoise(m.groupValues[1]))
            }

            // 2. 先保留原始括弧再剥离 B 站常见 【...】/[...] 装饰前缀，兼顾 ID:[OL] 等特殊曲名与【翻唱】前缀标题
            val noBracketTags = rawTitle.replace(bracketTagRegex, " ").trim()
            val variantsToInspect = if (noBracketTags.isNotEmpty() && noBracketTags != rawTitle) {
                listOf(rawTitle, noBracketTags)
            } else if (rawTitle.isNotBlank()) {
                listOf(rawTitle)
            } else {
                emptyList()
            }
            val pendingWsLists = mutableListOf<List<String>>()

            for (variant in variantsToInspect) {
                val cleaned = ArtistExtractor.cleanNoise(variant)
                addWithVariantStripped(cleaned)

                val extracted = ArtistExtractor.extract(variant)
                addWithVariantStripped(extracted.songName)
                extracted.artist?.let { addWithVariantStripped(it) }

                // 兼容 "歌名 / 歌手"、"歌手 - 歌名" 与 "曲名_伴奏" 的各分段
                cleaned.split(candidateDelimRegex).forEach { part ->
                    addWithVariantStripped(part)
                }

                val wsTokens = cleaned.split(whitespaceSplitRegex).filter { it.isNotBlank() }
                if (wsTokens.size in 2..6) {
                    pendingWsLists.add(wsTokens)
                }
            }

            // 3. 对完整及分隔符切分后的主候选先尝试混淆数字还原（如 T1meless -> Timeless），避免被单字切片截胡
            for (candidate in map.values.toList()) {
                val decoded = decodeLeetspeak(candidate.text)
                if (decoded != candidate.text) {
                    addWithVariantStripped(decoded, candidate.isSingleWordSlice)
                }
            }

            // 4. 兼容空格分隔的 "歌名 歌手" / "角色 歌名" / "歌名 ML8th DAY1"，优先长切片再尝试单词切片
            for (wsTokens in pendingWsLists) {
                for (len in (wsTokens.size - 1) downTo 1) {
                    val isSingle = (len == 1)
                    val slicePairs = listOf(
                        wsTokens.subList(0, len).joinToString(" ") to wsTokens[len],
                        wsTokens.subList(wsTokens.size - len, wsTokens.size).joinToString(" ") to wsTokens[wsTokens.size - len - 1]
                    )
                    for ((slice, adjacentSibling) in slicePairs) {
                        val decodedSlice = decodeLeetspeak(slice)
                        val sibNorm = normalizeKey(adjacentSibling)
                        val siblingIsOpaqueAscii = isAsciiAlphaNum(sibNorm) &&
                            sibNorm !in metadataNoiseTokens &&
                            !ordinalOrStageRegex.matches(sibNorm)
                        val candidateSlices = if (decodedSlice != slice) listOf(slice, decodedSlice) else listOf(slice)
                        for (candidateSlice in candidateSlices) {
                            val norm = normalizeKey(candidateSlice)
                            val minLen = if (isAsciiAlphaNum(norm)) 3 else 2
                            if (norm.length < minLen) continue
                            // 避免把英文复合词组（如 "Hungry Babmi"、"Shooting Star"）拆成孤立的 ASCII 单词误命中其它短曲
                            if (isSingle && isAsciiAlphaNum(norm) && siblingIsOpaqueAscii) continue
                            addWithVariantStripped(candidateSlice, isSingleWordSlice = isSingle, preNormalized = norm)
                        }
                    }
                }
            }

            return map.values.toList()
        }

        private fun matchesBranchHint(branch: String, fullContent: String): Boolean {
            val regex = branchHintsMap[branch] ?: return fullContent.contains(branch, ignoreCase = true)
            return regex.containsMatchIn(fullContent)
        }

        private fun isAsciiAlphaNum(key: String): Boolean {
            return key.isNotEmpty() && key.all { it in 'a'..'z' || it in '0'..'9' }
        }

        internal fun normalizeKey(text: String): String {
            if (text.isBlank()) return ""
            val nfkc = Normalizer.normalize(text, Normalizer.Form.NFKC)
            return nfkc
                .lowercase(Locale.ROOT)
                .replace(nonWordNormalizeRegex, "")
        }

        internal fun parseCsvLine(line: String): List<String> {
            val fields = ArrayList<String>(6)
            val sb = StringBuilder()
            var inQuotes = false
            var i = 0
            while (i < line.length) {
                val c = line[i]
                if (inQuotes) {
                    if (c == '"') {
                        if (i + 1 < line.length && line[i + 1] == '"') {
                            sb.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        sb.append(c)
                    }
                } else {
                    when (c) {
                        '"' -> inQuotes = true
                        ',' -> {
                            fields.add(sb.toString())
                            sb.setLength(0)
                        }
                        else -> sb.append(c)
                    }
                }
                i++
            }
            fields.add(sb.toString())
            return fields
        }
    }
}
