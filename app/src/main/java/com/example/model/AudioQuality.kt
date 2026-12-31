package com.example.model

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.example.R

enum class AudioQualityTier {
    HIRES,
    LOSSLESS,
    HQ,
    STANDARD,
}

@Immutable
data class AudioQualityInfo(
    val codecLabel: String,
    val tier: AudioQualityTier,
    val bitrateKbps: Int? = null,
    val sampleRateHz: Int? = null,
    val bitDepth: Int? = null,
    val channels: Int? = null,
) {
    val tierBadge: String?
        get() = when (tier) {
            AudioQualityTier.HIRES -> "HR"
            AudioQualityTier.LOSSLESS -> "SQ"
            AudioQualityTier.HQ -> "HQ"
            AudioQualityTier.STANDARD -> null
        }

    val tierDisplayName: String
        get() = when (tier) {
            AudioQualityTier.HIRES -> "Hi-Res 高解析音訊"
            AudioQualityTier.LOSSLESS -> "SQ 無損音質"
            AudioQualityTier.HQ -> "HQ 高音質"
            AudioQualityTier.STANDARD -> "標準音質"
        }

    @get:StringRes
    val tierDisplayNameRes: Int
        get() = when (tier) {
            AudioQualityTier.HIRES -> R.string.quality_tier_hires
            AudioQualityTier.LOSSLESS -> R.string.quality_tier_lossless
            AudioQualityTier.HQ -> R.string.quality_tier_hq
            AudioQualityTier.STANDARD -> R.string.quality_tier_standard
        }

    fun localizedTierDisplayName(context: Context): String = context.getString(tierDisplayNameRes)

    val channelLabel: String?
        get() = when (channels) {
            1 -> "單聲道 (1 ch)"
            2 -> "立體聲 (2 ch)"
            3 -> "2.1 聲道 (3 ch)"
            4 -> "4.0 聲道 (4 ch)"
            6 -> "5.1 環繞 (6 ch)"
            8 -> "7.1 環繞 (8 ch)"
            null -> null
            else -> if (channels > 0) "$channels 聲道" else null
        }

    fun localizedChannelLabel(context: Context): String? = when (channels) {
        1 -> context.getString(R.string.quality_channel_mono)
        2 -> context.getString(R.string.quality_channel_stereo)
        3 -> context.getString(R.string.quality_channel_2_1)
        4 -> context.getString(R.string.quality_channel_4_0)
        6 -> context.getString(R.string.quality_channel_5_1)
        8 -> context.getString(R.string.quality_channel_7_1)
        null -> null
        else -> if (channels > 0) context.getString(R.string.quality_channel_count, channels) else null
    }

    /**
     * Concise label for song list rows, e.g. "FLAC 24/96", "FLAC", "MP3 320k", "AAC 256k".
     */
    val compactLabel: String
        get() {
            val base = when {
                bitDepth != null && bitDepth > 0 && sampleRateHz != null && sampleRateHz > 0 ->
                    "$codecLabel $bitDepth/${formatSampleRateNumber(sampleRateHz)}"
                bitDepth != null && bitDepth > 0 ->
                    "$codecLabel ${bitDepth}bit"
                sampleRateHz != null && sampleRateHz >= 88_200 ->
                    "$codecLabel ${formatSampleRate(sampleRateHz)}"
                else -> codecLabel
            }
            return if (bitrateKbps != null && bitrateKbps > 0) "$base ${bitrateKbps}k" else base
        }

    /**
     * Detailed label for cover page and library badges, e.g. "FLAC · 24bit/96kHz · 2850kbps" or "MP3 · 320kbps".
     */
    val detailLabel: String
        get() {
            val specs = buildList {
                when {
                    bitDepth != null && bitDepth > 0 && sampleRateHz != null && sampleRateHz > 0 ->
                        add("${bitDepth}bit/${formatSampleRate(sampleRateHz)}")
                    bitDepth != null && bitDepth > 0 ->
                        add("${bitDepth}bit")
                    sampleRateHz != null && sampleRateHz > 0 ->
                        add(formatSampleRate(sampleRateHz))
                }
                if (bitrateKbps != null && bitrateKbps > 0) {
                    add("${bitrateKbps}kbps")
                }
            }
            return if (specs.isEmpty()) codecLabel else "$codecLabel · ${specs.joinToString(" · ")}"
        }

    companion object {
        fun formatSampleRateNumber(hz: Int): String {
            return if (hz >= 1_000_000) {
                val mhz = hz / 1_000_000.0
                if (mhz % 1.0 == 0.0) "${mhz.toInt()}M" else "%.1fM".format(mhz)
            } else {
                val khz = hz / 1000.0
                if (khz % 1.0 == 0.0) khz.toInt().toString() else "%.1f".format(khz)
            }
        }

        fun formatSampleRate(hz: Int): String {
            return if (hz >= 1_000_000) {
                val mhz = hz / 1_000_000.0
                if (mhz % 1.0 == 0.0) "${mhz.toInt()}MHz" else "%.1fMHz".format(mhz)
            } else {
                val khz = hz / 1000.0
                if (khz % 1.0 == 0.0) "${khz.toInt()}kHz" else "%.1fkHz".format(khz)
            }
        }
    }
}

object AudioQualityClassifier {
    private val losslessCodecs = setOf("FLAC", "ALAC", "WAV", "APE", "AIFF", "WV", "TAK", "PCM")
    private val dsdCodecs = setOf("DSD", "DSF", "DFF")

    fun normalizeCodecLabel(rawFormat: String?, displayName: String? = null): String? {
        val candidates = listOfNotNull(
            rawFormat?.trim()?.takeIf { it.isNotEmpty() },
            displayName?.substringAfterLast('.', missingDelimiterValue = "")?.trim()?.takeIf { it.isNotEmpty() },
        )
        for (raw in candidates) {
            val lower = raw.lowercase()
            val mapped = when {
                lower == "flac" || lower.contains("flac") -> "FLAC"
                lower == "alac" || lower.contains("alac") -> "ALAC"
                lower == "dsf" || lower == "dff" || lower == "dsd" || lower.contains("dsd") -> "DSD"
                lower == "wav" || lower == "wave" || lower.contains("x-wav") || lower.contains("/wav") || lower.contains("audio/raw") -> "WAV"
                lower == "aiff" || lower == "aif" || lower.contains("aiff") -> "AIFF"
                lower == "ape" || lower.contains("ape") || lower.contains("monkeys") -> "APE"
                lower == "wv" || lower.contains("wavpack") -> "WV"
                lower == "tak" -> "TAK"
                lower == "opus" || lower.contains("opus") -> "OPUS"
                lower == "ogg" || lower == "oga" || lower.contains("vorbis") || lower.contains("/ogg") -> "OGG"
                lower == "mp3" || lower.contains("mpeg") || lower.contains("mp3") -> "MP3"
                lower == "aac" || lower.contains("aac") || lower.contains("mp4a-latm") -> "AAC"
                lower == "m4a" || lower.contains("mp4") || lower.contains("x-m4a") -> "M4A"
                lower == "wma" || lower.contains("wma") || lower.contains("x-ms-wma") -> "WMA"
                lower == "webm" || lower.contains("webm") -> "WEBM"
                else -> null
            }
            if (mapped != null) return mapped
        }
        return null
    }

    fun classify(
        rawFormat: String?,
        displayName: String? = null,
        bitrateKbps: Int? = null,
        sampleRateHz: Int? = null,
        bitDepth: Int? = null,
        channels: Int? = null,
    ): AudioQualityInfo? {
        val codec = normalizeCodecLabel(rawFormat, displayName) ?: return null
        val cleanBitrate = bitrateKbps?.takeIf { it > 0 }
        val cleanSampleRate = sampleRateHz?.takeIf { it > 0 }
        val cleanBitDepth = bitDepth?.takeIf { it > 0 }
        val cleanChannels = channels?.takeIf { it > 0 }

        val tier = when {
            codec in dsdCodecs -> AudioQualityTier.HIRES
            codec in losslessCodecs && (
                (cleanBitDepth != null && cleanBitDepth > 16) ||
                    (cleanSampleRate != null && cleanSampleRate >= 88_200)
                ) -> AudioQualityTier.HIRES
            codec in losslessCodecs -> AudioQualityTier.LOSSLESS
            codec == "OPUS" && cleanBitrate != null && cleanBitrate >= 160 -> AudioQualityTier.HQ
            cleanBitrate != null && cleanBitrate >= 256 -> AudioQualityTier.HQ
            else -> AudioQualityTier.STANDARD
        }

        return AudioQualityInfo(
            codecLabel = codec,
            tier = tier,
            bitrateKbps = cleanBitrate,
            sampleRateHz = cleanSampleRate,
            bitDepth = cleanBitDepth,
            channels = cleanChannels,
        )
    }

    fun fromTrack(track: TrackItem): AudioQualityInfo? {
        if (track.audioFormat.isBlank()) return null
        return classify(
            rawFormat = track.audioFormat,
            bitrateKbps = track.bitrateKbps.takeIf { it > 0 },
            sampleRateHz = track.sampleRateHz.takeIf { it > 0 },
            bitDepth = track.bitDepth.takeIf { it > 0 },
        )
    }

    fun hasDetailedSpecs(info: AudioQualityInfo?): Boolean {
        if (info == null) return false
        return when (info.tier) {
            AudioQualityTier.HIRES, AudioQualityTier.LOSSLESS ->
                info.sampleRateHz != null &&
                    (info.codecLabel in dsdCodecs || info.bitDepth != null) &&
                    info.bitrateKbps != null
            AudioQualityTier.HQ, AudioQualityTier.STANDARD ->
                info.bitrateKbps != null && info.sampleRateHz != null
        }
    }

    fun hasDetailedSpecs(track: TrackItem): Boolean = hasDetailedSpecs(fromTrack(track))
}
