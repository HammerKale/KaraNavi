package com.karanavi.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest

/**
 * 全局控制歌曲列表卡片是否展示左侧封面缩略图（默认开启，可在设置页关闭）。
 */
val LocalShowSongCovers = compositionLocalOf { true }

/**
 * 统一缩略图与预览图尺寸档位，提升 Coil 内存/磁盘缓存命中率，避免同一封面重复下载解码。
 */
object BiliCoverSize {
    const val THUMBNAIL_W = 192
    const val THUMBNAIL_H = 120
    const val PREVIEW_W = 480
    const val PREVIEW_H = 270
}

/**
 * 规范化 Bilibili 图片链接并按需附加 webp 裁剪参数以节省流量、提升列表流畅度。
 */
fun normalizeBiliImageUrl(
    rawUrl: String?,
    widthPx: Int = 0,
    heightPx: Int = 0
): String {
    val trimmed = rawUrl?.trim().orEmpty()
    if (trimmed.isEmpty()) return ""
    val httpsUrl = when {
        trimmed.startsWith("//") -> "https:$trimmed"
        trimmed.startsWith("http://", ignoreCase = true) -> "https://" + trimmed.substring(7)
        else -> trimmed
    }
    if (widthPx > 0 && heightPx > 0 && httpsUrl.contains("hdslb.com", ignoreCase = true) && !httpsUrl.contains("@")) {
        return "$httpsUrl@${widthPx}w_${heightPx}h_1c.webp"
    }
    return httpsUrl
}

@Composable
fun BiliCoverImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    widthPx: Int = BiliCoverSize.THUMBNAIL_W,
    heightPx: Int = BiliCoverSize.THUMBNAIL_H,
    placeholderIconSize: Dp = 18.dp
) {
    val canonicalWidth = if (widthPx in 1..240) BiliCoverSize.THUMBNAIL_W else widthPx
    val canonicalHeight = if (widthPx in 1..240) BiliCoverSize.THUMBNAIL_H else heightPx
    val resolvedUrl = remember(url, canonicalWidth, canonicalHeight) {
        normalizeBiliImageUrl(url, widthPx = canonicalWidth, heightPx = canonicalHeight)
    }
    if (resolvedUrl.isEmpty()) {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.size(placeholderIconSize)
            )
        }
        return
    }

    val context = LocalContext.current
    var loadFailed by remember(resolvedUrl) { mutableStateOf(false) }
    val request = remember(context, resolvedUrl, canonicalWidth, canonicalHeight) {
        ImageRequest.Builder(context)
            .data(resolvedUrl)
            .apply {
                if (canonicalWidth > 0 && canonicalHeight > 0) {
                    size(canonicalWidth, canonicalHeight)
                }
            }
            .allowRgb565(true)
            .crossfade(false)
            .build()
    }

    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center
    ) {
        if (loadFailed) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.size(placeholderIconSize)
            )
        } else {
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                onError = { loadFailed = true },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun BiliAvatarImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    placeholderIconSize: Dp = 18.dp
) {
    val resolvedUrl = remember(url) {
        normalizeBiliImageUrl(url, widthPx = 128, heightPx = 128)
    }
    if (resolvedUrl.isEmpty()) {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(placeholderIconSize)
            )
        }
        return
    }

    val context = LocalContext.current
    var loadFailed by remember(resolvedUrl) { mutableStateOf(false) }
    val request = remember(context, resolvedUrl) {
        ImageRequest.Builder(context)
            .data(resolvedUrl)
            .size(128, 128)
            .allowRgb565(true)
            .crossfade(false)
            .build()
    }

    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        if (loadFailed) {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(placeholderIconSize)
            )
        } else {
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                onError = { loadFailed = true },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
