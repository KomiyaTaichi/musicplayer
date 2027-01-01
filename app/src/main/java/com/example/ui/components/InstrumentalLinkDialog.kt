package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.net.Uri
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import androidx.media3.common.C
import com.example.R
import com.example.model.AudioOutputFormatter
import com.example.model.AudioOutputTelemetry
import com.example.model.AudioQualityClassifier
import com.example.model.AudioQualityInfo
import com.example.model.TrackItem
import com.example.parser.AudioQualityInspector
import com.example.parser.TtmlTimeParser
import com.example.playback.AndroidAudioAutoAligner
import com.example.playback.FormatMismatchKind
import com.example.playback.InstrumentalAuditionMode
import com.example.playback.InstrumentalSyncMath
import com.example.playback.StreamAudioFormat
import com.example.util.InstrumentalCandidateMatcher
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Composable
fun InstrumentalLinkDialog(
    track: TrackItem,
    libraryTracks: List<TrackItem>,
    auditionMode: InstrumentalAuditionMode,
    audioOutputTelemetry: AudioOutputTelemetry,
    accentColor: Color,
    isCurrentTrack: Boolean = true,
    onSetAuditionMode: (InstrumentalAuditionMode) -> Unit,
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
    var sliderOffsetMs by remember(track.id) {
        mutableLongStateOf(InstrumentalSyncMath.clampOffsetMs(track.instrumentalOffsetMs))
    }
    var pendingCommittedOffsetMs by remember(track.id) { mutableStateOf<Long?>(null) }
    var isDraggingSlider by remember(track.id) { mutableStateOf(false) }
    var isAutoAligning by remember(track.id) { mutableStateOf(false) }
    var autoAlignMessage by remember(track.id, track.instrumentalUri) { mutableStateOf<String?>(null) }
    var autoAlignIsError by remember(track.id, track.instrumentalUri) { mutableStateOf(false) }

    LaunchedEffect(track.id, track.instrumentalOffsetMs) {
        val incoming = InstrumentalSyncMath.clampOffsetMs(track.instrumentalOffsetMs)
        val pending = pendingCommittedOffsetMs
        if (pending != null) {
            if (incoming == pending) {
                pendingCommittedOffsetMs = null
            }
        } else if (!isDraggingSlider) {
            sliderOffsetMs = incoming
        }
    }

    LaunchedEffect(track.id, pendingCommittedOffsetMs) {
        if (pendingCommittedOffsetMs != null) {
            kotlinx.coroutines.delay(1_000L)
            pendingCommittedOffsetMs = null
        }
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

    var mainDetails by remember(track.id, track.audioUri) {
        val info = AudioQualityInspector.getCached(track)
        mutableStateOf(
            AudioQualityInspector.AudioQualityDetails(
                info = info,
                containerOrFormat = track.audioFormat.takeIf { it.isNotBlank() } ?: info?.codecLabel,
                sampleRateHz = track.sampleRateHz.takeIf { it > 0 } ?: info?.sampleRateHz,
                bitrateKbps = track.bitrateKbps.takeIf { it > 0 } ?: info?.bitrateKbps,
                bitDepth = track.bitDepth.takeIf { it > 0 } ?: info?.bitDepth,
                channels = info?.channels,
                durationMs = track.durationMs,
                fileSizeBytes = track.fileSizeBytes,
            )
        )
    }

    LaunchedEffect(track.id, track.audioUri) {
        val inspected = withContext(Dispatchers.IO) {
            AudioQualityInspector.inspectDetailed(context, track, mainDetails.info)
        }
        mainDetails = inspected
    }

    val linkedUri = track.instrumentalUri?.takeIf { it.isNotBlank() }
    var instDetails by remember(linkedUri, linkedLibraryTrack?.id) {
        val lib = linkedLibraryTrack
        val info = lib?.let { AudioQualityInspector.getCached(it) }
        mutableStateOf<AudioQualityInspector.AudioQualityDetails?>(
            if (lib != null) {
                AudioQualityInspector.AudioQualityDetails(
                    info = info,
                    containerOrFormat = lib.audioFormat.takeIf { it.isNotBlank() } ?: info?.codecLabel,
                    sampleRateHz = lib.sampleRateHz.takeIf { it > 0 } ?: info?.sampleRateHz,
                    bitrateKbps = lib.bitrateKbps.takeIf { it > 0 } ?: info?.bitrateKbps,
                    bitDepth = lib.bitDepth.takeIf { it > 0 } ?: info?.bitDepth,
                    channels = info?.channels,
                    durationMs = lib.durationMs,
                    fileSizeBytes = lib.fileSizeBytes,
                )
            } else {
                null
            }
        )
    }
    var isInspectingLinked by remember(linkedUri, linkedLibraryTrack?.id) {
        mutableStateOf(linkedUri != null && linkedLibraryTrack == null)
    }

    LaunchedEffect(linkedUri, linkedLibraryTrack?.id, track.instrumentalTitle) {
        val uriStr = linkedUri ?: run {
            instDetails = null
            isInspectingLinked = false
            return@LaunchedEffect
        }
        val lib = linkedLibraryTrack
        isInspectingLinked = true
        val inspected = withContext(Dispatchers.IO) {
            if (lib != null) {
                AudioQualityInspector.inspectDetailed(context, lib, instDetails?.info)
            } else {
                AudioQualityInspector.inspectUriDetailed(
                    context = context,
                    uri = Uri.parse(uriStr),
                    displayNameHint = track.instrumentalTitle?.takeIf { it.isNotBlank() },
                )
            }
        }
        instDetails = inspected
        isInspectingLinked = false
    }

    val mainFormat = remember(track, mainDetails, audioOutputTelemetry, isCurrentTrack) {
        StreamAudioFormat(
            sampleRateHz = (if (isCurrentTrack) audioOutputTelemetry.inputSampleRateHz else 0)
                .takeIf { it > 0 }
                ?: mainDetails.sampleRateHz?.takeIf { it > 0 }
                ?: track.sampleRateHz,
            channelCount = (if (isCurrentTrack) audioOutputTelemetry.inputChannelCount else 0)
                .takeIf { it > 0 }
                ?: mainDetails.channels
                ?: 0,
            bitDepthOrEncoding = when {
                isCurrentTrack && audioOutputTelemetry.inputPcmEncoding != C.ENCODING_INVALID ->
                    pcmEncodingToBits(audioOutputTelemetry.inputPcmEncoding)
                (mainDetails.bitDepth ?: 0) > 0 -> mainDetails.bitDepth ?: 0
                track.bitDepth > 0 -> track.bitDepth
                else -> 0
            },
        )
    }

    val instFormat = remember(linkedLibraryTrack, instDetails, audioOutputTelemetry, isCurrentTrack) {
        val telemetryActive = isCurrentTrack && audioOutputTelemetry.instrumentalActive
        StreamAudioFormat(
            sampleRateHz = when {
                telemetryActive && audioOutputTelemetry.instrumentalInputSampleRateHz > 0 ->
                    audioOutputTelemetry.instrumentalInputSampleRateHz
                (instDetails?.sampleRateHz ?: 0) > 0 -> instDetails?.sampleRateHz ?: 0
                else -> linkedLibraryTrack?.sampleRateHz ?: 0
            },
            channelCount = when {
                telemetryActive && audioOutputTelemetry.instrumentalInputChannelCount > 0 ->
                    audioOutputTelemetry.instrumentalInputChannelCount
                else -> instDetails?.channels ?: 0
            },
            bitDepthOrEncoding = when {
                telemetryActive && audioOutputTelemetry.instrumentalInputPcmEncoding != C.ENCODING_INVALID ->
                    pcmEncodingToBits(audioOutputTelemetry.instrumentalInputPcmEncoding)
                (instDetails?.bitDepth ?: 0) > 0 -> instDetails?.bitDepth ?: 0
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
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            val isLandscape = maxWidth >= 580.dp && (!constraints.hasBoundedHeight || maxWidth > maxHeight)
            val dialogMaxHeight = if (isLandscape && constraints.hasBoundedHeight) {
                (maxHeight - 24.dp).coerceAtLeast(300.dp)
            } else {
                680.dp
            }
            Surface(
                modifier = Modifier
                    .padding(horizontal = if (isLandscape) 16.dp else 20.dp, vertical = if (isLandscape) 12.dp else 24.dp)
                    .fillMaxWidth()
                    .widthIn(max = if (isLandscape) 760.dp else 520.dp)
                    .heightIn(max = dialogMaxHeight)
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
                                ?: instDetails?.fileName?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.inst_unknown_title),
                            linkedTrack = linkedLibraryTrack,
                            mainDetails = mainDetails,
                            instDetails = instDetails,
                            isInspectingLinked = isInspectingLinked,
                            isCurrentTrack = isCurrentTrack,
                            auditionMode = auditionMode,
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
                            isLandscape = isLandscape,
                            onSetAuditionMode = onSetAuditionMode,
                            onAutoAlign = {
                                val mainUri = track.audioUri ?: return@LinkedInstrumentalContent
                                val instUri = track.instrumentalUri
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
                                        pendingCommittedOffsetMs = result.offsetMs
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
                                isDraggingSlider = true
                                sliderOffsetMs = newOffset
                            },
                            onSliderCommit = {
                                val committed = InstrumentalSyncMath.clampOffsetMs(sliderOffsetMs)
                                isDraggingSlider = false
                                sliderOffsetMs = committed
                                pendingCommittedOffsetMs = committed
                                onCommitOffset(committed)
                            },
                            onStepOffset = { delta ->
                                val base = pendingCommittedOffsetMs ?: sliderOffsetMs
                                val next = InstrumentalSyncMath.clampOffsetMs(base + delta)
                                sliderOffsetMs = next
                                pendingCommittedOffsetMs = next
                                onCommitOffset(next)
                            },
                            onResetOffset = {
                                sliderOffsetMs = 0L
                                pendingCommittedOffsetMs = 0L
                                onCommitOffset(0L)
                            },
                            onManualOffsetCommit = { manualOffset ->
                                val clamped = InstrumentalSyncMath.clampOffsetMs(manualOffset)
                                sliderOffsetMs = clamped
                                pendingCommittedOffsetMs = clamped
                                onCommitOffset(clamped)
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinkedInstrumentalContent(
    linkedTitle: String,
    linkedTrack: TrackItem?,
    mainDetails: AudioQualityInspector.AudioQualityDetails,
    instDetails: AudioQualityInspector.AudioQualityDetails?,
    isInspectingLinked: Boolean,
    isCurrentTrack: Boolean,
    auditionMode: InstrumentalAuditionMode,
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
    isLandscape: Boolean,
    onSetAuditionMode: (InstrumentalAuditionMode) -> Unit,
    onAutoAlign: () -> Unit,
    onSliderChange: (Long) -> Unit,
    onSliderCommit: () -> Unit,
    onStepOffset: (Long) -> Unit,
    onResetOffset: () -> Unit,
    onManualOffsetCommit: (Long) -> Unit,
) {
    var showManualOffsetDialog by remember { mutableStateOf(false) }
    val linkedQuality = instDetails?.info ?: linkedTrack?.let { AudioQualityClassifier.fromTrack(it) }
    val linkedMetaSummary = remember(linkedTrack, instDetails) {
        buildTrackPrimaryMeta(
            artist = linkedTrack?.artist,
            album = linkedTrack?.album,
            fileName = if (linkedTrack == null) instDetails?.fileName else null,
            title = linkedTitle,
            durationMs = instDetails?.durationMs?.takeIf { it > 0L } ?: linkedTrack?.durationMs ?: 0L,
            fileSizeBytes = instDetails?.fileSizeBytes?.takeIf { it > 0L } ?: linkedTrack?.fileSizeBytes ?: 0L,
        )
    }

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
            TrackCoverThumbnail(
                coverUri = linkedTrack?.coverUri,
                contentDescription = stringResource(R.string.common_cover_of, linkedTitle),
                fallbackIcon = Icons.Rounded.GraphicEq,
                fallbackTint = accentColor,
                containerColor = accentColor.copy(alpha = 0.16f),
                size = 44.dp,
                cornerRadius = 12.dp,
                fallbackIconSize = 22.dp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.inst_linked_current_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (linkedQuality != null) {
                        AudioQualityBadge(
                            quality = linkedQuality,
                            compact = true,
                            onClick = null,
                        )
                    }
                }
                Text(
                    text = linkedTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!linkedMetaSummary.isNullOrBlank()) {
                    Text(
                        text = linkedMetaSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val linkedSpecLine = formatDetailedSummary(
                    details = instDetails,
                    streamFormat = instFormat,
                )
                if (!linkedSpecLine.isNullOrBlank()) {
                    Text(
                        text = linkedSpecLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.9f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else if (isInspectingLinked) {
                    Text(
                        text = stringResource(R.string.inst_format_unknown),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    )
                }
            }
        }
    }

    // Audition switcher: Original / Both / Instrumental (shown when editing active playback track)
    if (isCurrentTrack) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AuditionSegmentButton(
                    label = stringResource(R.string.inst_label_original),
                    selected = auditionMode == InstrumentalAuditionMode.ORIGINAL,
                    accentColor = accentColor,
                    onClick = { onSetAuditionMode(InstrumentalAuditionMode.ORIGINAL) },
                    testTag = "inst_dialog_mode_original",
                    modifier = Modifier.weight(1f),
                )
                AuditionSegmentButton(
                    label = stringResource(R.string.inst_label_both),
                    selected = auditionMode == InstrumentalAuditionMode.BOTH,
                    accentColor = accentColor,
                    onClick = { onSetAuditionMode(InstrumentalAuditionMode.BOTH) },
                    testTag = "inst_dialog_mode_both",
                    modifier = Modifier.weight(1.2f),
                )
                AuditionSegmentButton(
                    label = stringResource(R.string.inst_label_instrumental),
                    selected = auditionMode == InstrumentalAuditionMode.INSTRUMENTAL,
                    accentColor = accentColor,
                    onClick = { onSetAuditionMode(InstrumentalAuditionMode.INSTRUMENTAL) },
                    testTag = "inst_dialog_mode_instrumental",
                    modifier = Modifier.weight(1f),
                )
            }
            if (auditionMode == InstrumentalAuditionMode.BOTH) {
                Text(
                    text = stringResource(R.string.inst_both_mode_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                    modifier = Modifier.testTag("inst_both_mode_hint"),
                )
            }
        }
    }

    // Format comparison card (codec/format, sample rate, bit depth, bitrate, channels)
    val mainFormatSummary = formatDetailedSummary(mainDetails, mainFormat)
    val instFormatSummary = formatDetailedSummary(instDetails, instFormat)
    val mainFormatLabel = mainFormatSummary ?: stringResource(R.string.inst_format_unknown)
    val instFormatLabel = instFormatSummary ?: stringResource(R.string.inst_format_unknown)
    val hasBothFormats = mainFormatSummary != null && instFormatSummary != null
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
            val manualEditCd = stringResource(R.string.inst_offset_manual_cd)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = accentColor.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) { showManualOffsetDialog = true }
                    .semantics { contentDescription = manualEditCd }
                    .testTag("inst_offset_manual_edit_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = InstrumentalSyncMath.formatOffsetLabel(offsetMs),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor,
                        modifier = Modifier.testTag("inst_offset_value_text"),
                    )
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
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
        if (isLandscape) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(-500L, -250L, -100L, -50L, -25L, -10L, -5L, -1L).forEach { delta ->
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
                listOf(1L, 5L, 10L, 25L, 50L, 100L, 250L, 500L).forEach { delta ->
                    OffsetStepChip(
                        label = "+${delta}ms",
                        onClick = { onStepOffset(delta) },
                        testTag = "inst_step_+$delta",
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(-100L, -50L, -10L).forEach { delta ->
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
                listOf(10L, 50L, 100L).forEach { delta ->
                    OffsetStepChip(
                        label = "+${delta}ms",
                        onClick = { onStepOffset(delta) },
                        testTag = "inst_step_+$delta",
                    )
                }
            }
        }
    }

    if (showManualOffsetDialog) {
        OffsetManualInputDialog(
            initialOffsetMs = offsetMs,
            accentColor = accentColor,
            onDismiss = { showManualOffsetDialog = false },
            onConfirm = { newOffset ->
                showManualOffsetDialog = false
                onManualOffsetCommit(newOffset)
            },
        )
    }
}

@Composable
private fun AuditionSegmentButton(
    label: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) accentColor else Color.Transparent)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 6.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun OffsetManualInputDialog(
    initialOffsetMs: Long,
    accentColor: Color,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
) {
    var inputText by remember { mutableStateOf(initialOffsetMs.toString()) }
    val trimmed = inputText.trim()
    val parsedValue = trimmed.toLongOrNull()
    val isInRange = parsedValue != null &&
        parsedValue in InstrumentalSyncMath.MIN_OFFSET_MS..InstrumentalSyncMath.MAX_OFFSET_MS
    val showError = trimmed.isNotEmpty() && !isInRange

    val trySubmit = {
        if (parsedValue != null && isInRange) {
            onConfirm(parsedValue)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.inst_offset_manual_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val isNegative = inputText.trimStart().startsWith("-")
                    val toggleSignCd = stringResource(R.string.inst_offset_manual_toggle_sign_cd)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isNegative) accentColor.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isNegative) accentColor.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(width = 48.dp, height = 56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button) {
                                val t = inputText.trim()
                                inputText = when {
                                    t.startsWith("-") -> t.removePrefix("-")
                                    t.startsWith("+") -> "-${t.removePrefix("+")}"
                                    else -> "-$t"
                                }
                            }
                            .semantics { contentDescription = toggleSignCd }
                            .testTag("inst_offset_sign_toggle"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "±",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isNegative) accentColor else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { raw ->
                            val filtered = buildString {
                                raw.forEachIndexed { idx, ch ->
                                    if (ch.isDigit() || (idx == 0 && (ch == '-' || ch == '+'))) {
                                        append(ch)
                                    }
                                }
                            }
                            inputText = filtered.take(7)
                        },
                        label = { Text(stringResource(R.string.inst_offset_manual_label)) },
                        suffix = { Text("ms") },
                        singleLine = true,
                        isError = showError,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { trySubmit() }),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("inst_offset_manual_input"),
                    )
                }
                Text(
                    text = if (showError) {
                        stringResource(R.string.inst_offset_manual_error)
                    } else {
                        stringResource(R.string.inst_offset_manual_range_hint)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (showError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("inst_offset_manual_cancel"),
            ) {
                Text(stringResource(R.string.inst_offset_manual_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = { trySubmit() },
                enabled = isInRange,
                modifier = Modifier.testTag("inst_offset_manual_confirm"),
            ) {
                Text(stringResource(R.string.inst_offset_manual_apply))
            }
        },
    )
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
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (highlighted) accentColor else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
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
                val markerLabel = stringResource(
                    if (candidate.isCandidateInstrumental) {
                        R.string.inst_reason_marker
                    } else {
                        R.string.inst_reason_original_marker
                    }
                )
                val badgeLabel = when (candidate.reason) {
                    InstrumentalCandidateMatcher.MatchReason.SAME_FOLDER_TAGGED ->
                        "${stringResource(R.string.inst_reason_folder)} · $markerLabel"
                    InstrumentalCandidateMatcher.MatchReason.SAME_TITLE_TAGGED ->
                        "${stringResource(R.string.inst_reason_title)} · $markerLabel"
                    InstrumentalCandidateMatcher.MatchReason.SAME_FOLDER_SIMILAR ->
                        "${stringResource(R.string.inst_reason_folder)} · ${stringResource(R.string.inst_reason_duration)}"
                    InstrumentalCandidateMatcher.MatchReason.SAME_ALBUM_OR_ARTIST_TAGGED ->
                        markerLabel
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectableTrackRow(
    track: TrackItem,
    mainFormat: StreamAudioFormat,
    reasonBadge: String?,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String,
) {
    val itemQuality = rememberAudioQuality(track)
    val itemFormat = remember(track.sampleRateHz, track.bitDepth, itemQuality) {
        StreamAudioFormat(
            sampleRateHz = track.sampleRateHz.takeIf { it > 0 } ?: itemQuality?.sampleRateHz ?: 0,
            channelCount = itemQuality?.channels ?: 0,
            bitDepthOrEncoding = track.bitDepth.takeIf { it > 0 } ?: itemQuality?.bitDepth ?: 0,
        )
    }
    val itemFormatLabel = remember(track.audioFormat, track.bitrateKbps, itemFormat, itemQuality) {
        formatTrackSummary(track, itemQuality) ?: formatSummary(itemFormat)
    }
    val primaryMeta = remember(track.artist, track.durationMs, track.fileSizeBytes) {
        buildTrackPrimaryMeta(
            artist = track.artist,
            album = null,
            fileName = null,
            title = track.title,
            durationMs = track.durationMs,
            fileSizeBytes = track.fileSizeBytes,
        )
    }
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
            TrackCoverThumbnail(
                coverUri = track.coverUri,
                contentDescription = stringResource(R.string.common_cover_of, track.title),
                fallbackIcon = Icons.Rounded.MusicNote,
                fallbackTint = if (reasonBadge != null) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                containerColor = if (reasonBadge != null) {
                    accentColor.copy(alpha = 0.14f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                size = 42.dp,
                cornerRadius = 10.dp,
                fallbackIconSize = 20.dp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!primaryMeta.isNullOrBlank()) {
                    Text(
                        text = primaryMeta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (itemQuality != null || itemFormatLabel != null || hasDiff) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (itemQuality != null) {
                            AudioQualityBadge(
                                quality = itemQuality,
                                compact = true,
                                onClick = null,
                            )
                        } else if (itemFormatLabel != null) {
                            Text(
                                text = itemFormatLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (itemQuality != null && itemFormatLabel != null) {
                            Text(
                                text = itemFormatLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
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

@Composable
private fun TrackCoverThumbnail(
    coverUri: String?,
    contentDescription: String,
    fallbackIcon: ImageVector,
    fallbackTint: Color,
    containerColor: Color,
    size: Dp,
    cornerRadius: Dp,
    fallbackIconSize: Dp,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val refreshVersion = LocalCoverRefreshVersion.current
    val decodeSizePx = remember(density, size) {
        with(density) { size.roundToPx() }.coerceIn(64, 256)
    }
    val normalizedUri = coverUri?.takeIf { it.isNotBlank() }
    var loadFailed by remember(normalizedUri, refreshVersion) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        if (normalizedUri != null && !loadFailed) {
            val imageRequest = remember(context, normalizedUri, decodeSizePx, refreshVersion) {
                val isLocalFile = normalizedUri.startsWith("file://", ignoreCase = true) ||
                    normalizedUri.startsWith("/")
                val cacheKey = "${normalizedUri}|v=$refreshVersion|s=$decodeSizePx"
                ImageRequest.Builder(context)
                    .data(normalizedUri)
                    .memoryCacheKey(cacheKey)
                    .diskCacheKey(cacheKey)
                    .apply {
                        if (isLocalFile) {
                            diskCachePolicy(CachePolicy.DISABLED)
                        }
                    }
                    .crossfade(true)
                    .size(decodeSizePx, decodeSizePx)
                    .scale(Scale.FILL)
                    .precision(Precision.INEXACT)
                    .build()
            }
            AsyncImage(
                model = imageRequest,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                onError = { loadFailed = true },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = null,
                tint = fallbackTint,
                modifier = Modifier.size(fallbackIconSize),
            )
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

private fun formatDetailedSummary(
    details: AudioQualityInspector.AudioQualityDetails?,
    streamFormat: StreamAudioFormat,
): String? {
    val codec = details?.info?.codecLabel
        ?: details?.containerOrFormat?.takeIf { it.isNotBlank() }?.uppercase(Locale.US)
    val bitrate = details?.bitrateKbps?.takeIf { it > 0 }
        ?: details?.info?.bitrateKbps?.takeIf { it > 0 }
    val sampleRateHz = streamFormat.sampleRateHz.takeIf { it > 0 }
        ?: details?.sampleRateHz?.takeIf { it > 0 }
        ?: details?.info?.sampleRateHz?.takeIf { it > 0 }
        ?: 0
    val bitDepth = streamFormat.bitDepthOrEncoding.takeIf { it > 0 }
        ?: details?.bitDepth?.takeIf { it > 0 }
        ?: details?.info?.bitDepth?.takeIf { it > 0 }
        ?: 0
    val channels = streamFormat.channelCount.takeIf { it > 0 }
        ?: details?.channels?.takeIf { it > 0 }
        ?: details?.info?.channels?.takeIf { it > 0 }
        ?: 0

    val specs = buildList {
        AudioOutputFormatter.formatSampleRate(sampleRateHz)?.let(::add)
        if (bitDepth > 0) add("${bitDepth}-bit")
        if (bitrate != null) add(String.format(Locale.US, "%,d kbps", bitrate))
        AudioOutputFormatter.formatChannels(channels)?.let(::add)
    }
    return when {
        codec != null && specs.isNotEmpty() -> "$codec · ${specs.joinToString(" / ")}"
        codec != null -> codec
        specs.isNotEmpty() -> specs.joinToString(" / ")
        else -> null
    }
}

private fun formatTrackSummary(
    track: TrackItem,
    quality: AudioQualityInfo?,
): String? {
    val bitrate = track.bitrateKbps.takeIf { it > 0 } ?: quality?.bitrateKbps?.takeIf { it > 0 }
    val sampleRate = track.sampleRateHz.takeIf { it > 0 } ?: quality?.sampleRateHz?.takeIf { it > 0 }
    val bitDepth = track.bitDepth.takeIf { it > 0 } ?: quality?.bitDepth?.takeIf { it > 0 }
    val parts = buildList {
        if (sampleRate != null) {
            AudioOutputFormatter.formatSampleRate(sampleRate)?.let(::add)
        }
        if (bitDepth != null) add("${bitDepth}-bit")
        if (bitrate != null) add(String.format(Locale.US, "%,d kbps", bitrate))
    }
    return if (parts.isEmpty()) {
        if (quality == null) track.audioFormat.takeIf { it.isNotBlank() }?.uppercase(Locale.US) else null
    } else {
        parts.joinToString(" / ")
    }
}

private fun buildTrackPrimaryMeta(
    artist: String?,
    album: String?,
    fileName: String?,
    title: String,
    durationMs: Long,
    fileSizeBytes: Long,
): String? {
    val parts = buildList {
        artist?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
        album?.trim()?.takeIf { it.isNotEmpty() && !it.equals(artist?.trim(), ignoreCase = true) }?.let(::add)
        fileName?.trim()?.takeIf { it.isNotEmpty() && !it.equals(title.trim(), ignoreCase = true) }?.let(::add)
        if (durationMs > 0L) add(TtmlTimeParser.formatTimestamp(durationMs))
        formatShortFileSize(fileSizeBytes)?.let(::add)
    }
    return if (parts.isEmpty()) null else parts.joinToString(" · ")
}

private fun formatShortFileSize(bytes: Long): String? {
    if (bytes <= 0L) return null
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}
