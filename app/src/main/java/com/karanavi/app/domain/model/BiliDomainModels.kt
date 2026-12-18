package com.karanavi.app.domain.model

import kotlinx.serialization.Serializable

/**
 * 纯领域视频分 P 元数据（与网络 DTO 解耦）
 */
@Serializable
data class VideoPageInfo(
    val cid: Long,
    val page: Int,
    val part: String = "",
    val duration: Int = 0
)

/**
 * B 站伴奏搜索结果领域模型
 */
data class BiliSearchVideoItem(
    val aid: Long,
    val bvid: String,
    val title: String,
    val author: String,
    val coverUrl: String,
    val durationText: String,
    val durationSeconds: Int,
    val playCount: Long,
    val pubDate: Long
)

/**
 * B 站扫码登录轮询结果
 */
sealed interface QrPollOutcome {
    data object WaitingScan : QrPollOutcome
    data object WaitingConfirm : QrPollOutcome
    data object Expired : QrPollOutcome
    data class Success(val cookieHeader: String, val refreshToken: String) : QrPollOutcome
    data class Failed(val message: String) : QrPollOutcome
}
