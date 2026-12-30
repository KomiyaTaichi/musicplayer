package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val BloomEasing = CubicBezierEasing(0.16f, 1.0f, 0.3f, 1.0f)

private const val BLOOM_START_ALPHA = 0.26f
private const val BLOOM_START_SCALE = 0.97f
private const val BLOOM_DURATION_MS = 220

/**
 * Triggers orientation changes immediately (zero pre-rotation delay) and plays a fast,
 * harmonious soft-fade + subtle scale bloom as the new layout arrives—no sideways spin,
 * no blank blackout, and no one-frame flash.
 */
class OrientationTransitionController {
    internal val alpha = Animatable(1f)
    internal val scale = Animatable(1f)

    @Volatile
    var isTransitioning: Boolean = false
        private set

    private var uiScope: CoroutineScope? = null
    private var activeJob: Job? = null
    private var awaitingConfigBloom: Boolean = false

    fun attachScope(scope: CoroutineScope) {
        uiScope = scope
    }

    fun detachScope(scope: CoroutineScope) {
        if (uiScope === scope) {
            uiScope = null
        }
    }

    fun performTransition(applyOrientation: () -> Unit) {
        awaitingConfigBloom = true
        // Rotate immediately with zero exhale wait so switching feels responsive.
        applyOrientation()
        // Trigger bloom promptly even if a configuration callback is delayed;
        // notifyConfigurationChanged() will keep it seamless once the new bounds arrive.
        startBloom()
    }

    fun notifyConfigurationChanged() {
        if (awaitingConfigBloom) {
            awaitingConfigBloom = false
            startBloom()
        }
    }

    private fun startBloom() {
        val scope = uiScope ?: return
        activeJob?.cancel()
        activeJob = scope.launch {
            isTransitioning = true
            try {
                alpha.snapTo(BLOOM_START_ALPHA)
                scale.snapTo(BLOOM_START_SCALE)
                val alphaJob = launch {
                    alpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = BLOOM_DURATION_MS, easing = BloomEasing),
                    )
                }
                val scaleJob = launch {
                    scale.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = BLOOM_DURATION_MS, easing = BloomEasing),
                    )
                }
                alphaJob.join()
                scaleJob.join()
            } finally {
                withContext(NonCancellable) {
                    if (alpha.value < 0.999f || scale.value != 1f) {
                        alpha.snapTo(1f)
                        scale.snapTo(1f)
                    }
                    isTransitioning = false
                }
            }
        }
    }

    fun resetImmediate(fallbackScope: CoroutineScope) {
        awaitingConfigBloom = false
        activeJob?.cancel()
        activeJob = null
        isTransitioning = false
        (uiScope ?: fallbackScope).launch {
            alpha.snapTo(1f)
            scale.snapTo(1f)
        }
    }
}

val LocalOrientationTransitionController =
    staticCompositionLocalOf<OrientationTransitionController?> { null }

/**
 * Applies the fast harmonious arrival fade/scale purely on the GPU layer while leaving
 * the underlying ambient aura / cover backdrop completely continuous.
 */
fun Modifier.orientationTransitionLayer(
    controller: OrientationTransitionController?,
): Modifier = if (controller == null) {
    this
} else {
    this.graphicsLayer {
        alpha = controller.alpha.value
        val s = controller.scale.value
        scaleX = s
        scaleY = s
    }
}

/**
 * Harmonious fallback arrival bloom when orientation or viewport class changes externally
 * (OS auto-rotate, split-screen resize, foldable unfold). Stands down automatically while
 * [LocalOrientationTransitionController] is animating so the two never double-fade.
 */
fun Modifier.smoothOrientationTransition(
    isLandscape: Boolean,
    slideOffset: Dp = 0.dp,
    durationMs: Int = BLOOM_DURATION_MS,
): Modifier = composed {
    val controller = LocalOrientationTransitionController.current
    var previousOrientation by remember { mutableStateOf(isLandscape) }
    val alphaAnim = remember { Animatable(1f) }
    val scaleAnim = remember { Animatable(1f) }

    val changedExternally =
        previousOrientation != isLandscape && controller?.isTransitioning != true

    LaunchedEffect(isLandscape) {
        if (previousOrientation != isLandscape) {
            previousOrientation = isLandscape
            if (controller?.isTransitioning == true) {
                alphaAnim.snapTo(1f)
                scaleAnim.snapTo(1f)
                return@LaunchedEffect
            }
            alphaAnim.snapTo(BLOOM_START_ALPHA)
            scaleAnim.snapTo(BLOOM_START_SCALE)
            val alphaJob = launch {
                alphaAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = durationMs, easing = BloomEasing),
                )
            }
            val scaleJob = launch {
                scaleAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = durationMs, easing = BloomEasing),
                )
            }
            alphaJob.join()
            scaleJob.join()
        }
    }

    this.graphicsLayer {
        alpha = if (changedExternally) BLOOM_START_ALPHA else alphaAnim.value
        val s = if (changedExternally) BLOOM_START_SCALE else scaleAnim.value
        scaleX = s
        scaleY = s
    }
}
