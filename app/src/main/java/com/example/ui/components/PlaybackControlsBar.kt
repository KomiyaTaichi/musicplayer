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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.PlaybackMode
import com.example.model.ReplayGainCalculator
import com.example.parser.TtmlTimeParser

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
    playbackMode: PlaybackMode = PlaybackMode.LIST_LOOP,
    onSelectPlaybackMode: (PlaybackMode) -> Unit = {},
    onSeek: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleView: () -> Unit,
    onOpenStyleSheet: () -> Unit,
    modifier: Modifier = Modifier,
    replayGainEnabled: Boolean = false,
    replayGainDb: Float? = null,
    replayGainPeak: Float? = null,
    horizontalPaddingOverride: Dp? = null,
) {
    val safeDuration = durationMs.coerceAtLeast(1000L)
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var showModeMenu by remember { mutableStateOf(false) }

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
    var lastReplayGainText by remember { mutableStateOf("") }
    if (showReplayGain) {
        lastReplayGainText = ReplayGainCalculator.formatCompactStatus(replayGainDb, replayGainPeak)
    }

    val controlsTopGap by animateDpAsState(
        targetValue = if (showReplayGain) 16.dp else 6.dp,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f),
        label = "progress_bar_rg_lift",
    )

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

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val isTightWidth = maxWidth < 300.dp
        val isUltraTightWidth = maxWidth < 248.dp
        val horizontalPadding = horizontalPaddingOverride ?: if (isTightWidth) 0.dp else 20.dp
        val sideIconSize = if (isTightWidth) 20.dp else 24.dp
        val skipIconSize = if (isTightWidth) 28.dp else 34.dp
        val playButtonSize = if (isTightWidth) 54.dp else 68.dp
        val playIconSize = if (isTightWidth) 28.dp else 36.dp

        val modeButton: @Composable () -> Unit = {
            Box {
                IconButton(
                    onClick = { showModeMenu = true },
                    modifier = Modifier.testTag("playback_mode_button"),
                ) {
                    Icon(
                        imageVector = modeIcon,
                        contentDescription = "${stringResource(R.string.cd_playback_mode)}: $modeLabel",
                        tint = accentColor,
                        modifier = Modifier.size(sideIconSize),
                    )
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
                            leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            trailingIcon = {
                                if (mode == playbackMode) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = accentColor, modifier = Modifier.size(18.dp))
                                }
                            },
                            onClick = {
                                showModeMenu = false
                                onSelectPlaybackMode(mode)
                            },
                            modifier = Modifier.testTag("playback_mode_${mode.name.lowercase()}"),
                        )
                    }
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
                val averageLuminance = if (useSolidPlayButton) {
                    accentColor.luminance()
                } else {
                    (accentColor.luminance() + secondaryAccent.luminance()) * 0.5f
                }
                val playIconTint = if (averageLuminance < 0.35f) Color.White else Color(0xFF07090F)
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

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding),
        ) {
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
                    activeTrackColor = accentColor,
                    inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("playback_seek_slider"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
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
                    modeButton()
                    styleButton()
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    modeButton()
                    previousButton()
                    playPauseButton()
                    nextButton()
                    styleButton()
                }
            }
        }
    }
}
