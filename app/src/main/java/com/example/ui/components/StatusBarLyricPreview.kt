package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.LyriconConnectionState
import com.example.model.LyriconStatus
import com.example.ui.theme.MintEmerald
import com.example.ui.theme.WarmAmber

/**
 * Compact status bar lyric preview capsule reflecting what is pushed to Lyricon (詞幕).
 * Clearly marked as preview when running without the Lyricon System UI hook.
 */
@Composable
fun StatusBarLyricPreview(
    lyriconStatus: LyriconStatus,
    currentLinePreview: String,
    accentColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dotColor = when {
        !enabled || lyriconStatus.connectionState == LyriconConnectionState.DISABLED -> Color(0xFF6B7280)
        lyriconStatus.connectionState == LyriconConnectionState.CONNECTED -> MintEmerald
        else -> WarmAmber
    }

    val badgeLabel = when {
        !enabled -> stringResource(R.string.statusbar_badge_disabled)
        lyriconStatus.connectionState == LyriconConnectionState.CONNECTED -> stringResource(R.string.statusbar_badge_synced)
        else -> stringResource(R.string.statusbar_badge_preview)
    }

    val displayText = when {
        !enabled -> stringResource(R.string.statusbar_disabled_hint)
        currentLinePreview.isNotBlank() -> currentLinePreview
        lyriconStatus.lastPushedText.isNotBlank() -> lyriconStatus.lastPushedText
        else -> stringResource(R.string.lyricon_preview_waiting)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("lyricon_preview_pill"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Icon(
            imageVector = Icons.Rounded.Subtitles,
            contentDescription = stringResource(R.string.statusbar_icon_cd),
            tint = accentColor,
            modifier = Modifier.size(16.dp),
        )
        AnimatedContent(
            targetState = displayText,
            transitionSpec = {
                if (targetState.startsWith("••• ") || initialState.startsWith("••• ")) {
                    fadeIn() togetherWith fadeOut()
                } else {
                    (fadeIn() + slideInVertically { it / 2 }) togetherWith (fadeOut() + slideOutVertically { -it / 2 })
                }
            },
            label = "status_lyric_swap",
            modifier = Modifier.weight(1f),
        ) { text ->
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 0.92f else 0.55f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(dotColor.copy(alpha = 0.18f))
                .padding(horizontal = 8.dp, vertical = 3.dp),
        ) {
            Text(
                text = badgeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = dotColor,
                maxLines = 1,
            )
        }
    }
}
