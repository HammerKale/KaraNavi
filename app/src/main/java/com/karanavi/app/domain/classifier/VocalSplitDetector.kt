package com.karanavi.app.domain.classifier

import com.karanavi.app.data.api.model.VideoPageItem

data class ParsedSongResult(
    val partTitle: String,
    val defaultPageNum: Int,
    val cid: Long = 0L,
    val hasVocalVariants: Boolean,
    val offVocalPageNum: Int?,
    val onVocalPageNum: Int?
)

object VocalSplitDetector {
    // 兼容下划线/横杠/点号/斜杠/无空格及常见拼写变体（如 off_vocal / off-vocal / off_voval / on_voval / no_vocal / _inst）
    private val offVocalRegex = Regex(
        "(?i)(?:(?:off|no|without)[\\s_\\-./·]*(?:vocal|voval|voacl|vocla|vocl|vcal|voc)(?![a-z])|" +
            "(?:ニコカラ|ビリカラ|カラオケ)[\\s_\\-./·]*off(?![a-z])|" +
            "纯伴奏|伴奏带|消音伴奏|伴奏|消音|无人声|去人声|无vocal|纯音乐|卡拉ok版|" +
            "(?<![a-z0-9])inst(?:rumental)?(?![a-z0-9])|" +
            "(?:^|[\\s_\\-/／【\\[(（])off(?:$|[\\s_\\-/／】\\])）]))"
    )
    private val onVocalRegex = Regex(
        "(?i)(?:(?:on|with)[\\s_\\-./·]*(?:vocal|voval|voacl|vocla|vocl|vcal|voc)(?![a-z])|" +
            "(?:ニコカラ|ビリカラ|カラオケ)[\\s_\\-./·]*on(?![a-z])|" +
            "原唱|带人声|(?<![无去消没])人声|带唱|有声|导唱|" +
            "(?:[【\\[(（]\\s*on\\s*[】\\])）])|" +
            "(?:(?<![kK])[\\s_/／]on(?:$|[\\s_\\-/／】\\])）])))"
    )

    fun parsePages(
        videoTitle: String,
        pages: List<VideoPageItem>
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

        // 仅当分P数较少 (<= 4) 时才执行伴奏/原唱配对检测，大合集直接跳过正则扫描
        if (pages.size <= 4) {
            var offPage: Int? = null
            var onPage: Int? = null

            for (p in pages) {
                val title = p.part
                val isOff = offVocalRegex.containsMatchIn(title)
                val isOn = onVocalRegex.containsMatchIn(title)
                if (isOff && !isOn) {
                    if (offPage == null) offPage = p.page
                } else if (isOn && !isOff) {
                    if (onPage == null) onPage = p.page
                } else if (isOff && isOn) {
                    // 极少数分P标题同时出现两类词时，按未占用的槽位顺序回填
                    if (offPage == null) offPage = p.page
                    else if (onPage == null) onPage = p.page
                }
                if (offPage != null && onPage != null) break
            }

            if (offPage != null || onPage != null) {
                val resolvedOffPage = offPage ?: if (onPage != null && pages.size == 2) {
                    pages.firstOrNull { it.page != onPage }?.page
                } else null
                val defaultPlayPage = resolvedOffPage ?: onPage ?: pages.first().page
                val resolvedOnPage = onPage ?: if (resolvedOffPage != null && pages.size == 2) {
                    pages.firstOrNull { it.page != resolvedOffPage }?.page
                } else null
                val defaultCid = pages.firstOrNull { it.page == defaultPlayPage }?.cid ?: 0L

                return listOf(
                    ParsedSongResult(
                        partTitle = videoTitle,
                        defaultPageNum = defaultPlayPage,
                        cid = defaultCid,
                        hasVocalVariants = true,
                        offVocalPageNum = resolvedOffPage ?: defaultPlayPage,
                        onVocalPageNum = resolvedOnPage
                    )
                )
            }
        }

        // 否则为多首不同歌曲的大合集，每个分P独立作为一首歌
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
}
