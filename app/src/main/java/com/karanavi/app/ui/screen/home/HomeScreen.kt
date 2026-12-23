package com.karanavi.app.ui.screen.home

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.domain.model.SongLanguage
import com.karanavi.app.ui.common.LocalTabChromeController
import com.karanavi.app.ui.components.AddToPlaylistSheet
import com.karanavi.app.ui.components.AllFoldersReadOnlyDialog
import com.karanavi.app.ui.components.AppSearchBar
import com.karanavi.app.ui.components.BatchEditSheet
import com.karanavi.app.ui.components.BiliAvatarImage
import com.karanavi.app.ui.components.BiliSearchPreviewSheet
import com.karanavi.app.ui.components.BiliSearchPromptCard
import com.karanavi.app.ui.components.BiliSearchResultCard
import com.karanavi.app.ui.components.DeleteSongConfirmDialog
import com.karanavi.app.ui.components.DuplicateResolutionSheet
import com.karanavi.app.ui.components.EmptyStateView
import com.karanavi.app.ui.components.FolderManagementDialogHost
import com.karanavi.app.ui.components.FolderSwitcherBox
import com.karanavi.app.ui.components.LocalBottomBarInset
import com.karanavi.app.ui.components.RandomSongDialog
import com.karanavi.app.ui.components.SongEditSheet
import com.karanavi.app.ui.components.SongListContent
import com.karanavi.app.ui.components.SyncBanner
import com.karanavi.app.ui.components.TrashBinSheet
import com.karanavi.app.ui.components.VocalBindingRequest
import com.karanavi.app.ui.components.VocalPageBindingSheet
import com.karanavi.app.ui.components.pickNextRandomSong
import com.karanavi.app.ui.util.BiliPlayerLauncher
import com.karanavi.app.ui.util.LocalDlnaCastManager
import com.karanavi.app.ui.util.LocalSongPlaybackLauncher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onNavigateToSettings: () -> Unit,
    listState: LazyListState = rememberLazyListState(),
    scrollToTopTrigger: Int = 0,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val playbackLauncher = LocalSongPlaybackLauncher.current
    val tabChrome = LocalTabChromeController.current
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val bvidCounts by viewModel.bvidCounts.collectAsStateWithLifecycle()
    val pendingConfirmCount by viewModel.pendingConfirmCount.collectAsStateWithLifecycle()
    val trashSongsForUtility by viewModel.trashSongs.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val selectedLanguage by viewModel.selectedLanguage.collectAsStateWithLifecycle()
    val sortState by viewModel.sortState.collectAsStateWithLifecycle()
    val syncState by viewModel.syncState.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val activeFolderId by viewModel.activeFolderId.collectAsStateWithLifecycle()
    val isAllFoldersMode by viewModel.isAllFoldersMode.collectAsStateWithLifecycle()
    val isBiliLoggedIn by viewModel.isBiliLoggedIn.collectAsStateWithLifecycle()
    val biliUserAvatar by viewModel.biliUserAvatar.collectAsStateWithLifecycle()
    val isSelectionMode by viewModel.isSelectionMode.collectAsStateWithLifecycle()
    val selectedSongIds by viewModel.selectedSongIds.collectAsStateWithLifecycle()
    val biliSearchState by viewModel.biliSearchState.collectAsStateWithLifecycle()
    val isSearchQueryNotBlankFlow = remember(viewModel) {
        viewModel.searchQuery.map { it.isNotBlank() }.distinctUntilChanged()
    }
    val isSearchQueryNotBlank by isSearchQueryNotBlankFlow.collectAsStateWithLifecycle(initialValue = false)

    LaunchedEffect(tabChrome, listState, isSelectionMode) {
        tabChrome?.reportActiveListState(listState)
        tabChrome?.setBottomBarSuppressed(isSelectionMode)
    }

    var editingSong by remember { mutableStateOf<SongItem?>(null) }
    var editingSongCategoryIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    var vocalBindingRequest by remember { mutableStateOf<VocalBindingRequest?>(null) }
    var deletingSong by remember { mutableStateOf<SongItem?>(null) }
    var readOnlyTargetSong by remember { mutableStateOf<SongItem?>(null) }
    var playlistTargetSongIds by remember { mutableStateOf<List<Long>?>(null) }
    var showBatchEditSheet by remember { mutableStateOf(false) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }
    var showDuplicateSheet by remember { mutableStateOf(false) }
    var showTrashSheet by remember { mutableStateOf(false) }
    var showAddFolderDialog by remember { mutableStateOf(false) }
    var deletingFolder by remember { mutableStateOf<FolderWithStats?>(null) }
    var randomCandidate by remember { mutableStateOf<SongItem?>(null) }

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var collapsibleHeightPx by remember { mutableFloatStateOf(0f) }
    var totalOverlayHeaderHeightPx by remember { mutableFloatStateOf(0f) }
    var headerOffsetPx by remember { mutableFloatStateOf(0f) }
    val snapJobRef = remember { object { var job: Job? = null } }

    fun animateHeaderOffsetTo(target: Float) {
        snapJobRef.job?.cancel()
        snapJobRef.job = scope.launch {
            animate(initialValue = headerOffsetPx, targetValue = target) { value, _ ->
                headerOffsetPx = value
            }
        }
    }

    LaunchedEffect(editingSong?.id) {
        editingSongCategoryIds = editingSong?.let { viewModel.getCategoryIdsForSong(it.id) } ?: emptyList()
    }

    LaunchedEffect(isSelectionMode) {
        if (isSelectionMode) {
            snapJobRef.job?.cancel()
            headerOffsetPx = 0f
        }
    }

    LaunchedEffect(songs.size) {
        if (!listState.canScrollForward && !listState.canScrollBackward) {
            snapJobRef.job?.cancel()
            headerOffsetPx = 0f
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.canScrollBackward }
            .distinctUntilChanged()
            .collect { canScrollBack ->
                if (!canScrollBack && headerOffsetPx < 0f) {
                    animateHeaderOffsetTo(0f)
                }
            }
    }

    var lastObservedFolderId by rememberSaveable { mutableLongStateOf(activeFolderId) }
    LaunchedEffect(activeFolderId) {
        if (activeFolderId != lastObservedFolderId) {
            lastObservedFolderId = activeFolderId
            snapJobRef.job?.cancel()
            headerOffsetPx = 0f
            listState.scrollToItem(0)
        }
    }

    var lastObservedSortState by remember { mutableStateOf(sortState) }
    LaunchedEffect(sortState) {
        if (sortState != lastObservedSortState) {
            lastObservedSortState = sortState
            if (songs.isNotEmpty()) {
                listState.scrollToItem(0)
            }
        }
    }

    var lastHandledScrollTrigger by rememberSaveable { mutableIntStateOf(scrollToTopTrigger) }
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > lastHandledScrollTrigger) {
            lastHandledScrollTrigger = scrollToTopTrigger
            animateHeaderOffsetTo(0f)
            if (songs.isNotEmpty()) {
                listState.animateScrollToItem(0)
            }
        }
    }

    val headerCollapseConnection = remember(listState, isSelectionMode) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val maxH = collapsibleHeightPx
                if (isSelectionMode || maxH <= 0f) return Offset.Zero
                val delta = available.y
                if (delta == 0f) return Offset.Zero
                if (delta < 0f && !listState.canScrollForward && headerOffsetPx >= 0f) {
                    return Offset.Zero
                }
                val newOffset = (headerOffsetPx + delta).coerceIn(-maxH, 0f)
                if (newOffset != headerOffsetPx) {
                    snapJobRef.job?.cancel()
                    headerOffsetPx = newOffset
                }
                // 不截断列表滚动，令列表与绘制层位移保持 1:1 同步且零每帧 LazyColumn 重测
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val maxH = collapsibleHeightPx
                if (!isSelectionMode && maxH > 0f &&
                    headerOffsetPx < 0f && headerOffsetPx > -maxH
                ) {
                    val target = if (headerOffsetPx < -maxH * 0.5f && listState.canScrollForward) {
                        -maxH
                    } else {
                        0f
                    }
                    animateHeaderOffsetTo(target)
                }
                return Velocity.Zero
            }
        }
    }

    BackHandler(enabled = isSelectionMode) {
        viewModel.exitSelectionMode()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            AnimatedVisibility(visible = isSelectionMode) {
                BatchActionBottomBar(
                    enabled = selectedSongIds.isNotEmpty(),
                    onEditClick = { showBatchEditSheet = true },
                    onAddToPlaylistClick = {
                        playlistTargetSongIds = selectedSongIds.toList()
                    }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .nestedScroll(headerCollapseConnection)
        ) {
            if (isSelectionMode) {
                SelectionTopAppBar(
                    selectedCount = selectedSongIds.size,
                    totalCount = songs.size,
                    allSelected = songs.isNotEmpty() && selectedSongIds.size == songs.size,
                    onExit = { viewModel.exitSelectionMode() },
                    onDeleteSelected = { showBatchDeleteConfirm = true },
                    onToggleSelectAll = {
                        if (songs.isNotEmpty() && selectedSongIds.size == songs.size) {
                            viewModel.clearSelection()
                        } else {
                            viewModel.selectAllDisplayed(songs.map { it.id })
                        }
                    }
                )
            } else {
                // 顶栏保持常驻，与分类/歌单页锚点对齐；搜索框与筛选条在下方叠加容器内纯绘制层折叠
                HomeTopAppBar(
                    folders = folders,
                    activeFolderId = activeFolderId,
                    isAllFoldersMode = isAllFoldersMode,
                    isSyncing = syncState.isSyncing,
                    isBiliLoggedIn = isBiliLoggedIn,
                    biliUserAvatar = biliUserAvatar,
                    onSelectFolder = viewModel::selectFolder,
                    onRequestAddFolder = { showAddFolderDialog = true },
                    onRequestDeleteFolder = { deletingFolder = it },
                    onSyncClick = {
                        if (!viewModel.startActiveFolderSync()) {
                            showAddFolderDialog = true
                        }
                    },
                    onSettingsClick = onNavigateToSettings
                )
            }

            val topContentInsetDp = with(density) { totalOverlayHeaderHeightPx.toDp() }
            val pinnedUtilityBarDp = with(density) {
                (if (isSelectionMode) totalOverlayHeaderHeightPx else totalOverlayHeaderHeightPx - collapsibleHeightPx)
                    .coerceAtLeast(0f)
                    .toDp()
            }

            val showInPlaceBiliSearch = isSearchQueryNotBlank &&
                !isSelectionMode &&
                (biliSearchState.isSearching || biliSearchState.hasSearched)

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
            ) {
                if (songs.isEmpty() && syncState.isSyncing && !showInPlaceBiliSearch) {
                    val bottomInset = LocalBottomBarInset.current
                    EmptyStateView(
                        icon = Icons.Outlined.Sync,
                        title = "正在同步收藏夹曲库...",
                        subtitle = syncState.message.ifBlank { "请稍候，同步完成后曲目将自动展示" },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = topContentInsetDp, bottom = bottomInset)
                    )
                } else if (songs.isEmpty() && !syncState.isSyncing && !showInPlaceBiliSearch) {
                    val currentQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
                    val bottomInset = LocalBottomBarInset.current
                    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
                    val hasActiveFilters = currentQuery.isNotEmpty() || selectedFilter != QuickFilter.ALL || selectedLanguage != null
                    EmptyStateView(
                        icon = Icons.Rounded.LibraryMusic,
                        title = if (hasActiveFilters) {
                            "未找到匹配曲目"
                        } else {
                            "曲库为空"
                        },
                        subtitle = if (!hasActiveFilters) {
                            when {
                                folders.isEmpty() -> "点击顶部方框或右上角同步按钮新增Bilibili收藏夹"
                                isAllFoldersMode -> "当前汇总视图下暂无曲目，可点击右上角同步全部收藏夹"
                                else -> "点击右上角同步按钮拉取Bilibili收藏夹"
                            }
                        } else {
                            "尝试更换搜索关键词或重置筛选条件"
                        },
                        actionContent = if (hasActiveFilters && !isSelectionMode) {
                            {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(onClick = viewModel::resetFilters) {
                                        Text("重置筛选")
                                    }
                                    if (currentQuery.isNotBlank()) {
                                        BiliSearchPromptCard(
                                            isSearching = biliSearchState.isSearching,
                                            onSearchClick = viewModel::triggerBiliSearch
                                        )
                                    }
                                }
                            }
                        } else null,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                top = topContentInsetDp,
                                bottom = imeBottom.coerceAtLeast(bottomInset)
                            )
                    )
                } else {
                    val biliSearchFooter: (LazyListScope.() -> Unit)? = if (isSearchQueryNotBlank && !isSelectionMode) {
                        {
                            if (!showInPlaceBiliSearch) {
                                item(key = "bili_search_prompt", contentType = "bili_search_prompt") {
                                    BiliSearchPromptCard(
                                        isSearching = biliSearchState.isSearching,
                                        onSearchClick = viewModel::triggerBiliSearch,
                                        modifier = Modifier.padding(top = 6.dp)
                                    )
                                }
                            } else {
                                item(key = "bili_search_header", contentType = "bili_search_header") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = if (songs.isEmpty()) 2.dp else 10.dp, bottom = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = when {
                                                biliSearchState.isSearching -> "Bilibili伴奏搜索"
                                                biliSearchState.error != null -> "Bilibili伴奏搜索失败"
                                                else -> "Bilibili伴奏搜索结果（${biliSearchState.results.size} 条）"
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        TextButton(
                                            onClick = viewModel::clearBiliSearch,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                            modifier = Modifier.height(30.dp)
                                        ) {
                                            Text("收起", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                                when {
                                    biliSearchState.isSearching -> {
                                        item(key = "bili_search_loading", contentType = "bili_search_status") {
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(16.dp),
                                                    horizontalArrangement = Arrangement.Center,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    androidx.compose.material3.CircularProgressIndicator(
                                                        strokeWidth = 2.dp,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text(
                                                        text = "正在搜索...",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    biliSearchState.error != null -> {
                                        item(key = "bili_search_error", contentType = "bili_search_status") {
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = MaterialTheme.colorScheme.errorContainer,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        text = biliSearchState.error!!,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    TextButton(onClick = viewModel::triggerBiliSearch) {
                                                        Text("重试", color = MaterialTheme.colorScheme.onErrorContainer)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    biliSearchState.results.isEmpty() -> {
                                        item(key = "bili_search_empty", contentType = "bili_search_status") {
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = "Bilibili暂未搜索到相关伴奏，可尝试精简关键词后重试",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(14.dp)
                                                )
                                            }
                                        }
                                    }
                                    else -> {
                                        items(
                                            items = biliSearchState.results,
                                            key = { "bili_search_${it.bvid}" },
                                            contentType = { "bili_search_item" }
                                        ) { searchItem ->
                                            BiliSearchResultCard(
                                                item = searchItem,
                                                onClick = { viewModel.openBiliPreview(searchItem) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else null

                    SongListContent(
                        songs = songs,
                        onPlaySong = { song, pageNum ->
                            viewModel.recordPlay(song.id)
                            playbackLauncher?.openSong(context, song, pageNum)
                                ?: BiliPlayerLauncher.openInBilibiliClient(context, song, pageNum)
                        },
                        onStarClick = viewModel::toggleStarred,
                        onEditClick = { song ->
                            if (isAllFoldersMode) {
                                readOnlyTargetSong = song
                            } else {
                                editingSong = song
                            }
                        },
                        onBindVocalPages = { song, initialTrack ->
                            if (isAllFoldersMode) {
                                readOnlyTargetSong = song
                            } else {
                                vocalBindingRequest = VocalBindingRequest(song, initialTrack)
                            }
                        },
                        onAddToPlaylistClick = { song -> playlistTargetSongIds = listOf(song.id) },
                        onDeleteClick = { song ->
                            if (isAllFoldersMode) {
                                readOnlyTargetSong = song
                            } else {
                                deletingSong = song
                            }
                        },
                        allowEdit = true,
                        isSelectionMode = isSelectionMode,
                        selectedSongIds = selectedSongIds,
                        onToggleSelect = viewModel::toggleSongSelection,
                        bvidCounts = bvidCounts,
                        onSelectAllParts = { bvid ->
                            val count = viewModel.selectAllPartsForBvid(bvid, songs)
                            Toast.makeText(context, "已全选该视频的 $count 个分P", Toast.LENGTH_SHORT).show()
                        },
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = topContentInsetDp + 8.dp,
                            bottom = 8.dp
                        ),
                        scrollbarTopPadding = pinnedUtilityBarDp,
                        listState = listState,
                        footerContent = biliSearchFooter,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // 折叠头部叠加层：滚动时仅在 graphicsLayer 改变 translationY，避免每帧触发布局重测
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopStart)
                        .graphicsLayer {
                            translationY = if (isSelectionMode) 0f else headerOffsetPx
                        }
                        .background(MaterialTheme.colorScheme.background)
                        .onSizeChanged { size ->
                            val h = size.height.toFloat()
                            if (h != totalOverlayHeaderHeightPx) {
                                totalOverlayHeaderHeightPx = h
                            }
                        }
                ) {
                    if (!isSelectionMode) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onSizeChanged { size ->
                                    val h = size.height.toFloat()
                                    if (h != collapsibleHeightPx) {
                                        collapsibleHeightPx = h
                                    }
                                }
                        ) {
                            HomeSearchBarSlot(
                                viewModel = viewModel,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            FilterChipStrip(
                                selectedFilter = selectedFilter,
                                selectedLanguage = selectedLanguage,
                                sortState = sortState,
                                onFilterSelected = viewModel::onFilterSelected,
                                onLanguageSelected = viewModel::onLanguageSelected,
                                onSortOptionSelected = viewModel::onSortOptionSelected
                            )
                        }
                    }

                    SyncBanner(
                        syncState = syncState,
                        onDismiss = { viewModel.dismissSyncFeedback() },
                        onCancel = { viewModel.cancelSync() },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )

                    CookieExpiredBannerHost(
                        viewModel = viewModel,
                        onGoSettings = onNavigateToSettings,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )

                    // 数量统计 + 重复提示/回收站 + 搜B站/随机/多选工具栏
                    HomeUtilityBar(
                        songCount = songs.size,
                        pendingConfirmCount = if (!isSelectionMode && !isAllFoldersMode) pendingConfirmCount else 0,
                        trashCount = if (!isSelectionMode && !isAllFoldersMode) trashSongsForUtility.size else 0,
                        isSelectionMode = isSelectionMode,
                        canToggleSelection = !isAllFoldersMode,
                        showQuickBiliSearch = isSearchQueryNotBlank && !showInPlaceBiliSearch,
                        onDuplicateClick = { showDuplicateSheet = true },
                        onTrashClick = { showTrashSheet = true },
                        onQuickBiliSearch = viewModel::triggerBiliSearch,
                        onRandomPlay = {
                            val picked = pickNextRandomSong(songs)
                            if (picked != null) {
                                randomCandidate = picked
                            } else {
                                Toast.makeText(context, "当前列表暂无可选曲目", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onToggleSelectionMode = { viewModel.toggleSelectionMode() }
                    )
                }
            }
        }
    }

    readOnlyTargetSong?.let { targetSong ->
        val ownerFolder = remember(targetSong.mediaId, folders) {
            folders.firstOrNull { it.mediaId == targetSong.mediaId }
        }
        AllFoldersReadOnlyDialog(
            targetFolderTitle = ownerFolder?.title?.ifBlank { "ml${targetSong.mediaId}" },
            onSwitchToTargetFolder = if (targetSong.mediaId > 0L) {
                {
                    viewModel.selectFolder(targetSong.mediaId)
                    Toast.makeText(context, "已切换至所属收藏夹", Toast.LENGTH_SHORT).show()
                }
            } else null,
            onDismiss = { readOnlyTargetSong = null }
        )
    }

    BiliSearchPreviewHost(
        viewModel = viewModel,
        allFolders = folders,
        onGoSettings = onNavigateToSettings
    )

    deletingSong?.let { song ->
        val canRemoveRemote by viewModel.canModifyActiveRemoteFolder.collectAsStateWithLifecycle()
        var hasOtherParts by remember(song.id) { mutableStateOf(false) }
        LaunchedEffect(song.id, canRemoveRemote) {
            hasOtherParts = if (canRemoveRemote) {
                viewModel.hasOtherActivePartsInSameVideo(song)
            } else {
                false
            }
        }
        DeleteSongConfirmDialog(
            songName = song.cleanSongName,
            canRemoveFromRemote = canRemoveRemote,
            hasOtherPartsInSameVideo = hasOtherParts,
            onConfirmWithRemote = { removeRemote ->
                viewModel.deleteSong(song, removeFromRemote = removeRemote) { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
                deletingSong = null
            },
            onDismiss = { deletingSong = null }
        )
    }

    if (showBatchDeleteConfirm && selectedSongIds.isNotEmpty()) {
        val canRemoveRemote by viewModel.canModifyActiveRemoteFolder.collectAsStateWithLifecycle()
        var batchRemoveRemote by remember(showBatchDeleteConfirm) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            title = { Text("删除已选的 ${selectedSongIds.size} 首曲目？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (batchRemoveRemote && canRemoveRemote) {
                            "将从本地曲库删除所选的 ${selectedSongIds.size} 首条目、移出歌单与点歌历史，并同步从Bilibili原收藏夹移出已全选所有有效分P的视频"
                        } else {
                            "将从本地曲库中删除所选的 ${selectedSongIds.size} 首条目，并同步移出相关歌单与播放历史（不会影响Bilibili原收藏夹）"
                        }
                    )
                    if (canRemoveRemote) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { batchRemoveRemote = !batchRemoveRemote }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = batchRemoveRemote,
                                    onCheckedChange = null,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "同时移出Bilibili原收藏夹",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            Text(
                                text = "多P视频仅在全部有效分P均被选中时才会移出原收藏夹，仅删除部分分P时会自动跳过",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 34.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val shouldRemote = canRemoveRemote && batchRemoveRemote
                        viewModel.batchDeleteSelectedSongs(removeFromRemote = shouldRemote) { msg ->
                            showBatchDeleteConfirm = false
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("确认删除")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showBatchDeleteConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }

    editingSong?.let { song ->
        val allCategories by viewModel.allCategories.collectAsStateWithLifecycle()
        SongEditSheet(
            song = song,
            availableCategories = allCategories,
            initialCategoryIds = editingSongCategoryIds,
            onDismiss = { editingSong = null },
            onCreateCategory = viewModel::createCategory,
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

    if (showBatchEditSheet) {
        val allCategories by viewModel.allCategories.collectAsStateWithLifecycle()
        BatchEditSheet(
            selectedCount = selectedSongIds.size,
            availableCategories = allCategories,
            onDismiss = { showBatchEditSheet = false },
            onCreateCategory = viewModel::createCategory,
            onApply = { categoryIds, replaceCategories, language ->
                viewModel.batchUpdateCategoriesAndLanguage(
                    categoryIds = categoryIds,
                    replaceCategories = replaceCategories,
                    language = language
                ) {
                    showBatchEditSheet = false
                    Toast.makeText(context, "批量修改已应用", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    playlistTargetSongIds?.let { targetIds ->
        val allPlaylists by viewModel.allPlaylists.collectAsStateWithLifecycle()
        AddToPlaylistSheet(
            songCount = targetIds.size,
            playlists = allPlaylists,
            onDismiss = { playlistTargetSongIds = null },
            onSelectPlaylist = { playlist ->
                viewModel.addSongsToPlaylist(playlist.id, targetIds) {
                    playlistTargetSongIds = null
                    if (isSelectionMode) viewModel.exitSelectionMode()
                    Toast.makeText(context, "已加入「${playlist.name}」", Toast.LENGTH_SHORT).show()
                }
            },
            onCreateAndAdd = { name ->
                viewModel.createPlaylistAndAddSongs(name, targetIds) {
                    playlistTargetSongIds = null
                    if (isSelectionMode) viewModel.exitSelectionMode()
                    Toast.makeText(context, "已创建「$name」并加入曲目", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    if (showDuplicateSheet) {
        val duplicateSongs by viewModel.duplicateSongs.collectAsStateWithLifecycle()
        val pendingRemovalVideos by viewModel.pendingRemovalVideos.collectAsStateWithLifecycle()
        val trashSongs by viewModel.trashSongs.collectAsStateWithLifecycle()
        val canRemoveRemote by viewModel.canModifyActiveRemoteFolder.collectAsStateWithLifecycle()
        DuplicateResolutionSheet(
            duplicateSongs = duplicateSongs,
            pendingRemovalVideos = pendingRemovalVideos,
            trashCount = trashSongs.size,
            canRemoveFromRemote = canRemoveRemote,
            onOpenTrash = {
                showDuplicateSheet = false
                showTrashSheet = true
            },
            onDismiss = { showDuplicateSheet = false },
            onOpenInBilibili = { song, pageNum ->
                BiliPlayerLauncher.openInBilibiliClient(context, song, pageNum)
            },
            onResolveGroup = { keepIds, discardIds, removeRemote ->
                viewModel.resolveDuplicateGroup(keepIds, discardIds, removeFromRemote = removeRemote) { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onIgnoreAll = {
                viewModel.confirmKeepAllPendingItems {
                    showDuplicateSheet = false
                    Toast.makeText(context, "已保留当前全部待确认条目", Toast.LENGTH_SHORT).show()
                }
            },
            onKeepPendingVideo = { bvid ->
                viewModel.keepPendingRemovalVideo(bvid) {
                    Toast.makeText(context, "已确认保留在本地曲库", Toast.LENGTH_SHORT).show()
                }
            },
            onRemovePendingVideo = { bvid, removeRemote ->
                viewModel.removePendingRemovalVideo(bvid, removeFromRemote = removeRemote) { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    if (showTrashSheet) {
        val trashSongs by viewModel.trashSongs.collectAsStateWithLifecycle()
        val activeFolderTitle = folders.firstOrNull { it.mediaId == activeFolderId }?.title?.ifBlank { "收藏夹ml$activeFolderId" }
            ?: "当前收藏夹"
        TrashBinSheet(
            folderTitle = activeFolderTitle,
            trashSongs = trashSongs,
            onDismiss = { showTrashSheet = false },
            onRestoreSong = { song ->
                viewModel.restoreTrashSong(song.id) {
                    Toast.makeText(context, "已恢复「${song.cleanSongName}」", Toast.LENGTH_SHORT).show()
                }
            },
            onRestoreAll = {
                viewModel.restoreAllTrashSongs {
                    Toast.makeText(context, "已恢复当前收藏夹回收站全部曲目", Toast.LENGTH_SHORT).show()
                }
            },
            onAllowResyncSong = { song ->
                viewModel.allowResyncTrashSong(song.id) {
                    Toast.makeText(context, "已解除屏蔽，下次同步可重新拉取「${song.cleanSongName}」", Toast.LENGTH_SHORT).show()
                }
            },
            onAllowResyncAll = {
                viewModel.allowResyncAllTrashSongs {
                    Toast.makeText(context, "已清空回收站，下次同步可重新拉取", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    randomCandidate?.let { candidate ->
        val canReroll = remember(candidate.id, songs) {
            songs.any { it.id != candidate.id }
        }
        RandomSongDialog(
            song = candidate,
            canReroll = canReroll,
            onReroll = {
                randomCandidate = pickNextRandomSong(songs, excludeSongId = candidate.id)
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

    if (showAddFolderDialog || deletingFolder != null) {
        val folderPreviewState by viewModel.folderPreviewState.collectAsStateWithLifecycle()
        val accountFoldersState by viewModel.accountFoldersState.collectAsStateWithLifecycle()
        FolderManagementDialogHost(
            showAddDialog = showAddFolderDialog,
            deletingFolder = deletingFolder,
            folders = folders,
            previewState = folderPreviewState,
            isBiliLoggedIn = isBiliLoggedIn,
            accountFoldersState = accountFoldersState,
            onLoadAccountFolders = viewModel::loadAccountFolders,
            onFetchPreview = viewModel::fetchFolderPreview,
            onResetPreview = viewModel::resetFolderPreview,
            onConfirmAddFolder = viewModel::confirmAddFolderAndSync,
            onConfirmAddFolders = viewModel::confirmAddFoldersAndSync,
            onDeleteFolder = { folder, deletePlaylistsAndHistory ->
                viewModel.deleteFolder(folder.mediaId, deletePlaylistsAndHistory)
                val suffix = if (deletePlaylistsAndHistory) "并已清理关联歌单与历史" else "（已保留歌单与历史）"
                Toast.makeText(context, "已移除收藏夹「${folder.title}」$suffix", Toast.LENGTH_SHORT).show()
            },
            onDismissAdd = { showAddFolderDialog = false },
            onDismissDelete = { deletingFolder = null }
        )
    }
}
