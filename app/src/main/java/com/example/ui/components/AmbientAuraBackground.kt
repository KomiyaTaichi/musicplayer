package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.ObsidianBg
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Animated drifting fluid aura behind the player and dynamic lyrics stage.
 * Adapts smoothly to the active cover's extracted hues while applying dark-mode dimming
 * and a soft vignette so lyrics remain crisp and comfortable on the eyes.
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

    val transition = rememberInfiniteTransition(label = "aura_motion")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isPlaying) 18_000 else 36_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "aura_phase",
    )

    val intensity = glowIntensity.coerceIn(0.15f, 2.0f)
    val baseBg = if (dimForDarkMode) ObsidianBg else Color(0xFFF6F7FB)
    // Keep alpha restrained in dark mode and airy/pastel in light mode
    val darkScale = if (dimForDarkMode) 0.72f else 0.52f

    Box(modifier = modifier.fillMaxSize().background(baseBg)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Soft diagonal atmospheric wash linking primary and secondary cover hues
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        animPrimary.copy(alpha = (0.22f * intensity * darkScale).coerceIn(0f, 1f)),
                        baseBg.copy(alpha = 0.35f),
                        animSecondary.copy(alpha = (0.18f * intensity * darkScale).coerceIn(0f, 1f)),
                    ),
                    start = Offset(x = w * (0.15f + 0.10f * sin(phase)), y = 0f),
                    end = Offset(x = w * (0.85f + 0.10f * cos(phase)), y = h),
                ),
            )

            val orb1Center = Offset(
                x = w * (0.26f + 0.18f * cos(phase)),
                y = h * (0.24f + 0.10f * sin(phase * 0.75f)),
            )
            val orb2Center = Offset(
                x = w * (0.76f + 0.14f * sin(phase + 1.4f)),
                y = h * (0.56f + 0.12f * cos(phase * 0.9f)),
            )
            val orb3Center = Offset(
                x = w * (0.42f + 0.20f * sin(phase * 0.6f + 2.6f)),
                y = h * (0.84f + 0.08f * cos(phase)),
            )
            val orb4Center = Offset(
                x = w * (0.72f + 0.16f * cos(phase * 0.8f + 3.8f)),
                y = h * (0.22f + 0.12f * sin(phase + 1.9f)),
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        animPrimary.copy(alpha = (0.34f * intensity * darkScale).coerceIn(0f, 1f)),
                        animPrimary.copy(alpha = (0.11f * intensity * darkScale).coerceIn(0f, 1f)),
                        Color.Transparent,
                    ),
                    center = orb1Center,
                    radius = w * 0.88f,
                ),
                radius = w * 0.88f,
                center = orb1Center,
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        animSecondary.copy(alpha = (0.28f * intensity * darkScale).coerceIn(0f, 1f)),
                        animSecondary.copy(alpha = (0.08f * intensity * darkScale).coerceIn(0f, 1f)),
                        Color.Transparent,
                    ),
                    center = orb2Center,
                    radius = w * 0.82f,
                ),
                radius = w * 0.82f,
                center = orb2Center,
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        animTertiary.copy(alpha = (0.22f * intensity * darkScale).coerceIn(0f, 1f)),
                        animTertiary.copy(alpha = (0.06f * intensity * darkScale).coerceIn(0f, 1f)),
                        Color.Transparent,
                    ),
                    center = orb3Center,
                    radius = w * 0.78f,
                ),
                radius = w * 0.78f,
                center = orb3Center,
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        animPrimary.copy(alpha = (0.16f * intensity * darkScale).coerceIn(0f, 1f)),
                        Color.Transparent,
                    ),
                    center = orb4Center,
                    radius = w * 0.64f,
                ),
                radius = w * 0.64f,
                center = orb4Center,
            )

            if (dimForDarkMode) {
                // Dark-mode anti-glare scrim keeping the center readable and edges deeply grounded
                drawRect(
                    color = baseBg.copy(alpha = 0.34f),
                )
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to baseBg.copy(alpha = 0.32f),
                        0.32f to baseBg.copy(alpha = 0.08f),
                        0.72f to baseBg.copy(alpha = 0.18f),
                        1.0f to baseBg.copy(alpha = 0.56f),
                    ),
                )
            } else {
                // Light-mode frosted veil keeping dark text and controls crisp
                drawRect(
                    color = baseBg.copy(alpha = 0.56f),
                )
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to baseBg.copy(alpha = 0.38f),
                        0.45f to baseBg.copy(alpha = 0.22f),
                        1.0f to baseBg.copy(alpha = 0.62f),
                    ),
                )
            }
        }
    }
}
