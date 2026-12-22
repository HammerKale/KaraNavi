package com.karanavi.app.ui.screen.home

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.domain.model.SongLanguage
import com.karanavi.app.ui.components.AppSearchBar
import com.karanavi.app.ui.components.BiliAvatarImage
import com.karanavi.app.ui.components.BiliSearchPreviewSheet
import com.karanavi.app.ui.components.FolderSwitcherBox
import com.karanavi.app.ui.util.BiliPlayerLauncher
import com.karanavi.app.ui.util.LocalDlnaCastManager
import com.karanavi.app.ui.util.LocalSongPlaybackLauncher
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
internal fun HomeSearchBarSlot(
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
internal fun HomeTopAppBar(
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
            com.karanavi.app.ui.components.CastTopBarIconButton(defaultTint = defaultActionTint)
            if (!isAllFoldersMode || folders.isNotEmpty()) {
                IconButton(onClick = onSyncClick, enabled = !isSyncing) {
                    Icon(
                        imageVector = Icons.Outlined.Sync,
                        contentDescription = if (isAllFoldersMode) "同步全部收藏夹" else "同步收藏夹",
                        tint = if (isSyncing) MaterialTheme.colorScheme.primary else defaultActionTint,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            IconButton(onClick = onSettingsClick) {
                if (isBiliLoggedIn && biliUserAvatar.isNotBlank()) {
                    Box(modifier = Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                        BiliAvatarImage(
                            url = biliUserAvatar,
                            contentDescription = "设置与账号",
                            placeholderIconSize = 14.dp,
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.background),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(13.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.Settings,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(9.dp)
                                )
                            }
                        }
                    }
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
internal fun BiliSearchPreviewHost(
    viewModel: HomeViewModel,
    allFolders: List<FolderWithStats>,
    onGoSettings: () -> Unit
) {
    val previewState by viewModel.biliPreviewState.collectAsStateWithLifecycle()
    val item = previewState.item ?: return
    val context = LocalContext.current
    val playbackLauncher = LocalSongPlaybackLauncher.current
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
            playbackLauncher?.openSong(context, tempSong, pageNum)
                ?: BiliPlayerLauncher.openInBilibiliClient(context, tempSong, pageNum)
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
internal fun CookieExpiredBannerHost(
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
    defaultTint: Color
) {
    val castManager = LocalDlnaCastManager.current ?: return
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
internal fun SelectionTopAppBar(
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
internal fun FilterChipStrip(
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

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val contentMinWidth = (maxWidth - 32.dp).coerceAtLeast(0.dp)
        FilterChipRow(
            minTotalWidth = contentMinWidth,
            spacing = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            QuickFilter.entries.forEach { filter ->
                val chipSelected = if (filter == QuickFilter.ALL) {
                    selectedFilter == QuickFilter.ALL && selectedLanguage == null
                } else {
                    selectedFilter == filter
                }
                HomeFilterChip(
                    selected = chipSelected,
                    onClick = {
                        onFilterSelected(filter)
                        if (filter == QuickFilter.ALL && selectedLanguage != null) {
                            onLanguageSelected(null)
                        }
                    },
                    label = filter.title
                )
            }

            Box(propagateMinConstraints = true) {
                HomeFilterChip(
                    selected = selectedLanguage != null,
                    onClick = { showLanguageMenu = true },
                    label = selectedLanguage?.label ?: "语种",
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
                    val isAllLang = selectedLanguage == null
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "全部语种",
                                fontWeight = if (isAllLang) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isAllLang) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        onClick = {
                            onLanguageSelected(null)
                            showLanguageMenu = false
                        }
                    )
                    SongLanguage.displayOrder.forEach { lang ->
                        val isLangSelected = selectedLanguage == lang
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = lang.label,
                                    fontWeight = if (isLangSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isLangSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            onClick = {
                                onLanguageSelected(lang)
                                showLanguageMenu = false
                            }
                        )
                    }
                }
            }

            Box(propagateMinConstraints = true) {
                HomeFilterChip(
                    selected = isCustomSort,
                    onClick = { showSortMenu = true },
                    label = if (isCustomSort) sortState.option.chipTitle else "排序",
                    trailingIcon = {
                        Box(
                            modifier = Modifier.size(18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isCustomSort) {
                                Icon(
                                    imageVector = if (sortState.ascending) {
                                        Icons.Rounded.ArrowUpward
                                    } else {
                                        Icons.Rounded.ArrowDownward
                                    },
                                    contentDescription = if (sortState.ascending) "正序" else "倒序",
                                    modifier = Modifier.size(14.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDropDown,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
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
}

@Composable
private fun HomeFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    trailingIcon: (@Composable () -> Unit)? = null
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        Color.Transparent
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val border = if (selected) {
        null
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    Surface(
        selected = selected,
        onClick = onClick,
        shape = FilterChipDefaults.shape,
        color = containerColor,
        contentColor = contentColor,
        border = border,
        modifier = Modifier
            .widthIn(min = 48.dp)
            .height(FilterChipDefaults.Height)
    ) {
        Row(
            modifier = Modifier.padding(
                start = if (trailingIcon != null) 10.dp else 12.dp,
                end = if (trailingIcon != null) 6.dp else 12.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                softWrap = false
            )
            trailingIcon?.invoke()
        }
    }
}

@Composable
private fun FilterChipRow(
    minTotalWidth: Dp,
    spacing: Dp = 8.dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val count = measurables.size
        if (count == 0) {
            return@Layout layout(constraints.minWidth, 0) {}
        }
        val spacingPx = spacing.roundToPx()
        val totalSpacing = spacingPx * (count - 1)
        val targetWidth = maxOf(constraints.minWidth, minTotalWidth.roundToPx())
        val heightHint = FilterChipDefaults.Height.roundToPx()

        val intrinsicWidths = IntArray(count) { i ->
            measurables[i].maxIntrinsicWidth(heightHint)
        }
        val naturalTotal = intrinsicWidths.sum() + totalSpacing

        val extraTotal = (targetWidth - naturalTotal).coerceAtLeast(0)
        val baseExtra = extraTotal / count
        val remainder = extraTotal % count

        val placeables = measurables.mapIndexed { index, measurable ->
            val targetChildWidth = intrinsicWidths[index] + baseExtra + if (index < remainder) 1 else 0
            val childConstraints = if (extraTotal > 0) {
                constraints.copy(minWidth = targetChildWidth, maxWidth = targetChildWidth)
            } else {
                constraints.copy(minWidth = 0)
            }
            measurable.measure(childConstraints)
        }

        val layoutWidth = placeables.sumOf { it.width } + totalSpacing
        val layoutHeight = placeables.maxOf { it.height }
        layout(layoutWidth, layoutHeight) {
            var x = 0
            placeables.forEach { placeable ->
                val y = (layoutHeight - placeable.height) / 2
                placeable.placeRelative(x, y)
                x += placeable.width + spacingPx
            }
        }
    }
}

@Composable
internal fun HomeUtilityBar(
    songCount: Int,
    pendingConfirmCount: Int,
    trashCount: Int = 0,
    isSelectionMode: Boolean,
    canToggleSelection: Boolean,
    showQuickBiliSearch: Boolean = false,
    onDuplicateClick: () -> Unit,
    onTrashClick: () -> Unit = {},
    onQuickBiliSearch: () -> Unit = {},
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
            } else if (trashCount > 0 && !isSelectionMode && canToggleSelection) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onTrashClick)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "回收站 $trashCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (!isSelectionMode) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (showQuickBiliSearch) {
                    TextButton(
                        onClick = onQuickBiliSearch,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text("搜B站", style = MaterialTheme.typography.labelMedium)
                    }
                }

                if (songCount > 0) {
                    TextButton(
                        onClick = onRandomPlay,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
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
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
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
}

@Composable
internal fun BatchActionBottomBar(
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
