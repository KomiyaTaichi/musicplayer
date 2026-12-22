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
 * Adapts smoothly to the active track's accent colors and lyric glow intensity.
 */
@Composable
fun AmbientAuraBackground(
    primaryAccent: Color,
    secondaryAccent: Color,
    glowIntensity: Float,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val animPrimary by animateColorAsState(
        targetValue = primaryAccent,
        animationSpec = tween(durationMillis = 900),
        label = "aura_primary",
    )
    val animSecondary by animateColorAsState(
        targetValue = secondaryAccent,
        animationSpec = tween(durationMillis = 900),
        label = "aura_secondary",
    )

    val transition = rememberInfiniteTransition(label = "aura_motion")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isPlaying) 14_000 else 28_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "aura_phase",
    )

    val intensity = glowIntensity.coerceIn(0.15f, 1.0f)

    Box(modifier = modifier.fillMaxSize().background(ObsidianBg)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            val orb1Center = Offset(
                x = w * (0.28f + 0.14f * cos(phase)),
                y = h * (0.26f + 0.08f * sin(phase * 0.8f)),
            )
            val orb2Center = Offset(
                x = w * (0.76f + 0.12f * sin(phase + 1.2f)),
                y = h * (0.62f + 0.10f * cos(phase * 0.9f)),
            )
            val orb3Center = Offset(
                x = w * (0.50f + 0.16f * sin(phase * 0.6f + 2.4f)),
                y = h * (0.86f + 0.06f * cos(phase)),
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        animPrimary.copy(alpha = 0.28f * intensity),
                        animPrimary.copy(alpha = 0.09f * intensity),
                        Color.Transparent,
                    ),
                    center = orb1Center,
                    radius = w * 0.78f,
                ),
                radius = w * 0.78f,
                center = orb1Center,
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        animSecondary.copy(alpha = 0.24f * intensity),
                        animSecondary.copy(alpha = 0.07f * intensity),
                        Color.Transparent,
                    ),
                    center = orb2Center,
                    radius = w * 0.72f,
                ),
                radius = w * 0.72f,
                center = orb2Center,
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        animPrimary.copy(alpha = 0.14f * intensity),
                        Color.Transparent,
                    ),
                    center = orb3Center,
                    radius = w * 0.65f,
                ),
                radius = w * 0.65f,
                center = orb3Center,
            )
        }
    }
}
