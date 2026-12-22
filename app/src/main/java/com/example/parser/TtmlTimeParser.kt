package com.example.parser

import kotlin.math.roundToLong

/**
 * Parses W3C TTML time expressions into milliseconds.
 *
 * Supported formats:
 * - Clock time: `HH:MM:SS.mmm`, `HH:MM:SS`, `MM:SS.mmm`, `MM:SS`, `SS.mmm`
 * - Frames suffix: `HH:MM:SS:FF` (uses [frameRate], defaults to 30fps)
 * - Offset time: `12.5s`, `500ms`, `1.2m`, `0.5h`, `25f`, `1000t` (uses [tickRate])
 */
object TtmlTimeParser {

    private val offsetPattern = Regex("""^([+-]?\d+(?:\.\d+)?)(ms|h|m|s|f|t)$""", RegexOption.IGNORE_CASE)

    fun parseToMillis(
        raw: String?,
        tickRate: Double = 1.0,
        frameRate: Double = 30.0,
    ): Long? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null

        // Offset time expressions (e.g., 1.25s, 450ms, 2m, 1000t)
        val offsetMatch = offsetPattern.matchEntire(value)
        if (offsetMatch != null) {
            val number = offsetMatch.groupValues[1].toDoubleOrNull() ?: return null
            val unit = offsetMatch.groupValues[2].lowercase()
            val millis = when (unit) {
                "ms" -> number
                "s" -> number * 1000.0
                "m" -> number * 60_000.0
                "h" -> number * 3_600_000.0
                "f" -> if (frameRate > 0) (number / frameRate) * 1000.0 else 0.0
                "t" -> if (tickRate > 0) (number / tickRate) * 1000.0 else 0.0
                else -> return null
            }
            return millis.roundToLong().coerceAtLeast(0L)
        }

        // Clock time expressions (colon-separated)
        if (value.contains(':')) {
            val parts = value.split(':')
            return when (parts.size) {
                2 -> {
                    val minutes = parts[0].toDoubleOrNull() ?: return null
                    val seconds = parts[1].toDoubleOrNull() ?: return null
                    ((minutes * 60.0 + seconds) * 1000.0).roundToLong().coerceAtLeast(0L)
                }
                3 -> {
                    val hours = parts[0].toDoubleOrNull() ?: return null
                    val minutes = parts[1].toDoubleOrNull() ?: return null
                    val seconds = parts[2].toDoubleOrNull() ?: return null
                    ((hours * 3600.0 + minutes * 60.0 + seconds) * 1000.0).roundToLong().coerceAtLeast(0L)
                }
                4 -> {
                    val hours = parts[0].toDoubleOrNull() ?: return null
                    val minutes = parts[1].toDoubleOrNull() ?: return null
                    val seconds = parts[2].toDoubleOrNull() ?: return null
                    val frames = parts[3].toDoubleOrNull() ?: return null
                    val frameSec = if (frameRate > 0) frames / frameRate else 0.0
                    ((hours * 3600.0 + minutes * 60.0 + seconds + frameSec) * 1000.0)
                        .roundToLong()
                        .coerceAtLeast(0L)
                }
                else -> null
            }
        }

        // Bare numeric value treated as seconds
        val seconds = value.toDoubleOrNull() ?: return null
        return (seconds * 1000.0).roundToLong().coerceAtLeast(0L)
    }

    fun formatTimestamp(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val totalSeconds = safe / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return "%d:%02d".format(minutes, seconds)
    }

    fun formatTtmlTimestamp(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val minutes = (safe / 60_000L)
        val seconds = (safe % 60_000L) / 1000L
        val millis = safe % 1000L
        return "%02d:%02d.%03d".format(minutes, seconds, millis)
    }
}
