package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class ScrollbarThumbMetrics(
    val thumbHeightPx: Float,
    val thumbOffsetPx: Float,
    val maxThumbOffsetPx: Float,
)

internal fun computeScrollbarThumbMetrics(
    trackHeightPx: Float,
    minThumbHeightPx: Float,
    totalItems: Int,
    visibleItemCount: Int,
    firstVisibleItemIndex: Int,
    firstVisibleItemFraction: Float,
): ScrollbarThumbMetrics? {
    if (trackHeightPx <= 0f || totalItems <= 0 || visibleItemCount <= 0) return null
    if (totalItems <= visibleItemCount && firstVisibleItemIndex == 0 && firstVisibleItemFraction <= 0.001f) {
        return null
    }
    val scrollableItems = (totalItems - visibleItemCount).coerceAtLeast(1)
    val clampedMin = minThumbHeightPx.coerceAtMost(trackHeightPx)
    val maxThumb = (trackHeightPx * 0.60f).coerceAtLeast(clampedMin)
    val rawThumbHeight = trackHeightPx * (visibleItemCount.toFloat() / totalItems.toFloat())
    val thumbHeight = rawThumbHeight.coerceIn(clampedMin, maxThumb)
    val maxThumbOffset = (trackHeightPx - thumbHeight).coerceAtLeast(0f)
    if (maxThumbOffset <= 0f) return null
    val progress = ((firstVisibleItemIndex + firstVisibleItemFraction) / scrollableItems.toFloat())
        .coerceIn(0f, 1f)
    return ScrollbarThumbMetrics(
        thumbHeightPx = thumbHeight,
        thumbOffsetPx = maxThumbOffset * progress,
        maxThumbOffsetPx = maxThumbOffset,
    )
}

internal fun computeDragTargetItemIndex(
    dragFraction: Float,
    totalItems: Int,
    visibleItemCount: Int,
): Int {
    if (totalItems <= 0) return 0
    val maxIndex = (totalItems - visibleItemCount.coerceAtLeast(1)).coerceAtLeast(0)
    return (dragFraction.coerceIn(0f, 1f) * maxIndex).roundToInt().coerceIn(0, totalItems - 1)
}

internal fun computeGridItemsPerRow(
    visibleRows: List<Int>,
    fallbackColumns: Int = 1,
): Int {
    if (visibleRows.isEmpty()) return fallbackColumns.coerceAtLeast(1)
    val firstRow = visibleRows.first()
    return visibleRows.count { it == firstRow }.coerceAtLeast(1)
}

@Composable
fun LazyListFastScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    topPadding: Dp = 8.dp,
    bottomPadding: Dp = 12.dp,
    endPadding: Dp = 4.dp,
    minScrollableItems: Int = 2,
    testTag: String = "fast_scrollbar",
    labelProvider: ((index: Int, totalItems: Int) -> String?)? = null,
) {
    val scope = rememberCoroutineScope()
    var lastScrubbedIndex by remember(listState) { mutableIntStateOf(-1) }
    val scrollSnapshot by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val visibleItems = info.visibleItemsInfo
            val visibleCount = visibleItems.size
            val firstItem = visibleItems.firstOrNull()
            val firstFraction = if (firstItem != null && firstItem.size > 0) {
                (-firstItem.offset.toFloat() / firstItem.size.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            val canScroll = listState.canScrollForward || listState.canScrollBackward
            ScrollSnapshot(
                totalItems = total,
                visibleCount = visibleCount,
                firstVisibleIndex = listState.firstVisibleItemIndex,
                firstVisibleFraction = firstFraction,
                canScroll = canScroll && total >= minScrollableItems,
                isScrolling = listState.isScrollInProgress,
            )
        }
    }

    FastScrollbarOverlay(
        snapshot = scrollSnapshot,
        accentColor = accentColor,
        topPadding = topPadding,
        bottomPadding = bottomPadding,
        endPadding = endPadding,
        testTag = testTag,
        labelProvider = labelProvider,
        onScrubToFraction = { fraction ->
            val info = listState.layoutInfo
            val targetIdx = computeDragTargetItemIndex(
                dragFraction = fraction,
                totalItems = info.totalItemsCount,
                visibleItemCount = info.visibleItemsInfo.size,
            )
            if (targetIdx != lastScrubbedIndex) {
                lastScrubbedIndex = targetIdx
                scope.launch {
                    listState.scrollToItem(targetIdx)
                }
            }
            targetIdx
        },
        onDragEnd = { lastScrubbedIndex = -1 },
        modifier = modifier,
    )
}

@Composable
fun LazyGridFastScrollbar(
    gridState: LazyGridState,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    topPadding: Dp = 8.dp,
    bottomPadding: Dp = 12.dp,
    endPadding: Dp = 4.dp,
    testTag: String = "fast_scrollbar",
    labelProvider: ((index: Int, totalItems: Int) -> String?)? = null,
) {
    val scope = rememberCoroutineScope()
    var lastScrubbedIndex by remember(gridState) { mutableIntStateOf(-1) }
    val scrollSnapshot by remember(gridState) {
        derivedStateOf {
            val info = gridState.layoutInfo
            val total = info.totalItemsCount
            val visibleItems = info.visibleItemsInfo
            val itemsPerRow = computeGridItemsPerRow(
                visibleRows = visibleItems.map { it.row },
                fallbackColumns = 2,
            )
            val totalRows = if (total <= 0) 0 else (total + itemsPerRow - 1) / itemsPerRow
            val distinctVisibleRows = visibleItems.map { it.row }.distinct()
            val visibleRowCount = distinctVisibleRows.size.coerceAtLeast(if (visibleItems.isNotEmpty()) 1 else 0)
            val firstItem = visibleItems.firstOrNull()
            val firstRow = firstItem?.row ?: 0
            val firstRowFraction = if (firstItem != null && firstItem.size.height > 0) {
                (-firstItem.offset.y.toFloat() / firstItem.size.height.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            val canScroll = gridState.canScrollForward || gridState.canScrollBackward
            ScrollSnapshot(
                totalItems = totalRows,
                visibleCount = visibleRowCount,
                firstVisibleIndex = firstRow,
                firstVisibleFraction = firstRowFraction,
                canScroll = canScroll && totalRows >= 2,
                isScrolling = gridState.isScrollInProgress,
                rawTotalItems = total,
                itemsPerRow = itemsPerRow,
            )
        }
    }

    FastScrollbarOverlay(
        snapshot = scrollSnapshot,
        accentColor = accentColor,
        topPadding = topPadding,
        bottomPadding = bottomPadding,
        endPadding = endPadding,
        testTag = testTag,
        labelProvider = labelProvider,
        onScrubToFraction = { fraction ->
            val info = gridState.layoutInfo
            val itemsPerRow = computeGridItemsPerRow(
                visibleRows = info.visibleItemsInfo.map { it.row },
                fallbackColumns = 2,
            )
            val totalItems = info.totalItemsCount
            val totalRows = if (totalItems <= 0) 0 else (totalItems + itemsPerRow - 1) / itemsPerRow
            val visibleRowCount = info.visibleItemsInfo.map { it.row }.distinct().size.coerceAtLeast(1)
            val targetRow = computeDragTargetItemIndex(
                dragFraction = fraction,
                totalItems = totalRows,
                visibleItemCount = visibleRowCount,
            )
            val targetItemIdx = (targetRow * itemsPerRow).coerceIn(0, (totalItems - 1).coerceAtLeast(0))
            if (targetItemIdx != lastScrubbedIndex) {
                lastScrubbedIndex = targetItemIdx
                scope.launch {
                    gridState.scrollToItem(targetItemIdx)
                }
            }
            targetItemIdx
        },
        onDragEnd = { lastScrubbedIndex = -1 },
        modifier = modifier,
    )
}

private data class ScrollSnapshot(
    val totalItems: Int,
    val visibleCount: Int,
    val firstVisibleIndex: Int,
    val firstVisibleFraction: Float,
    val canScroll: Boolean,
    val isScrolling: Boolean,
    val rawTotalItems: Int = totalItems,
    val itemsPerRow: Int = 1,
)

@Composable
private fun FastScrollbarOverlay(
    snapshot: ScrollSnapshot,
    accentColor: Color,
    topPadding: Dp,
    bottomPadding: Dp,
    endPadding: Dp,
    testTag: String,
    labelProvider: ((index: Int, totalItems: Int) -> String?)?,
    onScrubToFraction: (Float) -> Int,
    onDragEnd: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(-1f) }
    var activeLabelIndex by remember { mutableIntStateOf(-1) }
    var recentlyActive by remember { mutableStateOf(false) }

    val latestSnapshot by rememberUpdatedState(snapshot)
    val latestOnScrub by rememberUpdatedState(onScrubToFraction)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)

    LaunchedEffect(snapshot.isScrolling, isDragging, snapshot.canScroll) {
        if (!snapshot.canScroll) {
            recentlyActive = false
            return@LaunchedEffect
        }
        if (snapshot.isScrolling || isDragging) {
            recentlyActive = true
        } else if (recentlyActive) {
            delay(1_400L)
            recentlyActive = false
        }
    }

    val isVisible = snapshot.canScroll && (recentlyActive || isDragging || snapshot.isScrolling)
    val latestIsVisible by rememberUpdatedState(isVisible)
    val thumbAlpha by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0f,
        animationSpec = tween(durationMillis = if (isVisible) 120 else 280),
        label = "fast_scrollbar_alpha",
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (isDragging) 9.dp else 5.dp,
        animationSpec = tween(durationMillis = 140),
        label = "fast_scrollbar_width",
    )
    val thumbColor = if (isDragging) {
        accentColor
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.56f)
    }
    val trackBgAlpha by animateFloatAsState(
        targetValue = if (isDragging) 0.14f else 0f,
        animationSpec = tween(durationMillis = 160),
        label = "fast_scrollbar_track_alpha",
    )

    if (!snapshot.canScroll && thumbAlpha <= 0.01f) return

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(top = topPadding, bottom = bottomPadding, end = endPadding),
    ) {
        val trackHeightPx = with(density) { maxHeight.toPx() }
        val minThumbHeightPx = with(density) { 44.dp.toPx() }
        val touchSlopPadPx = with(density) { 20.dp.toPx() }

        val metrics = computeScrollbarThumbMetrics(
            trackHeightPx = trackHeightPx,
            minThumbHeightPx = minThumbHeightPx,
            totalItems = snapshot.totalItems,
            visibleItemCount = snapshot.visibleCount,
            firstVisibleItemIndex = snapshot.firstVisibleIndex,
            firstVisibleItemFraction = snapshot.firstVisibleFraction,
        ) ?: return@BoxWithConstraints

        val displayedOffsetPx = if (isDragging && dragFraction >= 0f) {
            (dragFraction * metrics.maxThumbOffsetPx).coerceIn(0f, metrics.maxThumbOffsetPx)
        } else {
            metrics.thumbOffsetPx
        }
        val thumbHeightDp = with(density) { metrics.thumbHeightPx.toDp() }
        val latestMetrics by rememberUpdatedState(metrics)
        val latestTouchSlopPadPx by rememberUpdatedState(touchSlopPadPx)

        // Bubble label floating cleanly to the left of the thumb while scrubbing
        val bubbleText = if (isDragging && labelProvider != null && activeLabelIndex >= 0) {
            labelProvider(activeLabelIndex, snapshot.rawTotalItems)
        } else {
            null
        }
        val bubbleOffsetY = (displayedOffsetPx + (metrics.thumbHeightPx / 2f) - with(density) { 20.dp.toPx() })
            .coerceIn(0f, (trackHeightPx - with(density) { 40.dp.toPx() }).coerceAtLeast(0f))

        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(28.dp)
                .graphicsLayer { alpha = thumbAlpha }
                .pointerInput(Unit) {
                    val dragSlopPx = viewConfiguration.touchSlop.coerceAtLeast(4f)
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (!latestIsVisible || !latestSnapshot.canScroll) return@awaitEachGesture
                        val m = latestMetrics
                        val pad = latestTouchSlopPadPx
                        val thumbTop = m.thumbOffsetPx
                        val thumbBottom = thumbTop + m.thumbHeightPx
                        val hitThumb = down.position.y in (thumbTop - pad)..(thumbBottom + pad)
                        if (!hitThumb) return@awaitEachGesture

                        // Only grab the scrollbar once drag crosses touch slop, so quick taps pass through
                        val firstPointerId = down.id
                        var startedDragging = false
                        val grabOffsetInThumb = (down.position.y - thumbTop).coerceIn(0f, m.thumbHeightPx)

                        drag(firstPointerId) { change ->
                            if (!startedDragging) {
                                if (kotlin.math.abs(change.position.y - down.position.y) < dragSlopPx) return@drag
                                startedDragging = true
                                isDragging = true
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            change.consume()
                            val currentM = latestMetrics
                            val maxOff = currentM.maxThumbOffsetPx.coerceAtLeast(1f)
                            val newTop = (change.position.y - grabOffsetInThumb).coerceIn(0f, maxOff)
                            val frac = (newTop / maxOff).coerceIn(0f, 1f)
                            dragFraction = frac
                            val targetIdx = latestOnScrub(frac)
                            activeLabelIndex = targetIdx
                        }

                        if (startedDragging) {
                            isDragging = false
                            dragFraction = -1f
                            latestOnDragEnd()
                        }
                    }
                }
                .testTag(testTag),
        ) {
            // Subtle background track visible while dragging
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 2.dp)
                    .fillMaxHeight()
                    .width(thumbWidth)
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = trackBgAlpha)),
            )

            // Draggable thumb pill
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(x = 0, y = displayedOffsetPx.roundToInt()) }
                    .padding(end = 2.dp)
                    .height(thumbHeightDp)
                    .width(thumbWidth)
                    .clip(RoundedCornerShape(999.dp))
                    .background(thumbColor),
            )
        }

        // Section / position indicator pill shown next to the thumb during fast-scrubbing
        AnimatedVisibility(
            visible = !bubbleText.isNullOrBlank(),
            enter = fadeIn(tween(110)) + scaleIn(tween(110), initialScale = 0.86f),
            exit = fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.90f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(x = 0, y = bubbleOffsetY.roundToInt()) }
                .padding(end = 36.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = accentColor,
                shadowElevation = 6.dp,
            ) {
                Text(
                    text = bubbleText.orEmpty(),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (accentColor.luminanceSafe() > 0.45f) Color(0xFF0B1215) else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .widthIn(min = 38.dp, max = 140.dp)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }
        }
    }
}

private fun Color.luminanceSafe(): Float {
    return 0.2126f * red + 0.7152f * green + 0.0722f * blue
}
