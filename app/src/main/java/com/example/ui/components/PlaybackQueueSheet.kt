package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.model.LibrarySortField
import com.example.model.LibrarySortOption
import com.example.model.PlaybackMode
import com.example.model.SortDirection
import com.example.model.TrackItem
import com.example.model.TrackSorter
import com.example.parser.TtmlTimeParser
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class QueueSheetPresentation {
    BOTTOM_SHEET,
    COVER_PANE_BOTTOM,
    RIGHT_SIDE_DRAWER,
}

data class CoverPaneBounds(
    val startPx: Float,
    val widthPx: Float,
)

fun filterQueueTracks(items: List<TrackItem>, rawQuery: String): List<TrackItem> {
    val query = rawQuery.trim()
    if (query.isEmpty()) return items
    val needle = query.lowercase()
    return items.filter { track ->
        track.title.lowercase().contains(needle) ||
            track.artist.lowercase().contains(needle) ||
            track.album.lowercase().contains(needle) ||
            track.albumArtist.lowercase().contains(needle) ||
            track.filePath.lowercase().contains(needle)
    }
}

internal data class QueueLocatePlan(
    val targetIndex: Int,
    val shouldClearSearch: Boolean,
)

internal fun computeQueueLocatePlan(
    allItems: List<TrackItem>,
    displayedItems: List<TrackItem>,
    currentTrackId: String?,
): QueueLocatePlan? {
    if (currentTrackId == null) return null
    val displayedIdx = displayedItems.indexOfFirst { it.id == currentTrackId }
    if (displayedIdx >= 0) {
        return QueueLocatePlan(targetIndex = displayedIdx, shouldClearSearch = false)
    }
    val allIdx = allItems.indexOfFirst { it.id == currentTrackId }
    if (allIdx >= 0) {
        return QueueLocatePlan(targetIndex = allIdx, shouldClearSearch = true)
    }
    return null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaybackQueueSheet(
    queue: List<TrackItem>,
    currentTrackId: String?,
    isPlaying: Boolean,
    accentColor: Color,
    hasRemovedItems: Boolean,
    playbackMode: PlaybackMode = PlaybackMode.LIST_LOOP,
    visible: Boolean = true,
    presentation: QueueSheetPresentation = QueueSheetPresentation.BOTTOM_SHEET,
    coverPaneBounds: CoverPaneBounds? = null,
    onSelectPlaybackMode: (PlaybackMode) -> Unit = {},
    onSelectTrack: (TrackItem) -> Unit,
    onMoveItem: (fromIndex: Int, toIndex: Int) -> Unit,
    onRemoveItem: (String) -> Unit,
    onRestoreFullQueue: () -> Unit,
    onClearQueue: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    when (presentation) {
        QueueSheetPresentation.BOTTOM_SHEET -> {
            if (visible) {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = onDismiss,
                    sheetState = sheetState,
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.testTag("playback_queue_sheet"),
                ) {
                    PlaybackQueueContent(
                        queue = queue,
                        currentTrackId = currentTrackId,
                        isPlaying = isPlaying,
                        accentColor = accentColor,
                        hasRemovedItems = hasRemovedItems,
                        playbackMode = playbackMode,
                        isVisible = true,
                        showCloseButton = false,
                        onSelectPlaybackMode = onSelectPlaybackMode,
                        onSelectTrack = onSelectTrack,
                        onMoveItem = onMoveItem,
                        onRemoveItem = onRemoveItem,
                        onRestoreFullQueue = onRestoreFullQueue,
                        onClearQueue = onClearQueue,
                        onDismiss = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.76f)
                            .imePadding(),
                    )
                }
            }
        }

        QueueSheetPresentation.RIGHT_SIDE_DRAWER -> {
            if (visible) {
                BackHandler(onBack = onDismiss)
            }
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isLandscape = maxWidth > maxHeight
                val drawerWidth = if (maxWidth >= 600.dp) {
                    val originalWidth = (maxWidth * 0.42f).coerceIn(300.dp, 420.dp)
                    if (isLandscape) ((originalWidth * 1.5f).coerceAtMost(maxWidth) * 0.80f) else originalWidth
                } else {
                    val originalWidth = (maxWidth * 0.86f).coerceIn(280.dp, 360.dp)
                    if (isLandscape) ((originalWidth * 1.5f).coerceAtMost(maxWidth * 0.94f) * 0.80f) else originalWidth
                }

                AnimatedVisibility(
                    visible = visible,
                    enter = fadeIn(animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)),
                    exit = fadeOut(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.42f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onDismiss,
                            )
                            .testTag("playback_queue_scrim"),
                    )
                }

                AnimatedVisibility(
                    visible = visible,
                    enter = slideInHorizontally(
                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                        initialOffsetX = { it },
                    ) + fadeIn(animationSpec = tween(durationMillis = 200)),
                    exit = slideOutHorizontally(
                        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                        targetOffsetX = { it },
                    ) + fadeOut(animationSpec = tween(durationMillis = 160)),
                    modifier = Modifier.align(Alignment.CenterEnd),
                ) {
                    Surface(
                        shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        tonalElevation = 6.dp,
                        shadowElevation = 16.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)),
                        modifier = Modifier
                            .width(drawerWidth)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            )
                            .testTag("playback_queue_sheet"),
                    ) {
                        PlaybackQueueContent(
                            queue = queue,
                            currentTrackId = currentTrackId,
                            isPlaying = isPlaying,
                            accentColor = accentColor,
                            hasRemovedItems = hasRemovedItems,
                            playbackMode = playbackMode,
                            isVisible = visible,
                            showCloseButton = true,
                            onSelectPlaybackMode = onSelectPlaybackMode,
                            onSelectTrack = onSelectTrack,
                            onMoveItem = onMoveItem,
                            onRemoveItem = onRemoveItem,
                            onRestoreFullQueue = onRestoreFullQueue,
                            onClearQueue = onClearQueue,
                            onDismiss = onDismiss,
                            modifier = Modifier
                                .fillMaxSize()
                                .windowInsetsPadding(
                                    WindowInsets.safeDrawing.only(
                                        WindowInsetsSides.Top + WindowInsetsSides.Bottom + WindowInsetsSides.End
                                    )
                                )
                                .imePadding()
                                .padding(top = 8.dp),
                        )
                    }
                }
            }
        }

        QueueSheetPresentation.COVER_PANE_BOTTOM -> {
            if (visible) {
                BackHandler(onBack = onDismiss)
            }
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val density = LocalDensity.current
                val isCompactHeight = maxHeight < 500.dp

                val measuredStartDp = coverPaneBounds?.let { with(density) { it.startPx.toDp() } }
                val measuredWidthDp = coverPaneBounds?.let { with(density) { it.widthPx.toDp() } }

                val isLandscape = maxWidth > maxHeight
                val horizontalPad = if (isCompactHeight) 12.dp else 24.dp
                val (sheetStartDp, sheetWidthDp) = if (
                    measuredStartDp != null &&
                    measuredWidthDp != null &&
                    measuredWidthDp >= 140.dp
                ) {
                    val originalW = measuredWidthDp.coerceIn(180.dp, maxWidth)
                    if (isLandscape) {
                        val prevW = (originalW * 1.5f).coerceAtMost(maxWidth)
                        val shiftedStart = (measuredStartDp - horizontalPad).coerceAtLeast(0.dp)
                        val targetEnd = (measuredStartDp + prevW * 1.20f).coerceAtMost(maxWidth)
                        val widenedW = (targetEnd - shiftedStart).coerceIn(originalW, maxWidth)
                        val clampedS = shiftedStart.coerceIn(0.dp, (maxWidth - widenedW).coerceAtLeast(0.dp))
                        clampedS to widenedW
                    } else {
                        val clampedS = measuredStartDp.coerceIn(0.dp, (maxWidth - originalW).coerceAtLeast(0.dp))
                        clampedS to originalW
                    }
                } else {
                    // Fallback matching NowPlayingScreen landscape cover-column geometry + NavigationRail
                    val railWidth = 81.dp
                    val contentWidth = (maxWidth - railWidth).coerceAtLeast(240.dp)
                    val columnGap = if (isCompactHeight) 14.dp else 24.dp
                    val leftWeight = when {
                        contentWidth >= 1000.dp -> 0.25f
                        isCompactHeight -> 0.22f
                        else -> 0.23f
                    }
                    val innerWidth = (contentWidth - horizontalPad * 2 - columnGap).coerceAtLeast(180.dp)
                    val originalFallbackW = (innerWidth * leftWeight).coerceIn(180.dp, maxWidth)
                    if (isLandscape) {
                        val prevW = (originalFallbackW * 1.5f).coerceAtMost(maxWidth)
                        val baseStart = railWidth + horizontalPad
                        val shiftedStart = railWidth.coerceAtLeast(0.dp)
                        val targetEnd = (baseStart + prevW * 1.20f).coerceAtMost(maxWidth)
                        val widenedW = (targetEnd - shiftedStart).coerceIn(originalFallbackW, maxWidth)
                        val clampedS = shiftedStart.coerceIn(0.dp, (maxWidth - widenedW).coerceAtLeast(0.dp))
                        clampedS to widenedW
                    } else {
                        val fallbackS = (railWidth + horizontalPad).coerceIn(0.dp, (maxWidth - originalFallbackW).coerceAtLeast(0.dp))
                        fallbackS to originalFallbackW
                    }
                }

                val heightFraction = if (isCompactHeight) 0.90f else 0.78f
                var dismissDragOffset by remember(visible) { mutableFloatStateOf(0f) }

                AnimatedVisibility(
                    visible = visible,
                    enter = fadeIn(animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)),
                    exit = fadeOut(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.34f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onDismiss,
                            )
                            .testTag("playback_queue_scrim"),
                    )
                }

                AnimatedVisibility(
                    visible = visible,
                    enter = slideInVertically(
                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                        initialOffsetY = { it },
                    ) + fadeIn(animationSpec = tween(durationMillis = 200)),
                    exit = slideOutVertically(
                        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                        targetOffsetY = { it },
                    ) + fadeOut(animationSpec = tween(durationMillis = 160)),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = sheetStartDp)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
                ) {
                    Surface(
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 6.dp,
                        shadowElevation = 14.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)),
                        modifier = Modifier
                            .width(sheetWidthDp)
                            .fillMaxHeight(heightFraction)
                            .graphicsLayer {
                                translationY = dismissDragOffset.coerceAtLeast(0f)
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            )
                            .testTag("playback_queue_sheet"),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                                .imePadding(),
                        ) {
                            // Drag handle pill supporting quick swipe-down to dismiss
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(28.dp)
                                    .pointerInput(Unit) {
                                        detectVerticalDragGestures(
                                            onVerticalDrag = { _, dragAmount ->
                                                dismissDragOffset = (dismissDragOffset + dragAmount).coerceAtLeast(0f)
                                            },
                                            onDragEnd = {
                                                if (dismissDragOffset > 140f) {
                                                    onDismiss()
                                                }
                                                dismissDragOffset = 0f
                                            },
                                            onDragCancel = {
                                                dismissDragOffset = 0f
                                            },
                                        )
                                    },
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 34.dp, height = 4.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)),
                                )
                            }

                            PlaybackQueueContent(
                                queue = queue,
                                currentTrackId = currentTrackId,
                                isPlaying = isPlaying,
                                accentColor = accentColor,
                                hasRemovedItems = hasRemovedItems,
                                playbackMode = playbackMode,
                                isVisible = visible,
                                showCloseButton = false,
                                onSelectPlaybackMode = onSelectPlaybackMode,
                                onSelectTrack = onSelectTrack,
                                onMoveItem = onMoveItem,
                                onRemoveItem = onRemoveItem,
                                onRestoreFullQueue = onRestoreFullQueue,
                                onClearQueue = onClearQueue,
                                onDismiss = onDismiss,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaybackQueueContent(
    queue: List<TrackItem>,
    currentTrackId: String?,
    isPlaying: Boolean,
    accentColor: Color,
    hasRemovedItems: Boolean,
    playbackMode: PlaybackMode,
    isVisible: Boolean,
    showCloseButton: Boolean,
    onSelectPlaybackMode: (PlaybackMode) -> Unit,
    onSelectTrack: (TrackItem) -> Unit,
    onMoveItem: (fromIndex: Int, toIndex: Int) -> Unit,
    onRemoveItem: (String) -> Unit,
    onRestoreFullQueue: () -> Unit,
    onClearQueue: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val searchFocusRequester = remember { FocusRequester() }

    var localItems by remember { mutableStateOf(queue) }
    var draggingTrackId by remember { mutableStateOf<String?>(null) }
    var dragStartIndex by remember { mutableIntStateOf(-1) }
    var dragCurrentIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var showModeMenu by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var isSearchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var shouldLocateCurrent by remember { mutableStateOf(false) }
    var locatedHighlightTrackId by remember { mutableStateOf<String?>(null) }

    val isFiltering = searchQuery.trim().isNotEmpty()
    val isOrderLockedByTrueRandom = playbackMode == PlaybackMode.TRUE_RANDOM
    val isReorderLocked = isFiltering || isOrderLockedByTrueRandom
    val displayedItems = remember(localItems, searchQuery, isOrderLockedByTrueRandom) {
        val filtered = filterQueueTracks(localItems, searchQuery)
        if (isOrderLockedByTrueRandom) {
            TrackSorter.sortTracks(
                tracks = filtered,
                option = LibrarySortOption(
                    field = LibrarySortField.NAME,
                    direction = SortDirection.ASC,
                ),
            )
        } else {
            filtered
        }
    }
    val hasCurrentTrackInQueue = remember(localItems, currentTrackId) {
        currentTrackId != null && localItems.any { it.id == currentTrackId }
    }
    val currentTrackIndexInDisplayed = remember(displayedItems, currentTrackId) {
        if (currentTrackId == null) -1 else displayedItems.indexOfFirst { it.id == currentTrackId }
    }
    val isCurrentTrackVisible by remember(currentTrackIndexInDisplayed) {
        derivedStateOf {
            if (currentTrackIndexInDisplayed < 0) false
            else listState.layoutInfo.visibleItemsInfo.any { it.index == currentTrackIndexInDisplayed }
        }
    }

    LaunchedEffect(queue, draggingTrackId, isOrderLockedByTrueRandom) {
        if (isOrderLockedByTrueRandom) {
            draggingTrackId = null
            dragStartIndex = -1
            dragCurrentIndex = -1
            dragOffsetY = 0f
            localItems = queue
        } else if (draggingTrackId == null) {
            localItems = queue
        }
    }

    LaunchedEffect(isVisible) {
        if (isVisible) {
            val currentIdx = displayedItems.indexOfFirst { it.id == currentTrackId }
            if (currentIdx > 2) {
                listState.scrollToItem((currentIdx - 1).coerceAtLeast(0))
            }
        } else {
            isSearchVisible = false
            searchQuery = ""
            showModeMenu = false
            showClearConfirm = false
            shouldLocateCurrent = false
            locatedHighlightTrackId = null
            draggingTrackId = null
            focusManager.clearFocus()
        }
    }

    LaunchedEffect(shouldLocateCurrent, currentTrackIndexInDisplayed, isFiltering) {
        if (!shouldLocateCurrent) return@LaunchedEffect
        val targetIdx = currentTrackIndexInDisplayed
        if (targetIdx >= 0) {
            val viewportHeight = listState.layoutInfo.viewportSize.height
            val scrollOffset = if (viewportHeight > 0) -(viewportHeight / 3) else 0
            listState.animateScrollToItem(index = targetIdx, scrollOffset = scrollOffset)
            locatedHighlightTrackId = currentTrackId
            shouldLocateCurrent = false
        } else if (!isFiltering) {
            shouldLocateCurrent = false
        }
    }

    LaunchedEffect(locatedHighlightTrackId) {
        if (locatedHighlightTrackId != null) {
            delay(900L)
            locatedHighlightTrackId = null
        }
    }

    LaunchedEffect(isSearchVisible) {
        if (isSearchVisible) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    val swapWithAdjacentIfNeeded: () -> Unit = {
        val fromIdx = dragCurrentIndex
        val draggedInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == draggingTrackId }
        if (fromIdx in localItems.indices && draggedInfo != null) {
            val draggedCenter = draggedInfo.offset + dragOffsetY + draggedInfo.size / 2f
            val nextInfo = if (fromIdx < localItems.lastIndex) {
                listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == fromIdx + 1 }
            } else null
            val prevInfo = if (fromIdx > 0) {
                listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == fromIdx - 1 }
            } else null

            when {
                nextInfo != null && draggedCenter > nextInfo.offset + nextInfo.size / 2f -> {
                    val updated = localItems.toMutableList()
                    val moved = updated.removeAt(fromIdx)
                    updated.add(fromIdx + 1, moved)
                    localItems = updated
                    dragOffsetY -= (nextInfo.offset - draggedInfo.offset)
                    dragCurrentIndex = fromIdx + 1
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                prevInfo != null && draggedCenter < prevInfo.offset + prevInfo.size / 2f -> {
                    val updated = localItems.toMutableList()
                    val moved = updated.removeAt(fromIdx)
                    updated.add(fromIdx - 1, moved)
                    localItems = updated
                    dragOffsetY += (draggedInfo.offset - prevInfo.offset)
                    dragCurrentIndex = fromIdx - 1
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }

            // Gentle auto-scroll when dragging close to viewport top/bottom
            val viewportStart = listState.layoutInfo.viewportStartOffset
            val viewportEnd = listState.layoutInfo.viewportEndOffset
            val edgeThreshold = 96f
            if (draggedCenter > viewportEnd - edgeThreshold && fromIdx < localItems.lastIndex) {
                scope.launch { listState.animateScrollToItem((fromIdx + 1).coerceAtMost(localItems.lastIndex)) }
            } else if (draggedCenter < viewportStart + edgeThreshold && fromIdx > 0) {
                scope.launch { listState.animateScrollToItem((fromIdx - 1).coerceAtLeast(0)) }
            }
        }
    }

    Column(modifier = modifier) {
        val modeIcon = when (playbackMode) {
            PlaybackMode.SINGLE_LOOP -> Icons.Rounded.RepeatOne
            PlaybackMode.SEQUENTIAL -> Icons.Rounded.FormatListNumbered
            PlaybackMode.LIST_LOOP -> Icons.Rounded.Repeat
            PlaybackMode.SMART_SHUFFLE -> Icons.Rounded.Shuffle
            PlaybackMode.TRUE_RANDOM -> Icons.Rounded.Casino
        }
        val modeLabel = when (playbackMode) {
            PlaybackMode.SINGLE_LOOP -> stringResource(R.string.mode_single_loop)
            PlaybackMode.SEQUENTIAL -> stringResource(R.string.mode_sequential)
            PlaybackMode.LIST_LOOP -> stringResource(R.string.mode_list_loop)
            PlaybackMode.SMART_SHUFFLE -> stringResource(R.string.mode_smart_shuffle)
            PlaybackMode.TRUE_RANDOM -> stringResource(R.string.mode_true_random)
        }
        val modeContentDesc = "${stringResource(R.string.cd_playback_mode)}: $modeLabel"

        val restoreButton: @Composable (iconOnly: Boolean) -> Unit = { iconOnly ->
            if (iconOnly) {
                IconButton(
                    onClick = onRestoreFullQueue,
                    modifier = Modifier.testTag("queue_restore_full_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Restore,
                        contentDescription = stringResource(R.string.queue_restore_all),
                        tint = accentColor,
                        modifier = Modifier.size(20.dp),
                    )
                }
            } else {
                TextButton(
                    onClick = onRestoreFullQueue,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("queue_restore_full_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Restore,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.queue_restore_all),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        val clearButton: @Composable (iconOnly: Boolean) -> Unit = { iconOnly ->
            if (iconOnly) {
                IconButton(
                    onClick = { showClearConfirm = true },
                    modifier = Modifier.testTag("queue_clear_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = stringResource(R.string.queue_clear_all),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                }
            } else {
                TextButton(
                    onClick = { showClearConfirm = true },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("queue_clear_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.queue_clear_all),
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        val locateButton: @Composable () -> Unit = {
            IconButton(
                onClick = {
                    val plan = computeQueueLocatePlan(
                        allItems = localItems,
                        displayedItems = displayedItems,
                        currentTrackId = currentTrackId,
                    ) ?: return@IconButton
                    if (plan.shouldClearSearch) {
                        searchQuery = ""
                        focusManager.clearFocus()
                    }
                    shouldLocateCurrent = true
                },
                modifier = Modifier.testTag("queue_locate_current_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MyLocation,
                    contentDescription = stringResource(R.string.cd_queue_locate_current),
                    tint = if (!isCurrentTrackVisible) {
                        accentColor
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(21.dp),
                )
            }
        }

        val searchButton: @Composable () -> Unit = {
            IconButton(
                onClick = {
                    if (isSearchVisible) {
                        searchQuery = ""
                        isSearchVisible = false
                        focusManager.clearFocus()
                    } else {
                        isSearchVisible = true
                    }
                },
                modifier = Modifier.testTag("queue_search_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = if (isSearchVisible) {
                        stringResource(R.string.library_search_close_cd)
                    } else {
                        stringResource(R.string.cd_queue_search)
                    },
                    tint = if (isSearchVisible) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        val modeButton: @Composable (compact: Boolean) -> Unit = { compact ->
            Box {
                if (compact) {
                    Surface(
                        onClick = { showModeMenu = true },
                        shape = RoundedCornerShape(999.dp),
                        color = accentColor.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.28f)),
                        modifier = Modifier
                            .size(48.dp)
                            .semantics { contentDescription = modeContentDesc }
                            .testTag("queue_playback_mode_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = modeIcon,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else {
                    Surface(
                        onClick = { showModeMenu = true },
                        shape = RoundedCornerShape(999.dp),
                        color = accentColor.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.28f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .semantics { contentDescription = modeContentDesc }
                            .testTag("queue_playback_mode_button"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                imageVector = modeIcon,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = modeLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = accentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                PlaybackModeDropdownMenu(
                    expanded = showModeMenu,
                    playbackMode = playbackMode,
                    accentColor = accentColor,
                    testTagPrefix = "queue_playback_mode",
                    onSelectMode = { mode ->
                        showModeMenu = false
                        onSelectPlaybackMode(mode)
                    },
                    onDismissRequest = { showModeMenu = false },
                )
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
        ) {
            val isWideHeader = maxWidth >= 480.dp
            val useIconOnlySecondaryActions = maxWidth < 330.dp
            val useCompactMode = maxWidth < 380.dp || (showCloseButton && maxWidth < 430.dp)
            val showQueueIcon = maxWidth >= 320.dp
            val useCompactTitle = maxWidth < 300.dp
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (showQueueIcon) 6.dp else 2.dp),
                ) {
                    if (showQueueIcon) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.queue_title),
                            style = if (useCompactTitle) {
                                MaterialTheme.typography.titleMedium
                            } else {
                                MaterialTheme.typography.titleLarge
                            },
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = when {
                                isFiltering -> stringResource(
                                    R.string.queue_search_results_subtitle,
                                    displayedItems.size,
                                    localItems.size,
                                )
                                isOrderLockedByTrueRandom -> stringResource(
                                    R.string.queue_subtitle_true_random_locked,
                                    localItems.size,
                                )
                                else -> stringResource(R.string.queue_subtitle, localItems.size)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (hasRemovedItems && isWideHeader) {
                        restoreButton(false)
                    }
                    if (localItems.isNotEmpty() && isWideHeader) {
                        clearButton(false)
                    }
                    if (hasCurrentTrackInQueue && isWideHeader) {
                        locateButton()
                    }
                    searchButton()
                    modeButton(useCompactMode)
                    if (showCloseButton) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("queue_close_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_queue_close),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
                if ((hasRemovedItems || localItems.isNotEmpty()) && !isWideHeader) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (hasCurrentTrackInQueue) {
                            locateButton()
                        }
                        if (hasRemovedItems) {
                            restoreButton(useIconOnlySecondaryActions)
                        }
                        if (localItems.isNotEmpty()) {
                            clearButton(useIconOnlySecondaryActions)
                        }
                    }
                }
            }
        }

        if (showClearConfirm) {
            AlertDialog(
                onDismissRequest = { showClearConfirm = false },
                title = { Text(stringResource(R.string.queue_clear_confirm_title)) },
                text = { Text(stringResource(R.string.queue_clear_confirm_message)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showClearConfirm = false
                            isSearchVisible = false
                            searchQuery = ""
                            draggingTrackId = null
                            focusManager.clearFocus()
                            onClearQueue()
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("queue_clear_confirm_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.queue_clear_confirm_action),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showClearConfirm = false },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.common_cancel))
                    }
                },
            )
        }

        AnimatedVisibility(
            visible = isSearchVisible,
            enter = fadeIn(tween(180)) + expandVertically(tween(200, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(180, easing = FastOutSlowInEasing)),
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                singleLine = true,
                placeholder = {
                    Text(
                        text = stringResource(R.string.queue_search_hint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                trailingIcon = {
                    IconButton(
                        onClick = {
                            if (searchQuery.isNotEmpty()) {
                                searchQuery = ""
                            } else {
                                isSearchVisible = false
                                focusManager.clearFocus()
                            }
                        },
                        modifier = Modifier.testTag("queue_search_clear_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = if (searchQuery.isNotEmpty()) {
                                stringResource(R.string.library_search_clear_cd)
                            } else {
                                stringResource(R.string.library_search_close_cd)
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .focusRequester(searchFocusRequester)
                    .testTag("queue_search_input"),
            )
        }

        Spacer(modifier = Modifier.height(4.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

        if (localItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.size(42.dp),
                    )
                    Text(
                        text = stringResource(R.string.queue_empty),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (hasRemovedItems) {
                        TextButton(
                            onClick = onRestoreFullQueue,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.queue_restore_all))
                        }
                    }
                }
            }
        } else if (displayedItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SearchOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.size(40.dp),
                    )
                    Text(
                        text = stringResource(R.string.library_search_empty, searchQuery.trim()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = { searchQuery = "" },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("queue_search_reset_button"),
                    ) {
                        Text(stringResource(R.string.queue_search_clear))
                    }
                }
            }
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                val isCompactRow = maxWidth < 310.dp
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("playback_queue_list"),
                    contentPadding = PaddingValues(
                        horizontal = if (isCompactRow) 8.dp else 12.dp,
                        vertical = 10.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    itemsIndexed(items = displayedItems, key = { _, item -> item.id }) { _, track ->
                        val isCurrent = track.id == currentTrackId
                        val isLocateHighlighted = isCurrent && locatedHighlightTrackId == track.id
                        val isDragging = !isReorderLocked && draggingTrackId == track.id
                        val elevation by animateDpAsState(
                            targetValue = if (isDragging) 10.dp else 0.dp,
                            label = "queue_item_elevation",
                        )
                        val itemBorderWidth by animateDpAsState(
                            targetValue = if (isLocateHighlighted) 2.dp else 1.dp,
                            animationSpec = tween(durationMillis = 220),
                            label = "queue_item_border_width",
                        )
                        val itemBackgroundColor by animateColorAsState(
                            targetValue = when {
                                isDragging -> MaterialTheme.colorScheme.surfaceContainerHigh
                                isLocateHighlighted -> accentColor.copy(alpha = 0.24f)
                                isCurrent -> accentColor.copy(alpha = 0.14f)
                                else -> MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            animationSpec = tween(durationMillis = 240),
                            label = "queue_item_bg",
                        )
                        val itemBorderColor by animateColorAsState(
                            targetValue = when {
                                isDragging -> accentColor.copy(alpha = 0.7f)
                                isLocateHighlighted -> accentColor
                                isCurrent -> accentColor.copy(alpha = 0.45f)
                                else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
                            },
                            animationSpec = tween(durationMillis = 240),
                            label = "queue_item_border",
                        )
                        val audioQuality = rememberAudioQuality(track)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .zIndex(if (isDragging) 1f else 0f)
                                .graphicsLayer {
                                    translationY = if (isDragging) dragOffsetY else 0f
                                    scaleX = if (isDragging) 1.02f else 1f
                                    scaleY = if (isDragging) 1.02f else 1f
                                }
                                .shadow(elevation, RoundedCornerShape(14.dp))
                                .clip(RoundedCornerShape(14.dp))
                                .background(itemBackgroundColor)
                                .border(
                                    width = itemBorderWidth,
                                    color = itemBorderColor,
                                    shape = RoundedCornerShape(14.dp),
                                )
                                .clickable { onSelectTrack(track) }
                                .padding(vertical = 6.dp)
                                .testTag("queue_item_${track.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (isReorderLocked) {
                                Spacer(modifier = Modifier.width(if (isCompactRow) 8.dp else 12.dp))
                            } else {
                                // Dedicated 48dp drag handle for immediate reorder
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .pointerInput(track.id) {
                                            detectVerticalDragGestures(
                                                onDragStart = {
                                                    val idx = localItems.indexOfFirst { it.id == track.id }
                                                    if (idx >= 0) {
                                                        draggingTrackId = track.id
                                                        dragStartIndex = idx
                                                        dragCurrentIndex = idx
                                                        dragOffsetY = 0f
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    }
                                                },
                                                onVerticalDrag = { change, dragAmount ->
                                                    if (draggingTrackId == track.id) {
                                                        change.consume()
                                                        dragOffsetY += dragAmount
                                                        swapWithAdjacentIfNeeded()
                                                    }
                                                },
                                                onDragEnd = {
                                                    if (draggingTrackId == track.id) {
                                                        val from = dragStartIndex
                                                        val to = dragCurrentIndex
                                                        draggingTrackId = null
                                                        dragStartIndex = -1
                                                        dragCurrentIndex = -1
                                                        dragOffsetY = 0f
                                                        if (from >= 0 && to >= 0 && from != to) {
                                                            onMoveItem(from, to)
                                                        }
                                                    }
                                                },
                                                onDragCancel = {
                                                    if (draggingTrackId == track.id) {
                                                        val from = dragStartIndex
                                                        val to = dragCurrentIndex
                                                        draggingTrackId = null
                                                        dragStartIndex = -1
                                                        dragCurrentIndex = -1
                                                        dragOffsetY = 0f
                                                        if (from >= 0 && to >= 0 && from != to) {
                                                            onMoveItem(from, to)
                                                        } else {
                                                            localItems = queue
                                                        }
                                                    }
                                                },
                                            )
                                        }
                                        .testTag("queue_drag_handle_${track.id}"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DragHandle,
                                        contentDescription = stringResource(R.string.cd_queue_drag_reorder),
                                        tint = if (isDragging) {
                                            accentColor
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                        },
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .size(if (isCompactRow) 38.dp else 46.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                            ) {
                                TrackCoverImage(
                                    track = track,
                                    contentDescription = track.title,
                                    thumbnailSizeDp = 56.dp,
                                )
                                if (isCurrent && isPlaying) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color.Black.copy(alpha = 0.48f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.GraphicEq,
                                            contentDescription = null,
                                            tint = accentColor,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(if (isCompactRow) 8.dp else 12.dp))

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                    ),
                                    color = if (isCurrent) accentColor else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = track.artist.trim().ifEmpty { stringResource(R.string.library_various_artists) },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (audioQuality != null && !isCompactRow) {
                                        AudioQualityBadge(quality = audioQuality, compact = true, track = track)
                                    }
                                    Text(
                                        text = TtmlTimeParser.formatTimestamp(track.durationMs),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                    )
                                }
                            }

                            IconButton(
                                onClick = { onRemoveItem(track.id) },
                                modifier = Modifier.testTag("queue_remove_${track.id}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.cd_queue_remove),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }

                LazyListFastScrollbar(
                    listState = listState,
                    accentColor = accentColor,
                    topPadding = 6.dp,
                    bottomPadding = 12.dp,
                    endPadding = 2.dp,
                    testTag = "queue_fast_scrollbar",
                    labelProvider = { idx, _ ->
                        val total = displayedItems.size
                        if (total <= 0) null else "${(idx + 1).coerceIn(1, total)} / $total"
                    },
                )
            }
        }
    }
}

@Composable
internal fun PlaybackModeDropdownMenu(
    expanded: Boolean,
    playbackMode: PlaybackMode,
    accentColor: Color,
    testTagPrefix: String,
    onSelectMode: (PlaybackMode) -> Unit,
    onDismissRequest: () -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
    ) {
        val options = listOf(
            PlaybackMode.SINGLE_LOOP to R.string.mode_single_loop,
            PlaybackMode.SEQUENTIAL to R.string.mode_sequential,
            PlaybackMode.LIST_LOOP to R.string.mode_list_loop,
            PlaybackMode.SMART_SHUFFLE to R.string.mode_smart_shuffle,
            PlaybackMode.TRUE_RANDOM to R.string.mode_true_random,
        )
        options.forEach { (mode, labelRes) ->
            val icon = when (mode) {
                PlaybackMode.SINGLE_LOOP -> Icons.Rounded.RepeatOne
                PlaybackMode.SEQUENTIAL -> Icons.Rounded.FormatListNumbered
                PlaybackMode.LIST_LOOP -> Icons.Rounded.Repeat
                PlaybackMode.SMART_SHUFFLE -> Icons.Rounded.Shuffle
                PlaybackMode.TRUE_RANDOM -> Icons.Rounded.Casino
            }
            DropdownMenuItem(
                text = { Text(stringResource(labelRes)) },
                leadingIcon = {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = {
                    if (mode == playbackMode) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
                onClick = { onSelectMode(mode) },
                modifier = Modifier.testTag("${testTagPrefix}_${mode.name.lowercase()}"),
            )
        }
    }
}
