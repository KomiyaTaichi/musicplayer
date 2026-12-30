package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private val ExhaleEasing = CubicBezierEasing(0.4f, 0.0f, 0.85f, 0.35f)
private val BloomEasing = CubicBezierEasing(0.16f, 1.0f, 0.3f, 1.0f)

private const val EXHALE_DURATION_MS = 140
private const val CONFIG_WAIT_TIMEOUT_MS = 180L
private const val POST_CONFIG_SETTLE_MS = 32L
private const val INHALE_DURATION_MS = 360
private const val EXTERNAL_BLOOM_DURATION_MS = 340

/**
 * Coordinates a calm, non-spinning orientation switch:
 * foreground UI gently dissolves & settles onto the continuous ambient backdrop,
 * the OS swaps orientation cleanly without a sideways spin, and the new layout
 * softly blooms back into focus.
 */
class OrientationTransitionController {
    internal val alpha = Animatable(1f)
    internal val scale = Animatable(1f)
    internal val translationYPx = Animatable(0f)

    @Volatile
    var isTransitioning: Boolean = false
        private set

    private var uiScope: CoroutineScope? = null
    private var activeJob: Job? = null
    private var pendingConfigSignal: CompletableDeferred<Unit>? = null
    private var pendingApplyAction: (() -> Unit)? = null

    fun attachScope(scope: CoroutineScope) {
        uiScope = scope
    }

    fun detachScope(scope: CoroutineScope) {
        if (uiScope === scope) {
            uiScope = null
        }
    }

    fun performTransition(
        applyOrientation: () -> Unit,
    ) {
        val scope = uiScope
        if (scope == null) {
            applyOrientation()
            return
        }
        val previousPending = pendingApplyAction
        pendingApplyAction = applyOrientation
        activeJob?.cancel()
        // Never drop an unapplied target if a rapid follow-up request supersedes it.
        if (previousPending != null && previousPending !== applyOrientation) {
            previousPending()
        }

        activeJob = scope.launch {
            isTransitioning = true
            try {
                // Phase 1: Soft exhale without spinning or sliding sideways.
                val exhaleAlpha = launch {
                    alpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = EXHALE_DURATION_MS, easing = ExhaleEasing),
                    )
                }
                val exhaleScale = launch {
                    scale.animateTo(
                        targetValue = 0.955f,
                        animationSpec = tween(durationMillis = EXHALE_DURATION_MS, easing = ExhaleEasing),
                    )
                }
                val exhaleShift = launch {
                    translationYPx.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = EXHALE_DURATION_MS, easing = ExhaleEasing),
                    )
                }
                exhaleAlpha.join()
                exhaleScale.join()
                exhaleShift.join()

                // Phase 2: Perform the actual orientation change while foreground is calm & hidden.
                val signal = CompletableDeferred<Unit>()
                pendingConfigSignal = signal
                val applyNow = pendingApplyAction
                pendingApplyAction = null
                applyNow?.invoke()

                withTimeoutOrNull(CONFIG_WAIT_TIMEOUT_MS) {
                    signal.await()
                }
                pendingConfigSignal = null
                // Give Compose one short frame to measure the new portrait/landscape constraints.
                delay(POST_CONFIG_SETTLE_MS)

                // Phase 3: Gentle bloom back into focus.
                scale.snapTo(0.968f)
                val inhaleAlpha = launch {
                    alpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = INHALE_DURATION_MS, easing = BloomEasing),
                    )
                }
                val inhaleScale = launch {
                    scale.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = INHALE_DURATION_MS + 40, easing = BloomEasing),
                    )
                }
                inhaleAlpha.join()
                inhaleScale.join()
            } finally {
                pendingConfigSignal = null
                pendingApplyAction = null
                withContext(NonCancellable) {
                    if (alpha.value < 0.999f || scale.value != 1f || translationYPx.value != 0f) {
                        alpha.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 180, easing = BloomEasing),
                        )
                        scale.snapTo(1f)
                        translationYPx.snapTo(0f)
                    }
                    isTransitioning = false
                }
            }
        }
    }

    fun notifyConfigurationChanged() {
        pendingConfigSignal?.complete(Unit)
    }

    fun resetImmediate(fallbackScope: CoroutineScope) {
        val unapplied = pendingApplyAction
        pendingApplyAction = null
        pendingConfigSignal?.complete(Unit)
        pendingConfigSignal = null
        activeJob?.cancel()
        activeJob = null
        isTransitioning = false
        unapplied?.invoke()
        (uiScope ?: fallbackScope).launch {
            alpha.snapTo(1f)
            scale.snapTo(1f)
            translationYPx.snapTo(0f)
        }
    }
}

val LocalOrientationTransitionController =
    staticCompositionLocalOf<OrientationTransitionController?> { null }

/**
 * Applies the coordinated orientation exhale/bloom transforms purely on the GPU layer
 * so content dissolves smoothly without triggering extra layout passes.
 */
fun Modifier.orientationTransitionLayer(
    controller: OrientationTransitionController?,
): Modifier = if (controller == null) {
    this
} else {
    this.graphicsLayer {
        alpha = controller.alpha.value
        scaleX = controller.scale.value
        scaleY = controller.scale.value
        translationY = controller.translationYPx.value
    }
}

/**
 * Harmonious fallback fade + gentle scale bloom when orientation changes externally
 * (for example, OS auto-rotate, split-screen resize, or foldable unfold).
 * Automatically stands down while [LocalOrientationTransitionController] is orchestrating
 * a coordinated transition so the two animations never fight or double-dip.
 */
fun Modifier.smoothOrientationTransition(
    isLandscape: Boolean,
    slideOffset: Dp = 0.dp,
    durationMs: Int = EXTERNAL_BLOOM_DURATION_MS,
): Modifier = composed {
    val controller = LocalOrientationTransitionController.current
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { slideOffset.toPx() }
    var previousOrientation by remember { mutableStateOf(isLandscape) }
    val alphaAnim = remember { Animatable(1f) }
    val offsetAnim = remember { Animatable(0f) }
    val scaleAnim = remember { Animatable(1f) }

    val orientationChangedExternally =
        previousOrientation != isLandscape && controller?.isTransitioning != true

    LaunchedEffect(isLandscape) {
        if (previousOrientation != isLandscape) {
            previousOrientation = isLandscape
            if (controller?.isTransitioning == true) {
                alphaAnim.snapTo(1f)
                offsetAnim.snapTo(0f)
                scaleAnim.snapTo(1f)
                return@LaunchedEffect
            }
            alphaAnim.snapTo(0.32f)
            offsetAnim.snapTo(slideOffsetPx * 0.25f)
            scaleAnim.snapTo(0.972f)
            launch {
                alphaAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = durationMs, easing = BloomEasing),
                )
            }
            launch {
                offsetAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = durationMs, easing = BloomEasing),
                )
            }
            launch {
                scaleAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = durationMs + 40, easing = BloomEasing),
                )
            }
        }
    }

    this.graphicsLayer {
        // Avoid the jarring one-frame full-bright flash before LaunchedEffect snaps.
        alpha = if (orientationChangedExternally) 0.32f else alphaAnim.value
        translationY = if (orientationChangedExternally) slideOffsetPx * 0.25f else offsetAnim.value
        val s = if (orientationChangedExternally) 0.972f else scaleAnim.value
        scaleX = s
        scaleY = s
    }
}
