package com.karanavi.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class CustomCatalogInfo(
    val id: String,
    val displayName: String,
    val songCount: Int,
    val importedAtMillis: Long
)

data class CustomCatalogCsvPayload(
    val id: String,
    val displayName: String,
    val csvContent: String
)

data class CustomCatalogParseSummary(
    val songCount: Int,
    val sampleSongNames: List<String> = emptyList(),
    val detectedColumns: List<String> = emptyList()
)

object CustomCatalogTemplate {
    const val DEFAULT_TEMPLATE_FILENAME = "karanavi_custom_catalog_template.csv"

    val SAMPLE_CSV_CONTENT: String = """
        曲名,演唱者,所属企划,语种,关键词
        Snow halation,μ's,LoveLive!,日语,ラブライブ/缪斯/LL
        God knows...,涼宮ハルヒ(CV:平野綾),凉宫春日的忧郁,日语,凉宫春日/ハルヒ
        晴天,周杰伦,,国语,
        青花瓷,周杰伦,,国语,
        残酷な天使のテーゼ,高橋洋子,新世纪福音战士 EVA,日语,EVA/エヴァ
    """.trimIndent() + "\n"
}
