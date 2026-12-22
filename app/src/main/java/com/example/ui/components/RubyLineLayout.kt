package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.LyricAlignment
import com.example.model.LyricLine
import com.example.model.LyricSegment
import com.example.model.LyricStyleConfig
import com.example.model.LyricThemePalette
import com.example.model.RubyPosition
import com.example.ui.theme.LocalIsDarkTheme

internal data class FloatTextUnit(
    val text: String,
    val startFrac: Float,
    val endFrac: Float,
    val isWhitespace: Boolean = false,
)

/**
 * Splits a lyric segment into floating animation units:
 * - Contiguous English/Latin/digit words (including internal apostrophes/hyphens like "don't")
 *   stay together as ONE unit.
 * - All other characters (CJK, Kana, Hangul, punctuation, symbols, surrogate pairs) become
 *   individual single-character units.
 * - Whitespace runs stay grouped and never float.
 */
internal fun splitIntoFloatUnits(text: String): List<FloatTextUnit> {
    if (text.isEmpty()) return emptyList()

    val rawTokens = mutableListOf<Pair<String, Boolean>>()
    var i = 0
    val len = text.length

    while (i < len) {
        val ch = text[i]
        when {
            ch.isWhitespace() -> {
                val start = i
                while (i < len && text[i].isWhitespace()) i++
                rawTokens.add(text.substring(start, i) to true)
            }
            isLatinWordChar(ch) -> {
                val start = i
                while (i < len) {
                    val cur = text[i]
                    if (isLatinWordChar(cur)) {
                        i++
                    } else if (
                        isWordConnector(cur) &&
                        i + 1 < len &&
                        isLatinWordChar(text[i + 1])
                    ) {
                        i++
                    } else {
                        break
                    }
                }
                rawTokens.add(text.substring(start, i) to false)
            }
            else -> {
                val cp = text.codePointAt(i)
                val step = Character.charCount(cp)
                rawTokens.add(text.substring(i, i + step) to false)
                i += step
            }
        }
    }

    val totalLen = rawTokens.sumOf { it.first.length }.coerceAtLeast(1).toFloat()
    var cursor = 0
    return rawTokens.map { (tokenText, isWs) ->
        val startFrac = cursor / totalLen
        cursor += tokenText.length
        val endFrac = (cursor / totalLen).coerceAtLeast(startFrac)
        FloatTextUnit(
            text = tokenText,
            startFrac = startFrac,
            endFrac = endFrac,
            isWhitespace = isWs,
        )
    }
}

private fun isLatinWordChar(ch: Char): Boolean {
    return ch in 'a'..'z' ||
        ch in 'A'..'Z' ||
        ch in '0'..'9' ||
        ch in '\u00C0'..'\u024F'
}

private fun isWordConnector(ch: Char): Boolean {
    return ch == '\'' || ch == '\u2019' || ch == '-'
}

private fun unitProgress(segmentProgress: Float, unit: FloatTextUnit): Float {
    val span = (unit.endFrac - unit.startFrac)
    if (span <= 0f) return if (segmentProgress >= unit.startFrac) 1f else 0f
    return ((segmentProgress - unit.startFrac) / span).coerceIn(0f, 1f)
}

internal fun isBreakSpaceText(text: String): Boolean {
    return text.isNotEmpty() && text.all { it == ' ' || it == '\u3000' || it.isWhitespace() }
}

private data class WrapTokenParentData(val isBreakSpace: Boolean)

private class BreakSpaceModifier(val isBreakSpace: Boolean) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any {
        return WrapTokenParentData(isBreakSpace)
    }
}

private fun Modifier.breakSpace(isSpace: Boolean): Modifier {
    return if (isSpace) this.then(BreakSpaceModifier(true)) else this
}

internal data class WrapItemSpec(
    val index: Int,
    val width: Int,
    val isBreakSpace: Boolean,
)

/**
 * Packs measured items into visual rows while preferring to break long lines at
 * half-width (' ') or full-width ('\u3000') space boundaries before falling back to
 * character/word wrapping when a single space-free phrase exceeds [maxWidth].
 */
internal fun packIntoSpacePreferredRows(
    items: List<WrapItemSpec>,
    maxWidth: Int,
): List<List<Int>> {
    if (items.isEmpty()) return emptyList()
    if (maxWidth <= 0) return listOf(items.map { it.index })

    // Split into alternating phrase groups and break-space separator runs
    data class Chunk(val items: List<WrapItemSpec>, val isSpace: Boolean)

    val chunks = mutableListOf<Chunk>()
    var i = 0
    while (i < items.size) {
        val isSpace = items[i].isBreakSpace
        val start = i
        while (i < items.size && items[i].isBreakSpace == isSpace) i++
        chunks.add(Chunk(items.subList(start, i), isSpace))
    }

    val rows = mutableListOf<List<Int>>()
    val currentRow = mutableListOf<Int>()
    var currentRowWidth = 0
    val pendingSpaces = mutableListOf<WrapItemSpec>()
    var pendingSpaceWidth = 0

    fun flushRow() {
        if (currentRow.isNotEmpty()) {
            rows.add(currentRow.toList())
            currentRow.clear()
            currentRowWidth = 0
        }
        pendingSpaces.clear()
        pendingSpaceWidth = 0
    }

    for (chunk in chunks) {
        if (chunk.isSpace) {
            if (currentRow.isNotEmpty()) {
                pendingSpaces.addAll(chunk.items)
                pendingSpaceWidth += chunk.items.sumOf { it.width }
            }
            continue
        }

        val phraseWidth = chunk.items.sumOf { it.width }
        val fitsWithPending = currentRowWidth + pendingSpaceWidth + phraseWidth <= maxWidth

        if (currentRow.isNotEmpty() && fitsWithPending) {
            pendingSpaces.forEach { currentRow.add(it.index) }
            currentRowWidth += pendingSpaceWidth
            pendingSpaces.clear()
            pendingSpaceWidth = 0
            chunk.items.forEach { currentRow.add(it.index) }
            currentRowWidth += phraseWidth
        } else {
            // Break cleanly at the space boundary before this phrase
            if (currentRow.isNotEmpty()) {
                flushRow()
            }
            if (phraseWidth <= maxWidth) {
                chunk.items.forEach { currentRow.add(it.index) }
                currentRowWidth = phraseWidth
            } else {
                // Single space-free phrase is wider than the screen: wrap item-by-item
                for (item in chunk.items) {
                    if (currentRow.isNotEmpty() && currentRowWidth + item.width > maxWidth) {
                        flushRow()
                    }
                    currentRow.add(item.index)
                    currentRowWidth += item.width
                }
            }
        }
    }

    flushRow()
    return rows
}

@Composable
private fun SpacePreferredWrapLayout(
    horizontalAlignment: Alignment.Horizontal,
    rowSpacing: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(
        content = content,
        modifier = modifier,
    ) { measurables, constraints ->
        val maxWidth = constraints.maxWidth
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(childConstraints) }
        val specs = measurables.mapIndexed { idx, measurable ->
            val isSpace = (measurable.parentData as? WrapTokenParentData)?.isBreakSpace == true
            WrapItemSpec(
                index = idx,
                width = placeables[idx].width,
                isBreakSpace = isSpace,
            )
        }

        val rows = packIntoSpacePreferredRows(specs, maxWidth)
        val spacingPx = rowSpacing.roundToPx()
        val rowWidths = rows.map { row -> row.sumOf { placeables[it].width } }
        val rowHeights = rows.map { row -> row.maxOfOrNull { placeables[it].height } ?: 0 }

        val layoutWidth = if (constraints.hasBoundedWidth) {
            maxWidth
        } else {
            (rowWidths.maxOrNull() ?: 0).coerceAtLeast(constraints.minWidth)
        }
        val totalHeight = if (rows.isEmpty()) {
            0
        } else {
            rowHeights.sum() + spacingPx * (rows.size - 1)
        }.coerceIn(constraints.minHeight, constraints.maxHeight)

        layout(layoutWidth, totalHeight) {
            var y = 0
            rows.forEachIndexed { rIdx, row ->
                val rowWidth = rowWidths[rIdx]
                val rowHeight = rowHeights[rIdx]
                var x = when (horizontalAlignment) {
                    Alignment.CenterHorizontally -> ((layoutWidth - rowWidth) / 2).coerceAtLeast(0)
                    Alignment.End -> (layoutWidth - rowWidth).coerceAtLeast(0)
                    else -> 0
                }
                row.forEach { itemIdx ->
                    val p = placeables[itemIdx]
                    p.placeRelative(x = x, y = y + (rowHeight - p.height))
                    x += p.width
                }
                y += rowHeight + spacingPx
            }
        }
    }
}

/**
 * Renders a single [LyricLine] with precision-aligned Ruby annotations (注音 / 仮名 / 拼音)
 * directly over (or under) each corresponding base character/word segment.
 * Word-timed lines float smoothly per character (with English words floating as one word).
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
    val rubyFontSp = (styleConfig.fontSizeSp * styleConfig.rubySizeRatio)
        .coerceIn(10f, styleConfig.fontSizeSp.coerceAtLeast(10f))
        .sp
    val activeWeightValue = styleConfig.fontWeight.coerceIn(100, 900)
    val inactiveWeightValue = (activeWeightValue - 100).coerceIn(100, 900)
    val fontWeight = FontWeight(if (isActive) activeWeightValue else inactiveWeightValue)
    val density = LocalDensity.current
    val maxLiftPx = remember(density) { with(density) { 2.2.dp.toPx() } }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = columnAlign,
    ) {
        val useWordSweep = isActive && styleConfig.karaokeSweepEnabled && line.hasWordTiming
        SpacePreferredWrapLayout(
            horizontalAlignment = columnAlign,
            rowSpacing = 4.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            line.segments.forEach { segment ->
                val segProgress = if (useWordSweep) {
                    val segDur = segment.durationMs.toFloat()
                    ((positionMs - segment.startMs).toFloat() / segDur).coerceIn(0f, 1f)
                } else if (isActive || isPast) {
                    1f
                } else {
                    0f
                }

                if (segment.isWhitespace || isBreakSpaceText(segment.text)) {
                    Text(
                        text = segment.text,
                        fontSize = baseFontSp,
                        color = Color.Transparent,
                        modifier = Modifier.breakSpace(true),
                    )
                } else {
                    val units = remember(segment.text) { splitIntoFloatUnits(segment.text) }
                    val hasRuby = styleConfig.showRuby && segment.hasRuby

                    if (hasRuby && units.size > 1) {
                        // Keep multi-character ruby centered over its base while floating each base char/word
                        RubyGroupAtom(
                            segment = segment,
                            units = units,
                            segmentProgress = segProgress,
                            isActiveLine = isActive,
                            isPastLine = isPast,
                            showRubySlot = lineHasRuby,
                            karaokeSweep = useWordSweep,
                            baseFontSize = baseFontSp,
                            rubyFontSize = rubyFontSp,
                            fontWeight = fontWeight,
                            glowIntensity = styleConfig.glowIntensity,
                            maxLiftPx = maxLiftPx,
                            palette = palette,
                        )
                    } else if (hasRuby) {
                        RubyAtom(
                            text = segment.text,
                            ruby = segment.ruby,
                            rubyPosition = segment.rubyPosition,
                            progress = segProgress,
                            unitDurationMs = segment.durationMs,
                            isActiveLine = isActive,
                            isPastLine = isPast,
                            showRubySlot = lineHasRuby,
                            showRubyText = true,
                            karaokeSweep = useWordSweep,
                            baseFontSize = baseFontSp,
                            rubyFontSize = rubyFontSp,
                            fontWeight = fontWeight,
                            glowIntensity = styleConfig.glowIntensity,
                            maxLiftPx = maxLiftPx,
                            palette = palette,
                        )
                    } else {
                        units.forEach { unit ->
                            if (unit.isWhitespace || isBreakSpaceText(unit.text)) {
                                Text(
                                    text = unit.text,
                                    fontSize = baseFontSp,
                                    color = Color.Transparent,
                                    modifier = Modifier.breakSpace(true),
                                )
                            } else {
                                val uProgress = if (useWordSweep) unitProgress(segProgress, unit) else segProgress
                                val uDurationMs = if (units.size == 1) {
                                    segment.durationMs
                                } else {
                                    (segment.durationMs * (unit.endFrac - unit.startFrac)).toLong().coerceAtLeast(1L)
                                }
                                RubyAtom(
                                    text = unit.text,
                                    ruby = null,
                                    rubyPosition = segment.rubyPosition,
                                    progress = uProgress,
                                    unitDurationMs = uDurationMs,
                                    isActiveLine = isActive,
                                    isPastLine = isPast,
                                    showRubySlot = lineHasRuby,
                                    showRubyText = false,
                                    karaokeSweep = useWordSweep,
                                    baseFontSize = baseFontSp,
                                    rubyFontSize = rubyFontSp,
                                    fontWeight = fontWeight,
                                    glowIntensity = styleConfig.glowIntensity,
                                    maxLiftPx = maxLiftPx,
                                    palette = palette,
                                )
                            }
                        }
                    }
                }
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

internal fun calculateUnitLiftPx(
    isActiveLine: Boolean,
    karaokeSweep: Boolean,
    progress: Float,
    maxLiftPx: Float,
): Float {
    if (!isActiveLine || !karaokeSweep) return 0f
    val settledLiftPx = -maxLiftPx * 0.42f
    return when {
        progress <= 0.01f -> 0f
        progress <= 0.50f -> {
            val t = ((progress - 0.01f) / 0.49f).coerceIn(0f, 1f)
            val eased = kotlin.math.sin(t * Math.PI * 0.5).toFloat()
            -maxLiftPx * eased
        }
        progress < 0.99f -> {
            val t = ((progress - 0.50f) / 0.49f).coerceIn(0f, 1f)
            val eased = (1f - kotlin.math.cos(t * Math.PI).toFloat()) * 0.5f
            -maxLiftPx + (settledLiftPx + maxLiftPx) * eased
        }
        else -> settledLiftPx
    }
}

internal fun calculateHeldWordScale(
    isActiveLine: Boolean,
    karaokeSweep: Boolean,
    progress: Float,
    unitDurationMs: Long,
): Float {
    if (!isActiveLine || !karaokeSweep || unitDurationMs < 1000L) return 1f
    if (progress !in 0.01f..0.99f) return 1f
    val arc = kotlin.math.sin(progress * Math.PI).toFloat().coerceIn(0f, 1f)
    val maxBonus = ((unitDurationMs - 800L) / 2000f).coerceIn(0.10f, 0.20f)
    return (1f + maxBonus * arc).coerceIn(1f, 1.2f)
}

internal fun calculateHeldWordGlowBoost(
    isActiveLine: Boolean,
    karaokeSweep: Boolean,
    progress: Float,
    unitDurationMs: Long,
): Float {
    if (!isActiveLine || !karaokeSweep || unitDurationMs < 1000L) return 0f
    if (progress !in 0.01f..0.99f) return 0f
    return kotlin.math.sin(progress * Math.PI).toFloat().coerceIn(0f, 1f)
}

@Composable
private fun BaseTextToken(
    text: String,
    progress: Float,
    unitDurationMs: Long,
    isActiveLine: Boolean,
    isPastLine: Boolean,
    karaokeSweep: Boolean,
    baseFontSize: TextUnit,
    fontWeight: FontWeight,
    glowIntensity: Float,
    palette: LyricThemePalette,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalIsDarkTheme.current
    val sweepAccent = palette.activeStart
    val undimmedActiveText = if (isDark) Color.White else Color(0xFF141824)
    val inactiveBaseColor = if (isDark) palette.inactiveColor else Color(0xFF5A6278)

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

    val heldGlowBoost = calculateHeldWordGlowBoost(isActiveLine, karaokeSweep, progress, unitDurationMs)
    val baseShadow = if (isActiveLine && (progress > 0f || !karaokeSweep) && (glowIntensity > 0.2f || heldGlowBoost > 0f)) {
        val effGlow = glowIntensity.coerceIn(0f, 2.0f).coerceAtLeast(if (heldGlowBoost > 0f) 0.7f else 0f)
        Shadow(
            color = palette.glowColor.copy(alpha = (0.45f * effGlow + 0.42f * heldGlowBoost).coerceIn(0f, 0.98f)),
            offset = Offset.Zero,
            blurRadius = 16f * effGlow + 24f * heldGlowBoost,
        )
    } else {
        null
    }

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
            color = if (isPastLine) inactiveBaseColor.copy(alpha = 0.72f) else inactiveBaseColor,
            fontSize = baseFontSize,
            lineHeight = (baseFontSize.value * 1.24f).sp,
            fontWeight = fontWeight,
        )
    }

    Text(
        text = text,
        style = style,
        textAlign = TextAlign.Center,
        maxLines = 1,
        softWrap = false,
        modifier = modifier.drawWithContent { drawContent() },
    )
}

@Composable
private fun RubyAnnotationText(
    text: String,
    visible: Boolean,
    progress: Float,
    isActiveLine: Boolean,
    isPastLine: Boolean,
    karaokeSweep: Boolean,
    rubyFontSize: TextUnit,
    glowIntensity: Float,
    palette: LyricThemePalette,
) {
    val isDark = LocalIsDarkTheme.current
    val sweepAccent = palette.activeStart
    val undimmedRuby = if (isDark) Color.White.copy(alpha = 0.92f) else Color(0xFF141824).copy(alpha = 0.88f)
    val inactiveRubyBase = if (isDark) palette.inactiveColor else Color(0xFF5A6278)

    if (!visible) {
        Text(
            text = " ",
            color = Color.Transparent,
            fontSize = rubyFontSize,
            lineHeight = (rubyFontSize.value * 1.15f).sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 1.dp),
        )
        return
    }

    val rubySweepBrush = when {
        !isActiveLine -> null
        !karaokeSweep -> null
        progress >= 1f || progress <= 0f -> null
        else -> {
            val edge = progress.coerceIn(0.02f, 0.98f)
            Brush.horizontalGradient(
                0f to sweepAccent,
                edge to sweepAccent,
                (edge + 0.06f).coerceAtMost(1f) to undimmedRuby,
                1f to undimmedRuby,
            )
        }
    }

    val rubySolidColor = when {
        !isActiveLine && isPastLine -> inactiveRubyBase.copy(alpha = 0.45f)
        !isActiveLine -> inactiveRubyBase.copy(alpha = 0.48f)
        !karaokeSweep -> sweepAccent
        progress >= 1f -> sweepAccent
        else -> undimmedRuby
    }

    val effRubyGlow = glowIntensity.coerceIn(0f, 2.0f)
    val rubyShadow = if (isActiveLine && (progress > 0f || !karaokeSweep) && effRubyGlow > 0.25f) {
        Shadow(
            color = palette.glowColor.copy(alpha = (0.35f * effRubyGlow).coerceIn(0f, 0.95f)),
            offset = Offset.Zero,
            blurRadius = 10f * effRubyGlow,
        )
    } else {
        null
    }

    val style = when {
        isActiveLine && rubySweepBrush != null -> TextStyle(
            brush = rubySweepBrush,
            fontSize = rubyFontSize,
            lineHeight = (rubyFontSize.value * 1.15f).sp,
            fontWeight = FontWeight.SemiBold,
            shadow = rubyShadow,
        )
        else -> TextStyle(
            color = rubySolidColor,
            fontSize = rubyFontSize,
            lineHeight = (rubyFontSize.value * 1.15f).sp,
            fontWeight = if (isActiveLine && (progress > 0f || !karaokeSweep)) FontWeight.SemiBold else FontWeight.Normal,
            shadow = rubyShadow,
        )
    }

    Text(
        text = text,
        style = style,
        textAlign = TextAlign.Center,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .padding(horizontal = 1.dp)
            .drawWithContent { drawContent() },
    )
}

@Composable
private fun RubyGroupAtom(
    segment: LyricSegment,
    units: List<FloatTextUnit>,
    segmentProgress: Float,
    isActiveLine: Boolean,
    isPastLine: Boolean,
    showRubySlot: Boolean,
    karaokeSweep: Boolean,
    baseFontSize: TextUnit,
    rubyFontSize: TextUnit,
    fontWeight: FontWeight,
    glowIntensity: Float,
    maxLiftPx: Float,
    palette: LyricThemePalette,
) {
    val rubyComposable: @Composable () -> Unit = {
        if (showRubySlot) {
            RubyAnnotationText(
                text = segment.ruby.orEmpty(),
                visible = !segment.ruby.isNullOrBlank(),
                progress = segmentProgress,
                isActiveLine = isActiveLine,
                isPastLine = isPastLine,
                karaokeSweep = karaokeSweep,
                rubyFontSize = rubyFontSize,
                glowIntensity = glowIntensity,
                palette = palette,
            )
        }
    }

    val baseRowComposable: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.Bottom) {
            units.forEach { unit ->
                if (unit.isWhitespace) {
                    Text(
                        text = unit.text,
                        fontSize = baseFontSize,
                        color = Color.Transparent,
                    )
                } else {
                    val uProgress = if (karaokeSweep) unitProgress(segmentProgress, unit) else segmentProgress
                    val liftPx = calculateUnitLiftPx(isActiveLine, karaokeSweep, uProgress, maxLiftPx)
                    val uDurationMs = if (units.size == 1) {
                        segment.durationMs
                    } else {
                        (segment.durationMs * (unit.endFrac - unit.startFrac)).toLong().coerceAtLeast(1L)
                    }
                    val uScale = calculateHeldWordScale(isActiveLine, karaokeSweep, uProgress, uDurationMs)
                    BaseTextToken(
                        text = unit.text,
                        progress = uProgress,
                        unitDurationMs = uDurationMs,
                        isActiveLine = isActiveLine,
                        isPastLine = isPastLine,
                        karaokeSweep = karaokeSweep,
                        baseFontSize = baseFontSize,
                        fontWeight = fontWeight,
                        glowIntensity = glowIntensity,
                        palette = palette,
                        modifier = Modifier.graphicsLayer {
                            translationY = liftPx
                            scaleX = uScale
                            scaleY = uScale
                        },
                    )
                }
            }
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 1.5.dp),
    ) {
        if (segment.rubyPosition == RubyPosition.UNDER) {
            baseRowComposable()
            rubyComposable()
        } else {
            rubyComposable()
            baseRowComposable()
        }
    }
}

@Composable
private fun RubyAtom(
    text: String,
    ruby: String?,
    rubyPosition: RubyPosition,
    progress: Float,
    unitDurationMs: Long,
    isActiveLine: Boolean,
    isPastLine: Boolean,
    showRubySlot: Boolean,
    showRubyText: Boolean,
    karaokeSweep: Boolean,
    baseFontSize: TextUnit,
    rubyFontSize: TextUnit,
    fontWeight: FontWeight,
    glowIntensity: Float,
    maxLiftPx: Float,
    palette: LyricThemePalette,
) {
    val liftPx = calculateUnitLiftPx(isActiveLine, karaokeSweep, progress, maxLiftPx)
    val wordScale = calculateHeldWordScale(isActiveLine, karaokeSweep, progress, unitDurationMs)
    val hasRuby = showRubyText && !ruby.isNullOrBlank()
    val rubyText = ruby.orEmpty()

    val rubyComposable: @Composable () -> Unit = {
        if (showRubySlot) {
            RubyAnnotationText(
                text = rubyText,
                visible = hasRuby,
                progress = progress,
                isActiveLine = isActiveLine,
                isPastLine = isPastLine,
                karaokeSweep = karaokeSweep,
                rubyFontSize = rubyFontSize,
                glowIntensity = glowIntensity,
                palette = palette,
            )
        }
    }

    val baseComposable: @Composable () -> Unit = {
        BaseTextToken(
            text = text,
            progress = progress,
            unitDurationMs = unitDurationMs,
            isActiveLine = isActiveLine,
            isPastLine = isPastLine,
            karaokeSweep = karaokeSweep,
            baseFontSize = baseFontSize,
            fontWeight = fontWeight,
            glowIntensity = glowIntensity,
            palette = palette,
        )
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .padding(horizontal = if (hasRuby) 1.5.dp else 0.dp)
            .graphicsLayer {
                translationY = liftPx
                scaleX = wordScale
                scaleY = wordScale
            },
    ) {
        if (rubyPosition == RubyPosition.UNDER) {
            baseComposable()
            rubyComposable()
        } else {
            rubyComposable()
            baseComposable()
        }
    }
}
