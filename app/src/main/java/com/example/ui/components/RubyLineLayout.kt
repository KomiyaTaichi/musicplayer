package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.LyricAlignment
import com.example.model.LyricLine
import com.example.model.LyricSegment
import com.example.model.LyricStyleConfig
import com.example.model.LyricStylePresets
import com.example.model.LyricThemePalette
import com.example.model.LyricVisualStyle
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

private fun isBreakSpaceChar(ch: Char): Boolean = ch == ' ' || ch == '\u3000' || ch.isWhitespace()

/**
 * Splits leading, trailing, and internal whitespace runs out of non-ruby segments so
 * [SpacePreferredWrapLayout] always sees explicit break-space tokens (e.g. enhanced LRC
 * segments like `"上 "` produced by `<00:31.316>上 <00:31.566>雄`).
 */
internal fun splitWhitespaceForWrap(segments: List<LyricSegment>): List<LyricSegment> {
    if (segments.none { !it.isWhitespace && it.ruby.isNullOrBlank() && it.text.any(::isBreakSpaceChar) }) {
        return segments
    }
    val result = ArrayList<LyricSegment>(segments.size + 4)
    for (seg in segments) {
        if (seg.isWhitespace || isBreakSpaceText(seg.text) || !seg.ruby.isNullOrBlank() ||
            seg.text.none(::isBreakSpaceChar)
        ) {
            result.add(seg)
            continue
        }
        val text = seg.text
        val chunks = mutableListOf<Pair<String, Boolean>>()
        var i = 0
        while (i < text.length) {
            val isWs = isBreakSpaceChar(text[i])
            val start = i
            while (i < text.length && isBreakSpaceChar(text[i]) == isWs) i++
            chunks.add(text.substring(start, i) to isWs)
        }
        val nonWsChunks = chunks.filter { !it.second }
        if (nonWsChunks.isEmpty()) {
            result.add(seg.copy(isWhitespace = true))
            continue
        }
        if (nonWsChunks.size == 1) {
            var seenNonWs = false
            for ((chunkText, isWs) in chunks) {
                if (isWs) {
                    val wsTime = if (seenNonWs) seg.endMs else seg.startMs
                    result.add(
                        LyricSegment(
                            text = chunkText,
                            startMs = wsTime,
                            endMs = wsTime,
                            isWhitespace = true,
                        ),
                    )
                } else {
                    seenNonWs = true
                    result.add(seg.copy(text = chunkText, isWhitespace = false))
                }
            }
        } else {
            val totalChars = nonWsChunks.sumOf { it.first.length }.coerceAtLeast(1)
            val totalDurMs = (seg.endMs - seg.startMs).coerceAtLeast(1L)
            var consumedChars = 0
            var lastEndMs = seg.startMs
            for ((idx, chunk) in chunks.withIndex()) {
                val (chunkText, isWs) = chunk
                if (isWs) {
                    result.add(
                        LyricSegment(
                            text = chunkText,
                            startMs = lastEndMs,
                            endMs = lastEndMs,
                            isWhitespace = true,
                        ),
                    )
                } else {
                    val startMs = seg.startMs + (totalDurMs * consumedChars) / totalChars
                    consumedChars += chunkText.length
                    val isLastNonWs = idx == chunks.indexOfLast { !it.second }
                    val endMs = if (isLastNonWs) {
                        seg.endMs
                    } else {
                        (seg.startMs + (totalDurMs * consumedChars) / totalChars)
                            .coerceIn(startMs + 1L, seg.endMs)
                    }
                    lastEndMs = endMs
                    result.add(
                        seg.copy(
                            text = chunkText,
                            startMs = startMs,
                            endMs = endMs.coerceAtLeast(startMs + 1L),
                            isWhitespace = false,
                        ),
                    )
                }
            }
        }
    }
    return result
}

private data class WrapTokenParentData(val isBreakSpace: Boolean)

private class BreakSpaceModifier(val isBreakSpace: Boolean) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any {
        return WrapTokenParentData(isBreakSpace)
    }
}

internal fun Modifier.breakSpace(isSpace: Boolean): Modifier {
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
internal fun SpacePreferredWrapLayout(
    horizontalAlignment: Alignment.Horizontal,
    rowSpacing: Dp,
    alignTop: Boolean = false,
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
                    val itemY = if (alignTop) y else y + (rowHeight - p.height)
                    p.placeRelative(x = x, y = itemY)
                    x += p.width
                }
                y += rowHeight + spacingPx
            }
        }
    }
}

/**
 * Visual character width in em units relative to base font size.
 * CJK / fullwidth characters occupy ~1.04em; ASCII / Latin characters ~0.58em; whitespace ~0.34em.
 */
private fun textVisualWidthEm(text: String): Float {
    var width = 0f
    for (ch in text) {
        width += when {
            ch == ' ' -> 0.34f
            ch == '\u3000' -> 1.00f
            ch.isWhitespace() -> 0.30f
            ch.code > 0x7F -> 1.04f
            ch in 'i'..'l' || ch == 'I' || ch == '!' || ch == '.' || ch == ',' || ch == ':' || ch == ';' || ch == '\'' -> 0.36f
            ch == 'W' || ch == 'M' || ch == 'm' || ch == 'w' -> 0.88f
            ch.isUpperCase() -> 0.72f
            else -> 0.58f
        }
    }
    return width
}

/**
 * Computes an adaptive font size (in sp) for [line] inside a container of [availableWidthDp]
 * (and optional [availableHeightDp] ceiling).
 *
 * When a line cannot fit at [requestedSp], it is allowed to wrap cleanly into multiple rows via
 * [SpacePreferredWrapLayout] AND shrinks smoothly so that:
 * - No unbreakable word or ruby-annotated token ever overflows horizontally.
 * - Long lines do not turn into unreadable walls of rows or overflow vertically.
 */
internal fun computeAdaptiveLyricFontSizeSp(
    line: LyricLine,
    requestedSp: Float,
    minSp: Float,
    availableWidthDp: Float,
    availableHeightDp: Float? = null,
    showRuby: Boolean = true,
    rubySizeRatio: Float = 0.40f,
    hasExtraSecondaryLine: Boolean = false,
    maxPreferredRows: Int = 4,
): Float {
    if (availableWidthDp <= 0f || line.segments.isEmpty()) {
        return requestedSp.coerceAtLeast(minSp)
    }

    val effectiveWidth = (availableWidthDp * 0.94f).coerceAtLeast(48f)
    val lineHasRuby = showRuby && line.segments.any { it.hasRuby }

    data class EmToken(val widthEm: Float, val isSpace: Boolean)
    val tokens = mutableListOf<EmToken>()
    var maxAtomEm = 0f

    for (seg in line.segments) {
        if (seg.isWhitespace || isBreakSpaceText(seg.text)) {
            tokens.add(EmToken(textVisualWidthEm(seg.text).coerceAtLeast(0.30f), isSpace = true))
        } else if (showRuby && seg.hasRuby) {
            val baseEm = textVisualWidthEm(seg.text)
            val rubyEm = textVisualWidthEm(seg.ruby.orEmpty()) * rubySizeRatio.coerceIn(0.25f, 1.0f)
            val atomEm = maxOf(baseEm, rubyEm) + 0.16f
            tokens.add(EmToken(atomEm, isSpace = false))
            if (atomEm > maxAtomEm) maxAtomEm = atomEm
        } else {
            val units = splitIntoFloatUnits(seg.text)
            for (u in units) {
                if (u.isWhitespace || isBreakSpaceText(u.text)) {
                    tokens.add(EmToken(textVisualWidthEm(u.text).coerceAtLeast(0.30f), isSpace = true))
                } else {
                    val atomEm = textVisualWidthEm(u.text) + 0.04f
                    tokens.add(EmToken(atomEm, isSpace = false))
                    if (atomEm > maxAtomEm) maxAtomEm = atomEm
                }
            }
        }
    }

    if (tokens.isEmpty()) return requestedSp.coerceAtLeast(minSp)

    fun estimateRowCount(sp: Float): Int {
        var rows = 1
        var rowWidth = 0f
        var pendingSpace = 0f
        var i = 0
        while (i < tokens.size) {
            if (tokens[i].isSpace) {
                var spW = 0f
                while (i < tokens.size && tokens[i].isSpace) {
                    spW += tokens[i].widthEm * sp
                    i++
                }
                if (rowWidth > 0f) pendingSpace += spW
                continue
            }
            var phraseWidth = 0f
            val start = i
            while (i < tokens.size && !tokens[i].isSpace) {
                phraseWidth += tokens[i].widthEm * sp
                i++
            }
            if (rowWidth > 0f && rowWidth + pendingSpace + phraseWidth <= effectiveWidth) {
                rowWidth += pendingSpace + phraseWidth
                pendingSpace = 0f
            } else {
                if (rowWidth > 0f) {
                    rows++
                    rowWidth = 0f
                    pendingSpace = 0f
                }
                if (phraseWidth <= effectiveWidth) {
                    rowWidth = phraseWidth
                } else {
                    for (j in start until i) {
                        val tokW = tokens[j].widthEm * sp
                        if (rowWidth > 0f && rowWidth + tokW > effectiveWidth) {
                            rows++
                            rowWidth = tokW
                        } else {
                            rowWidth += tokW
                        }
                    }
                }
            }
        }
        return rows
    }

    val safeRubyRatio = rubySizeRatio.coerceIn(0.25f, 1.0f)
    val lineHeightEm = if (lineHasRuby) 1.30f + safeRubyRatio * 1.18f else 1.30f
    val secondaryMultiplier = if (hasExtraSecondaryLine) 0.56f else 0f

    fun fitsAt(sp: Float): Boolean {
        if (maxAtomEm * sp > effectiveWidth) return false
        val rows = estimateRowCount(sp)
        if (rows > maxPreferredRows) return false
        if (availableHeightDp != null && availableHeightDp > 0f) {
            val totalHeight = rows * sp * lineHeightEm +
                sp * secondaryMultiplier +
                (if (hasExtraSecondaryLine) 18f else 0f)
            if (totalHeight > availableHeightDp * 0.90f) return false
        }
        return true
    }

    val hardMaxByAtom = if (maxAtomEm > 0f) effectiveWidth / maxAtomEm else requestedSp
    val upper = minOf(requestedSp, hardMaxByAtom).coerceAtLeast(10f)
    if (fitsAt(upper)) return upper

    val lower = minOf(minSp, upper).coerceAtLeast(10f)
    var lo = lower
    var hi = upper
    repeat(14) {
        val mid = (lo + hi) * 0.5f
        if (fitsAt(mid)) {
            lo = mid
        } else {
            hi = mid
        }
    }
    return lo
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
    forceArtistAlternating: Boolean = false,
    forceWordSweep: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val lineHasRuby = remember(line, styleConfig.showRuby) {
        styleConfig.showRuby && line.segments.any { it.hasRuby }
    }
    val horizontalArrangement = when {
        line.isCentered -> Arrangement.Center
        line.isRightAligned -> Arrangement.End
        forceArtistAlternating -> Arrangement.Start
        styleConfig.alignment == LyricAlignment.CENTER -> Arrangement.Center
        else -> Arrangement.Start
    }
    val textAlign = when {
        line.isCentered -> TextAlign.Center
        line.isRightAligned -> TextAlign.End
        forceArtistAlternating -> TextAlign.Start
        styleConfig.alignment == LyricAlignment.CENTER -> TextAlign.Center
        else -> TextAlign.Start
    }
    val columnAlign = when {
        line.isCentered -> Alignment.CenterHorizontally
        line.isRightAligned -> Alignment.End
        forceArtistAlternating -> Alignment.Start
        styleConfig.alignment == LyricAlignment.CENTER -> Alignment.CenterHorizontally
        else -> Alignment.Start
    }

    val activeWeightValue = styleConfig.fontWeight.coerceIn(100, 900)
    val inactiveWeightValue = (activeWeightValue - 100).coerceIn(100, 900)
    val fontWeight = FontWeight(if (isActive) activeWeightValue else inactiveWeightValue)
    val density = LocalDensity.current
    val maxLiftPx = remember(density) { with(density) { 3.0.dp.toPx() } }
    val effectiveRubyPosition = styleConfig.rubyPosition
    val hasSecondaryLine = line.backgroundSegments.isNotEmpty() ||
        (styleConfig.showTranslation && (line.distinctTranslation != null || line.distinctBackgroundTranslation != null)) ||
        (styleConfig.showRomanization && !line.romanization.isNullOrBlank())

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val availableWidthDp = if (constraints.hasBoundedWidth) maxWidth.value else 0f
        val effectiveFontSizeSp = remember(
            line,
            styleConfig.fontSizeSp,
            styleConfig.showRuby,
            styleConfig.rubySizeRatio,
            availableWidthDp,
            hasSecondaryLine,
        ) {
            if (availableWidthDp > 0f) {
                computeAdaptiveLyricFontSizeSp(
                    line = line,
                    requestedSp = styleConfig.fontSizeSp,
                    minSp = 12f,
                    availableWidthDp = availableWidthDp,
                    availableHeightDp = null,
                    showRuby = styleConfig.showRuby,
                    rubySizeRatio = styleConfig.rubySizeRatio,
                    hasExtraSecondaryLine = hasSecondaryLine,
                    maxPreferredRows = 4,
                )
            } else {
                styleConfig.fontSizeSp
            }
        }
        val baseFontSp = effectiveFontSizeSp.sp
        val rubyFontSp = (effectiveFontSizeSp * styleConfig.rubySizeRatio)
            .coerceIn(10f, effectiveFontSizeSp.coerceAtLeast(10f))
            .sp
        val rubySpacing = LyricVisualStyle.computeScaledRubySpacingDp(
            rubySpacingDp = styleConfig.rubySpacingDp,
            effectiveFontSizeSp = effectiveFontSizeSp,
        ).dp

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = columnAlign,
    ) {
        val useWordSweep = isActive && styleConfig.karaokeSweepEnabled && (line.hasWordTiming || forceWordSweep)
        SpacePreferredWrapLayout(
            horizontalAlignment = columnAlign,
            rowSpacing = 4.dp,
            alignTop = lineHasRuby && effectiveRubyPosition == RubyPosition.UNDER,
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

                    if (hasRuby) {
                        // Treat any ruby-annotated phrase or single character as one unified word unit
                        RubyAtom(
                            text = segment.text,
                            ruby = segment.ruby,
                            rubyPosition = effectiveRubyPosition,
                            rubySpacing = rubySpacing,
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
                            sweepBlurDp = styleConfig.sweepBlurDp,
                            sweepFeatherDp = styleConfig.sweepFeatherDp,
                            maxLiftPx = maxLiftPx,
                            palette = palette,
                            enhancedSweepContrast = styleConfig.enhancedSweepContrast,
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
                                    rubyPosition = effectiveRubyPosition,
                                    rubySpacing = rubySpacing,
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
                                    sweepBlurDp = styleConfig.sweepBlurDp,
                                    sweepFeatherDp = styleConfig.sweepFeatherDp,
                                    maxLiftPx = maxLiftPx,
                                    palette = palette,
                                    enhancedSweepContrast = styleConfig.enhancedSweepContrast,
                                )
                            }
                        }
                    }
                }
            }
        }

        val displayTranslation = line.distinctTranslation
        val displayBgTranslation = line.distinctBackgroundTranslation
        val hasSeparateBgSection = line.backgroundSegments.isNotEmpty()
        val isDarkForTrans = LocalIsDarkTheme.current
        val resolvedTransColor = if (styleConfig.showTranslation && (displayTranslation != null || displayBgTranslation != null)) {
            LyricStylePresets.resolveTranslationColor(
                baseColor = palette.translationColor,
                isDark = isDarkForTrans,
            )
        } else {
            palette.translationColor
        }
        val mainTransAlpha = if (isDarkForTrans) {
            if (isActive) 0.90f else 0.40f
        } else {
            if (isActive) 0.92f else 0.72f
        }
        val mainTransSp = styleConfig.translationFontSizeSp.coerceIn(
            com.example.model.LyricVisualStyle.MIN_MINI_FONT_SIZE_SP,
            com.example.model.LyricVisualStyle.MAX_FONT_SIZE_SP,
        )

        // When harmony vocals exist, keep the lead translation grouped directly beneath the lead vocal.
        if (hasSeparateBgSection && styleConfig.showTranslation && displayTranslation != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = displayTranslation,
                textAlign = textAlign,
                color = resolvedTransColor.copy(alpha = mainTransAlpha),
                fontSize = mainTransSp.sp,
                lineHeight = (mainTransSp * 1.38f).sp,
                fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Background echo vocal line (Apple Music ttm:role="x-bg"):
        // Appears smoothly together with the active lead line, stays calm/unplayed
        // until playback reaches its start time, sweeps word-by-word, then collapses smoothly
        // after the harmony finishes.
        if (hasSeparateBgSection) {
            val bgFontSizeValue = (effectiveFontSizeSp * 0.62f).coerceIn(12f, 32f)
            val bgFontSp = bgFontSizeValue.sp
            val bgRubyFontSp = (bgFontSizeValue * styleConfig.rubySizeRatio)
                .coerceIn(9f, bgFontSizeValue.coerceAtLeast(9f))
                .sp
            val bgRubySpacing = (rubySpacing.value * 0.65f).coerceAtLeast(0.5f).dp
            val bgHasRuby = remember(line.backgroundSegments, styleConfig.showRuby) {
                styleConfig.showRuby && line.backgroundSegments.any { it.hasRuby }
            }
            val bgStartMs = remember(line.backgroundSegments) {
                line.backgroundSegments.minOfOrNull { it.startMs } ?: line.startMs
            }
            val bgHasDistinctTiming = remember(line.backgroundSegments, line.startMs, line.endMs) {
                line.backgroundSegments.isNotEmpty() &&
                    (line.backgroundSegments.size > 1 || bgStartMs > line.startMs) &&
                    line.backgroundSegments.any { it.startMs != line.startMs || it.endMs != line.endMs }
            }
            val bgHasWordTiming = remember(line.backgroundSegments, line.startMs, line.endMs) {
                line.backgroundSegments.size > 1 && line.backgroundSegments.any { it.startMs != line.startMs || it.endMs != line.endMs }
            }
            val isHarmonyStarted = !bgHasDistinctTiming || isPast || (isActive && positionMs >= bgStartMs)
            val useBgWordSweep = isActive && isHarmonyStarted && styleConfig.karaokeSweepEnabled && (bgHasWordTiming || useWordSweep)
            val harmonyEnterEasing = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
            val harmonyExitEasing = remember { CubicBezierEasing(0.4f, 0f, 0.2f, 1f) }
            val bgVocalAlpha by animateFloatAsState(
                targetValue = if (isHarmonyStarted) 0.82f else 0.48f,
                animationSpec = tween(durationMillis = 380, easing = harmonyEnterEasing),
                label = "harmony_vocal_alpha",
            )
            val bgTransAlpha by animateFloatAsState(
                targetValue = if (isDarkForTrans) {
                    if (isHarmonyStarted) 0.72f else 0.42f
                } else {
                    if (isHarmonyStarted) 0.76f else 0.48f
                },
                animationSpec = tween(durationMillis = 380, easing = harmonyEnterEasing),
                label = "harmony_trans_alpha",
            )
            AnimatedVisibility(
                visible = isActive,
                enter = fadeIn(animationSpec = tween(durationMillis = 420, easing = harmonyEnterEasing)) +
                    expandVertically(
                        animationSpec = tween(durationMillis = 460, easing = harmonyEnterEasing),
                        expandFrom = Alignment.Top,
                    ),
                exit = fadeOut(animationSpec = tween(durationMillis = 340, easing = harmonyExitEasing)) +
                    shrinkVertically(
                        animationSpec = tween(durationMillis = 400, easing = harmonyExitEasing),
                        shrinkTowards = Alignment.Top,
                    ),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = columnAlign,
                ) {
                    Spacer(modifier = Modifier.height(4.dp))
                    SpacePreferredWrapLayout(
                        horizontalAlignment = columnAlign,
                        rowSpacing = 2.dp,
                        alignTop = bgHasRuby && effectiveRubyPosition == RubyPosition.UNDER,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { alpha = bgVocalAlpha },
                    ) {
                        line.backgroundSegments.forEach { bgSeg ->
                            val segProgress = if (useBgWordSweep) {
                                val segDur = bgSeg.durationMs.toFloat()
                                ((positionMs - bgSeg.startMs).toFloat() / segDur).coerceIn(0f, 1f)
                            } else if (isPast || (isActive && isHarmonyStarted)) {
                                1f
                            } else {
                                0f
                            }
                            if (bgSeg.isWhitespace || isBreakSpaceText(bgSeg.text)) {
                                Text(
                                    text = bgSeg.text,
                                    fontSize = bgFontSp,
                                    color = Color.Transparent,
                                    modifier = Modifier.breakSpace(true),
                                )
                            } else {
                                val hasRuby = styleConfig.showRuby && bgSeg.hasRuby
                                if (hasRuby) {
                                    RubyAtom(
                                        text = bgSeg.text,
                                        ruby = bgSeg.ruby,
                                        rubyPosition = effectiveRubyPosition,
                                        rubySpacing = bgRubySpacing,
                                        progress = segProgress,
                                        unitDurationMs = bgSeg.durationMs,
                                        isActiveLine = isActive && isHarmonyStarted,
                                        isPastLine = isPast,
                                        showRubySlot = bgHasRuby,
                                        showRubyText = true,
                                        karaokeSweep = useBgWordSweep,
                                        baseFontSize = bgFontSp,
                                        rubyFontSize = bgRubyFontSp,
                                        fontWeight = FontWeight.Medium,
                                        glowIntensity = styleConfig.glowIntensity * 0.7f,
                                        sweepBlurDp = styleConfig.sweepBlurDp,
                                        sweepFeatherDp = styleConfig.sweepFeatherDp,
                                        maxLiftPx = maxLiftPx * 0.65f,
                                        palette = palette,
                                        enhancedSweepContrast = styleConfig.enhancedSweepContrast,
                                    )
                                } else {
                                    val bgUnits = remember(bgSeg.text) { splitIntoFloatUnits(bgSeg.text) }
                                    bgUnits.forEach { unit ->
                                        if (unit.isWhitespace || isBreakSpaceText(unit.text)) {
                                            Text(
                                                text = unit.text,
                                                fontSize = bgFontSp,
                                                color = Color.Transparent,
                                                modifier = Modifier.breakSpace(true),
                                            )
                                        } else {
                                            val uProgress = if (useBgWordSweep) unitProgress(segProgress, unit) else segProgress
                                            val uDurationMs = if (bgUnits.size == 1) {
                                                bgSeg.durationMs
                                            } else {
                                                (bgSeg.durationMs * (unit.endFrac - unit.startFrac)).toLong().coerceAtLeast(1L)
                                            }
                                            RubyAtom(
                                                text = unit.text,
                                                ruby = null,
                                                rubyPosition = effectiveRubyPosition,
                                                rubySpacing = bgRubySpacing,
                                                progress = uProgress,
                                                unitDurationMs = uDurationMs,
                                                isActiveLine = isActive && isHarmonyStarted,
                                                isPastLine = isPast,
                                                showRubySlot = bgHasRuby,
                                                showRubyText = false,
                                                karaokeSweep = useBgWordSweep,
                                                baseFontSize = bgFontSp,
                                                rubyFontSize = bgRubyFontSp,
                                                fontWeight = FontWeight.Medium,
                                                glowIntensity = styleConfig.glowIntensity * 0.7f,
                                                sweepBlurDp = styleConfig.sweepBlurDp,
                                                sweepFeatherDp = styleConfig.sweepFeatherDp,
                                                maxLiftPx = maxLiftPx * 0.65f,
                                                palette = palette,
                                                enhancedSweepContrast = styleConfig.enhancedSweepContrast,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Harmony translation grouped directly under the harmony vocal line
                    if (styleConfig.showTranslation && displayBgTranslation != null) {
                        val bgTransSp = (mainTransSp * 0.80f).coerceIn(10f, 22f)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = displayBgTranslation,
                            textAlign = textAlign,
                            color = resolvedTransColor.copy(alpha = bgTransAlpha),
                            fontSize = bgTransSp.sp,
                            lineHeight = (bgTransSp * 1.32f).sp,
                            fontWeight = FontWeight.Normal,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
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
                fontSize = (effectiveFontSizeSp * 0.50f).coerceIn(11f, 20f).sp,
                fontWeight = FontWeight.Normal,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Translation line for lines without harmony vocals (omitted when identical to original text)
        if (!hasSeparateBgSection && styleConfig.showTranslation && displayTranslation != null) {
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = displayTranslation,
                textAlign = textAlign,
                color = resolvedTransColor.copy(alpha = mainTransAlpha),
                fontSize = mainTransSp.sp,
                lineHeight = (mainTransSp * 1.38f).sp,
                fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                modifier = Modifier.fillMaxWidth(),
            )
        }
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
    val settledLiftPx = -maxLiftPx * 0.62f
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
    val maxBonus = ((unitDurationMs - 800L) / 2000f).coerceIn(0.08f, 0.14f)
    return (1f + maxBonus * arc).coerceIn(1f, 1.14f)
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

/**
 * Maps linear sweep progress (0..1) to strictly monotonic horizontal gradient stops (start, end)
 * so feather = 0 produces a razor-sharp edge and feather > 0 smoothly ramps across [featherPx].
 */
internal fun computeSweepBrushStops(
    progress: Float,
    widthPx: Float,
    featherPx: Float,
    blurPx: Float,
): Pair<Float, Float> {
    val clampedProgress = progress.coerceIn(0f, 1f)
    val effectiveFeatherPx = maxOf(featherPx, blurPx * 1.4f)
    if (effectiveFeatherPx <= 0.1f || widthPx <= 1f) {
        val edge = clampedProgress.coerceIn(0.002f, 0.996f)
        val end = (edge + 0.002f).coerceAtMost(0.999f)
        return edge to end
    }
    val frac = (effectiveFeatherPx / widthPx).coerceIn(0.004f, 0.95f)
    val start = (-frac) + (1f + frac) * clampedProgress
    val end = start + frac
    val safeStart = start.coerceIn(0f, 0.998f)
    val safeEnd = end.coerceIn(safeStart + 0.001f, 1f)
    return safeStart to safeEnd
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
    sweepBlurDp: Float,
    sweepFeatherDp: Float,
    palette: LyricThemePalette,
    enhancedSweepContrast: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val isDark = LocalIsDarkTheme.current
    val sweepAccent = if (enhancedSweepContrast) palette.sweepAccentColor else palette.activeStart
    val undimmedActiveText = LyricStylePresets.resolveUnplayedBaseTextColor(isDark = isDark)
    val inactiveBaseColor = LyricStylePresets.resolveInactiveBaseTextColor(palette = palette, isDark = isDark)
    val clampedBlurDp = sweepBlurDp.coerceIn(LyricVisualStyle.MIN_SWEEP_BLUR_DP, LyricVisualStyle.MAX_SWEEP_BLUR_DP)
    val clampedFeatherDp = sweepFeatherDp.coerceIn(LyricVisualStyle.MIN_SWEEP_FEATHER_DP, LyricVisualStyle.MAX_SWEEP_FEATHER_DP)
    val blurPx = with(density) { clampedBlurDp.dp.toPx() }
    val featherPx = with(density) { clampedFeatherDp.dp.toPx() }
    var measuredWidthPx by remember { mutableFloatStateOf(0f) }

    val sweepBrush = when {
        !isActiveLine -> null
        !karaokeSweep -> null
        progress >= 1f || progress <= 0f -> null
        else -> {
            val (startStop, endStop) = computeSweepBrushStops(
                progress = progress,
                widthPx = measuredWidthPx,
                featherPx = featherPx,
                blurPx = blurPx,
            )
            when {
                startStop <= 0.001f && endStop >= 0.999f -> Brush.horizontalGradient(
                    0f to sweepAccent,
                    1f to undimmedActiveText,
                )
                startStop <= 0.001f -> Brush.horizontalGradient(
                    0f to sweepAccent,
                    endStop to undimmedActiveText,
                    1f to undimmedActiveText,
                )
                endStop >= 0.999f -> Brush.horizontalGradient(
                    0f to sweepAccent,
                    startStop to sweepAccent,
                    1f to undimmedActiveText,
                )
                else -> Brush.horizontalGradient(
                    0f to sweepAccent,
                    startStop to sweepAccent,
                    endStop to undimmedActiveText,
                    1f to undimmedActiveText,
                )
            }
        }
    }

    val solidActiveColor = when {
        !karaokeSweep -> sweepAccent
        progress >= 1f -> sweepAccent
        else -> undimmedActiveText
    }

    val heldGlowBoost = calculateHeldWordGlowBoost(isActiveLine, karaokeSweep, progress, unitDurationMs)
    val hasSweepBlur = isActiveLine && karaokeSweep && clampedBlurDp > 0.05f && progress > 0f && progress < 1f
    val baseShadow = if (isActiveLine && (progress > 0f || !karaokeSweep) && (glowIntensity > 0.2f || heldGlowBoost > 0f || hasSweepBlur)) {
        val effGlow = glowIntensity.coerceIn(0f, 2.0f).coerceAtLeast(if (heldGlowBoost > 0f) 0.7f else 0f)
        val glowRadius = if (glowIntensity > 0.2f || heldGlowBoost > 0f) 16f * effGlow + 24f * heldGlowBoost else 0f
        val sweepBlurRadius = if (hasSweepBlur) blurPx * 2.4f else 0f
        val finalRadius = maxOf(glowRadius, sweepBlurRadius)
        val finalColor = if (hasSweepBlur && sweepBlurRadius >= glowRadius) {
            sweepAccent.copy(alpha = (0.58f + 0.34f * (clampedBlurDp / LyricVisualStyle.MAX_SWEEP_BLUR_DP)).coerceIn(0f, 0.95f))
        } else {
            palette.glowColor.copy(alpha = (0.45f * effGlow + 0.42f * heldGlowBoost).coerceIn(0f, 0.98f))
        }
        Shadow(
            color = finalColor,
            offset = Offset.Zero,
            blurRadius = finalRadius,
        )
    } else {
        null
    }

    val staticInactiveColor = if (isPastLine) inactiveBaseColor.copy(alpha = 0.72f) else inactiveBaseColor
    val style = if (isActiveLine && sweepBrush != null) {
        TextStyle(
            brush = sweepBrush,
            fontSize = baseFontSize,
            lineHeight = TextUnit.Unspecified,
            fontWeight = fontWeight,
            shadow = baseShadow,
        )
    } else if (isActiveLine && baseShadow != null) {
        TextStyle(
            color = solidActiveColor,
            fontSize = baseFontSize,
            lineHeight = TextUnit.Unspecified,
            fontWeight = fontWeight,
            shadow = baseShadow,
        )
    } else if (isActiveLine) {
        remember(solidActiveColor, baseFontSize, fontWeight) {
            TextStyle(
                color = solidActiveColor,
                fontSize = baseFontSize,
                lineHeight = TextUnit.Unspecified,
                fontWeight = fontWeight,
            )
        }
    } else {
        remember(staticInactiveColor, baseFontSize, fontWeight) {
            TextStyle(
                color = staticInactiveColor,
                fontSize = baseFontSize,
                lineHeight = TextUnit.Unspecified,
                fontWeight = fontWeight,
            )
        }
    }

    Text(
        text = text,
        style = style,
        textAlign = TextAlign.Center,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Visible,
        modifier = modifier.onSizeChanged { measuredWidthPx = it.width.toFloat() },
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
    sweepBlurDp: Float,
    sweepFeatherDp: Float,
    palette: LyricThemePalette,
    enhancedSweepContrast: Boolean = false,
) {
    val density = LocalDensity.current
    val isDark = LocalIsDarkTheme.current
    val sweepAccent = if (enhancedSweepContrast) palette.sweepAccentColor else palette.activeStart
    val undimmedRuby = LyricStylePresets.resolveUnplayedRubyColor(isDark = isDark)
    val inactiveRubyBase = LyricStylePresets.resolveInactiveBaseTextColor(palette = palette, isDark = isDark)
    val clampedBlurDp = sweepBlurDp.coerceIn(LyricVisualStyle.MIN_SWEEP_BLUR_DP, LyricVisualStyle.MAX_SWEEP_BLUR_DP)
    val clampedFeatherDp = sweepFeatherDp.coerceIn(LyricVisualStyle.MIN_SWEEP_FEATHER_DP, LyricVisualStyle.MAX_SWEEP_FEATHER_DP)
    val blurPx = with(density) { clampedBlurDp.dp.toPx() }
    val featherPx = with(density) { clampedFeatherDp.dp.toPx() }
    var measuredWidthPx by remember { mutableFloatStateOf(0f) }

    if (!visible) {
        Text(
            text = " ",
            color = Color.Transparent,
            fontSize = rubyFontSize,
            lineHeight = TextUnit.Unspecified,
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
            val (startStop, endStop) = computeSweepBrushStops(
                progress = progress,
                widthPx = measuredWidthPx,
                featherPx = featherPx,
                blurPx = blurPx,
            )
            when {
                startStop <= 0.001f && endStop >= 0.999f -> Brush.horizontalGradient(
                    0f to sweepAccent,
                    1f to undimmedRuby,
                )
                startStop <= 0.001f -> Brush.horizontalGradient(
                    0f to sweepAccent,
                    endStop to undimmedRuby,
                    1f to undimmedRuby,
                )
                endStop >= 0.999f -> Brush.horizontalGradient(
                    0f to sweepAccent,
                    startStop to sweepAccent,
                    1f to undimmedRuby,
                )
                else -> Brush.horizontalGradient(
                    0f to sweepAccent,
                    startStop to sweepAccent,
                    endStop to undimmedRuby,
                    1f to undimmedRuby,
                )
            }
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
    val hasSweepBlur = isActiveLine && karaokeSweep && clampedBlurDp > 0.05f && progress > 0f && progress < 1f
    val rubyShadow = if (isActiveLine && (progress > 0f || !karaokeSweep) && (effRubyGlow > 0.25f || hasSweepBlur)) {
        val glowRadius = if (effRubyGlow > 0.25f) 10f * effRubyGlow else 0f
        val sweepBlurRadius = if (hasSweepBlur) blurPx * 1.6f else 0f
        val finalRadius = maxOf(glowRadius, sweepBlurRadius)
        val finalColor = if (hasSweepBlur && sweepBlurRadius >= glowRadius) {
            sweepAccent.copy(alpha = (0.50f + 0.35f * (clampedBlurDp / LyricVisualStyle.MAX_SWEEP_BLUR_DP)).coerceIn(0f, 0.92f))
        } else {
            palette.glowColor.copy(alpha = (0.35f * effRubyGlow).coerceIn(0f, 0.95f))
        }
        Shadow(
            color = finalColor,
            offset = Offset.Zero,
            blurRadius = finalRadius,
        )
    } else {
        null
    }

    val style = when {
        isActiveLine && rubySweepBrush != null -> TextStyle(
            brush = rubySweepBrush,
            fontSize = rubyFontSize,
            lineHeight = TextUnit.Unspecified,
            fontWeight = FontWeight.SemiBold,
            shadow = rubyShadow,
        )
        else -> TextStyle(
            color = rubySolidColor,
            fontSize = rubyFontSize,
            lineHeight = TextUnit.Unspecified,
            fontWeight = if (isActiveLine && (progress > 0f || !karaokeSweep)) FontWeight.SemiBold else FontWeight.Normal,
            shadow = rubyShadow,
        )
    }

    val keepRubySingleLine = text.length <= 10
    Text(
        text = text,
        style = style,
        textAlign = TextAlign.Center,
        maxLines = if (keepRubySingleLine) 1 else 2,
        softWrap = !keepRubySingleLine,
        overflow = TextOverflow.Visible,
        modifier = Modifier
            .padding(horizontal = 1.dp)
            .onSizeChanged { measuredWidthPx = it.width.toFloat() },
    )
}

@Composable
private fun RubyAtom(
    text: String,
    ruby: String?,
    rubyPosition: RubyPosition,
    rubySpacing: Dp,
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
    sweepBlurDp: Float,
    sweepFeatherDp: Float,
    maxLiftPx: Float,
    palette: LyricThemePalette,
    enhancedSweepContrast: Boolean = false,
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
                sweepBlurDp = sweepBlurDp,
                sweepFeatherDp = sweepFeatherDp,
                palette = palette,
                enhancedSweepContrast = enhancedSweepContrast,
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
            sweepBlurDp = sweepBlurDp,
            sweepFeatherDp = sweepFeatherDp,
            palette = palette,
            enhancedSweepContrast = enhancedSweepContrast,
        )
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = if (showRubySlot) Arrangement.spacedBy(rubySpacing) else Arrangement.Top,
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
