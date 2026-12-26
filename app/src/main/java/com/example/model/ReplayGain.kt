package com.example.model

import android.content.Context
import com.example.R

import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow

data class ReplayGainInfo(
    val gainDb: Float? = null,
    val peak: Float? = null,
)

object ReplayGainCalculator {
    const val MIN_GAIN_DB = -18f
    const val MAX_GAIN_DB = 12f

    private val gainNumberRegex = Regex("""([+-]?\d+(?:\.\d+)?)""")

    fun parseGainDb(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        val match = gainNumberRegex.find(raw.trim()) ?: return null
        return match.groupValues[1].toFloatOrNull()?.takeIf { it.isFinite() }
    }

    fun parseR128GainDb(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        val q78 = raw.trim().toIntOrNull() ?: return null
        // Opus R128_TRACK_GAIN is Q7.8 dB relative to -23 LUFS; shift +5 dB for -18 LUFS ReplayGain target.
        return (q78 / 256f) + 5f
    }

    fun parsePeak(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        val value = raw.trim().toFloatOrNull() ?: return null
        return if (value.isFinite() && value > 0f) value else null
    }

    /**
     * Computes peak-protected effective gain in dB clamped to [MIN_GAIN_DB]..[MAX_GAIN_DB].
     */
    fun computeEffectiveGainDb(gainDb: Float?, peak: Float?): Float {
        if (gainDb == null || !gainDb.isFinite()) return 0f
        val peakLimited = if (peak != null && peak.isFinite() && peak > 0f) {
            val maxSafeDb = 20f * log10(1f / peak)
            minOf(gainDb, maxSafeDb)
        } else {
            gainDb
        }
        return peakLimited.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
    }

    /**
     * Splits an effective gain (dB) into:
     * - `volume`: linear player volume in 0.05..1.0 (attenuation when gainDb < 0)
     * - `boostMb`: LoudnessEnhancer target gain in milliBels >= 0 (boost when gainDb > 0)
     */
    fun splitGainForPlayback(effectiveGainDb: Float): Pair<Float, Int> {
        return if (!effectiveGainDb.isFinite() || effectiveGainDb == 0f) {
            1f to 0
        } else if (effectiveGainDb < 0f) {
            val linear = 10f.pow(effectiveGainDb / 20f).coerceIn(0.05f, 1f)
            linear to 0
        } else {
            val mb = (effectiveGainDb * 100f).toInt().coerceIn(0, (MAX_GAIN_DB * 100f).toInt())
            1f to mb
        }
    }

    fun formatGainDb(gainDb: Float): String {
        if (!gainDb.isFinite()) return "0.00 dB"
        val normalized = if (abs(gainDb) < 0.005f) 0f else gainDb
        return String.format(Locale.US, "%+.2f dB", normalized).let { formatted ->
            if (normalized == 0f) "0.00 dB" else formatted
        }
    }

    fun formatPeak(peak: Float): String {
        return String.format(Locale.US, "%.4f", peak)
    }

    fun formatCompactStatus(gainDb: Float?, peak: Float?): String {
        if (gainDb == null || !gainDb.isFinite()) return "RG 無標籤"
        val effective = computeEffectiveGainDb(gainDb, peak)
        val limited = abs(effective - gainDb) > 0.05f
        val gainText = formatGainDb(effective)
        return when {
            limited -> "RG $gainText · 限幅"
            peak != null && peak.isFinite() && peak > 0f ->
                "RG $gainText · ${String.format(Locale.US, "%.2f", peak)}"
            else -> "RG $gainText"
        }
    }

    fun formatCompactStatus(context: Context, gainDb: Float?, peak: Float?): String {
        if (gainDb == null || !gainDb.isFinite()) return context.getString(R.string.replay_gain_compact_none)
        val effective = computeEffectiveGainDb(gainDb, peak)
        val limited = abs(effective - gainDb) > 0.05f
        val gainText = formatGainDb(effective)
        return when {
            limited -> context.getString(R.string.replay_gain_compact_limited, gainText)
            peak != null && peak.isFinite() && peak > 0f ->
                "RG $gainText · ${String.format(Locale.US, "%.2f", peak)}"
            else -> "RG $gainText"
        }
    }

    fun formatDetailValue(gainDb: Float?, peak: Float?): String {
        if (gainDb == null || !gainDb.isFinite()) return "無標籤"
        val effective = computeEffectiveGainDb(gainDb, peak)
        val rawText = formatGainDb(gainDb)
        return if (abs(effective - gainDb) > 0.05f) {
            "$rawText（實際 ${formatGainDb(effective)} · 已限幅）"
        } else {
            rawText
        }
    }

    fun formatDetailValue(context: Context, gainDb: Float?, peak: Float?): String {
        if (gainDb == null || !gainDb.isFinite()) return context.getString(R.string.replay_gain_detail_none)
        val effective = computeEffectiveGainDb(gainDb, peak)
        val rawText = formatGainDb(gainDb)
        return if (abs(effective - gainDb) > 0.05f) {
            context.getString(R.string.replay_gain_detail_limited, rawText, formatGainDb(effective))
        } else {
            rawText
        }
    }
}
