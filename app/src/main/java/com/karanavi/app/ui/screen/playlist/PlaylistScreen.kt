package com.karanavi.app.ui.screen.playlist

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.karanavi.app.data.db.dao.CategoryWithCount
import com.karanavi.app.data.db.dao.PlaylistWithCount
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.ui.common.LocalTabChromeController
import com.karanavi.app.ui.components.AddToPlaylistSheet
import com.karanavi.app.ui.components.AppSearchBar
import com.karanavi.app.ui.components.CastTopBarIconButton
import com.karanavi.app.ui.components.DeleteSongConfirmDialog
import com.karanavi.app.ui.components.EmptyStateView
import com.karanavi.app.ui.components.LocalBottomBarInset
import com.karanavi.app.ui.components.RandomSongDialog
import com.karanavi.app.ui.components.ScrollableListWithScrollbar
import com.karanavi.app.ui.components.SongEditSheet
import com.karanavi.app.ui.components.SongListContent
import com.karanavi.app.ui.components.SubScreenTopBar
import com.karanavi.app.ui.components.VocalBindingRequest
import com.karanavi.app.ui.components.VocalPageBindingSheet
import com.karanavi.app.ui.components.pickNextRandomSong
import com.karanavi.app.ui.util.AppTransitions
import com.karanavi.app.ui.util.BiliPlayerLauncher
import com.karanavi.app.ui.util.LocalSongPlaybackLauncher

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistScreen(
    viewModel: PlaylistViewModel,
    listState: LazyListState = rememberLazyListState(),
    detailListState: LazyListState = rememberLazyListState(),
    scrollToTopTrigger: Int = 0,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val playbackLauncher = LocalSongPlaybackLauncher.current
    val tabChrome = LocalTabChromeController.current
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val selectedPlaylist by viewModel.selectedPlaylist.collectAsStateWithLifecycle()
    val playlistSongs by viewModel.playlistSongs.collectAsStateWithLifecycle()

    LaunchedEffect(tabChrome, selectedPlaylist?.id) {
        val activeState = if (selectedPlaylist != null) detailListState else listState
        tabChrome?.reportActiveListState(activeState, resetBottomBar = true)
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var renamingPlaylist by remember { mutableStateOf<PlaylistWithCount?>(null) }
    var deletingPlaylist by remember { mutableStateOf<PlaylistWithCount?>(null) }
    var showAddSongsSheet by remember { mutableStateOf(false) }
    var randomCandidate by remember { mutableStateOf<SongItem?>(null) }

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

    var lastObservedPlaylistId by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(selectedPlaylist?.id) {
        val currentId = selectedPlaylist?.id
        if (currentId != null && currentId != lastObservedPlaylistId) {
            detailListState.scrollToItem(0)
        }
        lastObservedPlaylistId = currentId
    }

    val lastDetailSongsHolder = remember { object { var songs: List<SongItem> = emptyList() } }
    if (selectedPlaylist != null) {
        lastDetailSongsHolder.songs = playlistSongs
    }

    var lastHandledScrollTrigger by rememberSaveable { mutableIntStateOf(scrollToTopTrigger) }
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > lastHandledScrollTrigger) {
            lastHandledScrollTrigger = scrollToTopTrigger
            if (selectedPlaylist != null) {
                if (playlistSongs.isNotEmpty()) detailListState.animateScrollToItem(0)
            } else {
                if (playlists.isNotEmpty()) listState.animateScrollToItem(0)
            }
        }
    }

    BackHandler(enabled = selectedPlaylist != null) {
        viewModel.closePlaylist()
    }

    AnimatedContent(
        targetState = selectedPlaylist,
        contentKey = { it != null },
        transitionSpec = { AppTransitions.drillDown(forward = targetState != null) },
        modifier = modifier.fillMaxSize(),
        label = "playlistDetailTransition"
    ) { activePlaylist ->
        val activeSongs = if (selectedPlaylist == null) lastDetailSongsHolder.songs else playlistSongs
        val bottomInset = LocalBottomBarInset.current

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                if (activePlaylist != null) {
                    SubScreenTopBar(
                        title = activePlaylist.name,
                        subtitle = "${activeSongs.size} 首曲目",
                        onBack = viewModel::closePlaylist,
                        windowInsets = WindowInsets(0, 0, 0, 0),
                        actions = {
                            if (activeSongs.isNotEmpty()) {
                                IconButton(onClick = {
                                    randomCandidate = pickNextRandomSong(activeSongs)
                                }) {
                                    Icon(Icons.Rounded.Shuffle, contentDescription = "歌单随机点歌")
                                }
                            }
                            IconButton(onClick = { showAddSongsSheet = true }) {
                                Icon(Icons.Rounded.Add, contentDescription = "添加曲目")
                            }
                            CastTopBarIconButton()
                        }
                    )
                } else {
                    TopAppBar(
                        title = {
                            Text(
                                text = "歌单",
                                style = MaterialTheme.typography.titleLarge
                            )
                        },
                        actions = {
                            CastTopBarIconButton()
                            Surface(
                                onClick = { showCreateDialog = true },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.padding(end = 12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "新建歌单",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        },
                        windowInsets = WindowInsets(0, 0, 0, 0),
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background
                        )
                    )
                }
            }
        ) { innerPadding ->
            if (activePlaylist != null) {
                if (activeSongs.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.AutoMirrored.Rounded.QueueMusic,
                        title = "歌单内暂无曲目",
                        subtitle = "点击下方按钮从曲库挑选歌曲，或在点歌页加入歌单",
                        actionContent = {
                            Button(onClick = { showAddSongsSheet = true }) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("从曲库添加曲目")
                            }
                        },
                        modifier = Modifier
                            .padding(innerPadding)
                            .padding(bottom = bottomInset)
                    )
                } else {
                    SongListContent(
                        songs = activeSongs,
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
                        onRemoveFromPlaylistClick = { song ->
                            viewModel.removeSongFromCurrentPlaylist(song.id)
                            Toast.makeText(context, "已从歌单移出", Toast.LENGTH_SHORT).show()
                        },
                        onMoveUpClick = { song ->
                            viewModel.moveSongInPlaylist(song.id, moveUp = true)
                        },
                        onMoveDownClick = { song ->
                            viewModel.moveSongInPlaylist(song.id, moveUp = false)
                        },
                        onDeleteClick = { deletingSong = it },
                        listState = detailListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    )
                }
            } else if (playlists.isEmpty()) {
                EmptyStateView(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    title = "还没有自建歌单",
                    subtitle = "点击右上角或下方按钮新建你的专属 KTV 歌单",
                    actionContent = {
                        Button(onClick = { showCreateDialog = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("新建歌单")
                        }
                    },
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
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp + bottomInset),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(playlists, key = { it.id }, contentType = { "playlist_card" }) { pl ->
                            PlaylistCard(
                                playlist = pl,
                                onClick = { viewModel.openPlaylist(pl.id) },
                                onRenameClick = { renamingPlaylist = pl },
                                onDeleteClick = { deletingPlaylist = pl }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddSongsSheet && selectedPlaylist != null) {
        val allLibrarySongs by viewModel.allLibrarySongs.collectAsStateWithLifecycle()
        val existingIds = remember(playlistSongs) { playlistSongs.mapTo(HashSet()) { it.id } }
        AddSongsToPlaylistPickerSheet(
            playlistName = selectedPlaylist!!.name,
            allSongs = allLibrarySongs,
            existingSongIds = existingIds,
            onDismiss = { showAddSongsSheet = false },
            onConfirmAdd = { selectedIds ->
                viewModel.addSongsToCurrentPlaylist(selectedIds) {
                    showAddSongsSheet = false
                    Toast.makeText(context, "已加入 ${selectedIds.size} 首曲目", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    randomCandidate?.let { candidate ->
        val canReroll = remember(candidate.id, playlistSongs) {
            playlistSongs.any { it.id != candidate.id }
        }
        RandomSongDialog(
            song = candidate,
            canReroll = canReroll,
            onReroll = {
                randomCandidate = pickNextRandomSong(playlistSongs, excludeSongId = candidate.id)
            },
            onSing = { pageNum ->
                randomCandidate = null
                viewModel.recordPlay(candidate.id)
                playbackLauncher?.openSong(context, candidate, pageNum)
                    ?: BiliPlayerLauncher.openInBilibiliClient(context, candidate, pageNum)
            },
            onDismiss = { randomCandidate = null }
        )
    }

    if (showCreateDialog) {
        PlaylistNameDialog(
            title = "新建歌单",
            initialName = "",
            confirmText = "创建",
            onDismiss = { showCreateDialog = false },
            onConfirm = { name ->
                viewModel.createPlaylist(name)
                showCreateDialog = false
                Toast.makeText(context, "已创建歌单「$name」", Toast.LENGTH_SHORT).show()
            }
        )
    }

    renamingPlaylist?.let { pl ->
        PlaylistNameDialog(
            title = "重命名歌单",
            initialName = pl.name,
            confirmText = "保存",
            onDismiss = { renamingPlaylist = null },
            onConfirm = { name ->
                viewModel.renamePlaylist(pl.id, name)
                renamingPlaylist = null
                Toast.makeText(context, "已重命名为「$name」", Toast.LENGTH_SHORT).show()
            }
        )
    }

    deletingPlaylist?.let { pl ->
        AlertDialog(
            onDismissRequest = { deletingPlaylist = null },
            title = { Text("删除歌单「${pl.name}」？") },
            text = { Text("仅删除歌单，不会移除其中的歌曲条目") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deletePlaylist(pl.id)
                        deletingPlaylist = null
                        Toast.makeText(context, "已删除歌单「${pl.name}」", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { deletingPlaylist = null }) {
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
        AddToPlaylistSheet(
            songCount = 1,
            playlists = playlists,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddSongsToPlaylistPickerSheet(
    playlistName: String,
    allSongs: List<SongItem>,
    existingSongIds: Set<Long>,
    onDismiss: () -> Unit,
    onConfirmAdd: (List<Long>) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf(emptySet<Long>()) }

    val availableSongs = remember(allSongs, existingSongIds, query) {
        val q = query.trim()
        allSongs.filter { song ->
            song.id !in existingSongIds && (
                q.isEmpty() ||
                    song.cleanSongName.contains(q, ignoreCase = true) ||
                    song.cleanArtist?.contains(q, ignoreCase = true) == true ||
                    song.minCategoryName?.contains(q, ignoreCase = true) == true
                )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "添加曲目到「$playlistName」",
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            AppSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = "搜索本地曲库中的歌名、歌手或分类"
            )
            if (availableSongs.isEmpty()) {
                Text(
                    text = if (query.isNotBlank()) "未找到匹配的可添加曲目" else "本地曲库中的歌曲均已在该歌单内",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(availableSongs, key = { it.id }, contentType = { "pick_song" }) { song ->
                        val checked = song.id in selectedIds
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (checked) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .toggleable(
                                    value = checked,
                                    role = Role.Checkbox,
                                    onValueChange = { next ->
                                        selectedIds = if (next) selectedIds + song.id else selectedIds - song.id
                                    }
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = null,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = song.cleanSongName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sub = listOfNotNull(
                                        song.cleanArtist?.takeIf { it.isNotBlank() },
                                        song.minCategoryName?.takeIf { it.isNotBlank() }
                                    ).joinToString(" · ")
                                    if (sub.isNotBlank()) {
                                        Text(
                                            text = sub,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("取消")
                }
                Button(
                    onClick = { onConfirmAdd(selectedIds.toList()) },
                    enabled = selectedIds.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("确认加入 (${selectedIds.size})")
                }
            }
        }
    }
}

private val PlaylistCardShape = RoundedCornerShape(6.dp)

@Composable
private fun PlaylistCard(
    playlist: PlaylistWithCount,
    onClick: () -> Unit,
    onRenameClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PlaylistCardShape)
            .clickable(onClick = onClick),
        shape = PlaylistCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "${playlist.songCount} 首曲目",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "歌单操作",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("重命名") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            showMenu = false
                            onRenameClick()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("删除歌单", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = {
                            showMenu = false
                            onDeleteClick()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistNameDialog(
    title: String,
    initialName: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    val trimmed = name.trim()
    val canConfirm = trimmed.isNotEmpty() && (initialName.isEmpty() || trimmed != initialName)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = { Text("例如：KTV 必唱、热场精选") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(trimmed) },
                enabled = canConfirm
            ) {
                Text(confirmText)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
