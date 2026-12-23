package com.karanavi.app.ui.screen.history

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.karanavi.app.data.db.dao.CategoryWithCount
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.domain.model.DefaultVocalTrack
import com.karanavi.app.ui.common.LocalTabChromeController
import com.karanavi.app.ui.components.AddToPlaylistSheet
import com.karanavi.app.ui.components.CastTopBarIconButton
import com.karanavi.app.ui.components.DeleteSongConfirmDialog
import com.karanavi.app.ui.components.EmptyStateView
import com.karanavi.app.ui.components.LocalBottomBarInset
import com.karanavi.app.ui.components.LocalDefaultVocalTrack
import com.karanavi.app.ui.components.ScrollableListWithScrollbar
import com.karanavi.app.ui.components.SongCard
import com.karanavi.app.ui.components.SongEditSheet
import com.karanavi.app.ui.components.VocalBindingRequest
import com.karanavi.app.ui.components.VocalPageBindingSheet
import com.karanavi.app.ui.components.deduplicateSongsById
import com.karanavi.app.ui.components.resolveDefaultPlayPage
import com.karanavi.app.ui.util.BiliPlayerLauncher
import com.karanavi.app.ui.util.LocalSongPlaybackLauncher
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal sealed interface HistoryListItem {
    val key: String

    data class DateHeader(
        val dateKey: String,
        val label: String,
        val count: Int
    ) : HistoryListItem {
        override val key: String = "date_$dateKey"
    }

    data class SongEntry(
        val song: SongItem,
        val timeLabel: String?
    ) : HistoryListItem {
        override val key: String = "song_${song.id}"
    }
}

internal fun groupHistorySongsByDate(
    songs: List<SongItem>,
    playedAtMap: Map<Long, Long>,
    nowMs: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault()
): List<HistoryListItem> {
    val uniqueSongs = deduplicateSongsById(songs)
    if (uniqueSongs.isEmpty()) return emptyList()

    val nowCal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMs }
    val yesterdayCal = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
    val timeFmt = SimpleDateFormat("HH:mm", Locale.US).apply { this.timeZone = timeZone }
    val targetCal = Calendar.getInstance(timeZone)

    val labelsByKey = LinkedHashMap<String, String>()
    val entriesByKey = LinkedHashMap<String, MutableList<HistoryListItem.SongEntry>>()

    for (song in uniqueSongs) {
        val playedAt = playedAtMap[song.id]
        val (dateKey, dateLabel, timeLabel) = if (playedAt == null || playedAt <= 0L) {
            Triple("unknown", "更早", null)
        } else {
            targetCal.timeInMillis = playedAt
            val year = targetCal.get(Calendar.YEAR)
            val month = targetCal.get(Calendar.MONTH) + 1
            val day = targetCal.get(Calendar.DAY_OF_MONTH)
            val dayOfYear = targetCal.get(Calendar.DAY_OF_YEAR)
            val bucketKey = "%04d-%02d-%02d".format(Locale.US, year, month, day)

            val isToday = year == nowCal.get(Calendar.YEAR) && dayOfYear == nowCal.get(Calendar.DAY_OF_YEAR)
            val isYesterday = year == yesterdayCal.get(Calendar.YEAR) && dayOfYear == yesterdayCal.get(Calendar.DAY_OF_YEAR)
            val label = when {
                isToday -> "今天"
                isYesterday -> "昨天"
                year == nowCal.get(Calendar.YEAR) -> "${month}月${day}日"
                else -> "${year}年${month}月${day}日"
            }

            val diffMs = nowMs - playedAt
            val itemTime = if (diffMs in 0L until 60_000L) "刚刚" else timeFmt.format(Date(playedAt))
            Triple(bucketKey, label, itemTime)
        }

        labelsByKey.putIfAbsent(dateKey, dateLabel)
        entriesByKey.getOrPut(dateKey) { mutableListOf() }
            .add(HistoryListItem.SongEntry(song = song, timeLabel = timeLabel))
    }

    val flattened = ArrayList<HistoryListItem>(uniqueSongs.size + entriesByKey.size)
    for ((dateKey, groupEntries) in entriesByKey) {
        flattened.add(
            HistoryListItem.DateHeader(
                dateKey = dateKey,
                label = labelsByKey[dateKey].orEmpty(),
                count = groupEntries.size
            )
        )
        flattened.addAll(groupEntries)
    }
    return flattened
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel,
    listState: LazyListState = rememberLazyListState(),
    scrollToTopTrigger: Int = 0,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val playbackLauncher = LocalSongPlaybackLauncher.current
    val tabChrome = LocalTabChromeController.current
    val bottomInset = LocalBottomBarInset.current
    val defaultVocalTrack = LocalDefaultVocalTrack.current
    val historySongs by viewModel.historySongs.collectAsStateWithLifecycle()
    val playedAtMap by viewModel.playedAtMap.collectAsStateWithLifecycle()
    val groupedHistoryItems = remember(historySongs, playedAtMap) {
        groupHistorySongsByDate(historySongs, playedAtMap)
    }

    LaunchedEffect(tabChrome, listState) {
        tabChrome?.reportActiveListState(listState)
    }

    var showClearConfirm by remember { mutableStateOf(false) }
    var editingSong by remember { mutableStateOf<SongItem?>(null) }
    var editingSongCatIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    var editingSongCategories by remember { mutableStateOf<List<CategoryWithCount>>(emptyList()) }
    var vocalBindingRequest by remember { mutableStateOf<VocalBindingRequest?>(null) }
    var addToPlaylistSong by remember { mutableStateOf<SongItem?>(null) }
    var deletingSong by remember { mutableStateOf<SongItem?>(null) }

    LaunchedEffect(editingSong?.id) {
        editingSongCatIds = editingSong?.let { viewModel.getCategoryIdsForSong(it.id) } ?: emptyList()
        editingSongCategories = editingSong?.let { viewModel.getCategoriesForFolder(it.mediaId) } ?: emptyList()
    }

    var lastHandledScrollTrigger by rememberSaveable { mutableIntStateOf(scrollToTopTrigger) }
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > lastHandledScrollTrigger) {
            lastHandledScrollTrigger = scrollToTopTrigger
            if (groupedHistoryItems.isNotEmpty()) {
                listState.animateScrollToItem(0)
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = {
                    Column {
                        Text(
                            text = "点歌历史",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (historySongs.isNotEmpty()) {
                            Text(
                                text = "最近 ${historySongs.size} 条记录",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    CastTopBarIconButton()
                    if (historySongs.isNotEmpty()) {
                        IconButton(onClick = { showClearConfirm = true }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = "清空记录",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        if (groupedHistoryItems.isEmpty()) {
            EmptyStateView(
                icon = Icons.Rounded.History,
                title = "暂无唱K记录",
                subtitle = "点歌播放后会自动记录在这里",
                modifier = Modifier
                    .padding(innerPadding)
                    .padding(bottom = bottomInset)
            )
        } else {
            ScrollableListWithScrollbar(
                listState = listState,
                scrollbarModifier = Modifier.padding(bottom = bottomInset),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 6.dp,
                        bottom = 8.dp + bottomInset
                    ),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    itemsIndexed(
                        items = groupedHistoryItems,
                        key = { _, item -> item.key },
                        contentType = { _, item ->
                            when (item) {
                                is HistoryListItem.DateHeader -> "date_header"
                                is HistoryListItem.SongEntry -> {
                                    (if (item.song.hasVocalVariants) 1 else 0) or
                                        (if (item.song.pageCount > 1) 2 else 0)
                                }
                            }
                        }
                    ) { index, item ->
                        when (item) {
                            is HistoryListItem.DateHeader -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            top = if (index == 0) 4.dp else 14.dp,
                                            bottom = 4.dp
                                        ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    HorizontalDivider(
                                        modifier = Modifier.weight(1f),
                                        thickness = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.82f),
                                        border = BorderStroke(
                                            width = 0.5.dp,
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = item.label,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                            Text(
                                                text = "· ${item.count}首",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f)
                                            )
                                        }
                                    }
                                    HorizontalDivider(
                                        modifier = Modifier.weight(1f),
                                        thickness = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)
                                    )
                                }
                            }

                            is HistoryListItem.SongEntry -> {
                                val song = item.song
                                val defaultPlayPage = resolveDefaultPlayPage(song, defaultVocalTrack)
                                SongCard(
                                    song = song,
                                    onPlayDefault = {
                                        viewModel.recordPlay(song.id)
                                        playbackLauncher?.openSong(context, song, defaultPlayPage)
                                            ?: BiliPlayerLauncher.openInBilibiliClient(context, song, defaultPlayPage)
                                    },
                                    onPlayOffVocal = {
                                        val page = song.offVocalPageNum ?: song.pageNum
                                        viewModel.recordPlay(song.id)
                                        playbackLauncher?.openSong(context, song, page)
                                            ?: BiliPlayerLauncher.openInBilibiliClient(context, song, page)
                                    },
                                    onPlayOnVocal = {
                                        val page = song.onVocalPageNum ?: song.pageNum
                                        viewModel.recordPlay(song.id)
                                        playbackLauncher?.openSong(context, song, page)
                                            ?: BiliPlayerLauncher.openInBilibiliClient(context, song, page)
                                    },
                                    onLongClickOffVocal = {
                                        vocalBindingRequest = VocalBindingRequest(song, DefaultVocalTrack.OFF_VOCAL)
                                    },
                                    onLongClickOnVocal = {
                                        vocalBindingRequest = VocalBindingRequest(song, DefaultVocalTrack.ON_VOCAL)
                                    },
                                    onStarClick = { viewModel.toggleStarred(song) },
                                    onEditClick = { editingSong = song },
                                    onAddToPlaylistClick = { addToPlaylistSong = song },
                                    onRemoveFromHistoryClick = {
                                        viewModel.deleteHistoryEntry(song.id)
                                        Toast.makeText(context, "已删除点歌记录", Toast.LENGTH_SHORT).show()
                                    },
                                    onDeleteClick = { deletingSong = song },
                                    extraMetaText = item.timeLabel
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("清空点歌历史？") },
            text = { Text("将清除所有最近点歌记录，不会影响曲库歌曲与歌单") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearHistory()
                        showClearConfirm = false
                        Toast.makeText(context, "已清空历史记录", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("清空")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showClearConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }

    deletingSong?.let { song ->
        DeleteSongConfirmDialog(
            songName = song.cleanSongName,
            onConfirm = {
                viewModel.deleteSong(song.id)
                deletingSong = null
                Toast.makeText(context, "已删除「${song.cleanSongName}」", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { deletingSong = null }
        )
    }

    editingSong?.let { song ->
        SongEditSheet(
            song = song,
            availableCategories = editingSongCategories,
            initialCategoryIds = editingSongCatIds,
            onDismiss = { editingSong = null },
            onCreateCategory = { name, onCreated ->
                viewModel.createCategoryForFolder(song.mediaId, name) { newId, updated ->
                    editingSongCategories = updated
                    onCreated(newId)
                }
            },
            onSave = { songName, artist, language, categoryIds ->
                viewModel.updateSong(song.id, songName, artist, language, categoryIds)
                editingSong = null
                Toast.makeText(context, "已更新歌曲信息", Toast.LENGTH_SHORT).show()
            }
        )
    }

    vocalBindingRequest?.let { req ->
        VocalPageBindingSheet(
            song = req.song,
            initialTrack = req.initialTrack,
            onFetchPages = viewModel::fetchVideoPages,
            onPreviewPage = { pageNum ->
                playbackLauncher?.openSong(context, req.song, pageNum)
                    ?: BiliPlayerLauncher.openInBilibiliClient(context, req.song, pageNum)
            },
            onDismiss = { vocalBindingRequest = null },
            onSave = { offPage, onPage, fetchedCount ->
                viewModel.updateVocalPageBinding(
                    songId = req.song.id,
                    offVocalPageNum = offPage,
                    onVocalPageNum = onPage,
                    fetchedPageCount = fetchedCount
                ) {
                    vocalBindingRequest = null
                    Toast.makeText(context, "已绑定：原唱 P$onPage · 伴奏 P$offPage", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    addToPlaylistSong?.let { song ->
        val allPlaylists by viewModel.allPlaylists.collectAsStateWithLifecycle()
        AddToPlaylistSheet(
            songCount = 1,
            playlists = allPlaylists,
            onDismiss = { addToPlaylistSong = null },
            onSelectPlaylist = { target ->
                viewModel.addSongToPlaylist(target.id, song.id) {
                    addToPlaylistSong = null
                    Toast.makeText(context, "已加入「${target.name}」", Toast.LENGTH_SHORT).show()
                }
            },
            onCreateAndAdd = { name ->
                viewModel.createPlaylistAndAddSong(name, song.id) {
                    addToPlaylistSong = null
                    Toast.makeText(context, "已创建「$name」并加入", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }
}
