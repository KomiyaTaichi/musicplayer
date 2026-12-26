package com.example.model

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.example.R
import com.example.ui.theme.AuroraCyan
import com.example.ui.theme.AuroraViolet
import com.example.ui.theme.CoverPaletteExtractor
import com.example.ui.theme.ExtractedCoverColors
import com.example.ui.theme.MintEmerald
import com.example.ui.theme.RoseMagenta
import com.example.ui.theme.SoftIvory
import com.example.ui.theme.WarmAmber

@Immutable
data class LyricThemePalette(
    val id: LyricPresetId,
    val labelZh: String,
    val activeStart: Color,
    val activeEnd: Color,
    val rubyColor: Color,
    val translationColor: Color,
    val inactiveColor: Color,
    val glowColor: Color,
    val sweepAccentColor: Color = activeStart,
    @param:StringRes val labelRes: Int = R.string.style_preset_cover_dynamic_short,
)

object LyricStylePresets {
    private val coverDynamicFallback = LyricThemePalette(
        id = LyricPresetId.COVER_DYNAMIC,
        labelZh = "封面流光",
        activeStart = AuroraCyan,
        activeEnd = SoftIvory,
        rubyColor = Color(0xFFB3F3F5),
        translationColor = Color(0xFFC8D0E2),
        inactiveColor = Color(0x66DCE3F2),
        glowColor = AuroraCyan,
    )

    val all: List<LyricThemePalette> = listOf(
        coverDynamicFallback,
        LyricThemePalette(
            id = LyricPresetId.AURORA_CYAN,
            labelZh = "極光青藍",
            activeStart = AuroraCyan,
            activeEnd = MintEmerald,
            rubyColor = Color(0xFFB3F3F5),
            translationColor = Color(0xFFC2CADC),
            inactiveColor = Color(0x66DCE3F2),
            glowColor = AuroraCyan,
            labelRes = R.string.style_preset_aurora_cyan,
        ),
        LyricThemePalette(
            id = LyricPresetId.MIDNIGHT_MAGENTA,
            labelZh = "霓虹紫莓",
            activeStart = RoseMagenta,
            activeEnd = AuroraViolet,
            rubyColor = Color(0xFFFFC1D8),
            translationColor = Color(0xFFD5CBE6),
            inactiveColor = Color(0x66E6D8EA),
            glowColor = RoseMagenta,
            labelRes = R.string.style_preset_midnight_magenta,
        ),
        LyricThemePalette(
            id = LyricPresetId.WARM_VINYL,
            labelZh = "暖金黑膠",
            activeStart = WarmAmber,
            activeEnd = Color(0xFFFFE4A3),
            rubyColor = Color(0xFFFFDFB5),
            translationColor = Color(0xFFDCD3C5),
            inactiveColor = Color(0x66ECE2D3),
            glowColor = WarmAmber,
            labelRes = R.string.style_preset_warm_vinyl,
        ),
        LyricThemePalette(
            id = LyricPresetId.PURE_FROST,
            labelZh = "琉璃霧白",
            activeStart = Color.White,
            activeEnd = SoftIvory,
            rubyColor = Color(0xE0E5ECFA),
            translationColor = Color(0xB8C7D0E4),
            inactiveColor = Color(0x52DCE3F2),
            glowColor = Color(0xFFAEC4FF),
            labelRes = R.string.style_preset_pure_frost,
        ),
    )

    fun byId(id: LyricPresetId): LyricThemePalette = all.firstOrNull { it.id == id } ?: all.first()

    /**
     * Resolves the effective lyric palette: when [LyricPresetId.COVER_DYNAMIC] is selected and
     * [coverColors] have been extracted, returns a high-contrast adaptive palette matched to the cover.
     * In light mode ([isDark] == false), deepens active/ruby/glow colors so lyrics remain crisp against bright backdrops.
     */
    fun resolve(
        id: LyricPresetId,
        coverColors: ExtractedCoverColors?,
        isDark: Boolean = true,
    ): LyricThemePalette {
        val base = if (id == LyricPresetId.COVER_DYNAMIC && coverColors != null) {
            LyricThemePalette(
                id = LyricPresetId.COVER_DYNAMIC,
                labelZh = "封面流光",
                activeStart = coverColors.readableLyricAccent,
                activeEnd = coverColors.readableLyricEnd,
                rubyColor = coverColors.readableRubyTint,
                translationColor = Color(0xFFD0D7E6),
                inactiveColor = Color(0x6ADFE6F4),
                glowColor = coverColors.readableGlow,
                sweepAccentColor = CoverPaletteExtractor.ensureVibrantSweepColor(
                    baseColor = coverColors.vividPrimary,
                    isDark = isDark,
                ),
            )
        } else {
            val preset = byId(id)
            preset.copy(
                sweepAccentColor = CoverPaletteExtractor.ensureVibrantSweepColor(
                    baseColor = preset.activeStart,
                    isDark = isDark,
                ),
            )
        }
        if (isDark) {
            return base
        }
        if (base.id == LyricPresetId.PURE_FROST) {
            return base.copy(
                activeStart = Color(0xFF28344E),
                activeEnd = Color(0xFF425070),
                rubyColor = Color(0xFF3E4D6B),
                translationColor = Color(0xFF1F2636),
                inactiveColor = LightInactiveLyricColor,
                glowColor = Color(0xFF51638A),
                sweepAccentColor = Color(0xFF1A243C),
            )
        }
        val lightSeedStart = if (base.id == LyricPresetId.COVER_DYNAMIC && coverColors != null) {
            coverColors.vividPrimary
        } else {
            base.activeStart
        }
        val lightSeedEnd = if (base.id == LyricPresetId.COVER_DYNAMIC && coverColors != null) {
            coverColors.vividSecondary
        } else {
            base.activeEnd
        }
        val startHsv = CoverPaletteExtractor.rgbToHsv(lightSeedStart.red, lightSeedStart.green, lightSeedStart.blue)
        val endHsv = CoverPaletteExtractor.rgbToHsv(lightSeedEnd.red, lightSeedEnd.green, lightSeedEnd.blue)
        val rubyHsv = CoverPaletteExtractor.rgbToHsv(base.rubyColor.red, base.rubyColor.green, base.rubyColor.blue)
        val lightStart = CoverPaletteExtractor.ensureReadableOnLightBackdrop(
            hue = startHsv[0],
            saturation = startHsv[1].coerceIn(0.48f, 0.84f),
            value = 0.56f,
            minContrast = 5.4,
        )
        val lightEnd = CoverPaletteExtractor.ensureReadableOnLightBackdrop(
            hue = endHsv[0],
            saturation = endHsv[1].coerceIn(0.42f, 0.80f),
            value = 0.58f,
            minContrast = 5.0,
        )
        val lightRuby = CoverPaletteExtractor.ensureReadableOnLightBackdrop(
            hue = rubyHsv[0],
            saturation = rubyHsv[1].coerceIn(0.36f, 0.74f),
            value = 0.58f,
            minContrast = 4.6,
        )
        val lightGlow = CoverPaletteExtractor.ensureReadableOnLightColor(lightSeedStart, minContrast = 3.4)
        val lightSweep = CoverPaletteExtractor.ensureVibrantSweepColor(
            baseColor = lightSeedStart,
            isDark = false,
        )
        return base.copy(
            activeStart = lightStart,
            activeEnd = lightEnd,
            rubyColor = lightRuby,
            translationColor = Color(0xFF1F2636),
            inactiveColor = LightInactiveLyricColor,
            glowColor = lightGlow,
            sweepAccentColor = lightSweep,
        )
    }

    private val LightInactiveLyricColor = Color(0xFF5A6278)

    /**
     * Keeps dark-mode translation colors untouched while ensuring crisp, high-contrast
     * dark text for lyric translations in light mode.
     */
    fun resolveTranslationColor(baseColor: Color, isDark: Boolean): Color {
        return if (isDark) baseColor else Color(0xFF1F2636)
    }

    /**
     * Resolves the base color for non-current lyric lines and ruby annotations.
     */
    fun resolveInactiveBaseTextColor(palette: LyricThemePalette, isDark: Boolean): Color {
        return if (isDark) palette.inactiveColor else LightInactiveLyricColor
    }

    /**
     * Resolves the unplayed portion color on the active line.
     * In dark mode this stays crisp white; in light mode it matches non-current lines.
     */
    fun resolveUnplayedBaseTextColor(isDark: Boolean): Color {
        return if (isDark) Color.White else LightInactiveLyricColor
    }

    /**
     * Resolves the unplayed ruby annotation color on the active line.
     * In dark mode this stays unchanged; in light mode it matches non-current ruby lines.
     */
    fun resolveUnplayedRubyColor(isDark: Boolean): Color {
        return if (isDark) Color.White.copy(alpha = 0.92f) else LightInactiveLyricColor.copy(alpha = 0.48f)
    }
}
