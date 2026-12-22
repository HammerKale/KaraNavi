package com.karanavi.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.karanavi.app.data.db.dao.PendingRemovalVideoItem
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.domain.dedup.DuplicateGroupAssigner
import com.karanavi.app.domain.model.DefaultVocalTrack
import java.util.Locale

private data class PendingRemoteConfirmAction(
    val title: String,
    val message: String,
    val onConfirm: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicateResolutionSheet(
    duplicateSongs: List<SongItem>,
    pendingRemovalVideos: List<PendingRemovalVideoItem> = emptyList(),
    trashCount: Int = 0,
    canRemoveFromRemote: Boolean = false,
    onOpenTrash: () -> Unit = {},
    onDismiss: () -> Unit,
    onOpenInBilibili: (song: SongItem, pageNum: Int?) -> Unit,
    onResolveGroup: (keepIds: List<Long>, discardIds: List<Long>, removeFromRemote: Boolean) -> Unit,
    onIgnoreAll: () -> Unit,
    onKeepPendingVideo: (bvid: String) -> Unit = {},
    onRemovePendingVideo: (bvid: String, removeFromRemote: Boolean) -> Unit = { _, _ -> }
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var inspectingSong by remember { mutableStateOf<SongItem?>(null) }
    var syncRemoveFromRemote by remember(canRemoveFromRemote) { mutableStateOf(false) }
    var showIgnoreAllConfirm by remember { mutableStateOf(false) }
    var pendingRemoteConfirm by remember { mutableStateOf<PendingRemoteConfirmAction?>(null) }
    val checkedIdsByGroup = remember { mutableStateMapOf<Int, Set<Long>>() }

    val pendingRemovalBvids = remember(pendingRemovalVideos) {
        pendingRemovalVideos.map { it.bvid }.toSet()
    }
    val invalidPendingRemovalBvids = remember(pendingRemovalVideos) {
        pendingRemovalVideos
            .filter { DuplicateGroupAssigner.isInvalidPlaceholderTitle(it.title) }
            .map { it.bvid }
            .toSet()
    }

    // 兼容旧库中已被错误合并到同一重复组的「已失效视频」：拆分为单独卡片，不再归为多版本
    val legacyInvalidSongs = remember(duplicateSongs, pendingRemovalBvids) {
        duplicateSongs.filter { song ->
            val rawName = song.cleanSongName.ifBlank { song.partTitle }
            (DuplicateGroupAssigner.isInvalidPlaceholderTitle(rawName) ||
                DuplicateGroupAssigner.isInvalidPlaceholderTitle(song.videoTitle)) &&
                song.bvid !in pendingRemovalBvids
        }
    }

    val groupedList = remember(duplicateSongs) {
        duplicateSongs
            .filter { song ->
                val rawName = song.cleanSongName.ifBlank { song.partTitle }
                song.duplicateGroupId != null &&
                    !DuplicateGroupAssigner.isInvalidPlaceholderTitle(rawName) &&
                    !DuplicateGroupAssigner.isInvalidPlaceholderTitle(song.videoTitle)
            }
            .groupBy { it.duplicateGroupId!! }
            .filterValues { it.size >= 2 }
            .entries
            .toList()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            val totalIndividualCards = pendingRemovalVideos.size + legacyInvalidSongs.size
            val totalPendingCount = totalIndividualCards + groupedList.size
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "待确认（$totalPendingCount 项）",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "已取消收藏或已失效的视频按单个条目展示，可逐个保留或移除；疑似重复曲目支持按需保留或全部删除",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = onOpenTrash,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestoreFromTrash,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (trashCount > 0) "回收站($trashCount)" else "回收站",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    if (totalPendingCount > 0) {
                        TextButton(
                            onClick = { showIgnoreAllConfirm = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text("全部保留", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            if (canRemoveFromRemote && totalPendingCount > 0) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .toggleable(
                            value = syncRemoveFromRemote,
                            role = Role.Checkbox,
                            onValueChange = { syncRemoveFromRemote = it }
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = syncRemoveFromRemote,
                            onCheckedChange = null,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "移除条目时同时移出Bilibili原收藏夹",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "含其他未删分P的多P视频会自动跳过远端移出",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (totalPendingCount == 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "已处理完所有待确认项",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    if (totalIndividualCards > 0) {
                        item(key = "section_pending_removal", contentType = "section_header") {
                            Text(
                                text = "已取消收藏 / 已失效视频（$totalIndividualCards 个）",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }

                        items(pendingRemovalVideos, key = { "removed_${it.bvid}" }, contentType = { "pending_removal_video" }) { video ->
                            val isInvalidVideo = video.bvid in invalidPendingRemovalBvids
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Rounded.VideoLibrary,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (isInvalidVideo) "视频已失效" else "收藏夹中已不存在",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = video.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val meta = listOfNotNull(
                                        "UP: ${video.upperName}".takeIf { video.upperName.isNotBlank() },
                                        "含 ${video.songCount} 首曲目",
                                        video.bvid
                                    ).joinToString(" · ")
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { onKeepPendingVideo(video.bvid) },
                                            modifier = Modifier.weight(1f),
                                            contentPadding = PaddingValues(vertical = 6.dp),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text("继续保留", style = MaterialTheme.typography.labelMedium)
                                        }
                                        Button(
                                            onClick = {
                                                val willRemoveRemote = syncRemoveFromRemote && isInvalidVideo
                                                if (willRemoveRemote) {
                                                    pendingRemoteConfirm = PendingRemoteConfirmAction(
                                                        title = "同步移出Bilibili收藏夹？",
                                                        message = "将从本地移除「${video.title}」，并同步移出Bilibili原收藏夹（该远端操作不可在回收站撤销）。",
                                                        onConfirm = { onRemovePendingVideo(video.bvid, true) }
                                                    )
                                                } else {
                                                    onRemovePendingVideo(video.bvid, false)
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.error,
                                                contentColor = MaterialTheme.colorScheme.onError
                                            ),
                                            contentPadding = PaddingValues(vertical = 6.dp),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("移除条目", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }

                        items(legacyInvalidSongs, key = { "invalid_song_${it.id}" }, contentType = { "legacy_invalid_song" }) { song ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Rounded.VideoLibrary,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "视频已失效",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = song.cleanSongName.ifBlank { song.videoTitle },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val meta = listOfNotNull(
                                        "UP: ${song.upperName}".takeIf { song.upperName.isNotBlank() },
                                        "${song.bvid} P${song.pageNum}"
                                    ).joinToString(" · ")
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { onResolveGroup(listOf(song.id), emptyList(), false) },
                                            modifier = Modifier.weight(1f),
                                            contentPadding = PaddingValues(vertical = 6.dp),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text("继续保留", style = MaterialTheme.typography.labelMedium)
                                        }
                                        Button(
                                            onClick = {
                                                if (syncRemoveFromRemote) {
                                                    pendingRemoteConfirm = PendingRemoteConfirmAction(
                                                        title = "同步移出Bilibili收藏夹？",
                                                        message = "将从本地移除「${song.cleanSongName.ifBlank { song.videoTitle }}」，并同步移出Bilibili原收藏夹（远端操作不可在回收站撤销）。",
                                                        onConfirm = { onResolveGroup(emptyList(), listOf(song.id), true) }
                                                    )
                                                } else {
                                                    onResolveGroup(emptyList(), listOf(song.id), false)
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.error,
                                                contentColor = MaterialTheme.colorScheme.onError
                                            ),
                                            contentPadding = PaddingValues(vertical = 6.dp),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("移除条目", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (groupedList.isNotEmpty() && totalIndividualCards > 0) {
                        item(key = "section_duplicates", contentType = "section_header") {
                            Text(
                                text = "疑似重复曲目（${groupedList.size} 组）",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }

                    items(groupedList, key = { it.key }, contentType = { "duplicate_group" }) { (groupKey, groupSongs) ->
                        val defaultChecked = remember(groupKey, groupSongs) {
                            val defaultBest = groupSongs.maxWithOrNull(
                                compareBy<SongItem> { it.isStarred }.thenBy { it.hasVocalVariants }
                            )
                            if (defaultBest != null) setOf(defaultBest.id) else emptySet()
                        }
                        val validIds = remember(groupSongs) { groupSongs.map { it.id }.toSet() }
                        val checkedIdSet = (checkedIdsByGroup[groupKey] ?: defaultChecked)
                            .filterTo(mutableSetOf()) { it in validIds }

                        DuplicateGroupCard(
                            groupSongs = groupSongs,
                            checkedIdSet = checkedIdSet,
                            onCheckedChange = { updated -> checkedIdsByGroup[groupKey] = updated },
                            onInspectSong = { inspectingSong = it },
                            onResolveGroup = { keepIds, discardIds ->
                                val willRemoveRemote = syncRemoveFromRemote && discardIds.isNotEmpty()
                                if (willRemoveRemote) {
                                    pendingRemoteConfirm = PendingRemoteConfirmAction(
                                        title = "同步移出Bilibili收藏夹？",
                                        message = "将从本地移除 ${discardIds.size} 个未勾选版本，并同步移出Bilibili原收藏夹（远端移出不可在回收站撤销）。",
                                        onConfirm = {
                                            checkedIdsByGroup.remove(groupKey)
                                            onResolveGroup(keepIds, discardIds, true)
                                        }
                                    )
                                } else {
                                    checkedIdsByGroup.remove(groupKey)
                                    onResolveGroup(keepIds, discardIds, false)
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showIgnoreAllConfirm) {
        AlertDialog(
            onDismissRequest = { showIgnoreAllConfirm = false },
            title = { Text("全部保留待确认项？") },
            text = {
                Text("将保留当前全部疑似重复版本以及已取消收藏/失效条目并清除待确认提示（已保留条目可在曲库中随时手动删除）。")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showIgnoreAllConfirm = false
                        onIgnoreAll()
                    }
                ) {
                    Text("确认全部保留")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showIgnoreAllConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }

    pendingRemoteConfirm?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingRemoteConfirm = null },
            title = { Text(action.title) },
            text = { Text(action.message) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRemoteConfirm = null
                        action.onConfirm()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("确认移除")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingRemoteConfirm = null }) {
                    Text("取消")
                }
            }
        )
    }

    inspectingSong?.let { song ->
        DuplicateSongInfoDialog(
            song = song,
            onOpenInBilibili = { pageNum ->
                onOpenInBilibili(song, pageNum)
            },
            onDismiss = { inspectingSong = null }
        )
    }
}

@Composable
private fun DuplicateGroupCard(
    groupSongs: List<SongItem>,
    checkedIdSet: Set<Long>,
    onCheckedChange: (Set<Long>) -> Unit,
    onInspectSong: (SongItem) -> Unit,
    onResolveGroup: (keepIds: List<Long>, discardIds: List<Long>) -> Unit
) {
    val (checkedSongs, uncheckedSongs) = remember(groupSongs, checkedIdSet) {
        groupSongs.partition { it.id in checkedIdSet }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.LibraryMusic,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "${groupSongs.first().cleanSongName}（${groupSongs.size} 个版本）",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            groupSongs.forEach { song ->
                val isChecked = song.id in checkedIdSet
                val info = remember(song.id, song.cleanArtist, song.upperName, song.bvid, song.pageNum) {
                    listOfNotNull(
                        song.cleanArtist?.takeIf { it.isNotBlank() },
                        "UP: ${song.upperName}".takeIf { song.upperName.isNotBlank() },
                        "${song.bvid} P${song.pageNum}"
                    ).joinToString(" · ")
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = isChecked,
                            role = Role.Checkbox,
                            onValueChange = { checked ->
                                onCheckedChange(if (checked) checkedIdSet + song.id else checkedIdSet - song.id)
                            }
                        )
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = isChecked,
                        onCheckedChange = null,
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = song.cleanSongName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (song.hasVocalVariants) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = "原伴奏",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = info,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { onInspectSong(song) },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = "查看版本详情",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onResolveGroup(groupSongs.map { it.id }, emptyList())
                    },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 6.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("全部保留", style = MaterialTheme.typography.labelMedium)
                }

                val isDeletingAll = checkedSongs.isEmpty()
                Button(
                    onClick = {
                        onResolveGroup(checkedSongs.map { it.id }, uncheckedSongs.map { it.id })
                    },
                    colors = if (isDeletingAll) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 6.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    if (isDeletingAll) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("全部删除 (${uncheckedSongs.size})", style = MaterialTheme.typography.labelMedium)
                    } else {
                        Text("保留勾选 (${checkedSongs.size})", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DuplicateSongInfoDialog(
    song: SongItem,
    onOpenInBilibili: (pageNum: Int?) -> Unit,
    onDismiss: () -> Unit
) {
    val defaultVocalTrack = LocalDefaultVocalTrack.current
    val onVocalPage = song.onVocalPageNum
    val offVocalPage = song.offVocalPageNum
    val hasDistinctVocalPages = song.hasVocalVariants &&
        onVocalPage != null &&
        offVocalPage != null &&
        onVocalPage != offVocalPage

    var targetPageNum by remember(song.id, defaultVocalTrack) {
        mutableStateOf(
            if (hasDistinctVocalPages) {
                if (defaultVocalTrack == DefaultVocalTrack.ON_VOCAL) onVocalPage else offVocalPage
            } else {
                song.pageNum
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("版本详情", style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (song.videoCoverUrl.isNotBlank()) {
                    BiliCoverImage(
                        url = song.videoCoverUrl,
                        contentDescription = song.cleanSongName,
                        widthPx = 480,
                        heightPx = 270,
                        placeholderIconSize = 28.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(8.dp))
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = song.cleanSongName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (!song.cleanArtist.isNullOrBlank()) {
                        Text(
                            text = song.cleanArtist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        VersionInfoRow(label = "分P名称", value = "P${song.pageNum} · ${song.partTitle.ifBlank { song.videoTitle }}")
                        if (song.videoTitle.isNotBlank() && song.videoTitle != song.partTitle) {
                            VersionInfoRow(label = "原视频标题", value = song.videoTitle)
                        }
                        if (song.hasVocalVariants) {
                            val vocalDetail = listOfNotNull(
                                song.onVocalPageNum?.let { "原唱P$it" },
                                song.offVocalPageNum?.let { "伴奏P$it" }
                            ).joinToString(" / ")
                            if (vocalDetail.isNotBlank()) {
                                VersionInfoRow(label = "原伴奏分P", value = vocalDetail)
                            }
                        }
                        if (song.upperName.isNotBlank()) {
                            VersionInfoRow(label = "UP主", value = song.upperName)
                        }
                        val metaParts = listOfNotNull(
                            song.bvid,
                            song.duration.takeIf { it > 0 }?.let { formatSongDuration(it) },
                            song.language?.takeIf { it.isNotBlank() },
                            song.minCategoryName?.takeIf { it.isNotBlank() }
                        ).joinToString(" · ")
                        VersionInfoRow(label = "视频信息", value = metaParts)
                    }
                }

                if (hasDistinctVocalPages) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "选择要跳转的Bilibili分P",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = targetPageNum == offVocalPage,
                                onClick = { targetPageNum = offVocalPage },
                                label = { Text("伴奏 (P$offVocalPage)") }
                            )
                            FilterChip(
                                selected = targetPageNum == onVocalPage,
                                onClick = { targetPageNum = onVocalPage },
                                label = { Text("原唱 (P$onVocalPage)") }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onOpenInBilibili(targetPageNum) },
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("跳转Bilibili P$targetPageNum")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("关闭")
            }
        }
    )
}

@Composable
private fun VersionInfoRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

private fun formatSongDuration(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return String.format(Locale.US, "%d:%02d", mins, secs)
}
