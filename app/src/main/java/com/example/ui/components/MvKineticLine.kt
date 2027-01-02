package com.example.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.model.LyricLine
import com.example.model.LyricThemePalette
import com.example.model.LyricVisualStyle
import com.example.model.RAPID_LYRIC_LINE_MS
import com.example.model.RubyPosition
import com.example.model.isRapidCreditLine
import com.example.ui.theme.LocalAppFontFamily
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

enum class MvLyricEffectStyle(
    @StringRes val labelRes: Int,
    val landscapeOnly: Boolean = false,
) {
    KARAOKE_CLASSIC(R.string.mv_effect_karaoke_classic, landscapeOnly = false),
    LUMINOUS_UNFOLD(R.string.mv_effect_luminous),
    AURORA_SWEEP(R.string.mv_effect_aurora),
    NEON_PULSE(R.string.mv_effect_neon),
    TYPEWRITER_FOCUS(R.string.mv_effect_focus),
    GOLD_CINEMA(R.string.mv_effect_gold),
    PRISM_WAVE(R.string.mv_effect_prism),
    ELASTIC_POP(R.string.mv_effect_elastic),
    KINETIC_SLIDE(R.string.mv_effect_slide),
    GLITCH_CYBER(R.string.mv_effect_glitch),
    STARBURST_BLOOM(R.string.mv_effect_starburst),
    FLOAT_DREAM(R.string.mv_effect_float),
    FLAME_RISE(R.string.mv_effect_flame),
    WATER_RIPPLE(R.string.mv_effect_ripple),
    STARDUST_DRIFT(R.string.mv_effect_stardust),
    CRYSTAL_SHATTER(R.string.mv_effect_crystal),
    SUNSET_EMBER(R.string.mv_effect_ember),
    INK_BLOOM(R.string.mv_effect_ink),
    HEARTBEAT_RHYTHM(R.string.mv_effect_heartbeat),
    ;

    companion object {
        fun fromId(id: String?): MvLyricEffectStyle {
            return entries.firstOrNull { it.name.equals(id, ignoreCase = true) } ?: LUMINOUS_UNFOLD
        }
    }
}

internal fun computeMvOverlapScale(activeLineCount: Int): Float = when {
    activeLineCount <= 1 -> 1.0f
    activeLineCount == 2 -> 0.72f
    activeLineCount == 3 -> 0.56f
    else -> (1.64f / activeLineCount.toFloat()).coerceIn(0.42f, 0.56f)
}

internal fun computeMvLineLengthScale(plainText: String): Float {
    val visualUnits = plainText.sumOf { ch ->
        if (ch.code > 0x7F) 2 else 1
    }
    return when {
        visualUnits <= 18 -> 1.0f
        visualUnits <= 28 -> 0.90f
        visualUnits <= 40 -> 0.80f
        visualUnits <= 56 -> 0.70f
        else -> 0.62f
    }
}

private fun easeOutCubic(t: Float): Float {
    val inv = (1f - t.coerceIn(0f, 1f))
    return 1f - inv * inv * inv
}

private fun easeOutBack(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    val c1 = 2.4f
    val c3 = c1 + 1f
    val xm1 = x - 1f
    return 1f + c3 * xm1 * xm1 * xm1 + c1 * xm1 * xm1
}

private fun dampedElastic(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    if (x == 0f || x == 1f) return x
    return 1f - exp(-7.0f * x) * cos(x * 16.0f)
}

private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

internal fun softenMvTint(color: Color, whiteMix: Float = 0.58f): Color {
    return lerp(color, Color(0xFFFDFDFF), whiteMix.coerceIn(0f, 1f))
}

/**
 * Ramps chromatic bloom intensity down for ultra-short lyric units so brief syllables
 * (or rapid transitions) do not strobe bright color for 1–2 frames.
 */
internal fun computeWordBloomDurationGain(unitDurationMs: Long): Float {
    if (unitDurationMs <= 120L) return 0f
    if (unitDurationMs >= 360L) return 1f
    return smoothStep(120f, 360f, unitDurationMs.toFloat())
}

/**
 * Ramps chromatic effect color smoothly in only once the line slot is visibly settled on stage,
 * eliminating faint flashes of color while a line is fading in or out.
 */
internal fun computeStageTransitionColorGain(stageVisibility: Float): Float {
    return smoothStep(0.35f, 0.92f, stageVisibility.coerceIn(0f, 1f))
}

private data class AtomMotion(
    val translationX: Float = 0f,
    val translationY: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val rotationZ: Float = 0f,
)

private fun computeAtomMotion(
    style: MvLyricEffectStyle,
    progress: Float,
    unitDurationMs: Long,
    maxRisePx: Float,
    unitOrdinal: Int,
): AtomMotion {
    val p = progress.coerceIn(0f, 1f)
    val piWave = sin(p * PI).toFloat().coerceIn(0f, 1f)
    val dir = if (unitOrdinal % 2 == 0) 1f else -1f

    return when (style) {
        MvLyricEffectStyle.KARAOKE_CLASSIC -> AtomMotion()
        MvLyricEffectStyle.LUMINOUS_UNFOLD -> {
            val emerge = easeOutCubic((p / 0.48f).coerceIn(0f, 1f))
            val heldBonus = if (unitDurationMs >= 650L) 0.48f else 0.25f
            val swell = 0.94f + 0.06f * emerge + piWave * (0.07f + if (unitDurationMs >= 900L) 0.04f else 0f)
            AtomMotion(
                translationY = (1f - emerge) * maxRisePx * 1.25f - piWave * maxRisePx * heldBonus,
                scaleX = swell,
                scaleY = swell,
            )
        }
        MvLyricEffectStyle.AURORA_SWEEP -> {
            val emerge = easeOutCubic((p / 0.45f).coerceIn(0f, 1f))
            val wave = sin(p * PI * 1.2f).toFloat()
            val s = 0.96f + 0.04f * emerge + piWave * 0.10f
            AtomMotion(
                translationX = sin(p * PI * 2f).toFloat() * maxRisePx * 0.28f * dir,
                translationY = (1f - emerge) * maxRisePx * 0.95f - wave * maxRisePx * 1.05f,
                scaleX = s,
                scaleY = s,
                rotationZ = wave * 3.2f * dir,
            )
        }
        MvLyricEffectStyle.NEON_PULSE -> {
            val pop = dampedElastic((p / 0.58f).coerceIn(0f, 1f))
            val beat = sin(p * PI).toFloat().coerceIn(0f, 1f)
            val s = (0.88f + 0.12f * pop + beat * 0.13f).coerceIn(0.84f, 1.20f)
            AtomMotion(
                translationY = -beat * maxRisePx * 1.15f,
                scaleX = s,
                scaleY = s,
                rotationZ = beat * 4.8f * dir,
            )
        }
        MvLyricEffectStyle.TYPEWRITER_FOCUS -> {
            val slam = easeOutBack((p / 0.42f).coerceIn(0f, 1f))
            val focusSettle = easeOutCubic((p / 0.55f).coerceIn(0f, 1f))
            val s = (1.22f - 0.22f * focusSettle).coerceIn(0.96f, 1.22f)
            AtomMotion(
                translationY = (1f - slam) * maxRisePx * 0.38f,
                scaleX = s,
                scaleY = s,
            )
        }
        MvLyricEffectStyle.GOLD_CINEMA -> {
            val glide = easeOutCubic((p / 0.65f).coerceIn(0f, 1f))
            val s = 0.95f + 0.05f * glide + piWave * 0.09f
            AtomMotion(
                translationY = (1f - glide) * maxRisePx * 0.95f - piWave * maxRisePx * 0.38f,
                scaleX = s,
                scaleY = s,
                rotationZ = (1f - glide) * -2.8f,
            )
        }
        MvLyricEffectStyle.PRISM_WAVE -> {
            val hop = sin(p * PI).toFloat().coerceIn(0f, 1f)
            val sway = sin(p * PI * 2f).toFloat()
            val s = 0.94f + hop * 0.16f
            AtomMotion(
                translationX = sway * maxRisePx * 0.32f * dir,
                translationY = -hop * maxRisePx * 2.0f * (if (unitOrdinal % 2 == 0) 1.0f else 0.78f),
                scaleX = s,
                scaleY = s,
                rotationZ = hop * 6.0f * dir,
            )
        }
        MvLyricEffectStyle.ELASTIC_POP -> {
            val spring = dampedElastic((p / 0.78f).coerceIn(0f, 1f))
            val squash = sin(p * PI * 2f).toFloat() * (1f - p)
            val sx = (0.78f + 0.22f * spring + squash * 0.12f).coerceIn(0.74f, 1.22f)
            val sy = (0.78f + 0.22f * spring - squash * 0.10f).coerceIn(0.74f, 1.20f)
            AtomMotion(
                translationY = (1f - spring) * maxRisePx * 1.45f - piWave * maxRisePx * 1.15f,
                scaleX = sx,
                scaleY = sy,
                rotationZ = (1f - spring) * 6.5f * dir,
            )
        }
        MvLyricEffectStyle.KINETIC_SLIDE -> {
            val whip = easeOutBack((p / 0.52f).coerceIn(0f, 1f))
            val slideIn = (1f - whip) * maxRisePx * 2.4f * (if (unitOrdinal % 2 == 0) -1f else 0.72f)
            val s = 0.96f + piWave * 0.10f
            AtomMotion(
                translationX = slideIn,
                translationY = -piWave * maxRisePx * 0.42f,
                scaleX = (s * (1f + (1f - easeOutCubic((p / 0.45f).coerceIn(0f, 1f))) * 0.10f)).coerceAtMost(1.16f),
                scaleY = s,
                rotationZ = (1f - easeOutCubic((p / 0.55f).coerceIn(0f, 1f))) * -6.5f,
            )
        }
        MvLyricEffectStyle.GLITCH_CYBER -> {
            val decay = (1f - p).pow(1.6f)
            val stepIdx = (p * 12f).toInt()
            val jx = if (p < 0.70f) (((stepIdx * 37 + unitOrdinal * 17) % 11) - 5) / 5f * maxRisePx * 0.85f * decay else 0f
            val jy = if (p < 0.70f) (((stepIdx * 53 + unitOrdinal * 13) % 9) - 4) / 4f * maxRisePx * 0.55f * decay else 0f
            val pulse = if (stepIdx % 3 == 0 && p < 0.52f) 1.10f else 1.0f + piWave * 0.06f
            AtomMotion(
                translationX = jx,
                translationY = jy,
                scaleX = pulse,
                scaleY = if (stepIdx % 4 == 1 && p < 0.45f) 0.94f else pulse,
                rotationZ = if (p < 0.50f) jx * 0.14f else 0f,
            )
        }
        MvLyricEffectStyle.STARBURST_BLOOM -> {
            val flare = easeOutBack((p / 0.45f).coerceIn(0f, 1f))
            val burst = sin(p * PI).toFloat().coerceIn(0f, 1f).pow(0.75f)
            val s = (0.90f + 0.10f * flare + burst * 0.16f).coerceIn(0.88f, 1.20f)
            AtomMotion(
                translationY = -burst * maxRisePx * 1.1f,
                scaleX = s,
                scaleY = s,
                rotationZ = burst * 4.0f * dir,
            )
        }
        MvLyricEffectStyle.FLOAT_DREAM -> {
            val floatArc = sin(p * PI).toFloat().coerceIn(0f, 1f)
            val sway = sin(p * PI * 1.5f + unitOrdinal * 0.5f).toFloat()
            val s = 0.97f + floatArc * 0.10f
            AtomMotion(
                translationX = sway * maxRisePx * 0.55f,
                translationY = -floatArc * maxRisePx * 1.55f + (1f - easeOutCubic(p)) * maxRisePx * 0.95f,
                scaleX = s,
                scaleY = s,
                rotationZ = sway * 4.8f,
            )
        }
        MvLyricEffectStyle.FLAME_RISE -> {
            val rise = easeOutCubic((p / 0.52f).coerceIn(0f, 1f))
            val flicker = sin(p * PI * 4f + unitOrdinal * 1.1f).toFloat() * (1f - p * 0.5f)
            val s = 0.94f + 0.06f * rise + piWave * 0.12f + flicker * 0.025f
            AtomMotion(
                translationX = flicker * maxRisePx * 0.22f,
                translationY = (1f - rise) * maxRisePx * 1.85f - piWave * maxRisePx * 1.05f,
                scaleX = (s * (1f - flicker * 0.02f)).coerceAtMost(1.16f),
                scaleY = (s * (1f + piWave * 0.05f)).coerceAtMost(1.18f),
                rotationZ = flicker * 3.2f,
            )
        }
        MvLyricEffectStyle.WATER_RIPPLE -> {
            val wave = sin(p * PI * 2f + unitOrdinal * 0.7f).toFloat() * sin(p * PI).toFloat()
            val buoy = sin(p * PI).toFloat().coerceIn(0f, 1f)
            val s = 0.95f + buoy * 0.11f
            AtomMotion(
                translationY = -wave * maxRisePx * 1.35f - buoy * maxRisePx * 0.45f,
                scaleX = (s + wave * 0.05f).coerceIn(0.90f, 1.15f),
                scaleY = (s - wave * 0.04f).coerceIn(0.90f, 1.14f),
                rotationZ = wave * 4.2f,
            )
        }
        MvLyricEffectStyle.STARDUST_DRIFT -> {
            val arc = sin(p * PI).toFloat().coerceIn(0f, 1f)
            val ease = easeOutCubic((p / 0.58f).coerceIn(0f, 1f))
            val s = 0.92f + 0.08f * ease + arc * 0.10f
            AtomMotion(
                translationX = (1f - ease) * maxRisePx * 0.95f * dir,
                translationY = (1f - ease) * maxRisePx * 1.30f - arc * maxRisePx * 0.95f,
                scaleX = s.coerceAtMost(1.16f),
                scaleY = s.coerceAtMost(1.16f),
                rotationZ = (1f - ease) * 5.2f * dir,
            )
        }
        MvLyricEffectStyle.CRYSTAL_SHATTER -> {
            val snap = easeOutBack((p / 0.36f).coerceIn(0f, 1f))
            val tiltDecay = (1f - easeOutCubic((p / 0.55f).coerceIn(0f, 1f)))
            val s = (0.82f + 0.18f * snap + piWave * 0.09f).coerceIn(0.80f, 1.18f)
            AtomMotion(
                translationX = tiltDecay * maxRisePx * 0.72f * dir,
                translationY = -tiltDecay * maxRisePx * 0.55f * (if (unitOrdinal % 3 == 0) 1f else -0.6f),
                scaleX = s,
                scaleY = s,
                rotationZ = tiltDecay * 9.5f * dir,
            )
        }
        MvLyricEffectStyle.SUNSET_EMBER -> {
            val lift = easeOutCubic((p / 0.68f).coerceIn(0f, 1f))
            val sway = sin(p * PI * 2.5f + unitOrdinal * 0.9f).toFloat() * (1f - p * 0.4f)
            val s = 0.96f + piWave * 0.10f
            AtomMotion(
                translationX = sway * maxRisePx * 0.38f,
                translationY = (1f - lift) * maxRisePx * 1.65f - piWave * maxRisePx * 0.90f,
                scaleX = s,
                scaleY = (s + piWave * 0.04f).coerceAtMost(1.16f),
                rotationZ = sway * 2.8f,
            )
        }
        MvLyricEffectStyle.INK_BLOOM -> {
            val bloom = easeOutCubic((p / 0.62f).coerceIn(0f, 1f))
            val s = (0.88f + 0.12f * bloom + piWave * 0.08f).coerceIn(0.88f, 1.14f)
            AtomMotion(
                translationY = (1f - bloom) * maxRisePx * 0.72f - piWave * maxRisePx * 0.25f,
                scaleX = s,
                scaleY = s,
            )
        }
        MvLyricEffectStyle.HEARTBEAT_RHYTHM -> {
            val beat1 = exp(-((p - 0.18f) * (p - 0.18f)) / 0.0045f)
            val beat2 = exp(-((p - 0.44f) * (p - 0.44f)) / 0.0065f) * 0.78f
            val thump = (beat1 + beat2).coerceIn(0f, 1.0f)
            val s = (0.94f + 0.06f * easeOutCubic(p) + thump * 0.18f).coerceIn(0.92f, 1.18f)
            AtomMotion(
                translationY = -thump * maxRisePx * 0.95f,
                scaleX = s,
                scaleY = s,
                rotationZ = (beat1 - beat2) * 3.0f * dir,
            )
        }
    }
}

/**
 * Bold, expressive cinema-grade MV subtitle renderer with 18 distinct kinetic effects.
 * Ruby annotations share the EXACT same color, brush, shadow, and transform as their base text.
 */
@Composable
fun MvKineticLyricLine(
    line: LyricLine,
    positionMs: Long,
    baseFontSizeSp: Float,
    overlapScale: Float,
    showRuby: Boolean,
    showTranslation: Boolean,
    palette: LyricThemePalette,
    showAgentLabel: Boolean = true,
    translationFontSizeSp: Float = 24f,
    fontWeight: Int = 600,
    isDarkTheme: Boolean = true,
    effectStyle: MvLyricEffectStyle = MvLyricEffectStyle.LUMINOUS_UNFOLD,
    followCoverColor: Boolean = true,
    isFadingBetweenLines: Boolean = false,
    isSecondaryOverlap: Boolean = false,
    rubyPosition: RubyPosition = RubyPosition.OVER,
    rubySpacingDp: Float = 0f,
    sweepBlurDp: Float = 0f,
    sweepFeatherDp: Float = 0f,
    harmonyFollowMainStyle: Boolean = true,
    harmonyScale: Float = LyricVisualStyle.DEFAULT_MV_HARMONY_SCALE,
    harmonyFontSizeSp: Float = 22f,
    harmonyTranslationFontSizeSp: Float = 19f,
    harmonyFontWeight: Int = 500,
    harmonyRubySizeRatio: Float = 0.44f,
    harmonyRubySpacingDp: Float = 0f,
    horizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    availableHeightDp: Float? = null,
    forceWordTiming: Boolean = false,
    useWidePortraitLayout: Boolean = false,
    stageVisibility: Float = 1f,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val animatedScale by animateFloatAsState(
        targetValue = overlapScale.coerceIn(0.40f, 1.0f),
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 230f),
        label = "mv_line_scale",
    )
    val contentAlpha by animateFloatAsState(
        targetValue = when {
            isFadingBetweenLines -> 0.54f
            isSecondaryOverlap -> 0.84f
            else -> 1.0f
        },
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "mv_line_alpha",
    )

    val lineHasRuby = remember(line, showRuby) {
        showRuby && line.segments.any { it.hasRuby }
    }
    val hasSecondaryLine = line.backgroundSegments.isNotEmpty() ||
        (showTranslation && (line.distinctTranslation != null || line.distinctBackgroundTranslation != null))
    val lineTextAlign = when (horizontalAlignment) {
        Alignment.Start -> TextAlign.Start
        Alignment.End -> TextAlign.End
        else -> TextAlign.Center
    }

    val clampedWeight = fontWeight.coerceIn(100, 900)
    val activeBaseWeight = FontWeight(clampedWeight)
    val settledBaseWeight = FontWeight((clampedWeight - 100).coerceIn(100, 900))
    val activeRubyWeight = FontWeight((clampedWeight - 100).coerceIn(100, 800))
    val settledRubyWeight = FontWeight((clampedWeight - 200).coerceIn(100, 800))

    val baseAccentStart = if (followCoverColor) {
        palette.activeStart
    } else if (isDarkTheme) {
        Color(0xFFE4E9F5)
    } else {
        Color(0xFF28344E)
    }
    val baseAccentEnd = if (followCoverColor) {
        palette.activeEnd
    } else if (isDarkTheme) {
        Color(0xFFC9D4EA)
    } else {
        Color(0xFF3E4C6C)
    }
    val baseGlow = if (followCoverColor) {
        palette.glowColor
    } else if (isDarkTheme) {
        Color(0xFFFFFFFF)
    } else {
        Color(0xFF33415C)
    }

    val softTint = remember(baseAccentStart, baseAccentEnd, isDarkTheme) {
        val mixed = lerp(baseAccentStart, baseAccentEnd, 0.35f)
        if (isDarkTheme) {
            val lifted = lerp(mixed, Color(0xFFFFFFFF), 0.62f)
            if (lifted.luminance() < 0.55f) lerp(lifted, Color.White, 0.45f) else lifted
        } else {
            val deepened = lerp(mixed, Color(0xFF141928), 0.52f)
            if (deepened.luminance() > 0.28f) lerp(deepened, Color(0xFF0E1320), 0.45f) else deepened
        }
    }
    val bloomTint = remember(baseGlow, baseAccentStart, isDarkTheme, effectStyle) {
        when (effectStyle) {
            MvLyricEffectStyle.GOLD_CINEMA -> if (isDarkTheme) Color(0xFFFFD86E) else Color(0xFFB57A16)
            MvLyricEffectStyle.AURORA_SWEEP -> if (isDarkTheme) Color(0xFF64FFE8) else Color(0xFF0B8A96)
            MvLyricEffectStyle.NEON_PULSE -> if (isDarkTheme) Color(0xFFFF4EE8) else Color(0xFFB01E98)
            MvLyricEffectStyle.PRISM_WAVE -> if (isDarkTheme) Color(0xFF6FB1FF) else Color(0xFF2F56C8)
            MvLyricEffectStyle.ELASTIC_POP -> if (isDarkTheme) Color(0xFFFFE15D) else Color(0xFFB87800)
            MvLyricEffectStyle.KINETIC_SLIDE -> if (isDarkTheme) Color(0xFF5AE8FF) else Color(0xFF0C7499)
            MvLyricEffectStyle.GLITCH_CYBER -> if (isDarkTheme) Color(0xFF00FFF0) else Color(0xFF008B84)
            MvLyricEffectStyle.STARBURST_BLOOM -> if (isDarkTheme) Color(0xFFFFF0A8) else Color(0xFFB5890A)
            MvLyricEffectStyle.FLOAT_DREAM -> if (isDarkTheme) Color(0xFFCBB2FF) else Color(0xFF6B3EC4)
            MvLyricEffectStyle.FLAME_RISE -> if (isDarkTheme) Color(0xFFFF7A2F) else Color(0xFFC93B00)
            MvLyricEffectStyle.WATER_RIPPLE -> if (isDarkTheme) Color(0xFF6CE5FF) else Color(0xFF0A7EA3)
            MvLyricEffectStyle.STARDUST_DRIFT -> if (isDarkTheme) Color(0xFFD9C8FF) else Color(0xFF5D46A8)
            MvLyricEffectStyle.CRYSTAL_SHATTER -> if (isDarkTheme) Color(0xFF9CF6FF) else Color(0xFF147D8C)
            MvLyricEffectStyle.SUNSET_EMBER -> if (isDarkTheme) Color(0xFFFFB074) else Color(0xFFBA511E)
            MvLyricEffectStyle.INK_BLOOM -> if (isDarkTheme) Color(0xFFB8E6DC) else Color(0xFF1E524E)
            MvLyricEffectStyle.HEARTBEAT_RHYTHM -> if (isDarkTheme) Color(0xFFFF5C8A) else Color(0xFFC21E52)
            else -> if (isDarkTheme) {
                lerp(baseGlow, Color(0xFFF5F7FF), 0.35f)
            } else {
                lerp(baseAccentStart, Color(0xFF1C2438), 0.25f)
            }
        }
    }
    val secondaryHighlightTint = remember(baseAccentEnd, isDarkTheme, effectStyle) {
        when (effectStyle) {
            MvLyricEffectStyle.AURORA_SWEEP -> if (isDarkTheme) Color(0xFFC18CFF) else Color(0xFF6B3EC4)
            MvLyricEffectStyle.GOLD_CINEMA -> if (isDarkTheme) Color(0xFFFFF5CE) else Color(0xFF8A5908)
            MvLyricEffectStyle.NEON_PULSE -> if (isDarkTheme) Color(0xFF3BF5FF) else Color(0xFF0E6C88)
            MvLyricEffectStyle.PRISM_WAVE -> if (isDarkTheme) Color(0xFFFF75B5) else Color(0xFFC42B6E)
            MvLyricEffectStyle.ELASTIC_POP -> if (isDarkTheme) Color(0xFFFF7E9F) else Color(0xFFB52E56)
            MvLyricEffectStyle.KINETIC_SLIDE -> if (isDarkTheme) Color(0xFFB294FF) else Color(0xFF5C3CC2)
            MvLyricEffectStyle.GLITCH_CYBER -> if (isDarkTheme) Color(0xFFFF2E93) else Color(0xFFC4146B)
            MvLyricEffectStyle.STARBURST_BLOOM -> if (isDarkTheme) Color(0xFFFFFFFF) else Color(0xFF7D5800)
            MvLyricEffectStyle.FLOAT_DREAM -> if (isDarkTheme) Color(0xFFFFBCE3) else Color(0xFFA83E7D)
            MvLyricEffectStyle.FLAME_RISE -> if (isDarkTheme) Color(0xFFFFE566) else Color(0xFFB56E00)
            MvLyricEffectStyle.WATER_RIPPLE -> if (isDarkTheme) Color(0xFFD2F8FF) else Color(0xFF195F8C)
            MvLyricEffectStyle.STARDUST_DRIFT -> if (isDarkTheme) Color(0xFFFFF1BA) else Color(0xFF8A6708)
            MvLyricEffectStyle.CRYSTAL_SHATTER -> if (isDarkTheme) Color(0xFFFFE1F0) else Color(0xFF9C3869)
            MvLyricEffectStyle.SUNSET_EMBER -> if (isDarkTheme) Color(0xFFFF85A2) else Color(0xFFA82C50)
            MvLyricEffectStyle.INK_BLOOM -> if (isDarkTheme) Color(0xFFEFF8F6) else Color(0xFF283A42)
            MvLyricEffectStyle.HEARTBEAT_RHYTHM -> if (isDarkTheme) Color(0xFFFFC1D3) else Color(0xFF9E1740)
            else -> softTint
        }
    }
    val unplayedInk = if (isDarkTheme) {
        Color(0xFFEEF1F8).copy(alpha = 0.26f)
    } else {
        Color(0xFF182034).copy(alpha = 0.26f)
    }
    val settledInk = if (isDarkTheme) {
        Color(0xFFF8F9FD).copy(alpha = 0.98f)
    } else {
        Color(0xFF101624).copy(alpha = 0.96f)
    }
    val peakInk = when (effectStyle) {
        MvLyricEffectStyle.GOLD_CINEMA -> if (isDarkTheme) Color(0xFFFFE8A0) else Color(0xFF9C660C)
        MvLyricEffectStyle.AURORA_SWEEP -> if (isDarkTheme) Color(0xFF96FFF2) else Color(0xFF0E6E7A)
        MvLyricEffectStyle.NEON_PULSE -> if (isDarkTheme) Color(0xFFFF96F4) else Color(0xFFA3188E)
        MvLyricEffectStyle.TYPEWRITER_FOCUS -> if (isDarkTheme) Color(0xFFFFFFFF) else Color(0xFF090D18)
        MvLyricEffectStyle.PRISM_WAVE -> if (isDarkTheme) Color(0xFF8CC4FF) else Color(0xFF284CB5)
        MvLyricEffectStyle.ELASTIC_POP -> if (isDarkTheme) Color(0xFFFFEC85) else Color(0xFFA66B00)
        MvLyricEffectStyle.KINETIC_SLIDE -> if (isDarkTheme) Color(0xFF96F2FF) else Color(0xFF0A6687)
        MvLyricEffectStyle.GLITCH_CYBER -> if (isDarkTheme) Color(0xFF80FFF8) else Color(0xFF00756E)
        MvLyricEffectStyle.STARBURST_BLOOM -> if (isDarkTheme) Color(0xFFFFFFFF) else Color(0xFF9A6F00)
        MvLyricEffectStyle.FLOAT_DREAM -> if (isDarkTheme) Color(0xFFE0D1FF) else Color(0xFF5D34B0)
        MvLyricEffectStyle.FLAME_RISE -> if (isDarkTheme) Color(0xFFFFB24D) else Color(0xFFBD3700)
        MvLyricEffectStyle.WATER_RIPPLE -> if (isDarkTheme) Color(0xFFB3F3FF) else Color(0xFF096E8E)
        MvLyricEffectStyle.STARDUST_DRIFT -> if (isDarkTheme) Color(0xFFF6EEFF) else Color(0xFF563FA1)
        MvLyricEffectStyle.CRYSTAL_SHATTER -> if (isDarkTheme) Color(0xFFFFFFFF) else Color(0xFF0F6B7A)
        MvLyricEffectStyle.SUNSET_EMBER -> if (isDarkTheme) Color(0xFFFFD09C) else Color(0xFFA64112)
        MvLyricEffectStyle.INK_BLOOM -> if (isDarkTheme) Color(0xFFD9F3EE) else Color(0xFF173F3B)
        MvLyricEffectStyle.HEARTBEAT_RHYTHM -> if (isDarkTheme) Color(0xFFFF88AA) else Color(0xFFB01746)
        MvLyricEffectStyle.KARAOKE_CLASSIC -> if (isDarkTheme) Color(0xFF4CC3FF) else Color(0xFF0A66C2)
        MvLyricEffectStyle.LUMINOUS_UNFOLD -> if (isDarkTheme) {
            lerp(Color(0xFFFFFFFF), softTint, 0.35f)
        } else {
            lerp(Color(0xFF0A0F1E), softTint, 0.56f)
        }
    }
    val dropShadowColor = if (isDarkTheme) {
        Color.Black.copy(alpha = 0.72f)
    } else {
        Color.White.copy(alpha = 0.75f)
    }

    val isCalmLine = isRapidCreditLine(line) || (!line.hasWordTiming && line.durationMs < RAPID_LYRIC_LINE_MS)
    val effectiveHasWordTiming = !isCalmLine && (line.hasWordTiming || forceWordTiming)
    val useWordTiming = effectiveHasWordTiming && !isFadingBetweenLines
    val lineProgress = remember(positionMs, line.startMs, line.endMs) {
        ((positionMs - line.startMs).toFloat() / line.durationMs.toFloat()).coerceIn(0f, 1f)
    }

    val wholeLineReveal = if (!effectiveHasWordTiming && !isFadingBetweenLines && !isCalmLine) {
        easeOutCubic((lineProgress / 0.24f).coerceIn(0f, 1f))
    } else {
        1f
    }
    val wholeLineBreath = if (!effectiveHasWordTiming && !isFadingBetweenLines && !isCalmLine) {
        sin(lineProgress * PI).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val maxRisePx = remember(density, animatedScale) {
        with(density) { (7.5f * animatedScale.coerceIn(0.65f, 1.05f)).dp.toPx() }
    }

    // Distinct whole-line motion for LRC lyrics without word timing (strictly kept within horizontal headroom!)
    val lineMotion = remember(effectStyle, wholeLineReveal, wholeLineBreath, lineProgress, maxRisePx, useWordTiming, isFadingBetweenLines, isCalmLine) {
        if (useWordTiming || isFadingBetweenLines || isCalmLine) {
            AtomMotion()
        } else {
            when (effectStyle) {
                MvLyricEffectStyle.ELASTIC_POP -> {
                    val sp = dampedElastic((lineProgress / 0.35f).coerceIn(0f, 1f))
                    val s = (0.78f + 0.22f * sp).coerceIn(0.76f, 1.08f)
                    AtomMotion(
                        translationY = (1f - sp) * maxRisePx * 1.8f,
                        scaleX = s,
                        scaleY = s,
                    )
                }
                MvLyricEffectStyle.KINETIC_SLIDE -> {
                    val whip = easeOutBack((lineProgress / 0.30f).coerceIn(0f, 1f))
                    AtomMotion(
                        translationX = ((1f - whip) * maxRisePx * 2.6f).coerceIn(-16f, maxRisePx * 3.0f),
                        rotationZ = (1f - wholeLineReveal) * -2.6f,
                        scaleX = 0.94f + 0.06f * wholeLineReveal,
                        scaleY = 0.94f + 0.06f * wholeLineReveal,
                    )
                }
                MvLyricEffectStyle.GLITCH_CYBER -> {
                    val step = (lineProgress * 22f).toInt()
                    val decay = if (lineProgress < 0.22f) (1f - lineProgress / 0.22f) else 0f
                    AtomMotion(
                        translationX = (((step * 19) % 7) - 3) * maxRisePx * 0.28f * decay,
                        translationY = (((step * 31) % 5) - 2) * maxRisePx * 0.20f * decay,
                        scaleX = 1f + wholeLineBreath * 0.02f,
                        scaleY = 1f + wholeLineBreath * 0.02f,
                    )
                }
                MvLyricEffectStyle.TYPEWRITER_FOCUS -> {
                    val s = (1.13f - 0.13f * wholeLineReveal).coerceIn(1.0f, 1.13f)
                    AtomMotion(scaleX = s, scaleY = s)
                }
                MvLyricEffectStyle.FLOAT_DREAM -> {
                    val sway = sin(lineProgress * PI * 2f).toFloat()
                    AtomMotion(
                        translationX = sway * maxRisePx * 0.50f,
                        translationY = -wholeLineBreath * maxRisePx * 1.2f + (1f - wholeLineReveal) * maxRisePx * 1.4f,
                        rotationZ = sway * 1.1f,
                        scaleX = 0.96f + 0.03f * wholeLineBreath,
                        scaleY = 0.96f + 0.03f * wholeLineBreath,
                    )
                }
                MvLyricEffectStyle.FLAME_RISE -> {
                    AtomMotion(
                        translationY = (1f - wholeLineReveal) * maxRisePx * 2.0f - wholeLineBreath * maxRisePx * 0.7f,
                        scaleX = 0.95f + 0.04f * wholeLineReveal + 0.02f * wholeLineBreath,
                        scaleY = 0.95f + 0.04f * wholeLineReveal + 0.03f * wholeLineBreath,
                    )
                }
                MvLyricEffectStyle.WATER_RIPPLE -> {
                    val ripple = sin(lineProgress * PI * 3f).toFloat() * (1f - lineProgress * 0.45f)
                    AtomMotion(
                        translationY = ripple * maxRisePx * 0.85f,
                        scaleX = 0.96f + 0.03f * wholeLineReveal + ripple * 0.015f,
                        scaleY = 0.96f + 0.03f * wholeLineReveal - ripple * 0.012f,
                        rotationZ = ripple * 1.1f,
                    )
                }
                MvLyricEffectStyle.STARDUST_DRIFT -> {
                    AtomMotion(
                        translationX = (1f - wholeLineReveal) * maxRisePx * 1.5f,
                        translationY = (1f - wholeLineReveal) * maxRisePx * 1.2f - wholeLineBreath * maxRisePx * 0.6f,
                        scaleX = 0.93f + 0.06f * wholeLineReveal + 0.02f * wholeLineBreath,
                        scaleY = 0.93f + 0.06f * wholeLineReveal + 0.02f * wholeLineBreath,
                    )
                }
                MvLyricEffectStyle.CRYSTAL_SHATTER -> {
                    val snap = easeOutBack((lineProgress / 0.28f).coerceIn(0f, 1f))
                    val s = (0.86f + 0.14f * snap).coerceIn(0.84f, 1.06f)
                    AtomMotion(
                        rotationZ = (1f - wholeLineReveal) * 2.4f,
                        scaleX = s,
                        scaleY = s,
                    )
                }
                MvLyricEffectStyle.SUNSET_EMBER -> {
                    AtomMotion(
                        translationY = (1f - wholeLineReveal) * maxRisePx * 1.7f - wholeLineBreath * maxRisePx * 0.55f,
                        scaleX = 0.96f + 0.035f * wholeLineReveal + 0.015f * wholeLineBreath,
                        scaleY = 0.96f + 0.035f * wholeLineReveal + 0.02f * wholeLineBreath,
                    )
                }
                MvLyricEffectStyle.INK_BLOOM -> {
                    val s = 0.90f + 0.09f * wholeLineReveal + 0.02f * wholeLineBreath
                    AtomMotion(
                        translationY = (1f - wholeLineReveal) * maxRisePx * 0.8f,
                        scaleX = s,
                        scaleY = s,
                    )
                }
                MvLyricEffectStyle.HEARTBEAT_RHYTHM -> {
                    val b1 = exp(-((lineProgress - 0.16f) * (lineProgress - 0.16f)) / 0.0045f)
                    val b2 = exp(-((lineProgress - 0.34f) * (lineProgress - 0.34f)) / 0.006f) * 0.72f
                    val pulse = (b1 + b2).coerceIn(0f, 1f)
                    val s = (0.95f + 0.04f * wholeLineReveal + pulse * 0.065f).coerceIn(0.94f, 1.07f)
                    AtomMotion(scaleX = s, scaleY = s)
                }
                else -> {
                    val s = 0.94f + 0.05f * wholeLineReveal + 0.025f * wholeLineBreath
                    AtomMotion(
                        translationY = (1f - wholeLineReveal) * maxRisePx * 1.4f - wholeLineBreath * maxRisePx * 0.45f,
                        scaleX = s,
                        scaleY = s,
                    )
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = contentAlpha
                clip = false
            },
    ) {
        val containerWidthDp = if (constraints.hasBoundedWidth) maxWidth.value else 0f
        // Reserve generous horizontal headroom so bold zoom/slide animations NEVER overflow left or right edges
        val kineticMarginDp = if (containerWidthDp > 0f) {
            if (useWidePortraitLayout) {
                (containerWidthDp * 0.015f).coerceIn(4f, 12f)
            } else {
                (containerWidthDp * 0.07f).coerceIn(20f, 54f)
            }
        } else {
            if (useWidePortraitLayout) 4f else 20f
        }
        val textAreaWidthDp = if (containerWidthDp > 0f) (containerWidthDp - kineticMarginDp * 2f).coerceAtLeast(120f) else 0f
        val requestedScaledSp = (baseFontSizeSp * animatedScale).coerceIn(14f, 200f)
        val densityForAdaptive = LocalDensity.current
        val effectiveBaseSp = remember(
            line,
            requestedScaledSp,
            textAreaWidthDp,
            availableHeightDp,
            showRuby,
            hasSecondaryLine,
            densityForAdaptive.fontScale,
        ) {
            if (textAreaWidthDp > 0f) {
                computeAdaptiveLyricFontSizeSp(
                    line = line,
                    requestedSp = requestedScaledSp,
                    minSp = 14f,
                    availableWidthDp = textAreaWidthDp,
                    availableHeightDp = availableHeightDp,
                    showRuby = showRuby,
                    rubySizeRatio = 0.39f,
                    hasExtraSecondaryLine = hasSecondaryLine,
                    maxPreferredRows = if (availableHeightDp != null && availableHeightDp > 0f) 4 else 3,
                    fontScale = densityForAdaptive.fontScale,
                )
            } else {
                requestedScaledSp.coerceAtMost(70f)
            }
        }
        val baseFontSize = effectiveBaseSp.sp
        val rubyFontSize = (effectiveBaseSp * 0.39f).coerceIn(10f, effectiveBaseSp.coerceAtLeast(10f)).sp

        val lineTransformOrigin = when (horizontalAlignment) {
            Alignment.Start -> TransformOrigin(0f, 0.5f)
            Alignment.End -> TransformOrigin(1f, 0.5f)
            else -> TransformOrigin.Center
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = kineticMarginDp.dp),
            horizontalAlignment = horizontalAlignment,
        ) {
            val vocalistLabel = line.agentLabel?.takeIf { it.isNotBlank() }
            if (showAgentLabel && vocalistLabel != null) {
                Text(
                    text = vocalistLabel,
                    fontSize = (effectiveBaseSp * 0.28f).coerceIn(11f, 20f).sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.6.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = lineTextAlign,
                    color = softTint.copy(alpha = if (isFadingBetweenLines) 0.44f else 0.82f),
                    style = TextStyle(
                        shadow = Shadow(
                            color = dropShadowColor,
                            offset = Offset(0f, 1.5f),
                            blurRadius = 8f,
                        ),
                    ),
                    modifier = Modifier.padding(bottom = (6.dp * animatedScale).coerceAtLeast(3.dp)),
                )
            }
            SpacePreferredWrapLayout(
                horizontalAlignment = horizontalAlignment,
                rowSpacing = ((if (lineHasRuby) 11.dp else 8.dp) * animatedScale).coerceAtLeast(5.dp),
                alignTop = lineHasRuby && rubyPosition == RubyPosition.UNDER,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 14.dp)
                    .graphicsLayer {
                        clip = false
                        transformOrigin = lineTransformOrigin
                        if (!useWordTiming && !isFadingBetweenLines) {
                            translationX = lineMotion.translationX
                            translationY = lineMotion.translationY
                            scaleX = lineMotion.scaleX
                            scaleY = lineMotion.scaleY
                            rotationZ = lineMotion.rotationZ
                            alpha = 0.36f + 0.64f * wholeLineReveal
                        }
                    },
            ) {
                var runningOrdinal = 0
                line.segments.forEach { segment ->
                    val segProgress = if (useWordTiming) {
                        ((positionMs - segment.startMs).toFloat() / segment.durationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        1f
                    }
                    val segDuration = if (useWordTiming) segment.durationMs else 1L

                    if (segment.isWhitespace || isBreakSpaceText(segment.text)) {
                        Text(
                            text = segment.text,
                            fontSize = baseFontSize,
                            color = Color.Transparent,
                            modifier = Modifier.breakSpace(true),
                        )
                    } else if (showRuby && segment.hasRuby) {
                        val ord = runningOrdinal++
                        MvRubyAtom(
                            text = segment.text,
                            ruby = segment.ruby,
                            rubyPosition = rubyPosition,
                            rubySpacingDp = rubySpacingDp,
                            progress = segProgress,
                            unitDurationMs = segDuration,
                            useWordTiming = useWordTiming,
                            wholeLineBreath = wholeLineBreath,
                            showRubySlot = lineHasRuby,
                            showRubyText = true,
                            baseFontSize = baseFontSize,
                            rubyFontSize = rubyFontSize,
                            activeBaseWeight = activeBaseWeight,
                            settledBaseWeight = settledBaseWeight,
                            activeRubyWeight = activeRubyWeight,
                            settledRubyWeight = settledRubyWeight,
                            unplayedInk = unplayedInk,
                            peakInk = peakInk,
                            settledInk = settledInk,
                            bloomTint = bloomTint,
                            secondaryTint = secondaryHighlightTint,
                            dropShadowColor = dropShadowColor,
                            maxRisePx = maxRisePx,
                            isFadingOut = isFadingBetweenLines,
                            effectStyle = effectStyle,
                            unitOrdinal = ord,
                            sweepBlurDp = sweepBlurDp,
                            sweepFeatherDp = sweepFeatherDp,
                            stageVisibility = stageVisibility,
                            calmNeutralColor = isCalmLine,
                        )
                    } else {
                        val units = remember(segment.text) { splitIntoFloatUnits(segment.text) }
                        units.forEach { unit ->
                            if (unit.isWhitespace || isBreakSpaceText(unit.text)) {
                                Text(
                                    text = unit.text,
                                    fontSize = baseFontSize,
                                    color = Color.Transparent,
                                    modifier = Modifier.breakSpace(true),
                                )
                            } else {
                                val span = (unit.endFrac - unit.startFrac)
                                val uProgress = if (!useWordTiming) {
                                    1f
                                } else if (span <= 0f) {
                                    if (segProgress >= unit.startFrac) 1f else 0f
                                } else {
                                    ((segProgress - unit.startFrac) / span).coerceIn(0f, 1f)
                                }
                                val uDuration = if (!useWordTiming || units.size == 1) {
                                    segDuration
                                } else {
                                    (segDuration * span).toLong().coerceAtLeast(1L)
                                }
                                val ord = runningOrdinal++
                                MvRubyAtom(
                                    text = unit.text,
                                    ruby = null,
                                    rubyPosition = rubyPosition,
                                    rubySpacingDp = rubySpacingDp,
                                    progress = uProgress,
                                    unitDurationMs = uDuration,
                                    useWordTiming = useWordTiming,
                                    wholeLineBreath = wholeLineBreath,
                                    showRubySlot = lineHasRuby,
                                    showRubyText = false,
                                    baseFontSize = baseFontSize,
                                    rubyFontSize = rubyFontSize,
                                    activeBaseWeight = activeBaseWeight,
                                    settledBaseWeight = settledBaseWeight,
                                    activeRubyWeight = activeRubyWeight,
                                    settledRubyWeight = settledRubyWeight,
                                    unplayedInk = unplayedInk,
                                    peakInk = peakInk,
                                    settledInk = settledInk,
                                    bloomTint = bloomTint,
                                    secondaryTint = secondaryHighlightTint,
                                    dropShadowColor = dropShadowColor,
                                    maxRisePx = maxRisePx,
                                    isFadingOut = isFadingBetweenLines,
                                    effectStyle = effectStyle,
                                    unitOrdinal = ord,
                                    sweepBlurDp = sweepBlurDp,
                                    sweepFeatherDp = sweepFeatherDp,
                                    stageVisibility = stageVisibility,
                                    calmNeutralColor = isCalmLine,
                                )
                            }
                        }
                    }
                }
            }

            val translation = line.distinctTranslation
            val bgTranslation = line.distinctBackgroundTranslation
            val hasSeparateBgSection = line.backgroundSegments.isNotEmpty()
            val transInk = if (isDarkTheme) Color(0xFFEFF2F9) else Color(0xFF1E263A)
            val transShadowColor = if (isDarkTheme) Color.Black.copy(alpha = 0.62f) else Color.White.copy(alpha = 0.65f)
            val transSp = (translationFontSizeSp * animatedScale).coerceIn(10f, 200f)

            if (hasSeparateBgSection && showTranslation && translation != null) {
                Spacer(modifier = Modifier.height((10.dp * animatedScale).coerceAtLeast(6.dp)))
                Text(
                    text = translation,
                    textAlign = lineTextAlign,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        color = transInk.copy(alpha = if (isFadingBetweenLines) 0.40f else 0.78f),
                        fontSize = transSp.sp,
                        lineHeight = (transSp * 1.35f).sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 0.6.sp,
                        shadow = Shadow(
                            color = transShadowColor,
                            offset = Offset(0f, if (isDarkTheme) 2f else 1f),
                            blurRadius = if (isDarkTheme) 12f else 6f,
                        ),
                    ),
                    modifier = Modifier.padding(
                        horizontal = if (horizontalAlignment == Alignment.CenterHorizontally) {
                            if (useWidePortraitLayout) 6.dp else 20.dp
                        } else {
                            4.dp
                        },
                    ),
                )
            }

            val bgResolvedHarmony = remember(
                hasSeparateBgSection,
                harmonyFollowMainStyle,
                harmonyScale,
                effectiveBaseSp,
                transSp,
                rubySpacingDp,
                clampedWeight,
                harmonyFontSizeSp,
                harmonyRubySizeRatio,
                harmonyTranslationFontSizeSp,
                harmonyRubySpacingDp,
                harmonyFontWeight,
                animatedScale,
            ) {
                if (hasSeparateBgSection) {
                    LyricVisualStyle.resolveHarmonyTypography(
                        followMainStyle = harmonyFollowMainStyle,
                        followMainScale = harmonyScale,
                        mainFontSizeSp = effectiveBaseSp,
                        mainRubySizeRatio = 0.39f,
                        mainTranslationFontSizeSp = transSp,
                        mainRubySpacingDp = rubySpacingDp,
                        mainFontWeight = clampedWeight,
                        customFontSizeSp = harmonyFontSizeSp * animatedScale,
                        customRubySizeRatio = harmonyRubySizeRatio,
                        customTranslationFontSizeSp = harmonyTranslationFontSizeSp * animatedScale,
                        customRubySpacingDp = harmonyRubySpacingDp,
                        customFontWeight = harmonyFontWeight,
                        maxFontSizeSp = 200f,
                        minCustomFontSizeSp = 8f,
                        minTranslationFontSizeSp = 8f,
                    )
                } else {
                    null
                }
            }

            if (hasSeparateBgSection && bgResolvedHarmony != null) {
                val bgBaseValue = bgResolvedHarmony.fontSizeSp
                val bgBaseSp = bgBaseValue.sp
                val bgRubySp = bgResolvedHarmony.rubyFontSizeSp.sp
                // MvRubyAtom applies computeScaledRubySpacingDp(rubySpacingDp, baseFontSize.value) internally,
                // so pass the unscaled stored value to avoid double scaling.
                val bgRubySpacingDp = if (harmonyFollowMainStyle) rubySpacingDp else harmonyRubySpacingDp
                val bgWeightVal = bgResolvedHarmony.fontWeight.coerceIn(100, 900)
                val bgActiveBaseWeight = FontWeight(bgWeightVal)
                val bgSettledBaseWeight = FontWeight((bgWeightVal - 100).coerceIn(100, 900))
                val bgActiveRubyWeight = FontWeight((bgWeightVal - 100).coerceIn(100, 800))
                val bgSettledRubyWeight = FontWeight((bgWeightVal - 200).coerceIn(100, 800))
                val bgHasRuby = remember(line.backgroundSegments, showRuby) {
                    showRuby && line.backgroundSegments.any { it.hasRuby }
                }
                val bgHasWordTiming = remember(line.backgroundSegments, line.startMs, line.endMs) {
                    line.backgroundSegments.size > 1 && line.backgroundSegments.any { it.startMs != line.startMs || it.endMs != line.endMs }
                }
                val bgUseWordTiming = (bgHasWordTiming || effectiveHasWordTiming) && !isFadingBetweenLines
                val harmonyWakeEasing = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
                val bgRowAlpha by animateFloatAsState(
                    targetValue = if (isFadingBetweenLines) 0.40f else 0.80f,
                    animationSpec = tween(durationMillis = 380, easing = harmonyWakeEasing),
                    label = "mv_harmony_alpha",
                )
                Spacer(modifier = Modifier.height((8.dp * animatedScale).coerceAtLeast(4.dp)))
                SpacePreferredWrapLayout(
                    horizontalAlignment = horizontalAlignment,
                    rowSpacing = 2.dp,
                    alignTop = bgHasRuby && rubyPosition == RubyPosition.UNDER,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = bgRowAlpha },
                ) {
                    var bgOrdinal = 0
                    val firstBgSeg = line.backgroundSegments.first()
                    val lastBgSeg = line.backgroundSegments.last()
                    val openParenProgress = if (!bgUseWordTiming || positionMs >= firstBgSeg.startMs) 1f else 0f
                    MvRubyAtom(
                        text = "(",
                        ruby = null,
                        rubyPosition = rubyPosition,
                        rubySpacingDp = bgRubySpacingDp,
                        progress = openParenProgress,
                        unitDurationMs = 1L,
                        useWordTiming = bgUseWordTiming,
                        wholeLineBreath = wholeLineBreath,
                        showRubySlot = bgHasRuby,
                        showRubyText = false,
                        baseFontSize = bgBaseSp,
                        rubyFontSize = bgRubySp,
                        activeBaseWeight = bgActiveBaseWeight,
                        settledBaseWeight = bgSettledBaseWeight,
                        activeRubyWeight = bgActiveRubyWeight,
                        settledRubyWeight = bgSettledRubyWeight,
                        unplayedInk = unplayedInk,
                        peakInk = peakInk,
                        settledInk = settledInk,
                        bloomTint = bloomTint,
                        secondaryTint = secondaryHighlightTint,
                        dropShadowColor = dropShadowColor,
                        maxRisePx = maxRisePx * 0.65f,
                        isFadingOut = isFadingBetweenLines,
                        effectStyle = effectStyle,
                        unitOrdinal = 0,
                        sweepBlurDp = sweepBlurDp,
                        sweepFeatherDp = sweepFeatherDp,
                        stageVisibility = stageVisibility,
                        calmNeutralColor = isCalmLine,
                    )
                    line.backgroundSegments.forEach { bgSeg ->
                        val segProgress = if (bgUseWordTiming) {
                            ((positionMs - bgSeg.startMs).toFloat() / bgSeg.durationMs.toFloat()).coerceIn(0f, 1f)
                        } else {
                            1f
                        }
                        val segDuration = if (bgUseWordTiming) bgSeg.durationMs else 1L
                        if (bgSeg.isWhitespace || isBreakSpaceText(bgSeg.text)) {
                            Text(
                                text = bgSeg.text,
                                fontSize = bgBaseSp,
                                color = Color.Transparent,
                                modifier = Modifier.breakSpace(true),
                            )
                        } else if (showRuby && bgSeg.hasRuby) {
                            val ord = bgOrdinal++
                            MvRubyAtom(
                                text = bgSeg.text,
                                ruby = bgSeg.ruby,
                                rubyPosition = rubyPosition,
                                rubySpacingDp = bgRubySpacingDp,
                                progress = segProgress,
                                unitDurationMs = segDuration,
                                useWordTiming = bgUseWordTiming,
                                wholeLineBreath = wholeLineBreath,
                                showRubySlot = bgHasRuby,
                                showRubyText = true,
                                baseFontSize = bgBaseSp,
                                rubyFontSize = bgRubySp,
                                activeBaseWeight = bgActiveBaseWeight,
                                settledBaseWeight = bgSettledBaseWeight,
                                activeRubyWeight = bgActiveRubyWeight,
                                settledRubyWeight = bgSettledRubyWeight,
                                unplayedInk = unplayedInk,
                                peakInk = peakInk,
                                settledInk = settledInk,
                                bloomTint = bloomTint,
                                secondaryTint = secondaryHighlightTint,
                                dropShadowColor = dropShadowColor,
                                maxRisePx = maxRisePx * 0.65f,
                                isFadingOut = isFadingBetweenLines,
                                effectStyle = effectStyle,
                                unitOrdinal = ord,
                                sweepBlurDp = sweepBlurDp,
                                sweepFeatherDp = sweepFeatherDp,
                                stageVisibility = stageVisibility,
                                calmNeutralColor = isCalmLine,
                            )
                        } else {
                            val bgUnits = remember(bgSeg.text) { splitIntoFloatUnits(bgSeg.text) }
                            bgUnits.forEach { unit ->
                                if (unit.isWhitespace || isBreakSpaceText(unit.text)) {
                                    Text(
                                        text = unit.text,
                                        fontSize = bgBaseSp,
                                        color = Color.Transparent,
                                        modifier = Modifier.breakSpace(true),
                                    )
                                } else {
                                    val span = (unit.endFrac - unit.startFrac)
                                    val uProgress = if (!bgUseWordTiming) {
                                        1f
                                    } else if (span <= 0f) {
                                        if (segProgress >= unit.startFrac) 1f else 0f
                                    } else {
                                        ((segProgress - unit.startFrac) / span).coerceIn(0f, 1f)
                                    }
                                    val uDuration = if (!bgUseWordTiming || bgUnits.size == 1) {
                                        segDuration
                                    } else {
                                        (segDuration * span).toLong().coerceAtLeast(1L)
                                    }
                                    val ord = bgOrdinal++
                                    MvRubyAtom(
                                        text = unit.text,
                                        ruby = null,
                                        rubyPosition = rubyPosition,
                                        rubySpacingDp = bgRubySpacingDp,
                                        progress = uProgress,
                                        unitDurationMs = uDuration,
                                        useWordTiming = bgUseWordTiming,
                                        wholeLineBreath = wholeLineBreath,
                                        showRubySlot = bgHasRuby,
                                        showRubyText = false,
                                        baseFontSize = bgBaseSp,
                                        rubyFontSize = bgRubySp,
                                        activeBaseWeight = bgActiveBaseWeight,
                                        settledBaseWeight = bgSettledBaseWeight,
                                        activeRubyWeight = bgActiveRubyWeight,
                                        settledRubyWeight = bgSettledRubyWeight,
                                        unplayedInk = unplayedInk,
                                        peakInk = peakInk,
                                        settledInk = settledInk,
                                        bloomTint = bloomTint,
                                        secondaryTint = secondaryHighlightTint,
                                        dropShadowColor = dropShadowColor,
                                        maxRisePx = maxRisePx * 0.65f,
                                        isFadingOut = isFadingBetweenLines,
                                        effectStyle = effectStyle,
                                        unitOrdinal = ord,
                                        sweepBlurDp = sweepBlurDp,
                                        sweepFeatherDp = sweepFeatherDp,
                                        stageVisibility = stageVisibility,
                                        calmNeutralColor = isCalmLine,
                                    )
                                }
                            }
                        }
                    }
                    val closeParenProgress = if (!bgUseWordTiming || positionMs >= lastBgSeg.endMs) 1f else 0f
                    MvRubyAtom(
                        text = ")",
                        ruby = null,
                        rubyPosition = rubyPosition,
                        rubySpacingDp = bgRubySpacingDp,
                        progress = closeParenProgress,
                        unitDurationMs = 1L,
                        useWordTiming = bgUseWordTiming,
                        wholeLineBreath = wholeLineBreath,
                        showRubySlot = bgHasRuby,
                        showRubyText = false,
                        baseFontSize = bgBaseSp,
                        rubyFontSize = bgRubySp,
                        activeBaseWeight = bgActiveBaseWeight,
                        settledBaseWeight = bgSettledBaseWeight,
                        activeRubyWeight = bgActiveRubyWeight,
                        settledRubyWeight = bgSettledRubyWeight,
                        unplayedInk = unplayedInk,
                        peakInk = peakInk,
                        settledInk = settledInk,
                        bloomTint = bloomTint,
                        secondaryTint = secondaryHighlightTint,
                        dropShadowColor = dropShadowColor,
                        maxRisePx = maxRisePx * 0.65f,
                        isFadingOut = isFadingBetweenLines,
                        effectStyle = effectStyle,
                        unitOrdinal = 0,
                        sweepBlurDp = sweepBlurDp,
                        sweepFeatherDp = sweepFeatherDp,
                        stageVisibility = stageVisibility,
                        calmNeutralColor = isCalmLine,
                    )
                }
            }

            if (hasSeparateBgSection && bgResolvedHarmony != null && showTranslation && bgTranslation != null) {
                val bgStartMsForTrans = remember(line.backgroundSegments) {
                    line.backgroundSegments.minOfOrNull { it.startMs } ?: line.startMs
                }
                val bgTransStarted = isFadingBetweenLines || positionMs >= bgStartMsForTrans
                val bgTransAlpha by animateFloatAsState(
                    targetValue = when {
                        isFadingBetweenLines -> 0.34f
                        bgTransStarted -> 0.66f
                        else -> 0.42f
                    },
                    animationSpec = tween(durationMillis = 380, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
                    label = "mv_harmony_trans_alpha",
                )
                Spacer(modifier = Modifier.height((4.dp * animatedScale).coerceAtLeast(2.dp)))
                val bgTransSp = bgResolvedHarmony.translationFontSizeSp.coerceIn(8f, 200f)
                Text(
                    text = "($bgTranslation)",
                    textAlign = lineTextAlign,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        color = transInk.copy(alpha = bgTransAlpha),
                        fontSize = bgTransSp.sp,
                        lineHeight = (bgTransSp * 1.32f).sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 0.4.sp,
                        shadow = Shadow(
                            color = transShadowColor,
                            offset = Offset(0f, if (isDarkTheme) 2f else 1f),
                            blurRadius = if (isDarkTheme) 10f else 6f,
                        ),
                    ),
                    modifier = Modifier.padding(
                        horizontal = if (horizontalAlignment == Alignment.CenterHorizontally) {
                            if (useWidePortraitLayout) 6.dp else 20.dp
                        } else {
                            4.dp
                        },
                    ),
                )
            }

            if (!hasSeparateBgSection && showTranslation && translation != null) {
                Spacer(modifier = Modifier.height((14.dp * animatedScale).coerceAtLeast(8.dp)))
                Text(
                    text = translation,
                    textAlign = lineTextAlign,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        color = transInk.copy(alpha = if (isFadingBetweenLines) 0.40f else 0.78f),
                        fontSize = transSp.sp,
                        lineHeight = (transSp * 1.35f).sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 0.6.sp,
                        shadow = Shadow(
                            color = transShadowColor,
                            offset = Offset(0f, if (isDarkTheme) 2f else 1f),
                            blurRadius = if (isDarkTheme) 12f else 6f,
                        ),
                    ),
                    modifier = Modifier.padding(
                        horizontal = if (horizontalAlignment == Alignment.CenterHorizontally) {
                            if (useWidePortraitLayout) 6.dp else 20.dp
                        } else {
                            4.dp
                        },
                    ),
                )
            }
        }
    }
}

/**
 * Calm, translucent preview of the upcoming lyric line displayed beneath the
 * interlude countdown so listeners know what vocal is entering next.
 */
@Composable
fun MvUpcomingLinePreview(
    line: LyricLine,
    baseFontSizeSp: Float,
    fontWeight: Int,
    showRuby: Boolean,
    showTranslation: Boolean,
    remainingSec: Int,
    showAgentLabel: Boolean = true,
    translationFontSizeSp: Float = 24f,
    rubyFontSizeSpOverride: Float? = null,
    useDirectTranslationFontSize: Boolean = false,
    isDarkTheme: Boolean = true,
    rubyPosition: RubyPosition = RubyPosition.OVER,
    rubySpacingDp: Float = 0f,
    horizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    availableHeightDp: Float? = null,
    useWidePortraitLayout: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val lineHasRuby = remember(line, showRuby) {
        showRuby && line.segments.any { it.hasRuby }
    }
    val previewWeight = FontWeight((fontWeight - 100).coerceIn(200, 700))
    val rubyWeight = FontWeight((fontWeight - 200).coerceIn(200, 600))
    val previewTextAlign = when (horizontalAlignment) {
        Alignment.Start -> TextAlign.Start
        Alignment.End -> TextAlign.End
        else -> TextAlign.Center
    }

    val targetAlpha = when {
        remainingSec <= 1 -> 0.72f
        remainingSec <= 2 -> 0.62f
        remainingSec <= 3 -> 0.52f
        else -> 0.38f
    }
    val animatedAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "mv_upcoming_alpha",
    )
    val inkBase = if (isDarkTheme) Color(0xFFF3F6FC) else Color(0xFF141B2D)
    val previewColor = inkBase.copy(alpha = animatedAlpha)
    val previewShadow = Shadow(
        color = if (isDarkTheme) Color.Black.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.52f),
        offset = Offset(0f, if (isDarkTheme) 1.5f else 1f),
        blurRadius = if (isDarkTheme) 8f else 5f,
    )

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val containerWidthDp = if (constraints.hasBoundedWidth) maxWidth.value else 0f
        val requestedSp = baseFontSizeSp.coerceIn(10f, 120f)
        val effectiveRubyRatio = if (rubyFontSizeSpOverride != null) {
            (rubyFontSizeSpOverride / requestedSp.coerceAtLeast(1f)).coerceIn(0.2f, 1.2f)
        } else {
            0.39f
        }
        val adaptiveMinSp = minOf(requestedSp, if (availableHeightDp != null && availableHeightDp < 150f) 10f else 12f)
        val effectiveSp = remember(
            line,
            requestedSp,
            containerWidthDp,
            availableHeightDp,
            showRuby,
            showTranslation,
            effectiveRubyRatio,
            adaptiveMinSp,
            density.fontScale,
        ) {
            if (containerWidthDp > 0f) {
                computeAdaptiveLyricFontSizeSp(
                    line = line,
                    requestedSp = requestedSp,
                    minSp = adaptiveMinSp,
                    availableWidthDp = containerWidthDp,
                    availableHeightDp = availableHeightDp,
                    showRuby = showRuby,
                    rubySizeRatio = effectiveRubyRatio,
                    hasExtraSecondaryLine = showTranslation && line.distinctTranslation != null,
                    maxPreferredRows = 3,
                    fontScale = density.fontScale,
                )
            } else {
                requestedSp.coerceAtMost(34f)
            }
        }
        val shrinkRatio = (effectiveSp / requestedSp.coerceAtLeast(1f)).coerceIn(0.48f, 1f)
        val baseFontSize = effectiveSp.sp
        val rubyFontSize = if (rubyFontSizeSpOverride != null) {
            (rubyFontSizeSpOverride * shrinkRatio).coerceIn(6f, 40f).sp
        } else {
            (effectiveSp * 0.39f).coerceIn(9f, effectiveSp.coerceAtLeast(9f)).sp
        }
        val previewRubySpacing = LyricVisualStyle.computeScaledRubySpacingDp(
            rubySpacingDp = rubySpacingDp,
            effectiveFontSizeSp = effectiveSp,
        ).dp
        val previewBaseLineHeight = (baseFontSize.value * 1.20f).sp
        val previewRubyLineHeight = (rubyFontSize.value * 1.42f).sp
        val previewTextPlatformStyle = PlatformTextStyle(includeFontPadding = true)
        val previewLineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None,
        )

        @Composable
        fun PreviewTokenAtom(
            text: String,
            ruby: String?,
            hasRuby: Boolean,
        ) {
            val showTokenRuby = showRuby && hasRuby
            val appFontFamily = LocalAppFontFamily.current ?: FontFamily.Default
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = if (lineHasRuby) Arrangement.spacedBy(previewRubySpacing) else Arrangement.Top,
                modifier = Modifier.padding(horizontal = if (showTokenRuby) 2.dp else 0.25.dp),
            ) {
                val basePart: @Composable () -> Unit = {
                    Text(
                        text = text,
                        style = TextStyle(
                            fontFamily = appFontFamily,
                            color = previewColor,
                            fontSize = baseFontSize,
                            lineHeight = previewBaseLineHeight,
                            fontWeight = previewWeight,
                            letterSpacing = if (showTokenRuby) 0.sp else 0.3.sp,
                            shadow = previewShadow,
                            platformStyle = previewTextPlatformStyle,
                            lineHeightStyle = previewLineHeightStyle,
                        ),
                        maxLines = 2,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val rubyPart: @Composable () -> Unit = {
                    if (lineHasRuby) {
                        val rubyStr = if (showTokenRuby) ruby.orEmpty() else " "
                        Text(
                            text = rubyStr,
                            style = TextStyle(
                                fontFamily = appFontFamily,
                                color = if (showTokenRuby) previewColor else Color.Transparent,
                                fontSize = rubyFontSize,
                                lineHeight = previewRubyLineHeight,
                                fontWeight = rubyWeight,
                                letterSpacing = 0.sp,
                                shadow = if (showTokenRuby) previewShadow else null,
                                platformStyle = previewTextPlatformStyle,
                                lineHeightStyle = previewLineHeightStyle,
                            ),
                            maxLines = 2,
                            softWrap = true,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 2.dp, vertical = 1.dp),
                        )
                    }
                }
                if (rubyPosition == RubyPosition.UNDER) {
                    basePart()
                    rubyPart()
                } else {
                    rubyPart()
                    basePart()
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = horizontalAlignment,
        ) {
            val vocalistLabel = line.agentLabel?.takeIf { it.isNotBlank() }
            if (showAgentLabel && vocalistLabel != null) {
                Text(
                    text = vocalistLabel,
                    fontSize = (effectiveSp * 0.34f).coerceIn(10f, 18f).sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.4.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = previewTextAlign,
                    color = inkBase.copy(alpha = (animatedAlpha * 0.72f).coerceIn(0f, 0.6f)),
                    style = TextStyle(shadow = previewShadow),
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            SpacePreferredWrapLayout(
                horizontalAlignment = horizontalAlignment,
                rowSpacing = 4.dp,
                alignTop = lineHasRuby && rubyPosition == RubyPosition.UNDER,
                modifier = Modifier.fillMaxWidth(),
            ) {
                line.segments.forEach { segment ->
                    if (segment.isWhitespace || isBreakSpaceText(segment.text)) {
                        Text(
                            text = segment.text,
                            fontSize = baseFontSize,
                            color = Color.Transparent,
                            modifier = Modifier.breakSpace(true),
                        )
                    } else if (showRuby && segment.hasRuby) {
                        PreviewTokenAtom(
                            text = segment.text,
                            ruby = segment.ruby,
                            hasRuby = true,
                        )
                    } else {
                        val units = remember(segment.text) { splitIntoFloatUnits(segment.text) }
                        units.forEach { unit ->
                            if (unit.isWhitespace || isBreakSpaceText(unit.text)) {
                                Text(
                                    text = unit.text,
                                    fontSize = baseFontSize,
                                    color = Color.Transparent,
                                    modifier = Modifier.breakSpace(true),
                                )
                            } else {
                                PreviewTokenAtom(
                                    text = unit.text,
                                    ruby = null,
                                    hasRuby = false,
                                )
                            }
                        }
                    }
                }
            }
            val translation = line.distinctTranslation
            if (showTranslation && translation != null) {
                Spacer(modifier = Modifier.height(6.dp))
                val maxAllowedTransSp = if (useDirectTranslationFontSize) {
                    if (availableHeightDp != null && availableHeightDp < 160f) {
                        (effectiveSp * 1.15f).coerceAtLeast(11f)
                    } else {
                        60f
                    }
                } else {
                    if (availableHeightDp != null && availableHeightDp < 240f) {
                        (effectiveSp * 0.85f).coerceAtLeast(11f)
                    } else {
                        120f
                    }
                }
                val previewTransSp = if (useDirectTranslationFontSize) {
                    (translationFontSizeSp * shrinkRatio).coerceIn(8f, maxAllowedTransSp)
                } else {
                    (translationFontSizeSp * 0.62f * shrinkRatio).coerceIn(11f, maxAllowedTransSp)
                }
                Text(
                    text = translation,
                    textAlign = previewTextAlign,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        color = inkBase.copy(alpha = (animatedAlpha * 0.72f).coerceIn(0f, 0.6f)),
                        fontSize = previewTransSp.sp,
                        lineHeight = (previewTransSp * 1.35f).sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 0.4.sp,
                        shadow = previewShadow,
                    ),
                    modifier = Modifier.padding(
                        horizontal = if (horizontalAlignment == Alignment.CenterHorizontally) {
                            if (useWidePortraitLayout) 6.dp else 20.dp
                        } else {
                            4.dp
                        },
                    ),
                )
            }
        }
    }
}

@Composable
private fun MvRubyAtom(
    text: String,
    ruby: String?,
    rubyPosition: RubyPosition,
    rubySpacingDp: Float = 0f,
    progress: Float,
    unitDurationMs: Long,
    useWordTiming: Boolean,
    wholeLineBreath: Float,
    showRubySlot: Boolean,
    showRubyText: Boolean,
    baseFontSize: TextUnit,
    rubyFontSize: TextUnit,
    activeBaseWeight: FontWeight,
    settledBaseWeight: FontWeight,
    activeRubyWeight: FontWeight,
    settledRubyWeight: FontWeight,
    unplayedInk: Color,
    peakInk: Color,
    settledInk: Color,
    bloomTint: Color,
    secondaryTint: Color,
    dropShadowColor: Color,
    maxRisePx: Float,
    isFadingOut: Boolean,
    effectStyle: MvLyricEffectStyle,
    unitOrdinal: Int,
    sweepBlurDp: Float = 0f,
    sweepFeatherDp: Float = 0f,
    stageVisibility: Float = 1f,
    calmNeutralColor: Boolean = false,
) {
    val density = LocalDensity.current
    val clampedProgress = progress.coerceIn(0f, 1f)
    val clampedBlurDp = sweepBlurDp.coerceIn(
        LyricVisualStyle.MIN_SWEEP_BLUR_DP,
        LyricVisualStyle.MAX_SWEEP_BLUR_DP,
    )
    val clampedFeatherDp = sweepFeatherDp.coerceIn(
        LyricVisualStyle.MIN_SWEEP_FEATHER_DP,
        LyricVisualStyle.MAX_SWEEP_FEATHER_DP,
    )
    val useFastClip = isPureClipSweep(clampedBlurDp, clampedFeatherDp)
    val blurPx = remember(density, clampedBlurDp) {
        if (clampedBlurDp <= 0.05f) 0f else with(density) { clampedBlurDp.dp.toPx() }
    }
    val featherPx = remember(density, clampedFeatherDp) {
        if (clampedFeatherDp <= 0.05f) 0f else with(density) { clampedFeatherDp.dp.toPx() }
    }
    val effectiveFeatherPx = remember(featherPx, blurPx) {
        maxOf(featherPx, blurPx * 0.85f)
    }
    val featherCache = remember(useFastClip) {
        if (useFastClip) null else FeatheredSweepCache()
    }
    val extraBlurPx = blurPx * 2.2f
    val isActive = useWordTiming && !isFadingOut && clampedProgress in 0.004f..0.996f
    val isSung = isFadingOut || !useWordTiming || clampedProgress >= 0.996f

    val transitionColorGain = if (calmNeutralColor) 0f else computeStageTransitionColorGain(stageVisibility)
    val durationBloomGain = if (calmNeutralColor) {
        0f
    } else if (isActive) {
        computeWordBloomDurationGain(unitDurationMs)
    } else {
        1f
    }
    val rawBloomEnergy = if (isActive) {
        sin(clampedProgress * PI).toFloat().coerceIn(0f, 1f).pow(0.72f)
    } else if (!useWordTiming && !isFadingOut) {
        wholeLineBreath * 0.78f
    } else {
        0f
    }
    val bloomEnergy = rawBloomEnergy * durationBloomGain * transitionColorGain

    val rawMotion = if (!useWordTiming || isFadingOut || calmNeutralColor) {
        AtomMotion()
    } else {
        computeAtomMotion(effectStyle, clampedProgress, unitDurationMs, maxRisePx, unitOrdinal)
    }
    val effectiveCharCount = maxOf(
        text.length.toFloat(),
        if (showRubyText && !ruby.isNullOrBlank()) ruby.orEmpty().length * 0.5f else 0f,
    )
    val motion = if (effectiveCharCount > 1f && (rawMotion.scaleX > 1f || rawMotion.scaleY > 1f)) {
        val factor = (1f / kotlin.math.sqrt(effectiveCharCount)).coerceIn(0.4f, 1f)
        rawMotion.copy(
            scaleX = if (rawMotion.scaleX > 1f) 1f + (rawMotion.scaleX - 1f) * factor else rawMotion.scaleX,
            scaleY = if (rawMotion.scaleY > 1f) 1f + (rawMotion.scaleY - 1f) * factor else rawMotion.scaleY,
        )
    } else {
        rawMotion
    }

    // Dynamic rotating prism/aurora/elastic accent colors per character
    val activeTint = when (effectStyle) {
        MvLyricEffectStyle.PRISM_WAVE -> {
            when (unitOrdinal % 4) {
                0 -> peakInk
                1 -> secondaryTint
                2 -> bloomTint
                else -> lerp(peakInk, secondaryTint, 0.5f)
            }
        }
        MvLyricEffectStyle.ELASTIC_POP -> if (unitOrdinal % 2 == 0) bloomTint else secondaryTint
        MvLyricEffectStyle.GLITCH_CYBER -> {
            val step = (clampedProgress * 12f).toInt()
            if ((step + unitOrdinal) % 2 == 0) bloomTint else secondaryTint
        }
        MvLyricEffectStyle.NEON_PULSE -> if (unitOrdinal % 2 == 0) bloomTint else secondaryTint
        MvLyricEffectStyle.CRYSTAL_SHATTER -> if (unitOrdinal % 2 == 0) bloomTint else secondaryTint
        MvLyricEffectStyle.HEARTBEAT_RHYTHM -> bloomTint
        else -> peakInk
    }

    val tailSettle = smoothStep(0.84f, 1.0f, clampedProgress)
    val activeColorMix = if (calmNeutralColor) 0f else (1f - tailSettle) * durationBloomGain * transitionColorGain

    // Effect-specific vertical gradient brushes preserved inside the unified horizontal wipe layer
    val verticalEffectBrush: Brush? = if (isActive && activeColorMix > 0.05f) {
        when (effectStyle) {
            MvLyricEffectStyle.FLAME_RISE -> Brush.verticalGradient(
                0f to secondaryTint,
                0.55f to bloomTint,
                1f to lerp(bloomTint, Color(0xFFFF3B14), 0.48f),
            )
            MvLyricEffectStyle.SUNSET_EMBER -> Brush.verticalGradient(
                0f to bloomTint,
                0.55f to secondaryTint,
                1f to lerp(bloomTint, Color(0xFFCC3B2E), 0.38f),
            )
            else -> null
        }
    } else {
        null
    }

    val sungColor: Color = when {
        isActive -> {
            val rawTone = when (effectStyle) {
                MvLyricEffectStyle.TYPEWRITER_FOCUS -> activeTint
                MvLyricEffectStyle.AURORA_SWEEP -> lerp(secondaryTint, bloomTint, sin(clampedProgress * PI).toFloat().coerceIn(0f, 1f))
                MvLyricEffectStyle.GOLD_CINEMA -> lerp(settledInk, bloomTint, 0.55f + 0.45f * bloomEnergy)
                MvLyricEffectStyle.GLITCH_CYBER -> {
                    val flicker = if (clampedProgress < 0.25f && ((clampedProgress * 28f).toInt() % 2 == 0)) 0.65f else 1.0f
                    lerp(settledInk, activeTint, flicker)
                }
                MvLyricEffectStyle.STARBURST_BLOOM -> lerp(bloomTint, secondaryTint, bloomEnergy)
                MvLyricEffectStyle.FLAME_RISE -> lerp(bloomTint, secondaryTint, bloomEnergy * 0.8f)
                MvLyricEffectStyle.WATER_RIPPLE -> lerp(bloomTint, secondaryTint, (sin(clampedProgress * PI * 2f).toFloat() * 0.5f + 0.5f))
                MvLyricEffectStyle.STARDUST_DRIFT -> lerp(bloomTint, secondaryTint, bloomEnergy * 0.9f)
                MvLyricEffectStyle.CRYSTAL_SHATTER -> lerp(activeTint, settledInk, 0.2f * clampedProgress)
                MvLyricEffectStyle.SUNSET_EMBER -> lerp(bloomTint, secondaryTint, bloomEnergy * 0.72f)
                MvLyricEffectStyle.INK_BLOOM -> lerp(settledInk, bloomTint, bloomEnergy * 0.65f)
                MvLyricEffectStyle.HEARTBEAT_RHYTHM -> lerp(bloomTint, secondaryTint, bloomEnergy)
                else -> lerp(settledInk, activeTint, bloomEnergy)
            }
            lerp(settledInk, rawTone, activeColorMix)
        }
        isSung && !useWordTiming && !isFadingOut -> lerp(settledInk, activeTint, bloomEnergy * 0.82f)
        else -> settledInk
    }

    val unplayedBaseShadow = Shadow(
        color = dropShadowColor,
        offset = Offset(0f, 2f),
        blurRadius = 7f,
    )
    val unplayedRubyShadow = Shadow(
        color = dropShadowColor,
        offset = Offset(0f, 1f),
        blurRadius = 4f,
    )

    val useColoredShadow = !calmNeutralColor && !isFadingOut && bloomEnergy > 0.05f && (isActive || !useWordTiming)
    val sharedShadow = if (useColoredShadow) {
        when (effectStyle) {
            MvLyricEffectStyle.KARAOKE_CLASSIC -> Shadow(
                color = Color.Black.copy(alpha = 0.72f),
                offset = Offset(0f, 3f),
                blurRadius = 6f,
            )
            MvLyricEffectStyle.NEON_PULSE -> Shadow(
                color = activeTint.copy(alpha = (0.62f + 0.36f * bloomEnergy).coerceIn(0f, 0.98f)),
                offset = Offset.Zero,
                blurRadius = 26f + 28f * bloomEnergy,
            )
            MvLyricEffectStyle.GOLD_CINEMA -> Shadow(
                color = bloomTint.copy(alpha = (0.42f + 0.44f * bloomEnergy).coerceIn(0f, 0.88f)),
                offset = Offset(0f, 1f),
                blurRadius = 20f + 22f * bloomEnergy,
            )
            MvLyricEffectStyle.AURORA_SWEEP -> Shadow(
                color = lerp(bloomTint, secondaryTint, 0.45f).copy(alpha = (0.45f + 0.42f * bloomEnergy).coerceIn(0f, 0.90f)),
                offset = Offset.Zero,
                blurRadius = 24f + 22f * bloomEnergy,
            )
            MvLyricEffectStyle.TYPEWRITER_FOCUS -> Shadow(
                color = bloomTint.copy(alpha = (0.35f + 0.40f * bloomEnergy).coerceIn(0f, 0.78f)),
                offset = Offset(0f, 2f),
                blurRadius = 14f + 10f * bloomEnergy,
            )
            MvLyricEffectStyle.PRISM_WAVE -> Shadow(
                color = activeTint.copy(alpha = (0.48f + 0.40f * bloomEnergy).coerceIn(0f, 0.90f)),
                offset = Offset.Zero,
                blurRadius = 22f + 22f * bloomEnergy,
            )
            MvLyricEffectStyle.ELASTIC_POP -> Shadow(
                color = activeTint.copy(alpha = (0.44f + 0.38f * bloomEnergy).coerceIn(0f, 0.85f)),
                offset = Offset(0f, 3f),
                blurRadius = 18f + 18f * bloomEnergy,
            )
            MvLyricEffectStyle.KINETIC_SLIDE -> Shadow(
                color = bloomTint.copy(alpha = (0.45f + 0.40f * bloomEnergy).coerceIn(0f, 0.88f)),
                offset = Offset(-12f * (1f - clampedProgress), 0f),
                blurRadius = 18f + 16f * bloomEnergy,
            )
            MvLyricEffectStyle.GLITCH_CYBER -> {
                val shift = if (clampedProgress < 0.75f) (if ((clampedProgress * 18f).toInt() % 2 == 0) 10f else -10f) else 0f
                Shadow(
                    color = secondaryTint.copy(alpha = (0.68f + 0.28f * bloomEnergy).coerceIn(0f, 0.98f)),
                    offset = Offset(shift, 0f),
                    blurRadius = 12f + 14f * bloomEnergy,
                )
            }
            MvLyricEffectStyle.STARBURST_BLOOM -> Shadow(
                color = bloomTint.copy(alpha = (0.65f + 0.33f * bloomEnergy).coerceIn(0f, 0.98f)),
                offset = Offset.Zero,
                blurRadius = 26f + 36f * bloomEnergy,
            )
            MvLyricEffectStyle.FLOAT_DREAM -> Shadow(
                color = lerp(bloomTint, secondaryTint, 0.5f).copy(alpha = (0.40f + 0.38f * bloomEnergy).coerceIn(0f, 0.82f)),
                offset = Offset(0f, 4f),
                blurRadius = 24f + 22f * bloomEnergy,
            )
            MvLyricEffectStyle.FLAME_RISE -> Shadow(
                color = bloomTint.copy(alpha = (0.58f + 0.38f * bloomEnergy).coerceIn(0f, 0.96f)),
                offset = Offset(0f, -6f * bloomEnergy),
                blurRadius = 22f + 26f * bloomEnergy,
            )
            MvLyricEffectStyle.WATER_RIPPLE -> Shadow(
                color = bloomTint.copy(alpha = (0.44f + 0.38f * bloomEnergy).coerceIn(0f, 0.88f)),
                offset = Offset(0f, 3f),
                blurRadius = 20f + 20f * bloomEnergy,
            )
            MvLyricEffectStyle.STARDUST_DRIFT -> Shadow(
                color = lerp(bloomTint, secondaryTint, 0.45f).copy(alpha = (0.48f + 0.42f * bloomEnergy).coerceIn(0f, 0.92f)),
                offset = Offset(0f, -2f),
                blurRadius = 22f + 26f * bloomEnergy,
            )
            MvLyricEffectStyle.CRYSTAL_SHATTER -> Shadow(
                color = secondaryTint.copy(alpha = (0.52f + 0.40f * bloomEnergy).coerceIn(0f, 0.94f)),
                offset = Offset(3f * (if (unitOrdinal % 2 == 0) 1f else -1f), 1f),
                blurRadius = 14f + 16f * bloomEnergy,
            )
            MvLyricEffectStyle.SUNSET_EMBER -> Shadow(
                color = bloomTint.copy(alpha = (0.46f + 0.40f * bloomEnergy).coerceIn(0f, 0.90f)),
                offset = Offset(0f, -4f * bloomEnergy),
                blurRadius = 22f + 22f * bloomEnergy,
            )
            MvLyricEffectStyle.INK_BLOOM -> Shadow(
                color = bloomTint.copy(alpha = (0.34f + 0.36f * bloomEnergy).coerceIn(0f, 0.74f)),
                offset = Offset.Zero,
                blurRadius = 18f + 24f * bloomEnergy,
            )
            MvLyricEffectStyle.HEARTBEAT_RHYTHM -> Shadow(
                color = bloomTint.copy(alpha = (0.56f + 0.40f * bloomEnergy).coerceIn(0f, 0.96f)),
                offset = Offset.Zero,
                blurRadius = 24f + 30f * bloomEnergy,
            )
            MvLyricEffectStyle.LUMINOUS_UNFOLD -> Shadow(
                color = bloomTint.copy(alpha = (0.30f + 0.44f * bloomEnergy).coerceIn(0f, 0.78f)),
                offset = Offset.Zero,
                blurRadius = 18f + 20f * bloomEnergy,
            )
        }
    } else {
        Shadow(
            color = dropShadowColor,
            offset = Offset(0f, 2f),
            blurRadius = if (isSung) 12f else 7f,
        )
    }
    val effectiveSharedShadow = if (isActive && extraBlurPx > 0.5f) {
        sharedShadow.copy(blurRadius = sharedShadow.blurRadius + extraBlurPx)
    } else {
        sharedShadow
    }

    val rubyShadow = if (useColoredShadow) {
        Shadow(
            color = effectiveSharedShadow.color.copy(alpha = (effectiveSharedShadow.color.alpha * 0.72f).coerceIn(0f, 0.78f)),
            offset = Offset(
                x = (effectiveSharedShadow.offset.x * 0.22f).coerceIn(-2.0f, 2.0f),
                y = (effectiveSharedShadow.offset.y * 0.22f).coerceIn(-1.5f, 1.5f),
            ),
            blurRadius = (effectiveSharedShadow.blurRadius * 0.38f + extraBlurPx * 0.25f).coerceIn(2f, 36f),
        )
    } else {
        Shadow(
            color = dropShadowColor,
            offset = Offset(0f, 1f),
            blurRadius = if (isSung) 6f else 4f,
        )
    }

    // Explicit line heights & CJK-safe font padding prevent inheriting Material 3 bodyLarge's 22.sp lineHeight,
    // which otherwise clips tall kana/dakuten and scaled ruby glyphs inside the Text layout box.
    val baseLineHeight = (baseFontSize.value * 1.20f).sp
    val rubyLineHeight = (rubyFontSize.value * 1.42f).sp
    val rubySpacing = LyricVisualStyle.computeScaledRubySpacingDp(
        rubySpacingDp = rubySpacingDp,
        effectiveFontSizeSp = baseFontSize.value,
    ).dp
    val cjkSafePlatformStyle = remember { PlatformTextStyle(includeFontPadding = true) }
    val unclippedLineHeightStyle = remember {
        LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None,
        )
    }

    val hasVisibleRuby = showRubyText && !ruby.isNullOrBlank()
    val baseLetterSpacing = if (hasVisibleRuby) 0.sp else 0.4.sp
    // Keep FontWeight identical across unsung and sung layers so both align pixel-for-pixel during wipe.
    val atomBaseWeight = if (isActive) activeBaseWeight else settledBaseWeight
    val atomRubyWeight = if (isActive) activeRubyWeight else settledRubyWeight

    @Composable
    fun AtomColumn(isSungLayer: Boolean) {
        val appFontFamily = LocalAppFontFamily.current ?: FontFamily.Default
        val layerBaseShadow = if (isSungLayer) effectiveSharedShadow else unplayedBaseShadow
        val layerRubyShadow = if (isSungLayer) rubyShadow else unplayedRubyShadow
        val baseStyle = if (isSungLayer && verticalEffectBrush != null) {
            TextStyle(
                fontFamily = appFontFamily,
                brush = verticalEffectBrush,
                fontSize = baseFontSize,
                lineHeight = baseLineHeight,
                fontWeight = atomBaseWeight,
                letterSpacing = baseLetterSpacing,
                shadow = layerBaseShadow,
                platformStyle = cjkSafePlatformStyle,
                lineHeightStyle = unclippedLineHeightStyle,
            )
        } else {
            TextStyle(
                fontFamily = appFontFamily,
                color = if (isSungLayer) sungColor else unplayedInk,
                fontSize = baseFontSize,
                lineHeight = baseLineHeight,
                fontWeight = atomBaseWeight,
                letterSpacing = baseLetterSpacing,
                shadow = layerBaseShadow,
                platformStyle = cjkSafePlatformStyle,
                lineHeightStyle = unclippedLineHeightStyle,
            )
        }
        val baseText: @Composable () -> Unit = {
            Text(
                text = text,
                style = baseStyle,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible,
                modifier = Modifier.padding(horizontal = 1.dp, vertical = 1.dp),
            )
        }
        val rubyText: @Composable () -> Unit = {
            if (showRubySlot) {
                val safeRuby = ruby
                if (!showRubyText || safeRuby.isNullOrBlank()) {
                    Text(
                        text = " ",
                        style = TextStyle(
                            fontFamily = appFontFamily,
                            color = Color.Transparent,
                            fontSize = rubyFontSize,
                            lineHeight = rubyLineHeight,
                            platformStyle = cjkSafePlatformStyle,
                            lineHeightStyle = unclippedLineHeightStyle,
                        ),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
                    )
                } else {
                    val keepRubySingleLine = safeRuby.length <= 10
                    Text(
                        text = safeRuby,
                        style = TextStyle(
                            fontFamily = appFontFamily,
                            color = if (isSungLayer) sungColor else unplayedInk,
                            fontSize = rubyFontSize,
                            lineHeight = rubyLineHeight,
                            fontWeight = atomRubyWeight,
                            letterSpacing = 0.sp,
                            shadow = layerRubyShadow,
                            platformStyle = cjkSafePlatformStyle,
                            lineHeightStyle = unclippedLineHeightStyle,
                        ),
                        textAlign = TextAlign.Center,
                        maxLines = if (keepRubySingleLine) 1 else 2,
                        softWrap = !keepRubySingleLine,
                        overflow = TextOverflow.Visible,
                        modifier = Modifier.padding(horizontal = 3.dp, vertical = 2.dp),
                    )
                }
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = if (showRubySlot) Arrangement.spacedBy(rubySpacing) else Arrangement.Top,
            modifier = Modifier.padding(horizontal = if (hasVisibleRuby) 2.5.dp else 0.5.dp),
        ) {
            if (rubyPosition == RubyPosition.UNDER) {
                baseText()
                rubyText()
            } else {
                rubyText()
                baseText()
            }
        }
    }

    val glyphSafePadPx = remember(density, rubyFontSize, baseFontSize) {
        with(density) {
            maxOf(rubyFontSize.value * 0.30f, baseFontSize.value * 0.14f, 6f).dp.toPx()
        }
    }
    val extraPadPx = maxOf(blurPx * 2.6f, effectiveSharedShadow.blurRadius * 1.4f, glyphSafePadPx).coerceAtMost(96f)

    // Treat ruby and base text as a single unified horizontal wipe unit (identical to Karaoke).
    val sweepModifier = Modifier.drawWithContent {
        if (useFastClip || featherCache == null) {
            drawClippedSweep(
                progress = clampedProgress,
                strokeBleedPx = 0f,
                extraPadPx = extraPadPx,
            )
        } else {
            drawFeatheredSweep(
                progress = clampedProgress,
                strokeBleedPx = 0f,
                featherPx = effectiveFeatherPx,
                extraPadPx = extraPadPx,
                cache = featherCache,
            )
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .zIndex(if (isActive) 2f else if (isSung) 0.5f else 0f)
            .graphicsLayer {
                clip = false
                translationX = motion.translationX
                translationY = motion.translationY
                scaleX = motion.scaleX
                scaleY = motion.scaleY
                rotationZ = motion.rotationZ
            },
    ) {
        when {
            isSung -> AtomColumn(isSungLayer = true)
            !isActive -> AtomColumn(isSungLayer = false)
            else -> {
                AtomColumn(isSungLayer = false)
                Box(modifier = sweepModifier) {
                    AtomColumn(isSungLayer = true)
                }
            }
        }
    }
}
