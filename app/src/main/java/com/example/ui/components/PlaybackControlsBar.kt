package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Lyrics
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.PlaybackMode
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
    playbackMode: PlaybackMode = PlaybackMode.LIST_LOOP,
    onSelectPlaybackMode: (PlaybackMode) -> Unit = {},
    onSeek: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleView: () -> Unit,
    onOpenStyleSheet: () -> Unit,
    modifier: Modifier = Modifier,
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

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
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
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val currentMs = if (isDragging) (dragFraction * safeDuration).toLong() else positionMs
            Text(
                text = TtmlTimeParser.formatTimestamp(currentMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Box {
                IconButton(
                    onClick = { showModeMenu = true },
                    modifier = Modifier.testTag("playback_mode_button"),
                ) {
                    Icon(
                        imageVector = modeIcon,
                        contentDescription = "${stringResource(R.string.cd_playback_mode)}: $modeLabel",
                        tint = accentColor,
                        modifier = Modifier.size(20.dp),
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

            Text(
                text = TtmlTimeParser.formatTimestamp(safeDuration),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(2.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showViewToggle) {
                IconButton(
                    onClick = onToggleView,
                    modifier = Modifier.testTag("toggle_cover_lyrics_button"),
                ) {
                    Icon(
                        imageVector = if (showingLyrics) Icons.Rounded.Album else Icons.Rounded.Lyrics,
                        contentDescription = if (showingLyrics) stringResource(R.string.action_show_cover) else stringResource(R.string.action_show_lyrics),
                        tint = if (showingLyrics) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                }
            } else {
                Spacer(modifier = Modifier.size(48.dp))
            }

            IconButton(
                onClick = onPrevious,
                modifier = Modifier.testTag("prev_track_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = stringResource(R.string.cd_previous_track),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(34.dp),
                )
            }

            Surface(
                onClick = onPlayPause,
                shape = CircleShape,
                color = Color.Transparent,
                modifier = Modifier
                    .size(68.dp)
                    .scale(playScale)
                    .testTag("play_pause_button"),
            ) {
                Box(
                    modifier = Modifier
                        .background(
                            Brush.linearGradient(listOf(accentColor, secondaryAccent)),
                            CircleShape,
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) stringResource(R.string.action_pause) else stringResource(R.string.action_play),
                        tint = Color(0xFF07090F),
                        modifier = Modifier.size(36.dp),
                    )
                }
            }

            IconButton(
                onClick = onNext,
                modifier = Modifier.testTag("next_track_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = stringResource(R.string.cd_next_track),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(34.dp),
                )
            }

            IconButton(
                onClick = onOpenStyleSheet,
                modifier = Modifier.testTag("open_style_sheet_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = stringResource(R.string.cd_lyric_style),
                    tint = accentColor,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}
