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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.BrightnessMedium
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.StylePreferencesRepository
import com.example.parser.TtmlTimeParser
import com.example.ui.theme.JetBrainsMono
import kotlin.math.abs

internal const val MV_DOUBLE_TAP_SIDE_ZONE_FRACTION = 0.30f
internal const val MV_VERTICAL_DRAG_SIDE_ZONE_FRACTION = 0.50f
internal const val MV_TOP_SYSTEM_GESTURE_MARGIN_DP = 44f
internal const val MV_MIN_WINDOW_BRIGHTNESS = 0.01f
internal const val MV_SWIPE_SEEK_MS_PER_DP = 150f

enum class MvDoubleTapZone {
    LEFT_PREVIOUS,
    CENTER_PLAY_PAUSE,
    RIGHT_NEXT,
}

enum class MvVerticalDragZone {
    LEFT_BRIGHTNESS,
    RIGHT_VOLUME,
}

enum class MvVerticalAdjustKind {
    BRIGHTNESS,
    VOLUME,
}

data class MvVerticalAdjustFeedback(
    val kind: MvVerticalAdjustKind,
    val fraction: Float,
    val percent: Int,
)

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

internal fun resolveMvVerticalDragZone(startX: Float, widthPx: Float): MvVerticalDragZone {
    if (widthPx <= 0f) return MvVerticalDragZone.RIGHT_VOLUME
    return if (startX / widthPx < MV_VERTICAL_DRAG_SIDE_ZONE_FRACTION) {
        MvVerticalDragZone.LEFT_BRIGHTNESS
    } else {
        MvVerticalDragZone.RIGHT_VOLUME
    }
}

internal fun resolveMvTopReservedPx(
    isPortrait: Boolean,
    cutoutTopPx: Int,
    statusBarTopPx: Int,
    fallbackMarginPx: Float,
    extraPaddingPx: Float,
): Float {
    if (isPortrait && cutoutTopPx > 0) {
        return cutoutTopPx.toFloat()
    }
    return maxOf(fallbackMarginPx, statusBarTopPx + extraPaddingPx)
}

internal fun shouldIgnoreMvGestureAtTop(
    downY: Float,
    topReservedPx: Float,
): Boolean = downY < topReservedPx

internal fun shouldTreatMvGestureAsTap(
    downY: Float,
    upY: Float,
    topReservedPx: Float,
    totalDx: Float,
    totalDy: Float,
    touchSlop: Float,
    wasConsumed: Boolean,
    multiTouchSeen: Boolean,
): Boolean {
    if (wasConsumed || multiTouchSeen) return false
    if (downY < topReservedPx || upY < topReservedPx) return false
    return abs(totalDx) < touchSlop && abs(totalDy) < touchSlop
}

internal fun isMvDoubleTapCandidate(
    elapsedMs: Long,
    minTimeMs: Long,
    timeoutMs: Long,
    previousZone: MvDoubleTapZone?,
    currentZone: MvDoubleTapZone,
): Boolean {
    if (previousZone == null || previousZone != currentZone) return false
    return elapsedMs in minTimeMs..timeoutMs
}

/**
 * Maps a vertical swipe distance (px) onto a clamped scalar value.
 * Dragging upward ([totalDeltaY] < 0) increases the value; dragging downward decreases it.
 */
internal fun computeMvVerticalAdjustValue(
    startValue: Float,
    totalDeltaY: Float,
    travelPx: Float,
    minValue: Float = 0f,
    maxValue: Float = 1f,
): Float {
    val safeTravel = travelPx.coerceAtLeast(1f)
    val deltaFraction = -totalDeltaY / safeTravel
    return (startValue + deltaFraction * (maxValue - minValue)).coerceIn(minValue, maxValue)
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
    verticalFeedback: MvVerticalAdjustFeedback? = null,
    showHint: Boolean = true,
    hintOpacityPercent: Int = StylePreferencesRepository.DEFAULT_MV_GESTURE_HINT_OPACITY_PERCENT,
    hintScale: Float = StylePreferencesRepository.DEFAULT_MV_GESTURE_HINT_SCALE,
    isLandscape: Boolean = true,
) {
    if (!showHint) return

    val userAlpha = (hintOpacityPercent.coerceIn(
        StylePreferencesRepository.MIN_MV_GESTURE_HINT_OPACITY_PERCENT,
        StylePreferencesRepository.MAX_MV_GESTURE_HINT_OPACITY_PERCENT,
    ) / 100f)
    val clampedScale = hintScale.coerceIn(
        StylePreferencesRepository.MIN_MV_GESTURE_HINT_SCALE,
        StylePreferencesRepository.MAX_MV_GESTURE_HINT_SCALE,
    )
    val surfaceColor = if (isDarkTheme) {
        Color(0xFF0E121B).copy(alpha = 0.78f)
    } else {
        Color(0xFFF7F9FE).copy(alpha = 0.88f)
    }
    val inkColor = if (isDarkTheme) Color.White else Color(0xFF141B2D)
    val borderColor = inkColor.copy(alpha = 0.14f)
    val topOffsetDp = if (isLandscape) 18.dp else 72.dp

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = userAlpha },
    ) {
        val pillTransformModifier = Modifier.graphicsLayer {
            transformOrigin = TransformOrigin(0.5f, 0f)
            scaleX = clampedScale
            scaleY = clampedScale
        }

        // Compact brightness / volume HUD anchored at top-center
        val activeVertical = verticalFeedback?.takeIf { !isHorizontalSeeking }
        AnimatedVisibility(
            visible = activeVertical != null,
            enter = fadeIn(tween(110)) + scaleIn(
                initialScale = 0.92f,
                animationSpec = tween(140, easing = FastOutSlowInEasing),
            ),
            exit = fadeOut(tween(180)) + scaleOut(
                targetScale = 0.94f,
                animationSpec = tween(160),
            ),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = topOffsetDp),
        ) {
            if (activeVertical != null) {
                val isBrightness = activeVertical.kind == MvVerticalAdjustKind.BRIGHTNESS
                val icon = if (isBrightness) {
                    when {
                        activeVertical.percent < 34 -> Icons.Rounded.BrightnessLow
                        activeVertical.percent < 70 -> Icons.Rounded.BrightnessMedium
                        else -> Icons.Rounded.BrightnessHigh
                    }
                } else {
                    when {
                        activeVertical.percent <= 0 -> Icons.AutoMirrored.Rounded.VolumeOff
                        activeVertical.percent < 60 -> Icons.AutoMirrored.Rounded.VolumeDown
                        else -> Icons.AutoMirrored.Rounded.VolumeUp
                    }
                }
                val labelRes = if (isBrightness) R.string.mv_gesture_brightness else R.string.mv_gesture_volume
                val hudTag = if (isBrightness) "mv_gesture_brightness_hud" else "mv_gesture_volume_hud"
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = surfaceColor,
                    border = BorderStroke(0.8.dp, borderColor),
                    shadowElevation = 6.dp,
                    modifier = pillTransformModifier.testTag(hudTag),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = inkColor,
                                maxLines = 1,
                            )
                            Text(
                                text = "${activeVertical.percent.coerceIn(0, 100)}%",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMono,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = accentColor,
                                maxLines = 1,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(136.dp)
                                .height(2.5.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(inkColor.copy(alpha = 0.16f)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(activeVertical.fraction.coerceIn(0f, 1f))
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(accentColor),
                            )
                        }
                    }
                }
            }
        }

        // Compact horizontal swipe rewind/fast-forward preview pill anchored at top-center
        AnimatedVisibility(
            visible = isHorizontalSeeking && durationMs > 0L,
            enter = fadeIn(tween(110)) + scaleIn(
                initialScale = 0.92f,
                animationSpec = tween(140, easing = FastOutSlowInEasing),
            ),
            exit = fadeOut(tween(180)) + scaleOut(
                targetScale = 0.94f,
                animationSpec = tween(160),
            ),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = topOffsetDp),
        ) {
            val isForward = seekDeltaMs >= 0L
            val fraction = (seekTargetMs.toFloat() / durationMs.coerceAtLeast(1L).toFloat())
                .coerceIn(0f, 1f)
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = surfaceColor,
                border = BorderStroke(0.8.dp, borderColor),
                shadowElevation = 6.dp,
                modifier = pillTransformModifier.testTag("mv_gesture_seek_hud"),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = if (isForward) Icons.Rounded.FastForward else Icons.Rounded.FastRewind,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "${TtmlTimeParser.formatTimestamp(seekTargetMs)} / ${TtmlTimeParser.formatTimestamp(durationMs)}",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = JetBrainsMono,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = inkColor,
                            maxLines = 1,
                        )
                        Text(
                            text = formatMvSeekDelta(seekDeltaMs),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMono,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = accentColor,
                            maxLines = 1,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .width(136.dp)
                            .height(2.5.dp)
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

        // Compact double-tap action pill (play/pause/previous/next) anchored at top-center
        val tapAction = actionFeedback?.takeIf { !isHorizontalSeeking && verticalFeedback == null }
        AnimatedVisibility(
            visible = tapAction != null,
            enter = fadeIn(tween(110)) + scaleIn(
                initialScale = 0.88f,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
            ),
            exit = fadeOut(tween(220, easing = FastOutSlowInEasing)) + scaleOut(
                targetScale = 0.94f,
                animationSpec = tween(200),
            ),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = topOffsetDp),
        ) {
            if (tapAction != null) {
                val pillTag = when (tapAction.kind) {
                    MvGestureFeedbackKind.PLAY, MvGestureFeedbackKind.PAUSE -> "mv_gesture_play_pause_hud"
                    MvGestureFeedbackKind.PREVIOUS -> "mv_gesture_prev_hud"
                    MvGestureFeedbackKind.NEXT -> "mv_gesture_next_hud"
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = surfaceColor,
                    border = BorderStroke(0.8.dp, borderColor),
                    shadowElevation = 6.dp,
                    modifier = pillTransformModifier.testTag(pillTag),
                ) {
                    AnimatedContent(
                        targetState = tapAction.kind,
                        transitionSpec = {
                            (fadeIn(tween(110)) + scaleIn(initialScale = 0.9f)) togetherWith
                                (fadeOut(tween(80)) + scaleOut(targetScale = 0.9f))
                        },
                        label = "mv_gesture_tap_pill",
                    ) { kind ->
                        val icon = when (kind) {
                            MvGestureFeedbackKind.PLAY -> Icons.Rounded.PlayArrow
                            MvGestureFeedbackKind.PAUSE -> Icons.Rounded.Pause
                            MvGestureFeedbackKind.PREVIOUS -> Icons.Rounded.SkipPrevious
                            MvGestureFeedbackKind.NEXT -> Icons.Rounded.SkipNext
                        }
                        val labelRes = when (kind) {
                            MvGestureFeedbackKind.PLAY -> R.string.action_play
                            MvGestureFeedbackKind.PAUSE -> R.string.action_pause
                            MvGestureFeedbackKind.PREVIOUS -> R.string.mv_gesture_previous
                            MvGestureFeedbackKind.NEXT -> R.string.mv_gesture_next
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            if (kind != MvGestureFeedbackKind.NEXT) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = if (kind == MvGestureFeedbackKind.PREVIOUS) accentColor else inkColor,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = inkColor,
                                maxLines = 1,
                            )
                            if (kind == MvGestureFeedbackKind.NEXT) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
