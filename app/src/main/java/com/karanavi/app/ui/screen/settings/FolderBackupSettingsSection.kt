package com.karanavi.app.ui.screen.settings

import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.data.repository.NamedBackupFile
import com.karanavi.app.domain.model.CastQualityPreference
import com.karanavi.app.domain.model.DlnaDevice
import com.karanavi.app.domain.model.PlayTargetMode
import com.karanavi.app.domain.model.ThemeMode
import com.karanavi.app.ui.components.BiliAvatarImage
import com.karanavi.app.ui.components.BiliCookieInputSheet
import com.karanavi.app.ui.components.BiliQrLoginSheet
import com.karanavi.app.ui.components.ClearFolderCacheConfirmDialog
import com.karanavi.app.ui.components.FolderManagementDialogHost
import com.karanavi.app.ui.components.PostLoginFolderImportDialog
import com.karanavi.app.ui.components.SubScreenTopBar
import com.karanavi.app.ui.components.TrashBinSheet
import com.karanavi.app.ui.components.formatFolderSyncTime
import com.karanavi.app.ui.util.LocalDlnaCastManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


@Composable
internal fun LocalBackupSectionHost(
    viewModel: SettingsViewModel,
    hasFolders: Boolean,
    onExportClick: () -> Unit,
    onImportClick: () -> Unit
) {
    val isExportingBackup by viewModel.isExportingBackup.collectAsStateWithLifecycle()
    val isImporting by viewModel.isImporting.collectAsStateWithLifecycle()
    val importFeedback by viewModel.importFeedback.collectAsStateWithLifecycle()

    LocalBackupSection(
        hasFolders = hasFolders,
        isExporting = isExportingBackup,
        isImporting = isImporting,
        feedback = importFeedback,
        onExportClick = onExportClick,
        onImportClick = onImportClick
    )
}


@Composable
internal fun FolderDataManagementSection(
    folders: List<FolderWithStats>,
    activeFolderId: Long,
    onSelectFolder: (Long) -> Unit,
    onAddFolderClick: () -> Unit,
    onOpenFolderTrashClick: (FolderWithStats) -> Unit,
    onClearFolderCacheClick: (FolderWithStats) -> Unit,
    onDeleteFolderClick: (FolderWithStats) -> Unit,
    onClearAllDbClick: () -> Unit
) {
    SettingsCard(
        icon = Icons.Rounded.VideoLibrary,
        title = "收藏夹与数据管理",
        subtitle = "独立管理各个Bilibili收藏夹"
    ) {
        if (folders.isEmpty()) {
            Text(
                text = "当前暂未添加任何收藏夹，请先点击下方“新增收藏夹”或离线导入数据包",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                folders.forEach { folder ->
                    androidx.compose.runtime.key(folder.mediaId) {
                        FolderManagementCard(
                            folder = folder,
                            isActive = activeFolderId == folder.mediaId,
                            onSelectFolder = onSelectFolder,
                            onOpenFolderTrashClick = onOpenFolderTrashClick,
                            onClearFolderCacheClick = onClearFolderCacheClick,
                            onDeleteFolderClick = onDeleteFolderClick
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onClearAllDbClick,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "清空全部数据",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Button(
                onClick = onAddFolderClick,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "新增收藏夹",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FolderManagementCard(
    folder: FolderWithStats,
    isActive: Boolean,
    onSelectFolder: (Long) -> Unit,
    onOpenFolderTrashClick: (FolderWithStats) -> Unit,
    onClearFolderCacheClick: (FolderWithStats) -> Unit,
    onDeleteFolderClick: (FolderWithStats) -> Unit
) {
    val titleText = folder.title.ifBlank { "收藏夹ml${folder.mediaId}" }
    val creatorLabel = folder.creatorName.ifBlank { "未知创建者" }
    val syncTimeLabel = remember(folder.lastSyncTime) { formatFolderSyncTime(folder.lastSyncTime) }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = if (isActive) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isActive) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "当前展示",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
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
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!isActive) {
                    FilledTonalButton(
                        onClick = { onSelectFolder(folder.mediaId) },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text(
                            text = "设为当前",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                OutlinedButton(
                    onClick = { onOpenFolderTrashClick(folder) },
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestoreFromTrash,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = if (folder.trashCount > 0) "回收站(${folder.trashCount})" else "回收站",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                OutlinedButton(
                    onClick = { onClearFolderCacheClick(folder) },
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Text(
                        text = "清空缓存",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                TextButton(
                    onClick = { onDeleteFolderClick(folder) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.height(36.dp)
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "删除",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)

@Composable
private fun LocalBackupSection(
    hasFolders: Boolean,
    isExporting: Boolean,
    isImporting: Boolean,
    feedback: TestFeedback?,
    onExportClick: () -> Unit,
    onImportClick: () -> Unit
) {
    SettingsCard(
        icon = Icons.Rounded.UploadFile,
        title = "本地曲库备份与恢复",
        subtitle = "将收藏夹信息导出至本地或者从本地备份导入恢复"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilledTonalButton(
                onClick = onExportClick,
                enabled = hasFolders && !isExporting && !isImporting,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                if (isExporting) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("打包中...", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                } else {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("导出备份", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
            }

            Button(
                onClick = onImportClick,
                enabled = !isImporting && !isExporting,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                if (isImporting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("恢复中...", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                } else {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("导入恢复", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
            }
        }
        AnimatedVisibility(visible = feedback != null) {
            FeedbackBanner(feedback = feedback)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackupExportDialog(
    folders: List<FolderWithStats>,
    isExporting: Boolean,
    onExportSingleFile: (selectedMediaIds: List<Long>, includePlaylistsAndHistory: Boolean) -> Unit,
    onExportSplitFiles: (selectedMediaIds: List<Long>, includePlaylistsAndHistory: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedIds by remember {
        mutableStateOf(folders.map { it.mediaId }.toSet())
    }
    var exportMode by remember { mutableIntStateOf(0) } // 0 = 单文件合并, 1 = 按收藏夹分文件
    var includePlaylistsAndHistory by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导出本地曲库备份") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "选择要导出的收藏夹（${selectedIds.size}/${folders.size}）",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = {
                            selectedIds = if (selectedIds.size == folders.size) {
                                emptySet()
                            } else {
                                folders.map { it.mediaId }.toSet()
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (selectedIds.size == folders.size) "清空选择" else "全选",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(folders, key = { it.mediaId }, contentType = { "backup_folder" }) { folder ->
                        val checked = folder.mediaId in selectedIds
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (checked) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                width = if (checked) 1.dp else 0.5.dp,
                                color = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    selectedIds = if (checked) {
                                        selectedIds - folder.mediaId
                                    } else {
                                        selectedIds + folder.mediaId
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        selectedIds = if (checked) {
                                            selectedIds - folder.mediaId
                                        } else {
                                            selectedIds + folder.mediaId
                                        }
                                    },
                                    modifier = Modifier.size(34.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = folder.title.ifBlank { "收藏夹ml${folder.mediaId}" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${folder.songCount} 首曲目 · ${folder.videoCount} 视频",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "导出方式",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val modes = listOf("合并为单文件", "按收藏夹分文件")
                    modes.forEachIndexed { idx, label ->
                        SegmentedButton(
                            selected = exportMode == idx,
                            onClick = { exportMode = idx },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = modes.size),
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

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { includePlaylistsAndHistory = !includePlaylistsAndHistory }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = includePlaylistsAndHistory,
                        onCheckedChange = { includePlaylistsAndHistory = it },
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "同时备份自建歌单与播放历史",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val ids = selectedIds.toList()
                    if (exportMode == 0) {
                        onExportSingleFile(ids, includePlaylistsAndHistory)
                    } else {
                        onExportSplitFiles(ids, includePlaylistsAndHistory)
                    }
                },
                enabled = selectedIds.isNotEmpty() && !isExporting
            ) {
                Text(if (exportMode == 0) "选择保存位置" else "选择导出目录")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
