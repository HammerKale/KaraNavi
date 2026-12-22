package com.karanavi.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.karanavi.app.ui.util.LocalDlnaCastManager
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
fun CastTopBarIconButton(
    defaultTint: Color = MaterialTheme.colorScheme.onSurfaceVariant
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
fun SubScreenTopBar(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    actions: @Composable RowScope.() -> Unit = {}
) {
    TopAppBar(
        title = {
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回"
                )
            }
        },
        actions = actions,
        windowInsets = windowInsets,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background
        )
    )
}

@Composable
fun EmptyStateView(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    actionContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            if (actionContent != null) {
                Spacer(modifier = Modifier.height(16.dp))
                actionContent()
            }
        }
    }
}

@Composable
fun AllFoldersReadOnlyDialog(
    targetFolderTitle: String? = null,
    onSwitchToTargetFolder: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Layers,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("当前为全部收藏夹汇总视图") },
        text = {
            val detail = if (!targetFolderTitle.isNullOrBlank()) {
                "全部收藏夹汇总视图仅支持浏览、点歌、收藏与加入歌单。该条目属于「$targetFolderTitle」，可直接切换过去继续编辑或删除。"
            } else {
                "全部收藏夹汇总视图仅支持浏览、点歌、收藏与加入歌单，如需编辑或删除条目，请先在顶部切换至单个收藏夹。"
            }
            Text(detail)
        },
        confirmButton = {
            if (onSwitchToTargetFolder != null) {
                Button(onClick = {
                    onDismiss()
                    onSwitchToTargetFolder()
                }) {
                    Text("切换至所属收藏夹")
                }
            } else {
                Button(onClick = onDismiss) {
                    Text("知道了")
                }
            }
        },
        dismissButton = if (onSwitchToTargetFolder != null) {
            {
                OutlinedButton(onClick = onDismiss) {
                    Text("取消")
                }
            }
        } else null
    )
}

@Composable
fun DeleteSongConfirmDialog(
    songName: String,
    canRemoveFromRemote: Boolean = false,
    hasOtherPartsInSameVideo: Boolean = false,
    onConfirm: () -> Unit = {},
    onConfirmWithRemote: ((removeFromRemote: Boolean) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var removeFromRemote by remember(songName, canRemoveFromRemote, hasOtherPartsInSameVideo) {
        mutableStateOf(false)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("删除曲目「$songName」？") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (removeFromRemote && !hasOtherPartsInSameVideo) {
                        "将从本地曲库永久删除该条目、移出相关歌单与点歌历史，并同步从Bilibili原收藏夹移出对应视频"
                    } else {
                        "将从本地曲库永久删除该条目、移出相关歌单与点歌历史（不会影响Bilibili原收藏夹）"
                    }
                )
                if (canRemoveFromRemote) {
                    val checkboxEnabled = !hasOtherPartsInSameVideo
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .toggleable(
                                    value = removeFromRemote && checkboxEnabled,
                                    enabled = checkboxEnabled,
                                    role = Role.Checkbox,
                                    onValueChange = { removeFromRemote = it }
                                )
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = removeFromRemote && checkboxEnabled,
                                onCheckedChange = null,
                                enabled = checkboxEnabled,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "同时移出Bilibili原收藏夹",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (checkboxEnabled) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        if (hasOtherPartsInSameVideo) {
                            Text(
                                text = "该视频包含多个分P曲目，仅删除当前分P时不会移出原收藏夹",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 34.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val shouldSyncRemote = canRemoveFromRemote && !hasOtherPartsInSameVideo && removeFromRemote
                    if (onConfirmWithRemote != null) {
                        onConfirmWithRemote(shouldSyncRemote)
                    } else {
                        onConfirm()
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
            OutlinedButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
