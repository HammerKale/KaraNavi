package com.karanavi.app.ui.screen.history

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.karanavi.app.data.db.dao.CategoryWithCount
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.ui.common.LocalTabChromeController
import com.karanavi.app.ui.components.AddToPlaylistSheet
import com.karanavi.app.ui.components.CastTopBarIconButton
import com.karanavi.app.ui.components.DeleteSongConfirmDialog
import com.karanavi.app.ui.components.EmptyStateView
import com.karanavi.app.ui.components.LocalBottomBarInset
import com.karanavi.app.ui.components.SongEditSheet
import com.karanavi.app.ui.components.SongListContent
import com.karanavi.app.ui.components.VocalBindingRequest
import com.karanavi.app.ui.components.VocalPageBindingSheet
import com.karanavi.app.ui.util.BiliPlayerLauncher
import com.karanavi.app.ui.util.LocalSongPlaybackLauncher
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun formatPlayedTimeLabel(playedAtMs: Long?): String? {
    if (playedAtMs == null || playedAtMs <= 0L) return null
    val now = System.currentTimeMillis()
    val diffMs = now - playedAtMs
    if (diffMs < 60_000L) return "刚刚"

    val calNow = Calendar.getInstance()
    val calTarget = Calendar.getInstance().apply { timeInMillis = playedAtMs }
    val timeFmt = SimpleDateFormat("HH:mm", Locale.US)
    val sameYear = calNow.get(Calendar.YEAR) == calTarget.get(Calendar.YEAR)
    val dayDiff = calNow.get(Calendar.DAY_OF_YEAR) - calTarget.get(Calendar.DAY_OF_YEAR)
    return when {
        sameYear && dayDiff == 0 -> "今天 ${timeFmt.format(Date(playedAtMs))}"
        sameYear && dayDiff == 1 -> "昨天 ${timeFmt.format(Date(playedAtMs))}"
        sameYear -> SimpleDateFormat("MM-dd HH:mm", Locale.US).format(Date(playedAtMs))
        else -> SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(playedAtMs))
    }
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
    val historySongs by viewModel.historySongs.collectAsStateWithLifecycle()
    val playedAtMap by viewModel.playedAtMap.collectAsStateWithLifecycle()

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
            if (historySongs.isNotEmpty()) {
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
        if (historySongs.isEmpty()) {
            EmptyStateView(
                icon = Icons.Rounded.History,
                title = "暂无唱K记录",
                subtitle = "点歌播放后会自动记录在这里",
                modifier = Modifier
                    .padding(innerPadding)
                    .padding(bottom = bottomInset)
            )
        } else {
            SongListContent(
                songs = historySongs,
                onPlaySong = { song, pageNum ->
                    viewModel.recordPlay(song.id)
                    playbackLauncher?.openSong(context, song, pageNum)
                        ?: BiliPlayerLauncher.openInBilibiliClient(context, song, pageNum)
                },
                onStarClick = viewModel::toggleStarred,
                onEditClick = { editingSong = it },
                onBindVocalPages = { song, initialTrack ->
                    vocalBindingRequest = VocalBindingRequest(song, initialTrack)
                },
                onAddToPlaylistClick = { addToPlaylistSong = it },
                onRemoveFromHistoryClick = { song ->
                    viewModel.deleteHistoryEntry(song.id)
                    Toast.makeText(context, "已删除点歌记录", Toast.LENGTH_SHORT).show()
                },
                onDeleteClick = { deletingSong = it },
                extraMetaProvider = { song -> formatPlayedTimeLabel(playedAtMap[song.id]) },
                listState = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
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
