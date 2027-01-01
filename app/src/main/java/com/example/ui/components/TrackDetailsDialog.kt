package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.AudioQualityInfo
import com.example.model.LibraryCatalog
import com.example.model.ReplayGainCalculator
import com.example.model.ReplayGainInfo
import com.example.model.TrackItem
import com.example.parser.AudioQualityInspector
import com.example.parser.EmbeddedLyricEntry
import com.example.parser.EmbeddedMediaMetadataExtractor
import com.example.parser.LyricFormatParser
import com.example.parser.TtmlTimeParser
import com.example.ui.theme.LocalAppFontFamily
import com.example.util.TrackActionHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun TrackDetailsDialog(
    track: TrackItem,
    onDismiss: () -> Unit,
    onCopied: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val audioQuality = rememberAudioQuality(track)
    val fileName = remember(track) { TrackActionHelper.resolveDisplayFileName(track) }
    val splitArtists = remember(track.artist, track.title) {
        LibraryCatalog.splitArtists(track.artist, track.title)
    }
    val lyricLabel = remember(track.ttmlXml, track.lyricsSource, context) {
        LyricFormatParser.detectLibraryBadgeLabel(context, track.ttmlXml, track.lyricsSource)
    }

    var qualityDetails by remember(track.id, track.audioUri) {
        mutableStateOf(
            AudioQualityInspector.AudioQualityDetails(
                info = audioQuality,
                containerOrFormat = track.audioFormat.ifBlank { audioQuality?.codecLabel },
                sampleRateHz = track.sampleRateHz.takeIf { it > 0 } ?: audioQuality?.sampleRateHz,
                bitrateKbps = track.bitrateKbps.takeIf { it > 0 } ?: audioQuality?.bitrateKbps,
                bitDepth = track.bitDepth.takeIf { it > 0 } ?: audioQuality?.bitDepth,
                channels = audioQuality?.channels,
                durationMs = track.durationMs,
                fileSizeBytes = track.fileSizeBytes,
            )
        )
    }
    var isLoadingQuality by remember(track.id, track.audioUri) { mutableStateOf(true) }
    var replayGain by remember(track.id, track.audioUri, track.replayGainDb, track.replayGainPeak) {
        mutableStateOf(ReplayGainInfo(track.replayGainDb, track.replayGainPeak))
    }
    var embeddedLyricsList by remember(track.id, track.audioUri) {
        mutableStateOf<List<EmbeddedLyricEntry>>(emptyList())
    }
    var isLoadingEmbeddedLyrics by remember(track.id, track.audioUri) {
        mutableStateOf(!track.audioUri.isNullOrBlank())
    }
    val expandedLyricIndices = remember(track.id, track.audioUri) {
        mutableStateMapOf<Int, Boolean>()
    }

    LaunchedEffect(track.id, track.audioUri) {
        isLoadingQuality = true
        val resolvedDetails = withContext(Dispatchers.IO) {
            AudioQualityInspector.inspectDetailed(context, track, audioQuality)
        }
        qualityDetails = resolvedDetails
        if (track.replayGainDb == null && track.replayGainPeak == null && !track.audioUri.isNullOrBlank()) {
            val extractedGain = withContext(Dispatchers.IO) {
                EmbeddedMediaMetadataExtractor.extractReplayGain(context, Uri.parse(track.audioUri))
            }
            if (extractedGain.gainDb != null || extractedGain.peak != null) {
                replayGain = extractedGain
            }
        }
        isLoadingQuality = false
    }

    LaunchedEffect(track.id, track.audioUri) {
        val uriStr = track.audioUri?.takeIf { it.isNotBlank() }
        if (uriStr == null) {
            embeddedLyricsList = emptyList()
            isLoadingEmbeddedLyrics = false
            return@LaunchedEffect
        }
        isLoadingEmbeddedLyrics = true
        val extracted = withContext(Dispatchers.IO) {
            EmbeddedMediaMetadataExtractor.extractAllEmbeddedLyrics(context, Uri.parse(uriStr))
        }
        embeddedLyricsList = extracted
        isLoadingEmbeddedLyrics = false
    }

    val unknownLabel = stringResource(R.string.common_unknown)
    val embeddedLabel = stringResource(R.string.track_details_embedded_lyrics)
    val embeddedCopiedMsg = stringResource(R.string.track_details_embedded_copied)
    val fileNameLabel = stringResource(R.string.track_details_file_name)
    val fileNameCopiedMsg = stringResource(R.string.track_details_file_name_copied)
    val filePathLabel = stringResource(R.string.track_details_file_path)
    val filePathCopiedMsg = stringResource(R.string.track_details_file_path_copied)
    val sourceUriLabel = stringResource(R.string.track_details_source_uri)
    val sourceUriCopiedMsg = stringResource(R.string.track_details_source_uri_copied)

    val effectiveQuality = qualityDetails.info ?: audioQuality
    val formatLabel = buildString {
        val baseFormat = qualityDetails.containerOrFormat?.takeIf { it.isNotBlank() }
            ?: track.audioFormat.takeIf { it.isNotBlank() }
            ?: effectiveQuality?.codecLabel.orEmpty()
        append(baseFormat.ifBlank { unknownLabel })
        val mime = qualityDetails.mimeType?.takeIf { it.isNotBlank() }
        if (mime != null) {
            append(" ($mime)")
        }
    }
    val sampleRateLabel = qualityDetails.sampleRateHz?.takeIf { it > 0 }?.let { hz ->
        "${AudioQualityInfo.formatSampleRate(hz)} (${String.format(Locale.US, "%,d Hz", hz)})"
    } ?: unknownLabel
    val bitrateLabel = qualityDetails.bitrateKbps?.takeIf { it > 0 }?.let { kbps ->
        String.format(Locale.US, "%,d kbps", kbps)
    } ?: unknownLabel
    val bitDepthLabel = qualityDetails.bitDepth?.takeIf { it > 0 }?.let { "$it bit" } ?: unknownLabel
    val channelLabel = qualityDetails.channels?.takeIf { it > 0 }?.let { ch ->
        AudioQualityInfo(
            codecLabel = effectiveQuality?.codecLabel.orEmpty(),
            tier = effectiveQuality?.tier ?: com.example.model.AudioQualityTier.STANDARD,
            channels = ch,
        ).localizedChannelLabel(context)
    } ?: unknownLabel
    val plainTextLabel = stringResource(R.string.track_details_plain_text)
    val embeddedFormatsSummary = remember(embeddedLyricsList, plainTextLabel, context) {
        embeddedLyricsList
            .map { LyricFormatParser.detectFormatLabel(context, it.content).ifBlank { plainTextLabel } }
            .distinct()
            .joinToString(" / ")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.track_details_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Quality badge summary
                if (effectiveQuality != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                                RoundedCornerShape(12.dp),
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AudioQualityBadge(quality = effectiveQuality, compact = false, track = track)
                        Text(
                            text = stringResource(effectiveQuality.tierDisplayNameRes),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                if (isLoadingQuality) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(999.dp)),
                    )
                }

                DetailSection(stringResource(R.string.track_details_section_basic)) {
                    DetailInfoRow(stringResource(R.string.track_details_song_title), track.title)
                    DetailInfoRow(stringResource(R.string.track_details_artist), LibraryCatalog.normalizeArtistName(track.artist))
                    if (splitArtists.size > 1) {
                        DetailInfoRow(stringResource(R.string.track_details_split_artists), splitArtists.joinToString(" / "))
                    }
                    if (track.albumArtist.isNotBlank()) {
                        DetailInfoRow(stringResource(R.string.track_details_album_artist), track.albumArtist)
                    }
                    DetailInfoRow(stringResource(R.string.track_details_album), LibraryCatalog.normalizeAlbumName(track.album))
                    DetailInfoRow(stringResource(R.string.track_details_duration), TtmlTimeParser.formatTimestamp(track.durationMs))
                    DetailInfoRow(stringResource(R.string.track_details_lyric_format), lyricLabel)
                }

                DetailSection(stringResource(R.string.quality_detail_title)) {
                    if (effectiveQuality != null) {
                        DetailInfoRow(stringResource(R.string.track_details_quality_tier), stringResource(effectiveQuality.tierDisplayNameRes))
                    }
                    DetailInfoRow(stringResource(R.string.quality_format_codec), formatLabel)
                    DetailInfoRow(stringResource(R.string.quality_sample_rate), sampleRateLabel)
                    DetailInfoRow(stringResource(R.string.quality_bitrate), bitrateLabel)
                    DetailInfoRow(stringResource(R.string.quality_bit_depth), bitDepthLabel)
                    DetailInfoRow(stringResource(R.string.quality_channels), channelLabel)
                    DetailInfoRow(
                        stringResource(R.string.quality_replay_gain),
                        ReplayGainCalculator.formatDetailValue(context, replayGain.gainDb, replayGain.peak),
                    )
                    replayGain.peak?.takeIf { it.isFinite() && it > 0f }?.let { peak ->
                        DetailInfoRow(stringResource(R.string.quality_replay_gain_peak), ReplayGainCalculator.formatPeak(peak))
                    }
                }

                DetailSection(embeddedLabel) {
                    when {
                        isLoadingEmbeddedLyrics -> {
                            Text(
                                text = stringResource(R.string.track_details_embedded_loading),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        embeddedLyricsList.isNotEmpty() -> {
                            val isMultiple = embeddedLyricsList.size > 1
                            if (isMultiple) {
                                Text(
                                    text = stringResource(
                                        R.string.track_details_embedded_multi_summary,
                                        embeddedLyricsList.size,
                                        embeddedFormatsSummary,
                                    ),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.testTag("embedded_lyrics_multi_summary"),
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(if (isMultiple) 10.dp else 6.dp)) {
                                embeddedLyricsList.forEachIndexed { index, entry ->
                                    EmbeddedLyricItemBlock(
                                        entry = entry,
                                        index = index,
                                        isMultiple = isMultiple,
                                        isExpanded = expandedLyricIndices[index] == true,
                                        plainTextLabel = plainTextLabel,
                                        onToggleExpand = {
                                            expandedLyricIndices[index] = !(expandedLyricIndices[index] ?: false)
                                        },
                                        onCopy = {
                                            val localizedFmt = LyricFormatParser.detectFormatLabel(context, entry.content)
                                            val clipLabel = if (entry.tagLabel.isNotBlank()) {
                                                "$embeddedLabel ($localizedFmt · ${entry.tagLabel})"
                                            } else {
                                                "$embeddedLabel ($localizedFmt)"
                                            }
                                            copyToClipboard(context, clipLabel, entry.content)
                                            onCopied(embeddedCopiedMsg)
                                        },
                                    )
                                }
                            }
                        }
                        else -> {
                            Text(
                                text = stringResource(R.string.track_details_embedded_none),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (!track.ttmlXml.isNullOrBlank()) {
                                Text(
                                    text = stringResource(R.string.track_details_using_external, lyricLabel),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                )
                            }
                        }
                    }
                }

                DetailSection(stringResource(R.string.track_details_section_file)) {
                    CopyableInfoRow(
                        label = fileNameLabel,
                        value = fileName,
                        onCopy = {
                            copyToClipboard(context, fileNameLabel, fileName)
                            onCopied(fileNameCopiedMsg)
                        },
                    )
                    if (track.filePath.isNotBlank()) {
                        CopyableInfoRow(
                            label = filePathLabel,
                            value = track.filePath,
                            onCopy = {
                                copyToClipboard(context, filePathLabel, track.filePath)
                                onCopied(filePathCopiedMsg)
                            },
                        )
                    }
                    DetailInfoRow(stringResource(R.string.sort_size), formatFileSize(track.fileSizeBytes, unknownLabel))
                    if (!track.audioUri.isNullOrBlank()) {
                        CopyableInfoRow(
                            label = sourceUriLabel,
                            value = track.audioUri,
                            onCopy = {
                                copyToClipboard(context, sourceUriLabel, track.audioUri)
                                onCopied(sourceUriCopiedMsg)
                            },
                        )
                    }
                }

                DetailSection(stringResource(R.string.track_details_section_time)) {
                    DetailInfoRow(stringResource(R.string.track_details_created_at), formatTimestampMs(track.createdAtMs, unknownLabel))
                    DetailInfoRow(stringResource(R.string.sort_modified), formatTimestampMs(track.modifiedAtMs, unknownLabel))
                    DetailInfoRow(stringResource(R.string.sort_imported), formatTimestampMs(track.importedAtMs, unknownLabel))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("track_details_close_button"),
            ) {
                Text(stringResource(R.string.common_close))
            }
        },
        modifier = Modifier.testTag("track_details_dialog"),
    )
}

@Composable
private fun EmbeddedLyricItemBlock(
    entry: EmbeddedLyricEntry,
    index: Int,
    isMultiple: Boolean,
    isExpanded: Boolean,
    plainTextLabel: String,
    onToggleExpand: () -> Unit,
    onCopy: () -> Unit,
) {
    val maxPreviewLines = if (isMultiple) 6 else 10
    val rawLyrics = entry.content
    val lines = remember(rawLyrics) { rawLyrics.lines() }
    val hasOverflow = lines.size > maxPreviewLines
    val previewText = remember(rawLyrics, lines, isExpanded, maxPreviewLines) {
        if (isExpanded || lines.size <= maxPreviewLines) rawLyrics
        else lines.take(maxPreviewLines).joinToString("\n") + "\n…"
    }
    val context = LocalContext.current
    val formatText = remember(rawLyrics, plainTextLabel, context) {
        LyricFormatParser.detectFormatLabel(context, rawLyrics).ifBlank { plainTextLabel }
    }
    val copyTag = if (index == 0) "copy_embedded_lyrics_button" else "copy_embedded_lyrics_button_$index"
    val contentTag = if (index == 0) "embedded_lyrics_content" else "embedded_lyrics_content_$index"
    val toggleTag = if (index == 0) "toggle_embedded_lyrics_expand_button" else "toggle_embedded_lyrics_expand_button_$index"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isMultiple) {
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                            RoundedCornerShape(10.dp),
                        )
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                } else {
                    Modifier
                }
            ),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (isMultiple) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = formatText,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                        if (entry.tagLabel.isNotBlank()) {
                            Text(
                                text = entry.tagLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = LocalAppFontFamily.current ?: FontFamily.Monospace,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Text(
                        text = stringResource(
                            R.string.track_details_embedded_item_meta,
                            lines.size,
                            rawLyrics.length,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    )
                } else {
                    val formatWithTag = if (entry.tagLabel.isNotBlank()) {
                        "$formatText · ${entry.tagLabel}"
                    } else {
                        formatText
                    }
                    Text(
                        text = stringResource(
                            R.string.track_details_embedded_detected,
                            formatWithTag,
                            lines.size,
                            rawLyrics.length,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(
                onClick = onCopy,
                modifier = Modifier.testTag(copyTag),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(R.string.track_details_copy_embedded),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f))
                .padding(10.dp),
        ) {
            Text(
                text = previewText,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = LocalAppFontFamily.current ?: FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag(contentTag),
            )
        }
        if (hasOverflow) {
            TextButton(
                onClick = onToggleExpand,
                modifier = Modifier
                    .align(Alignment.End)
                    .testTag(toggleTag),
            ) {
                Text(
                    if (isExpanded) {
                        stringResource(R.string.track_details_collapse)
                    } else {
                        stringResource(R.string.track_details_expand_all)
                    }
                )
            }
        }
    }
}

@Composable
private fun DetailSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(
                1.dp,
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f),
                RoundedCornerShape(14.dp),
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
        Spacer(modifier = Modifier.height(2.dp))
        content()
    }
}

@Composable
private fun DetailInfoRow(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun CopyableInfoRow(
    label: String,
    value: String,
    onCopy: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        IconButton(onClick = onCopy) {
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = stringResource(R.string.common_copy_label, label),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun formatFileSize(bytes: Long, unknownLabel: String): String {
    if (bytes <= 0L) return unknownLabel
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.2f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.1f KB", kb)
        else -> "$bytes B"
    }
}

private fun formatTimestampMs(ms: Long, unknownLabel: String): String {
    if (ms <= 0L) return unknownLabel
    val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    return formatter.format(Date(ms))
}
