package com.karanavi.app.domain.classifier

import com.karanavi.app.domain.model.VideoPageInfo

data class ParsedSongResult(
    val partTitle: String,
    val defaultPageNum: Int,
    val cid: Long = 0L,
    val hasVocalVariants: Boolean,
    val offVocalPageNum: Int?,
    val onVocalPageNum: Int?
)

object VocalSplitDetector {
    private const val MAX_VOCAL_VARIANT_PAGES = 6

    // 兼容下划线/横杠/点号/斜杠/无空格及常见拼写变体（如 off_vocal / off-vocal / off_voval / on_voval / no_vocal / _inst / オフボ）
    private val offVocalRegex = Regex(
        "(?i)(?:(?:off|no|without)[\\s_\\-./·]*(?:vocal|voval|voacl|vocla|vocl|vcal|voc)(?![a-z])|" +
            "(?:ニコカラ|ビリカラ|カラオケ)[\\s_\\-./·]*off(?![a-z])|" +
            "オフボ(?:ーカル)?|ボーカルなし|歌なし|声なし|カラオケ版|" +
            "纯伴奏|伴奏带|消音伴奏|原唱消音|人声消除|消除人声|消人声|去原唱|无原唱|无主唱|无导唱|伴奏|消音|无人声|去人声|无vocal|纯音乐|卡拉ok版|" +
            "(?<![a-z0-9])inst(?:rumental)?(?![a-z0-9])|" +
            "(?:^|[\\s_\\-/／【\\[(（])off(?:$|[\\s_\\-/／】\\])）]))"
    )
    private val strongOnVocalRegex = Regex(
        "(?i)(?:(?:on|with)[\\s_\\-./·]*(?:vocal|voval|voacl|vocla|vocl|vcal|voc)(?![a-z])|" +
            "(?:ニコカラ|ビリカラ|カラオケ)[\\s_\\-./·]*on(?![a-z])|" +
            "オンボ(?:ーカル)?|ボーカルあり|歌あり|" +
            "(?<![无去消没])原唱(?!消音)|带人声|带唱|有声|" +
            "(?:[【\\[(（]\\s*on\\s*[】\\])）])|" +
            "(?:(?<![kK])[\\s_/／]on(?:$|[\\s_\\-/／】\\])）])))"
    )
    private val softOnVocalRegex = Regex(
        "(?i)(?:(?<![无去消没])人声(?!消|去|移)|(?<![无去消没])主唱|(?<![无去消没])导唱|原版(?!伴奏|消音|纯音)|原曲(?!伴奏|消音|纯音))"
    )

    // 用于从多个候选分P中挑选最标准的原唱/伴奏版本
    private val keyShiftRegex = Regex(
        "(?i)(?:[+\\-＋－]\\s*\\d+\\s*(?:key|半音)?|[升降]\\s*\\d+\\s*(?:key|调|个?半?音)?|降调|升调|女声版|男声版|女\\s*key|男\\s*key|低\\s*key|高\\s*key)"
    )
    private val chorusOrGuideRegex = Regex(
        "(?i)(?:和声|合唱|コーラス|chorus|ガイド|guide|导唱|伴唱|backing)"
    )
    private val liveOrAltArrangementRegex = Regex(
        "(?i)(?:(?<![a-z])(?:live|concert|acoustic|piano|guitar|orchestra|remix|arrange|cover|short|tv|demo|preview|mv|pv)(?![a-z])|" +
            "现场|演唱会|钢琴|吉他|翻唱|试听|剪辑|tv\\s*size|short\\s*ver)"
    )

    // 用于提取分P的核心曲名词干，防止把多首不同歌曲的合集误合并
    private val leadingIndexRegex = Regex("(?i)^(?:p|part|ep)?\\s*\\d+\\s*[.、\\-_:：)）\\]]+\\s*")
    private val stemNoiseRegex = Regex(
        "(?i)(?:(?:off|on|no|with|without)[\\s_\\-./·]*(?:vocal|voval|voacl|vocla|vocl|vcal|voc)(?![a-z])|" +
            "オフボ(?:ーカル)?|オンボ(?:ーカル)?|ボーカルなし|ボーカルあり|歌なし|歌あり|声なし|" +
            "ニコカラ|ビリカラ|カラオケ版?|卡拉ok字幕|卡拉ok版?|ktv|karaoke|" +
            "纯伴奏|伴奏带|消音伴奏|原唱消音|人声消除|消除人声|消人声|去原唱|无原唱|无主唱|无导唱|伴奏|消音|无人声|去人声|无vocal|纯音乐|" +
            "原唱|带人声|人声|带唱|有声|主唱|导唱|原版|原曲|原调|和声|合唱|伴唱|コーラス|chorus|guide|backing|" +
            "(?<![a-z0-9])(?:inst(?:rumental)?|live|concert|acoustic|piano|guitar|orchestra|remix|arrange|cover|short|tv|demo|preview|full|ver(?:sion)?|size|edit|mv|pv|off|on)(?![a-z0-9])|" +
            "[+\\-＋－]\\s*\\d+\\s*(?:key|半音)?|[升降]\\s*\\d+\\s*(?:key|调|个?半?音)?|降调|升调|女声版|男声版|女\\s*key|男\\s*key|低\\s*key|高\\s*key|" +
            "中日字幕|日罗字幕|假名标注|罗马音|双语字幕|歌词字幕|字幕|歌词|现场|演唱会|钢琴|吉他|翻唱|试听|剪辑)"
    )
    private val nonWordCharsRegex = Regex("[\\s\\p{P}\\p{S}]+")
    private val bracketedSuffixRegex = Regex("[\\(（\\[【][^\\)）\\]】]+[\\)）\\]】]")

    private data class AnnotatedPage(
        val page: VideoPageInfo,
        val isExplicitOff: Boolean,
        val isExplicitOn: Boolean,
        val isStrongOn: Boolean,
        val stem: String
    )

    fun parsePages(
        videoTitle: String,
        pages: List<VideoPageInfo>
    ): List<ParsedSongResult> {
        if (pages.isEmpty()) {
            return listOf(
                ParsedSongResult(
                    partTitle = videoTitle,
                    defaultPageNum = 1,
                    cid = 0L,
                    hasVocalVariants = false,
                    offVocalPageNum = null,
                    onVocalPageNum = null
                )
            )
        }

        if (pages.size == 1) {
            val p = pages.first()
            return listOf(
                ParsedSongResult(
                    partTitle = p.part.ifBlank { videoTitle },
                    defaultPageNum = p.page,
                    cid = p.cid,
                    hasVocalVariants = false,
                    offVocalPageNum = null,
                    onVocalPageNum = null
                )
            )
        }

        // 仅当分P数较少 (<= 6) 时才执行伴奏/原唱配对检测，大合集直接跳过正则扫描
        if (pages.size <= MAX_VOCAL_VARIANT_PAGES) {
            val paired = tryPairVocalVariants(videoTitle, pages)
            if (paired != null) return listOf(paired)
        }

        // 否则为多首不同歌曲的大合集（或纯伴奏多调性合集），每个分P独立作为一首歌
        return pages.map { page ->
            ParsedSongResult(
                partTitle = page.part.ifBlank { videoTitle },
                defaultPageNum = page.page,
                cid = page.cid,
                hasVocalVariants = false,
                offVocalPageNum = null,
                onVocalPageNum = null
            )
        }
    }

    private fun tryPairVocalVariants(
        videoTitle: String,
        pages: List<VideoPageInfo>
    ): ParsedSongResult? {
        val annotated = pages.map { p ->
            val title = p.part
            val isOff = offVocalRegex.containsMatchIn(title)
            val isStrongOn = strongOnVocalRegex.containsMatchIn(title)
            val isSoftOn = !isOff && softOnVocalRegex.containsMatchIn(title)
            AnnotatedPage(
                page = p,
                isExplicitOff = isOff && !isStrongOn,
                isExplicitOn = isStrongOn || isSoftOn,
                isStrongOn = isStrongOn,
                stem = extractNormalizedStem(title)
            )
        }

        val explicitOffCandidates = annotated.filter { it.isExplicitOff }
        val explicitOnCandidates = annotated.filter { it.isExplicitOn }
        if (explicitOffCandidates.isEmpty() && explicitOnCandidates.isEmpty()) {
            return null
        }

        val videoTitleStem = extractNormalizedStem(videoTitle)
        val isTwoPageExplicitPair = pages.size == 2 &&
            explicitOffCandidates.size == 1 &&
            explicitOnCandidates.size == 1
        if (!isTwoPageExplicitPair && !looksLikeSingleSongVariants(annotated, videoTitleStem)) {
            return null
        }

        val bestOff = explicitOffCandidates.maxWithOrNull(offCandidateComparator())
        val bestOn = explicitOnCandidates
            .filter { it.page.page != bestOff?.page?.page }
            .maxWithOrNull(onCandidateComparator(referencePage = bestOff?.page, videoTitleStem = videoTitleStem))

        val resolvedOff: AnnotatedPage? = bestOff ?: if (bestOn != null && pages.size == 2) {
            annotated.firstOrNull { it.page.page != bestOn.page.page && !it.isExplicitOn }
        } else {
            null
        }

        val resolvedOn: AnnotatedPage? = bestOn ?: if (resolvedOff != null) {
            // 关键修复（如 BV1Zm4y137nu）：仅标出 instrumental/off vocal 而未给原唱打标时，
            // 在其余非伴奏分P中按干净曲名与变体惩罚打分，优先选出未带 (live)/(key) 等后缀的原唱分P。
            val nonOffCandidates = annotated.filter {
                it.page.page != resolvedOff.page.page && !it.isExplicitOff
            }
            nonOffCandidates.maxWithOrNull(
                onCandidateComparator(
                    referencePage = resolvedOff.page,
                    videoTitleStem = videoTitleStem
                )
            )
        } else {
            null
        }

        // 必须同时具备明确且不同的伴奏与原唱分P，避免把纯伴奏多调性视频误标出指向伴奏的「原唱」按钮
        if (resolvedOff == null || resolvedOn == null || resolvedOff.page.page == resolvedOn.page.page) {
            return null
        }

        val defaultPlayPage = resolvedOff.page.page
        return ParsedSongResult(
            partTitle = videoTitle,
            defaultPageNum = defaultPlayPage,
            cid = resolvedOff.page.cid,
            hasVocalVariants = true,
            offVocalPageNum = resolvedOff.page.page,
            onVocalPageNum = resolvedOn.page.page
        )
    }

    private fun looksLikeSingleSongVariants(
        annotated: List<AnnotatedPage>,
        videoTitleStem: String
    ): Boolean {
        val nonEmptyStems = annotated.map { it.stem }.filter { it.isNotEmpty() }
        if (nonEmptyStems.size <= 1) return true
        val anchor = nonEmptyStems.minByOrNull { it.length } ?: return true
        val matchesAnchor = nonEmptyStems.all { stem ->
            stem == anchor ||
                (anchor.length >= 2 && stem.contains(anchor)) ||
                (stem.length >= 2 && anchor.contains(stem))
        }
        if (matchesAnchor) return true
        // 兼容双语分P名（例如视频标题同时包含中日/罗马音曲名，分P分别使用不同语言）
        return videoTitleStem.isNotEmpty() && nonEmptyStems.all { stem ->
            stem.length >= 2 && videoTitleStem.contains(stem)
        }
    }

    private fun offCandidateComparator(): Comparator<AnnotatedPage> = Comparator { a, b ->
        val scoreCmp = scoreOffVocalCandidate(a).compareTo(scoreOffVocalCandidate(b))
        if (scoreCmp != 0) scoreCmp else b.page.page.compareTo(a.page.page)
    }

    private fun onCandidateComparator(
        referencePage: VideoPageInfo?,
        videoTitleStem: String
    ): Comparator<AnnotatedPage> = Comparator { a, b ->
        val scoreCmp = scoreOnVocalCandidate(a, referencePage, videoTitleStem)
            .compareTo(scoreOnVocalCandidate(b, referencePage, videoTitleStem))
        if (scoreCmp != 0) scoreCmp else b.page.page.compareTo(a.page.page)
    }

    private fun scoreOffVocalCandidate(candidate: AnnotatedPage): Int {
        val title = candidate.page.part
        var score = 0
        if (keyShiftRegex.containsMatchIn(title)) score -= 40
        if (chorusOrGuideRegex.containsMatchIn(title)) score -= 25
        if (liveOrAltArrangementRegex.containsMatchIn(title)) score -= 35
        return score
    }

    private fun scoreOnVocalCandidate(
        candidate: AnnotatedPage,
        referencePage: VideoPageInfo?,
        videoTitleStem: String
    ): Int {
        val title = candidate.page.part
        var score = 0
        if (candidate.isStrongOn) score += 25
        else if (candidate.isExplicitOn) score += 10
        if (keyShiftRegex.containsMatchIn(title)) score -= 40
        if (chorusOrGuideRegex.containsMatchIn(title)) score -= 25
        if (liveOrAltArrangementRegex.containsMatchIn(title)) score -= 35
        if (!bracketedSuffixRegex.containsMatchIn(title)) score += 15
        if (videoTitleStem.isNotEmpty() && candidate.stem.isNotEmpty() &&
            (videoTitleStem.contains(candidate.stem) || candidate.stem.contains(videoTitleStem))
        ) {
            score += 10
        }
        if (referencePage != null && referencePage.duration > 0 && candidate.page.duration > 0) {
            val diff = kotlin.math.abs(referencePage.duration - candidate.page.duration)
            if (diff <= 15) score += 15
            else if (diff <= 35) score += 5
        }
        return score
    }

    private fun extractNormalizedStem(rawTitle: String): String {
        var s = leadingIndexRegex.replace(rawTitle.trim(), "")
        s = stemNoiseRegex.replace(s, " ")
        s = nonWordCharsRegex.replace(s, "")
        return s.lowercase()
    }
}
