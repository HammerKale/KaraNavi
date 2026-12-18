package com.karanavi.app.data.api

import com.karanavi.app.data.api.model.FavFolderInfo
import com.karanavi.app.data.api.model.FavMediaItem
import com.karanavi.app.data.api.model.FavUpper
import com.karanavi.app.data.api.model.VideoPageItem
import com.karanavi.app.domain.model.VideoPageInfo
import com.karanavi.app.domain.sync.FavoriteRemoteGateway
import com.karanavi.app.domain.sync.RemoteFavoritePage
import com.karanavi.app.domain.sync.RemoteFolderInfo
import com.karanavi.app.domain.sync.RemoteMediaItem
import com.karanavi.app.domain.sync.RemoteUpperInfo
import com.karanavi.app.domain.sync.RemoteVideoDetailBundle

fun FavUpper.toDomain(): RemoteUpperInfo = RemoteUpperInfo(
    mid = mid,
    name = name,
    face = face
)

fun FavFolderInfo.toDomain(): RemoteFolderInfo = RemoteFolderInfo(
    id = id,
    title = title,
    mediaCount = mediaCount,
    upper = upper?.toDomain(),
    intro = intro,
    cover = cover
)

fun FavMediaItem.toDomain(): RemoteMediaItem = RemoteMediaItem(
    id = id,
    type = type,
    title = title,
    cover = cover,
    intro = intro,
    page = page,
    duration = duration,
    upper = upper?.toDomain(),
    attr = attr,
    bvid = bvid,
    favTime = fav_time
)

fun VideoPageItem.toDomain(): VideoPageInfo = VideoPageInfo(
    cid = cid,
    page = page,
    part = part,
    duration = duration
)

class BiliFavoriteRemoteGateway(
    private val api: BilibiliApi
) : FavoriteRemoteGateway {

    override suspend fun fetchFavoritePage(
        mediaId: Long,
        pageNum: Int,
        pageSize: Int
    ): RemoteFavoritePage {
        val res = api.getFavoriteList(mediaId = mediaId, pageNum = pageNum, pageSize = pageSize)
        if (res.code != 0 || res.data == null) {
            val reason = res.message.ifBlank { "未知错误" }
            throw IllegalStateException("获取收藏夹失败: code=${res.code}, msg=$reason")
        }
        return RemoteFavoritePage(
            info = res.data.info?.toDomain(),
            medias = res.data.medias.orEmpty().map { it.toDomain() },
            hasMore = res.data.hasMore
        )
    }

    override suspend fun fetchVideoDetailBundle(bvid: String): RemoteVideoDetailBundle? {
        val resp = runCatching { api.getVideoViewDetailBundle(bvid) }.getOrNull() ?: return null
        val data = if (resp.code == 0) resp.data else null
        val pages = data?.view?.pages.orEmpty()
        if (data == null || pages.isEmpty()) return null
        val tags = data.tags.orEmpty()
            .map { it.tagName }
            .filter { it.isNotBlank() }
        return RemoteVideoDetailBundle(
            pages = pages.map { it.toDomain() },
            tags = tags
        )
    }

    override suspend fun fetchVideoPages(bvid: String): List<VideoPageInfo> {
        return runCatching { api.getVideoDetail(bvid).data?.pages.orEmpty().map { it.toDomain() } }
            .getOrDefault(emptyList())
    }

    override suspend fun fetchVideoTags(aid: Long): List<String> {
        return runCatching {
            api.getVideoTags(aid).data.orEmpty()
                .map { it.tagName }
                .filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }
}
