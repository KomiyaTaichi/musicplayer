package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.PlaybackMode
import com.example.model.ReplayGainCalculator
import com.example.parser.TtmlTimeParser

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PlaybackControlsBar(
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    accentColor: Color,
    secondaryAccent: Color,
    showingLyrics: Boolean,
    showViewToggle: Boolean,
    useSolidPlayButton: Boolean = false,
    onOpenQueue: () -> Unit = {},
    playbackMode: PlaybackMode = PlaybackMode.LIST_LOOP,
    onSelectPlaybackMode: ((PlaybackMode) -> Unit)? = null,
    onSeek: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleView: () -> Unit,
    onOpenStyleSheet: () -> Unit,
    modifier: Modifier = Modifier,
    onLongPressStyleSheet: (() -> Unit)? = null,
    replayGainEnabled: Boolean = false,
    replayGainDb: Float? = null,
    replayGainPeak: Float? = null,
    horizontalPaddingOverride: Dp? = null,
) {
    val safeDuration = durationMs.coerceAtLeast(1000L)
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val sliderValue = if (isDragging) {
        dragFraction
    } else {
        (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    }

    val playScale by animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.94f,
        animationSpec = spring(dampingRatio = 0.6f),
        label = "play_btn_scale",
    )

    val hasReplayGain = replayGainDb != null && replayGainDb.isFinite()
    val showReplayGain = replayGainEnabled && hasReplayGain
    val context = androidx.compose.ui.platform.LocalContext.current
    var lastReplayGainText by remember { mutableStateOf("") }
    if (showReplayGain) {
        lastReplayGainText = ReplayGainCalculator.formatCompactStatus(context, replayGainDb, replayGainPeak)
    }

    val controlsTopGap by animateDpAsState(
        targetValue = if (showReplayGain) 14.dp else 4.dp,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f),
        label = "progress_bar_rg_lift",
    )

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val isTightWidth = maxWidth < 300.dp
        val isUltraTightWidth = maxWidth < 248.dp
        val horizontalPadding = horizontalPaddingOverride ?: if (isTightWidth) 0.dp else 20.dp
        val sideIconSize = if (isTightWidth) 20.dp else 24.dp
        val skipIconSize = if (isTightWidth) 28.dp else 34.dp
        val playButtonSize = if (isTightWidth) 54.dp else 68.dp
        val playIconSize = if (isTightWidth) 28.dp else 36.dp

        val haptics = LocalHapticFeedback.current
        val queueContentDesc = stringResource(R.string.cd_open_queue)
        var showModeMenu by remember { mutableStateOf(false) }
        val queueButton: @Composable () -> Unit = {
            if (onSelectPlaybackMode != null) {
                Box {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                role = Role.Button,
                                onClick = onOpenQueue,
                                onLongClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    showModeMenu = true
                                },
                            )
                            .semantics { contentDescription = queueContentDesc }
                            .testTag("open_queue_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(sideIconSize),
                        )
                    }
                    PlaybackModeDropdownMenu(
                        expanded = showModeMenu,
                        playbackMode = playbackMode,
                        accentColor = accentColor,
                        testTagPrefix = "controls_playback_mode",
                        onSelectMode = { mode ->
                            showModeMenu = false
                            onSelectPlaybackMode(mode)
                        },
                        onDismissRequest = { showModeMenu = false },
                    )
                }
            } else {
                IconButton(
                    onClick = onOpenQueue,
                    modifier = Modifier.testTag("open_queue_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = queueContentDesc,
                        tint = accentColor,
                        modifier = Modifier.size(sideIconSize),
                    )
                }
            }
        }

        val previousButton: @Composable () -> Unit = {
            IconButton(
                onClick = onPrevious,
                modifier = Modifier.testTag("prev_track_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = stringResource(R.string.cd_previous_track),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(skipIconSize),
                )
            }
        }

        val playPauseButton: @Composable () -> Unit = {
            Surface(
                onClick = onPlayPause,
                shape = CircleShape,
                color = Color.Transparent,
                modifier = Modifier
                    .size(playButtonSize)
                    .scale(playScale)
                    .testTag("play_pause_button"),
            ) {
                val buttonModifier = if (useSolidPlayButton) {
                    Modifier.background(accentColor, CircleShape)
                } else {
                    Modifier.background(
                        Brush.linearGradient(listOf(accentColor, secondaryAccent)),
                        CircleShape,
                    )
                }
                val effectiveButtonBg = if (useSolidPlayButton) {
                    accentColor
                } else {
                    Color(
                        red = (accentColor.red + secondaryAccent.red) * 0.5f,
                        green = (accentColor.green + secondaryAccent.green) * 0.5f,
                        blue = (accentColor.blue + secondaryAccent.blue) * 0.5f,
                    )
                }
                val playIconTint = com.example.ui.theme.CoverPaletteExtractor.ensureBestOnColor(
                    preferred = Color.White,
                    surface = effectiveButtonBg,
                    minContrast = 4.8,
                )
                Box(
                    modifier = buttonModifier
                        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) stringResource(R.string.action_pause) else stringResource(R.string.action_play),
                        tint = playIconTint,
                        modifier = Modifier.size(playIconSize),
                    )
                }
            }
        }

        val nextButton: @Composable () -> Unit = {
            IconButton(
                onClick = onNext,
                modifier = Modifier.testTag("next_track_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = stringResource(R.string.cd_next_track),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(skipIconSize),
                )
            }
        }

        val styleButton: @Composable () -> Unit = {
            if (onLongPressStyleSheet != null) {
                val styleCd = stringResource(R.string.inst_cd_long_press_hint)
                ProvideShortLongPressTimeout {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                role = Role.Button,
                                onClick = onOpenStyleSheet,
                                onLongClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onLongPressStyleSheet()
                                },
                            )
                            .semantics { contentDescription = styleCd }
                            .testTag("open_style_sheet_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(sideIconSize),
                        )
                    }
                }
            } else {
                IconButton(
                    onClick = onOpenStyleSheet,
                    modifier = Modifier.testTag("open_style_sheet_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = stringResource(R.string.cd_lyric_style),
                        tint = accentColor,
                        modifier = Modifier.size(sideIconSize),
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding),
        ) {
            val activeTrackColor = accentColor
            val inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
            val thumbWidth by animateDpAsState(
                targetValue = if (isDragging) 3.dp else 4.dp,
                animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
                label = "seek_thumb_width",
            )
            val thumbHeight by animateDpAsState(
                targetValue = if (isDragging) 26.dp else 24.dp,
                animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
                label = "seek_thumb_height",
            )
            Box(modifier = Modifier.fillMaxWidth()) {
                Slider(
                    value = sliderValue,
                    onValueChange = { fraction ->
                        isDragging = true
                        dragFraction = fraction
                    },
                    onValueChangeFinished = {
                        isDragging = false
                        onSeek((dragFraction * safeDuration).toLong())
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.onSurface,
                        activeTrackColor = activeTrackColor,
                        inactiveTrackColor = inactiveTrackColor,
                    ),
                    thumb = {
                        Box(
                            modifier = Modifier
                                .size(width = thumbWidth, height = thumbHeight)
                                .clip(RoundedCornerShape(999.dp))
                                .background(MaterialTheme.colorScheme.onSurface),
                        )
                    },
                    track = { sliderState ->
                        val range = (sliderState.valueRange.endInclusive - sliderState.valueRange.start)
                            .coerceAtLeast(0.0001f)
                        val fraction = ((sliderState.value - sliderState.valueRange.start) / range)
                            .coerceIn(0f, 1f)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(inactiveTrackColor),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(activeTrackColor),
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("playback_seek_slider"),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 38.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val currentMs = if (isDragging) (dragFraction * safeDuration).toLong() else positionMs
                    Text(
                        text = TtmlTimeParser.formatTimestamp(currentMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        androidx.compose.animation.AnimatedVisibility(
                            visible = showReplayGain,
                            enter = fadeIn(animationSpec = tween(220)) +
                                slideInVertically(animationSpec = tween(220)) { it / 2 },
                            exit = fadeOut(animationSpec = tween(180)) +
                                slideOutVertically(animationSpec = tween(180)) { it / 2 },
                        ) {
                            Text(
                                text = lastReplayGainText,
                                style = MaterialTheme.typography.labelSmall,
                                color = accentColor.copy(alpha = 0.9f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("playback_replay_gain_info"),
                            )
                        }
                    }

                    Text(
                        text = TtmlTimeParser.formatTimestamp(safeDuration),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(if (isUltraTightWidth) 2.dp else controlsTopGap))

            if (isUltraTightWidth) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    previousButton()
                    playPauseButton()
                    nextButton()
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    queueButton()
                    styleButton()
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    queueButton()
                    previousButton()
                    playPauseButton()
                    nextButton()
                    styleButton()
                }
            }
        }
    }
}

/**
 * Shortens the long-press timeout for secondary-action buttons (e.g., Playback Settings)
 * so holding to open the Original/Instrumental link menu feels snappy without hurting normal taps.
 */
@Composable
fun ProvideShortLongPressTimeout(
    timeoutMs: Long = 260L,
    content: @Composable () -> Unit,
) {
    val base = LocalViewConfiguration.current
    val faster = remember(base, timeoutMs) {
        object : ViewConfiguration by base {
            override val longPressTimeoutMillis: Long
                get() = minOf(base.longPressTimeoutMillis, timeoutMs)
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides faster, content = content)
}

