package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.C
import com.example.R
import com.example.model.AudioOutputFormatter
import com.example.model.AudioOutputTelemetry
import com.example.model.TrackItem
import com.example.playback.AndroidAudioAutoAligner
import com.example.playback.FormatMismatchKind
import com.example.playback.InstrumentalSyncMath
import com.example.playback.StreamAudioFormat
import com.example.util.InstrumentalCandidateMatcher
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Composable
fun InstrumentalLinkDialog(
    track: TrackItem,
    libraryTracks: List<TrackItem>,
    isInstrumentalMode: Boolean,
    audioOutputTelemetry: AudioOutputTelemetry,
    accentColor: Color,
    isCurrentTrack: Boolean = true,
    onSetInstrumentalMode: (Boolean) -> Unit,
    onPreviewOffset: (Long) -> Unit,
    onCommitOffset: (Long) -> Unit,
    onLinkLibraryTrack: (TrackItem) -> Unit,
    onPickExternalFile: () -> Unit,
    onUnlink: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val hasLink = !track.instrumentalUri.isNullOrBlank()
    var showPicker by remember(track.id, hasLink) { mutableStateOf(!hasLink) }
    var searchQuery by remember(track.id) { mutableStateOf("") }
    var sliderOffsetMs by remember(track.id, track.instrumentalOffsetMs) {
        mutableLongStateOf(InstrumentalSyncMath.clampOffsetMs(track.instrumentalOffsetMs))
    }
    var isAutoAligning by remember(track.id) { mutableStateOf(false) }
    var autoAlignMessage by remember(track.id, track.instrumentalUri) { mutableStateOf<String?>(null) }
    var autoAlignIsError by remember(track.id, track.instrumentalUri) { mutableStateOf(false) }

    LaunchedEffect(track.instrumentalOffsetMs) {
        sliderOffsetMs = InstrumentalSyncMath.clampOffsetMs(track.instrumentalOffsetMs)
    }

    val candidates by remember(track, libraryTracks) {
        derivedStateOf { InstrumentalCandidateMatcher.findCandidates(track, libraryTracks, maxResults = 6) }
    }
    val linkedLibraryTrack by remember(track.instrumentalUri, libraryTracks) {
        derivedStateOf {
            val uri = track.instrumentalUri
            if (uri.isNullOrBlank()) null else libraryTracks.firstOrNull { it.audioUri == uri }
        }
    }
    val filteredLibrary by remember(track.id, libraryTracks, searchQuery) {
        derivedStateOf {
            val q = searchQuery.trim().lowercase()
            libraryTracks.asSequence()
                .filter { it.id != track.id && !it.audioUri.isNullOrBlank() }
                .filter { item ->
                    if (q.isEmpty()) true else {
                        item.title.lowercase().contains(q) ||
                            item.artist.lowercase().contains(q) ||
                            item.album.lowercase().contains(q)
                    }
                }
                .take(40)
                .toList()
        }
    }

    val mainFormat = remember(track, audioOutputTelemetry, isCurrentTrack) {
        StreamAudioFormat(
            sampleRateHz = (if (isCurrentTrack) audioOutputTelemetry.inputSampleRateHz else 0)
                .takeIf { it > 0 } ?: track.sampleRateHz,
            channelCount = if (isCurrentTrack) audioOutputTelemetry.inputChannelCount else 0,
            bitDepthOrEncoding = when {
                isCurrentTrack && audioOutputTelemetry.inputPcmEncoding != C.ENCODING_INVALID ->
                    pcmEncodingToBits(audioOutputTelemetry.inputPcmEncoding)
                track.bitDepth > 0 -> track.bitDepth
                else -> 0
            },
        )
    }

    val instFormat = remember(linkedLibraryTrack, audioOutputTelemetry, isCurrentTrack) {
        val telemetryActive = isCurrentTrack && audioOutputTelemetry.instrumentalActive
        StreamAudioFormat(
            sampleRateHz = if (telemetryActive && audioOutputTelemetry.instrumentalInputSampleRateHz > 0) {
                audioOutputTelemetry.instrumentalInputSampleRateHz
            } else {
                linkedLibraryTrack?.sampleRateHz ?: 0
            },
            channelCount = if (telemetryActive) audioOutputTelemetry.instrumentalInputChannelCount else 0,
            bitDepthOrEncoding = when {
                telemetryActive && audioOutputTelemetry.instrumentalInputPcmEncoding != C.ENCODING_INVALID ->
                    pcmEncodingToBits(audioOutputTelemetry.instrumentalInputPcmEncoding)
                (linkedLibraryTrack?.bitDepth ?: 0) > 0 -> linkedLibraryTrack?.bitDepth ?: 0
                else -> 0
            },
        )
    }

    val mismatches = remember(mainFormat, instFormat) {
        InstrumentalSyncMath.detectFormatMismatches(mainFormat, instFormat)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .heightIn(max = 680.dp)
                .testTag("instrumental_link_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = if (showPicker && hasLink) 8.dp else 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (showPicker && hasLink) {
                        IconButton(
                            onClick = { showPicker = false },
                            modifier = Modifier.testTag("inst_dialog_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.inst_action_back),
                            )
                        }
                    } else {
                        Icon(
                            imageVector = if (showPicker) Icons.Rounded.GraphicEq else Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(
                                if (showPicker) R.string.inst_dialog_title_pick else R.string.inst_dialog_title_linked
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("inst_dialog_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.inst_action_done),
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (!showPicker && hasLink) {
                        val canAutoAlign = !track.audioUri.isNullOrBlank() && !track.instrumentalUri.isNullOrBlank()
                        LinkedInstrumentalContent(
                            linkedTitle = track.instrumentalTitle?.takeIf { it.isNotBlank() }
                                ?: linkedLibraryTrack?.title
                                ?: stringResource(R.string.inst_unknown_title),
                            isCurrentTrack = isCurrentTrack,
                            isInstrumentalMode = isInstrumentalMode,
                            offsetMs = sliderOffsetMs,
                            mainFormat = mainFormat,
                            instFormat = instFormat,
                            mismatches = mismatches,
                            bitPerfectBypassed = isCurrentTrack && audioOutputTelemetry.bitPerfectBypassedForInstrumental,
                            canAutoAlign = canAutoAlign,
                            isAutoAligning = isAutoAligning,
                            autoAlignMessage = autoAlignMessage,
                            autoAlignIsError = autoAlignIsError,
                            accentColor = accentColor,
                            onSetInstrumentalMode = onSetInstrumentalMode,
                            onAutoAlign = {
                                val mainUri = track.audioUri ?: return@LinkedInstrumentalContent
                                val instUri = track.instrumentalUri ?: return@LinkedInstrumentalContent
                                if (isAutoAligning) return@LinkedInstrumentalContent
                                isAutoAligning = true
                                autoAlignMessage = null
                                autoAlignIsError = false
                                coroutineScope.launch {
                                    val result = AndroidAudioAutoAligner.alignTracks(
                                        context = context,
                                        mainUriString = mainUri,
                                        instrumentalUriString = instUri,
                                    )
                                    isAutoAligning = false
                                    if (result != null) {
                                        sliderOffsetMs = result.offsetMs
                                        onCommitOffset(result.offsetMs)
                                        val confidencePct = (result.confidence * 100f).roundToInt().coerceIn(0, 100)
                                        val offsetText = InstrumentalSyncMath.formatOffsetLabel(result.offsetMs)
                                        autoAlignIsError = result.confidence < 0.35f
                                        autoAlignMessage = if (result.confidence >= 0.35f) {
                                            context.getString(R.string.inst_auto_align_done, offsetText, confidencePct)
                                        } else {
                                            context.getString(R.string.inst_auto_align_low_confidence, offsetText, confidencePct)
                                        }
                                    } else {
                                        autoAlignIsError = true
                                        autoAlignMessage = context.getString(R.string.inst_auto_align_failed)
                                    }
                                }
                            },
                            onSliderChange = { newOffset ->
                                sliderOffsetMs = newOffset
                                if (isCurrentTrack) {
                                    onPreviewOffset(newOffset)
                                }
                            },
                            onSliderCommit = {
                                onCommitOffset(sliderOffsetMs)
                            },
                            onStepOffset = { delta ->
                                val next = InstrumentalSyncMath.clampOffsetMs(sliderOffsetMs + delta)
                                sliderOffsetMs = next
                                onCommitOffset(next)
                            },
                            onResetOffset = {
                                sliderOffsetMs = 0L
                                onCommitOffset(0L)
                            },
                        )
                    } else {
                        PickerContent(
                            mainFormat = mainFormat,
                            candidates = candidates,
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            filteredLibrary = filteredLibrary,
                            accentColor = accentColor,
                            onPickExternalFile = onPickExternalFile,
                            onSelectTrack = { chosen ->
                                onLinkLibraryTrack(chosen)
                                showPicker = false
                            },
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                // Footer actions
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!showPicker && hasLink) {
                        TextButton(
                            onClick = onUnlink,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("inst_unlink_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LinkOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = stringResource(R.string.inst_action_unlink),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        OutlinedButton(
                            onClick = { showPicker = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("inst_change_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(text = stringResource(R.string.inst_action_change))
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("inst_done_button"),
                    ) {
                        Text(text = stringResource(R.string.inst_action_done))
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkedInstrumentalContent(
    linkedTitle: String,
    isCurrentTrack: Boolean,
    isInstrumentalMode: Boolean,
    offsetMs: Long,
    mainFormat: StreamAudioFormat,
    instFormat: StreamAudioFormat,
    mismatches: Set<FormatMismatchKind>,
    bitPerfectBypassed: Boolean,
    canAutoAlign: Boolean,
    isAutoAligning: Boolean,
    autoAlignMessage: String?,
    autoAlignIsError: Boolean,
    accentColor: Color,
    onSetInstrumentalMode: (Boolean) -> Unit,
    onAutoAlign: () -> Unit,
    onSliderChange: (Long) -> Unit,
    onSliderCommit: () -> Unit,
    onStepOffset: (Long) -> Unit,
    onResetOffset: () -> Unit,
) {
    // Current linked track card
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.inst_linked_current_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = linkedTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    // Audition switcher: Original <-> Instrumental (shown when editing active playback track)
    if (isCurrentTrack) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val originalSelected = !isInstrumentalMode
            Box(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (originalSelected) accentColor else Color.Transparent)
                    .clickable { onSetInstrumentalMode(false) }
                    .testTag("inst_dialog_mode_original"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.inst_label_original),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (originalSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (originalSelected) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isInstrumentalMode) accentColor else Color.Transparent)
                    .clickable { onSetInstrumentalMode(true) }
                    .testTag("inst_dialog_mode_instrumental"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.inst_label_instrumental),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isInstrumentalMode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (isInstrumentalMode) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }

    // Format comparison card (sample rate, bit depth, channels)
    val mainFormatLabel = formatSummary(mainFormat) ?: stringResource(R.string.inst_format_unknown)
    val instFormatLabel = formatSummary(instFormat) ?: stringResource(R.string.inst_format_unknown)
    val hasBothFormats = formatSummary(mainFormat) != null && formatSummary(instFormat) != null
    val hasMismatch = mismatches.isNotEmpty()
    val mismatchColor = if (hasMismatch) MaterialTheme.colorScheme.tertiary else accentColor

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (hasMismatch) {
            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = if (hasMismatch) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f))
        } else null,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("inst_format_compare_card"),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = if (hasMismatch) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = mismatchColor,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.inst_format_compare_title),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = mismatchColor,
                )
            }
            Text(
                text = stringResource(R.string.inst_format_row_main, mainFormatLabel),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.inst_format_row_inst, instFormatLabel),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (hasMismatch) {
                val sep = stringResource(R.string.vm_list_separator)
                val labels = mismatches.map { kind ->
                    when (kind) {
                        FormatMismatchKind.SAMPLE_RATE -> stringResource(R.string.inst_format_mismatch_sample_rate)
                        FormatMismatchKind.BIT_DEPTH -> stringResource(R.string.inst_format_mismatch_bit_depth)
                        FormatMismatchKind.CHANNEL_COUNT -> stringResource(R.string.inst_format_mismatch_channels)
                    }
                }.joinToString(sep)
                Text(
                    text = stringResource(R.string.inst_format_mismatch_notice, labels),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            } else if (hasBothFormats) {
                Text(
                    text = stringResource(R.string.inst_format_matched),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (bitPerfectBypassed) {
                Text(
                    text = stringResource(R.string.inst_usb_bit_perfect_paused),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
        }
    }

    // Delay / offset slider (±15,000 ms) + waveform Auto-Align
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.inst_offset_label),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = InstrumentalSyncMath.formatOffsetLabel(offsetMs),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = accentColor,
                modifier = Modifier.testTag("inst_offset_value_text"),
            )
        }
        if (canAutoAlign) {
            OutlinedButton(
                onClick = onAutoAlign,
                enabled = !isAutoAligning,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("inst_auto_align_button"),
            ) {
                if (isAutoAligning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = accentColor,
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(text = stringResource(R.string.inst_auto_align_running))
                } else {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(text = stringResource(R.string.inst_auto_align_button))
                }
            }
            if (!autoAlignMessage.isNullOrBlank()) {
                Text(
                    text = autoAlignMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (autoAlignIsError) MaterialTheme.colorScheme.tertiary else accentColor,
                    modifier = Modifier.testTag("inst_auto_align_result_text"),
                )
            }
        }
        Text(
            text = stringResource(R.string.inst_offset_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
            value = offsetMs.toFloat(),
            onValueChange = { value ->
                onSliderChange((value / 10f).roundToLong() * 10L)
            },
            onValueChangeFinished = onSliderCommit,
            valueRange = InstrumentalSyncMath.MIN_OFFSET_MS.toFloat()..InstrumentalSyncMath.MAX_OFFSET_MS.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("inst_offset_slider"),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(-500L, -50L, -10L).forEach { delta ->
                OffsetStepChip(
                    label = "${delta}ms",
                    onClick = { onStepOffset(delta) },
                    testTag = "inst_step_${delta}",
                )
            }
            OffsetStepChip(
                label = stringResource(R.string.inst_action_reset_zero),
                onClick = onResetOffset,
                highlighted = offsetMs == 0L,
                accentColor = accentColor,
                testTag = "inst_step_reset",
            )
            listOf(10L, 50L, 500L).forEach { delta ->
                OffsetStepChip(
                    label = "+${delta}ms",
                    onClick = { onStepOffset(delta) },
                    testTag = "inst_step_+$delta",
                )
            }
        }
    }
}

@Composable
private fun OffsetStepChip(
    label: String,
    onClick: () -> Unit,
    testTag: String,
    highlighted: Boolean = false,
    accentColor: Color = MaterialTheme.colorScheme.primary,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (highlighted) accentColor.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (highlighted) accentColor.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        ),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (highlighted) accentColor else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun PickerContent(
    mainFormat: StreamAudioFormat,
    candidates: List<InstrumentalCandidateMatcher.Candidate>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    filteredLibrary: List<TrackItem>,
    accentColor: Color,
    onPickExternalFile: () -> Unit,
    onSelectTrack: (TrackItem) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = stringResource(R.string.inst_picker_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.inst_multi_link_note),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
        )
    }

    OutlinedButton(
        onClick = onPickExternalFile,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("inst_pick_external_file_button"),
    ) {
        Icon(
            imageVector = Icons.Rounded.FolderOpen,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.size(8.dp))
        Text(text = stringResource(R.string.inst_pick_file_button))
    }

    // Auto-detected candidates (read-only suggestions)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(R.string.inst_candidates_section),
                style = MaterialTheme.typography.labelLarge,
                color = accentColor,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (candidates.isEmpty()) {
            Text(
                text = stringResource(R.string.inst_candidates_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            candidates.forEach { candidate ->
                val badgeLabel = when (candidate.reason) {
                    InstrumentalCandidateMatcher.MatchReason.SAME_FOLDER_TAGGED ->
                        "${stringResource(R.string.inst_reason_folder)} · ${stringResource(R.string.inst_reason_marker)}"
                    InstrumentalCandidateMatcher.MatchReason.SAME_TITLE_TAGGED ->
                        "${stringResource(R.string.inst_reason_title)} · ${stringResource(R.string.inst_reason_marker)}"
                    InstrumentalCandidateMatcher.MatchReason.SAME_FOLDER_SIMILAR ->
                        "${stringResource(R.string.inst_reason_folder)} · ${stringResource(R.string.inst_reason_duration)}"
                    InstrumentalCandidateMatcher.MatchReason.SAME_ALBUM_OR_ARTIST_TAGGED ->
                        stringResource(R.string.inst_reason_marker)
                }
                SelectableTrackRow(
                    track = candidate.track,
                    mainFormat = mainFormat,
                    reasonBadge = badgeLabel,
                    accentColor = accentColor,
                    onClick = { onSelectTrack(candidate.track) },
                    testTag = "inst_candidate_${candidate.track.id}",
                )
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

    // Manual library search
    OutlinedTextField(
        value = searchQuery,
        onValueChange = onSearchQueryChange,
        singleLine = true,
        label = { Text(stringResource(R.string.inst_search_label)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
            )
        },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("inst_search_input"),
    )

    if (filteredLibrary.isEmpty()) {
        Text(
            text = stringResource(R.string.inst_search_empty),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            filteredLibrary.forEach { item ->
                SelectableTrackRow(
                    track = item,
                    mainFormat = mainFormat,
                    reasonBadge = null,
                    accentColor = accentColor,
                    onClick = { onSelectTrack(item) },
                    testTag = "inst_library_item_${item.id}",
                )
            }
        }
    }
}

@Composable
private fun SelectableTrackRow(
    track: TrackItem,
    mainFormat: StreamAudioFormat,
    reasonBadge: String?,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String,
) {
    val itemFormat = remember(track.sampleRateHz, track.bitDepth) {
        StreamAudioFormat(
            sampleRateHz = track.sampleRateHz,
            channelCount = 0,
            bitDepthOrEncoding = track.bitDepth,
        )
    }
    val itemFormatLabel = remember(itemFormat) { formatSummary(itemFormat) }
    val hasDiff = remember(mainFormat, itemFormat) {
        InstrumentalSyncMath.detectFormatMismatches(mainFormat, itemFormat).isNotEmpty()
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .border(
                width = 1.dp,
                color = if (reasonBadge != null) accentColor.copy(alpha = 0.28f) else Color.Transparent,
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = if (reasonBadge != null) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val subtitle = buildList {
                        track.artist.takeIf { it.isNotBlank() }?.let(::add)
                        itemFormatLabel?.let(::add)
                    }.joinToString(" · ")
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (hasDiff) {
                        Text(
                            text = stringResource(R.string.inst_format_diff_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
                if (reasonBadge != null) {
                    Text(
                        text = reasonBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor,
                    )
                }
            }
        }
    }
}

private fun pcmEncodingToBits(encoding: Int): Int {
    return when (encoding) {
        C.ENCODING_PCM_FLOAT -> 32
        C.ENCODING_PCM_32BIT -> 32
        C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 24
        C.ENCODING_PCM_16BIT -> 16
        C.ENCODING_PCM_8BIT -> 8
        else -> 0
    }
}

private fun formatSummary(format: StreamAudioFormat): String? {
    val parts = buildList {
        AudioOutputFormatter.formatSampleRate(format.sampleRateHz)?.let(::add)
        if (format.bitDepthOrEncoding > 0) add("${format.bitDepthOrEncoding}-bit")
        AudioOutputFormatter.formatChannels(format.channelCount)?.let(::add)
    }
    return if (parts.isEmpty()) null else parts.joinToString(" / ")
}
