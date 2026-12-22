package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.LyricAlignment
import com.example.model.LyricLine
import com.example.model.LyricSegment
import com.example.model.LyricStyleConfig
import com.example.model.LyricThemePalette
import com.example.model.RubyPosition

/**
 * Renders a single [LyricLine] with precision-aligned Ruby annotations (注音 / 仮名 / 拼音)
 * directly over (or under) each corresponding base character/word segment.
 * Supports smooth word-by-word karaoke sweep gradients and subtle active syllable elevation.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RubyLyricLineContent(
    line: LyricLine,
    positionMs: Long,
    isActive: Boolean,
    isPast: Boolean,
    styleConfig: LyricStyleConfig,
    palette: LyricThemePalette,
    modifier: Modifier = Modifier,
) {
    val lineHasRuby = styleConfig.showRuby && line.segments.any { it.hasRuby }
    val horizontalArrangement = when {
        line.isRightAligned -> Arrangement.End
        styleConfig.alignment == LyricAlignment.CENTER -> Arrangement.Center
        else -> Arrangement.Start
    }
    val textAlign = when {
        line.isRightAligned -> TextAlign.End
        styleConfig.alignment == LyricAlignment.CENTER -> TextAlign.Center
        else -> TextAlign.Start
    }
    val columnAlign = when {
        line.isRightAligned -> Alignment.End
        styleConfig.alignment == LyricAlignment.CENTER -> Alignment.CenterHorizontally
        else -> Alignment.Start
    }

    val baseFontSp = styleConfig.fontSizeSp.sp
    val rubyFontSp = (styleConfig.fontSizeSp * styleConfig.rubySizeRatio).coerceIn(10f, 18f).sp
    val fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = columnAlign,
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = horizontalArrangement,
            verticalArrangement = Arrangement.Bottom,
        ) {
            line.segments.forEach { segment ->
                val progress = if (isActive && styleConfig.karaokeSweepEnabled) {
                    val segDur = segment.durationMs.toFloat()
                    ((positionMs - segment.startMs).toFloat() / segDur).coerceIn(0f, 1f)
                } else if (isActive || isPast) {
                    1f
                } else {
                    0f
                }

                RubyAtom(
                    segment = segment,
                    progress = progress,
                    isActiveLine = isActive,
                    isPastLine = isPast,
                    showRubySlot = lineHasRuby,
                    showRubyText = styleConfig.showRuby,
                    karaokeSweep = styleConfig.karaokeSweepEnabled,
                    baseFontSize = baseFontSp,
                    rubyFontSize = rubyFontSp,
                    fontWeight = fontWeight,
                    glowIntensity = styleConfig.glowIntensity,
                    palette = palette,
                )
            }
        }

        // Background echo vocal line (Apple Music ttm:role="x-bg")
        if (line.backgroundSegments.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = horizontalArrangement,
                verticalArrangement = Arrangement.Bottom,
            ) {
                line.backgroundSegments.forEach { bgSeg ->
                    Text(
                        text = bgSeg.text,
                        color = palette.translationColor.copy(alpha = if (isActive) 0.72f else 0.35f),
                        fontSize = (styleConfig.fontSizeSp * 0.62f).sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        // Romanization (when toggled on)
        if (styleConfig.showRomanization && !line.romanization.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = line.romanization,
                textAlign = textAlign,
                color = palette.rubyColor.copy(alpha = if (isActive) 0.78f else 0.36f),
                fontSize = (styleConfig.fontSizeSp * 0.50f).coerceIn(11f, 16f).sp,
                fontWeight = FontWeight.Normal,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Translation line
        if (styleConfig.showTranslation && !line.translation.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = line.translation,
                textAlign = textAlign,
                color = palette.translationColor.copy(alpha = if (isActive) 0.90f else 0.40f),
                fontSize = (styleConfig.fontSizeSp * 0.58f).coerceIn(12f, 19f).sp,
                lineHeight = (styleConfig.fontSizeSp * 0.80f).coerceIn(17f, 26f).sp,
                fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun RubyAtom(
    segment: LyricSegment,
    progress: Float,
    isActiveLine: Boolean,
    isPastLine: Boolean,
    showRubySlot: Boolean,
    showRubyText: Boolean,
    karaokeSweep: Boolean,
    baseFontSize: androidx.compose.ui.unit.TextUnit,
    rubyFontSize: androidx.compose.ui.unit.TextUnit,
    fontWeight: FontWeight,
    glowIntensity: Float,
    palette: LyricThemePalette,
) {
    if (segment.isWhitespace) {
        Text(
            text = segment.text,
            fontSize = baseFontSize,
            color = Color.Transparent,
        )
        return
    }

    val isCurrentlySinging = isActiveLine && karaokeSweep && progress in 0.01f..0.99f
    val liftPx = if (isCurrentlySinging) -3f * (1f - kotlin.math.abs(progress - 0.5f) * 2f) else 0f

    val sweepAccent = palette.activeStart
    val undimmedActiveText = Color.White

    val sweepBrush = when {
        !isActiveLine -> null
        !karaokeSweep -> null
        progress >= 1f || progress <= 0f -> null
        else -> {
            val edge = progress.coerceIn(0.02f, 0.98f)
            Brush.horizontalGradient(
                0f to sweepAccent,
                edge to sweepAccent,
                (edge + 0.04f).coerceAtMost(1f) to undimmedActiveText,
                1f to undimmedActiveText,
            )
        }
    }

    val solidActiveColor = when {
        !karaokeSweep -> sweepAccent
        progress >= 1f -> sweepAccent
        else -> undimmedActiveText
    }

    val baseShadow = if (isActiveLine && (progress > 0f || !karaokeSweep) && glowIntensity > 0.2f) {
        Shadow(
            color = palette.glowColor.copy(alpha = 0.45f * glowIntensity),
            offset = Offset.Zero,
            blurRadius = 16f * glowIntensity,
        )
    } else {
        null
    }

    val rubyColor = when {
        isActiveLine && (progress > 0.05f || !karaokeSweep) -> sweepAccent
        isActiveLine -> undimmedActiveText.copy(alpha = 0.92f)
        isPastLine -> palette.inactiveColor.copy(alpha = 0.45f)
        else -> palette.inactiveColor.copy(alpha = 0.48f)
    }

    val hasRuby = showRubyText && segment.hasRuby
    val rubyText = segment.ruby.orEmpty()

    val rubyComposable: @Composable () -> Unit = {
        if (showRubySlot) {
            Text(
                text = if (hasRuby) rubyText else " ",
                color = if (hasRuby) rubyColor else Color.Transparent,
                fontSize = rubyFontSize,
                lineHeight = (rubyFontSize.value * 1.15f).sp,
                fontWeight = if (isActiveLine && progress > 0f) FontWeight.SemiBold else FontWeight.Normal,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 1.dp),
            )
        }
    }

    val baseComposable: @Composable () -> Unit = {
        val style = when {
            isActiveLine && sweepBrush != null -> TextStyle(
                brush = sweepBrush,
                fontSize = baseFontSize,
                lineHeight = (baseFontSize.value * 1.24f).sp,
                fontWeight = fontWeight,
                shadow = baseShadow,
            )
            isActiveLine -> TextStyle(
                color = solidActiveColor,
                fontSize = baseFontSize,
                lineHeight = (baseFontSize.value * 1.24f).sp,
                fontWeight = fontWeight,
                shadow = if (progress > 0f || !karaokeSweep) baseShadow else null,
            )
            else -> TextStyle(
                color = if (isPastLine) palette.inactiveColor.copy(alpha = 0.72f) else palette.inactiveColor,
                fontSize = baseFontSize,
                lineHeight = (baseFontSize.value * 1.24f).sp,
                fontWeight = fontWeight,
            )
        }
        Text(
            text = segment.text,
            style = style,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .padding(horizontal = 0.5.dp)
                .drawWithContent { drawContent() },
        )
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .padding(horizontal = if (hasRuby) 1.5.dp else 0.dp)
            .graphicsLayer {
                translationY = liftPx
            },
    ) {
        if (segment.rubyPosition == RubyPosition.UNDER) {
            baseComposable()
            rubyComposable()
        } else {
            rubyComposable()
            baseComposable()
        }
    }
}
