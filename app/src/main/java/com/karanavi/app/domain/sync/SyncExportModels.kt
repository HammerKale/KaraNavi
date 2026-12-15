package com.karanavi.app.domain.sync

import com.karanavi.app.data.api.model.FavMediaItem
import com.karanavi.app.data.api.model.VideoPageItem
import kotlinx.serialization.Serializable

@Serializable
data class SyncAiConfig(
    val apiKey: String = "",
    val baseUrl: String = "https://api.deepseek.com",
    val model: String = "deepseek-chat"
)

@Serializable
data class FetchedVideoData(
    val media: FavMediaItem,
    val pages: List<VideoPageItem> = emptyList(),
    val tags: List<String> = emptyList()
)

@Serializable
data class ExportVideoRecord(
    val bvid: String,
    val aid: Long,
    val title: String,
    val description: String = "",
    val coverUrl: String = "",
    val upperName: String = "",
    val upperMid: Long = 0L,
    val totalDuration: Int = 0,
    val pageCount: Int = 1,
    val favTime: Long = 0L,
    val mediaId: Long = 0L
)

@Serializable
data class ExportSongRecord(
    val bvid: String,
    val pageNum: Int,
    val cid: Long,
    val partTitle: String,
    val duration: Int = 0,
    val cleanSongName: String,
    val cleanArtist: String? = null,
    val language: String? = null,
    val duplicateGroupId: Int? = null,
    val hasVocalVariants: Boolean = false,
    val offVocalPageNum: Int? = null,
    val onVocalPageNum: Int? = null,
    val ipPaths: List<List<String>> = emptyList()
)

@Serializable
data class ExportStats(
    val totalVideos: Int = 0,
    val totalSongs: Int = 0,
    val catalogDirectHits: Int = 0,
    val catalogCoverHits: Int = 0,
    val aiCalledCount: Int = 0,
    val aiCacheHitCount: Int = 0,
    val aiSuccessCount: Int = 0,
    val localFallbackCount: Int = 0
)

@Serializable
data class LibraryExportBundle(
    val version: Int = 1,
    val mediaId: Long = 0L,
    val folderTitle: String = "",
    val creatorName: String = "",
    val creatorMid: Long = 0L,
    val folderMediaCount: Int = 0,
    val exportedAtIso: String = "",
    val stats: ExportStats = ExportStats(),
    val videos: List<ExportVideoRecord> = emptyList(),
    val songs: List<ExportSongRecord> = emptyList()
)

@Serializable
data class CatalogTraceInfo(
    val matched: Boolean,
    val matchType: String = "",
    val matchedCandidate: String = "",
    val hasImasContext: Boolean = false,
    val isCover: Boolean = false,
    val songName: String? = null,
    val originalArtist: String? = null,
    val catalogIpPaths: List<List<String>> = emptyList(),
    val catalogLanguage: String? = null,
    val disambiguationDetail: String? = null
)

@Serializable
data class AiTraceInfo(
    val status: String,
    val rawTitleSent: String? = null,
    val aiSong: String? = null,
    val aiArtist: String? = null,
    val aiIp: String? = null,
    val aiLang: String? = null
)

@Serializable
data class SongProcessTrace(
    val index: Int,
    val bvid: String,
    val pageNum: Int,
    val videoTitle: String,
    val partTitle: String,
    val tags: List<String>,
    val hasVocalVariants: Boolean,
    val offVocalPageNum: Int?,
    val onVocalPageNum: Int?,
    val catalog: CatalogTraceInfo,
    val ai: AiTraceInfo,
    val ipRuleMatches: List<List<String>>,
    val finalSongName: String,
    val finalArtist: String?,
    val finalLanguage: String,
    val finalIpPaths: List<List<String>>,
    val finalDuplicateGroupId: Int? = null
)
