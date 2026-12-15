package com.karanavi.app.data.api.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class BiliBaseResponse<T>(
    val code: Int = 0,
    val message: String = "",
    val ttl: Int = 1,
    val data: T? = null
)

// ===== 收藏夹相关 =====
@Serializable
data class FavResourceListData(
    val info: FavFolderInfo? = null,
    val medias: List<FavMediaItem>? = null,
    @SerialName("has_more") val hasMore: Boolean = false
)

@Serializable
data class FavFolderInfo(
    val id: Long,
    val title: String = "",
    @SerialName("media_count") val mediaCount: Int = 0,
    val upper: FavUpper? = null,
    val intro: String = "",
    val cover: String = ""
)

@Serializable
data class FavMediaItem(
    val id: Long, // aid
    val type: Int = 2,
    val title: String = "",
    val cover: String = "",
    val intro: String = "",
    val page: Int = 1,
    val duration: Int = 0,
    val upper: FavUpper? = null,
    val attr: Int = 0,
    val bvid: String = "",
    val fav_time: Long = 0
)

@Serializable
data class FavUpper(
    val mid: Long,
    val name: String = "",
    val face: String = ""
)

@Serializable
data class CreatedFavListData(
    val count: Int = 0,
    val list: List<UserFavFolderItem>? = null
)

@Serializable
data class CollectedFavListData(
    val count: Int = 0,
    val list: List<UserFavFolderItem>? = null,
    @SerialName("has_more") val hasMore: Boolean = false
)

@Serializable
data class UserFavFolderItem(
    val id: Long,
    val fid: Long = 0L,
    val mid: Long = 0L,
    val attr: Int = 0,
    val title: String = "",
    @SerialName("media_count") val mediaCount: Int = 0,
    val cover: String = "",
    val intro: String = "",
    val upper: FavUpper? = null,
    val type: Int = 11
) {
    /** Bilibili 收藏夹 attr 最低位为 1 表示私密收藏夹，0 表示公开收藏夹 */
    val isPrivate: Boolean
        get() = (attr and 1) == 1
}

// ===== 视频详情相关 =====
@Serializable
data class VideoViewData(
    val bvid: String = "",
    val aid: Long = 0,
    val videos: Int = 1,
    val tid: Int = 0,
    val tname: String = "",
    val title: String = "",
    val pubdate: Long = 0,
    val desc: String = "",
    val duration: Int = 0,
    val pic: String = "",
    val owner: VideoOwner? = null,
    val pages: List<VideoPageItem>? = null
)

@Serializable
data class VideoOwner(
    val mid: Long = 0,
    val name: String = "",
    val face: String = ""
)

@Serializable
data class VideoPageItem(
    val cid: Long,
    val page: Int,
    val part: String = "",
    val duration: Int = 0
)

// ===== 标签相关 =====
@Serializable
data class TagItem(
    @SerialName("tag_id") val tagId: Long,
    @SerialName("tag_name") val tagName: String = ""
)

/**
 * `/x/web-interface/view/detail` 聚合响应：一次请求同时返回视频分P与标签
 */
@Serializable
data class VideoDetailBundleData(
    @SerialName("View") val view: VideoViewData? = null,
    @SerialName("Tags") val tags: List<TagItem>? = null
)

// ===== Wbi 签名密钥与账号相关 =====
@Serializable
data class NavData(
    val isLogin: Boolean = false,
    val mid: Long = 0L,
    val uname: String = "",
    val face: String = "",
    val vipStatus: Int = 0,
    val vipType: Int = 0,
    @SerialName("wbi_img") val wbiImg: WbiImg? = null
)

@Serializable
data class WbiImg(
    @SerialName("img_url") val imgUrl: String = "",
    @SerialName("sub_url") val subUrl: String = ""
)

// ===== 播放流解析与扫码登录 =====
@Serializable
data class PlayUrlData(
    val quality: Int = 0,
    val format: String = "",
    val timelength: Long = 0L,
    @SerialName("accept_description") val acceptDescription: List<String> = emptyList(),
    @SerialName("accept_quality") val acceptQuality: List<Int> = emptyList(),
    val durl: List<PlayDurlItem>? = null
)

@Serializable
data class PlayDurlItem(
    val order: Int = 1,
    val length: Long = 0L,
    val size: Long = 0L,
    val url: String = "",
    @SerialName("backup_url") val backupUrl: List<String>? = null
)

@Serializable
data class QrCodeGenerateData(
    val url: String = "",
    @SerialName("qrcode_key") val qrcodeKey: String = ""
)

@Serializable
data class QrCodePollData(
    val url: String = "",
    @SerialName("refresh_token") val refreshToken: String = "",
    val timestamp: Long = 0L,
    val code: Int = -1,
    val message: String = ""
)

@Serializable
data class BuvidSpiData(
    @SerialName("b_3") val b3: String = "",
    @SerialName("b_4") val b4: String = ""
)

@Serializable
data class SearchTypeResponseData(
    val result: List<SearchVideoItemDto>? = null
)

@Serializable
data class SearchVideoItemDto(
    val aid: Long = 0L,
    val bvid: String = "",
    val title: String = "",
    val author: String = "",
    val pic: String = "",
    val duration: String = "",
    val play: Long = 0L,
    val pubdate: Long = 0L
)
