package com.example.ui.components

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope

/**
 * Lightweight no-op coordinator that applies orientation changes immediately
 * while relying on ROTATION_ANIMATION_JUMPCUT to suppress sideways spinning.
 */
class OrientationTransitionController {
    var isTransitioning: Boolean = false
        private set

    fun attachScope(scope: CoroutineScope) = Unit

    fun detachScope(scope: CoroutineScope) = Unit

    fun performTransition(applyOrientation: () -> Unit) {
        applyOrientation()
    }

    fun notifyConfigurationChanged() = Unit

    fun resetImmediate(fallbackScope: CoroutineScope) = Unit
}

val LocalOrientationTransitionController =
    staticCompositionLocalOf<OrientationTransitionController?> { null }

fun Modifier.orientationTransitionLayer(
    controller: OrientationTransitionController?,
): Modifier = this

fun Modifier.smoothOrientationTransition(
    isLandscape: Boolean,
    slideOffset: Dp = 0.dp,
    durationMs: Int = 0,
): Modifier = this
