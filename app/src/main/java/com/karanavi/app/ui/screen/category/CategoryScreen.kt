package com.karanavi.app.ui.screen.category

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.karanavi.app.data.db.dao.CategoryWithCount
import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.ui.common.CategoryDisplayEntry
import com.karanavi.app.ui.common.LocalTabChromeController
import com.karanavi.app.ui.common.sortSubCategoriesForParent
import com.karanavi.app.ui.components.AddToPlaylistSheet
import com.karanavi.app.ui.components.AllFoldersReadOnlyDialog
import com.karanavi.app.ui.components.CastTopBarIconButton
import com.karanavi.app.ui.components.DeleteSongConfirmDialog
import com.karanavi.app.ui.components.EmptyStateView
import com.karanavi.app.ui.components.FolderManagementDialogHost
import com.karanavi.app.ui.components.FolderSwitcherBox
import com.karanavi.app.ui.components.LocalBottomBarInset
import com.karanavi.app.ui.components.RandomSongDialog
import com.karanavi.app.ui.components.ScrollableListWithScrollbar
import com.karanavi.app.ui.components.SongEditSheet
import com.karanavi.app.ui.components.SongListContent
import com.karanavi.app.ui.components.SubScreenTopBar
import com.karanavi.app.ui.components.pickNextRandomSong
import com.karanavi.app.ui.util.AppTransitions
import com.karanavi.app.ui.util.BiliPlayerLauncher
import com.karanavi.app.ui.util.LocalSongPlaybackLauncher

private sealed interface CategoryDetailTarget {
    val key: String

    data object None : CategoryDetailTarget {
        override val key: String = "none"
    }

    data class IpCategory(val category: CategoryWithCount) : CategoryDetailTarget {
        override val key: String = "cat_${category.id}"
    }

    data class Artist(val artistKey: String, val fallbackTitle: String) : CategoryDetailTarget {
        override val key: String = "artist_$artistKey"
    }

    data object Uncategorized : CategoryDetailTarget {
        override val key: String = "uncat"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryScreen(
    viewModel: CategoryViewModel,
    treeListState: LazyListState = rememberLazyListState(),
    mergeListState: LazyListState = rememberLazyListState(),
    detailListState: LazyListState = rememberLazyListState(),
    scrollToTopTrigger: Int = 0,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val playbackLauncher = LocalSongPlaybackLauncher.current
    val tabChrome = LocalTabChromeController.current

    val categoriesWithCount by viewModel.categoriesWithCount.collectAsStateWithLifecycle()
    val categoryOverview by viewModel.categoryOverview.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val selectedArtistKey by viewModel.selectedArtistKey.collectAsStateWithLifecycle()
    val selectedArtistTitle by viewModel.selectedArtistTitle.collectAsStateWithLifecycle()
    val viewingUncategorized by viewModel.viewingUncategorized.collectAsStateWithLifecycle()
    val selectedCategorySongs by viewModel.selectedCategorySongs.collectAsStateWithLifecycle()
    val expandedCategoryIds by viewModel.expandedCategoryIds.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val activeFolderId by viewModel.activeFolderId.collectAsStateWithLifecycle()
    val isAllFoldersMode by viewModel.isAllFoldersMode.collectAsStateWithLifecycle()

    LaunchedEffect(activeFolderId) {
        viewModel.onCategoryScreenFolderVisible(activeFolderId)
    }

    var isMergeMode by remember { mutableStateOf(false) }
    var mergeSelectedIds by remember { mutableStateOf(emptySet<Long>()) }
    var showMergeDialog by remember { mutableStateOf(false) }
    var showAddFolderDialog by remember { mutableStateOf(false) }
    var deletingFolder by remember { mutableStateOf<FolderWithStats?>(null) }

    LaunchedEffect(isAllFoldersMode) {
        if (isAllFoldersMode) {
            isMergeMode = false
            mergeSelectedIds = emptySet()
            showMergeDialog = false
        }
    }

    var editingSong by remember { mutableStateOf<SongItem?>(null) }
    var editingSongCatIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    var addToPlaylistSong by remember { mutableStateOf<SongItem?>(null) }
    var deletingSong by remember { mutableStateOf<SongItem?>(null) }
    var renamingIpCategory by remember { mutableStateOf<CategoryWithCount?>(null) }
    var renamingArtistCategory by remember { mutableStateOf<CategoryDisplayEntry.ArtistCategory?>(null) }
    var showReadOnlyEditDialog by remember { mutableStateOf(false) }
    var readOnlyTargetFolderId by remember { mutableStateOf<Long?>(null) }
    var randomCandidate by remember { mutableStateOf<SongItem?>(null) }

    if (showReadOnlyEditDialog) {
        val targetFolder = remember(readOnlyTargetFolderId, folders) {
            readOnlyTargetFolderId?.let { id -> folders.firstOrNull { it.mediaId == id } }
        }
        AllFoldersReadOnlyDialog(
            targetFolderTitle = targetFolder?.title?.ifBlank { "ml${targetFolder.mediaId}" },
            onSwitchToTargetFolder = targetFolder?.let { folder ->
                {
                    viewModel.selectFolder(folder.mediaId)
                    Toast.makeText(context, "已切换至「${folder.title}」", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = {
                showReadOnlyEditDialog = false
                readOnlyTargetFolderId = null
            }
        )
    }

    deletingSong?.let { song ->
        val canRemoveRemote = remember(song.id, folders) { viewModel.canModifyRemoteFolderForSong(song) }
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

    LaunchedEffect(editingSong?.id) {
        editingSongCatIds = editingSong?.let { viewModel.getCategoryIdsForSong(it.id) } ?: emptyList()
    }

    val detailTarget: CategoryDetailTarget = when {
        viewingUncategorized -> CategoryDetailTarget.Uncategorized
        selectedCategory != null -> CategoryDetailTarget.IpCategory(selectedCategory!!)
        selectedArtistKey != null -> CategoryDetailTarget.Artist(selectedArtistKey!!, selectedArtistTitle)
        else -> CategoryDetailTarget.None
    }
    val isInDetail = detailTarget != CategoryDetailTarget.None

    LaunchedEffect(tabChrome, isInDetail, isMergeMode) {
        val activeState = when {
            isInDetail -> detailListState
            isMergeMode -> mergeListState
            else -> treeListState
        }
        tabChrome?.reportActiveListState(activeState, resetBottomBar = true)
        tabChrome?.setBottomBarSuppressed(!isInDetail && isMergeMode)
    }

    // 仅在真正切换到不同的子页面时归零列表；从其他底部 Tab 切回时保持原滚动进度
    var lastObservedDetailKey by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(detailTarget.key) {
        val activeKey = if (detailTarget == CategoryDetailTarget.None) null else detailTarget.key
        if (activeKey != null && activeKey != lastObservedDetailKey) {
            detailListState.scrollToItem(0)
        }
        lastObservedDetailKey = activeKey
    }

    // 使用非状态对象保存退场动画期间的歌曲快照，避免每次列表更新触发二次重组
    val lastDetailSongsHolder = remember { object { var songs: List<SongItem> = emptyList() } }
    val currentDetailSongs = when (detailTarget) {
        CategoryDetailTarget.None -> emptyList()
        CategoryDetailTarget.Uncategorized -> categoryOverview.remainingUncategorized
        is CategoryDetailTarget.IpCategory -> selectedCategorySongs
        is CategoryDetailTarget.Artist -> categoryOverview.artistBuckets[detailTarget.artistKey]?.songs.orEmpty()
    }
    if (detailTarget != CategoryDetailTarget.None) {
        lastDetailSongsHolder.songs = currentDetailSongs
    }

    var lastHandledScrollTrigger by rememberSaveable { mutableIntStateOf(scrollToTopTrigger) }
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > lastHandledScrollTrigger) {
            lastHandledScrollTrigger = scrollToTopTrigger
            when {
                isInDetail -> detailListState.animateScrollToItem(0)
                isMergeMode -> mergeListState.animateScrollToItem(0)
                else -> treeListState.animateScrollToItem(0)
            }
        }
    }

    BackHandler(enabled = isInDetail || isMergeMode) {
        when {
            isInDetail -> viewModel.navigateBackFromDetail()
            isMergeMode -> {
                isMergeMode = false
                mergeSelectedIds = emptySet()
            }
        }
    }

    AnimatedContent(
        targetState = detailTarget,
        contentKey = { it == CategoryDetailTarget.None },
        transitionSpec = {
            AppTransitions.drillDown(forward = targetState != CategoryDetailTarget.None)
        },
        modifier = modifier.fillMaxSize(),
        label = "categoryDetailTransition"
    ) { target ->
        val bottomInset = LocalBottomBarInset.current
        if (target != CategoryDetailTarget.None) {
            val activeTitle = when (target) {
                CategoryDetailTarget.Uncategorized -> "未分类"
                is CategoryDetailTarget.IpCategory -> target.category.name
                is CategoryDetailTarget.Artist -> categoryOverview.artistBuckets[target.artistKey]?.artistName ?: target.fallbackTitle
                CategoryDetailTarget.None -> ""
            }
            val activeSongs = if (detailTarget == CategoryDetailTarget.None) {
                lastDetailSongsHolder.songs
            } else {
                when (target) {
                    CategoryDetailTarget.Uncategorized -> categoryOverview.remainingUncategorized
                    is CategoryDetailTarget.IpCategory -> selectedCategorySongs
                    is CategoryDetailTarget.Artist -> categoryOverview.artistBuckets[target.artistKey]?.songs.orEmpty()
                    CategoryDetailTarget.None -> emptyList()
                }
            }

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    SubScreenTopBar(
                        title = activeTitle,
                        subtitle = "${activeSongs.size} 首曲目",
                        onBack = viewModel::navigateBackFromDetail,
                        windowInsets = WindowInsets(0, 0, 0, 0),
                        actions = {
                            if (activeSongs.isNotEmpty()) {
                                IconButton(onClick = {
                                    randomCandidate = pickNextRandomSong(activeSongs)
                                }) {
                                    Icon(Icons.Rounded.Shuffle, contentDescription = "分类内随机点歌")
                                }
                            }
                            CastTopBarIconButton()
                        }
                    )
                }
            ) { innerPadding ->
                if (activeSongs.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.Rounded.Category,
                        title = "该分类下暂无歌曲",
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
                        onEditClick = { song ->
                            if (isAllFoldersMode) {
                                readOnlyTargetFolderId = song.mediaId
                                showReadOnlyEditDialog = true
                            } else {
                                editingSong = song
                            }
                        },
                        onAddToPlaylistClick = { addToPlaylistSong = it },
                        onDeleteClick = { song ->
                            if (isAllFoldersMode) {
                                readOnlyTargetFolderId = song.mediaId
                                showReadOnlyEditDialog = true
                            } else {
                                deletingSong = song
                            }
                        },
                        allowEdit = true,
                        listState = detailListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    )
                }
            }
        } else {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    TopAppBar(
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("分类", style = MaterialTheme.typography.titleLarge)
                                FolderSwitcherBox(
                                    folders = folders,
                                    activeFolderId = activeFolderId,
                                    onSelectFolder = viewModel::selectFolder,
                                    onRequestAddFolder = { showAddFolderDialog = true },
                                    onRequestDeleteFolder = { deletingFolder = it },
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                        },
                        windowInsets = WindowInsets(0, 0, 0, 0),
                        actions = {
                            if (!isMergeMode) {
                                CastTopBarIconButton()
                            }
                            if (!isAllFoldersMode && categoriesWithCount.size >= 2) {
                                if (isMergeMode) {
                                    TextButton(
                                        onClick = {
                                            isMergeMode = false
                                            mergeSelectedIds = emptySet()
                                        }
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("取消合并")
                                    }
                                } else {
                                    Surface(
                                        onClick = {
                                            isMergeMode = true
                                            mergeSelectedIds = emptySet()
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        modifier = Modifier.padding(end = 12.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.MergeType,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "合并分类",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background
                        )
                    )
                },
                bottomBar = {
                    AnimatedVisibility(visible = !isAllFoldersMode && isMergeMode) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            tonalElevation = 4.dp
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "已选择 ${mergeSelectedIds.size} 个分类",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Button(
                                    onClick = { showMergeDialog = true },
                                    enabled = mergeSelectedIds.size >= 2
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.MergeType, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("合并所选 (${mergeSelectedIds.size})")
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                val hasAnyEntries = categoryOverview.rootEntries.isNotEmpty() ||
                    categoryOverview.remainingUncategorized.isNotEmpty()
                if (!hasAnyEntries) {
                    EmptyStateView(
                        icon = Icons.Rounded.Category,
                        title = "暂无分类数据",
                        subtitle = "请先在点歌页同步收藏夹",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(bottom = bottomInset)
                    )
                } else if (isMergeMode) {
                    CategoryMergeList(
                        categoriesWithCount = categoriesWithCount,
                        mergeSelectedIds = mergeSelectedIds,
                        onToggleSelect = { catId ->
                            mergeSelectedIds = if (catId in mergeSelectedIds) {
                                mergeSelectedIds - catId
                            } else {
                                mergeSelectedIds + catId
                            }
                        },
                        listState = mergeListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    )
                } else {
                    CategoryTreeList(
                        rootEntries = categoryOverview.rootEntries,
                        subCategoriesByParentId = categoryOverview.subCategoriesByParentId,
                        uncategorizedCount = categoryOverview.remainingUncategorized.size,
                        expandedCategoryIds = expandedCategoryIds,
                        allowRename = !isAllFoldersMode,
                        onToggleExpand = viewModel::toggleCategoryExpanded,
                        onSelectCategory = viewModel::openCategory,
                        onLongClickCategory = { cat ->
                            if (isAllFoldersMode) {
                                showReadOnlyEditDialog = true
                            } else {
                                renamingIpCategory = cat
                            }
                        },
                        onSelectArtistCategory = viewModel::openArtistCategory,
                        onLongClickArtistCategory = { artistCat ->
                            if (isAllFoldersMode) {
                                showReadOnlyEditDialog = true
                            } else {
                                renamingArtistCategory = artistCat
                            }
                        },
                        onOpenUncategorized = viewModel::openUncategorized,
                        listState = treeListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    )
                }
            }
        }
    }

    if (showMergeDialog && mergeSelectedIds.size >= 2) {
        val selectedCats = remember(showMergeDialog, mergeSelectedIds, categoriesWithCount) {
            categoriesWithCount.filter { it.id in mergeSelectedIds }
                .sortedByDescending { it.songCount }
        }
        CategoryMergeDialog(
            selectedCats = selectedCats,
            onDismiss = { showMergeDialog = false },
            onConfirm = { targetId, finalName, targetParentId ->
                viewModel.mergeCategories(
                    sourceIds = mergeSelectedIds.toList(),
                    targetId = targetId,
                    targetName = finalName
                ) {
                    if (targetParentId != null && targetParentId !in mergeSelectedIds) {
                        viewModel.expandCategory(targetParentId)
                    }
                    showMergeDialog = false
                    isMergeMode = false
                    mergeSelectedIds = emptySet()
                    Toast.makeText(context, "已合并为「$finalName」", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    renamingIpCategory?.let { cat ->
        CategoryRenameDialog(
            title = "重命名分类",
            currentName = cat.name,
            helperText = "修改后将同步更新该分类下全部 ${cat.songCount} 首曲目的分类名称；若与同级分类重名则自动合并",
            onDismiss = { renamingIpCategory = null },
            onConfirm = { newName ->
                viewModel.renameIpCategory(cat.id, newName) {
                    renamingIpCategory = null
                    Toast.makeText(context, "已将分类重命名为「$newName」", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    renamingArtistCategory?.let { artistCat ->
        CategoryRenameDialog(
            title = "重命名歌手分类",
            currentName = artistCat.artistName,
            helperText = "修改后将同步更新该分类下全部 ${artistCat.songCount} 首曲目的歌手名称",
            onDismiss = { renamingArtistCategory = null },
            onConfirm = { newName ->
                viewModel.renameArtistCategory(artistCat.songs.map { it.id }, newName) {
                    renamingArtistCategory = null
                    Toast.makeText(context, "已同步修改 ${artistCat.songCount} 首曲目的歌手为「$newName」", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    editingSong?.let { song ->
        SongEditSheet(
            song = song,
            availableCategories = categoriesWithCount,
            initialCategoryIds = editingSongCatIds,
            onDismiss = { editingSong = null },
            onCreateCategory = { name, onCreated ->
                viewModel.createCategory(song.mediaId, name, onCreated)
            },
            onSave = { songName, artist, language, categoryIds ->
                viewModel.updateSong(song.id, songName, artist, language, categoryIds)
                editingSong = null
                Toast.makeText(context, "已更新歌曲信息", Toast.LENGTH_SHORT).show()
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

    randomCandidate?.let { candidate ->
        val canReroll = remember(candidate.id, currentDetailSongs) {
            currentDetailSongs.any { it.id != candidate.id }
        }
        RandomSongDialog(
            song = candidate,
            canReroll = canReroll,
            onReroll = {
                randomCandidate = pickNextRandomSong(currentDetailSongs, excludeSongId = candidate.id)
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
        val isBiliLoggedIn by viewModel.isBiliLoggedIn.collectAsStateWithLifecycle()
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

private val CategoryCardShape = RoundedCornerShape(6.dp)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryTreeList(
    rootEntries: List<CategoryDisplayEntry>,
    subCategoriesByParentId: Map<Long, List<CategoryWithCount>>,
    uncategorizedCount: Int,
    expandedCategoryIds: Set<Long>,
    allowRename: Boolean = true,
    onToggleExpand: (Long) -> Unit,
    onSelectCategory: (CategoryWithCount) -> Unit,
    onLongClickCategory: (CategoryWithCount) -> Unit,
    onSelectArtistCategory: (CategoryDisplayEntry.ArtistCategory) -> Unit,
    onLongClickArtistCategory: (CategoryDisplayEntry.ArtistCategory) -> Unit,
    onOpenUncategorized: () -> Unit,
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
    val bottomInset = LocalBottomBarInset.current
    ScrollableListWithScrollbar(
        listState = listState,
        scrollbarModifier = Modifier.padding(bottom = bottomInset),
        modifier = modifier.fillMaxWidth()
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp + bottomInset),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(
                items = rootEntries,
                key = { it.key },
                contentType = { entry ->
                    when (entry) {
                        is CategoryDisplayEntry.IpCategory -> "ip_category"
                        is CategoryDisplayEntry.ArtistCategory -> "artist_category"
                    }
                }
            ) { entry ->
                when (entry) {
                    is CategoryDisplayEntry.IpCategory -> {
                        val cat = entry.category
                        IpCategoryCard(
                            entry = entry,
                            subCats = subCategoriesByParentId[cat.id].orEmpty(),
                            isExpanded = cat.id in expandedCategoryIds,
                            allowRename = allowRename,
                            onToggleExpand = onToggleExpand,
                            onSelectCategory = onSelectCategory,
                            onLongClickCategory = onLongClickCategory
                        )
                    }

                    is CategoryDisplayEntry.ArtistCategory -> {
                        ArtistCategoryCard(
                            entry = entry,
                            allowRename = allowRename,
                            onSelectArtistCategory = onSelectArtistCategory,
                            onLongClickArtistCategory = onLongClickArtistCategory
                        )
                    }
                }
            }

            if (uncategorizedCount > 0) {
                item(key = "uncategorized_bucket", contentType = "uncategorized_bucket") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CategoryCardShape)
                            .clickable(onClick = onOpenUncategorized),
                        shape = CategoryCardShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                        tonalElevation = 0.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "未分类",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "尚未归属任何分类与歌手聚合的歌曲",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "$uncategorizedCount 首",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun IpCategoryCard(
    entry: CategoryDisplayEntry.IpCategory,
    subCats: List<CategoryWithCount>,
    isExpanded: Boolean,
    allowRename: Boolean = true,
    onToggleExpand: (Long) -> Unit,
    onSelectCategory: (CategoryWithCount) -> Unit,
    onLongClickCategory: (CategoryWithCount) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val cat = entry.category

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CategoryCardShape),
        shape = CategoryCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        tonalElevation = 0.dp
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = { onSelectCategory(cat) },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongClickCategory(cat)
                        }
                    )
                    .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = cat.name,
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (subCats.isNotEmpty()) {
                        Text(
                            text = "包含 ${subCats.size} 个子分类",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = "${entry.songCount} 首",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 4.dp)
                )
                if (allowRename) {
                    IconButton(
                        onClick = { onLongClickCategory(cat) },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "重命名分类",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                if (subCats.isNotEmpty()) {
                    VerticalDivider(
                        modifier = Modifier.height(24.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                    IconButton(
                        onClick = { onToggleExpand(cat.id) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (isExpanded) "收起子分类" else "展开子分类",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.padding(end = 6.dp)
                    )
                }
            }

            AnimatedVisibility(visible = isExpanded && subCats.isNotEmpty()) {
                Column(
                    modifier = Modifier.padding(start = 24.dp, end = 10.dp, bottom = 8.dp)
                ) {
                    HorizontalDivider(
                        modifier = Modifier.padding(bottom = 4.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                    subCats.forEach { sub ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .combinedClickable(
                                    onClick = { onSelectCategory(sub) },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onLongClickCategory(sub)
                                    }
                                )
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = sub.name,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${sub.songCount} 首",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (allowRename) {
                                IconButton(
                                    onClick = { onLongClickCategory(sub) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "重命名子分类",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArtistCategoryCard(
    entry: CategoryDisplayEntry.ArtistCategory,
    allowRename: Boolean = true,
    onSelectArtistCategory: (CategoryDisplayEntry.ArtistCategory) -> Unit,
    onLongClickArtistCategory: (CategoryDisplayEntry.ArtistCategory) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CategoryCardShape)
            .combinedClickable(
                onClick = { onSelectArtistCategory(entry) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClickArtistCategory(entry)
                }
            ),
        shape = CategoryCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = "歌手分类",
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = entry.artistName,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${entry.songCount} 首",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 4.dp)
            )
            if (allowRename) {
                IconButton(
                    onClick = { onLongClickArtistCategory(entry) },
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "重命名歌手分类",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.padding(end = 6.dp)
            )
        }
    }
}

@Composable
private fun CategoryMergeList(
    categoriesWithCount: List<CategoryWithCount>,
    mergeSelectedIds: Set<Long>,
    onToggleSelect: (Long) -> Unit,
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
    val orderedForMerge = remember(categoriesWithCount) {
        val childrenByParent = categoriesWithCount
            .filter { it.songCount > 0 }
            .groupBy { it.parentId }
        val list = mutableListOf<Pair<CategoryWithCount, Int>>()
        val visited = HashSet<Long>(categoriesWithCount.size)
        fun addChildren(parentId: Long?, parentName: String?, depth: Int) {
            val rawChildren = childrenByParent[parentId].orEmpty()
            val sortedChildren = if (parentName != null) {
                sortSubCategoriesForParent(parentName, rawChildren)
            } else {
                rawChildren
            }
            sortedChildren.forEach { c ->
                if (visited.add(c.id)) {
                    list.add(Pair(c, depth))
                    addChildren(c.id, c.name, depth + 1)
                }
            }
        }
        addChildren(null, null, 0)
        list
    }

    ScrollableListWithScrollbar(
        listState = listState,
        modifier = modifier.fillMaxWidth()
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item(key = "merge_hint", contentType = "merge_hint") {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp)
                ) {
                    Text(
                        text = "提示：此处仅列出 IP 分类供合并；歌手分类支持长按或点击编辑重命名为相同歌手名以自动聚合。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
            items(orderedForMerge, key = { it.first.id }, contentType = { "merge_category" }) { (cat, depth) ->
                val isChecked = cat.id in mergeSelectedIds
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = (depth * 20).dp)
                        .clip(CategoryCardShape)
                        .clickable { onToggleSelect(cat.id) },
                    shape = CategoryCardShape,
                    color = if (isChecked) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    tonalElevation = 0.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = isChecked,
                            onCheckedChange = { onToggleSelect(cat.id) },
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        if (depth > 0) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text(
                            text = cat.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (depth == 0) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${cat.songCount} 首",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryMergeDialog(
    selectedCats: List<CategoryWithCount>,
    onDismiss: () -> Unit,
    onConfirm: (targetId: Long, finalName: String, targetParentId: Long?) -> Unit
) {
    var targetId by remember(selectedCats) {
        mutableStateOf(selectedCats.first().id)
    }
    var targetName by remember(selectedCats) {
        mutableStateOf(selectedCats.first().name)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("合并 ${selectedCats.size} 个分类") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "选择要保留作为目标的分类（其余分类歌曲将合并入内并移除旧分类）：",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    selectedCats.forEach { cat ->
                        FilterChip(
                            selected = targetId == cat.id,
                            onClick = {
                                targetId = cat.id
                                targetName = cat.name
                            },
                            label = { Text("${cat.name} (${cat.songCount})", style = MaterialTheme.typography.bodySmall) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = targetName,
                    onValueChange = { targetName = it },
                    label = { Text("合并后的分类名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalName = targetName.trim()
                    if (finalName.isNotEmpty()) {
                        val parentId = selectedCats.firstOrNull { it.id == targetId }?.parentId
                        onConfirm(targetId, finalName, parentId)
                    }
                },
                enabled = targetName.isNotBlank()
            ) {
                Text("确认合并")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

@Composable
private fun CategoryRenameDialog(
    title: String,
    currentName: String,
    helperText: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var draftName by remember(currentName) { mutableStateOf(currentName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = helperText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    label = { Text("分类名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = draftName.trim()
                    if (trimmed.isNotEmpty()) {
                        onConfirm(trimmed)
                    }
                },
                enabled = draftName.trim().isNotEmpty() && draftName.trim() != currentName
            ) {
                Text("确认修改")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
