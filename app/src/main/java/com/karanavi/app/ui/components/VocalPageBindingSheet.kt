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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.domain.model.DefaultVocalTrack
import com.karanavi.app.domain.model.VideoPageInfo

private val BindingCardShape = RoundedCornerShape(10.dp)
private val BindingBadgeShape = RoundedCornerShape(6.dp)

data class VocalBindingRequest(
    val song: SongItem,
    val initialTrack: DefaultVocalTrack = DefaultVocalTrack.ON_VOCAL
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VocalPageBindingSheet(
    song: SongItem,
    initialTrack: DefaultVocalTrack,
    onFetchPages: suspend (String) -> List<VideoPageInfo>,
    onPreviewPage: (Int) -> Unit,
    onDismiss: () -> Unit,
    onSave: (offVocalPageNum: Int, onVocalPageNum: Int, fetchedPageCount: Int) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val initialOffPage = remember(song.id, song.offVocalPageNum, song.pageNum) {
        (song.offVocalPageNum ?: song.pageNum).coerceAtLeast(1)
    }
    val initialOnPage = remember(song.id, song.onVocalPageNum, initialOffPage) {
        val rawOn = song.onVocalPageNum
        when {
            rawOn != null && rawOn > 0 && rawOn != initialOffPage -> rawOn
            initialOffPage == 1 -> 2
            else -> 1
        }
    }

    var editingTrack by remember(song.id, initialTrack) { mutableStateOf(initialTrack) }
    var selectedOnPage by remember(song.id) { mutableIntStateOf(initialOnPage) }
    var selectedOffPage by remember(song.id) { mutableIntStateOf(initialOffPage) }

    var fetchedPages by remember(song.bvid) { mutableStateOf<List<VideoPageInfo>>(emptyList()) }
    var isLoading by remember(song.bvid) { mutableStateOf(true) }
    var loadFailed by remember(song.bvid) { mutableStateOf(false) }
    var reloadKey by remember(song.bvid) { mutableIntStateOf(0) }
    var fallbackPageCount by remember(song.id, song.pageCount, initialOnPage, initialOffPage) {
        mutableIntStateOf(maxOf(song.pageCount, initialOnPage, initialOffPage, 2))
    }

    LaunchedEffect(song.bvid, reloadKey) {
        isLoading = true
        loadFailed = false
        val pages = runCatching { onFetchPages(song.bvid) }.getOrDefault(emptyList())
        fetchedPages = pages.sortedBy { it.page }
        isLoading = false
        loadFailed = pages.isEmpty()
        if (pages.isNotEmpty()) {
            fallbackPageCount = maxOf(fallbackPageCount, pages.maxOf { it.page })
        }
    }

    val displayPages = remember(fetchedPages, fallbackPageCount, selectedOnPage, selectedOffPage) {
        if (fetchedPages.isNotEmpty()) {
            fetchedPages
        } else {
            val count = maxOf(fallbackPageCount, selectedOnPage, selectedOffPage, 2)
            (1..count).map { p ->
                VideoPageInfo(
                    cid = 0L,
                    page = p,
                    part = "第 $p P",
                    duration = 0
                )
            }
        }
    }

    fun selectPageForActiveTrack(pageNum: Int) {
        when (editingTrack) {
            DefaultVocalTrack.ON_VOCAL -> {
                if (pageNum == selectedOffPage) {
                    val prevOn = selectedOnPage
                    selectedOnPage = pageNum
                    selectedOffPage = prevOn
                } else {
                    selectedOnPage = pageNum
                }
            }
            DefaultVocalTrack.OFF_VOCAL -> {
                if (pageNum == selectedOnPage) {
                    val prevOff = selectedOffPage
                    selectedOffPage = pageNum
                    selectedOnPage = prevOff
                } else {
                    selectedOffPage = pageNum
                }
            }
        }
    }

    val canSave = selectedOnPage > 0 && selectedOffPage > 0 && selectedOnPage != selectedOffPage

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "绑定原唱 / 伴奏分P",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${song.cleanSongName} · ${song.bvid}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // 顶部音轨切换卡 + 一键互换
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TrackTargetSelectorCard(
                    label = "原唱",
                    pageNum = selectedOnPage,
                    selected = editingTrack == DefaultVocalTrack.ON_VOCAL,
                    onClick = { editingTrack = DefaultVocalTrack.ON_VOCAL },
                    modifier = Modifier.weight(1f)
                )

                FilledTonalIconButton(
                    onClick = {
                        val tmp = selectedOnPage
                        selectedOnPage = selectedOffPage
                        selectedOffPage = tmp
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = "互换原唱与伴奏分P",
                        modifier = Modifier.size(20.dp)
                    )
                }

                TrackTargetSelectorCard(
                    label = "伴奏",
                    pageNum = selectedOffPage,
                    selected = editingTrack == DefaultVocalTrack.OFF_VOCAL,
                    onClick = { editingTrack = DefaultVocalTrack.OFF_VOCAL },
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (editingTrack == DefaultVocalTrack.ON_VOCAL) {
                        "点击下方分P，将其设为「原唱」"
                    } else {
                        "点击下方分P，将其设为「伴奏」"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                if (loadFailed && !isLoading) {
                    TextButton(
                        onClick = { reloadKey++ },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("重试拉取", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            if (isLoading) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                    Text(
                        text = "正在拉取 Bilibili 分P标题...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (loadFailed) {
                Text(
                    text = "未能拉取远端分P标题，已按分P序号列出（可离线手动指定）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(displayPages, key = { it.page }) { page ->
                    val isOn = page.page == selectedOnPage
                    val isOff = page.page == selectedOffPage
                    val isActiveTarget = (editingTrack == DefaultVocalTrack.ON_VOCAL && isOn) ||
                        (editingTrack == DefaultVocalTrack.OFF_VOCAL && isOff)

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(BindingCardShape)
                            .clickable { selectPageForActiveTrack(page.page) },
                        shape = BindingCardShape,
                        color = when {
                            isActiveTarget -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            isOn || isOff -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
                            else -> MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        border = BorderStroke(
                            width = if (isActiveTarget) 1.5.dp else 0.5.dp,
                            color = if (isActiveTarget) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = if (isActiveTarget) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                shape = BindingBadgeShape
                            ) {
                                Text(
                                    text = "P${page.page}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isActiveTarget) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = page.part.ifBlank { "第 ${page.page} P" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isOn || isOff) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (page.duration > 0) {
                                    Text(
                                        text = formatPageDuration(page.duration),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(6.dp))

                            if (isOn) {
                                TrackRoleTag(
                                    text = "原唱",
                                    emphasized = false
                                )
                            }
                            if (isOff) {
                                TrackRoleTag(
                                    text = "伴奏",
                                    emphasized = true
                                )
                            }

                            IconButton(
                                onClick = { onPreviewPage(page.page) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "试播 P${page.page}",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                if (fetchedPages.isEmpty() && !isLoading) {
                    item(key = "add_fallback_page") {
                        OutlinedButton(
                            onClick = { fallbackPageCount++ },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("增加分P序号 (P${fallbackPageCount + 1})")
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            Text(
                text = "保存后会锁定手动绑定，后续同步不会覆盖；长按卡片上的「伴奏」或「原唱」小标可随时调整。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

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
                    onClick = {
                        onSave(selectedOffPage, selectedOnPage, displayPages.size)
                    },
                    enabled = canSave,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("保存绑定")
                }
            }
        }
    }
}

@Composable
private fun TrackTargetSelectorCard(
    label: String,
    pageNum: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(BindingCardShape)
            .clickable(onClick = onClick),
        shape = BindingCardShape,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 0.5.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "P$pageNum",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun TrackRoleTag(
    text: String,
    emphasized: Boolean
) {
    Surface(
        shape = BindingBadgeShape,
        color = if (emphasized) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.tertiaryContainer
        }
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (emphasized) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onTertiaryContainer
                }
            )
        }
    }
}

private fun formatPageDuration(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return "%d:%02d".format(mins, secs)
}
