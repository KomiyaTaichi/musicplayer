package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.LyricLine
import com.example.model.LyricThemePalette
import com.example.model.RubyPosition
import kotlin.math.pow
import kotlin.math.sin

internal fun computeMvOverlapScale(activeLineCount: Int): Float = when {
    activeLineCount <= 1 -> 1.0f
    activeLineCount == 2 -> 0.74f
    activeLineCount == 3 -> 0.60f
    else -> (1.76f / activeLineCount.toFloat()).coerceIn(0.44f, 0.60f)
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

private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Softens an album palette color toward warm ivory white so fullscreen cinema lyrics
 * stay cohesive and refined regardless of how saturated the cover art is.
 */
internal fun softenMvTint(color: Color, whiteMix: Float = 0.58f): Color {
    return lerp(color, Color(0xFFFDFDFF), whiteMix.coerceIn(0f, 1f))
}

/**
 * Cinema-grade MV subtitle renderer inspired by editorial lyric films:
 * - Pure alabaster white / warm pearl ink with a subtle kiss of the song's album tint
 *   (no garish neon stripes or harsh karaoke cutter edges).
 * - Organic per-syllable luminous unfold: each syllable glides smoothly up into a crisp
 *   shared baseline, blooms from misty translucent pearl into luminous white, and breathes
 *   gently during sustained notes.
 * - Ruby annotations share the exact same color, soft feathered veil, glow pulse, and
 *   kinetic motion as their base characters.
 * - Clean negative space without cluttered neon progress bars.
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
    isFadingBetweenLines: Boolean = false,
    isSecondaryOverlap: Boolean = false,
    rubyPosition: RubyPosition = RubyPosition.OVER,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val lengthScale = remember(line.plainText) { computeMvLineLengthScale(line.plainText) }
    val animatedScale by animateFloatAsState(
        targetValue = (overlapScale * lengthScale).coerceIn(0.40f, 1.0f),
        animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
        label = "mv_line_scale",
    )
    val contentAlpha by animateFloatAsState(
        targetValue = when {
            isFadingBetweenLines -> 0.50f
            isSecondaryOverlap -> 0.80f
            else -> 1.0f
        },
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "mv_line_alpha",
    )

    val effectiveBaseSp = (baseFontSizeSp * animatedScale).coerceIn(18f, 56f)
    val baseFontSize = effectiveBaseSp.sp
    val rubyFontSize = (effectiveBaseSp * 0.39f).coerceIn(10f, 21f).sp
    val lineHasRuby = remember(line, showRuby) {
        showRuby && line.segments.any { it.hasRuby }
    }

    // Refined cinema palette: alabaster ink kissed with softened album hue
    val softTint = remember(palette.activeStart, palette.activeEnd) {
        lerp(
            lerp(palette.activeStart, palette.activeEnd, 0.35f),
            Color(0xFFFFFFFF),
            0.66f,
        )
    }
    val bloomTint = remember(palette.glowColor, palette.activeStart) {
        lerp(palette.glowColor, Color(0xFFF5F7FF), 0.50f)
    }
    val unplayedInk = Color(0xFFEEF1F8).copy(alpha = 0.24f)
    val settledInk = Color(0xFFF7F8FC).copy(alpha = 0.96f)
    val peakInk = lerp(Color(0xFFFFFFFF), softTint, 0.38f)
    val dropShadowColor = Color.Black.copy(alpha = 0.52f)

    val useWordTiming = line.hasWordTiming && !isFadingBetweenLines
    val lineProgress = remember(positionMs, line.startMs, line.endMs) {
        ((positionMs - line.startMs).toFloat() / line.durationMs.toFloat()).coerceIn(0f, 1f)
    }

    // For lines without word timing: serene cinema dissolve + subtle drift + gentle breathing glow
    val wholeLineReveal = if (!line.hasWordTiming && !isFadingBetweenLines) {
        easeOutCubic((lineProgress / 0.26f).coerceIn(0f, 1f))
    } else {
        1f
    }
    val wholeLineBreath = if (!line.hasWordTiming && !isFadingBetweenLines) {
        sin(lineProgress * Math.PI).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val maxRisePx = remember(density, animatedScale) {
        with(density) { (6.5f * animatedScale.coerceIn(0.65f, 1.05f)).dp.toPx() }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = contentAlpha },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SpacePreferredWrapLayout(
            horizontalAlignment = Alignment.CenterHorizontally,
            rowSpacing = (8.dp * animatedScale).coerceAtLeast(3.dp),
            alignTop = lineHasRuby && rubyPosition == RubyPosition.UNDER,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    if (!line.hasWordTiming && !isFadingBetweenLines) {
                        translationY = (1f - wholeLineReveal) * maxRisePx * 1.15f
                        val s = 0.985f + 0.015f * wholeLineReveal + 0.012f * wholeLineBreath
                        scaleX = s
                        scaleY = s
                        alpha = 0.42f + 0.58f * wholeLineReveal
                    }
                },
        ) {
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
                        unplayedInk = unplayedInk,
                        peakInk = peakInk,
                        settledInk = settledInk,
                        bloomTint = bloomTint,
                        dropShadowColor = dropShadowColor,
                        maxRisePx = maxRisePx,
                        isFadingOut = isFadingBetweenLines,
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
                                unplayedInk = unplayedInk,
                                peakInk = peakInk,
                                settledInk = settledInk,
                                bloomTint = bloomTint,
                                dropShadowColor = dropShadowColor,
                                maxRisePx = maxRisePx,
                                isFadingOut = isFadingBetweenLines,
                            )
                        }
                    }
                }
            }
        }

        // Background echo vocal segments if bundled inside this line
        if (line.backgroundSegments.isNotEmpty()) {
            Spacer(modifier = Modifier.height((8.dp * animatedScale).coerceAtLeast(4.dp)))
            val bgText = remember(line.backgroundSegments) {
                line.backgroundSegments.joinToString("") { it.text }
            }
            Text(
                text = bgText,
                fontSize = (effectiveBaseSp * 0.52f).coerceIn(13f, 22f).sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = 0.4.sp,
                textAlign = TextAlign.Center,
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

        // Editorial cinema subtitle translation
        val translation = line.distinctTranslation
        if (showTranslation && translation != null) {
            Spacer(modifier = Modifier.height((14.dp * animatedScale).coerceAtLeast(8.dp)))
            val transSp = (effectiveBaseSp * 0.46f).coerceIn(13f, 21f)
            Text(
                text = translation,
                textAlign = TextAlign.Center,
                maxLines = 2,
                style = TextStyle(
                    color = Color(0xFFEFF2F9).copy(alpha = if (isFadingBetweenLines) 0.40f else 0.78f),
                    fontSize = transSp.sp,
                    lineHeight = (transSp * 1.42f).sp,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = 0.6.sp,
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.60f),
                        offset = Offset(0f, 2f),
                        blurRadius = 12f,
                    ),
                ),
                modifier = Modifier.padding(horizontal = 28.dp),
            )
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
    unplayedInk: Color,
    peakInk: Color,
    settledInk: Color,
    bloomTint: Color,
    dropShadowColor: Color,
    maxRisePx: Float,
    isFadingOut: Boolean,
) {
    val isActive = useWordTiming && !isFadingOut && progress in 0.004f..0.996f
    val isSung = isFadingOut || !useWordTiming || progress >= 0.996f

    // Smooth optical focus energy: rises quickly into a calm peak, gently settles
    val bloomEnergy = if (isActive) {
        sin(progress * Math.PI).toFloat().coerceIn(0f, 1f).pow(0.8f)
    } else if (!useWordTiming && !isFadingOut) {
        wholeLineBreath * 0.65f
    } else {
        0f
    }

    // Silky vertical glide UP onto a unified crisp baseline (never leaves chars uneven!)
    val risePx = if (!useWordTiming || isFadingOut) {
        0f
    } else {
        val emerge = easeOutCubic((progress / 0.55f).coerceIn(0f, 1f))
        // Subtle breath lift only while actively held, settling exactly back to 0f
        val floatArc = sin(progress * Math.PI).toFloat().coerceIn(0f, 1f)
        val heldBonus = if (unitDurationMs >= 650L) 0.35f else 0.14f
        (1f - emerge) * maxRisePx - floatArc * maxRisePx * heldBonus
    }

    // Subtle organic scale breathe: 0.955 waiting -> gentle peak -> crisp 1.000 settled
    val scale = if (!useWordTiming || isFadingOut) {
        1f
    } else {
        val emerge = easeOutCubic((progress / 0.45f).coerceIn(0f, 1f))
        val breathe = sin(progress * Math.PI).toFloat().coerceIn(0f, 1f)
        val maxSwell = if (unitDurationMs >= 900L) {
            ((unitDurationMs - 700L) / 2600f).coerceIn(0.055f, 0.095f)
        } else {
            0.040f
        }
        0.955f + 0.045f * emerge + breathe * maxSwell
    }

    // Soft feathered light veil across the syllable (wide feather = silky mist, never a sharp cutter)
    val inkBrush: Brush? = if (isActive && text.length > 1) {
        val head = (progress * 1.18f).coerceIn(0.0f, 1.0f)
        val leadStart = (head - 0.34f).coerceAtLeast(0f)
        val leadEnd = (head + 0.24f).coerceAtMost(1f)
        val midColor = lerp(settledInk, peakInk, bloomEnergy)
        Brush.horizontalGradient(
            0f to settledInk,
            leadStart to midColor,
            head to peakInk,
            leadEnd to unplayedInk,
            1f to unplayedInk,
        )
    } else {
        null
    }

    // For single glyphs (and whole lines), smoothly dissolve opacity + tint instead of slicing the glyph!
    val inkColor: Color = when {
        isActive -> {
            val dissolve = smoothStep(0f, 0.72f, progress)
            val litTone = lerp(settledInk, peakInk, bloomEnergy)
            lerp(unplayedInk, litTone, dissolve)
        }
        isSung && !useWordTiming && !isFadingOut -> lerp(settledInk, peakInk, bloomEnergy * 0.75f)
        isSung -> settledInk
        else -> unplayedInk
    }

    // Delicate atmospheric halo on the active breath + crisp cinema legibility shadow otherwise
    val baseShadow = if (!isFadingOut && (isActive || (!useWordTiming && bloomEnergy > 0.05f))) {
        Shadow(
            color = bloomTint.copy(alpha = (0.18f + 0.34f * bloomEnergy).coerceIn(0f, 0.56f)),
            offset = Offset.Zero,
            blurRadius = 14f + 14f * bloomEnergy,
        )
    } else {
        Shadow(
            color = dropShadowColor,
            offset = Offset(0f, 2f),
            blurRadius = if (isSung) 10f else 6f,
        )
    }

    val rubyShadow = if (!isFadingOut && (isActive || (!useWordTiming && bloomEnergy > 0.05f))) {
        baseShadow.copy(blurRadius = baseShadow.blurRadius * 0.65f)
    } else {
        baseShadow
    }

    val baseText: @Composable () -> Unit = {
        Text(
            text = text,
            style = if (inkBrush != null) {
                TextStyle(
                    brush = inkBrush,
                    fontSize = baseFontSize,
                    lineHeight = TextUnit.Unspecified,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.4.sp,
                    shadow = baseShadow,
                )
            } else {
                TextStyle(
                    color = inkColor,
                    fontSize = baseFontSize,
                    lineHeight = TextUnit.Unspecified,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                    letterSpacing = 0.4.sp,
                    shadow = baseShadow,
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
                // Ruby mirrors the exact same brush/color/dissolve/glow timing as its base text
                val rubyBrush: Brush? = if (isActive && ruby.length > 1) {
                    val head = (progress * 1.18f).coerceIn(0.0f, 1.0f)
                    val leadStart = (head - 0.34f).coerceAtLeast(0f)
                    val leadEnd = (head + 0.24f).coerceAtMost(1f)
                    val midColor = lerp(settledInk, peakInk, bloomEnergy)
                    Brush.horizontalGradient(
                        0f to settledInk,
                        leadStart to midColor,
                        head to peakInk,
                        leadEnd to unplayedInk,
                        1f to unplayedInk,
                    )
                } else {
                    null
                }
                val resolvedRubyBrush = if (inkBrush != null || rubyBrush != null) {
                    rubyBrush ?: inkBrush
                } else {
                    null
                }

                Text(
                    text = ruby,
                    style = if (resolvedRubyBrush != null) {
                        TextStyle(
                            brush = resolvedRubyBrush,
                            fontSize = rubyFontSize,
                            lineHeight = TextUnit.Unspecified,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.3.sp,
                            shadow = rubyShadow,
                        )
                    } else {
                        TextStyle(
                            color = inkColor,
                            fontSize = rubyFontSize,
                            lineHeight = TextUnit.Unspecified,
                            fontWeight = FontWeight.Medium,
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
                translationY = risePx
                scaleX = scale
                scaleY = scale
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
