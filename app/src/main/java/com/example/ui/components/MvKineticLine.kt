package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.LyricLine
import com.example.model.LyricSegment
import com.example.model.LyricThemePalette
import com.example.model.RubyPosition
import kotlin.math.cos
import kotlin.math.sin

internal fun computeMvOverlapScale(activeLineCount: Int): Float = when {
    activeLineCount <= 1 -> 1.0f
    activeLineCount == 2 -> 0.72f
    activeLineCount == 3 -> 0.58f
    else -> (1.72f / activeLineCount.toFloat()).coerceIn(0.42f, 0.58f)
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

/**
 * High-impact cinema MV subtitle renderer featuring:
 * - Multi-stop blazing neon gradient sweep with incandescent white-hot leading cursor
 * - Double-layered colored bloom shadow on active & sustained syllables
 * - Pronounced elastic lift & scale bloom per character/English word
 * - Smooth line-level sweep fallback when a song lacks word timing
 * - Luminous vocal progress underline with a riding spark dot
 * - Automatic proportional shrinking when overlapping/duet lines play simultaneously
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
        targetValue = (overlapScale * lengthScale).coerceIn(0.38f, 1.0f),
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "mv_line_scale",
    )
    val contentAlpha by animateFloatAsState(
        targetValue = when {
            isFadingBetweenLines -> 0.56f
            isSecondaryOverlap -> 0.88f
            else -> 1.0f
        },
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "mv_line_alpha",
    )

    val effectiveBaseSp = (baseFontSizeSp * animatedScale).coerceIn(18f, 58f)
    val baseFontSize = effectiveBaseSp.sp
    val rubyFontSize = (effectiveBaseSp * 0.40f).coerceIn(10f, 22f).sp
    val lineHasRuby = remember(line, showRuby) {
        showRuby && line.segments.any { it.hasRuby }
    }

    val startColor = palette.activeStart
    val endColor = palette.activeEnd
    val glowColor = palette.glowColor
    val unplayedBase = Color.White.copy(alpha = 0.28f)
    val unplayedRuby = Color.White.copy(alpha = 0.34f)
    val hotEdge = Color.White

    val useWordSweep = line.hasWordTiming && !isFadingBetweenLines
    val lineProgress = remember(positionMs, line.startMs, line.endMs) {
        ((positionMs - line.startMs).toFloat() / line.durationMs.toFloat()).coerceIn(0f, 1f)
    }
    val wholeLinePulse = if (!line.hasWordTiming && !isFadingBetweenLines) {
        sin(lineProgress * Math.PI).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val wholeLineBrush = remember(startColor, endColor, line.hasWordTiming, isFadingBetweenLines) {
        if (!line.hasWordTiming && !isFadingBetweenLines) {
            Brush.horizontalGradient(colors = listOf(startColor, endColor))
        } else {
            null
        }
    }

    val maxLiftPx = remember(density, animatedScale) {
        with(density) { (7.5f * animatedScale.coerceIn(0.6f, 1.1f)).dp.toPx() }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = contentAlpha },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SpacePreferredWrapLayout(
            horizontalAlignment = Alignment.CenterHorizontally,
            rowSpacing = (6.dp * animatedScale).coerceAtLeast(2.dp),
            alignTop = lineHasRuby && rubyPosition == RubyPosition.UNDER,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    if (!line.hasWordTiming && !isFadingBetweenLines) {
                        val s = 1f + 0.032f * wholeLinePulse
                        scaleX = s
                        scaleY = s
                    }
                },
        ) {
            line.segments.forEach { segment ->
                val segProgress = if (useWordSweep) {
                    ((positionMs - segment.startMs).toFloat() / segment.durationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    1f
                }
                val segDuration = if (useWordSweep) segment.durationMs else 1L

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
                        useWordSweep = useWordSweep,
                        wholeLineBrush = wholeLineBrush,
                        wholeLinePulse = wholeLinePulse,
                        showRubySlot = lineHasRuby,
                        showRubyText = true,
                        baseFontSize = baseFontSize,
                        rubyFontSize = rubyFontSize,
                        startColor = startColor,
                        endColor = endColor,
                        hotEdgeColor = hotEdge,
                        glowColor = glowColor,
                        unplayedBaseColor = unplayedBase,
                        unplayedRubyColor = unplayedRuby,
                        maxLiftPx = maxLiftPx,
                        activeGlowEnabled = !isFadingBetweenLines,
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
                            val uProgress = if (!useWordSweep) {
                                1f
                            } else if (span <= 0f) {
                                if (segProgress >= unit.startFrac) 1f else 0f
                            } else {
                                ((segProgress - unit.startFrac) / span).coerceIn(0f, 1f)
                            }
                            val uDuration = if (!useWordSweep || units.size == 1) {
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
                                useWordSweep = useWordSweep,
                                wholeLineBrush = wholeLineBrush,
                                wholeLinePulse = wholeLinePulse,
                                showRubySlot = lineHasRuby,
                                showRubyText = false,
                                baseFontSize = baseFontSize,
                                rubyFontSize = rubyFontSize,
                                startColor = startColor,
                                endColor = endColor,
                                hotEdgeColor = hotEdge,
                                glowColor = glowColor,
                                unplayedBaseColor = unplayedBase,
                                unplayedRubyColor = unplayedRuby,
                                maxLiftPx = maxLiftPx,
                                activeGlowEnabled = !isFadingBetweenLines,
                            )
                        }
                    }
                }
            }
        }

        // Background echo vocal segments if bundled inside this line
        if (line.backgroundSegments.isNotEmpty()) {
            Spacer(modifier = Modifier.height((6.dp * animatedScale).coerceAtLeast(3.dp)))
            val bgText = remember(line.backgroundSegments) {
                line.backgroundSegments.joinToString("") { it.text }
            }
            Text(
                text = bgText,
                fontSize = (effectiveBaseSp * 0.54f).coerceIn(13f, 24f).sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                color = palette.activeEnd.copy(alpha = if (isFadingBetweenLines) 0.42f else 0.78f),
                style = TextStyle(
                    shadow = Shadow(
                        color = glowColor.copy(alpha = 0.45f),
                        offset = Offset.Zero,
                        blurRadius = 14f,
                    ),
                ),
            )
        }

        // Luminous MV sweep progress beam + spark tip under the active lyric
        if (!isFadingBetweenLines) {
            Spacer(modifier = Modifier.height((10.dp * animatedScale).coerceAtLeast(5.dp)))
            MvProgressBeam(
                progress = lineProgress,
                startColor = startColor,
                endColor = endColor,
                glowColor = glowColor,
                barHeight = if (overlapScale >= 0.9f) 3.dp else 2.dp,
                modifier = Modifier
                    .fillMaxWidth((0.52f * animatedScale.coerceIn(0.65f, 1.0f)).coerceIn(0.32f, 0.58f))
                    .widthIn(min = 120.dp, max = 380.dp),
            )
        }

        // Cinema subtitle translation
        val translation = line.distinctTranslation
        if (showTranslation && translation != null) {
            Spacer(modifier = Modifier.height((10.dp * animatedScale).coerceAtLeast(5.dp)))
            val transSp = (effectiveBaseSp * 0.48f).coerceIn(13f, 22f)
            Text(
                text = translation,
                textAlign = TextAlign.Center,
                maxLines = 2,
                style = TextStyle(
                    color = Color.White.copy(alpha = if (isFadingBetweenLines) 0.52f else 0.88f),
                    fontSize = transSp.sp,
                    lineHeight = (transSp * 1.38f).sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.3.sp,
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.75f),
                        offset = Offset(0f, 2f),
                        blurRadius = 10f,
                    ),
                ),
                modifier = Modifier.padding(horizontal = 24.dp),
            )
        }
    }
}

@Composable
private fun MvProgressBeam(
    progress: Float,
    startColor: Color,
    endColor: Color,
    glowColor: Color,
    barHeight: Dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.height(barHeight * 3.5f)) {
        val midY = size.height * 0.5f
        val strokePx = barHeight.toPx()
        val trackWidth = size.width
        val clamped = progress.coerceIn(0f, 1f)
        val fillEnd = trackWidth * clamped

        // Subtle glass rail track
        drawRoundRect(
            color = Color.White.copy(alpha = 0.14f),
            topLeft = Offset(0f, midY - strokePx * 0.45f),
            size = Size(trackWidth, strokePx * 0.9f),
            cornerRadius = CornerRadius(strokePx, strokePx),
        )

        if (fillEnd > 1f) {
            // Soft outer neon bloom
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        startColor.copy(alpha = 0.32f),
                        glowColor.copy(alpha = 0.45f),
                    ),
                    startX = 0f,
                    endX = fillEnd,
                ),
                start = Offset(0f, midY),
                end = Offset(fillEnd, midY),
                strokeWidth = strokePx * 2.6f,
                cap = StrokeCap.Round,
            )

            // Razor-sharp core gradient beam
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        startColor,
                        endColor,
                        Color.White,
                    ),
                    startX = 0f,
                    endX = fillEnd,
                ),
                start = Offset(0f, midY),
                end = Offset(fillEnd, midY),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )

            // Luminous spark tip riding the leading edge
            if (clamped in 0.01f..0.99f) {
                drawCircle(
                    color = glowColor.copy(alpha = 0.55f),
                    radius = strokePx * 2.5f,
                    center = Offset(fillEnd, midY),
                )
                drawCircle(
                    color = Color.White,
                    radius = strokePx * 1.15f,
                    center = Offset(fillEnd, midY),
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
    useWordSweep: Boolean,
    wholeLineBrush: Brush?,
    wholeLinePulse: Float,
    showRubySlot: Boolean,
    showRubyText: Boolean,
    baseFontSize: TextUnit,
    rubyFontSize: TextUnit,
    startColor: Color,
    endColor: Color,
    hotEdgeColor: Color,
    glowColor: Color,
    unplayedBaseColor: Color,
    unplayedRubyColor: Color,
    maxLiftPx: Float,
    activeGlowEnabled: Boolean,
) {
    val isSweeping = useWordSweep && activeGlowEnabled && progress in 0.005f..0.995f
    val isLit = !activeGlowEnabled || !useWordSweep || progress >= 0.995f

    // Dramatic kinetic arc lift only on word-timed lines; whole-line lyrics stay cohesive
    val settledLift = -maxLiftPx * 0.35f
    val liftPx = if (!useWordSweep || !activeGlowEnabled) {
        0f
    } else when {
        progress <= 0.01f -> 0f
        progress <= 0.40f -> {
            val t = ((progress - 0.01f) / 0.39f).coerceIn(0f, 1f)
            -maxLiftPx * sin(t * Math.PI * 0.5).toFloat()
        }
        progress < 0.99f -> {
            val t = ((progress - 0.40f) / 0.59f).coerceIn(0f, 1f)
            val eased = (1f - cos(t * Math.PI).toFloat()) * 0.5f
            -maxLiftPx + (settledLift + maxLiftPx) * eased
        }
        else -> settledLift
    }

    val scale = if (!useWordSweep || !activeGlowEnabled || progress !in 0.005f..0.995f) {
        1f
    } else {
        val arc = sin(progress * Math.PI).toFloat().coerceIn(0f, 1f)
        val bonus = if (unitDurationMs >= 800L) {
            ((unitDurationMs - 600L) / 1800f).coerceIn(0.11f, 0.20f)
        } else {
            0.09f
        }
        1f + bonus * arc
    }

    val energy = if (isSweeping) {
        sin(progress * Math.PI).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }

    val baseBrush = when {
        isSweeping -> {
            val e = progress.coerceIn(0.03f, 0.97f)
            val hotStart = (e - 0.08f).coerceAtLeast(0f)
            val hotEnd = (e + 0.06f).coerceAtMost(1f)
            Brush.horizontalGradient(
                0f to startColor,
                hotStart to endColor,
                e to hotEdgeColor,
                hotEnd to unplayedBaseColor,
                1f to unplayedBaseColor,
            )
        }
        !useWordSweep && activeGlowEnabled -> wholeLineBrush
        else -> null
    }

    val baseColor = when {
        isLit -> startColor
        else -> unplayedBaseColor
    }

    val baseShadow = if (activeGlowEnabled && (isSweeping || isLit)) {
        val effectiveEnergy = if (isSweeping) energy else wholeLinePulse * 0.7f
        Shadow(
            color = if (isSweeping || !useWordSweep) {
                glowColor.copy(alpha = (0.58f + 0.36f * effectiveEnergy).coerceIn(0f, 1f))
            } else {
                glowColor.copy(alpha = 0.55f)
            },
            offset = Offset.Zero,
            blurRadius = if (isSweeping) {
                28f + 22f * energy
            } else if (!useWordSweep) {
                20f + 16f * wholeLinePulse
            } else {
                18f
            },
        )
    } else {
        Shadow(
            color = Color.Black.copy(alpha = 0.55f),
            offset = Offset(0f, 2f),
            blurRadius = 8f,
        )
    }

    val baseText: @Composable () -> Unit = {
        Text(
            text = text,
            style = if (baseBrush != null) {
                TextStyle(
                    brush = baseBrush,
                    fontSize = baseFontSize,
                    lineHeight = (baseFontSize.value * 1.18f).sp,
                    fontWeight = FontWeight.ExtraBold,
                    shadow = baseShadow,
                )
            } else {
                TextStyle(
                    color = baseColor,
                    fontSize = baseFontSize,
                    lineHeight = (baseFontSize.value * 1.18f).sp,
                    fontWeight = if (isLit) FontWeight.Bold else FontWeight.SemiBold,
                    shadow = baseShadow,
                )
            },
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
        )
    }

    val rubyText: @Composable () -> Unit = {
        if (showRubySlot) {
            if (!showRubyText || ruby.isNullOrBlank()) {
                Text(
                    text = " ",
                    color = Color.Transparent,
                    fontSize = rubyFontSize,
                    lineHeight = (rubyFontSize.value * 1.15f).sp,
                    maxLines = 1,
                    softWrap = false,
                )
            } else {
                val rBrush = if (isSweeping) {
                    val e = progress.coerceIn(0.03f, 0.97f)
                    val hotEnd = (e + 0.08f).coerceAtMost(1f)
                    Brush.horizontalGradient(
                        0f to endColor,
                        e to hotEdgeColor,
                        hotEnd to unplayedRubyColor,
                        1f to unplayedRubyColor,
                    )
                } else null

                val rShadow = if (activeGlowEnabled && (isSweeping || isLit)) {
                    Shadow(
                        color = glowColor.copy(alpha = if (isSweeping) 0.78f else 0.45f),
                        offset = Offset.Zero,
                        blurRadius = if (isSweeping) 16f else 10f,
                    )
                } else null

                Text(
                    text = ruby,
                    style = if (rBrush != null) {
                        TextStyle(
                            brush = rBrush,
                            fontSize = rubyFontSize,
                            lineHeight = (rubyFontSize.value * 1.15f).sp,
                            fontWeight = FontWeight.Bold,
                            shadow = rShadow,
                        )
                    } else {
                        TextStyle(
                            color = if (isLit) endColor else unplayedRubyColor,
                            fontSize = rubyFontSize,
                            lineHeight = (rubyFontSize.value * 1.15f).sp,
                            fontWeight = if (isLit) FontWeight.SemiBold else FontWeight.Medium,
                            shadow = rShadow,
                        )
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 1.dp),
                )
            }
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .padding(horizontal = if (showRubyText && !ruby.isNullOrBlank()) 2.dp else 0.dp)
            .graphicsLayer {
                translationY = liftPx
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
