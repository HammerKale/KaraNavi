package com.karanavi.app.ui.common

import com.karanavi.app.data.db.dao.CategoryWithCount
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.data.repository.CategoryRepository
import com.karanavi.app.data.repository.FolderRepository
import com.karanavi.app.data.repository.PlayHistoryRepository
import com.karanavi.app.data.repository.PlaylistRepository
import com.karanavi.app.data.repository.RemoteFavDealResult
import com.karanavi.app.data.repository.SongRepository
import com.karanavi.app.domain.model.UserErrorFormatter
import com.karanavi.app.domain.model.VideoPageInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 复用跨页面高频曲目动作（标星、播放记录、编辑详情、分类读取/新建、歌单加入、删除及远端同步移出），
 * 消除 Home / Category / Playlist / History 四个 ViewModel 中的重复样板代码。
 */
class SongActionDelegate(
    private val songRepository: SongRepository,
    private val categoryRepository: CategoryRepository,
    private val playlistRepository: PlaylistRepository,
    private val playHistoryRepository: PlayHistoryRepository,
    private val scope: CoroutineScope,
    private val folderRepository: FolderRepository? = null
) {
    private fun launchSafe(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Keep UI scope alive if a background DB/network write fails unexpectedly
            }
        }
    }

    fun toggleStarred(song: SongItem) {
        launchSafe {
            songRepository.toggleStarred(song.id, song.isStarred)
        }
    }

    fun recordPlay(songId: Long) {
        launchSafe {
            playHistoryRepository.recordPlayHistory(songId)
        }
    }

    fun deleteSong(songId: Long) {
        launchSafe {
            songRepository.deleteSong(songId)
        }
    }

    suspend fun hasOtherActivePartsInSameVideo(song: SongItem): Boolean {
        val repo = folderRepository ?: return false
        if (song.mediaId <= 0L || song.bvid.isBlank()) return false
        return repo.countRemainingActiveSongsForBvid(song.mediaId, song.bvid, listOf(song.id)) > 0
    }

    fun deleteSongWithRemoteOption(
        song: SongItem,
        removeFromRemote: Boolean,
        canModifyRemote: Boolean,
        onAfterLocalDelete: () -> Unit = {},
        onDone: (String) -> Unit = {}
    ) {
        scope.launch {
            try {
                val repo = folderRepository
                val shouldCheckRemote = removeFromRemote &&
                    canModifyRemote &&
                    song.mediaId > 0L &&
                    repo != null
                val (safeBvids, skippedMultiPart) = if (shouldCheckRemote) {
                    repo.partitionRemovableBvids(song.mediaId, listOf(song))
                } else {
                    emptyList<String>() to 0
                }

                songRepository.deleteSong(song.id)
                onAfterLocalDelete()

                val remoteResult = if (shouldCheckRemote) {
                    repo.removeVideosFromRemoteFavorite(song.mediaId, safeBvids, skippedMultiPart)
                } else null

                onDone("已删除「${song.cleanSongName}」${formatRemoteDealSuffix(remoteResult)}")
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                onDone(UserErrorFormatter.format(e, "删除「${song.cleanSongName}」失败"))
            }
        }
    }

    fun updateSong(
        songId: Long,
        songName: String,
        artist: String?,
        language: String,
        categoryIds: List<Long>
    ) {
        launchSafe {
            songRepository.updateSongDetails(songId, songName, artist, language, categoryIds)
        }
    }

    suspend fun fetchVideoPages(bvid: String): List<VideoPageInfo> =
        songRepository.fetchVideoPages(bvid)

    fun updateVocalPageBinding(
        songId: Long,
        offVocalPageNum: Int,
        onVocalPageNum: Int,
        fetchedPageCount: Int = 0,
        onDone: () -> Unit = {}
    ) {
        launchSafe {
            songRepository.updateVocalPageBinding(
                songId = songId,
                offVocalPageNum = offVocalPageNum,
                onVocalPageNum = onVocalPageNum,
                fetchedPageCount = fetchedPageCount
            )
            onDone()
        }
    }

    suspend fun getCategoryIdsForSong(songId: Long): List<Long> =
        categoryRepository.getCategoryIdsForSong(songId)

    suspend fun getCategoriesForFolder(mediaId: Long): List<CategoryWithCount> =
        categoryRepository.getCategoriesWithCountForFolderOnce(mediaId)

    fun createCategory(mediaId: Long, name: String, onCreated: (Long) -> Unit) {
        if (mediaId <= 0L) return
        launchSafe {
            val id = categoryRepository.createIpCategory(mediaId, name)
            onCreated(id)
        }
    }

    fun createCategoryAndReload(
        mediaId: Long,
        name: String,
        onCreated: (Long, List<CategoryWithCount>) -> Unit
    ) {
        if (mediaId <= 0L) return
        launchSafe {
            val id = categoryRepository.createIpCategory(mediaId, name)
            val updated = categoryRepository.getCategoriesWithCountForFolderOnce(mediaId)
            onCreated(id, updated)
        }
    }

    fun addSongsToPlaylist(playlistId: Long, songIds: List<Long>, onDone: () -> Unit = {}) {
        if (songIds.isEmpty()) return
        launchSafe {
            playlistRepository.addSongsToPlaylist(playlistId, songIds)
            onDone()
        }
    }

    fun addSongToPlaylist(playlistId: Long, songId: Long, onDone: () -> Unit = {}) {
        addSongsToPlaylist(playlistId, listOf(songId), onDone)
    }

    fun createPlaylistAndAddSongs(name: String, songIds: List<Long>, onDone: () -> Unit = {}) {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || songIds.isEmpty()) return
        launchSafe {
            val playlistId = playlistRepository.createPlaylist(trimmed)
            playlistRepository.addSongsToPlaylist(playlistId, songIds)
            onDone()
        }
    }

    fun createPlaylistAndAddSong(name: String, songId: Long, onDone: () -> Unit = {}) {
        createPlaylistAndAddSongs(name, listOf(songId), onDone)
    }

    companion object {
        fun formatRemoteDealSuffix(result: RemoteFavDealResult?): String {
            if (result == null) return ""
            val cleanError = result.errorMessage?.let { UserErrorFormatter.formatMessage(it, "请稍后重试") }
            return when {
                result.authExpired -> "；移出Bilibili失败：登录已过期，请重新扫码"
                result.failedCount > 0 && result.succeededCount > 0 ->
                    "；已移出Bilibili ${result.succeededCount} 个，失败 ${result.failedCount} 个"
                result.failedCount > 0 ->
                    "；移出Bilibili失败：${cleanError ?: "请稍后重试"}"
                result.succeededCount > 0 && result.skippedMultiPartCount > 0 ->
                    "，已移出Bilibili ${result.succeededCount} 个视频（跳过 ${result.skippedMultiPartCount} 个多P视频）"
                result.succeededCount > 1 ->
                    "，已同步移出Bilibili收藏夹 (${result.succeededCount} 个视频)"
                result.succeededCount == 1 ->
                    "，已同步移出Bilibili收藏夹"
                result.skippedMultiPartCount > 0 ->
                    "（该视频含其他分P，未移出Bilibili原收藏夹）"
                else -> ""
            }
        }
    }
}
