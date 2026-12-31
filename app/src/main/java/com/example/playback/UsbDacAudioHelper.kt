package com.example.playback

import android.content.Context
import android.media.AudioAttributes as PlatformAudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.media3.common.C
import com.example.model.AudioOutputFormatter
import com.example.model.AudioOutputMode
import com.example.model.AudioOutputRuntimeStatus

/**
 * Result of applying the user's [AudioOutputMode] against the currently attached audio outputs.
 */
data class UsbDacApplyResult(
    val runtimeStatus: AudioOutputRuntimeStatus,
    val preferredUsbDevice: AudioDeviceInfo?,
    val usbConnected: Boolean,
    val usbDeviceName: String?,
    val bitPerfectActive: Boolean,
    val bitPerfectSampleRateHz: Int = 0,
    val bitPerfectEncoding: Int = C.ENCODING_INVALID,
    val bitPerfectBypassedForInstrumental: Boolean = false,
)

/**
 * Manages USB DAC detection, routing, and optional Android 14+ (API 34+) bit-perfect mixer
 * attributes without requiring a custom userspace USB driver or dangerous permissions.
 */
class UsbDacAudioHelper(context: Context) {

    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var lastConfiguredUsbDevice: AudioDeviceInfo? = null
    private var lastConfiguredMixerKey: UsbMixerConfigKey? = null
    private var hasConfiguredBitPerfectAttrs: Boolean = false

    private val musicPlatformAttributes: PlatformAudioAttributes =
        PlatformAudioAttributes.Builder()
            .setUsage(PlatformAudioAttributes.USAGE_MEDIA)
            .setContentType(PlatformAudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

    fun findConnectedUsbOutput(): AudioDeviceInfo? {
        val manager = audioManager ?: return null
        val outputs = runCatching {
            manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        }.getOrNull().orEmpty()
        return outputs.firstOrNull { isUsbOutputDevice(it.type) }
    }

    fun applyMode(
        mode: AudioOutputMode,
        inputSampleRateHz: Int,
        inputChannelCount: Int,
        inputPcmEncoding: Int,
        forceAllowMixing: Boolean = false,
    ): UsbDacApplyResult {
        val usbDevice = findConnectedUsbOutput()
        val usbName = usbDevice?.productName?.toString()?.trim()?.takeIf { it.isNotEmpty() }

        if (mode != AudioOutputMode.USB_DAC_BIT_PERFECT) {
            clearBitPerfectIfNeeded()
            val status = when (mode) {
                AudioOutputMode.STANDARD -> AudioOutputRuntimeStatus.STANDARD_PCM
                AudioOutputMode.HIGH_PRECISION_FLOAT -> AudioOutputRuntimeStatus.FLOAT_PRECISION
                AudioOutputMode.USB_DAC_BIT_PERFECT -> AudioOutputRuntimeStatus.USB_WAITING_DEVICE
            }
            return UsbDacApplyResult(
                runtimeStatus = status,
                preferredUsbDevice = null,
                usbConnected = usbDevice != null,
                usbDeviceName = usbName,
                bitPerfectActive = false,
            )
        }

        if (usbDevice == null) {
            clearBitPerfectIfNeeded()
            return UsbDacApplyResult(
                runtimeStatus = AudioOutputRuntimeStatus.USB_WAITING_DEVICE,
                preferredUsbDevice = null,
                usbConnected = false,
                usbDeviceName = null,
                bitPerfectActive = false,
            )
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return UsbDacApplyResult(
                runtimeStatus = AudioOutputRuntimeStatus.USB_FLOAT_FALLBACK_API_LEGACY,
                preferredUsbDevice = usbDevice,
                usbConnected = true,
                usbDeviceName = usbName,
                bitPerfectActive = false,
            )
        }

        if (forceAllowMixing) {
            // Dual-stream Original/Instrumental crossfade requires software mixing; keep the USB DAC
            // as preferred output in 32-bit Float mode so mismatched sample rates/bit depths mix safely.
            clearBitPerfectIfNeeded()
            return UsbDacApplyResult(
                runtimeStatus = AudioOutputRuntimeStatus.USB_FLOAT_FALLBACK_UNSUPPORTED,
                preferredUsbDevice = usbDevice,
                usbConnected = true,
                usbDeviceName = usbName,
                bitPerfectActive = false,
                bitPerfectBypassedForInstrumental = true,
            )
        }

        val bitPerfectResult = tryConfigureBitPerfectApi34(
            usbDevice = usbDevice,
            usbName = usbName,
            inputSampleRateHz = inputSampleRateHz,
            inputChannelCount = inputChannelCount,
            inputPcmEncoding = inputPcmEncoding,
        )
        return bitPerfectResult ?: UsbDacApplyResult(
            runtimeStatus = AudioOutputRuntimeStatus.USB_FLOAT_FALLBACK_UNSUPPORTED,
            preferredUsbDevice = usbDevice,
            usbConnected = true,
            usbDeviceName = usbName,
            bitPerfectActive = false,
        )
    }

    fun clearBitPerfectIfNeeded() {
        val manager = audioManager ?: return
        val prevDevice = lastConfiguredUsbDevice
        if (hasConfiguredBitPerfectAttrs && prevDevice != null &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        ) {
            clearBitPerfectApi34(manager, prevDevice)
        }
        lastConfiguredUsbDevice = null
        lastConfiguredMixerKey = null
        hasConfiguredBitPerfectAttrs = false
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun tryConfigureBitPerfectApi34(
        usbDevice: AudioDeviceInfo,
        usbName: String?,
        inputSampleRateHz: Int,
        inputChannelCount: Int,
        inputPcmEncoding: Int,
    ): UsbDacApplyResult? {
        val manager = audioManager ?: return null
        val supported = runCatching {
            manager.getSupportedMixerAttributes(usbDevice)
        }.onFailure { err ->
            Log.w(TAG, "getSupportedMixerAttributes failed for USB device", err)
        }.getOrNull().orEmpty()

        val bitPerfectCandidates = supported.filter {
            it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
        }
        if (bitPerfectCandidates.isEmpty()) {
            clearBitPerfectIfNeeded()
            return null
        }

        val bestAttrs = bitPerfectCandidates.maxByOrNull { attrs ->
            val format = attrs.format
            AudioOutputFormatter.scoreMixerCandidate(
                candidateSampleRate = format.sampleRate,
                candidateChannelCount = format.channelCount,
                candidateEncoding = platformEncodingToMedia3(format.encoding),
                preferredSampleRate = inputSampleRateHz,
                preferredChannelCount = inputChannelCount,
                preferredEncoding = inputPcmEncoding,
            )
        } ?: return null

        val chosenFormat = bestAttrs.format
        val targetConfig = UsbMixerConfigKey(
            deviceId = usbDevice.id,
            sampleRateHz = chosenFormat.sampleRate,
            channelCount = chosenFormat.channelCount,
            encoding = chosenFormat.encoding,
            mixerBehavior = bestAttrs.mixerBehavior,
        )
        if (!shouldReapplyMixerAttributes(hasConfiguredBitPerfectAttrs, lastConfiguredMixerKey, targetConfig)) {
            return UsbDacApplyResult(
                runtimeStatus = AudioOutputRuntimeStatus.USB_BIT_PERFECT_ACTIVE,
                preferredUsbDevice = usbDevice,
                usbConnected = true,
                usbDeviceName = usbName,
                bitPerfectActive = true,
                bitPerfectSampleRateHz = chosenFormat.sampleRate,
                bitPerfectEncoding = platformEncodingToMedia3(chosenFormat.encoding),
            )
        }

        val applied = runCatching {
            manager.setPreferredMixerAttributes(musicPlatformAttributes, usbDevice, bestAttrs)
        }.onFailure { err ->
            Log.w(TAG, "setPreferredMixerAttributes failed for USB device", err)
        }.getOrDefault(false)

        if (!applied) {
            clearBitPerfectIfNeeded()
            return null
        }

        val previousUsbDevice = lastConfiguredUsbDevice
        if (previousUsbDevice != null && previousUsbDevice.id != usbDevice.id) {
            clearBitPerfectApi34(manager, previousUsbDevice)
        }
        lastConfiguredUsbDevice = usbDevice
        lastConfiguredMixerKey = targetConfig
        hasConfiguredBitPerfectAttrs = true
        return UsbDacApplyResult(
            runtimeStatus = AudioOutputRuntimeStatus.USB_BIT_PERFECT_ACTIVE,
            preferredUsbDevice = usbDevice,
            usbConnected = true,
            usbDeviceName = usbName,
            bitPerfectActive = true,
            bitPerfectSampleRateHz = chosenFormat.sampleRate,
            bitPerfectEncoding = platformEncodingToMedia3(chosenFormat.encoding),
        )
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun clearBitPerfectApi34(manager: AudioManager, device: AudioDeviceInfo) {
        runCatching {
            manager.clearPreferredMixerAttributes(musicPlatformAttributes, device)
        }.onFailure { err ->
            Log.w(TAG, "clearPreferredMixerAttributes failed", err)
        }
    }

    private fun isUsbOutputDevice(type: Int): Boolean {
        return type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            type == AudioDeviceInfo.TYPE_USB_ACCESSORY
    }

    private fun platformEncodingToMedia3(encoding: Int): Int {
        return when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> C.ENCODING_PCM_FLOAT
            AudioFormat.ENCODING_PCM_32BIT -> C.ENCODING_PCM_32BIT
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> C.ENCODING_PCM_24BIT
            AudioFormat.ENCODING_PCM_16BIT -> C.ENCODING_PCM_16BIT
            AudioFormat.ENCODING_PCM_8BIT -> C.ENCODING_PCM_8BIT
            else -> C.ENCODING_INVALID
        }
    }

    companion object {
        private const val TAG = "UsbDacAudioHelper"

        internal fun shouldReapplyMixerAttributes(
            hasConfigured: Boolean,
            current: UsbMixerConfigKey?,
            target: UsbMixerConfigKey,
        ): Boolean = !hasConfigured || current != target
    }
}

internal data class UsbMixerConfigKey(
    val deviceId: Int,
    val sampleRateHz: Int,
    val channelCount: Int,
    val encoding: Int,
    val mixerBehavior: Int,
)
