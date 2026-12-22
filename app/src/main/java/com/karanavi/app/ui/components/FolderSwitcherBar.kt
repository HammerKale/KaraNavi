package com.karanavi.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.karanavi.app.domain.sync.RemoteFolderInfo
import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.data.repository.AccountFavFolder
import com.karanavi.app.data.repository.AppPreferencesStore
import com.karanavi.app.data.repository.FolderRepository
import com.karanavi.app.ui.common.AccountFoldersUiState
import com.karanavi.app.ui.common.FolderPreviewUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val folderSyncDateFormat = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue(): SimpleDateFormat =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
}

fun formatFolderSyncTime(timestamp: Long): String {
    if (timestamp <= 0L) return "未同步"
    return folderSyncDateFormat.get()!!.format(Date(timestamp))
}

fun resolveActiveFolderDisplayTitle(
    activeFolderId: Long,
    folders: List<FolderWithStats>
): String = when {
    folders.isEmpty() || activeFolderId == AppPreferencesStore.NO_FOLDER_ID -> "添加收藏夹"
    activeFolderId == AppPreferencesStore.ALL_FOLDERS_ID && folders.size >= 2 -> "全部收藏夹"
    else -> folders.firstOrNull { it.mediaId == activeFolderId }?.title
        ?.ifBlank { "收藏夹ml$activeFolderId" }
        ?: "ml$activeFolderId"
}

/**
 * 顶栏标题右侧的多收藏夹切换方框，点击展开底部面板进行收藏夹切换、新增或删除，选曲与分类页共用。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderSwitcherBox(
    folders: List<FolderWithStats>,
    activeFolderId: Long,
    onSelectFolder: (Long) -> Unit,
    onRequestAddFolder: () -> Unit,
    onRequestDeleteFolder: (FolderWithStats) -> Unit,
    modifier: Modifier = Modifier
) {
    var showSheet by remember { mutableStateOf(false) }
    val isAllFoldersSelected = activeFolderId == AppPreferencesStore.ALL_FOLDERS_ID && folders.size >= 2
    val currentLabel = remember(activeFolderId, folders) {
        resolveActiveFolderDisplayTitle(activeFolderId, folders)
    }

    Box(modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (isAllFoldersSelected) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
            border = BorderStroke(
                width = 1.dp,
                color = if (isAllFoldersSelected) {
                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                }
            ),
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .semantics { contentDescription = "当前收藏夹：$currentLabel，点击切换" }
                .clickable { showSheet = true }
        ) {
            Row(
                modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isAllFoldersSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Layers,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                }
                Text(
                    text = currentLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isAllFoldersSelected) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 172.dp)
                )
                Spacer(modifier = Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.Rounded.ArrowDropDown,
                    contentDescription = "切换收藏夹",
                    tint = if (isAllFoldersSelected) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }

    if (showSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSheet = false },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "切换收藏夹",
                        style = MaterialTheme.typography.titleLarge
                    )
                    FilledTonalButton(
                        onClick = {
                            showSheet = false
                            onRequestAddFolder()
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("新增收藏夹", style = MaterialTheme.typography.labelLarge)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (folders.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "尚未添加任何Bilibili收藏夹，点击右上角「新增收藏夹」即可添加并同步",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (folders.size >= 2) {
                            item(key = "all_folders_option", contentType = "all_folders") {
                                val isAllSelected = activeFolderId == AppPreferencesStore.ALL_FOLDERS_ID
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isAllSelected) {
                                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    border = if (isAllSelected) {
                                        BorderStroke(1.dp, MaterialTheme.colorScheme.secondary)
                                    } else {
                                        null
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            showSheet = false
                                            onSelectFolder(AppPreferencesStore.ALL_FOLDERS_ID)
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Layers,
                                            contentDescription = null,
                                            tint = if (isAllSelected) {
                                                MaterialTheme.colorScheme.onSecondaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            },
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = "全部收藏夹",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = if (isAllSelected) {
                                                    MaterialTheme.colorScheme.onSecondaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                }
                                            )
                                            Text(
                                                text = "汇总全部 ${folders.size} 个收藏夹 · 自动去重只读点歌",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (isAllSelected) {
                                                    MaterialTheme.colorScheme.onSecondaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                        }
                                        if (isAllSelected) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = "当前选中",
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        items(folders, key = { it.mediaId }, contentType = { "folder_item" }) { folder ->
                            val isSelected = activeFolderId == folder.mediaId
                            val titleText = folder.title.ifBlank { "收藏夹ml${folder.mediaId}" }
                            val creatorLabel = folder.creatorName.ifBlank { "未知创建者" }
                            val syncTimeLabel = remember(folder.lastSyncTime) { formatFolderSyncTime(folder.lastSyncTime) }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                border = if (isSelected) {
                                    BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                                } else {
                                    null
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        showSheet = false
                                        onSelectFolder(folder.mediaId)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = titleText,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = if (isSelected) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (isSelected) {
                                                Icon(
                                                    imageVector = Icons.Rounded.CheckCircle,
                                                    contentDescription = "当前选中",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = "创建者: $creatorLabel · ml${folder.mediaId}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${folder.videoCount} 视频 / ${folder.songCount} 曲目 · 上次同步: $syncTimeLabel",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            showSheet = false
                                            onRequestDeleteFolder(folder)
                                        },
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "删除收藏夹",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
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
}

/**
 * 联网预拉取收藏夹元信息并在预览确认后添加；已登录 B 站时支持直接从账号多选导入（含私密与订阅收藏夹）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddFolderPreviewDialog(
    previewState: FolderPreviewUiState,
    existingFolderIds: Set<Long>,
    isBiliLoggedIn: Boolean = false,
    accountFoldersState: AccountFoldersUiState = AccountFoldersUiState(),
    onLoadAccountFolders: (forceRefresh: Boolean) -> Unit = {},
    onFetchPreview: (String) -> Unit,
    onResetPreview: () -> Unit,
    onConfirmAdd: (RemoteFolderInfo) -> Unit,
    onConfirmAddMultiple: (List<RemoteFolderInfo>) -> Unit = { list -> list.firstOrNull()?.let(onConfirmAdd) },
    onDismiss: () -> Unit
) {
    // 已登录时默认展示「从我的账号」，未登录时默认展示「粘贴链接/编号」
    var selectedTab by remember(isBiliLoggedIn) { mutableIntStateOf(if (isBiliLoggedIn) 0 else 1) }
    var inputText by remember { mutableStateOf("") }
    var selectedAccountFolderIds by remember { mutableStateOf(emptySet<Long>()) }

    val parsedId = remember(inputText) { FolderRepository.parseMediaId(inputText) }
    val preview = previewState.preview
    val alreadyExists = preview != null && existingFolderIds.contains(preview.id)

    val allAccountFolders = remember(accountFoldersState.created, accountFoldersState.collected) {
        accountFoldersState.created + accountFoldersState.collected
    }

    LaunchedEffect(selectedTab, isBiliLoggedIn) {
        if (selectedTab == 0 && isBiliLoggedIn) {
            onLoadAccountFolders(false)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.imePadding(),
        shape = RoundedCornerShape(16.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.VideoLibrary,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "新增Bilibili收藏夹",
                    style = MaterialTheme.typography.titleMedium
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (isBiliLoggedIn) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        val tabs = listOf("从我的账号", "链接 / 编号")
                        tabs.forEachIndexed { idx, label ->
                            SegmentedButton(
                                selected = selectedTab == idx,
                                onClick = { selectedTab = idx },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = tabs.size),
                                icon = {},
                                label = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            )
                        }
                    }
                }

                if (selectedTab == 0 && isBiliLoggedIn) {
                    AccountFolderPickerBody(
                        accountFoldersState = accountFoldersState,
                        existingFolderIds = existingFolderIds,
                        selectedIds = selectedAccountFolderIds,
                        onToggleSelect = { id ->
                            selectedAccountFolderIds = if (id in selectedAccountFolderIds) {
                                selectedAccountFolderIds - id
                            } else {
                                selectedAccountFolderIds + id
                            }
                        },
                        onRefresh = { onLoadAccountFolders(true) }
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (isBiliLoggedIn) {
                                "粘贴公开收藏夹网页链接、ml编号或纯数字ID，先获取信息预览后再确认添加："
                            } else {
                                "粘贴公开收藏夹网页链接、ml编号或纯数字ID（在设置页登录Bilibili后可直接勾选导入自己创建的含私密收藏夹）："
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = inputText,
                            onValueChange = {
                                inputText = it
                                if (preview != null || previewState.error != null) {
                                    onResetPreview()
                                }
                            },
                            label = { Text("收藏夹链接或编号") },
                            placeholder = { Text("例如：ml123456789") },
                            isError = inputText.isNotBlank() && parsedId == null,
                            supportingText = if (inputText.isNotBlank() && parsedId == null) {
                                { Text("无法识别的收藏夹链接或编号") }
                            } else null,
                            shape = RoundedCornerShape(12.dp),
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            val canFetch = parsedId != null && !previewState.isLoading
                            FilledTonalButton(
                                onClick = { onFetchPreview(inputText) },
                                enabled = canFetch,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                modifier = Modifier.height(38.dp)
                            ) {
                                if (previewState.isLoading) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "获取中...",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "获取信息预览",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }

                        if (!previewState.error.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = previewState.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        if (preview != null) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(
                                    0.5.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        BiliCoverImage(
                                            url = preview.cover,
                                            contentDescription = "收藏夹封面",
                                            widthPx = BiliCoverSize.THUMBNAIL_W,
                                            heightPx = BiliCoverSize.THUMBNAIL_H,
                                            placeholderIconSize = 22.dp,
                                            modifier = Modifier
                                                .size(width = 88.dp, height = 56.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = preview.title.ifBlank { "收藏夹ml${preview.id}" },
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "创建者: ${preview.upper?.name?.ifBlank { "未知" } ?: "未知"}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "ml${preview.id} · 视频数: ${preview.mediaCount}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    if (alreadyExists) {
                                        Text(
                                            text = "该收藏夹已在列表中，确认后将更新信息并同步",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (selectedTab == 0 && isBiliLoggedIn) {
                Button(
                    onClick = {
                        val picked = allAccountFolders
                            .filter { selectedAccountFolderIds.contains(it.id) }
                            .map { it.toRemoteFolderInfo() }
                        if (picked.isNotEmpty()) {
                            onConfirmAddMultiple(picked)
                        }
                    },
                    enabled = selectedAccountFolderIds.isNotEmpty() && !accountFoldersState.isLoading,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                    modifier = Modifier.height(40.dp)
                ) {
                    Text(
                        text = if (selectedAccountFolderIds.isEmpty()) {
                            "导入并同步"
                        } else {
                            "导入并同步 (${selectedAccountFolderIds.size})"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            } else {
                Button(
                    onClick = { preview?.let(onConfirmAdd) },
                    enabled = preview != null && !previewState.isLoading,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                    modifier = Modifier.height(40.dp)
                ) {
                    Text(
                        text = "导入并同步",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                modifier = Modifier.height(40.dp)
            ) {
                Text(
                    text = "取消",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    )
}

/**
 * 账号登录成功后的自动引导弹窗：支持直接多选导入自己的 B 站收藏夹。
 */
@Composable
fun PostLoginFolderImportDialog(
    accountFoldersState: AccountFoldersUiState,
    existingFolderIds: Set<Long>,
    onLoadAccountFolders: (forceRefresh: Boolean) -> Unit,
    onConfirmImport: (List<RemoteFolderInfo>) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
    val allAccountFolders = remember(accountFoldersState.created, accountFoldersState.collected) {
        accountFoldersState.created + accountFoldersState.collected
    }

    LaunchedEffect(Unit) {
        onLoadAccountFolders(true)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.imePadding(),
        title = { Text("导入我的Bilibili收藏夹") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "登录成功！可直接勾选要导入的收藏夹（支持多选，后台将按顺序自动同步）：",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AccountFolderPickerBody(
                    accountFoldersState = accountFoldersState,
                    existingFolderIds = existingFolderIds,
                    selectedIds = selectedIds,
                    onToggleSelect = { id ->
                        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
                    },
                    onRefresh = { onLoadAccountFolders(true) }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val picked = allAccountFolders
                        .filter { it.id in selectedIds }
                        .map { it.toRemoteFolderInfo() }
                    if (picked.isNotEmpty()) {
                        onConfirmImport(picked)
                    }
                },
                enabled = selectedIds.isNotEmpty() && !accountFoldersState.isLoading
            ) {
                Text(
                    if (selectedIds.isEmpty()) "导入并同步"
                    else "导入并同步 (${selectedIds.size})"
                )
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("暂不导入")
            }
        }
    )
}

@Composable
private fun AccountFolderPickerBody(
    accountFoldersState: AccountFoldersUiState,
    existingFolderIds: Set<Long>,
    selectedIds: Set<Long>,
    onToggleSelect: (Long) -> Unit,
    onRefresh: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "已选 ${selectedIds.size} 个收藏夹",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(
                onClick = onRefresh,
                enabled = !accountFoldersState.isLoading,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("刷新列表", style = MaterialTheme.typography.labelMedium)
            }
        }

        when {
            accountFoldersState.isLoading -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "正在拉取Bilibili账号收藏夹...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            !accountFoldersState.error.isNullOrBlank() -> {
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = accountFoldersState.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = onRefresh,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text("重试", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            accountFoldersState.created.isEmpty() && accountFoldersState.collected.isEmpty() -> {
                Text(
                    text = "当前账号下未获取到可导入的收藏夹",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (accountFoldersState.created.isNotEmpty()) {
                        item(key = "header_created", contentType = "section_header") {
                            Text(
                                text = "我创建的收藏夹 (${accountFoldersState.created.size})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                            )
                        }
                        items(accountFoldersState.created, key = { "created_${it.id}" }, contentType = { "account_folder" }) { folder ->
                            AccountFolderSelectRow(
                                folder = folder,
                                alreadyAdded = folder.id in existingFolderIds,
                                selected = folder.id in selectedIds,
                                onToggle = { onToggleSelect(folder.id) }
                            )
                        }
                    }

                    if (accountFoldersState.collected.isNotEmpty()) {
                        item(key = "header_collected", contentType = "section_header") {
                            Text(
                                text = "我订阅的收藏夹 (${accountFoldersState.collected.size})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                            )
                        }
                        items(accountFoldersState.collected, key = { "collected_${it.id}" }, contentType = { "account_folder" }) { folder ->
                            AccountFolderSelectRow(
                                folder = folder,
                                alreadyAdded = folder.id in existingFolderIds,
                                selected = folder.id in selectedIds,
                                onToggle = { onToggleSelect(folder.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountFolderSelectRow(
    folder: AccountFavFolder,
    alreadyAdded: Boolean,
    selected: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = when {
            alreadyAdded -> MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f)
            selected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (selected && !alreadyAdded) 1.dp else 0.5.dp,
            color = if (selected && !alreadyAdded) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .toggleable(
                value = alreadyAdded || selected,
                enabled = !alreadyAdded,
                role = Role.Checkbox,
                onValueChange = { onToggle() }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = alreadyAdded || selected,
                onCheckedChange = null,
                enabled = !alreadyAdded,
                modifier = Modifier.size(34.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = folder.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = if (alreadyAdded) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (folder.isPrivate) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(10.dp)
                                )
                                Text(
                                    text = "私密",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                    if (alreadyAdded) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Text(
                                text = "已添加",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                val subText = buildString {
                    append("${folder.mediaCount} 个视频")
                    if (folder.isCollected && folder.creatorName.isNotBlank()) {
                        append(" · UP: ${folder.creatorName}")
                    }
                }
                Text(
                    text = subText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun DeleteFolderConfirmDialog(
    folder: FolderWithStats,
    onConfirm: (deletePlaylistsAndHistory: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val displayTitle = folder.title.ifBlank { "收藏夹ml${folder.mediaId}" }
    var deletePlaylistsAndHistory by remember(folder.mediaId) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("删除收藏夹「$displayTitle」？") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (deletePlaylistsAndHistory) {
                        "将永久删除该收藏夹在本地的曲库、分类及去重缓存（共 ${folder.videoCount} 视频 / ${folder.songCount} 曲目），并一并移除自建歌单与点歌历史中来自该收藏夹的记录（不会影响Bilibili原收藏夹）"
                    } else {
                        "将删除该收藏夹在本地的曲库、分类及去重缓存（共 ${folder.videoCount} 视频 / ${folder.songCount} 曲目），不会影响Bilibili原收藏夹；自建歌单与点歌历史中已有的记录将予以保留"
                    }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .toggleable(
                            value = deletePlaylistsAndHistory,
                            role = Role.Checkbox,
                            onValueChange = { deletePlaylistsAndHistory = it }
                        )
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = deletePlaylistsAndHistory,
                        onCheckedChange = null,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "同时删除相关的歌单曲目与点歌历史",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(deletePlaylistsAndHistory) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text("删除收藏夹")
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
fun ClearFolderCacheConfirmDialog(
    folder: FolderWithStats,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val displayTitle = folder.title.ifBlank { "收藏夹ml${folder.mediaId}" }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("清空本收藏夹缓存？") },
        text = {
            Text("将清空「$displayTitle」的本地视频、曲目及分类（保留收藏夹本身以便重新同步），确定继续？")
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text("清空本收藏夹缓存")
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
fun FolderManagementDialogHost(
    showAddDialog: Boolean,
    deletingFolder: FolderWithStats?,
    folders: List<FolderWithStats>,
    previewState: FolderPreviewUiState,
    isBiliLoggedIn: Boolean = false,
    accountFoldersState: AccountFoldersUiState = AccountFoldersUiState(),
    onLoadAccountFolders: (forceRefresh: Boolean) -> Unit = {},
    onFetchPreview: (String) -> Unit,
    onResetPreview: () -> Unit,
    onConfirmAddFolder: (RemoteFolderInfo) -> Unit,
    onConfirmAddFolders: (List<RemoteFolderInfo>) -> Unit = { list -> list.firstOrNull()?.let(onConfirmAddFolder) },
    onDeleteFolder: (FolderWithStats, deletePlaylistsAndHistory: Boolean) -> Unit,
    onDismissAdd: () -> Unit,
    onDismissDelete: () -> Unit
) {
    if (showAddDialog) {
        val existingIds = remember(folders) { folders.map { it.mediaId }.toSet() }
        AddFolderPreviewDialog(
            previewState = previewState,
            existingFolderIds = existingIds,
            isBiliLoggedIn = isBiliLoggedIn,
            accountFoldersState = accountFoldersState,
            onLoadAccountFolders = onLoadAccountFolders,
            onFetchPreview = onFetchPreview,
            onResetPreview = onResetPreview,
            onConfirmAdd = { info ->
                onConfirmAddFolder(info)
                onDismissAdd()
            },
            onConfirmAddMultiple = { infos ->
                onConfirmAddFolders(infos)
                onDismissAdd()
            },
            onDismiss = {
                onResetPreview()
                onDismissAdd()
            }
        )
    }

    deletingFolder?.let { folder ->
        DeleteFolderConfirmDialog(
            folder = folder,
            onConfirm = { deletePlaylistsAndHistory ->
                onDeleteFolder(folder, deletePlaylistsAndHistory)
                onDismissDelete()
            },
            onDismiss = onDismissDelete
        )
    }
}
