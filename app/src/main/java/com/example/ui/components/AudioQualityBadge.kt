package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.net.Uri
import com.example.R
import com.example.model.AudioQualityInfo
import com.example.model.AudioQualityTier
import com.example.model.ReplayGainCalculator
import com.example.model.ReplayGainInfo
import com.example.model.TrackItem
import com.example.parser.AudioQualityInspector
import com.example.parser.EmbeddedMediaMetadataExtractor
import com.example.parser.TtmlTimeParser
import com.example.ui.theme.LocalIsDarkTheme
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun rememberAudioQuality(track: TrackItem?): AudioQualityInfo? {
    val context = LocalContext.current
    val initial = track?.let { AudioQualityInspector.getCached(it) }
    val state by produceState(
        initialValue = initial,
        key1 = track?.id,
        key2 = track?.audioUri,
        key3 = "${track?.audioFormat}|${track?.bitrateKbps}|${track?.sampleRateHz}|${track?.bitDepth}",
    ) {
        if (track == null) {
            value = null
            return@produceState
        }
        val cached = AudioQualityInspector.getCached(track)
        if (cached != null && AudioQualityInspector.hasCompleteCached(track)) {
            value = cached
            return@produceState
        }
        if (cached != null) {
            value = cached
        }
        val inspected = withContext(Dispatchers.IO) {
            AudioQualityInspector.inspect(context, track)
        }
        value = inspected ?: cached
    }
    return state
}

/**
 * Audiophile-style audio quality badge displaying real tier emblem (HR / SQ / HQ)
 * alongside concrete codec and format details (e.g. FLAC 24/96, FLAC, MP3 320k).
 * Tapping the badge opens a detail dialog showing sample rate, bitrate, channels,
 * bit depth, and container/MIME format.
 */
@Composable
fun AudioQualityBadge(
    quality: AudioQualityInfo,
    compact: Boolean = true,
    modifier: Modifier = Modifier,
    track: TrackItem? = null,
    onClick: (() -> Unit)? = null,
) {
    var showDetailDialog by remember { mutableStateOf(false) }
    val isDark = LocalIsDarkTheme.current
    val accent = when (quality.tier) {
        AudioQualityTier.HIRES -> if (isDark) Color(0xFFF5B942) else Color(0xFFB7791F)
        AudioQualityTier.LOSSLESS -> if (isDark) Color(0xFF2ED8A3) else Color(0xFF0E8763)
        AudioQualityTier.HQ -> MaterialTheme.colorScheme.primary
        AudioQualityTier.STANDARD -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val onTierColor = when (quality.tier) {
        AudioQualityTier.HIRES -> if (isDark) Color(0xFF1F1600) else Color.White
        AudioQualityTier.LOSSLESS -> if (isDark) Color(0xFF042117) else Color.White
        AudioQualityTier.HQ -> MaterialTheme.colorScheme.onPrimary
        AudioQualityTier.STANDARD -> MaterialTheme.colorScheme.surface
    }
    val tierText = quality.tierBadge
    val mainText = if (compact) quality.compactLabel else quality.detailLabel
    val shape = RoundedCornerShape(if (compact) 6.dp else 7.dp)
    val interactive = onClick != null || track != null
    val clickAction = onClick ?: { showDetailDialog = true }

    val clickLabel = stringResource(R.string.quality_click_label)
    val badgeCd = if (interactive) {
        stringResource(R.string.quality_cd_interactive, quality.detailLabel)
    } else {
        stringResource(R.string.quality_cd_static, quality.detailLabel)
    }

    Row(
        modifier = modifier
            .clip(shape)
            .background(accent.copy(alpha = if (quality.tier == AudioQualityTier.STANDARD) 0.10f else 0.13f))
            .border(
                width = 0.75.dp,
                color = accent.copy(alpha = if (quality.tier == AudioQualityTier.STANDARD) 0.28f else 0.50f),
                shape = shape,
            )
            .then(
                if (interactive) {
                    Modifier.clickable(
                        role = Role.Button,
                        onClickLabel = clickLabel,
                        onClick = clickAction,
                    )
                } else {
                    Modifier
                }
            )
            .padding(
                horizontal = if (tierText != null) (if (compact) 3.dp else 4.dp) else (if (compact) 6.dp else 7.dp),
                vertical = if (compact) 1.5.dp else 2.5.dp,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = badgeCd
            }
            .testTag(if (compact) "audio_quality_badge_compact" else "audio_quality_badge_detail"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 5.dp),
    ) {
        if (tierText != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(if (compact) 4.dp else 4.5.dp))
                    .background(accent)
                    .padding(horizontal = if (compact) 3.5.dp else 4.5.dp, vertical = 0.5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = tierText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = if (compact) 8.5.sp else 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.3.sp,
                    ),
                    color = onTierColor,
                    maxLines = 1,
                )
            }
        }
        Text(
            text = mainText,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = if (compact) 9.5.sp else 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.1.sp,
            ),
            color = accent,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = if (tierText != null) Modifier.padding(end = if (compact) 3.dp else 4.dp) else Modifier,
        )
    }

    if (showDetailDialog && track != null) {
        AudioQualityDetailDialog(
            track = track,
            initialQuality = quality,
            onDismiss = { showDetailDialog = false },
        )
    }
}

@Composable
fun AudioQualityDetailDialog(
    track: TrackItem,
    initialQuality: AudioQualityInfo,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var details by remember(track.id, track.audioUri) {
        mutableStateOf(
            AudioQualityInspector.AudioQualityDetails(
                info = initialQuality,
                containerOrFormat = track.audioFormat.ifBlank { initialQuality.codecLabel },
                sampleRateHz = track.sampleRateHz.takeIf { it > 0 } ?: initialQuality.sampleRateHz,
                bitrateKbps = track.bitrateKbps.takeIf { it > 0 } ?: initialQuality.bitrateKbps,
                bitDepth = track.bitDepth.takeIf { it > 0 } ?: initialQuality.bitDepth,
                channels = initialQuality.channels,
                durationMs = track.durationMs,
                fileSizeBytes = track.fileSizeBytes,
            )
        )
    }
    var isLoading by remember(track.id, track.audioUri) { mutableStateOf(true) }
    var replayGain by remember(track.id, track.audioUri, track.replayGainDb, track.replayGainPeak) {
        mutableStateOf(ReplayGainInfo(track.replayGainDb, track.replayGainPeak))
    }

    LaunchedEffect(track.id, track.audioUri) {
        isLoading = true
        val resolved = withContext(Dispatchers.IO) {
            AudioQualityInspector.inspectDetailed(context, track, initialQuality)
        }
        details = resolved
        if (track.replayGainDb == null && track.replayGainPeak == null && !track.audioUri.isNullOrBlank()) {
            val extractedGain = withContext(Dispatchers.IO) {
                EmbeddedMediaMetadataExtractor.extractReplayGain(context, Uri.parse(track.audioUri))
            }
            if (extractedGain.gainDb != null || extractedGain.peak != null) {
                replayGain = extractedGain
            }
        }
        isLoading = false
    }

    val effectiveInfo = details.info ?: initialQuality
    val isDark = LocalIsDarkTheme.current
    val accent = when (effectiveInfo.tier) {
        AudioQualityTier.HIRES -> if (isDark) Color(0xFFF5B942) else Color(0xFFB7791F)
        AudioQualityTier.LOSSLESS -> if (isDark) Color(0xFF2ED8A3) else Color(0xFF0E8763)
        AudioQualityTier.HQ -> MaterialTheme.colorScheme.primary
        AudioQualityTier.STANDARD -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val formatLabel = buildString {
        append(details.containerOrFormat?.takeIf { it.isNotBlank() } ?: effectiveInfo.codecLabel)
        val mime = details.mimeType?.takeIf { it.isNotBlank() }
        if (mime != null) {
            append(" ($mime)")
        }
    }
    val unknownLabel = stringResource(R.string.common_unknown)
    val sampleRateLabel = details.sampleRateHz?.takeIf { it > 0 }?.let { hz ->
        "${AudioQualityInfo.formatSampleRate(hz)} (${String.format(Locale.US, "%,d Hz", hz)})"
    } ?: unknownLabel
    val bitrateLabel = details.bitrateKbps?.takeIf { it > 0 }?.let { kbps ->
        String.format(Locale.US, "%,d kbps", kbps)
    } ?: unknownLabel
    val bitDepthLabel = details.bitDepth?.takeIf { it > 0 }?.let { "$it bit" } ?: unknownLabel
    val channelLabel = details.channels?.takeIf { it > 0 }?.let { ch ->
        AudioQualityInfo(
            codecLabel = effectiveInfo.codecLabel,
            tier = effectiveInfo.tier,
            channels = ch,
        ).localizedChannelLabel(context)
    } ?: unknownLabel

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = accent,
            )
        },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.quality_detail_title),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.12f))
                        .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AudioQualityBadge(quality = effectiveInfo, compact = false, onClick = {})
                    Text(
                        text = stringResource(effectiveInfo.tierDisplayNameRes),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }

                if (isLoading) {
                    LinearProgressIndicator(
                        color = accent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(999.dp)),
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                            RoundedCornerShape(14.dp),
                        )
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QualitySpecRow(stringResource(R.string.quality_format_codec), formatLabel)
                    HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                    QualitySpecRow(stringResource(R.string.quality_bit_depth), bitDepthLabel)
                    HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                    QualitySpecRow(stringResource(R.string.quality_sample_rate), sampleRateLabel)
                    HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                    QualitySpecRow(stringResource(R.string.quality_bitrate), bitrateLabel)
                    HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                    QualitySpecRow(stringResource(R.string.quality_channels), channelLabel)
                    HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                    QualitySpecRow(
                        stringResource(R.string.quality_replay_gain),
                        ReplayGainCalculator.formatDetailValue(context, replayGain.gainDb, replayGain.peak),
                    )
                    replayGain.peak?.takeIf { it.isFinite() && it > 0f }?.let { peak ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                        QualitySpecRow(stringResource(R.string.quality_replay_gain_peak), ReplayGainCalculator.formatPeak(peak))
                    }
                    if (details.durationMs > 0L || details.fileSizeBytes > 0L) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                        val extraMeta = buildList {
                            if (details.durationMs > 0L) add(TtmlTimeParser.formatTimestamp(details.durationMs))
                            if (details.fileSizeBytes > 0L) add(formatQualityFileSize(details.fileSizeBytes, unknownLabel))
                        }.joinToString(" · ")
                        QualitySpecRow(stringResource(R.string.quality_duration_size), extraMeta)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("audio_quality_detail_close_button"),
            ) {
                Text(stringResource(R.string.common_close))
            }
        },
        modifier = Modifier.testTag("audio_quality_detail_dialog"),
    )
}

@Composable
private fun QualitySpecRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun formatQualityFileSize(bytes: Long, unknownLabel: String): String {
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
