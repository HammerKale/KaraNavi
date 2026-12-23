package com.karanavi.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.domain.model.DefaultVocalTrack

/**
 * 底部叠加导航栏与投屏条的安全预留高度，避免内容被底部栏遮挡且滚动隐藏底栏时无需重测列表。
 */
val LocalBottomBarInset = compositionLocalOf { 0.dp }

/**
 * 双音轨歌曲点击整行时的默认播放音轨偏好（默认原唱，可在设置页切换）。
 */
val LocalDefaultVocalTrack = compositionLocalOf { DefaultVocalTrack.ON_VOCAL }

/**
 * 计算点击曲目卡片（歌曲名）时的默认播放分P：
 * 存在伴奏/原唱双版本时按用户偏好（默认原唱）选择对应分P；其余曲目按常规默认分P播放。
 */
fun resolveDefaultPlayPage(
    song: SongItem,
    defaultVocalTrack: DefaultVocalTrack = DefaultVocalTrack.ON_VOCAL
): Int? {
    if (!song.hasVocalVariants) return null
    return when (defaultVocalTrack) {
        DefaultVocalTrack.ON_VOCAL -> song.onVocalPageNum ?: song.pageNum
        DefaultVocalTrack.OFF_VOCAL -> song.offVocalPageNum ?: song.pageNum
    }
}

/**
 * 按曲目主键去重并保持原有顺序，避免 LazyColumn 使用 song.id 作为 key 时因重复条目崩溃。
 */
fun deduplicateSongsById(songs: List<SongItem>): List<SongItem> = songs.distinctBy { it.id }

/**
 * 统一的歌曲列表渲染组件，消除各页面中重复粘贴的 SongCard 播放与编辑回调
 */
@Composable
fun SongListContent(
    songs: List<SongItem>,
    onPlaySong: (song: SongItem, pageNum: Int?) -> Unit,
    onStarClick: (SongItem) -> Unit,
    onEditClick: (SongItem) -> Unit,
    onBindVocalPages: ((song: SongItem, initialTrack: DefaultVocalTrack) -> Unit)? = null,
    onAddToPlaylistClick: ((SongItem) -> Unit)? = null,
    onRemoveFromPlaylistClick: ((SongItem) -> Unit)? = null,
    onRemoveFromHistoryClick: ((SongItem) -> Unit)? = null,
    onDeleteClick: ((SongItem) -> Unit)? = null,
    onMoveUpClick: ((SongItem) -> Unit)? = null,
    onMoveDownClick: ((SongItem) -> Unit)? = null,
    extraMetaProvider: ((SongItem) -> String?)? = null,
    allowEdit: Boolean = true,
    isSelectionMode: Boolean = false,
    selectedSongIds: Set<Long> = emptySet(),
    onToggleSelect: (Long) -> Unit = {},
    bvidCounts: Map<String, Int> = emptyMap(),
    onSelectAllParts: (String) -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
    scrollbarTopPadding: Dp = 0.dp,
    listState: LazyListState = rememberLazyListState(),
    footerContent: (LazyListScope.() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val uniqueSongs = remember(songs) { deduplicateSongsById(songs) }
    val bottomInset = LocalBottomBarInset.current
    val defaultVocalTrack = LocalDefaultVocalTrack.current
    val layoutDirection = LocalLayoutDirection.current
    val resolvedPadding = remember(contentPadding, bottomInset, layoutDirection) {
        if (bottomInset == 0.dp) {
            contentPadding
        } else {
            PaddingValues(
                start = contentPadding.calculateStartPadding(layoutDirection),
                top = contentPadding.calculateTopPadding(),
                end = contentPadding.calculateEndPadding(layoutDirection),
                bottom = contentPadding.calculateBottomPadding() + bottomInset
            )
        }
    }

    ScrollableListWithScrollbar(
        listState = listState,
        scrollbarModifier = if (scrollbarTopPadding > 0.dp || bottomInset > 0.dp) {
            Modifier.padding(top = scrollbarTopPadding, bottom = bottomInset)
        } else {
            Modifier
        },
        modifier = modifier
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = resolvedPadding,
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            itemsIndexed(
                items = uniqueSongs,
                key = { _, song -> song.id },
                contentType = { _, song ->
                    (if (isSelectionMode) 4 else 0) or
                        (if (song.hasVocalVariants) 1 else 0) or
                        (if (song.pageCount > 1) 2 else 0)
                }
            ) { index, song ->
                val defaultPlayPage = resolveDefaultPlayPage(song, defaultVocalTrack)
                SongCard(
                    song = song,
                    onPlayDefault = { onPlaySong(song, defaultPlayPage) },
                    onPlayOffVocal = { onPlaySong(song, song.offVocalPageNum ?: song.pageNum) },
                    onPlayOnVocal = { onPlaySong(song, song.onVocalPageNum ?: song.pageNum) },
                    onLongClickOffVocal = onBindVocalPages?.let { handler ->
                        { handler(song, DefaultVocalTrack.OFF_VOCAL) }
                    },
                    onLongClickOnVocal = onBindVocalPages?.let { handler ->
                        { handler(song, DefaultVocalTrack.ON_VOCAL) }
                    },
                    onStarClick = { onStarClick(song) },
                    onEditClick = { onEditClick(song) },
                    onAddToPlaylistClick = onAddToPlaylistClick?.let { handler -> { handler(song) } },
                    onRemoveFromPlaylistClick = onRemoveFromPlaylistClick?.let { handler -> { handler(song) } },
                    onRemoveFromHistoryClick = onRemoveFromHistoryClick?.let { handler -> { handler(song) } },
                    onDeleteClick = onDeleteClick?.let { handler -> { handler(song) } },
                    onMoveUpClick = if (onMoveUpClick != null && index > 0) ({ onMoveUpClick(song) }) else null,
                    onMoveDownClick = if (onMoveDownClick != null && index < uniqueSongs.lastIndex) ({ onMoveDownClick(song) }) else null,
                    extraMetaText = extraMetaProvider?.invoke(song),
                    allowEdit = allowEdit,
                    isSelectionMode = isSelectionMode,
                    isSelected = selectedSongIds.contains(song.id),
                    onToggleSelect = { onToggleSelect(song.id) },
                    showSelectAllParts = (bvidCounts[song.bvid] ?: 0) > 1,
                    onSelectAllParts = { onSelectAllParts(song.bvid) }
                )
            }
            footerContent?.invoke(this)
        }
    }
}
