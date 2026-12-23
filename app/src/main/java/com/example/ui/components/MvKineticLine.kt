package com.example.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.LyricLine
import com.example.model.LyricThemePalette
import com.example.model.RubyPosition
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

enum class MvLyricEffectStyle(@StringRes val labelRes: Int) {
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
        MvLyricEffectStyle.LUMINOUS_UNFOLD -> {
            val emerge = easeOutCubic((p / 0.48f).coerceIn(0f, 1f))
            val heldBonus = if (unitDurationMs >= 650L) 0.55f else 0.28f
            val swell = 0.94f + 0.06f * emerge + piWave * (0.09f + if (unitDurationMs >= 900L) 0.06f else 0f)
            AtomMotion(
                translationY = (1f - emerge) * maxRisePx * 1.45f - piWave * maxRisePx * heldBonus,
                scaleX = swell,
                scaleY = swell,
            )
        }
        MvLyricEffectStyle.AURORA_SWEEP -> {
            val emerge = easeOutCubic((p / 0.45f).coerceIn(0f, 1f))
            val wave = sin(p * PI * 1.2f).toFloat()
            val s = 0.96f + 0.04f * emerge + piWave * 0.12f
            AtomMotion(
                translationX = sin(p * PI * 2f).toFloat() * maxRisePx * 0.35f * dir,
                translationY = (1f - emerge) * maxRisePx * 1.1f - wave * maxRisePx * 1.25f,
                scaleX = s,
                scaleY = s,
                rotationZ = wave * 4.0f * dir,
            )
        }
        MvLyricEffectStyle.NEON_PULSE -> {
            val pop = dampedElastic((p / 0.58f).coerceIn(0f, 1f))
            val beat = sin(p * PI).toFloat().coerceIn(0f, 1f)
            val s = (0.86f + 0.14f * pop) + beat * 0.18f
            AtomMotion(
                translationY = -beat * maxRisePx * 1.35f,
                scaleX = s,
                scaleY = s,
                rotationZ = beat * 6.5f * dir,
            )
        }
        MvLyricEffectStyle.TYPEWRITER_FOCUS -> {
            val slam = easeOutBack((p / 0.42f).coerceIn(0f, 1f))
            val focusSettle = easeOutCubic((p / 0.55f).coerceIn(0f, 1f))
            val s = (1.36f - 0.36f * focusSettle).coerceIn(0.95f, 1.42f)
            AtomMotion(
                translationY = (1f - slam) * maxRisePx * 0.45f,
                scaleX = s,
                scaleY = s,
            )
        }
        MvLyricEffectStyle.GOLD_CINEMA -> {
            val glide = easeOutCubic((p / 0.65f).coerceIn(0f, 1f))
            val s = 0.94f + 0.06f * glide + piWave * 0.11f
            AtomMotion(
                translationY = (1f - glide) * maxRisePx * 1.15f - piWave * maxRisePx * 0.45f,
                scaleX = s,
                scaleY = s,
                rotationZ = (1f - glide) * -3.5f,
            )
        }
        MvLyricEffectStyle.PRISM_WAVE -> {
            val hop = sin(p * PI).toFloat().coerceIn(0f, 1f)
            val sway = sin(p * PI * 2f).toFloat()
            val s = 0.92f + hop * 0.24f
            AtomMotion(
                translationX = sway * maxRisePx * 0.45f * dir,
                translationY = -hop * maxRisePx * 3.1f * (if (unitOrdinal % 2 == 0) 1.0f else 0.78f),
                scaleX = s,
                scaleY = s,
                rotationZ = hop * 9.0f * dir,
            )
        }
        MvLyricEffectStyle.ELASTIC_POP -> {
            val spring = dampedElastic((p / 0.78f).coerceIn(0f, 1f))
            val squash = sin(p * PI * 2f).toFloat() * (1f - p)
            val sx = (0.64f + 0.36f * spring + squash * 0.22f).coerceIn(0.55f, 1.45f)
            val sy = (0.64f + 0.36f * spring - squash * 0.18f).coerceIn(0.55f, 1.45f)
            AtomMotion(
                translationY = (1f - spring) * maxRisePx * 2.2f - piWave * maxRisePx * 1.6f,
                scaleX = sx,
                scaleY = sy,
                rotationZ = (1f - spring) * 11f * dir,
            )
        }
        MvLyricEffectStyle.KINETIC_SLIDE -> {
            val whip = easeOutBack((p / 0.52f).coerceIn(0f, 1f))
            val slideIn = (1f - whip) * maxRisePx * 4.4f * (if (unitOrdinal % 2 == 0) -1f else 0.75f)
            val s = 0.96f + piWave * 0.14f
            AtomMotion(
                translationX = slideIn,
                translationY = -piWave * maxRisePx * 0.5f,
                scaleX = s * (1f + (1f - easeOutCubic((p / 0.45f).coerceIn(0f, 1f))) * 0.18f),
                scaleY = s,
                rotationZ = (1f - easeOutCubic((p / 0.55f).coerceIn(0f, 1f))) * -12f,
            )
        }
        MvLyricEffectStyle.GLITCH_CYBER -> {
            val decay = (1f - p).pow(1.6f)
            val stepIdx = (p * 14f).toInt()
            val jx = if (p < 0.72f) (((stepIdx * 37 + unitOrdinal * 17) % 11) - 5) / 5f * maxRisePx * 1.4f * decay else 0f
            val jy = if (p < 0.72f) (((stepIdx * 53 + unitOrdinal * 13) % 9) - 4) / 4f * maxRisePx * 0.9f * decay else 0f
            val pulse = if (stepIdx % 3 == 0 && p < 0.55f) 1.16f else 1.0f + piWave * 0.08f
            AtomMotion(
                translationX = jx,
                translationY = jy,
                scaleX = pulse,
                scaleY = if (stepIdx % 4 == 1 && p < 0.45f) 0.90f else pulse,
                rotationZ = if (p < 0.55f) jx * 0.18f else 0f,
            )
        }
        MvLyricEffectStyle.STARBURST_BLOOM -> {
            val flare = easeOutBack((p / 0.45f).coerceIn(0f, 1f))
            val burst = sin(p * PI).toFloat().coerceIn(0f, 1f).pow(0.75f)
            val s = 0.88f + 0.12f * flare + burst * 0.24f
            AtomMotion(
                translationY = -burst * maxRisePx * 1.4f,
                scaleX = s,
                scaleY = s,
                rotationZ = burst * 5.0f * dir,
            )
        }
        MvLyricEffectStyle.FLOAT_DREAM -> {
            val floatArc = sin(p * PI).toFloat().coerceIn(0f, 1f)
            val sway = sin(p * PI * 1.5f + unitOrdinal * 0.5f).toFloat()
            val s = 0.97f + floatArc * 0.13f
            AtomMotion(
                translationX = sway * maxRisePx * 0.85f,
                translationY = -floatArc * maxRisePx * 2.5f + (1f - easeOutCubic(p)) * maxRisePx * 1.2f,
                scaleX = s,
                scaleY = s,
                rotationZ = sway * 7.5f,
            )
        }
        MvLyricEffectStyle.FLAME_RISE -> {
            val rise = easeOutCubic((p / 0.52f).coerceIn(0f, 1f))
            val flicker = sin(p * PI * 4f + unitOrdinal * 1.1f).toFloat() * (1f - p * 0.5f)
            val s = 0.92f + 0.08f * rise + piWave * 0.18f + flicker * 0.035f
            AtomMotion(
                translationX = flicker * maxRisePx * 0.28f,
                translationY = (1f - rise) * maxRisePx * 2.8f - piWave * maxRisePx * 1.6f,
                scaleX = s * (1f - flicker * 0.03f),
                scaleY = s * (1f + piWave * 0.08f),
                rotationZ = flicker * 4.5f,
            )
        }
    }
}

/**
 * Bold, expressive cinema-grade MV subtitle renderer with 12 distinct kinetic effects.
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
    fontWeight: Int = 600,
    isDarkTheme: Boolean = true,
    effectStyle: MvLyricEffectStyle = MvLyricEffectStyle.LUMINOUS_UNFOLD,
    followCoverColor: Boolean = true,
    isFadingBetweenLines: Boolean = false,
    isSecondaryOverlap: Boolean = false,
    rubyPosition: RubyPosition = RubyPosition.OVER,
    horizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    availableHeightDp: Float? = null,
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
        (showTranslation && line.distinctTranslation != null)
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

    val useWordTiming = line.hasWordTiming && !isFadingBetweenLines
    val lineProgress = remember(positionMs, line.startMs, line.endMs) {
        ((positionMs - line.startMs).toFloat() / line.durationMs.toFloat()).coerceIn(0f, 1f)
    }

    val wholeLineReveal = if (!line.hasWordTiming && !isFadingBetweenLines) {
        easeOutCubic((lineProgress / 0.24f).coerceIn(0f, 1f))
    } else {
        1f
    }
    val wholeLineBreath = if (!line.hasWordTiming && !isFadingBetweenLines) {
        sin(lineProgress * PI).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val maxRisePx = remember(density, animatedScale) {
        with(density) { (7.5f * animatedScale.coerceIn(0.65f, 1.05f)).dp.toPx() }
    }

    // Distinct whole-line motion for LRC lyrics without word timing
    val lineMotion = remember(effectStyle, wholeLineReveal, wholeLineBreath, lineProgress, maxRisePx, useWordTiming, isFadingBetweenLines) {
        if (useWordTiming || isFadingBetweenLines) {
            AtomMotion()
        } else {
            when (effectStyle) {
                MvLyricEffectStyle.ELASTIC_POP -> {
                    val sp = dampedElastic((lineProgress / 0.35f).coerceIn(0f, 1f))
                    AtomMotion(
                        translationY = (1f - sp) * maxRisePx * 2.2f,
                        scaleX = (0.76f + 0.24f * sp).coerceIn(0.7f, 1.25f),
                        scaleY = (0.76f + 0.24f * sp).coerceIn(0.7f, 1.25f),
                    )
                }
                MvLyricEffectStyle.KINETIC_SLIDE -> {
                    val whip = easeOutBack((lineProgress / 0.28f).coerceIn(0f, 1f))
                    AtomMotion(
                        translationX = (1f - whip) * maxRisePx * 5.0f,
                        rotationZ = (1f - wholeLineReveal) * -4.5f,
                        scaleX = 0.96f + 0.04f * wholeLineReveal,
                        scaleY = 0.96f + 0.04f * wholeLineReveal,
                    )
                }
                MvLyricEffectStyle.GLITCH_CYBER -> {
                    val step = (lineProgress * 24f).toInt()
                    val decay = if (lineProgress < 0.22f) (1f - lineProgress / 0.22f) else 0f
                    AtomMotion(
                        translationX = (((step * 19) % 7) - 3) * maxRisePx * 0.45f * decay,
                        translationY = (((step * 31) % 5) - 2) * maxRisePx * 0.25f * decay,
                        scaleX = 1f + wholeLineBreath * 0.03f,
                        scaleY = 1f + wholeLineBreath * 0.03f,
                    )
                }
                MvLyricEffectStyle.TYPEWRITER_FOCUS -> {
                    val s = 1.24f - 0.24f * wholeLineReveal
                    AtomMotion(scaleX = s, scaleY = s)
                }
                MvLyricEffectStyle.FLOAT_DREAM -> {
                    val sway = sin(lineProgress * PI * 2f).toFloat()
                    AtomMotion(
                        translationX = sway * maxRisePx * 0.7f,
                        translationY = -wholeLineBreath * maxRisePx * 1.4f + (1f - wholeLineReveal) * maxRisePx * 1.6f,
                        rotationZ = sway * 1.6f,
                        scaleX = 0.98f + 0.035f * wholeLineBreath,
                        scaleY = 0.98f + 0.035f * wholeLineBreath,
                    )
                }
                MvLyricEffectStyle.FLAME_RISE -> {
                    AtomMotion(
                        translationY = (1f - wholeLineReveal) * maxRisePx * 2.6f - wholeLineBreath * maxRisePx * 0.8f,
                        scaleX = 0.96f + 0.04f * wholeLineReveal + 0.03f * wholeLineBreath,
                        scaleY = 0.96f + 0.04f * wholeLineReveal + 0.045f * wholeLineBreath,
                    )
                }
                else -> {
                    val s = 0.955f + 0.045f * wholeLineReveal + 0.032f * wholeLineBreath
                    AtomMotion(
                        translationY = (1f - wholeLineReveal) * maxRisePx * 1.6f - wholeLineBreath * maxRisePx * 0.5f,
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
            .graphicsLayer { alpha = contentAlpha },
    ) {
        val containerWidthDp = if (constraints.hasBoundedWidth) maxWidth.value else 0f
        val requestedScaledSp = (baseFontSizeSp * animatedScale).coerceIn(14f, 200f)
        val effectiveBaseSp = remember(
            line,
            requestedScaledSp,
            containerWidthDp,
            availableHeightDp,
            showRuby,
            hasSecondaryLine,
        ) {
            if (containerWidthDp > 0f) {
                computeAdaptiveLyricFontSizeSp(
                    line = line,
                    requestedSp = requestedScaledSp,
                    minSp = 14f,
                    availableWidthDp = containerWidthDp,
                    availableHeightDp = availableHeightDp,
                    showRuby = showRuby,
                    rubySizeRatio = 0.39f,
                    hasExtraSecondaryLine = hasSecondaryLine,
                    maxPreferredRows = if (availableHeightDp != null && availableHeightDp > 0f) 4 else 3,
                )
            } else {
                requestedScaledSp.coerceAtMost(70f)
            }
        }
        val baseFontSize = effectiveBaseSp.sp
        val rubyFontSize = (effectiveBaseSp * 0.39f).coerceIn(10f, effectiveBaseSp.coerceAtLeast(10f)).sp

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = horizontalAlignment,
        ) {
            SpacePreferredWrapLayout(
                horizontalAlignment = horizontalAlignment,
                rowSpacing = (8.dp * animatedScale).coerceAtLeast(3.dp),
                alignTop = lineHasRuby && rubyPosition == RubyPosition.UNDER,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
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
                                )
                            }
                        }
                    }
                }
            }

            if (line.backgroundSegments.isNotEmpty()) {
                Spacer(modifier = Modifier.height((8.dp * animatedScale).coerceAtLeast(4.dp)))
                val bgText = remember(line.backgroundSegments) {
                    line.backgroundSegments.joinToString("") { it.text }
                }
                Text(
                    text = bgText,
                    fontSize = (effectiveBaseSp * 0.52f).coerceIn(13f, 38f).sp,
                    fontWeight = settledRubyWeight,
                    letterSpacing = 0.4.sp,
                    textAlign = lineTextAlign,
                    color = softTint.copy(alpha = if (isFadingBetweenLines) 0.36f else 0.72f),
                    style = TextStyle(
                        shadow = Shadow(
                            color = dropShadowColor,
                            offset = Offset(0f, 2f),
                            blurRadius = 10f,
                        ),
                    ),
                )
            }

            val translation = line.distinctTranslation
            if (showTranslation && translation != null) {
                Spacer(modifier = Modifier.height((14.dp * animatedScale).coerceAtLeast(8.dp)))
                val transSp = (effectiveBaseSp * 0.46f).coerceIn(13f, 34f)
                Text(
                    text = translation,
                    textAlign = lineTextAlign,
                    maxLines = 2,
                    style = TextStyle(
                        color = (if (isDarkTheme) Color(0xFFEFF2F9) else Color(0xFF1E263A))
                            .copy(alpha = if (isFadingBetweenLines) 0.40f else 0.78f),
                        fontSize = transSp.sp,
                        lineHeight = (transSp * 1.42f).sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 0.6.sp,
                        shadow = Shadow(
                            color = if (isDarkTheme) Color.Black.copy(alpha = 0.62f) else Color.White.copy(alpha = 0.65f),
                            offset = Offset(0f, if (isDarkTheme) 2f else 1f),
                            blurRadius = if (isDarkTheme) 12f else 6f,
                        ),
                    ),
                    modifier = Modifier.padding(horizontal = if (horizontalAlignment == Alignment.CenterHorizontally) 20.dp else 4.dp),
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
    isDarkTheme: Boolean = true,
    rubyPosition: RubyPosition = RubyPosition.OVER,
    horizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    availableHeightDp: Float? = null,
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
        val containerWidthDp = if (constraints.hasBoundedWidth) maxWidth.value else 0f
        val requestedSp = baseFontSizeSp.coerceIn(15f, 120f)
        val effectiveSp = remember(
            line,
            requestedSp,
            containerWidthDp,
            availableHeightDp,
            showRuby,
            showTranslation,
        ) {
            if (containerWidthDp > 0f) {
                computeAdaptiveLyricFontSizeSp(
                    line = line,
                    requestedSp = requestedSp,
                    minSp = 14f,
                    availableWidthDp = containerWidthDp,
                    availableHeightDp = availableHeightDp,
                    showRuby = showRuby,
                    rubySizeRatio = 0.39f,
                    hasExtraSecondaryLine = showTranslation && line.distinctTranslation != null,
                    maxPreferredRows = 3,
                )
            } else {
                requestedSp.coerceAtMost(34f)
            }
        }
        val baseFontSize = effectiveSp.sp
        val rubyFontSize = (effectiveSp * 0.39f).coerceIn(9f, effectiveSp.coerceAtLeast(9f)).sp

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = horizontalAlignment,
        ) {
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
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = if (showRuby && segment.hasRuby) 2.dp else 0.5.dp),
                        ) {
                            val basePart: @Composable () -> Unit = {
                                Text(
                                    text = segment.text,
                                    style = TextStyle(
                                        color = previewColor,
                                        fontSize = baseFontSize,
                                        lineHeight = TextUnit.Unspecified,
                                        fontWeight = previewWeight,
                                        letterSpacing = 0.3.sp,
                                        shadow = previewShadow,
                                    ),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Visible,
                                )
                            }
                            val rubyPart: @Composable () -> Unit = {
                                if (lineHasRuby) {
                                    Text(
                                        text = if (showRuby && segment.hasRuby) segment.ruby.orEmpty() else " ",
                                        style = TextStyle(
                                            color = if (showRuby && segment.hasRuby) previewColor else Color.Transparent,
                                            fontSize = rubyFontSize,
                                            lineHeight = TextUnit.Unspecified,
                                            fontWeight = rubyWeight,
                                            shadow = if (showRuby && segment.hasRuby) previewShadow else null,
                                        ),
                                        maxLines = Int.MAX_VALUE,
                                        softWrap = true,
                                        overflow = TextOverflow.Visible,
                                        textAlign = TextAlign.Center,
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
                }
            }
            val translation = line.distinctTranslation
            if (showTranslation && translation != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = translation,
                    textAlign = previewTextAlign,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        color = inkBase.copy(alpha = (animatedAlpha * 0.72f).coerceIn(0f, 0.6f)),
                        fontSize = (effectiveSp * 0.50f).coerceIn(11f, 24f).sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 0.4.sp,
                        shadow = previewShadow,
                    ),
                    modifier = Modifier.padding(horizontal = if (horizontalAlignment == Alignment.CenterHorizontally) 20.dp else 4.dp),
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
) {
    val isActive = useWordTiming && !isFadingOut && progress in 0.004f..0.996f
    val isSung = isFadingOut || !useWordTiming || progress >= 0.996f

    val bloomEnergy = if (isActive) {
        sin(progress * PI).toFloat().coerceIn(0f, 1f).pow(0.72f)
    } else if (!useWordTiming && !isFadingOut) {
        wholeLineBreath * 0.78f
    } else {
        0f
    }

    val motion = if (!useWordTiming || isFadingOut) {
        AtomMotion()
    } else {
        computeAtomMotion(effectStyle, progress, unitDurationMs, maxRisePx, unitOrdinal)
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
            val step = (progress * 12f).toInt()
            if ((step + unitOrdinal) % 2 == 0) bloomTint else secondaryTint
        }
        MvLyricEffectStyle.NEON_PULSE -> if (unitOrdinal % 2 == 0) bloomTint else secondaryTint
        else -> peakInk
    }

    // Expressive shared gradient brush synchronized across base + ruby
    val sharedBrush: Brush? = if (isActive && text.length > 1) {
        val head = (progress * 1.18f).coerceIn(0.02f, 0.98f)
        when (effectStyle) {
            MvLyricEffectStyle.AURORA_SWEEP -> {
                val s0 = (head - 0.42f).coerceAtLeast(0f)
                val s1 = (head - 0.14f).coerceAtLeast(0f)
                val s2 = (head + 0.24f).coerceAtMost(1f)
                Brush.horizontalGradient(
                    0f to settledInk,
                    s0 to secondaryTint,
                    s1 to bloomTint,
                    head to activeTint,
                    s2 to unplayedInk,
                    1f to unplayedInk,
                )
            }
            MvLyricEffectStyle.GOLD_CINEMA -> {
                val s0 = (head - 0.32f).coerceAtLeast(0f)
                val s1 = (head + 0.18f).coerceAtMost(1f)
                Brush.horizontalGradient(
                    0f to settledInk,
                    s0 to bloomTint,
                    head to secondaryTint,
                    s1 to unplayedInk,
                    1f to unplayedInk,
                )
            }
            MvLyricEffectStyle.TYPEWRITER_FOCUS -> {
                val edge = progress.coerceIn(0.02f, 0.98f)
                Brush.horizontalGradient(
                    0f to activeTint,
                    edge to activeTint,
                    (edge + 0.04f).coerceAtMost(1f) to unplayedInk,
                    1f to unplayedInk,
                )
            }
            MvLyricEffectStyle.FLAME_RISE -> {
                Brush.verticalGradient(
                    0f to secondaryTint,
                    0.5f to bloomTint,
                    1f to lerp(bloomTint, Color(0xFFFF2A00), 0.55f),
                )
            }
            MvLyricEffectStyle.PRISM_WAVE -> {
                Brush.horizontalGradient(
                    0f to bloomTint,
                    0.5f to secondaryTint,
                    1f to activeTint,
                )
            }
            MvLyricEffectStyle.GLITCH_CYBER -> {
                val s0 = (head - 0.12f).coerceAtLeast(0f)
                val s1 = (head + 0.12f).coerceAtMost(1f)
                Brush.horizontalGradient(
                    0f to bloomTint,
                    s0 to secondaryTint,
                    head to Color.White,
                    s1 to unplayedInk,
                    1f to unplayedInk,
                )
            }
            MvLyricEffectStyle.STARBURST_BLOOM -> {
                val s0 = (head - 0.25f).coerceAtLeast(0f)
                val s1 = (head + 0.25f).coerceAtMost(1f)
                Brush.horizontalGradient(
                    0f to settledInk,
                    s0 to bloomTint,
                    head to secondaryTint,
                    s1 to unplayedInk,
                    1f to unplayedInk,
                )
            }
            else -> {
                val leadStart = (head - 0.34f).coerceAtLeast(0f)
                val leadEnd = (head + 0.24f).coerceAtMost(1f)
                val midColor = lerp(settledInk, activeTint, bloomEnergy)
                Brush.horizontalGradient(
                    0f to settledInk,
                    leadStart to midColor,
                    head to activeTint,
                    leadEnd to unplayedInk,
                    1f to unplayedInk,
                )
            }
        }
    } else if (isActive && effectStyle == MvLyricEffectStyle.FLAME_RISE) {
        Brush.verticalGradient(
            0f to secondaryTint,
            0.55f to bloomTint,
            1f to lerp(bloomTint, Color(0xFFFF3B14), 0.48f),
        )
    } else {
        null
    }

    val sharedColor: Color = when {
        isActive -> when (effectStyle) {
            MvLyricEffectStyle.TYPEWRITER_FOCUS -> {
                val sharp = smoothStep(0f, 0.28f, progress)
                lerp(unplayedInk, activeTint, sharp)
            }
            MvLyricEffectStyle.AURORA_SWEEP -> {
                val mix = smoothStep(0f, 0.62f, progress)
                val auroraTone = lerp(secondaryTint, bloomTint, sin(progress * PI).toFloat().coerceIn(0f, 1f))
                lerp(unplayedInk, lerp(settledInk, auroraTone, bloomEnergy), mix)
            }
            MvLyricEffectStyle.GLITCH_CYBER -> {
                val flicker = if (progress < 0.25f && ((progress * 28f).toInt() % 2 == 0)) 0.55f else 1.0f
                lerp(unplayedInk, activeTint, (smoothStep(0f, 0.35f, progress) * flicker).coerceIn(0f, 1f))
            }
            MvLyricEffectStyle.STARBURST_BLOOM -> {
                val mix = smoothStep(0f, 0.45f, progress)
                lerp(unplayedInk, lerp(bloomTint, secondaryTint, bloomEnergy), mix)
            }
            MvLyricEffectStyle.FLAME_RISE -> {
                val mix = smoothStep(0f, 0.55f, progress)
                lerp(unplayedInk, lerp(bloomTint, secondaryTint, bloomEnergy * 0.8f), mix)
            }
            else -> {
                val dissolve = smoothStep(0f, 0.58f, progress)
                val litTone = lerp(settledInk, activeTint, bloomEnergy)
                lerp(unplayedInk, litTone, dissolve)
            }
        }
        isSung && !useWordTiming && !isFadingOut -> lerp(settledInk, activeTint, bloomEnergy * 0.82f)
        isSung -> settledInk
        else -> unplayedInk
    }

    val sharedShadow = if (!isFadingOut && (isActive || (!useWordTiming && bloomEnergy > 0.05f))) {
        when (effectStyle) {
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
                offset = Offset(-12f * (1f - progress), 0f),
                blurRadius = 18f + 16f * bloomEnergy,
            )
            MvLyricEffectStyle.GLITCH_CYBER -> {
                val shift = if (progress < 0.75f) (if ((progress * 18f).toInt() % 2 == 0) 10f else -10f) else 0f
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

    val rubyShadow = if (!isFadingOut && (isActive || (!useWordTiming && bloomEnergy > 0.05f))) {
        sharedShadow.copy(blurRadius = sharedShadow.blurRadius * 0.65f)
    } else {
        sharedShadow
    }

    val baseText: @Composable () -> Unit = {
        Text(
            text = text,
            style = if (sharedBrush != null) {
                TextStyle(
                    brush = sharedBrush,
                    fontSize = baseFontSize,
                    lineHeight = TextUnit.Unspecified,
                    fontWeight = activeBaseWeight,
                    letterSpacing = 0.4.sp,
                    shadow = sharedShadow,
                )
            } else {
                TextStyle(
                    color = sharedColor,
                    fontSize = baseFontSize,
                    lineHeight = TextUnit.Unspecified,
                    fontWeight = if (isActive) activeBaseWeight else settledBaseWeight,
                    letterSpacing = 0.4.sp,
                    shadow = sharedShadow,
                )
            },
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
        )
    }

    val rubyText: @Composable () -> Unit = {
        if (showRubySlot) {
            if (!showRubyText || ruby.isNullOrBlank()) {
                Text(
                    text = " ",
                    color = Color.Transparent,
                    fontSize = rubyFontSize,
                    lineHeight = TextUnit.Unspecified,
                    maxLines = 1,
                    softWrap = false,
                )
            } else {
                Text(
                    text = ruby,
                    style = if (sharedBrush != null) {
                        TextStyle(
                            brush = sharedBrush,
                            fontSize = rubyFontSize,
                            lineHeight = TextUnit.Unspecified,
                            fontWeight = activeRubyWeight,
                            letterSpacing = 0.3.sp,
                            shadow = rubyShadow,
                        )
                    } else {
                        TextStyle(
                            color = sharedColor,
                            fontSize = rubyFontSize,
                            lineHeight = TextUnit.Unspecified,
                            fontWeight = if (isActive) activeRubyWeight else settledRubyWeight,
                            letterSpacing = 0.3.sp,
                            shadow = rubyShadow,
                        )
                    },
                    textAlign = TextAlign.Center,
                    maxLines = Int.MAX_VALUE,
                    softWrap = true,
                    overflow = TextOverflow.Visible,
                    modifier = Modifier.padding(horizontal = 1.dp),
                )
            }
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .padding(horizontal = if (showRubyText && !ruby.isNullOrBlank()) 2.5.dp else 0.5.dp)
            .graphicsLayer {
                translationX = motion.translationX
                translationY = motion.translationY
                scaleX = motion.scaleX
                scaleY = motion.scaleY
                rotationZ = motion.rotationZ
            },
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
