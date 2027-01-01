package com.example.model

import androidx.compose.runtime.Immutable
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Global typography source selected in Global Settings.
 */
enum class GlobalFontMode {
    DEFAULT,
    SYSTEM_SANS,
    SYSTEM_SERIF,
    SYSTEM_MONOSPACE,
    CUSTOM,
}

/**
 * Variable font `wght` axis range parsed from the SFNT `fvar` table.
 */
@Immutable
data class FontWeightAxis(
    val min: Float = GlobalFontConfig.MIN_FONT_WEIGHT.toFloat(),
    val defaultValue: Float = GlobalFontConfig.DEFAULT_FONT_WEIGHT.toFloat(),
    val max: Float = GlobalFontConfig.MAX_FONT_WEIGHT.toFloat(),
)

/**
 * Persisted global font and weight configuration applied across the app via [com.example.ui.theme.YunmuTheme].
 */
@Immutable
data class GlobalFontConfig(
    val mode: GlobalFontMode = GlobalFontMode.DEFAULT,
    val weight: Int = DEFAULT_FONT_WEIGHT,
    val customFontName: String? = null,
    val customFontPath: String? = null,
    val customFontIsVariable: Boolean = false,
    val customFontWghtMin: Float = MIN_FONT_WEIGHT.toFloat(),
    val customFontWghtDefault: Float = DEFAULT_FONT_WEIGHT.toFloat(),
    val customFontWghtMax: Float = MAX_FONT_WEIGHT.toFloat(),
) {
    val hasCustomFont: Boolean
        get() = !customFontPath.isNullOrBlank()

    val effectiveMinWeight: Int
        get() = if (mode == GlobalFontMode.CUSTOM && customFontIsVariable) {
            ceil(customFontWghtMin).toInt().coerceIn(MIN_FONT_WEIGHT, MAX_FONT_WEIGHT - 1)
        } else {
            MIN_FONT_WEIGHT
        }

    val effectiveMaxWeight: Int
        get() = if (mode == GlobalFontMode.CUSTOM && customFontIsVariable) {
            floor(customFontWghtMax).toInt().coerceIn(effectiveMinWeight + 1, MAX_FONT_WEIGHT)
        } else {
            MAX_FONT_WEIGHT
        }

    val effectiveDefaultWeight: Int
        get() = if (mode == GlobalFontMode.CUSTOM && customFontIsVariable) {
            customFontWghtDefault.roundToInt().coerceIn(effectiveMinWeight, effectiveMaxWeight)
        } else {
            DEFAULT_FONT_WEIGHT
        }

    val clampedWeight: Int
        get() = weight.coerceIn(effectiveMinWeight, effectiveMaxWeight)

    companion object {
        const val MIN_FONT_WEIGHT = 100
        const val MAX_FONT_WEIGHT = 900
        const val DEFAULT_FONT_WEIGHT = 400
    }
}
