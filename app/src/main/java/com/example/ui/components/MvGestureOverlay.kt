package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.parser.TtmlTimeParser
import com.example.ui.theme.JetBrainsMono
import kotlin.math.abs

internal const val MV_DOUBLE_TAP_SIDE_ZONE_FRACTION = 0.30f
internal const val MV_SWIPE_SEEK_MS_PER_DP = 150f

enum class MvDoubleTapZone {
    LEFT_PREVIOUS,
    CENTER_PLAY_PAUSE,
    RIGHT_NEXT,
}

enum class MvGestureFeedbackKind {
    PLAY,
    PAUSE,
    PREVIOUS,
    NEXT,
}

data class MvGestureActionFeedback(
    val token: Int,
    val kind: MvGestureFeedbackKind,
)

internal fun resolveMvDoubleTapZone(tapX: Float, widthPx: Float): MvDoubleTapZone {
    if (widthPx <= 0f) return MvDoubleTapZone.CENTER_PLAY_PAUSE
    val fraction = tapX / widthPx
    return when {
        fraction < MV_DOUBLE_TAP_SIDE_ZONE_FRACTION -> MvDoubleTapZone.LEFT_PREVIOUS
        fraction > 1f - MV_DOUBLE_TAP_SIDE_ZONE_FRACTION -> MvDoubleTapZone.RIGHT_NEXT
        else -> MvDoubleTapZone.CENTER_PLAY_PAUSE
    }
}

/**
 * Maps a horizontal swipe distance (px) into a clamped target position and signed delta (ms).
 * Density-normalized so ~67dp ≈ 10s across phones and tablets.
 */
internal fun computeMvHorizontalSeekTarget(
    startMs: Long,
    totalDragPx: Float,
    density: Float,
    durationMs: Long,
): Pair<Long, Long> {
    val safeDuration = durationMs.coerceAtLeast(0L)
    if (safeDuration <= 0L) return 0L to 0L
    val safeStart = startMs.coerceIn(0L, safeDuration)
    val safeDensity = density.coerceAtLeast(0.5f)
    val rawDeltaMs = ((totalDragPx / safeDensity) * MV_SWIPE_SEEK_MS_PER_DP).toLong()
    val targetMs = (safeStart + rawDeltaMs).coerceIn(0L, safeDuration)
    return targetMs to (targetMs - safeStart)
}

internal fun formatMvSeekDelta(deltaMs: Long): String {
    val seconds = abs(deltaMs) / 1000L
    return if (deltaMs >= 0L) "+${seconds}s" else "-${seconds}s"
}

@Composable
fun MvGestureFeedbackOverlay(
    actionFeedback: MvGestureActionFeedback?,
    isHorizontalSeeking: Boolean,
    seekTargetMs: Long,
    seekDeltaMs: Long,
    durationMs: Long,
    accentColor: Color,
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier,
) {
    val surfaceColor = if (isDarkTheme) {
        Color(0xFF14161D).copy(alpha = 0.80f)
    } else {
        Color.White.copy(alpha = 0.86f)
    }
    val inkColor = if (isDarkTheme) Color.White else Color(0xFF151822)
    val borderColor = inkColor.copy(alpha = 0.14f)

    Box(modifier = modifier.fillMaxSize()) {
        // Horizontal swipe rewind/fast-forward preview HUD
        AnimatedVisibility(
            visible = isHorizontalSeeking && durationMs > 0L,
            enter = fadeIn(tween(120)) + scaleIn(
                initialScale = 0.90f,
                animationSpec = tween(150, easing = FastOutSlowInEasing),
            ),
            exit = fadeOut(tween(180)) + scaleOut(
                targetScale = 0.92f,
                animationSpec = tween(160),
            ),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(bottom = 56.dp),
        ) {
            val isForward = seekDeltaMs >= 0L
            val fraction = (seekTargetMs.toFloat() / durationMs.coerceAtLeast(1L).toFloat())
                .coerceIn(0f, 1f)
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = surfaceColor,
                border = BorderStroke(1.dp, borderColor),
                shadowElevation = 10.dp,
                modifier = Modifier.testTag("mv_gesture_seek_hud"),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = if (isForward) Icons.Rounded.FastForward else Icons.Rounded.FastRewind,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(24.dp),
                        )
                        Text(
                            text = "${TtmlTimeParser.formatTimestamp(seekTargetMs)} / ${TtmlTimeParser.formatTimestamp(durationMs)}",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMono,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = inkColor,
                            maxLines = 1,
                        )
                        Text(
                            text = formatMvSeekDelta(seekDeltaMs),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = JetBrainsMono,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = accentColor,
                            maxLines = 1,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .width(196.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(inkColor.copy(alpha = 0.16f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(fraction)
                                .clip(RoundedCornerShape(999.dp))
                                .background(accentColor),
                        )
                    }
                }
            }
        }

        // Double-tap play/pause feedback in center
        val centerAction = actionFeedback?.takeIf {
            !isHorizontalSeeking && (it.kind == MvGestureFeedbackKind.PLAY || it.kind == MvGestureFeedbackKind.PAUSE)
        }
        AnimatedVisibility(
            visible = centerAction != null,
            enter = fadeIn(tween(110)) + scaleIn(
                initialScale = 0.78f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
            ),
            exit = fadeOut(tween(240, easing = FastOutSlowInEasing)) + scaleOut(
                targetScale = 1.08f,
                animationSpec = tween(240),
            ),
            modifier = Modifier.align(Alignment.Center),
        ) {
            if (centerAction != null) {
                Surface(
                    shape = CircleShape,
                    color = surfaceColor,
                    border = BorderStroke(1.dp, borderColor),
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .size(76.dp)
                        .testTag("mv_gesture_play_pause_hud"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        AnimatedContent(
                            targetState = centerAction.kind,
                            transitionSpec = {
                                (fadeIn(tween(120)) + scaleIn(initialScale = 0.8f)) togetherWith
                                    (fadeOut(tween(90)) + scaleOut(targetScale = 0.8f))
                            },
                            label = "mv_gesture_center_icon",
                        ) { kind ->
                            Icon(
                                imageVector = if (kind == MvGestureFeedbackKind.PLAY) {
                                    Icons.Rounded.PlayArrow
                                } else {
                                    Icons.Rounded.Pause
                                },
                                contentDescription = stringResource(
                                    if (kind == MvGestureFeedbackKind.PLAY) R.string.action_play else R.string.action_pause,
                                ),
                                tint = inkColor,
                                modifier = Modifier.size(38.dp),
                            )
                        }
                    }
                }
            }
        }

        // Double-tap left side: Previous track feedback
        val prevAction = actionFeedback?.takeIf { !isHorizontalSeeking && it.kind == MvGestureFeedbackKind.PREVIOUS }
        AnimatedVisibility(
            visible = prevAction != null,
            enter = fadeIn(tween(110)) + scaleIn(
                initialScale = 0.86f,
                animationSpec = spring(dampingRatio = 0.76f, stiffness = Spring.StiffnessMedium),
            ),
            exit = fadeOut(tween(240, easing = FastOutSlowInEasing)) + scaleOut(
                targetScale = 0.96f,
                animationSpec = tween(220),
            ),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 32.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = surfaceColor,
                border = BorderStroke(1.dp, borderColor),
                shadowElevation = 10.dp,
                modifier = Modifier.testTag("mv_gesture_prev_hud"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(26.dp),
                    )
                    Text(
                        text = stringResource(R.string.mv_gesture_previous),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = inkColor,
                        maxLines = 1,
                    )
                }
            }
        }

        // Double-tap right side: Next track feedback
        val nextAction = actionFeedback?.takeIf { !isHorizontalSeeking && it.kind == MvGestureFeedbackKind.NEXT }
        AnimatedVisibility(
            visible = nextAction != null,
            enter = fadeIn(tween(110)) + scaleIn(
                initialScale = 0.86f,
                animationSpec = spring(dampingRatio = 0.76f, stiffness = Spring.StiffnessMedium),
            ),
            exit = fadeOut(tween(240, easing = FastOutSlowInEasing)) + scaleOut(
                targetScale = 0.96f,
                animationSpec = tween(220),
            ),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 32.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = surfaceColor,
                border = BorderStroke(1.dp, borderColor),
                shadowElevation = 10.dp,
                modifier = Modifier.testTag("mv_gesture_next_hud"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.mv_gesture_next),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = inkColor,
                        maxLines = 1,
                    )
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
        }
    }
}
