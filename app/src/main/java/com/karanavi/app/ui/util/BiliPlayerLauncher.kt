package com.karanavi.app.ui.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.staticCompositionLocalOf
import com.karanavi.app.cast.DlnaCastManager
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.domain.model.PlayTargetMode

/**
 * 显式注入的投屏管理器与点歌分发器 CompositionLocal，替代静态服务定位器。
 */
val LocalDlnaCastManager = staticCompositionLocalOf<DlnaCastManager?> { null }
val LocalSongPlaybackLauncher = staticCompositionLocalOf<SongPlaybackLauncher?> { null }

/**
 * 可注入的点歌分发器（DLNA 局域网直投 / 唤起 Bilibili 客户端），无全局可变状态。
 */
class SongPlaybackLauncher(
    private val castManager: DlnaCastManager
) {
    fun openSong(context: Context, song: SongItem, pageNumToPlay: Int? = null) {
        if (castManager.playTargetMode.value == PlayTargetMode.DLNA_CAST) {
            castManager.requestCastSong(song, pageNumToPlay)
            return
        }
        BiliPlayerLauncher.openInBilibiliClient(context, song, pageNumToPlay)
    }

    fun openInBilibiliClient(context: Context, song: SongItem, pageNumToPlay: Int? = null) {
        BiliPlayerLauncher.openInBilibiliClient(context, song, pageNumToPlay)
    }
}

/**
 * 纯无状态的 Bilibili 客户端唤起与分P链接构造工具。
 */
object BiliPlayerLauncher {

    private val bilibiliClientPackages = listOf(
        "tv.danmaku.bili",
        "com.bilibili.app.in",
        "tv.danmaku.bilibilihd"
    )

    data class LaunchPlan(
        val pageNum: Int,
        val matchedCid: Long,
        val schemeUrl: String,
        val webUrl: String
    )

    fun buildLaunchPlan(song: SongItem, pageNumToPlay: Int? = null): LaunchPlan {
        val targetPage = pageNumToPlay ?: song.pageNum
        val pNum = if (targetPage > 0) targetPage else 1

        // 仅当打开的正是当前存储 cid 对应的分P 时才携带 cid；
        // 否则（如双版本歌曲切换到原唱分P）附带伴奏 cid 会导致 B 站客户端按 cid 强行跳回伴奏分P。
        val matchedCid = if (pNum == song.pageNum && song.cid > 0) song.cid else 0L
        val cidParam = if (matchedCid > 0) "&cid=$matchedCid" else ""
        return LaunchPlan(
            pageNum = pNum,
            matchedCid = matchedCid,
            schemeUrl = "bilibili://video/${song.bvid}?p=$pNum&page=$pNum$cidParam",
            webUrl = "https://www.bilibili.com/video/${song.bvid}?p=$pNum"
        )
    }

    fun openInBilibiliClient(context: Context, song: SongItem, pageNumToPlay: Int? = null) {
        val plan = buildLaunchPlan(song, pageNumToPlay)
        val schemeUri = Uri.parse(plan.schemeUrl)
        val webUri = Uri.parse(plan.webUrl)

        try {
            // 优先使用带 ?p= 的标准 HTTPS App Link 定向唤起 B 站客户端，
            // 避免私有 bilibili://video/ Scheme 在无目标 cid 时忽略 ?p= 参数。
            for (pkg in bilibiliClientPackages) {
                val clientWebIntent = Intent(Intent.ACTION_VIEW, webUri).apply {
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra("page", plan.pageNum)
                    putExtra("p", plan.pageNum)
                }
                if (clientWebIntent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(clientWebIntent)
                    return
                }
            }

            val bAppIntent = Intent(Intent.ACTION_VIEW, schemeUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra("page", plan.pageNum)
                putExtra("p", plan.pageNum)
                putExtra("part", plan.pageNum)
                if (plan.matchedCid > 0) putExtra("cid", plan.matchedCid)
            }
            if (bAppIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(bAppIntent)
                return
            }

            context.startActivity(
                Intent(Intent.ACTION_VIEW, webUri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        } catch (e: Exception) {
            try {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, webUri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            } catch (_: Exception) {
                Toast.makeText(context, "无法打开视频: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
