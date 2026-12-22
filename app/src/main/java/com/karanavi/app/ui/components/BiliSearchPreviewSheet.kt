package com.karanavi.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.data.repository.BiliVideoPreviewData
import com.karanavi.app.domain.model.BiliSearchVideoItem
import com.karanavi.app.domain.model.DefaultVocalTrack
import com.karanavi.app.domain.model.PlayTargetMode
import java.util.Locale

private val SearchCardShape = RoundedCornerShape(10.dp)
private val SearchThumbShape = RoundedCornerShape(6.dp)
private val DurationBadgeShape = RoundedCornerShape(4.dp)

@Composable
fun BiliSearchPromptCard(
    isSearching: Boolean,
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = SearchCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "没找到想要的伴奏？",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            FilledTonalButton(
                onClick = onSearchClick,
                enabled = !isSearching,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.height(34.dp)
            ) {
                if (isSearching) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("搜索中...", style = MaterialTheme.typography.labelMedium)
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("在Bilibili搜索", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
fun BiliSearchResultCard(
    item: BiliSearchVideoItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val metaText = remember(item.author, item.playCount, item.bvid) {
        buildList {
            if (item.author.isNotBlank()) add("UP: ${item.author}")
            if (item.playCount > 0L) add("${formatPlayCount(item.playCount)}播放")
            add(item.bvid)
        }.joinToString(" · ")
    }

    Surface(
        onClick = onClick,
        shape = SearchCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 86.dp, height = 54.dp)
                    .clip(SearchThumbShape)
            ) {
                BiliCoverImage(
                    url = item.coverUrl,
                    contentDescription = item.title,
                    widthPx = 192,
                    heightPx = 120,
                    placeholderIconSize = 18.dp,
                    modifier = Modifier.fillMaxSize()
                )
                if (item.durationText.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(3.dp)
                            .clip(DurationBadgeShape)
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = item.durationText,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BiliSearchPreviewSheet(
    item: BiliSearchVideoItem,
    isLoading: Boolean,
    detail: BiliVideoPreviewData?,
    error: String?,
    isCollecting: Boolean,
    collectedFolderIds: Set<Long>,
    ownedFolders: List<FolderWithStats>,
    allFolders: List<FolderWithStats>,
    playTargetMode: PlayTargetMode,
    onRetryLoad: () -> Unit,
    onPlayTempSong: (tempSong: SongItem, pageNum: Int) -> Unit,
    onCollectToFolder: (mediaId: Long) -> Unit,
    onGoSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scrollState = rememberScrollState()
    val defaultVocalTrack = LocalDefaultVocalTrack.current
    val vocalSplit = detail?.vocalSplit
    val pages = detail?.pages.orEmpty()

    var selectedPageNum by remember(item.bvid, detail?.aid, defaultVocalTrack) {
        val initial = when {
            vocalSplit?.hasVocalVariants == true -> if (defaultVocalTrack == DefaultVocalTrack.ON_VOCAL) {
                vocalSplit.onVocalPageNum ?: vocalSplit.offVocalPageNum ?: 1
            } else {
                vocalSplit.offVocalPageNum ?: vocalSplit.onVocalPageNum ?: 1
            }
            pages.isNotEmpty() -> pages.first().page
            else -> 1
        }
        mutableIntStateOf(initial)
    }
    var showFolderPicker by remember(item.bvid) { mutableStateOf(false) }

    val existingIds = remember(detail?.existingFolderIds, collectedFolderIds) {
        (detail?.existingFolderIds.orEmpty()) + collectedFolderIds
    }
    val existingFolderNames = remember(existingIds, allFolders) {
        allFolders.filter { it.mediaId in existingIds }
            .map { it.title.ifBlank { "ml${it.mediaId}" } }
    }
    val extraPages = remember(pages, vocalSplit) {
        if (vocalSplit == null) emptyList()
        else pages.filter { it.page != vocalSplit.offVocalPageNum && it.page != vocalSplit.onVocalPageNum }
    }
    val selectedPageObj = remember(pages, selectedPageNum) {
        pages.firstOrNull { it.page == selectedPageNum }
    }
    val innerScrollIsolation = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset = if (available.y < 0f) Offset(0f, available.y) else Offset.Zero
        }
    }

    LaunchedEffect(showFolderPicker) {
        if (showFolderPicker) {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val coverUrl = detail?.coverUrl?.ifBlank { item.coverUrl } ?: item.coverUrl
            if (coverUrl.isNotBlank()) {
                BiliCoverImage(
                    url = coverUrl,
                    contentDescription = item.title,
                    widthPx = 480,
                    heightPx = 270,
                    placeholderIconSize = 28.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(10.dp))
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = detail?.title ?: item.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                val infoLine = remember(detail?.upperName, item.author, item.durationText, item.bvid) {
                    buildList {
                        val up = detail?.upperName?.ifBlank { item.author } ?: item.author
                        if (up.isNotBlank()) add("UP: $up")
                        if (item.durationText.isNotBlank()) add(item.durationText)
                        add(item.bvid)
                    }.joinToString(" · ")
                }
                Text(
                    text = infoLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (existingFolderNames.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = "已在本地曲库：${existingFolderNames.joinToString("、")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            when {
                isLoading -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "正在加载视频分P信息...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                error != null -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = error,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = onRetryLoad,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Text("重试", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                detail != null && pages.size > 1 -> {
                    if (vocalSplit != null && vocalSplit.hasVocalVariants) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "已识别原唱 / 伴奏分P（共 ${pages.size}P）",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                vocalSplit.offVocalPageNum?.let { offP ->
                                    FilterChip(
                                        selected = selectedPageNum == offP,
                                        onClick = { selectedPageNum = offP },
                                        label = { Text("伴奏 (P$offP)") }
                                    )
                                }
                                vocalSplit.onVocalPageNum?.let { onP ->
                                    FilterChip(
                                        selected = selectedPageNum == onP,
                                        onClick = { selectedPageNum = onP },
                                        label = { Text("原唱 (P$onP)") }
                                    )
                                }
                                extraPages.forEach { p ->
                                    FilterChip(
                                        selected = selectedPageNum == p.page,
                                        onClick = { selectedPageNum = p.page },
                                        label = {
                                            Text(
                                                text = "P${p.page} ${p.part}",
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "选择播放分P（共 ${pages.size}P）",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 180.dp)
                                        .nestedScroll(innerScrollIsolation)
                                ) {
                                    itemsIndexed(
                                        items = pages,
                                        key = { _, p -> p.page },
                                        contentType = { _, _ -> "preview_page" }
                                    ) { index, page ->
                                        val isSelected = selectedPageNum == page.page
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { selectedPageNum = page.page }
                                                .background(
                                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                                    else Color.Transparent
                                                )
                                                .padding(horizontal = 12.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "P${page.page}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = page.part.ifBlank { "分P ${page.page}" },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (isSelected) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = "已选",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        if (index < pages.lastIndex) {
                                            HorizontalDivider(
                                                thickness = 0.5.dp,
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 操作按钮区：开唱 + 一键收藏
            val tempSong = remember(item, detail, selectedPageNum, selectedPageObj) {
                SongItem(
                    id = -1L,
                    mediaId = 0L,
                    bvid = item.bvid,
                    pageNum = selectedPageNum,
                    cid = selectedPageObj?.cid ?: 0L,
                    partTitle = selectedPageObj?.part ?: detail?.title ?: item.title,
                    duration = selectedPageObj?.duration ?: detail?.totalDuration ?: item.durationSeconds,
                    cleanSongName = detail?.cleanSongName ?: item.title,
                    cleanArtist = detail?.upperName?.ifBlank { item.author } ?: item.author,
                    language = null,
                    isManuallyEdited = false,
                    duplicateGroupId = null,
                    isStarred = false,
                    hasVocalVariants = vocalSplit?.hasVocalVariants == true,
                    offVocalPageNum = vocalSplit?.offVocalPageNum,
                    onVocalPageNum = vocalSplit?.onVocalPageNum,
                    videoTitle = detail?.title ?: item.title,
                    videoCoverUrl = coverUrl,
                    upperName = detail?.upperName ?: item.author,
                    pageCount = pages.size.coerceAtLeast(1),
                    favTime = item.pubDate
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onPlayTempSong(tempSong, selectedPageNum) },
                    enabled = !isLoading,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (playTargetMode == PlayTargetMode.DLNA_CAST) {
                            Icons.Rounded.Cast
                        } else {
                            Icons.AutoMirrored.Rounded.OpenInNew
                        },
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (playTargetMode == PlayTargetMode.DLNA_CAST) {
                            if (pages.size > 1) "投屏P$selectedPageNum" else "立即投屏"
                        } else {
                            if (pages.size > 1) "Bilibili打开P$selectedPageNum" else "Bilibili打开"
                        },
                        maxLines = 1
                    )
                }

                val hasCollectedAny = existingIds.isNotEmpty()
                val singleOwnedAlreadyIn = ownedFolders.size == 1 && ownedFolders.first().mediaId in existingIds
                FilledTonalButton(
                    onClick = {
                        when {
                            ownedFolders.isEmpty() -> showFolderPicker = true
                            ownedFolders.size == 1 -> {
                                if (!singleOwnedAlreadyIn) {
                                    onCollectToFolder(ownedFolders.first().mediaId)
                                }
                            }
                            else -> showFolderPicker = !showFolderPicker
                        }
                    },
                    enabled = detail != null && !isCollecting && !singleOwnedAlreadyIn,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (isCollecting) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("收藏中...", maxLines = 1)
                    } else {
                        Icon(
                            imageVector = if (hasCollectedAny) Icons.Rounded.BookmarkAdded else Icons.Rounded.BookmarkAdd,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when {
                                singleOwnedAlreadyIn -> "已在曲库"
                                hasCollectedAny -> "已收藏入库"
                                else -> "收藏进曲库"
                            },
                            maxLines = 1
                        )
                    }
                }
            }

            if (showFolderPicker) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (ownedFolders.isEmpty()) {
                            Text(
                                text = "登录Bilibili账号并添加收藏夹后即可一键收藏",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onGoSettings()
                                },
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text("前往设置页")
                            }
                        } else {
                            Text(
                                text = "选择收藏夹：",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ownedFolders.forEach { folder ->
                                    val alreadyIn = folder.mediaId in existingIds
                                    FilterChip(
                                        selected = alreadyIn,
                                        onClick = {
                                            showFolderPicker = false
                                            onCollectToFolder(folder.mediaId)
                                        },
                                        enabled = !isCollecting && !alreadyIn,
                                        label = {
                                            Text(
                                                text = if (alreadyIn) "${folder.title} ✓" else folder.title,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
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

private fun formatPlayCount(count: Long): String = when {
    count >= 100_000_000L -> String.format(Locale.US, "%.1f亿", count / 100_000_000.0)
    count >= 10_000L -> String.format(Locale.US, "%.1f万", count / 10_000.0)
    else -> count.toString()
}
