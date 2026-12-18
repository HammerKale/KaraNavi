package com.karanavi.app.domain.sync

import com.karanavi.app.domain.model.VideoPageInfo
import kotlinx.serialization.Serializable

@Serializable
data class RemoteUpperInfo(
    val mid: Long,
    val name: String = "",
    val face: String = ""
)

@Serializable
data class RemoteFolderInfo(
    val id: Long,
    val title: String = "",
    val mediaCount: Int = 0,
    val upper: RemoteUpperInfo? = null,
    val intro: String = "",
    val cover: String = ""
)

@Serializable
data class RemoteMediaItem(
    val id: Long,
    val type: Int = 2,
    val title: String = "",
    val cover: String = "",
    val intro: String = "",
    val page: Int = 1,
    val duration: Int = 0,
    val upper: RemoteUpperInfo? = null,
    val attr: Int = 0,
    val bvid: String = "",
    val favTime: Long = 0L
)

data class RemoteFavoritePage(
    val info: RemoteFolderInfo? = null,
    val medias: List<RemoteMediaItem> = emptyList(),
    val hasMore: Boolean = false
)

data class RemoteVideoDetailBundle(
    val pages: List<VideoPageInfo> = emptyList(),
    val tags: List<String> = emptyList()
)

/**
 * 收藏夹与视频详情远端数据网关（领域层端口，由 data.api 实现）
 */
interface FavoriteRemoteGateway {
    suspend fun fetchFavoritePage(
        mediaId: Long,
        pageNum: Int,
        pageSize: Int
    ): RemoteFavoritePage

    suspend fun fetchVideoDetailBundle(bvid: String): RemoteVideoDetailBundle?

    suspend fun fetchVideoPages(bvid: String): List<VideoPageInfo>

    suspend fun fetchVideoTags(aid: Long): List<String>
}

data class SongCleanInput(
    val id: Long,
    val rawTitle: String,
    val tags: List<String> = emptyList()
)

@Serializable
data class CleanedSongResult(
    val id: Long = 0L,
    val song: String = "",
    val artist: String? = null,
    val ip: String? = null,
    val lang: String? = null
)

/**
 * 批量 AI 曲目清洗网关（领域层端口，由 data.api.ai.AiBatchCleaner 实现）
 */
interface AiSongCleanerGateway {
    suspend fun cleanBatch(
        config: SyncAiConfig,
        items: List<SongCleanInput>,
        logger: (String) -> Unit = {}
    ): Map<Long, CleanedSongResult>
}
