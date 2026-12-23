package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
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
 * Cinema-grade MV subtitle renderer:
 * - Pure alabaster white / warm pearl ink with a subtle kiss of the song's album tint.
 * - Organic per-syllable luminous unfold onto a crisp unified baseline.
 * - Ruby annotations use the EXACT same color, brush/dissolve transition, shadow pulse,
 *   and kinetic transform as their parent base character/word.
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

    val softTint = remember(palette.activeStart, palette.activeEnd, isDarkTheme) {
        val mixed = lerp(palette.activeStart, palette.activeEnd, 0.35f)
        if (isDarkTheme) {
            lerp(mixed, Color(0xFFFFFFFF), 0.66f)
        } else {
            lerp(mixed, Color(0xFF141928), 0.48f)
        }
    }
    val bloomTint = remember(palette.glowColor, palette.activeStart, isDarkTheme) {
        if (isDarkTheme) {
            lerp(palette.glowColor, Color(0xFFF5F7FF), 0.50f)
        } else {
            lerp(palette.activeStart, Color(0xFF1C2438), 0.25f)
        }
    }
    val unplayedInk = if (isDarkTheme) {
        Color(0xFFEEF1F8).copy(alpha = 0.24f)
    } else {
        Color(0xFF1E263A).copy(alpha = 0.24f)
    }
    val settledInk = if (isDarkTheme) {
        Color(0xFFF7F8FC).copy(alpha = 0.96f)
    } else {
        Color(0xFF121726).copy(alpha = 0.94f)
    }
    val peakInk = if (isDarkTheme) {
        lerp(Color(0xFFFFFFFF), softTint, 0.38f)
    } else {
        lerp(Color(0xFF0A0F1E), softTint, 0.56f)
    }
    val dropShadowColor = if (isDarkTheme) {
        Color.Black.copy(alpha = 0.54f)
    } else {
        Color.White.copy(alpha = 0.58f)
    }

    val useWordTiming = line.hasWordTiming && !isFadingBetweenLines
    val lineProgress = remember(positionMs, line.startMs, line.endMs) {
        ((positionMs - line.startMs).toFloat() / line.durationMs.toFloat()).coerceIn(0f, 1f)
    }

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
                        activeBaseWeight = activeBaseWeight,
                        settledBaseWeight = settledBaseWeight,
                        activeRubyWeight = activeRubyWeight,
                        settledRubyWeight = settledRubyWeight,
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
                                activeBaseWeight = activeBaseWeight,
                                settledBaseWeight = settledBaseWeight,
                                activeRubyWeight = activeRubyWeight,
                                settledRubyWeight = settledRubyWeight,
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
    dropShadowColor: Color,
    maxRisePx: Float,
    isFadingOut: Boolean,
) {
    val isActive = useWordTiming && !isFadingOut && progress in 0.004f..0.996f
    val isSung = isFadingOut || !useWordTiming || progress >= 0.996f

    // Smooth optical focus energy shared identically by both base text and ruby
    val bloomEnergy = if (isActive) {
        sin(progress * Math.PI).toFloat().coerceIn(0f, 1f).pow(0.8f)
    } else if (!useWordTiming && !isFadingOut) {
        wholeLineBreath * 0.65f
    } else {
        0f
    }

    val risePx = if (!useWordTiming || isFadingOut) {
        0f
    } else {
        val emerge = easeOutCubic((progress / 0.55f).coerceIn(0f, 1f))
        val floatArc = sin(progress * Math.PI).toFloat().coerceIn(0f, 1f)
        val heldBonus = if (unitDurationMs >= 650L) 0.35f else 0.14f
        (1f - emerge) * maxRisePx - floatArc * maxRisePx * heldBonus
    }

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

    // SINGLE unified transition shared identically between main text AND ruby:
    // - Multi-char units: silky feathered horizontal veil (same brush instance on both!)
    // - Single-char units: smooth opacity & tint dissolve (same solid color on both!)
    val sharedBrush: Brush? = if (isActive && text.length > 1) {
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

    val sharedColor: Color = when {
        isActive -> {
            val dissolve = smoothStep(0f, 0.72f, progress)
            val litTone = lerp(settledInk, peakInk, bloomEnergy)
            lerp(unplayedInk, litTone, dissolve)
        }
        isSung && !useWordTiming && !isFadingOut -> lerp(settledInk, peakInk, bloomEnergy * 0.75f)
        isSung -> settledInk
        else -> unplayedInk
    }

    val sharedShadow = if (!isFadingOut && (isActive || (!useWordTiming && bloomEnergy > 0.05f))) {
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
