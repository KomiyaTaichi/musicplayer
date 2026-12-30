package com.example

import android.content.res.Configuration
import android.view.Surface
import com.example.model.ScreenOrientationMode
import com.example.ui.DampedOrientationStateMachine
import com.example.ui.ScreenTargetOrientation
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DampedOrientationStateMachineTest {

    private val g = 9.81f

    private fun gravityForAngles(
        inPlaneAngleDeg: Double,
        tiltFromFlatDeg: Double,
    ): Triple<Float, Float, Float> {
        val tiltRad = Math.toRadians(tiltFromFlatDeg)
        val planeRad = Math.toRadians(inPlaneAngleDeg)
        val inPlane = (g * sin(tiltRad)).toFloat()
        val z = (g * cos(tiltRad)).toFloat()
        // Matches atan2(-x, y) convention: 0 deg upright, 90 deg right, 180 deg upside-down, 270 deg left
        val x = (-inPlane * sin(planeRad)).toFloat()
        val y = (inPlane * cos(planeRad)).toFloat()
        return Triple(x, y, z)
    }

    private fun feedSteady(
        sm: DampedOrientationStateMachine,
        x: Float,
        y: Float,
        z: Float,
        startMs: Long,
        durationMs: Long,
        stepMs: Long = 50L,
        mode: ScreenOrientationMode = ScreenOrientationMode.FULL_SENSOR,
        systemAutoRotateEnabled: Boolean = true,
        currentTarget: ScreenTargetOrientation = ScreenTargetOrientation.PORTRAIT,
        naturalIsLandscape: Boolean = false,
    ): ScreenTargetOrientation? {
        var t = startMs
        while (t <= startMs + durationMs) {
            val out = sm.onGravitySample(
                rawX = x,
                rawY = y,
                rawZ = z,
                timestampMs = t,
                mode = mode,
                systemAutoRotateEnabled = systemAutoRotateEnabled,
                currentTarget = currentTarget,
                naturalIsLandscape = naturalIsLandscape,
            )
            if (out != null) return out
            t += stepMs
        }
        return null
    }

    @Test
    fun nearlyFlatOrLowTiltSamples_neverTriggerRotation() {
        val sm = DampedOrientationStateMachine()
        // Lying flat on table or tilted only 35 deg (below 45 deg gate) pointing sideways
        val (x, y, z) = gravityForAngles(inPlaneAngleDeg = 270.0, tiltFromFlatDeg = 35.0)
        val result = feedSteady(sm, x, y, z, startMs = 0L, durationMs = 2_000L)
        assertNull("Expected no rotation below 45° tilt from flat", result)
    }

    @Test
    fun diagonalHoldBelow70Degrees_neverTriggersLandscape() {
        val sm = DampedOrientationStateMachine()
        // Rotated 55 deg sideways (diagonal): well inside deadzone (must exceed 70 deg)
        val (x, y, z) = gravityForAngles(inPlaneAngleDeg = 305.0, tiltFromFlatDeg = 80.0)
        val result = feedSteady(sm, x, y, z, startMs = 0L, durationMs = 2_000L)
        assertNull("Expected no rotation at 55° diagonal tilt", result)
    }

    @Test
    fun deliberateSidewaysTilt_triggersOnlyAfterSustainedHoldAndRespectsCooldown() {
        val sm = DampedOrientationStateMachine()
        val (lx, ly, lz) = gravityForAngles(inPlaneAngleDeg = 270.0, tiltFromFlatDeg = 80.0)

        // Short 400ms tilt must NOT trigger yet
        assertNull(feedSteady(sm, lx, ly, lz, startMs = 0L, durationMs = 400L))

        // Holding past 650ms triggers LANDSCAPE
        val switched = feedSteady(sm, lx, ly, lz, startMs = 450L, durationMs = 400L)
        assertEquals(ScreenTargetOrientation.LANDSCAPE, switched)

        // Immediately flipping back inside cooldown window (950ms) must be ignored
        val (px, py, pz) = gravityForAngles(inPlaneAngleDeg = 0.0, tiltFromFlatDeg = 80.0)
        assertNull(
            feedSteady(
                sm,
                px,
                py,
                pz,
                startMs = 900L,
                durationMs = 500L,
                currentTarget = ScreenTargetOrientation.LANDSCAPE,
            )
        )

        // After cooldown and sustained hold, returns to PORTRAIT
        val back = feedSteady(
            sm,
            px,
            py,
            pz,
            startMs = 2_000L,
            durationMs = 1_200L,
            currentTarget = ScreenTargetOrientation.LANDSCAPE,
        )
        assertEquals(ScreenTargetOrientation.PORTRAIT, back)
    }

    @Test
    fun upsideDownRequiresStricterConeAndLongerHold_andSystemModeExcludesUpsideDown() {
        val sm = DampedOrientationStateMachine()
        // 160 deg (20 deg away from upside-down) is outside the +/-15 deg cone
        val (ox, oy, oz) = gravityForAngles(inPlaneAngleDeg = 160.0, tiltFromFlatDeg = 80.0)
        assertNull(feedSteady(sm, ox, oy, oz, startMs = 0L, durationMs = 2_000L))

        // Exactly upside-down in SYSTEM mode (auto-rotate on) is excluded
        val (ux, uy, uz) = gravityForAngles(inPlaneAngleDeg = 180.0, tiltFromFlatDeg = 80.0)
        assertNull(
            feedSteady(
                sm,
                ux,
                uy,
                uz,
                startMs = 2_500L,
                durationMs = 2_000L,
                mode = ScreenOrientationMode.SYSTEM,
                systemAutoRotateEnabled = true,
            )
        )

        // In FULL_SENSOR mode, requires > 1050ms hold
        val sm2 = DampedOrientationStateMachine()
        assertNull(feedSteady(sm2, ux, uy, uz, startMs = 0L, durationMs = 800L))
        assertEquals(
            ScreenTargetOrientation.REVERSE_PORTRAIT,
            feedSteady(sm2, ux, uy, uz, startMs = 850L, durationMs = 400L),
        )
    }

    @Test
    fun resolveCurrentTarget_handlesPortraitPhonesAndNaturalLandscapeTablets() {
        val (phoneLand, phoneNatLand) = DampedOrientationStateMachine.resolveCurrentTarget(
            displayRotation = Surface.ROTATION_90,
            configOrientation = Configuration.ORIENTATION_LANDSCAPE,
        )
        assertEquals(ScreenTargetOrientation.LANDSCAPE, phoneLand)
        assertEquals(false, phoneNatLand)

        val (tabletLand, tabletNatLand) = DampedOrientationStateMachine.resolveCurrentTarget(
            displayRotation = Surface.ROTATION_0,
            configOrientation = Configuration.ORIENTATION_LANDSCAPE,
        )
        assertEquals(ScreenTargetOrientation.LANDSCAPE, tabletLand)
        assertEquals(true, tabletNatLand)
    }

    @Test
    fun shakeOrSystemAutoRotateOff_neverTriggersRotation() {
        val sm = DampedOrientationStateMachine()
        // Strong shake acceleration magnitude > 13 m/s^2
        assertNull(feedSteady(sm, 18f, 0f, 0f, startMs = 0L, durationMs = 1_500L))

        val (lx, ly, lz) = gravityForAngles(inPlaneAngleDeg = 270.0, tiltFromFlatDeg = 85.0)
        assertNull(
            feedSteady(
                sm,
                lx,
                ly,
                lz,
                startMs = 2_000L,
                durationMs = 2_000L,
                mode = ScreenOrientationMode.SYSTEM,
                systemAutoRotateEnabled = false,
            )
        )
    }
}
