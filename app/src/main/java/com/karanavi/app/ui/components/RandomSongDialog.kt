package com.karanavi.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import kotlin.random.Random

/**
 * 从当前曲目列表按条目随机挑选下一首；若指定 excludeSongId 且存在其他条目，则排除该条目本身
 * （由于伴奏/原唱双P在曲库中已归并为同一 SongItem，排除 id 不会重新随到同一首的另一音轨，
 * 但同一视频下的其余不同歌曲条目仍可被抽中）。
 */
fun pickNextRandomSong(
    candidates: List<SongItem>,
    excludeSongId: Long? = null,
    random: Random = Random.Default
): SongItem? {
    val size = candidates.size
    if (size == 0) return null
    if (excludeSongId == null || size == 1) {
        return candidates[random.nextInt(size)]
    }
    // 零拷贝期望 O(1) 抽样：首次未撞到排除项直接返回，撞到时在非排除项中均匀抽取
    val firstPick = candidates[random.nextInt(size)]
    if (firstPick.id != excludeSongId) return firstPick

    var eligibleCount = 0
    for (i in 0 until size) {
        if (candidates[i].id != excludeSongId) eligibleCount++
    }
    if (eligibleCount == 0) return firstPick

    var target = random.nextInt(eligibleCount)
    for (i in 0 until size) {
        val song = candidates[i]
        if (song.id != excludeSongId) {
            if (target == 0) return song
            target--
        }
    }
    return firstPick
}

/**
 * 随机选曲预览弹窗：展示曲目详情、可选伴奏/原唱分P，并提供“换一首”与“唱这首”。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RandomSongDialog(
    song: SongItem,
    canReroll: Boolean,
    onReroll: () -> Unit,
    onSing: (pageNumToPlay: Int?) -> Unit,
    onDismiss: () -> Unit
) {
    // 切换为新随机曲目时默认选中伴奏，用户可在弹窗中切换原唱
    var useOffVocal by remember(song.id) { mutableStateOf(true) }
    val selectedPageNum = if (song.hasVocalVariants) {
        if (useOffVocal) {
            song.offVocalPageNum ?: song.pageNum
        } else {
            song.onVocalPageNum ?: song.pageNum
        }
    } else {
        null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("随机点歌", style = MaterialTheme.typography.titleLarge)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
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
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (song.pageCount > 1 && !song.hasVocalVariants) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(4.dp),
                                    modifier = Modifier.padding(end = 6.dp)
                                ) {
                                    Text(
                                        text = "P${song.pageNum}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Text(
                                text = song.cleanSongName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        val metaParts = buildList {
                            song.cleanArtist?.takeIf { it.isNotBlank() }?.let { add(it) }
                            song.minCategoryName?.takeIf { it.isNotBlank() }?.let { add(it) }
                            song.language?.takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                        if (metaParts.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = metaParts.joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        val sourceTitle = if (song.pageCount > 1 && song.partTitle.isNotBlank()) {
                            song.partTitle
                        } else {
                            song.videoTitle
                        }
                        if (sourceTitle.isNotBlank() && sourceTitle != song.cleanSongName) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = sourceTitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (song.hasVocalVariants) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "选择播放分P",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = useOffVocal,
                            onClick = { useOffVocal = true },
                            label = {
                                Text("伴奏 (P${song.offVocalPageNum ?: song.pageNum})")
                            }
                        )
                        FilterChip(
                            selected = !useOffVocal,
                            onClick = { useOffVocal = false },
                            label = {
                                Text("原唱 (P${song.onVocalPageNum ?: song.pageNum})")
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSing(selectedPageNum) }) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("唱这首")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onReroll,
                enabled = canReroll
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("换一首")
            }
        }
    )
}
