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
import com.karanavi.app.service.SyncService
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
import com.karanavi.app.ui.components.pickNextRandomSong
import com.karanavi.app.ui.util.BiliPlayerLauncher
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
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val bvidCounts by viewModel.bvidCounts.collectAsStateWithLifecycle()
    val pendingConfirmCount by viewModel.pendingConfirmCount.collectAsStateWithLifecycle()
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

    var editingSong by remember { mutableStateOf<SongItem?>(null) }
    var editingSongCategoryIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    var deletingSong by remember { mutableStateOf<SongItem?>(null) }
    var showReadOnlyEditDialog by remember { mutableStateOf(false) }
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
                        val params = viewModel.buildSyncParams()
                        if (params != null) {
                            SyncService.startSync(
                                context = context,
                                mediaId = params.mediaId,
                                apiKey = params.aiConfig.apiKey,
                                baseUrl = params.aiConfig.baseUrl,
                                model = params.aiConfig.model
                            )
                        } else {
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
                if (songs.isEmpty() && !syncState.isSyncing && !showInPlaceBiliSearch) {
                    val currentQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
                    val bottomInset = LocalBottomBarInset.current
                    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
                    EmptyStateView(
                        icon = Icons.Rounded.LibraryMusic,
                        title = if (currentQuery.isNotEmpty() || selectedFilter != QuickFilter.ALL || selectedLanguage != null) {
                            "未找到匹配曲目"
                        } else {
                            "曲库为空"
                        },
                        subtitle = if (currentQuery.isEmpty() && selectedFilter == QuickFilter.ALL && selectedLanguage == null) {
                            when {
                                folders.isEmpty() -> "点击顶部方框或右上角同步按钮新增Bilibili收藏夹"
                                isAllFoldersMode -> "当前汇总视图下暂无曲目，请切换单个收藏夹进行同步"
                                else -> "点击右上角同步按钮拉取Bilibili收藏夹"
                            }
                        } else {
                            "尝试更换搜索关键词或筛选条件"
                        },
                        actionContent = if (currentQuery.isNotBlank() && !isSelectionMode) {
                            {
                                BiliSearchPromptCard(
                                    isSearching = biliSearchState.isSearching,
                                    onSearchClick = viewModel::triggerBiliSearch
                                )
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
                            BiliPlayerLauncher.openSong(context, song, pageNum)
                        },
                        onStarClick = viewModel::toggleStarred,
                        onEditClick = { song ->
                            if (isAllFoldersMode) {
                                showReadOnlyEditDialog = true
                            } else {
                                editingSong = song
                            }
                        },
                        onAddToPlaylistClick = { song -> playlistTargetSongIds = listOf(song.id) },
                        onDeleteClick = { song ->
                            if (isAllFoldersMode) {
                                showReadOnlyEditDialog = true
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
                            end = 24.dp,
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
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )

                    CookieExpiredBannerHost(
                        viewModel = viewModel,
                        onGoSettings = onNavigateToSettings,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )

                    // 数量统计 + 重复提示 + 随机/多选工具栏在搜索区收起后精准停靠在顶栏下方
                    HomeUtilityBar(
                        songCount = songs.size,
                        pendingConfirmCount = if (!isSelectionMode && !isAllFoldersMode) pendingConfirmCount else 0,
                        isSelectionMode = isSelectionMode,
                        canToggleSelection = !isAllFoldersMode,
                        onDuplicateClick = { showDuplicateSheet = true },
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

    if (showReadOnlyEditDialog) {
        AllFoldersReadOnlyDialog(onDismiss = { showReadOnlyEditDialog = false })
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
                            "将从本地曲库永久删除所选的 ${selectedSongIds.size} 首条目、移出歌单与点歌历史，并同步从Bilibili原收藏夹移出已全选分P的视频"
                        } else {
                            "将从本地曲库中永久删除所选的 ${selectedSongIds.size} 首条目，并同步移出相关歌单与播放历史（不会影响Bilibili原收藏夹）"
                        }
                    )
                    if (canRemoveRemote) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { batchRemoveRemote = !batchRemoveRemote }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = batchRemoveRemote,
                                    onCheckedChange = { batchRemoveRemote = it },
                                    modifier = Modifier.size(34.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "同时移出Bilibili原收藏夹",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            Text(
                                text = "不会删除多P视频",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 40.dp)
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
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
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
                BiliPlayerLauncher.openSong(context, candidate, pageNum)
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
            onConfirmAddFolder = { info ->
                viewModel.confirmAddFolder(info) { params ->
                    SyncService.startSync(
                        context = context,
                        mediaId = params.mediaId,
                        apiKey = params.aiConfig.apiKey,
                        baseUrl = params.aiConfig.baseUrl,
                        model = params.aiConfig.model
                    )
                }
            },
            onConfirmAddFolders = { infos ->
                viewModel.confirmAddFolders(infos) { ids, aiConfig ->
                    SyncService.startBatchSync(
                        context = context,
                        mediaIds = ids,
                        apiKey = aiConfig.apiKey,
                        baseUrl = aiConfig.baseUrl,
                        model = aiConfig.model
                    )
                }
            },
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

@Composable
private fun HomeSearchBarSlot(
    viewModel: HomeViewModel,
    modifier: Modifier = Modifier
) {
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    AppSearchBar(
        query = searchQuery,
        onQueryChange = viewModel::onSearchQueryChanged,
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeTopAppBar(
    folders: List<FolderWithStats>,
    activeFolderId: Long,
    isAllFoldersMode: Boolean,
    isSyncing: Boolean,
    isBiliLoggedIn: Boolean,
    biliUserAvatar: String,
    onSelectFolder: (Long) -> Unit,
    onRequestAddFolder: () -> Unit,
    onRequestDeleteFolder: (FolderWithStats) -> Unit,
    onSyncClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    TopAppBar(
        windowInsets = WindowInsets(0, 0, 0, 0),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "点歌",
                    style = MaterialTheme.typography.titleLarge
                )
                FolderSwitcherBox(
                    folders = folders,
                    activeFolderId = activeFolderId,
                    onSelectFolder = onSelectFolder,
                    onRequestAddFolder = onRequestAddFolder,
                    onRequestDeleteFolder = onRequestDeleteFolder,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        },
        actions = {
            val defaultActionTint = MaterialTheme.colorScheme.onSurfaceVariant
            CastActionIconButton(defaultTint = defaultActionTint)
            if (!isAllFoldersMode) {
                IconButton(onClick = onSyncClick, enabled = !isSyncing) {
                    Icon(
                        imageVector = Icons.Outlined.Sync,
                        contentDescription = "同步收藏夹",
                        tint = if (isSyncing) MaterialTheme.colorScheme.primary else defaultActionTint,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            IconButton(onClick = onSettingsClick) {
                if (isBiliLoggedIn && biliUserAvatar.isNotBlank()) {
                    BiliAvatarImage(
                        url = biliUserAvatar,
                        contentDescription = "设置与账号",
                        placeholderIconSize = 14.dp,
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "设置",
                        tint = defaultActionTint,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background
        )
    )
}

@Composable
private fun BiliSearchPreviewHost(
    viewModel: HomeViewModel,
    allFolders: List<FolderWithStats>,
    onGoSettings: () -> Unit
) {
    val previewState by viewModel.biliPreviewState.collectAsStateWithLifecycle()
    val item = previewState.item ?: return
    val context = LocalContext.current
    val ownedFolders by viewModel.ownedFolders.collectAsStateWithLifecycle()
    val playTargetMode by viewModel.playTargetMode.collectAsStateWithLifecycle()

    BiliSearchPreviewSheet(
        item = item,
        isLoading = previewState.isLoading,
        detail = previewState.detail,
        error = previewState.error,
        isCollecting = previewState.isCollecting,
        collectedFolderIds = previewState.collectedFolderIds,
        ownedFolders = ownedFolders,
        allFolders = allFolders,
        playTargetMode = playTargetMode,
        onRetryLoad = { viewModel.openBiliPreview(item) },
        onPlayTempSong = { tempSong, pageNum ->
            viewModel.dismissBiliPreview()
            BiliPlayerLauncher.openSong(context, tempSong, pageNum)
        },
        onCollectToFolder = { mediaId ->
            viewModel.collectPreviewToFolder(mediaId) { _, msg ->
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        },
        onGoSettings = onGoSettings,
        onDismiss = viewModel::dismissBiliPreview
    )
}

@Composable
private fun CookieExpiredBannerHost(
    viewModel: HomeViewModel,
    onGoSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isExpired by viewModel.isCookieExpired.collectAsStateWithLifecycle()
    val isDismissed by viewModel.isExpiryBannerDismissed.collectAsStateWithLifecycle()
    if (!isExpired || isDismissed) return

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Bilibili登录已过期",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onGoSettings,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.height(30.dp)
            ) {
                Text(
                    text = "重新登录",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            IconButton(
                onClick = { viewModel.dismissExpiryBanner() },
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "暂不提醒",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun CastActionIconButton(
    defaultTint: androidx.compose.ui.graphics.Color
) {
    val castManager = remember { BiliPlayerLauncher.castManager } ?: return
    val isCastActiveFlow = remember(castManager) {
        castManager.castState
            .map { it.selectedDevice != null || it.isCasting }
            .distinctUntilChanged()
    }
    val isCastActive by isCastActiveFlow.collectAsStateWithLifecycle(initialValue = false)
    IconButton(onClick = { castManager.openDevicePicker() }) {
        Icon(
            imageVector = if (isCastActive) {
                Icons.Rounded.CastConnected
            } else {
                Icons.Outlined.Cast
            },
            contentDescription = "投屏设备",
            tint = if (isCastActive) {
                MaterialTheme.colorScheme.primary
            } else {
                defaultTint
            },
            modifier = Modifier.size(22.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionTopAppBar(
    selectedCount: Int,
    totalCount: Int,
    allSelected: Boolean,
    onExit: () -> Unit,
    onDeleteSelected: () -> Unit,
    onToggleSelectAll: () -> Unit
) {
    TopAppBar(
        windowInsets = WindowInsets(0, 0, 0, 0),
        navigationIcon = {
            IconButton(onClick = onExit) {
                Icon(Icons.Rounded.Close, contentDescription = "退出多选")
            }
        },
        title = {
            Text(
                text = "已选 $selectedCount / $totalCount",
                style = MaterialTheme.typography.titleLarge
            )
        },
        actions = {
            IconButton(
                onClick = onDeleteSelected,
                enabled = selectedCount > 0
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "删除已选条目",
                    tint = if (selectedCount > 0) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.error.copy(alpha = 0.38f)
                    }
                )
            }
            IconButton(onClick = onToggleSelectAll) {
                Icon(
                    imageVector = Icons.Rounded.SelectAll,
                    contentDescription = if (allSelected) "取消全选" else "全选",
                    tint = if (allSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    )
}

@Composable
private fun FilterChipStrip(
    selectedFilter: QuickFilter,
    selectedLanguage: SongLanguage?,
    sortState: SongSortState,
    onFilterSelected: (QuickFilter) -> Unit,
    onLanguageSelected: (SongLanguage?) -> Unit,
    onSortOptionSelected: (SongSortOption) -> Unit
) {
    var showLanguageMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    val isCustomSort = sortState.option != SongSortOption.FAVORITE_ORDER ||
        sortState.ascending != SongSortOption.FAVORITE_ORDER.defaultAscending

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        QuickFilter.entries.forEach { filter ->
            FilterChip(
                selected = selectedFilter == filter,
                onClick = { onFilterSelected(filter) },
                label = { Text(filter.title, style = MaterialTheme.typography.labelMedium) }
            )
        }

        Box {
            FilterChip(
                selected = selectedLanguage != null,
                onClick = { showLanguageMenu = true },
                label = {
                    Text(
                        text = selectedLanguage?.label ?: "语种",
                        style = MaterialTheme.typography.labelMedium
                    )
                },
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            )
            DropdownMenu(
                expanded = showLanguageMenu,
                onDismissRequest = { showLanguageMenu = false }
            ) {
                DropdownMenuItem(
                    text = { Text("全部语种") },
                    onClick = {
                        onLanguageSelected(null)
                        showLanguageMenu = false
                    }
                )
                SongLanguage.displayOrder.forEach { lang ->
                    DropdownMenuItem(
                        text = { Text(lang.label) },
                        onClick = {
                            onLanguageSelected(lang)
                            showLanguageMenu = false
                        }
                    )
                }
            }
        }

        Box {
            FilterChip(
                selected = isCustomSort,
                onClick = { showSortMenu = true },
                label = {
                    Text(
                        text = if (isCustomSort) {
                            "${sortState.option.title}${if (sortState.ascending) "↑" else "↓"}"
                        } else {
                            "排序"
                        },
                        style = MaterialTheme.typography.labelMedium
                    )
                },
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            )
            DropdownMenu(
                expanded = showSortMenu,
                onDismissRequest = { showSortMenu = false }
            ) {
                SongSortOption.entries.forEach { option ->
                    val isSelected = sortState.option == option
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = option.title,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        },
                        trailingIcon = if (isSelected) {
                            {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = if (sortState.ascending) "正序" else "倒序",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Icon(
                                        imageVector = if (sortState.ascending) {
                                            Icons.Rounded.ArrowUpward
                                        } else {
                                            Icons.Rounded.ArrowDownward
                                        },
                                        contentDescription = if (sortState.ascending) "正序" else "倒序",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        } else null,
                        onClick = {
                            onSortOptionSelected(option)
                            showSortMenu = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeUtilityBar(
    songCount: Int,
    pendingConfirmCount: Int,
    isSelectionMode: Boolean,
    canToggleSelection: Boolean,
    onDuplicateClick: () -> Unit,
    onRandomPlay: () -> Unit,
    onToggleSelectionMode: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "共 $songCount 首",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (pendingConfirmCount > 0) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onDuplicateClick)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Checklist,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "$pendingConfirmCount 项待确认",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }

        if (!isSelectionMode && songCount > 0) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TextButton(
                    onClick = onRandomPlay,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("随机点歌", style = MaterialTheme.typography.labelMedium)
                }

                if (canToggleSelection) {
                    TextButton(
                        onClick = onToggleSelectionMode,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Checklist,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("多选", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun BatchActionBottomBar(
    enabled: Boolean,
    onEditClick: () -> Unit,
    onAddToPlaylistClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 4.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = onAddToPlaylistClick,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("添加到歌单", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }

            Button(
                onClick = onEditClick,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.Label, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("分类 / 语言", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}
