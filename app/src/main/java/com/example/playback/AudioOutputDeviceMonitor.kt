package com.example.playback

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.example.R
import com.example.data.AppLanguageManager
import com.example.model.AudioDeviceOffsetRules
import com.example.model.AudioOutputCategory
import com.example.model.AudioOutputDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Observes connected audio output routes (Bluetooth headphones/speakers, LE Audio,
 * USB DAC, wired headset, HDMI/AUX, built-in speaker) using [AudioManager.registerAudioDeviceCallback]
 * with zero dangerous permissions required.
 */
class AudioOutputDeviceMonitor(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val handler = Handler(Looper.getMainLooper())

    private val _connectedDevices = MutableStateFlow<List<AudioOutputDevice>>(emptyList())
    val connectedDevices: StateFlow<List<AudioOutputDevice>> = _connectedDevices.asStateFlow()

    private val _activeDevice = MutableStateFlow(defaultSpeakerDevice())
    val activeDevice: StateFlow<AudioOutputDevice> = _activeDevice.asStateFlow()

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refresh()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refresh()
        }
    }

    init {
        refresh()
        runCatching {
            audioManager?.registerAudioDeviceCallback(callback, handler)
        }
    }

    fun refresh() {
        val manager = audioManager ?: run {
            val fallback = defaultSpeakerDevice().copy(isActive = true)
            _activeDevice.value = fallback
            _connectedDevices.value = listOf(fallback)
            return
        }

        val localized = AppLanguageManager.wrapContext(appContext)
        val rawOutputs = runCatching {
            manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        }.getOrNull().orEmpty()

        data class Candidate(
            val priority: Int,
            val device: AudioOutputDevice,
        )

        val byKey = LinkedHashMap<String, Candidate>()
        for (info in rawOutputs) {
            val type = info.type
            if (!AudioDeviceOffsetRules.isSupportedMusicOutputType(type)) continue
            val rawProductName = info.productName?.toString()?.trim().orEmpty()
            val address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching { info.address }.getOrNull()
            } else {
                null
            }
            val key = AudioDeviceOffsetRules.buildDeviceKey(type, rawProductName, address)
            val category = AudioDeviceOffsetRules.classifyCategory(type, rawProductName)
            val displayName = resolveDisplayName(localized, type, rawProductName, category)
            val priority = AudioDeviceOffsetRules.routePriority(type)
            val existing = byKey[key]
            if (existing == null || priority > existing.priority) {
                byKey[key] = Candidate(
                    priority = priority,
                    device = AudioOutputDevice(
                        key = key,
                        name = displayName,
                        category = category,
                        isActive = false,
                        isConnected = true,
                    ),
                )
            }
        }

        if (byKey.isEmpty()) {
            val fallback = defaultSpeakerDevice().copy(isActive = true)
            _activeDevice.value = fallback
            _connectedDevices.value = listOf(fallback)
            return
        }

        val sorted = byKey.values
            .sortedWith(compareByDescending<Candidate> { it.priority }.thenBy { it.device.name.lowercase() })
        val activeKey = sorted.first().device.key
        val resolvedList = sorted.map { candidate ->
            candidate.device.copy(isActive = candidate.device.key == activeKey)
        }
        _connectedDevices.value = resolvedList
        _activeDevice.value = resolvedList.first()
    }

    fun release() {
        runCatching {
            audioManager?.unregisterAudioDeviceCallback(callback)
        }
    }

    private fun defaultSpeakerDevice(): AudioOutputDevice {
        val localized = AppLanguageManager.wrapContext(appContext)
        return AudioOutputDevice(
            key = AudioDeviceOffsetRules.BUILTIN_SPEAKER_KEY,
            name = localized.getString(R.string.audio_device_builtin_speaker),
            category = AudioOutputCategory.SPEAKER,
            isActive = true,
            isConnected = true,
        )
    }

    private fun resolveDisplayName(
        localized: Context,
        type: Int,
        rawProductName: String,
        category: AudioOutputCategory,
    ): String {
        if (type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
            return localized.getString(R.string.audio_device_builtin_speaker)
        }
        val clean = rawProductName.trim()
        val isGenericModel = clean.isEmpty() ||
            clean.equals(Build.MODEL, ignoreCase = true) ||
            clean.equals(Build.DEVICE, ignoreCase = true)
        if (!isGenericModel) return clean
        return when (category) {
            AudioOutputCategory.BLUETOOTH_HEADSET -> localized.getString(R.string.audio_device_bt_headset)
            AudioOutputCategory.BLUETOOTH_SPEAKER -> localized.getString(R.string.audio_device_bt_speaker)
            AudioOutputCategory.BLUETOOTH_GENERIC -> localized.getString(R.string.audio_device_bt_generic)
            AudioOutputCategory.WIRED_HEADSET -> localized.getString(R.string.audio_device_wired_headset)
            AudioOutputCategory.USB_AUDIO -> localized.getString(R.string.audio_device_usb_audio)
            AudioOutputCategory.HDMI_AUX -> localized.getString(R.string.audio_device_hdmi_aux)
            AudioOutputCategory.SPEAKER -> localized.getString(R.string.audio_device_builtin_speaker)
            AudioOutputCategory.OTHER -> localized.getString(R.string.audio_device_other)
        }
    }
}
