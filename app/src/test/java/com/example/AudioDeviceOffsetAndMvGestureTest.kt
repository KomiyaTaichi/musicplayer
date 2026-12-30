package com.example

import android.media.AudioDeviceInfo
import com.example.model.AudioDeviceOffsetProfile
import com.example.model.AudioDeviceOffsetRules
import com.example.model.AudioOutputCategory
import com.example.model.LyricVisualStyle
import com.example.ui.components.MV_MIN_WINDOW_BRIGHTNESS
import com.example.ui.components.MvVerticalDragZone
import com.example.ui.components.computeMvVerticalAdjustValue
import com.example.ui.components.resolveMvTopReservedPx
import com.example.ui.components.resolveMvVerticalDragZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AudioDeviceOffsetAndMvGestureTest {

    @Test
    fun resolveMvVerticalDragZone_splitsLeftBrightnessAndRightVolume() {
        assertEquals(MvVerticalDragZone.LEFT_BRIGHTNESS, resolveMvVerticalDragZone(0f, 1000f))
        assertEquals(MvVerticalDragZone.LEFT_BRIGHTNESS, resolveMvVerticalDragZone(499f, 1000f))
        assertEquals(MvVerticalDragZone.RIGHT_VOLUME, resolveMvVerticalDragZone(500f, 1000f))
        assertEquals(MvVerticalDragZone.RIGHT_VOLUME, resolveMvVerticalDragZone(980f, 1000f))
    }

    @Test
    fun computeMvVerticalAdjustValue_upIncreasesDownDecreasesAndClamps() {
        val brighter = computeMvVerticalAdjustValue(
            startValue = 0.4f,
            totalDeltaY = -100f,
            travelPx = 200f,
            minValue = MV_MIN_WINDOW_BRIGHTNESS,
            maxValue = 1f,
        )
        assertTrue(brighter > 0.85f && brighter < 0.92f)

        val darkerClamped = computeMvVerticalAdjustValue(
            startValue = 0.2f,
            totalDeltaY = 400f,
            travelPx = 200f,
            minValue = MV_MIN_WINDOW_BRIGHTNESS,
            maxValue = 1f,
        )
        assertEquals(MV_MIN_WINDOW_BRIGHTNESS, darkerClamped, 0.0001f)

        val volumeUpClamped = computeMvVerticalAdjustValue(
            startValue = 0.75f,
            totalDeltaY = -500f,
            travelPx = 250f,
        )
        assertEquals(1f, volumeUpClamped, 0.0001f)
    }

    @Test
    fun resolveEffectiveLyricOffsetMs_addsAndClamps() {
        assertEquals(-250L, AudioDeviceOffsetRules.resolveEffectiveLyricOffsetMs(baseOffsetMs = -50L, deviceOffsetMs = -200L))
        assertEquals(50L, AudioDeviceOffsetRules.resolveEffectiveLyricOffsetMs(baseOffsetMs = 200L, deviceOffsetMs = -150L))
        assertEquals(
            LyricVisualStyle.MIN_OFFSET_MS,
            AudioDeviceOffsetRules.resolveEffectiveLyricOffsetMs(baseOffsetMs = -4000L, deviceOffsetMs = -2500L),
        )
        assertEquals(
            LyricVisualStyle.MAX_OFFSET_MS,
            AudioDeviceOffsetRules.resolveEffectiveLyricOffsetMs(baseOffsetMs = 4500L, deviceOffsetMs = 1500L),
        )
    }

    @Test
    fun deviceClassificationAndKeys_distinguishBluetoothHeadsetsSpeakersAndBuiltIn() {
        assertEquals(
            AudioDeviceOffsetRules.BUILTIN_SPEAKER_KEY,
            AudioDeviceOffsetRules.buildDeviceKey(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, "Pixel", ""),
        )
        assertEquals(
            "bt:AA:BB:CC:DD:EE:FF",
            AudioDeviceOffsetRules.buildDeviceKey(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "AirPods Pro", "aa:bb:cc:dd:ee:ff"),
        )
        assertEquals(
            AudioOutputCategory.BLUETOOTH_HEADSET,
            AudioDeviceOffsetRules.classifyCategory(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "WH-1000XM5"),
        )
        assertEquals(
            AudioOutputCategory.BLUETOOTH_SPEAKER,
            AudioDeviceOffsetRules.classifyCategory(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "JBL Flip 6 Speaker"),
        )
        assertEquals(
            AudioOutputCategory.WIRED_HEADSET,
            AudioDeviceOffsetRules.classifyCategory(AudioDeviceInfo.TYPE_WIRED_HEADSET, "Headset"),
        )
        assertEquals(
            AudioOutputCategory.USB_AUDIO,
            AudioDeviceOffsetRules.classifyCategory(AudioDeviceInfo.TYPE_USB_HEADSET, "USB DAC"),
        )
    }

    @Test
    fun encodeAndDecodeProfiles_roundTripsWithOneMsPrecision() {
        assertEquals(1L, AudioDeviceOffsetRules.STEP_MS)
        assertEquals(-183L, AudioDeviceOffsetRules.resolveEffectiveLyricOffsetMs(baseOffsetMs = -20L, deviceOffsetMs = -163L))
        val original = listOf(
            AudioDeviceOffsetProfile(
                key = "bt:11:22:33:44:55:66",
                name = "Sony WF-1000XM5",
                category = AudioOutputCategory.BLUETOOTH_HEADSET,
                offsetMs = -217L,
                lastConnectedAtMs = 1_700_000_000_000L,
            ),
            AudioDeviceOffsetProfile(
                key = "bt:AA:BB:CC:11:22:33",
                name = "Marshall Stanmore III",
                category = AudioOutputCategory.BLUETOOTH_SPEAKER,
                offsetMs = 37L,
                lastConnectedAtMs = 1_700_000_100_000L,
            ),
        )
        val encoded = AudioDeviceOffsetRules.encodeProfiles(original)
        val decoded = AudioDeviceOffsetRules.decodeProfiles(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun resolveMvTopReservedPx_usesCutoutDirectlyInPortraitAndFallbackOtherwise() {
        // Portrait notch / punch-hole: reuse exact cutout top inset, no extra margin added.
        assertEquals(
            84f,
            resolveMvTopReservedPx(
                isPortrait = true,
                cutoutTopPx = 84,
                statusBarTopPx = 104,
                fallbackMarginPx = 132f,
                extraPaddingPx = 24f,
            ),
            0.001f,
        )
        // Portrait without cutout: keep fallback pull-down strip.
        assertEquals(
            132f,
            resolveMvTopReservedPx(
                isPortrait = true,
                cutoutTopPx = 0,
                statusBarTopPx = 72,
                fallbackMarginPx = 132f,
                extraPaddingPx = 24f,
            ),
            0.001f,
        )
        // Landscape: keep fallback/status bar pull-down strip even if a cutout inset is reported.
        assertEquals(
            132f,
            resolveMvTopReservedPx(
                isPortrait = false,
                cutoutTopPx = 84,
                statusBarTopPx = 72,
                fallbackMarginPx = 132f,
                extraPaddingPx = 24f,
            ),
            0.001f,
        )
    }
}
