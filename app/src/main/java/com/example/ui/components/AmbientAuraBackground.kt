package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.ObsidianBg
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val AURA_CYCLE_NANOS = 18_000_000_000.0
private const val TWO_PI = (2.0 * PI).toFloat()

/**
 * Animated drifting fluid aura behind the player and dynamic lyrics stage.
 * Pauses drift smoothly when playback is paused and caches static vignette brushes
 * to minimize per-frame GPU/memory allocations.
 */
@Composable
fun AmbientAuraBackground(
    primaryAccent: Color,
    secondaryAccent: Color,
    glowIntensity: Float,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    tertiaryAccent: Color = secondaryAccent,
    dimForDarkMode: Boolean = true,
    showVignette: Boolean = true,
    pureBlack: Boolean = false,
) {
    val animPrimary by animateColorAsState(
        targetValue = primaryAccent,
        animationSpec = tween(durationMillis = 1100),
        label = "aura_primary",
    )
    val animSecondary by animateColorAsState(
        targetValue = secondaryAccent,
        animationSpec = tween(durationMillis = 1100),
        label = "aura_secondary",
    )
    val animTertiary by animateColorAsState(
        targetValue = tertiaryAccent,
        animationSpec = tween(durationMillis = 1100),
        label = "aura_tertiary",
    )

    var phase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        var lastFrameNanos = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val deltaNanos = (now - lastFrameNanos).coerceIn(0L, 100_000_000L)
            lastFrameNanos = now
            phase = (phase + ((deltaNanos / AURA_CYCLE_NANOS) * TWO_PI).toFloat()) % TWO_PI
        }
    }

    val intensity = glowIntensity.coerceIn(0.15f, 2.0f)
    val baseBg = remember(dimForDarkMode, pureBlack) {
        when {
            dimForDarkMode && pureBlack -> Color.Black
            dimForDarkMode -> ObsidianBg
            else -> Color(0xFFF6F7FB)
        }
    }
    val darkScale = if (dimForDarkMode) 0.72f else 0.52f
    val factor = intensity * darkScale

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(baseBg)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val baseWashMid = baseBg.copy(alpha = if (showVignette) 0.35f else 0.16f)
                val scrimColor = if (showVignette) {
                    if (dimForDarkMode) baseBg.copy(alpha = 0.34f) else baseBg.copy(alpha = 0.56f)
                } else {
                    if (dimForDarkMode) baseBg.copy(alpha = 0.14f) else baseBg.copy(alpha = 0.24f)
                }
                val vignetteBrush = if (dimForDarkMode) {
                    Brush.verticalGradient(
                        0.0f to baseBg.copy(alpha = 0.28f),
                        0.32f to baseBg.copy(alpha = 0.08f),
                        0.68f to baseBg.copy(alpha = 0.08f),
                        1.0f to baseBg.copy(alpha = 0.24f),
                    )
                } else {
                    Brush.verticalGradient(
                        0.0f to baseBg.copy(alpha = 0.38f),
                        0.35f to baseBg.copy(alpha = 0.22f),
                        0.65f to baseBg.copy(alpha = 0.22f),
                        1.0f to baseBg.copy(alpha = 0.38f),
                    )
                }

                val r1 = w * 0.88f
                val r2 = w * 0.82f
                val r3 = w * 0.78f
                val r4 = w * 0.64f

                onDrawBehind {
                    val p = phase
                    val sinP = sin(p)
                    val cosP = cos(p)

                    val c1Wash = animPrimary.copy(alpha = (0.22f * factor).coerceIn(0f, 1f))
                    val c2Wash = animSecondary.copy(alpha = (0.18f * factor).coerceIn(0f, 1f))
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(c1Wash, baseWashMid, c2Wash),
                            start = Offset(x = w * (0.15f + 0.10f * sinP), y = 0f),
                            end = Offset(x = w * (0.85f + 0.10f * cosP), y = h),
                        ),
                    )

                    val orb1Center = Offset(
                        x = w * (0.26f + 0.18f * cosP),
                        y = h * (0.24f + 0.10f * sin(p * 2f)),
                    )
                    val orb2Center = Offset(
                        x = w * (0.76f + 0.14f * sin(p + 1.4f)),
                        y = h * (0.56f + 0.12f * cos(p * 2f + 0.8f)),
                    )
                    val orb3Center = Offset(
                        x = w * (0.42f + 0.20f * sin(p + 2.6f)),
                        y = h * (0.84f + 0.08f * cosP),
                    )
                    val orb4Center = Offset(
                        x = w * (0.72f + 0.16f * cos(p * 2f + 3.8f)),
                        y = h * (0.22f + 0.12f * sin(p + 1.9f)),
                    )

                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                animPrimary.copy(alpha = (0.34f * factor).coerceIn(0f, 1f)),
                                animPrimary.copy(alpha = (0.11f * factor).coerceIn(0f, 1f)),
                                Color.Transparent,
                            ),
                            center = orb1Center,
                            radius = r1,
                        ),
                        radius = r1,
                        center = orb1Center,
                    )

                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                animSecondary.copy(alpha = (0.28f * factor).coerceIn(0f, 1f)),
                                animSecondary.copy(alpha = (0.08f * factor).coerceIn(0f, 1f)),
                                Color.Transparent,
                            ),
                            center = orb2Center,
                            radius = r2,
                        ),
                        radius = r2,
                        center = orb2Center,
                    )

                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                animTertiary.copy(alpha = (0.22f * factor).coerceIn(0f, 1f)),
                                animTertiary.copy(alpha = (0.06f * factor).coerceIn(0f, 1f)),
                                Color.Transparent,
                            ),
                            center = orb3Center,
                            radius = r3,
                        ),
                        radius = r3,
                        center = orb3Center,
                    )

                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                animPrimary.copy(alpha = (0.16f * factor).coerceIn(0f, 1f)),
                                Color.Transparent,
                            ),
                            center = orb4Center,
                            radius = r4,
                        ),
                        radius = r4,
                        center = orb4Center,
                    )

                    drawRect(color = scrimColor)
                    if (showVignette) {
                        drawRect(brush = vignetteBrush)
                    }
                }
            },
    )
}
