package com.example.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.database.ContentObserver
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import android.view.Surface
import com.example.model.ScreenOrientationMode
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

internal enum class ScreenTargetOrientation(val activityInfoOrientation: Int) {
    PORTRAIT(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT),
    LANDSCAPE(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE),
    REVERSE_LANDSCAPE(ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE),
    REVERSE_PORTRAIT(ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT);

    val isLandscape: Boolean
        get() = this == LANDSCAPE || this == REVERSE_LANDSCAPE
}

/**
 * Pure state machine that dampens raw gravity/accelerometer samples so slight hand tilts,
 * lying flat in bed, diagonal holds, and brief wrist jitter never trigger accidental flips.
 */
internal class DampedOrientationStateMachine(
    private val minGravityMag: Float = DEFAULT_MIN_GRAVITY_MAG,
    private val maxGravityMag: Float = DEFAULT_MAX_GRAVITY_MAG,
    private val minTiltFromFlatDeg: Float = DEFAULT_MIN_TILT_FROM_FLAT_DEG,
    private val lowPassAlpha: Float = DEFAULT_LOW_PASS_ALPHA,
    private val cardinalConeHalfDeg: Float = DEFAULT_CARDINAL_CONE_HALF_DEG,
    private val upsideDownConeHalfDeg: Float = DEFAULT_UPSIDE_DOWN_CONE_HALF_DEG,
    private val standardHoldMs: Long = DEFAULT_STANDARD_HOLD_MS,
    private val upsideDownHoldMs: Long = DEFAULT_UPSIDE_DOWN_HOLD_MS,
    private val cooldownMs: Long = DEFAULT_COOLDOWN_MS,
) {
    private var hasFilteredSample = false
    private var filteredX = 0f
    private var filteredY = 0f
    private var filteredZ = 0f
    private var pendingTarget: ScreenTargetOrientation? = null
    private var pendingSinceMs = 0L
    private var lastSwitchMs = Long.MIN_VALUE / 4L

    fun reset() {
        hasFilteredSample = false
        filteredX = 0f
        filteredY = 0f
        filteredZ = 0f
        pendingTarget = null
        pendingSinceMs = 0L
    }

    fun onGravitySample(
        rawX: Float,
        rawY: Float,
        rawZ: Float,
        timestampMs: Long,
        mode: ScreenOrientationMode,
        systemAutoRotateEnabled: Boolean,
        currentTarget: ScreenTargetOrientation,
        naturalIsLandscape: Boolean,
    ): ScreenTargetOrientation? {
        val allowed = allowedTargets(mode, systemAutoRotateEnabled)
        if (allowed.size <= 1) {
            pendingTarget = null
            return null
        }

        // Reject shake, impact, or free-fall readings before feeding the filter.
        val rawMag = sqrt(rawX * rawX + rawY * rawY + rawZ * rawZ)
        if (!rawMag.isFinite() || rawMag < minGravityMag || rawMag > maxGravityMag) {
            pendingTarget = null
            return null
        }

        if (!hasFilteredSample) {
            filteredX = rawX
            filteredY = rawY
            filteredZ = rawZ
            hasFilteredSample = true
        } else {
            filteredX += lowPassAlpha * (rawX - filteredX)
            filteredY += lowPassAlpha * (rawY - filteredY)
            filteredZ += lowPassAlpha * (rawZ - filteredZ)
        }

        val filteredMag = sqrt(filteredX * filteredX + filteredY * filteredY + filteredZ * filteredZ)
        if (filteredMag < minGravityMag) {
            pendingTarget = null
            return null
        }

        // Ignore nearly flat phones (on a table or held face-down/overhead in bed).
        val inPlane = hypot(filteredX.toDouble(), filteredY.toDouble()).toFloat()
        val tiltRatio = (inPlane / filteredMag).coerceIn(0f, 1f)
        val tiltFromFlatDeg = Math.toDegrees(asin(tiltRatio.toDouble())).toFloat()
        if (tiltFromFlatDeg < minTiltFromFlatDeg) {
            pendingTarget = null
            return null
        }

        val angleDeg = normalizeDegrees(Math.toDegrees(atan2(-filteredX.toDouble(), filteredY.toDouble())).toFloat())
        val candidate = mapAngleToTarget(
            angleDeg = angleDeg,
            naturalIsLandscape = naturalIsLandscape,
            cardinalConeHalfDeg = cardinalConeHalfDeg,
            upsideDownConeHalfDeg = upsideDownConeHalfDeg,
        )

        if (candidate == null || candidate !in allowed || candidate == currentTarget) {
            pendingTarget = null
            return null
        }

        if (timestampMs - lastSwitchMs < cooldownMs) {
            pendingTarget = null
            return null
        }

        if (pendingTarget != candidate) {
            pendingTarget = candidate
            pendingSinceMs = timestampMs
            return null
        }

        val requiredHold = if (candidate == ScreenTargetOrientation.REVERSE_PORTRAIT) {
            upsideDownHoldMs
        } else {
            standardHoldMs
        }
        if (timestampMs - pendingSinceMs >= requiredHold) {
            pendingTarget = null
            lastSwitchMs = timestampMs
            return candidate
        }
        return null
    }

    companion object {
        const val DEFAULT_MIN_GRAVITY_MAG = 7.0f
        const val DEFAULT_MAX_GRAVITY_MAG = 13.0f
        const val DEFAULT_MIN_TILT_FROM_FLAT_DEG = 45.0f
        const val DEFAULT_LOW_PASS_ALPHA = 0.16f
        const val DEFAULT_CARDINAL_CONE_HALF_DEG = 20.0f
        const val DEFAULT_UPSIDE_DOWN_CONE_HALF_DEG = 15.0f
        const val DEFAULT_STANDARD_HOLD_MS = 650L
        const val DEFAULT_UPSIDE_DOWN_HOLD_MS = 1050L
        const val DEFAULT_COOLDOWN_MS = 950L

        fun allowedTargets(
            mode: ScreenOrientationMode,
            systemAutoRotateEnabled: Boolean,
        ): Set<ScreenTargetOrientation> = when (mode) {
            ScreenOrientationMode.PORTRAIT -> setOf(ScreenTargetOrientation.PORTRAIT)
            ScreenOrientationMode.LANDSCAPE -> setOf(
                ScreenTargetOrientation.LANDSCAPE,
                ScreenTargetOrientation.REVERSE_LANDSCAPE,
            )
            ScreenOrientationMode.FULL_SENSOR -> setOf(
                ScreenTargetOrientation.PORTRAIT,
                ScreenTargetOrientation.LANDSCAPE,
                ScreenTargetOrientation.REVERSE_LANDSCAPE,
                ScreenTargetOrientation.REVERSE_PORTRAIT,
            )
            ScreenOrientationMode.SYSTEM -> if (systemAutoRotateEnabled) {
                setOf(
                    ScreenTargetOrientation.PORTRAIT,
                    ScreenTargetOrientation.LANDSCAPE,
                    ScreenTargetOrientation.REVERSE_LANDSCAPE,
                )
            } else {
                emptySet()
            }
        }

        internal fun normalizeDegrees(deg: Float): Float {
            var value = deg % 360f
            if (value < 0f) value += 360f
            return value
        }

        internal fun angularDistanceDeg(a: Float, b: Float): Float {
            val diff = abs(normalizeDegrees(a) - normalizeDegrees(b))
            return if (diff > 180f) 360f - diff else diff
        }

        internal fun mapAngleToTarget(
            angleDeg: Float,
            naturalIsLandscape: Boolean,
            cardinalConeHalfDeg: Float = DEFAULT_CARDINAL_CONE_HALF_DEG,
            upsideDownConeHalfDeg: Float = DEFAULT_UPSIDE_DOWN_CONE_HALF_DEG,
        ): ScreenTargetOrientation? {
            val effective = if (naturalIsLandscape) {
                normalizeDegrees(angleDeg + 270f)
            } else {
                normalizeDegrees(angleDeg)
            }
            return when {
                angularDistanceDeg(effective, 0f) <= cardinalConeHalfDeg -> ScreenTargetOrientation.PORTRAIT
                angularDistanceDeg(effective, 270f) <= cardinalConeHalfDeg -> ScreenTargetOrientation.LANDSCAPE
                angularDistanceDeg(effective, 90f) <= cardinalConeHalfDeg -> ScreenTargetOrientation.REVERSE_LANDSCAPE
                angularDistanceDeg(effective, 180f) <= upsideDownConeHalfDeg -> ScreenTargetOrientation.REVERSE_PORTRAIT
                else -> null
            }
        }

        fun resolveCurrentTarget(
            displayRotation: Int,
            configOrientation: Int,
        ): Pair<ScreenTargetOrientation, Boolean> {
            val isLandscapeConfig = configOrientation == Configuration.ORIENTATION_LANDSCAPE
            val rotated90or270 = displayRotation == Surface.ROTATION_90 || displayRotation == Surface.ROTATION_270
            val naturalIsLandscape = if (rotated90or270) !isLandscapeConfig else isLandscapeConfig

            val target = if (!naturalIsLandscape) {
                when (displayRotation) {
                    Surface.ROTATION_90 -> ScreenTargetOrientation.LANDSCAPE
                    Surface.ROTATION_180 -> ScreenTargetOrientation.REVERSE_PORTRAIT
                    Surface.ROTATION_270 -> ScreenTargetOrientation.REVERSE_LANDSCAPE
                    else -> ScreenTargetOrientation.PORTRAIT
                }
            } else {
                when (displayRotation) {
                    Surface.ROTATION_90 -> ScreenTargetOrientation.REVERSE_PORTRAIT
                    Surface.ROTATION_180 -> ScreenTargetOrientation.REVERSE_LANDSCAPE
                    Surface.ROTATION_270 -> ScreenTargetOrientation.PORTRAIT
                    else -> ScreenTargetOrientation.LANDSCAPE
                }
            }
            return target to naturalIsLandscape
        }
    }
}

/**
 * Global activity-level orientation controller with strong hysteresis, flat-phone deadzone,
 * low-pass gravity smoothing, sustained hold debounce, and post-rotation cooldown.
 */
class DampedOrientationController(
    private val activity: Activity,
    private val onRequestAnimatedRotation: ((apply: () -> Unit) -> Unit)? = null,
) : SensorEventListener {

    private val sensorManager = activity.getSystemService(SensorManager::class.java)
    private val displayManager = activity.getSystemService(DisplayManager::class.java)
    private val gravitySensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val stateMachine = DampedOrientationStateMachine()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var mode: ScreenOrientationMode = ScreenOrientationMode.SYSTEM
    private var isStarted = false
    private var isSensorRegistered = false
    private var isObserverRegistered = false
    private var isInMultiWindow = false
    private var currentTarget: ScreenTargetOrientation = ScreenTargetOrientation.PORTRAIT
    private var naturalIsLandscape: Boolean = false

    private val autoRotateObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            reconcile(forceApply = false)
        }
    }

    fun start() {
        if (isStarted) return
        isStarted = true
        isInMultiWindow = activity.isInMultiWindowMode
        registerAutoRotateObserver()
        syncCurrentDisplayOrientation()
        reconcile(forceApply = false)
    }

    fun stop() {
        isStarted = false
        unregisterSensor()
        unregisterAutoRotateObserver()
        stateMachine.reset()
    }

    fun updateMode(newMode: ScreenOrientationMode, forceApply: Boolean = false) {
        val changed = mode != newMode
        mode = newMode
        if (changed) {
            stateMachine.reset()
        }
        reconcile(forceApply = forceApply)
    }

    fun onMultiWindowModeChanged(inMultiWindow: Boolean) {
        isInMultiWindow = inMultiWindow
        reconcile(forceApply = false)
    }

    fun onConfigurationOrDisplayChanged() {
        syncCurrentDisplayOrientation()
    }

    private fun isSystemAutoRotateEnabled(): Boolean = runCatching {
        Settings.System.getInt(activity.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
    }.getOrDefault(false)

    private fun syncCurrentDisplayOrientation() {
        val rotation = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        val (target, natLand) = DampedOrientationStateMachine.resolveCurrentTarget(
            displayRotation = rotation,
            configOrientation = activity.resources.configuration.orientation,
        )
        currentTarget = target
        naturalIsLandscape = natLand
    }

    private fun reconcile(forceApply: Boolean) {
        syncCurrentDisplayOrientation()

        if (isInMultiWindow) {
            unregisterSensor()
            applyActivityOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, forceApply)
            return
        }

        val autoRotate = isSystemAutoRotateEnabled()
        val allowed = DampedOrientationStateMachine.allowedTargets(mode, autoRotate)

        // When no sensor is available on the device, fall back to Android's built-in flags.
        if (gravitySensor == null) {
            unregisterSensor()
            val fallback = when (mode) {
                ScreenOrientationMode.SYSTEM -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                ScreenOrientationMode.FULL_SENSOR -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                ScreenOrientationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                ScreenOrientationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            applyActivityOrientation(fallback, forceApply)
            return
        }

        when {
            mode == ScreenOrientationMode.PORTRAIT -> {
                unregisterSensor()
                currentTarget = ScreenTargetOrientation.PORTRAIT
                applyActivityOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, forceApply)
            }
            allowed.isEmpty() -> {
                // SYSTEM mode with system auto-rotate turned OFF: respect OS rotation lock.
                unregisterSensor()
                applyActivityOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, forceApply)
            }
            else -> {
                // Hold the current allowed orientation instead of handing twitchy switching to OS,
                // or snap into landscape immediately when the user explicitly selects LANDSCAPE.
                val initial = if (currentTarget in allowed) {
                    currentTarget
                } else {
                    allowed.first()
                }
                currentTarget = initial
                applyActivityOrientation(initial.activityInfoOrientation, forceApply)
                if (isStarted && allowed.size > 1) {
                    registerSensor()
                } else {
                    unregisterSensor()
                }
            }
        }
    }

    private fun applyActivityOrientation(target: Int, forceApply: Boolean) {
        val current = activity.requestedOrientation
        if (!forceApply && current == target) return
        val shouldAnimate = !forceApply &&
            isStarted &&
            !isInMultiWindow &&
            onRequestAnimatedRotation != null &&
            target != ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED &&
            willActuallyChangeDisplayOrientation(target)
        if (shouldAnimate) {
            onRequestAnimatedRotation.invoke {
                if (activity.requestedOrientation != target) {
                    activity.requestedOrientation = target
                }
            }
        } else if (forceApply || current != target) {
            activity.requestedOrientation = target
        }
    }

    private fun willActuallyChangeDisplayOrientation(target: Int): Boolean {
        val rotation = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        val (actualTarget, _) = DampedOrientationStateMachine.resolveCurrentTarget(
            displayRotation = rotation,
            configOrientation = activity.resources.configuration.orientation,
        )
        return when (target) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT,
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
            ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE,
            -> target != actualTarget.activityInfoOrientation
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE -> !actualTarget.isLandscape
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED -> false
            else -> true
        }
    }

    private fun registerSensor() {
        val sensor = gravitySensor ?: return
        if (isSensorRegistered) return
        val registered = sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI) == true
        isSensorRegistered = registered
    }

    private fun unregisterSensor() {
        if (!isSensorRegistered) return
        sensorManager?.unregisterListener(this)
        isSensorRegistered = false
    }

    private fun registerAutoRotateObserver() {
        if (isObserverRegistered) return
        runCatching {
            val uri = Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION)
            activity.contentResolver.registerContentObserver(uri, false, autoRotateObserver)
            isObserverRegistered = true
        }
    }

    private fun unregisterAutoRotateObserver() {
        if (!isObserverRegistered) return
        runCatching {
            activity.contentResolver.unregisterContentObserver(autoRotateObserver)
        }
        isObserverRegistered = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!isStarted || isInMultiWindow || event.values.size < 3) return
        val next = stateMachine.onGravitySample(
            rawX = event.values[0],
            rawY = event.values[1],
            rawZ = event.values[2],
            timestampMs = SystemClock.elapsedRealtime(),
            mode = mode,
            systemAutoRotateEnabled = isSystemAutoRotateEnabled(),
            currentTarget = currentTarget,
            naturalIsLandscape = naturalIsLandscape,
        ) ?: return
        currentTarget = next
        applyActivityOrientation(next.activityInfoOrientation, forceApply = false)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
