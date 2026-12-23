package com.example.model

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.AuroraCyan
import com.example.ui.theme.AuroraViolet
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
        ),
    )

    fun byId(id: LyricPresetId): LyricThemePalette = all.firstOrNull { it.id == id } ?: all.first()

    /**
     * Resolves the effective lyric palette: when [LyricPresetId.COVER_DYNAMIC] is selected and
     * [coverColors] have been extracted, returns a high-contrast adaptive palette matched to the cover.
     */
    fun resolve(id: LyricPresetId, coverColors: ExtractedCoverColors?): LyricThemePalette {
        if (id == LyricPresetId.COVER_DYNAMIC && coverColors != null) {
            return LyricThemePalette(
                id = LyricPresetId.COVER_DYNAMIC,
                labelZh = "封面流光",
                activeStart = coverColors.readableLyricAccent,
                activeEnd = coverColors.readableLyricEnd,
                rubyColor = coverColors.readableRubyTint,
                translationColor = Color(0xFFD0D7E6),
                inactiveColor = Color(0x6ADFE6F4),
                glowColor = coverColors.readableGlow,
            )
        }
        return byId(id)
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
