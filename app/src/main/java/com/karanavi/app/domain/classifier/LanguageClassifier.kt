package com.karanavi.app.domain.classifier

import com.karanavi.app.domain.model.SongLanguage

object LanguageClassifier {
    private val japaneseKanaRegex = Regex("[\\u3040-\\u309F\\u30A0-\\u30FF]")
    private val koreanHangulRegex = Regex("[\\uAC00-\\uD7AF]")
    private val hanziRegex = Regex("[\\u4E00-\\u9FFF]")
    private val latinLetterRegex = Regex("[A-Za-z]")
    private val bracketNoiseRegex = Regex("[【\\[][^】\\]]*[】\\]]")

    // 明确的翻唱/改词语种覆盖（例如日文歌的中文填词翻唱应判为国语，粤语翻唱应判为粤语）
    private val explicitMandarinCoverRegex = Regex("(?i)(中文翻唱|中文填词|中文版|国语版|国语翻唱|汉语版|汉语翻唱)")
    private val explicitCantoneseCoverRegex = Regex("(?i)(粤语翻唱|粤语填词|粤语版|广东话版)")

    // 日语卡拉OK / ACG 强信号（用于修正《打上花火》《千本樱》《红莲华》《IDOL》《KICK BACK》等无假名日文歌）
    private val japaneseStrongSignalRegex = Regex(
        "(?i)(日罗|罗马音|中日双语|中日字幕|日中双语|ニコカラ|ビリカラ|nikokara|birikara|カラオケ|j-?pop|アニソン|日语歌|日文歌|日漫|新番|番剧|角色歌|声优|聲優|\\bcv[:：.]|歌ってみた)"
    )

    private val chineseOriginTagRegex = Regex("(?i)(华语|国语|粤语|国漫|古风|中国风|中文v家|中v|洛天依|vsinger|华语流行)")
    private val japaneseOriginTagRegex = Regex("(?i)(日语|日文|日本|日系|vocaloid|ボカロ|动漫音乐|动画音乐|二次元音乐|日音|j-?pop|anisong|アニソン)")
    private val cantoneseKeywordRegex = Regex("(?i)(粤语|广东话|cantonese)")
    private val japaneseKeywordRegex = Regex("(?i)(日语|日文|japanese)")
    private val koreanKeywordRegex = Regex("(?i)(韩语|韩文|korean)")
    private val englishKeywordRegex = Regex("(?i)(english|英文|英语)")
    private val tagHints: List<Pair<String, String>> = listOf(
        "粤语" to SongLanguage.CANTONESE.label,
        "广东话" to SongLanguage.CANTONESE.label,
        "国语" to SongLanguage.MANDARIN.label,
        "华语" to SongLanguage.MANDARIN.label,
        "日语" to SongLanguage.JAPANESE.label,
        "日文" to SongLanguage.JAPANESE.label,
        "韩语" to SongLanguage.KOREAN.label,
        "韩文" to SongLanguage.KOREAN.label,
        "英语" to SongLanguage.ENGLISH.label,
        "英文" to SongLanguage.ENGLISH.label
    )

    fun classify(
        partTitle: String,
        videoTitle: String,
        tags: List<String>,
        defaultLanguage: String = SongLanguage.MANDARIN.label,
        matchedIpPaths: List<List<String>> = emptyList(),
        cleanArtist: String? = null
    ): String {
        val combinedText = "$partTitle $videoTitle ${tags.joinToString(" ")}"

        // 0. 明确标明中文填词/粤语翻唱时，优先按实际演唱语种判定
        if (explicitCantoneseCoverRegex.containsMatchIn(combinedText)) {
            return SongLanguage.CANTONESE.label
        }
        if (explicitMandarinCoverRegex.containsMatchIn(combinedText)) {
            return SongLanguage.MANDARIN.label
        }

        // 1. 优先根据明确语种标签判断
        if (tags.isNotEmpty()) {
            for ((hint, lang) in tagHints) {
                if (tags.any { it.contains(hint, ignoreCase = true) }) {
                    return lang
                }
            }
        }

        // 2. 检查日文假名或韩文字符
        if (japaneseKanaRegex.containsMatchIn(combinedText)) {
            return SongLanguage.JAPANESE.label
        }
        if (koreanHangulRegex.containsMatchIn(combinedText)) {
            return SongLanguage.KOREAN.label
        }

        // 3. 检查标题语种关键词
        if (cantoneseKeywordRegex.containsMatchIn(combinedText)) {
            return SongLanguage.CANTONESE.label
        }
        if (japaneseKeywordRegex.containsMatchIn(combinedText)) {
            return SongLanguage.JAPANESE.label
        }
        if (koreanKeywordRegex.containsMatchIn(combinedText)) {
            return SongLanguage.KOREAN.label
        }
        if (englishKeywordRegex.containsMatchIn(combinedText)) {
            return SongLanguage.ENGLISH.label
        }

        // 3.2 日系强信号判定（解决纯汉字日文歌与纯英文名日文歌误判为国语/英语的问题）
        val hasChineseOriginSignal = chineseOriginTagRegex.containsMatchIn(combinedText) ||
            ArtistExtractor.isKnownChineseArtist(cleanArtist) ||
            IpClassifier.isNonJapaneseIpPaths(matchedIpPaths)

        if (!hasChineseOriginSignal) {
            val hasJapaneseSignal = japaneseStrongSignalRegex.containsMatchIn(combinedText) ||
                ArtistExtractor.isKnownJapaneseArtist(cleanArtist) ||
                IpClassifier.isJapaneseIpPaths(matchedIpPaths) ||
                tags.any { japaneseOriginTagRegex.containsMatchIn(it) }
            if (hasJapaneseSignal) {
                return SongLanguage.JAPANESE.label
            }
        }

        // 3.5 若标题本身只含拉丁字母、不含汉字与日韩文字，且调用方未给出默认语种，则判为英语
        if (defaultLanguage == SongLanguage.MANDARIN.label) {
            val primaryForScriptCheck = (partTitle.ifBlank { videoTitle })
                .replace(bracketNoiseRegex, " ")
                .trim()
            if (primaryForScriptCheck.isNotEmpty() &&
                latinLetterRegex.containsMatchIn(primaryForScriptCheck) &&
                !hanziRegex.containsMatchIn(primaryForScriptCheck)
            ) {
                return SongLanguage.ENGLISH.label
            }
        }

        // 4. 默认语种（未传入时默认为国语/华语）
        return defaultLanguage
    }
}
