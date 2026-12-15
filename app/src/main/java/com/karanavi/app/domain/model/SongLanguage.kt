package com.karanavi.app.domain.model

enum class SongLanguage(val label: String) {
    MANDARIN("国语"),
    CANTONESE("粤语"),
    JAPANESE("日语"),
    KOREAN("韩语"),
    ENGLISH("英语"),
    OTHER("其他");

    companion object {
        val displayOrder: List<SongLanguage> = entries

        fun fromLabel(label: String?): SongLanguage {
            return entries.firstOrNull { it.label == label } ?: OTHER
        }

        private val aliasMap: Map<String, String> = mapOf(
            "国语" to MANDARIN.label,
            "普通话" to MANDARIN.label,
            "华语" to MANDARIN.label,
            "中文" to MANDARIN.label,
            "mandarin" to MANDARIN.label,
            "chinese" to MANDARIN.label,
            "粤语" to CANTONESE.label,
            "广东话" to CANTONESE.label,
            "cantonese" to CANTONESE.label,
            "日语" to JAPANESE.label,
            "日文" to JAPANESE.label,
            "japanese" to JAPANESE.label,
            "jp" to JAPANESE.label,
            "韩语" to KOREAN.label,
            "韩文" to KOREAN.label,
            "korean" to KOREAN.label,
            "kr" to KOREAN.label,
            "英语" to ENGLISH.label,
            "英文" to ENGLISH.label,
            "english" to ENGLISH.label,
            "en" to ENGLISH.label,
            "其他" to OTHER.label,
            "other" to OTHER.label
        )

        fun normalizeLabel(raw: String?): String? {
            val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
                ?: return null
            entries.firstOrNull { it.label == trimmed }?.let { return it.label }
            return aliasMap[trimmed.lowercase()]
        }
    }
}
