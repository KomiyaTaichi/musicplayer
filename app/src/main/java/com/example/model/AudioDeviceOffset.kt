package com.example.model

import android.media.AudioDeviceInfo
import androidx.compose.runtime.Immutable
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

enum class AudioOutputCategory {
    BLUETOOTH_HEADSET,
    BLUETOOTH_SPEAKER,
    BLUETOOTH_GENERIC,
    WIRED_HEADSET,
    USB_AUDIO,
    HDMI_AUX,
    SPEAKER,
    OTHER,
}

@Immutable
data class AudioOutputDevice(
    val key: String,
    val name: String,
    val category: AudioOutputCategory,
    val isActive: Boolean = false,
    val isConnected: Boolean = true,
)

@Immutable
data class AudioDeviceOffsetProfile(
    val key: String,
    val name: String,
    val category: AudioOutputCategory,
    val offsetMs: Long,
    val lastConnectedAtMs: Long = 0L,
)

object AudioDeviceOffsetRules {
    const val BUILTIN_SPEAKER_KEY = "speaker:builtin"
    const val STEP_MS = 1L
    const val MEDIUM_STEP_MS = 10L
    const val COARSE_STEP_MS = 50L

    private val SPEAKER_KEYWORDS = listOf(
        "speaker", "soundbar", "homepod", "echo", "jbl", "soundlink",
        "marshall", "boombox", "partybox", "megaboom", "pill", "sonos",
        "car", "auto", "sync", "uconnect", "carplay", "bluetooth audio",
        "音響", "音箱", "喇叭", "音响", "車機", "车机", "車載", "车载",
    )

    private val HEADSET_KEYWORDS = listOf(
        "airpods", "earpods", "buds", "earbud", "earphone", "headphone",
        "headset", "pods", "wh-", "wf-", "wi-", "mdr-", "qc", "momentum",
        "freebuds", "encox", "liberty", "linkbuds", "beats", "bose 700",
        "耳機", "耳机", "頭戴", "头戴", "入耳",
    )

    fun resolveEffectiveLyricOffsetMs(baseOffsetMs: Long, deviceOffsetMs: Long): Long {
        return (baseOffsetMs + deviceOffsetMs).coerceIn(
            LyricVisualStyle.MIN_OFFSET_MS,
            LyricVisualStyle.MAX_OFFSET_MS,
        )
    }

    fun clampOffsetMs(offsetMs: Long): Long {
        return offsetMs.coerceIn(LyricVisualStyle.MIN_OFFSET_MS, LyricVisualStyle.MAX_OFFSET_MS)
    }

    fun isSupportedMusicOutputType(type: Int): Boolean {
        return when (type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_ACCESSORY,
            AudioDeviceInfo.TYPE_HDMI,
            AudioDeviceInfo.TYPE_HDMI_ARC,
            AudioDeviceInfo.TYPE_HDMI_EARC,
            AudioDeviceInfo.TYPE_LINE_ANALOG,
            AudioDeviceInfo.TYPE_LINE_DIGITAL,
            AudioDeviceInfo.TYPE_AUX_LINE,
            AudioDeviceInfo.TYPE_DOCK,
            AudioDeviceInfo.TYPE_DOCK_ANALOG,
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_BLE_BROADCAST,
            -> true
            else -> false
        }
    }

    fun routePriority(type: Int): Int {
        return when (type) {
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_BLE_BROADCAST,
            -> 100
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> 95
            AudioDeviceInfo.TYPE_USB_HEADSET -> 90
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_ACCESSORY,
            -> 85
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            -> 80
            AudioDeviceInfo.TYPE_HDMI_EARC,
            AudioDeviceInfo.TYPE_HDMI_ARC,
            AudioDeviceInfo.TYPE_HDMI,
            AudioDeviceInfo.TYPE_AUX_LINE,
            AudioDeviceInfo.TYPE_LINE_DIGITAL,
            AudioDeviceInfo.TYPE_LINE_ANALOG,
            AudioDeviceInfo.TYPE_DOCK,
            AudioDeviceInfo.TYPE_DOCK_ANALOG,
            -> 70
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> 40
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> 10
            else -> 0
        }
    }

    fun classifyCategory(type: Int, productName: String?): AudioOutputCategory {
        val normName = productName?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> AudioOutputCategory.SPEAKER
            AudioDeviceInfo.TYPE_BLE_SPEAKER -> AudioOutputCategory.BLUETOOTH_SPEAKER
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            -> AudioOutputCategory.BLUETOOTH_HEADSET
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_BROADCAST,
            -> when {
                SPEAKER_KEYWORDS.any { normName.contains(it) } -> AudioOutputCategory.BLUETOOTH_SPEAKER
                HEADSET_KEYWORDS.any { normName.contains(it) } -> AudioOutputCategory.BLUETOOTH_HEADSET
                else -> AudioOutputCategory.BLUETOOTH_GENERIC
            }
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            -> AudioOutputCategory.WIRED_HEADSET
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_ACCESSORY,
            -> AudioOutputCategory.USB_AUDIO
            AudioDeviceInfo.TYPE_HDMI,
            AudioDeviceInfo.TYPE_HDMI_ARC,
            AudioDeviceInfo.TYPE_HDMI_EARC,
            AudioDeviceInfo.TYPE_LINE_ANALOG,
            AudioDeviceInfo.TYPE_LINE_DIGITAL,
            AudioDeviceInfo.TYPE_AUX_LINE,
            AudioDeviceInfo.TYPE_DOCK,
            AudioDeviceInfo.TYPE_DOCK_ANALOG,
            -> AudioOutputCategory.HDMI_AUX
            else -> AudioOutputCategory.OTHER
        }
    }

    fun buildDeviceKey(type: Int, productName: String?, address: String?): String {
        if (type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
            return BUILTIN_SPEAKER_KEY
        }
        val normAddr = address?.trim()?.uppercase(Locale.ROOT).orEmpty()
        val hasUsableAddr = normAddr.isNotEmpty() &&
            normAddr != "00:00:00:00:00:00" &&
            normAddr != "02:00:00:00:00:00"
        val normName = productName?.trim()?.lowercase(Locale.ROOT)?.replace(Regex("\\s+"), " ").orEmpty()

        return when (type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_BLE_BROADCAST,
            -> when {
                hasUsableAddr -> "bt:$normAddr"
                normName.isNotEmpty() -> "bt_name:$type:$normName"
                else -> "bt_type:$type"
            }
            else -> when {
                hasUsableAddr -> "ext:$type:$normAddr"
                normName.isNotEmpty() -> "ext_name:$type:$normName"
                else -> "ext_type:$type"
            }
        }
    }

    fun encodeProfiles(profiles: List<AudioDeviceOffsetProfile>): String {
        val array = JSONArray()
        profiles.forEach { profile ->
            val obj = JSONObject().apply {
                put("key", profile.key)
                put("name", profile.name)
                put("category", profile.category.name)
                put("offsetMs", clampOffsetMs(profile.offsetMs))
                put("lastConnectedAtMs", profile.lastConnectedAtMs)
            }
            array.put(obj)
        }
        return array.toString()
    }

    fun decodeProfiles(rawJson: String?): List<AudioDeviceOffsetProfile> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(rawJson)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val key = obj.optString("key").trim()
                    if (key.isEmpty()) continue
                    val name = obj.optString("name").trim().ifEmpty { key }
                    val category = runCatching {
                        AudioOutputCategory.valueOf(obj.optString("category"))
                    }.getOrDefault(AudioOutputCategory.OTHER)
                    val offsetMs = clampOffsetMs(obj.optLong("offsetMs", 0L))
                    val lastConnectedAtMs = obj.optLong("lastConnectedAtMs", 0L).coerceAtLeast(0L)
                    add(
                        AudioDeviceOffsetProfile(
                            key = key,
                            name = name,
                            category = category,
                            offsetMs = offsetMs,
                            lastConnectedAtMs = lastConnectedAtMs,
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
