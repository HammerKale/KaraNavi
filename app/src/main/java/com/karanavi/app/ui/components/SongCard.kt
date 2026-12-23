package com.karanavi.app.ui.components

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.domain.model.SongLanguage
import com.karanavi.app.ui.theme.StarGold
import com.karanavi.app.ui.util.BiliPlayerLauncher
import com.karanavi.app.ui.util.LocalDlnaCastManager

private val SongCardShape = RoundedCornerShape(6.dp)
private val SongPageBadgeShape = RoundedCornerShape(4.dp)
private val SongActionButtonShape = RoundedCornerShape(8.dp)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongCard(
    song: SongItem,
    onPlayDefault: () -> Unit,
    onPlayOffVocal: () -> Unit = onPlayDefault,
    onPlayOnVocal: () -> Unit = onPlayDefault,
    onLongClickOffVocal: (() -> Unit)? = null,
    onLongClickOnVocal: (() -> Unit)? = null,
    onStarClick: () -> Unit,
    onEditClick: () -> Unit,
    onAddToPlaylistClick: (() -> Unit)? = null,
    onRemoveFromPlaylistClick: (() -> Unit)? = null,
    onRemoveFromHistoryClick: (() -> Unit)? = null,
    onDeleteClick: (() -> Unit)? = null,
    onMoveUpClick: (() -> Unit)? = null,
    onMoveDownClick: (() -> Unit)? = null,
    extraMetaText: String? = null,
    allowEdit: Boolean = true,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onToggleSelect: () -> Unit = {},
    showSelectAllParts: Boolean = false,
    onSelectAllParts: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val showCover = LocalShowSongCovers.current
    val defaultVocalTrack = LocalDefaultVocalTrack.current
    val castManager = LocalDlnaCastManager.current
    var showMenu by remember { mutableStateOf(false) }

    val containerColor = if (isSelectionMode && isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(SongCardShape)
            .combinedClickable(
                onClick = if (isSelectionMode) onToggleSelect else onPlayDefault,
                onLongClick = when {
                    isSelectionMode -> onToggleSelect
                    allowEdit -> onEditClick
                    else -> null
                }
            ),
        shape = SongCardShape,
        color = containerColor,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (!isSelectionMode && showCover) 10.dp else 4.dp,
                    end = 6.dp,
                    top = 8.dp,
                    bottom = 8.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isSelectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() },
                    modifier = Modifier.size(44.dp)
                )
            } else if (showCover) {
                val coverPulseScale = remember(song.id) { Animatable(1f) }
                var lastStarred by remember(song.id) { mutableStateOf(song.isStarred) }
                LaunchedEffect(song.isStarred) {
                    if (song.isStarred != lastStarred) {
                        lastStarred = song.isStarred
                        coverPulseScale.snapTo(1f)
                        coverPulseScale.animateTo(
                            targetValue = if (song.isStarred) 1.09f else 0.94f,
                            animationSpec = tween(durationMillis = 100)
                        )
                        coverPulseScale.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            )
                        )
                    }
                }
                val animatedBorderColor by animateColorAsState(
                    targetValue = if (song.isStarred) {
                        StarGold
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                    },
                    animationSpec = tween(durationMillis = 180),
                    label = "coverStarBorderColor"
                )
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = coverPulseScale.value
                            scaleY = coverPulseScale.value
                        }
                        .size(width = 52.dp, height = 36.dp)
                        .clip(SongCardShape)
                        .border(
                            width = if (song.isStarred) 1.5.dp else 0.5.dp,
                            color = animatedBorderColor,
                            shape = SongCardShape
                        )
                        .semantics {
                            contentDescription = if (song.isStarred) "取消收藏" else "设为收藏"
                        }
                        .clickable(onClick = onStarClick)
                ) {
                    BiliCoverImage(
                        url = song.videoCoverUrl,
                        contentDescription = null,
                        widthPx = 192,
                        heightPx = 120,
                        placeholderIconSize = 16.dp,
                        modifier = Modifier.fillMaxSize()
                    )
                    androidx.compose.animation.AnimatedVisibility(
                        visible = song.isStarred,
                        enter = scaleIn(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ) + fadeIn(tween(120)),
                        exit = scaleOut(tween(120)) + fadeOut(tween(120)),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.68f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = StarGold,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
            } else {
                IconButton(
                    onClick = onStarClick,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = if (song.isStarred) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                        contentDescription = if (song.isStarred) "取消收藏" else "设为收藏",
                        tint = if (song.isStarred) StarGold else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(if (!isSelectionMode && showCover) 10.dp else 4.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (song.pageCount > 1 && !song.hasVocalVariants) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = SongPageBadgeShape,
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
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val subtitleText = remember(song.cleanArtist, song.minCategoryName, song.language, extraMetaText) {
                    buildString {
                        song.cleanArtist?.takeIf { it.isNotBlank() }?.let { append(it) }
                        song.minCategoryName?.takeIf { it.isNotBlank() }?.let {
                            if (isNotEmpty()) append(" · ")
                            append(it)
                        }
                        song.language?.takeIf { it.isNotBlank() && it != SongLanguage.MANDARIN.label }?.let {
                            if (isNotEmpty()) append(" · ")
                            append(it)
                        }
                        extraMetaText?.takeIf { it.isNotBlank() }?.let {
                            if (isNotEmpty()) append(" · ")
                            append(it)
                        }
                    }
                }
                if (subtitleText.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!isSelectionMode) {
                Spacer(modifier = Modifier.width(6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (song.hasVocalVariants) {
                        VocalTrackPill(
                            text = "伴奏",
                            emphasized = true,
                            onClick = onPlayOffVocal,
                            onLongClick = if (allowEdit) onLongClickOffVocal else null
                        )
                        VocalTrackPill(
                            text = "原唱",
                            emphasized = false,
                            onClick = onPlayOnVocal,
                            onLongClick = if (allowEdit) onLongClickOnVocal else null
                        )
                    } else {
                        FilledTonalIconButton(
                            onClick = onPlayDefault,
                            modifier = Modifier.size(40.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "播放",
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "更多操作",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        if (showMenu) {
                            DropdownMenu(
                                expanded = true,
                                onDismissRequest = { showMenu = false }
                            ) {
                                if (castManager != null) {
                                    DropdownMenuItem(
                                        text = { Text("加入待唱队列") },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            castManager.enqueueSong(
                                                song = song,
                                                pageNum = resolveDefaultPlayPage(song, defaultVocalTrack)
                                            )
                                            Toast.makeText(context, "已加入待唱队列", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("跳转到Bilibili") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        BiliPlayerLauncher.openInBilibiliClient(
                                            context = context,
                                            song = song,
                                            pageNumToPlay = resolveDefaultPlayPage(song, defaultVocalTrack)
                                        )
                                    }
                                )
                                if (onAddToPlaylistClick != null) {
                                    DropdownMenuItem(
                                        text = { Text("添加到歌单") },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            onAddToPlaylistClick()
                                        }
                                    )
                                }
                                if (onMoveUpClick != null) {
                                    DropdownMenuItem(
                                        text = { Text("上移一位") },
                                        leadingIcon = { Icon(Icons.Rounded.ArrowUpward, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            onMoveUpClick()
                                        }
                                    )
                                }
                                if (onMoveDownClick != null) {
                                    DropdownMenuItem(
                                        text = { Text("下移一位") },
                                        leadingIcon = { Icon(Icons.Rounded.ArrowDownward, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            onMoveDownClick()
                                        }
                                    )
                                }
                                if (allowEdit && (song.hasVocalVariants || song.pageCount > 1)) {
                                    val bindHandler = onLongClickOnVocal ?: onLongClickOffVocal
                                    if (bindHandler != null) {
                                        DropdownMenuItem(
                                            text = { Text("绑定原唱/伴奏分P") },
                                            leadingIcon = { Icon(Icons.Rounded.SwapHoriz, contentDescription = null) },
                                            onClick = {
                                                showMenu = false
                                                bindHandler()
                                            }
                                        )
                                    }
                                }
                                if (allowEdit) {
                                    DropdownMenuItem(
                                        text = { Text("编辑歌曲信息") },
                                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            onEditClick()
                                        }
                                    )
                                }
                                if (onRemoveFromPlaylistClick != null) {
                                    DropdownMenuItem(
                                        text = { Text("从当前歌单移出", color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        },
                                        onClick = {
                                            showMenu = false
                                            onRemoveFromPlaylistClick()
                                        }
                                    )
                                }
                                if (onRemoveFromHistoryClick != null) {
                                    DropdownMenuItem(
                                        text = { Text("删除点歌记录", color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        },
                                        onClick = {
                                            showMenu = false
                                            onRemoveFromHistoryClick()
                                        }
                                    )
                                }
                                if (onDeleteClick != null) {
                                    DropdownMenuItem(
                                        text = { Text("删除条目", color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        },
                                        onClick = {
                                            showMenu = false
                                            onDeleteClick()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (showSelectAllParts) {
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onSelectAllParts,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    shape = SongActionButtonShape,
                    modifier = Modifier.height(30.dp)
                ) {
                    Text(text = "选全P", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VocalTrackPill(
    text: String,
    emphasized: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val interactionModifier = if (onLongClick != null) {
        Modifier
            .clip(SongCardShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                }
            )
    } else {
        Modifier
            .clip(SongCardShape)
            .clickable(onClick = onClick)
    }
    Surface(
        shape = SongCardShape,
        color = if (emphasized) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        modifier = interactionModifier.semantics {
            contentDescription = if (onLongClick != null) "播放$text，长按可重新绑定分P" else "播放$text"
        }
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Medium,
                color = if (emphasized) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}
