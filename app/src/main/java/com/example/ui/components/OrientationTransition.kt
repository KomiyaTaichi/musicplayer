package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Plays a gentle fade + subtle vertical settle when switching between portrait and landscape
 * layouts without unmounting content or spinning the screen.
 */
fun Modifier.smoothOrientationTransition(
    isLandscape: Boolean,
    slideOffset: Dp = 12.dp,
    durationMs: Int = 260,
): Modifier = composed {
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { slideOffset.toPx() }
    var previousOrientation by remember { mutableStateOf(isLandscape) }
    val alphaAnim = remember { Animatable(1f) }
    val offsetAnim = remember { Animatable(0f) }
    val scaleAnim = remember { Animatable(1f) }

    LaunchedEffect(isLandscape) {
        if (previousOrientation != isLandscape) {
            previousOrientation = isLandscape
            alphaAnim.snapTo(0.18f)
            offsetAnim.snapTo(if (isLandscape) slideOffsetPx * 0.7f else slideOffsetPx)
            scaleAnim.snapTo(0.985f)
            launch {
                alphaAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = durationMs, easing = FastOutSlowInEasing),
                )
            }
            launch {
                offsetAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = durationMs + 40, easing = FastOutSlowInEasing),
                )
            }
            launch {
                scaleAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = durationMs + 40, easing = FastOutSlowInEasing),
                )
            }
        }
    }

    this.graphicsLayer {
        alpha = alphaAnim.value
        translationY = offsetAnim.value
        scaleX = scaleAnim.value
        scaleY = scaleAnim.value
    }
}
