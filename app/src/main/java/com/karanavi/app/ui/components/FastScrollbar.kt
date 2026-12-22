package com.karanavi.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 带可拖拽快速滚动条的容器，用于包裹任意 LazyColumn。
 * 当列表不需要滚动时不显示；可滚动时右侧常驻轻量滚动条，拖动时展示位置浮窗并避免与系统边缘返回冲突。
 */
@Composable
fun ScrollableListWithScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier,
    scrollbarModifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier = modifier) {
        content()
        VerticalFastScrollbar(
            listState = listState,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .then(scrollbarModifier)
        )
    }
}

/**
 * 垂直快速滚动条：支持点击跳转与按住上下拖拽，按可见项均高与总条目估算滑块尺寸与进度。
 */
@Composable
fun VerticalFastScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
    val canScroll by remember(listState) {
        derivedStateOf {
            listState.layoutInfo.totalItemsCount > 0 &&
                (listState.canScrollForward || listState.canScrollBackward)
        }
    }
    if (!canScroll) return

    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var trackHeightPx by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }

    val scrollMetricsState = remember(listState) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            val totalItems = layoutInfo.totalItemsCount
            if (visibleItems.isEmpty() || totalItems <= 0) {
                return@derivedStateOf ScrollbarMetrics(0f, 0.15f, 1, 1f, 0, totalItems)
            }
            val viewportHeight = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset)
                .toFloat().coerceAtLeast(1f)
            val avgItemSize = (visibleItems.sumOf { it.size }.toFloat() / visibleItems.size)
                .coerceAtLeast(1f)
            val estimatedTotalHeight = (avgItemSize * totalItems).coerceAtLeast(viewportHeight)
            val thumbFraction = (viewportHeight / estimatedTotalHeight).coerceIn(0.06f, 0.9f)

            val firstItem = visibleItems.first()
            val maxScrollPx = (estimatedTotalHeight - viewportHeight).coerceAtLeast(1f)
            val currentScrollPx = (firstItem.index * avgItemSize - firstItem.offset).coerceAtLeast(0f)
            val fraction = when {
                !listState.canScrollBackward -> 0f
                !listState.canScrollForward -> 1f
                else -> (currentScrollPx / maxScrollPx).coerceIn(0f, 1f)
            }
            val approxVisibleCount = (viewportHeight / avgItemSize).toInt().coerceAtLeast(1)
            ScrollbarMetrics(
                scrollFraction = fraction,
                thumbFraction = thumbFraction,
                approxVisibleCount = approxVisibleCount,
                avgItemSize = avgItemSize,
                firstVisibleIndex = firstItem.index,
                totalItems = totalItems
            )
        }
    }

    val minThumbPx = with(density) { 40.dp.toPx() }
    val verticalPaddingPx = with(density) { 8.dp.toPx() }
    val endPaddingPx = with(density) { 3.dp.toPx() }
    val bubbleHeightPx = with(density) { 30.dp.toPx() }

    val isActive by remember(listState) {
        derivedStateOf { isDragging || listState.isScrollInProgress }
    }
    val thumbAlphaState = animateFloatAsState(
        targetValue = if (isActive) 0.9f else 0.35f,
        animationSpec = tween(durationMillis = if (isActive) 100 else 320),
        label = "scrollbarAlpha"
    )
    val thumbWidthState = animateDpAsState(
        targetValue = if (isDragging) 7.dp else 4.dp,
        animationSpec = tween(durationMillis = 120),
        label = "scrollbarWidth"
    )
    val thumbColor = if (isDragging) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val dragScrollState = remember {
        object {
            var job: Job? = null
            var lastIndex: Int = -1
            var lastOffset: Int = -1
        }
    }

    fun dispatchScroll(index: Int, offset: Int) {
        if (index == dragScrollState.lastIndex && offset == dragScrollState.lastOffset) return
        dragScrollState.lastIndex = index
        dragScrollState.lastOffset = offset
        dragScrollState.job?.cancel()
        dragScrollState.job = scope.launch {
            listState.scrollToItem(index, offset)
        }
    }

    fun jumpToY(yPx: Float) {
        val totalItems = listState.layoutInfo.totalItemsCount
        val usableTrack = (trackHeightPx - verticalPaddingPx * 2f).coerceAtLeast(0f)
        if (totalItems <= 0 || usableTrack <= 0f) return
        val metrics = scrollMetricsState.value
        val thumbHeight = (usableTrack * metrics.thumbFraction).coerceIn(minThumbPx, usableTrack)
        val maxTravel = (usableTrack - thumbHeight).coerceAtLeast(0f)
        if (maxTravel <= 0f) return

        val yFraction = ((yPx - verticalPaddingPx - thumbHeight / 2f) / maxTravel).coerceIn(0f, 1f)
        val maxIndex = (totalItems - 1).coerceAtLeast(0)
        if (yFraction >= 0.995f) {
            dispatchScroll(maxIndex, 100_000)
            return
        }
        val maxFirstIndex = (totalItems - metrics.approxVisibleCount).coerceAtLeast(1)
        val targetFloat = yFraction * maxFirstIndex
        val targetIndex = targetFloat.toInt().coerceIn(0, maxIndex)
        val targetOffset = ((targetFloat - targetIndex) * metrics.avgItemSize).roundToInt()
        dispatchScroll(targetIndex, targetOffset)
    }

    Box(
        modifier = modifier.fillMaxHeight(),
        contentAlignment = Alignment.TopEnd
    ) {
        // 拖动时在滚动条左侧展示当前位置指示气泡
        AnimatedVisibility(
            visible = isDragging && trackHeightPx > 0f,
            enter = fadeIn(tween(100)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .padding(end = 28.dp)
                .offset {
                    val metrics = scrollMetricsState.value
                    val usableTrack = (trackHeightPx - verticalPaddingPx * 2f).coerceAtLeast(0f)
                    val thumbH = (usableTrack * metrics.thumbFraction).coerceIn(minThumbPx, usableTrack)
                    val maxTravel = (usableTrack - thumbH).coerceAtLeast(0f)
                    val centerY = verticalPaddingPx + maxTravel * metrics.scrollFraction + thumbH / 2f
                    val y = (centerY - bubbleHeightPx / 2f).coerceIn(
                        verticalPaddingPx,
                        (trackHeightPx - bubbleHeightPx - verticalPaddingPx).coerceAtLeast(verticalPaddingPx)
                    )
                    IntOffset(0, y.roundToInt())
                }
        ) {
            val metrics = scrollMetricsState.value
            val currentDisplay = (metrics.firstVisibleIndex + 1).coerceIn(1, metrics.totalItems.coerceAtLeast(1))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                shadowElevation = 3.dp
            ) {
                Text(
                    text = "$currentDisplay / ${metrics.totalItems}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(24.dp)
                .onSizeChanged { size -> trackHeightPx = size.height.toFloat() }
                // 仅将滑块附近区域申报给系统返回手势排除区（Android 限制 200dp 上限内更友好）
                .systemGestureExclusion { coordinates ->
                    val h = coordinates.size.height.toFloat()
                    val usableTrack = (h - verticalPaddingPx * 2f).coerceAtLeast(0f)
                    if (usableTrack <= 0f) return@systemGestureExclusion Rect.Zero
                    val metrics = scrollMetricsState.value
                    val thumbH = (usableTrack * metrics.thumbFraction).coerceIn(minThumbPx, usableTrack)
                    val maxTravel = (usableTrack - thumbH).coerceAtLeast(0f)
                    val topY = (verticalPaddingPx + maxTravel * metrics.scrollFraction - 32f).coerceAtLeast(0f)
                    val bottomY = (topY + thumbH + 64f).coerceAtMost(h)
                    Rect(0f, topY, coordinates.size.width.toFloat(), bottomY)
                }
                .pointerInput(listState) {
                    detectTapGestures { offset ->
                        dragScrollState.lastIndex = -1
                        dragScrollState.lastOffset = -1
                        jumpToY(offset.y)
                    }
                }
                .pointerInput(listState) {
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            dragScrollState.lastIndex = -1
                            dragScrollState.lastOffset = -1
                            jumpToY(offset.y)
                        },
                        onDragEnd = {
                            isDragging = false
                            dragScrollState.lastIndex = -1
                            dragScrollState.lastOffset = -1
                        },
                        onDragCancel = {
                            isDragging = false
                            dragScrollState.lastIndex = -1
                            dragScrollState.lastOffset = -1
                        },
                        onVerticalDrag = { change, _ ->
                            change.consume()
                            jumpToY(change.position.y)
                        }
                    )
                }
                .drawBehind {
                    val usableTrack = (size.height - verticalPaddingPx * 2f).coerceAtLeast(0f)
                    if (usableTrack <= 0f) return@drawBehind
                    val metrics = scrollMetricsState.value
                    val thumbH = (usableTrack * metrics.thumbFraction).coerceIn(minThumbPx, usableTrack)
                    val maxTravel = (usableTrack - thumbH).coerceAtLeast(0f)
                    val topY = verticalPaddingPx + maxTravel * metrics.scrollFraction
                    val thumbW = thumbWidthState.value.toPx()
                    val leftX = (size.width - endPaddingPx - thumbW).coerceAtLeast(0f)
                    val radius = thumbW / 2f
                    drawRoundRect(
                        color = thumbColor,
                        topLeft = Offset(leftX, topY),
                        size = Size(thumbW, thumbH),
                        cornerRadius = CornerRadius(radius, radius),
                        alpha = thumbAlphaState.value
                    )
                }
        )
    }
}

private data class ScrollbarMetrics(
    val scrollFraction: Float,
    val thumbFraction: Float,
    val approxVisibleCount: Int,
    val avgItemSize: Float,
    val firstVisibleIndex: Int,
    val totalItems: Int
)
