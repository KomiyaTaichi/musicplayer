package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AudioQualityInfo
import com.example.model.AudioQualityTier
import com.example.model.TrackItem
import com.example.parser.AudioQualityInspector
import com.example.ui.theme.LocalIsDarkTheme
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
        val inspected = withContext(Dispatchers.IO) {
            AudioQualityInspector.inspect(context, track)
        }
        value = inspected
    }
    return state
}

/**
 * Audiophile-style audio quality badge displaying real tier emblem (HR / SQ / HQ)
 * alongside concrete codec and format details (e.g. FLAC 24/96, FLAC, MP3 320k).
 */
@Composable
fun AudioQualityBadge(
    quality: AudioQualityInfo,
    compact: Boolean = true,
    modifier: Modifier = Modifier,
) {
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

    Row(
        modifier = modifier
            .clip(shape)
            .background(accent.copy(alpha = if (quality.tier == AudioQualityTier.STANDARD) 0.10f else 0.13f))
            .border(
                width = 0.75.dp,
                color = accent.copy(alpha = if (quality.tier == AudioQualityTier.STANDARD) 0.28f else 0.50f),
                shape = shape,
            )
            .padding(
                horizontal = if (tierText != null) (if (compact) 3.dp else 4.dp) else (if (compact) 6.dp else 7.dp),
                vertical = if (compact) 1.5.dp else 2.5.dp,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = "音質 ${quality.detailLabel}"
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
            modifier = if (tierText != null) Modifier.padding(end = if (compact) 3.dp else 4.dp) else Modifier,
        )
    }
}
