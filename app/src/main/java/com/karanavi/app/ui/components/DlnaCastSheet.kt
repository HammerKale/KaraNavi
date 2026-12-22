package com.karanavi.app.ui.components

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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.karanavi.app.cast.CastQueueItem
import com.karanavi.app.cast.CastUiState
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.domain.model.CastQualityPreference
import com.karanavi.app.domain.model.DlnaDevice
import com.karanavi.app.domain.model.PlayTargetMode
import java.net.URI
import java.util.Locale

private fun formatMmSs(totalSec: Int): String {
    val safe = totalSec.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return String.format(Locale.US, "%d:%02d", mins, secs)
}

/**
 * 全局投屏控制条：展示当前电视投屏状态、原伴奏一键切换、播放进度、待唱队列入口与异常重试/回退 B 站。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CastStatusBanner(
    castState: CastUiState,
    onTogglePauseResume: () -> Unit,
    onStop: () -> Unit,
    onSwitchVocalTrack: () -> Unit = {},
    onPlayNext: () -> Unit = {},
    onRetryCast: () -> Unit = {},
    onOpenController: () -> Unit = {},
    onOpenDevicePicker: () -> Unit,
    onFallbackBilibili: (SongItem, Int?) -> Unit,
    onDismissFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visible = castState.isResolving ||
        castState.isCasting ||
        castState.queue.isNotEmpty() ||
        !castState.statusMessage.isNullOrBlank() ||
        !castState.errorMessage.isNullOrBlank()

    AnimatedVisibility(
        visible = visible,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier
    ) {
        val isError = !castState.errorMessage.isNullOrBlank()
        val containerColor = if (isError) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        }
        val contentColor = if (isError) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onSecondaryContainer
        }
        val activeSong = castState.castingSong
        val currentPage = castState.castingPageNum ?: activeSong?.pageNum
        val isPlayingOffVocal = activeSong?.hasVocalVariants == true && currentPage == activeSong.offVocalPageNum
        val activeTrackBadge = when {
            activeSong?.hasVocalVariants != true -> null
            isPlayingOffVocal -> "伴奏"
            else -> "原唱"
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = containerColor,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = !isError && (castState.isCasting || castState.queue.isNotEmpty())) {
                    onOpenController()
                }
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val coverUrl = activeSong?.videoCoverUrl
                        when {
                            castState.isResolving -> {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = contentColor
                                )
                            }
                            !isError && castState.isCasting && !coverUrl.isNullOrBlank() -> {
                                BiliCoverImage(
                                    url = coverUrl,
                                    contentDescription = activeSong.cleanSongName,
                                    widthPx = 160,
                                    heightPx = 100,
                                    placeholderIconSize = 14.dp,
                                    modifier = Modifier
                                        .size(width = 44.dp, height = 30.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                )
                            }
                            else -> {
                                Icon(
                                    imageVector = if (isError) Icons.Rounded.Cast else Icons.Rounded.CastConnected,
                                    contentDescription = null,
                                    tint = contentColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (!isError && castState.isCasting && activeTrackBadge != null) {
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ) {
                                        Text(
                                            text = activeTrackBadge,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = when {
                                        isError -> castState.errorMessage.orEmpty()
                                        castState.isResolving -> castState.statusMessage ?: "正在解析并推送..."
                                        castState.isCasting && activeSong != null -> activeSong.cleanSongName
                                        castState.queue.isNotEmpty() -> "待唱队列 (${castState.queue.size} 首)"
                                        else -> castState.statusMessage.orEmpty()
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = contentColor,
                                    maxLines = if (isError) 2 else 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!isError && castState.isCasting) {
                                val deviceLabel = castState.activeDevice?.friendlyName ?: castState.selectedDevice?.friendlyName
                                val timeLabel = if (castState.durationSec > 0) {
                                    "${formatMmSs(castState.positionSec)} / ${formatMmSs(castState.durationSec)}"
                                } else null
                                val queueHint = if (castState.queue.isNotEmpty()) "待唱 ${castState.queue.size} 首" else null
                                val subText = listOfNotNull(
                                    deviceLabel,
                                    if (castState.isPaused) "已暂停" else timeLabel,
                                    queueHint
                                ).joinToString(" · ")
                                if (subText.isNotBlank()) {
                                    Text(
                                        text = subText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = contentColor.copy(alpha = 0.82f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        if (!isError && castState.isCasting) {
                            if (activeSong?.hasVocalVariants == true) {
                                Surface(
                                    onClick = onSwitchVocalTrack,
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(end = 2.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.SwapHoriz,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = if (isPlayingOffVocal) "切原唱" else "切伴奏",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = onTogglePauseResume,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = if (castState.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                    contentDescription = if (castState.isPaused) "继续播放" else "暂停播放",
                                    tint = contentColor,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            if (castState.queue.isNotEmpty()) {
                                IconButton(
                                    onClick = onPlayNext,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SkipNext,
                                        contentDescription = "切下一首",
                                        tint = contentColor,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = onOpenController,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                    contentDescription = "打开投屏遥控与待唱队列",
                                    tint = contentColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else if (castState.isResolving) {
                            IconButton(
                                onClick = onStop,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "取消投屏",
                                    tint = contentColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else if (!isError && castState.queue.isNotEmpty()) {
                            FilledTonalButton(
                                onClick = onPlayNext,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Text("播放队首", style = MaterialTheme.typography.labelMedium)
                            }
                        } else {
                            IconButton(
                                onClick = onDismissFeedback,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "关闭提示",
                                    tint = contentColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    if (isError) {
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (activeSong != null) {
                                FilledTonalButton(
                                    onClick = onRetryCast,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("重试投屏", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            OutlinedButton(
                                onClick = onOpenDevicePicker,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Text("重选设备", style = MaterialTheme.typography.labelMedium, color = contentColor)
                            }
                            if (activeSong != null) {
                                OutlinedButton(
                                    onClick = {
                                        onDismissFeedback()
                                        onFallbackBilibili(activeSong, castState.castingPageNum)
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = null,
                                        tint = contentColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("B站打开", style = MaterialTheme.typography.labelMedium, color = contentColor)
                                }
                            }
                        }
                    }
                }

                if (!isError && castState.isCasting && castState.durationSec > 0) {
                    val progress = (castState.positionSec.toFloat() / castState.durationSec).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = contentColor.copy(alpha = 0.16f)
                    )
                }
            }
        }
    }
}

/**
 * 投屏完整遥控与待唱队列面板：支持进度拖动、原伴奏切换、电视音量控制、切歌队列管理与改用 B 站打开。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastControlSheet(
    castState: CastUiState,
    onTogglePauseResume: () -> Unit,
    onStop: () -> Unit,
    onSwitchVocalTrack: () -> Unit,
    onSeekTo: (Int) -> Unit,
    onSetVolume: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onPlayNext: () -> Unit,
    onMoveQueueItemToTop: (Long) -> Unit,
    onRemoveFromQueue: (Long) -> Unit,
    onClearQueue: () -> Unit,
    onOpenDevicePicker: () -> Unit,
    onFallbackBilibili: (SongItem, Int?) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val activeSong = castState.castingSong
    val currentPage = castState.castingPageNum ?: activeSong?.pageNum
    val isPlayingOffVocal = activeSong?.hasVocalVariants == true && currentPage == activeSong.offVocalPageNum
    val activeDevice = castState.activeDevice ?: castState.selectedDevice

    var isSeeking by remember { mutableStateOf(false) }
    var sliderPos by remember(castState.positionSec) { mutableFloatStateOf(castState.positionSec.toFloat()) }
    var volumeSlider by remember(castState.volume) { mutableFloatStateOf((castState.volume ?: 50).toFloat()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CastConnected,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = activeDevice?.friendlyName ?: "投屏遥控",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TextButton(onClick = {
                    onDismiss()
                    onOpenDevicePicker()
                }) {
                    Text("切换设备")
                }
            }

            if (activeSong != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        BiliCoverImage(
                            url = activeSong.videoCoverUrl,
                            contentDescription = activeSong.cleanSongName,
                            widthPx = 192,
                            heightPx = 120,
                            modifier = Modifier
                                .size(width = 72.dp, height = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeSong.cleanSongName,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sub = listOfNotNull(
                                activeSong.cleanArtist?.takeIf { it.isNotBlank() },
                                activeSong.minCategoryName?.takeIf { it.isNotBlank() }
                            ).joinToString(" · ")
                            if (sub.isNotBlank()) {
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (activeSong.hasVocalVariants) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = isPlayingOffVocal,
                            onClick = { if (!isPlayingOffVocal) onSwitchVocalTrack() },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            label = { Text("伴奏", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                        SegmentedButton(
                            selected = !isPlayingOffVocal,
                            onClick = { if (isPlayingOffVocal) onSwitchVocalTrack() },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            label = { Text("原唱", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }

                if (castState.durationSec > 0) {
                    Column {
                        Slider(
                            value = (if (isSeeking) sliderPos else castState.positionSec.toFloat())
                                .coerceIn(0f, castState.durationSec.toFloat()),
                            onValueChange = {
                                isSeeking = true
                                sliderPos = it
                            },
                            onValueChangeFinished = {
                                isSeeking = false
                                onSeekTo(sliderPos.toInt())
                            },
                            valueRange = 0f..castState.durationSec.toFloat(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = formatMmSs(if (isSeeking) sliderPos.toInt() else castState.positionSec),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formatMmSs(castState.durationSec),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onTogglePauseResume,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = if (castState.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (castState.isPaused) "继续播放" else "暂停", maxLines = 1)
                    }
                    if (castState.queue.isNotEmpty()) {
                        FilledTonalIconButton(
                            onClick = onPlayNext,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = "切下一首")
                        }
                    }
                    FilledTonalIconButton(
                        onClick = {
                            onStop()
                            onDismiss()
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = "停止投屏")
                    }
                    FilledTonalIconButton(
                        onClick = {
                            onStop()
                            onDismiss()
                            onFallbackBilibili(activeSong, castState.castingPageNum)
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "改用 B 站打开")
                    }
                }

                if (activeDevice?.renderingControlUrl?.isNotBlank() == true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = onToggleMute,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = if (castState.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = if (castState.isMuted) "取消静音" else "静音",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Slider(
                            value = volumeSlider.coerceIn(0f, 100f),
                            onValueChange = { volumeSlider = it },
                            onValueChangeFinished = { onSetVolume(volumeSlider.toInt()) },
                            valueRange = 0f..100f,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${volumeSlider.toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(36.dp)
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "待唱队列 (${castState.queue.size})",
                    style = MaterialTheme.typography.titleSmall
                )
                if (castState.queue.isNotEmpty()) {
                    TextButton(onClick = onClearQueue) {
                        Text("清空队列", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            if (castState.queue.isEmpty()) {
                Text(
                    text = "队列为空。可在曲目右侧菜单选择「加入待唱队列」，当前歌曲播完后将自动接续播放。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    castState.queue.forEachIndexed { index, item ->
                        QueueItemRow(
                            index = index,
                            item = item,
                            onMoveToTop = { onMoveQueueItemToTop(item.id) },
                            onRemove = { onRemoveFromQueue(item.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueItemRow(
    index: Int,
    item: CastQueueItem,
    onMoveToTop: () -> Unit,
    onRemove: () -> Unit
) {
    val trackHint = when {
        item.song.hasVocalVariants && item.pageNum == item.song.offVocalPageNum -> "伴奏"
        item.song.hasVocalVariants && item.pageNum == item.song.onVocalPageNum -> "原唱"
        else -> null
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${index + 1}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.width(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.song.cleanSongName,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = listOfNotNull(
                    item.song.cleanArtist?.takeIf { it.isNotBlank() },
                    trackHint
                ).joinToString(" · ")
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (index > 0) {
                IconButton(onClick = onMoveToTop, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.VerticalAlignTop,
                        contentDescription = "置顶下一首",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            IconButton(onClick = onRemove, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "移出队列",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DlnaDevicePickerSheet(
    castState: CastUiState,
    playTargetMode: PlayTargetMode,
    castQualityPreference: CastQualityPreference = CastQualityPreference.AUTO,
    onSelectPlayTargetMode: (PlayTargetMode) -> Unit,
    onSelectCastQuality: (CastQualityPreference) -> Unit = {},
    onScanClick: () -> Unit,
    onSelectDevice: (DlnaDevice?) -> Unit,
    onAddManualDevice: (name: String, url: String, onResult: (Boolean) -> Unit) -> Unit,
    onClearManualError: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scrollState = rememberScrollState()
    var showManualEntry by remember { mutableStateOf(false) }
    var manualName by remember { mutableStateOf("") }
    var manualUrl by remember { mutableStateOf("") }

    LaunchedEffect(showManualEntry) {
        if (showManualEntry) {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    val displayDevices = remember(castState.devices, castState.selectedDevice) {
        val selected = castState.selectedDevice
        if (selected != null && castState.devices.none { it.avTransportControlUrl == selected.avTransportControlUrl }) {
            listOf(selected) + castState.devices
        } else {
            castState.devices
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = "投屏与播放方式",
                style = MaterialTheme.typography.titleLarge
            )

            Spacer(modifier = Modifier.height(10.dp))

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val modes = PlayTargetMode.entries
                modes.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = playTargetMode == mode,
                        onClick = { onSelectPlayTargetMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                        label = { Text(mode.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }

            if (playTargetMode == PlayTargetMode.BILIBILI_CLIENT) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "当前已设为「跳转Bilibili」，点击歌曲将直接唤起 B 站客户端并定位到对应分P。如需投屏至电视，请切换到「DLNA投屏」。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
                return@Column
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "偏好投屏画质（下次投屏生效）",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val qualities = CastQualityPreference.entries
                qualities.forEachIndexed { index, pref ->
                    SegmentedButton(
                        selected = castQualityPreference == pref,
                        onClick = { onSelectCastQuality(pref) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = qualities.size),
                        icon = {},
                        label = {
                            Text(
                                text = pref.label,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }

            if (castState.pendingSong != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "选择电视后立即投屏：《${castState.pendingSong.cleanSongName}》",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "局域网设备",
                    style = MaterialTheme.typography.titleMedium
                )
                FilledTonalButton(
                    onClick = onScanClick,
                    enabled = !castState.isScanning,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.height(38.dp)
                ) {
                    if (castState.isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("扫描中...", style = MaterialTheme.typography.labelMedium)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("重新扫描", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (displayDevices.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (castState.isScanning) {
                            "正在搜索同一Wi-Fi下的DLNA投屏设备..."
                        } else {
                            "暂未发现DLNA设备，请确认电视与手机连接同一Wi-Fi，且电视已开启「无线投屏 / DLNA接收」"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    displayDevices.forEach { device ->
                        val isSelected = castState.selectedDevice?.avTransportControlUrl == device.avTransportControlUrl
                        val hostLabel = remember(device.locationUrl) {
                            runCatching { URI.create(device.locationUrl).host }.getOrNull().orEmpty()
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectDevice(device) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tv,
                                    contentDescription = null,
                                    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = device.friendlyName,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (hostLabel.isNotBlank()) {
                                        Text(
                                            text = "局域网地址: $hostLabel",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "已选设备",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (castState.selectedDevice != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = { onSelectDevice(null) }) {
                        Text("清除默认设备", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .semantics(mergeDescendants = true) {
                        stateDescription = if (showManualEntry) "已展开" else "已折叠"
                    }
                    .clickable(role = Role.Button) { showManualEntry = !showManualEntry }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "手动添加电视描述页或控制地址",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    imageVector = if (showManualEntry) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(visible = showManualEntry) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = manualName,
                        onValueChange = { manualName = it },
                        label = { Text("设备名称（可选）") },
                        placeholder = { Text("例如：客厅电视") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = manualUrl,
                        onValueChange = {
                            manualUrl = it
                            onClearManualError()
                        },
                        label = { Text("设备XML / Control URL") },
                        placeholder = { Text("http://192.168.1.20:49152/description.xml") },
                        isError = !castState.manualEntryError.isNullOrBlank(),
                        supportingText = castState.manualEntryError?.let { err ->
                            { Text(err, color = MaterialTheme.colorScheme.error) }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            onAddManualDevice(manualName, manualUrl) { ok ->
                                if (ok) {
                                    manualName = ""
                                    manualUrl = ""
                                    showManualEntry = false
                                }
                            }
                        },
                        enabled = manualUrl.isNotBlank() && !castState.isScanning,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("连接并设为默认设备")
                    }
                }
            }
        }
    }
}
