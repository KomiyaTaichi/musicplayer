package com.example.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.model.PlaybackMode
import com.example.model.TrackItem
import com.example.parser.TtmlTimeParser
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaybackQueueSheet(
    queue: List<TrackItem>,
    currentTrackId: String?,
    isPlaying: Boolean,
    accentColor: Color,
    hasRemovedItems: Boolean,
    playbackMode: PlaybackMode = PlaybackMode.LIST_LOOP,
    onSelectPlaybackMode: (PlaybackMode) -> Unit = {},
    onSelectTrack: (TrackItem) -> Unit,
    onMoveItem: (fromIndex: Int, toIndex: Int) -> Unit,
    onRemoveItem: (String) -> Unit,
    onRestoreFullQueue: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val listState = rememberLazyListState()
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var localItems by remember { mutableStateOf(queue) }
    var draggingTrackId by remember { mutableStateOf<String?>(null) }
    var dragStartIndex by remember { mutableIntStateOf(-1) }
    var dragCurrentIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var showModeMenu by remember { mutableStateOf(false) }

    LaunchedEffect(queue, draggingTrackId) {
        if (draggingTrackId == null) {
            localItems = queue
        }
    }

    LaunchedEffect(Unit) {
        val currentIdx = queue.indexOfFirst { it.id == currentTrackId }
        if (currentIdx > 2) {
            listState.scrollToItem((currentIdx - 1).coerceAtLeast(0))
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

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("playback_queue_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.76f),
        ) {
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

            val restoreButton: @Composable () -> Unit = {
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

            val modeButton: @Composable () -> Unit = {
                Box {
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
                    DropdownMenu(
                        expanded = showModeMenu,
                        onDismissRequest = { showModeMenu = false },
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
                                onClick = {
                                    showModeMenu = false
                                    onSelectPlaybackMode(mode)
                                },
                                modifier = Modifier.testTag("queue_playback_mode_${mode.name.lowercase()}"),
                            )
                        }
                    }
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
            ) {
                val isWideHeader = maxWidth >= 460.dp
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(24.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.queue_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(R.string.queue_subtitle, localItems.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (hasRemovedItems && isWideHeader) {
                            restoreButton()
                        }
                        modeButton()
                    }
                    if (hasRemovedItems && !isWideHeader) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            restoreButton()
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

            if (localItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(32.dp),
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
                            TextButton(onClick = onRestoreFullQueue) {
                                Text(stringResource(R.string.queue_restore_all))
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("playback_queue_list"),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    itemsIndexed(items = localItems, key = { _, item -> item.id }) { index, track ->
                        val isCurrent = track.id == currentTrackId
                        val isDragging = draggingTrackId == track.id
                        val elevation by animateDpAsState(
                            targetValue = if (isDragging) 10.dp else 0.dp,
                            label = "queue_item_elevation",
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
                                .background(
                                    when {
                                        isDragging -> MaterialTheme.colorScheme.surfaceContainerHigh
                                        isCurrent -> accentColor.copy(alpha = 0.14f)
                                        else -> MaterialTheme.colorScheme.surfaceContainerLow
                                    }
                                )
                                .border(
                                    width = 1.dp,
                                    color = when {
                                        isDragging -> accentColor.copy(alpha = 0.7f)
                                        isCurrent -> accentColor.copy(alpha = 0.45f)
                                        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                )
                                .clickable { onSelectTrack(track) }
                                .padding(vertical = 6.dp)
                                .testTag("queue_item_${track.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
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
                                    tint = if (isDragging) accentColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    modifier = Modifier.size(22.dp),
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(46.dp)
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

                            Spacer(modifier = Modifier.width(12.dp))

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
                                    if (audioQuality != null) {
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
            }
        }
    }
}
