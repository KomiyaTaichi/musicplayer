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
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.VerticalAlignmentLine
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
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
import com.example.ui.theme.LocalLyricFontFamily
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

private val RubyBaseStartLine = VerticalAlignmentLine(::minOf)
private val RubyBaseEndLine = VerticalAlignmentLine(::maxOf)
private val RubyTextStartLine = VerticalAlignmentLine(::minOf)
private val RubyTextEndLine = VerticalAlignmentLine(::maxOf)

private fun forwardRubyLines(placeable: Placeable, xOffset: Int = 0): Map<AlignmentLine, Int> {
    val baseStart = placeable[RubyBaseStartLine]
    val baseEnd = placeable[RubyBaseEndLine]
    val rubyStart = placeable[RubyTextStartLine]
    val rubyEnd = placeable[RubyTextEndLine]
    val map = LinkedHashMap<AlignmentLine, Int>(4)
    if (baseStart != AlignmentLine.Unspecified && baseEnd != AlignmentLine.Unspecified) {
        map[RubyBaseStartLine] = baseStart + xOffset
        map[RubyBaseEndLine] = baseEnd + xOffset
    }
    if (rubyStart != AlignmentLine.Unspecified && rubyEnd != AlignmentLine.Unspecified) {
        map[RubyTextStartLine] = rubyStart + xOffset
        map[RubyTextEndLine] = rubyEnd + xOffset
    }
    return map
}

internal data class WrapItemSpec(
    val index: Int,
    val width: Int,
    val isBreakSpace: Boolean,
    val baseStart: Int = 0,
    val baseWidth: Int = width,
    val hasRuby: Boolean = false,
    val rubyStart: Int = 0,
    val rubyWidth: Int = 0,
)

internal data class PlacedRowLayout(
    val placeXs: List<Int>,
    val rowWidth: Int,
)

/**
 * Computes horizontal placement offsets (`placeXs`) for a single packed row of items so that:
 * - Adjacent base glyphs advance tightly by their actual [WrapItemSpec.baseWidth] instead of
 *   being pushed apart by wider ruby annotations.
 * - Ruby annotations wider than their base text overhang cleanly into free space above/below
 *   neighboring non-ruby characters (including across narrow non-ruby characters).
 * - Any two items that both carry visible ruby keep at least [rubyGapPx] clearance between their
 *   ruby bounds so adjacent ruby texts never collide.
 * - Leading and trailing ruby overhang are folded into `[0, rowWidth]` so nothing clips at row edges.
 */
internal fun layoutPackedRowWithRubyOverhang(
    rowItems: List<WrapItemSpec>,
    rubyGapPx: Int = 0,
): PlacedRowLayout {
    if (rowItems.isEmpty()) return PlacedRowLayout(emptyList(), 0)

    val safeRubyGap = rubyGapPx.coerceAtLeast(0)
    var baseCursor = 0
    var rubyCursor = 0
    var hasSeenRuby = false
    var minVisualLeft = 0
    var maxVisualRight = 0
    val placeXs = IntArray(rowItems.size)

    for (i in rowItems.indices) {
        val item = rowItems[i]
        var baseLeft = baseCursor

        if (item.hasRuby && item.rubyWidth > 0) {
            val rubyOffsetFromBase = item.rubyStart - item.baseStart
            if (hasSeenRuby) {
                val minBaseLeftForRuby = rubyCursor - rubyOffsetFromBase
                if (minBaseLeftForRuby > baseLeft) {
                    baseLeft = minBaseLeftForRuby
                }
            }
            val rubyLeft = baseLeft + rubyOffsetFromBase
            val rubyRight = rubyLeft + item.rubyWidth
            rubyCursor = maxOf(rubyCursor, rubyRight + safeRubyGap)
            hasSeenRuby = true

            if (rubyLeft < minVisualLeft) minVisualLeft = rubyLeft
            if (rubyRight > maxVisualRight) maxVisualRight = rubyRight
        }

        val baseRight = baseLeft + item.baseWidth
        baseCursor = baseRight
        if (baseLeft < minVisualLeft) minVisualLeft = baseLeft
        if (baseRight > maxVisualRight) maxVisualRight = baseRight

        placeXs[i] = baseLeft - item.baseStart
    }

    val shiftRight = if (minVisualLeft < 0) -minVisualLeft else 0
    if (shiftRight > 0) {
        for (i in placeXs.indices) {
            placeXs[i] += shiftRight
        }
    }
    val rowWidth = (maxVisualRight + shiftRight).coerceAtLeast(0)
    return PlacedRowLayout(
        placeXs = placeXs.toList(),
        rowWidth = rowWidth,
    )
}

/**
 * Packs measured items into visual rows while preferring to break long lines at
 * half-width (' ') or full-width ('\u3000') space boundaries before falling back to
 * character/word wrapping when a single space-free phrase exceeds [maxWidth].
 */
internal fun packIntoSpacePreferredRows(
    items: List<WrapItemSpec>,
    maxWidth: Int,
    rubyGapPx: Int = 0,
): List<List<Int>> {
    if (items.isEmpty()) return emptyList()
    if (maxWidth <= 0) return listOf(items.map { it.index })

    val hasAnyRuby = items.any { it.hasRuby && it.rubyWidth > 0 }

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
    val currentRow = mutableListOf<WrapItemSpec>()
    var currentRowWidth = 0
    val pendingSpaces = mutableListOf<WrapItemSpec>()
    var pendingSpaceWidth = 0

    fun measureCandidateWidth(extra: List<WrapItemSpec>): Int {
        if (!hasAnyRuby) return currentRowWidth + extra.sumOf { it.width }
        return layoutPackedRowWithRubyOverhang(currentRow + extra, rubyGapPx).rowWidth
    }

    fun flushRow() {
        if (currentRow.isNotEmpty()) {
            rows.add(currentRow.map { it.index })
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

        val phraseWidth = if (!hasAnyRuby) {
            chunk.items.sumOf { it.width }
        } else {
            layoutPackedRowWithRubyOverhang(chunk.items, rubyGapPx).rowWidth
        }
        val fitsWithPending = if (!hasAnyRuby) {
            currentRowWidth + pendingSpaceWidth + phraseWidth <= maxWidth
        } else {
            measureCandidateWidth(pendingSpaces + chunk.items) <= maxWidth
        }

        if (currentRow.isNotEmpty() && fitsWithPending) {
            currentRow.addAll(pendingSpaces)
            currentRow.addAll(chunk.items)
            currentRowWidth = if (!hasAnyRuby) {
                currentRowWidth + pendingSpaceWidth + phraseWidth
            } else {
                layoutPackedRowWithRubyOverhang(currentRow, rubyGapPx).rowWidth
            }
            pendingSpaces.clear()
            pendingSpaceWidth = 0
        } else {
            // Break cleanly at the space boundary before this phrase
            if (currentRow.isNotEmpty()) {
                flushRow()
            }
            if (phraseWidth <= maxWidth) {
                currentRow.addAll(chunk.items)
                currentRowWidth = phraseWidth
            } else {
                // Single space-free phrase is wider than the screen: wrap item-by-item
                for (item in chunk.items) {
                    val fitsItem = if (!hasAnyRuby) {
                        currentRowWidth + item.width <= maxWidth
                    } else {
                        measureCandidateWidth(listOf(item)) <= maxWidth
                    }
                    if (currentRow.isNotEmpty() && !fitsItem) {
                        flushRow()
                    }
                    currentRow.add(item)
                    currentRowWidth = if (!hasAnyRuby) {
                        currentRowWidth + item.width
                    } else {
                        layoutPackedRowWithRubyOverhang(currentRow, rubyGapPx).rowWidth
                    }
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
    rubyHorizontalGap: Dp = 1.dp,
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
            val p = placeables[idx]
            val isSpace = (measurable.parentData as? WrapTokenParentData)?.isBreakSpace == true
            val rawBaseStart = p[RubyBaseStartLine]
            val rawBaseEnd = p[RubyBaseEndLine]
            val hasBaseBounds = rawBaseStart != AlignmentLine.Unspecified &&
                rawBaseEnd != AlignmentLine.Unspecified &&
                rawBaseEnd >= rawBaseStart
            val baseStart = if (hasBaseBounds) rawBaseStart else 0
            val baseWidth = if (hasBaseBounds) rawBaseEnd - rawBaseStart else p.width
            val rawRubyStart = p[RubyTextStartLine]
            val rawRubyEnd = p[RubyTextEndLine]
            val hasRuby = !isSpace &&
                rawRubyStart != AlignmentLine.Unspecified &&
                rawRubyEnd != AlignmentLine.Unspecified &&
                rawRubyEnd > rawRubyStart
            WrapItemSpec(
                index = idx,
                width = p.width,
                isBreakSpace = isSpace,
                baseStart = baseStart,
                baseWidth = baseWidth,
                hasRuby = hasRuby,
                rubyStart = if (hasRuby) rawRubyStart else 0,
                rubyWidth = if (hasRuby) rawRubyEnd - rawRubyStart else 0,
            )
        }

        val rubyGapPx = rubyHorizontalGap.roundToPx().coerceAtLeast(0)
        val rows = packIntoSpacePreferredRows(specs, maxWidth, rubyGapPx = rubyGapPx)
        val spacingPx = rowSpacing.roundToPx()
        val rowLayouts = rows.map { row ->
            layoutPackedRowWithRubyOverhang(row.map { specs[it] }, rubyGapPx = rubyGapPx)
        }
        val rowWidths = rowLayouts.map { it.rowWidth }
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
                val rowLayout = rowLayouts[rIdx]
                val rowWidth = rowLayout.rowWidth
                val rowHeight = rowHeights[rIdx]
                val xOffset = when (horizontalAlignment) {
                    Alignment.CenterHorizontally -> ((layoutWidth - rowWidth) / 2).coerceAtLeast(0)
                    Alignment.End -> (layoutWidth - rowWidth).coerceAtLeast(0)
                    else -> 0
                }
                row.forEachIndexed { iIdx, itemIdx ->
                    val p = placeables[itemIdx]
                    val itemY = if (alignTop) y else y + (rowHeight - p.height)
                    p.placeRelative(x = xOffset + rowLayout.placeXs[iIdx], y = itemY)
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
    fontScale: Float = 1f,
): Float {
    if (availableWidthDp <= 0f || line.segments.isEmpty()) {
        return requestedSp.coerceAtLeast(minSp)
    }

    val safeFontScale = fontScale.coerceIn(0.8f, 2.0f)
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
            val atomEm = maxOf(baseEm, rubyEm * 0.85f) + 0.04f
            tokens.add(EmToken(atomEm, isSpace = false))
            val widestEm = maxOf(baseEm, rubyEm)
            if (widestEm > maxAtomEm) maxAtomEm = widestEm
        } else {
            val units = splitIntoFloatUnits(seg.text)
            for (u in units) {
                if (u.isWhitespace || isBreakSpaceText(u.text)) {
                    tokens.add(EmToken(textVisualWidthEm(u.text).coerceAtLeast(0.30f), isSpace = true))
                } else {
                    val atomEm = textVisualWidthEm(u.text) + 0.01f
                    tokens.add(EmToken(atomEm, isSpace = false))
                    if (atomEm > maxAtomEm) maxAtomEm = atomEm
                }
            }
        }
    }

    if (tokens.isEmpty()) return requestedSp.coerceAtLeast(minSp)

    fun estimateRowCount(sp: Float): Int {
        val scaledSp = sp * safeFontScale
        var rows = 1
        var rowWidth = 0f
        var pendingSpace = 0f
        var i = 0
        while (i < tokens.size) {
            if (tokens[i].isSpace) {
                var spW = 0f
                while (i < tokens.size && tokens[i].isSpace) {
                    spW += tokens[i].widthEm * scaledSp
                    i++
                }
                if (rowWidth > 0f) pendingSpace += spW
                continue
            }
            var phraseWidth = 0f
            val start = i
            while (i < tokens.size && !tokens[i].isSpace) {
                phraseWidth += tokens[i].widthEm * scaledSp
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
                        val tokW = tokens[j].widthEm * scaledSp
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
        val scaledSp = sp * safeFontScale
        if (maxAtomEm * scaledSp > effectiveWidth) return false
        val rows = estimateRowCount(sp)
        if (rows > maxPreferredRows) return false
        if (availableHeightDp != null && availableHeightDp > 0f) {
            val totalHeight = rows * scaledSp * lineHeightEm +
                scaledSp * secondaryMultiplier +
                (if (hasExtraSecondaryLine) 18f else 0f)
            if (totalHeight > availableHeightDp * 0.90f) return false
        }
        return true
    }

    val minFloorSp = (10f / safeFontScale).coerceIn(8f, 10f)
    val hardMaxByAtom = if (maxAtomEm > 0f) effectiveWidth / (maxAtomEm * safeFontScale) else requestedSp
    val upper = minOf(requestedSp, hardMaxByAtom).coerceAtLeast(minFloorSp)
    if (fitsAt(upper)) return upper

    val lower = minOf(minSp, upper).coerceAtLeast(minFloorSp)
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
    maxLineHeightDp: Float? = null,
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
    val isStandaloneBg = line.isBackground && line.backgroundSegments.isEmpty()
    val mainTransSpBase = styleConfig.translationFontSizeSp.coerceIn(
        LyricVisualStyle.MIN_MINI_FONT_SIZE_SP,
        LyricVisualStyle.MAX_FONT_SIZE_SP,
    )
    val standaloneHarmony = if (isStandaloneBg) {
        LyricVisualStyle.resolveHarmonyTypography(
            followMainStyle = styleConfig.harmonyFollowMainStyle,
            followMainScale = styleConfig.harmonyScale,
            mainFontSizeSp = styleConfig.fontSizeSp,
            mainRubySizeRatio = styleConfig.rubySizeRatio,
            mainTranslationFontSizeSp = mainTransSpBase,
            mainRubySpacingDp = styleConfig.rubySpacingDp,
            mainFontWeight = activeWeightValue,
            customFontSizeSp = styleConfig.harmonyFontSizeSp,
            customRubySizeRatio = styleConfig.harmonyRubySizeRatio,
            customTranslationFontSizeSp = styleConfig.harmonyTranslationFontSizeSp,
            customRubySpacingDp = styleConfig.harmonyRubySpacingDp,
            customFontWeight = styleConfig.harmonyFontWeight,
            maxFontSizeSp = LyricVisualStyle.MAX_FONT_SIZE_SP,
            minCustomFontSizeSp = LyricVisualStyle.MIN_HARMONY_FONT_SIZE_SP,
            minTranslationFontSizeSp = LyricVisualStyle.MIN_HARMONY_TRANSLATION_FONT_SIZE_SP,
        )
    } else {
        null
    }
    val effectiveLineBaseWeight = standaloneHarmony?.fontWeight ?: activeWeightValue
    val fontWeight = FontWeight(
        if (isActive) effectiveLineBaseWeight else (effectiveLineBaseWeight - 100).coerceIn(100, 900),
    )
    val density = LocalDensity.current
    val maxLiftPx = remember(density) { with(density) { 3.0.dp.toPx() } }
    val effectiveRubyPosition = styleConfig.rubyPosition
    val hasSecondaryLine = line.backgroundSegments.isNotEmpty() ||
        (styleConfig.showTranslation && (line.distinctTranslation != null || line.distinctBackgroundTranslation != null)) ||
        (styleConfig.showRomanization && !line.romanization.isNullOrBlank())

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val availableWidthDp = if (constraints.hasBoundedWidth) maxWidth.value else 0f
        val requestedLineSp = standaloneHarmony?.fontSizeSp ?: styleConfig.fontSizeSp
        val requestedLineRubyRatio = if (standaloneHarmony != null) {
            if (styleConfig.harmonyFollowMainStyle) styleConfig.rubySizeRatio else styleConfig.harmonyRubySizeRatio
        } else {
            styleConfig.rubySizeRatio
        }
        val effectiveFontSizeSp = remember(
            line,
            requestedLineSp,
            styleConfig.showRuby,
            requestedLineRubyRatio,
            availableWidthDp,
            maxLineHeightDp,
            hasSecondaryLine,
            isStandaloneBg,
        ) {
            if (availableWidthDp > 0f) {
                computeAdaptiveLyricFontSizeSp(
                    line = line,
                    requestedSp = requestedLineSp,
                    minSp = if (isStandaloneBg) LyricVisualStyle.MIN_HARMONY_FONT_SIZE_SP else 12f,
                    availableWidthDp = availableWidthDp,
                    availableHeightDp = maxLineHeightDp,
                    showRuby = styleConfig.showRuby,
                    rubySizeRatio = requestedLineRubyRatio,
                    hasExtraSecondaryLine = hasSecondaryLine,
                    maxPreferredRows = if (maxLineHeightDp != null) 3 else 4,
                )
            } else {
                requestedLineSp
            }
        }
        val baseFontSp = effectiveFontSizeSp.sp
        val rubyFloorSp = 6f
        val rubyFontSp = (effectiveFontSizeSp * requestedLineRubyRatio)
            .coerceIn(rubyFloorSp, effectiveFontSizeSp.coerceAtLeast(rubyFloorSp))
            .sp
        val rubySpacing = if (standaloneHarmony != null) {
            LyricVisualStyle.computeScaledRubySpacingDp(
                rubySpacingDp = if (styleConfig.harmonyFollowMainStyle) {
                    styleConfig.rubySpacingDp
                } else {
                    styleConfig.harmonyRubySpacingDp
                },
                effectiveFontSizeSp = effectiveFontSizeSp,
            ).dp
        } else {
            LyricVisualStyle.computeScaledRubySpacingDp(
                rubySpacingDp = styleConfig.rubySpacingDp,
                effectiveFontSizeSp = effectiveFontSizeSp,
            ).dp
        }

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
        val mainTransSp = standaloneHarmony?.translationFontSizeSp ?: mainTransSpBase

        // When harmony vocals exist, keep the lead translation grouped directly beneath the lead vocal.
        if (hasSeparateBgSection && styleConfig.showTranslation && displayTranslation != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = displayTranslation,
                fontFamily = LocalLyricFontFamily.current,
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
            val resolvedHarmony = LyricVisualStyle.resolveHarmonyTypography(
                followMainStyle = styleConfig.harmonyFollowMainStyle,
                followMainScale = styleConfig.harmonyScale,
                mainFontSizeSp = effectiveFontSizeSp,
                mainRubySizeRatio = styleConfig.rubySizeRatio,
                mainTranslationFontSizeSp = mainTransSp,
                mainRubySpacingDp = styleConfig.rubySpacingDp,
                mainFontWeight = activeWeightValue,
                customFontSizeSp = styleConfig.harmonyFontSizeSp,
                customRubySizeRatio = styleConfig.harmonyRubySizeRatio,
                customTranslationFontSizeSp = styleConfig.harmonyTranslationFontSizeSp,
                customRubySpacingDp = styleConfig.harmonyRubySpacingDp,
                customFontWeight = styleConfig.harmonyFontWeight,
                maxFontSizeSp = LyricVisualStyle.MAX_FONT_SIZE_SP,
                minCustomFontSizeSp = LyricVisualStyle.MIN_HARMONY_FONT_SIZE_SP,
                minTranslationFontSizeSp = LyricVisualStyle.MIN_HARMONY_TRANSLATION_FONT_SIZE_SP,
            )
            val rawBgFontSp = resolvedHarmony.fontSizeSp
            val bgRubyRatioForFit = if (styleConfig.harmonyFollowMainStyle) {
                styleConfig.rubySizeRatio
            } else {
                styleConfig.harmonyRubySizeRatio
            }
            val bgFontSizeValue = remember(
                line.backgroundSegments,
                rawBgFontSp,
                availableWidthDp,
                maxLineHeightDp,
                styleConfig.showRuby,
                bgRubyRatioForFit,
                styleConfig.harmonyFollowMainStyle,
            ) {
                if (availableWidthDp > 0f && !styleConfig.harmonyFollowMainStyle) {
                    val syntheticBgLine = line.copy(
                        segments = line.backgroundSegments,
                        backgroundSegments = emptyList(),
                    )
                    computeAdaptiveLyricFontSizeSp(
                        line = syntheticBgLine,
                        requestedSp = rawBgFontSp,
                        minSp = LyricVisualStyle.MIN_HARMONY_FONT_SIZE_SP,
                        availableWidthDp = availableWidthDp,
                        availableHeightDp = maxLineHeightDp?.let { (it * 0.45f).coerceAtLeast(36f) },
                        showRuby = styleConfig.showRuby,
                        rubySizeRatio = bgRubyRatioForFit,
                        hasExtraSecondaryLine = false,
                        maxPreferredRows = if (maxLineHeightDp != null) 2 else 4,
                    )
                } else {
                    rawBgFontSp
                }
            }
            val bgFontSp = bgFontSizeValue.sp
            val bgRubyFontSp = if (bgFontSizeValue != rawBgFontSp) {
                (bgFontSizeValue * bgRubyRatioForFit.coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO))
                    .coerceIn(6f, bgFontSizeValue.coerceAtLeast(6f))
                    .sp
            } else {
                resolvedHarmony.rubyFontSizeSp.sp
            }
            val bgRubySpacing = resolvedHarmony.rubySpacingDp.dp
            val bgFontWeight = FontWeight(
                if (isActive || isPast) {
                    resolvedHarmony.fontWeight
                } else {
                    (resolvedHarmony.fontWeight - 100).coerceIn(100, 900)
                },
            )
            val bgHasRuby = remember(line.backgroundSegments, styleConfig.showRuby) {
                styleConfig.showRuby && line.backgroundSegments.any { it.hasRuby }
            }
            val bgStartMs = remember(line.backgroundSegments) {
                line.backgroundSegments.filter { !it.isWhitespace }.minOfOrNull { it.startMs }
                    ?: line.backgroundSegments.minOfOrNull { it.startMs }
                    ?: line.startMs
            }
            val bgHasDistinctTiming = remember(line.backgroundSegments, line.startMs, line.endMs) {
                line.backgroundSegments.isNotEmpty() &&
                    (line.backgroundSegments.size > 1 || bgStartMs > line.startMs) &&
                    line.backgroundSegments.any { it.startMs != line.startMs || it.endMs != line.endMs }
            }
            val bgHasWordTiming = remember(line.backgroundSegments, line.startMs, line.endMs) {
                line.backgroundSegments.size > 1 && line.backgroundSegments.any { it.startMs != line.startMs || it.endMs != line.endMs }
            }
            val isDelayedHarmony = bgHasDistinctTiming && bgStartMs > line.startMs
            // Preserve the last active playback position & wake progress while AnimatedVisibility
            // collapses on exit so the harmony never snaps back to dim gray before fading out.
            var lastActivePosMs by remember(line.index, line.startMs) { mutableLongStateOf(positionMs) }
            if (isActive) {
                lastActivePosMs = positionMs
            }
            val effectiveBgPosMs = if (isActive) positionMs else lastActivePosMs
            val isHarmonyStarted = !bgHasDistinctTiming || isPast || (isActive && positionMs >= bgStartMs)
            val rawWakeProgress = computeHarmonyWakeProgress(
                positionMs = effectiveBgPosMs,
                lineStartMs = line.startMs,
                bgStartMs = bgStartMs,
                hasDistinctTiming = bgHasDistinctTiming,
                isActive = isActive,
                isPast = isPast,
            )
            var lastActiveWake by remember(line.index, line.startMs) { mutableFloatStateOf(rawWakeProgress) }
            if (isActive) {
                lastActiveWake = rawWakeProgress
            }
            val displayWakeProgress = if (isActive) rawWakeProgress else lastActiveWake
            val harmonyEnterEasing = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
            val harmonyExitEasing = remember { CubicBezierEasing(0.4f, 0f, 0.2f, 1f) }
            val isBgSweepActive = isActive && isHarmonyStarted && styleConfig.karaokeSweepEnabled && (bgHasWordTiming || useWordSweep)
            val isBgExitingSweep = !isActive && isPast && styleConfig.karaokeSweepEnabled && (bgHasWordTiming || (line.hasWordTiming || forceWordSweep))
            val useBgWordSweep = isBgSweepActive || isBgExitingSweep
            val targetBgSungMix = if (isHarmonyStarted) 1f else 0f
            val animatedBgSungMix by animateFloatAsState(
                targetValue = targetBgSungMix,
                animationSpec = tween(durationMillis = 360, easing = harmonyEnterEasing),
                label = "harmony_sung_mix",
            )
            // Keep row opacity steady at 0.86f once singing starts (already reached before bgStartMs
            // for delayed harmonies) so the first character never blends with a loading fade.
            val bgVocalAlpha = 0.62f + 0.24f * displayWakeProgress
            val bgTransAlpha = if (isDarkForTrans) {
                0.42f + 0.30f * displayWakeProgress
            } else {
                0.48f + 0.28f * displayWakeProgress
            }
            val harmonyEnterTransition = if (isDelayedHarmony) {
                fadeIn(animationSpec = tween(durationMillis = 320, easing = harmonyEnterEasing)) +
                    expandVertically(
                        animationSpec = tween(durationMillis = 380, easing = harmonyEnterEasing),
                        expandFrom = Alignment.Top,
                    )
            } else {
                // Immediate harmony lets DynamicLyricsView's line alpha fade handle the gentle entrance
                // so a second row-level fadeIn never dims the first sweeping character.
                expandVertically(
                    animationSpec = tween(durationMillis = 320, easing = harmonyEnterEasing),
                    expandFrom = Alignment.Top,
                )
            }
            AnimatedVisibility(
                visible = isActive,
                enter = harmonyEnterTransition,
                exit = fadeOut(animationSpec = tween(durationMillis = 320, easing = harmonyExitEasing)) +
                    shrinkVertically(
                        animationSpec = tween(durationMillis = 360, easing = harmonyExitEasing),
                        shrinkTowards = Alignment.Top,
                    ),
            ) {
                val harmonyTopPad = (bgFontSizeValue * 0.14f + 4f).coerceIn(6f, 18f).dp
                val harmonyBottomPad = (bgFontSizeValue * 0.08f + 2f).coerceIn(4f, 12f).dp
                val harmonySidePad = (bgFontSizeValue * 0.08f + 2f).coerceIn(4f, 12f).dp
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            top = harmonyTopPad,
                            bottom = harmonyBottomPad,
                            start = harmonySidePad,
                            end = harmonySidePad,
                        ),
                    horizontalAlignment = columnAlign,
                ) {
                    SpacePreferredWrapLayout(
                        horizontalAlignment = columnAlign,
                        rowSpacing = 2.dp,
                        alignTop = bgHasRuby && effectiveRubyPosition == RubyPosition.UNDER,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                clip = false
                                alpha = bgVocalAlpha
                            },
                    ) {
                        val effectiveBgAtomActive = (isActive && isHarmonyStarted) || (!isActive && isPast && lastActiveWake > 0.5f)
                        line.backgroundSegments.forEach { bgSeg ->
                            val segProgress = if (useBgWordSweep) {
                                val segDur = bgSeg.durationMs.toFloat()
                                ((effectiveBgPosMs - bgSeg.startMs).toFloat() / segDur).coerceIn(0f, 1f)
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
                                        isActiveLine = effectiveBgAtomActive,
                                        isPastLine = isPast,
                                        showRubySlot = bgHasRuby,
                                        showRubyText = true,
                                        karaokeSweep = useBgWordSweep,
                                        baseFontSize = bgFontSp,
                                        rubyFontSize = bgRubyFontSp,
                                        fontWeight = bgFontWeight,
                                        glowIntensity = styleConfig.glowIntensity * 0.7f,
                                        sweepBlurDp = styleConfig.sweepBlurDp,
                                        sweepFeatherDp = styleConfig.sweepFeatherDp,
                                        maxLiftPx = maxLiftPx * 0.65f,
                                        palette = palette,
                                        enhancedSweepContrast = styleConfig.enhancedSweepContrast,
                                        unplayedWakeProgress = displayWakeProgress,
                                        sungColorMix = animatedBgSungMix,
                                        keepRubyWeightSteady = isActive || isPast,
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
                                                isActiveLine = effectiveBgAtomActive,
                                                isPastLine = isPast,
                                                showRubySlot = bgHasRuby,
                                                showRubyText = false,
                                                karaokeSweep = useBgWordSweep,
                                                baseFontSize = bgFontSp,
                                                rubyFontSize = bgRubyFontSp,
                                                fontWeight = bgFontWeight,
                                                glowIntensity = styleConfig.glowIntensity * 0.7f,
                                                sweepBlurDp = styleConfig.sweepBlurDp,
                                                sweepFeatherDp = styleConfig.sweepFeatherDp,
                                                maxLiftPx = maxLiftPx * 0.65f,
                                                palette = palette,
                                                enhancedSweepContrast = styleConfig.enhancedSweepContrast,
                                                unplayedWakeProgress = displayWakeProgress,
                                                sungColorMix = animatedBgSungMix,
                                                keepRubyWeightSteady = isActive || isPast,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Harmony translation grouped directly under the harmony vocal line
                    if (styleConfig.showTranslation && displayBgTranslation != null) {
                        val bgTransSp = resolvedHarmony.translationFontSizeSp
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = displayBgTranslation,
                            fontFamily = LocalLyricFontFamily.current,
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
            val romaFontSp = (effectiveFontSizeSp * 0.50f).coerceIn(11f, 20f).sp
            val useRomaSweep = isActive &&
                styleConfig.karaokeSweepEnabled &&
                line.romanizationSegments.isNotEmpty() &&
                (line.hasTimedRomanization || line.isWordTimed)
            if (useRomaSweep) {
                SpacePreferredWrapLayout(
                    horizontalAlignment = columnAlign,
                    rowSpacing = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = 0.88f },
                ) {
                    line.romanizationSegments.forEach { romaSeg ->
                        if (romaSeg.isWhitespace || isBreakSpaceText(romaSeg.text)) {
                            Text(
                                text = romaSeg.text,
                                fontSize = romaFontSp,
                                color = Color.Transparent,
                                modifier = Modifier.breakSpace(true),
                            )
                        } else {
                            val segDur = romaSeg.durationMs.toFloat()
                            val segProgress = ((positionMs - romaSeg.startMs).toFloat() / segDur).coerceIn(0f, 1f)
                            RubyAtom(
                                text = romaSeg.text,
                                ruby = null,
                                rubyPosition = effectiveRubyPosition,
                                rubySpacing = 0.dp,
                                progress = segProgress,
                                unitDurationMs = romaSeg.durationMs,
                                isActiveLine = true,
                                isPastLine = false,
                                showRubySlot = false,
                                showRubyText = false,
                                karaokeSweep = true,
                                baseFontSize = romaFontSp,
                                rubyFontSize = romaFontSp,
                                fontWeight = FontWeight.Normal,
                                glowIntensity = styleConfig.glowIntensity * 0.55f,
                                sweepBlurDp = styleConfig.sweepBlurDp,
                                sweepFeatherDp = styleConfig.sweepFeatherDp,
                                maxLiftPx = 0f,
                                palette = palette,
                                enhancedSweepContrast = styleConfig.enhancedSweepContrast,
                                unplayedWakeProgress = 1f,
                                sungColorMix = 1f,
                                keepRubyWeightSteady = true,
                                allowHeldScale = false,
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = line.romanization,
                    fontFamily = LocalLyricFontFamily.current,
                    textAlign = textAlign,
                    color = palette.rubyColor.copy(alpha = if (isActive) 0.78f else 0.36f),
                    fontSize = romaFontSp,
                    fontWeight = FontWeight.Normal,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Translation line for lines without harmony vocals (omitted when identical to original text)
        if (!hasSeparateBgSection && styleConfig.showTranslation && displayTranslation != null) {
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = displayTranslation,
                fontFamily = LocalLyricFontFamily.current,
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

internal const val HARMONY_WAKE_WINDOW_MS = 450L

/**
 * Computes a smooth eased wake progress (0f = calm/dim waiting, 1f = fully awake/bright)
 * over the window leading into [bgStartMs], so harmony vocals brighten smoothly before
 * the singer enters with zero snap at [bgStartMs] and zero fade-in tinting the first word.
 */
internal fun computeHarmonyWakeProgress(
    positionMs: Long,
    lineStartMs: Long,
    bgStartMs: Long,
    hasDistinctTiming: Boolean,
    isActive: Boolean,
    isPast: Boolean,
    wakeWindowMs: Long = HARMONY_WAKE_WINDOW_MS,
): Float {
    if (isPast) return 1f
    if (!isActive) return 0f
    if (!hasDistinctTiming || bgStartMs <= lineStartMs) return 1f
    if (positionMs >= bgStartMs) return 1f
    val effectiveWindow = minOf(wakeWindowMs.coerceAtLeast(1L), (bgStartMs - lineStartMs).coerceAtLeast(1L))
    val wakeStartMs = bgStartMs - effectiveWindow
    if (positionMs <= wakeStartMs) return 0f
    val linear = ((positionMs - wakeStartMs).toFloat() / effectiveWindow.toFloat()).coerceIn(0f, 1f)
    return linear * linear * (3f - 2f * linear)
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
 * Smoothly fades a sweeping character's colored glow halo in over the opening 16% of progress
 * so the shadow never snaps on at full opacity at `progress = 0.001f`.
 */
internal fun computeSweepGlowEnvelope(progress: Float): Float {
    val t = (progress.coerceIn(0f, 1f) / 0.16f).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Smooth bell envelope (0 at edges, 1 at midpoint) for the transient sweep-blur halo boost
 * so sweep blur never hard-switches color or radius at `progress = 0` or `1`.
 */
internal fun computeSweepBlurEnvelope(progress: Float): Float {
    val clamped = progress.coerceIn(0f, 1f)
    if (clamped <= 0f || clamped >= 1f) return 0f
    return kotlin.math.sin(clamped * Math.PI).toFloat().coerceIn(0f, 1f)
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
    color: Color,
    baseFontSize: TextUnit,
    fontWeight: FontWeight,
    shadow: Shadow?,
    modifier: Modifier = Modifier,
) {
    val appFontFamily = LocalLyricFontFamily.current
    val baseLineHeight = (baseFontSize.value * 1.20f).sp
    Text(
        text = text,
        style = TextStyle(
            fontFamily = appFontFamily,
            color = color,
            fontSize = baseFontSize,
            lineHeight = baseLineHeight,
            fontWeight = fontWeight,
            shadow = shadow,
            platformStyle = PlatformTextStyle(includeFontPadding = true),
            lineHeightStyle = LineHeightStyle(
                alignment = LineHeightStyle.Alignment.Center,
                trim = LineHeightStyle.Trim.None,
            ),
        ),
        textAlign = TextAlign.Center,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Visible,
        modifier = modifier.padding(vertical = 1.dp),
    )
}

@Composable
private fun RubyAnnotationText(
    text: String,
    visible: Boolean,
    color: Color,
    rubyFontSize: TextUnit,
    fontWeight: FontWeight,
    shadow: Shadow?,
) {
    val appFontFamily = LocalLyricFontFamily.current
    val rubyLineHeight = (rubyFontSize.value * 1.42f).sp
    val cjkSafePlatformStyle = remember { PlatformTextStyle(includeFontPadding = true) }
    val unclippedLineHeightStyle = remember {
        LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None,
        )
    }
    if (!visible) {
        Text(
            text = "",
            style = TextStyle(
                fontFamily = appFontFamily,
                color = Color.Transparent,
                fontSize = rubyFontSize,
                lineHeight = rubyLineHeight,
                platformStyle = cjkSafePlatformStyle,
                lineHeightStyle = unclippedLineHeightStyle,
            ),
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(vertical = 2.dp),
        )
        return
    }

    val keepRubySingleLine = text.length <= 10
    Text(
        text = text,
        style = TextStyle(
            fontFamily = appFontFamily,
            color = color,
            fontSize = rubyFontSize,
            lineHeight = rubyLineHeight,
            fontWeight = fontWeight,
            shadow = shadow,
            platformStyle = cjkSafePlatformStyle,
            lineHeightStyle = unclippedLineHeightStyle,
        ),
        textAlign = TextAlign.Center,
        maxLines = if (keepRubySingleLine) 1 else 2,
        softWrap = !keepRubySingleLine,
        overflow = TextOverflow.Visible,
        modifier = Modifier.padding(vertical = 2.dp),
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
    unplayedWakeProgress: Float = if (isActiveLine) 1f else 0f,
    sungColorMix: Float = 1f,
    keepRubyWeightSteady: Boolean = false,
    allowHeldScale: Boolean = true,
) {
    val density = LocalDensity.current
    val isDark = LocalIsDarkTheme.current
    val liftPx = calculateUnitLiftPx(isActiveLine, karaokeSweep, progress, maxLiftPx)
    val rawWordScale = if (allowHeldScale) {
        calculateHeldWordScale(isActiveLine, karaokeSweep, progress, unitDurationMs)
    } else {
        1f
    }
    val hasRuby = showRubyText && !ruby.isNullOrBlank()
    val rubyText = ruby.orEmpty()
    // Temper horizontal/vertical swell on multi-character words (or wide ruby annotations)
    // so wide held phrases stay inside display bounds.
    val effectiveCharCount = maxOf(
        text.length.toFloat(),
        if (hasRuby) rubyText.length * 0.5f else 0f,
    )
    val wordScale = if (rawWordScale > 1f && effectiveCharCount > 1f) {
        val factor = (1f / kotlin.math.sqrt(effectiveCharCount)).coerceIn(0.35f, 1f)
        1f + (rawWordScale - 1f) * factor
    } else {
        rawWordScale
    }

    val undimmedActiveText = LyricStylePresets.resolveUnplayedBaseTextColor(isDark = isDark)
    val sweepAccent = if (enhancedSweepContrast) palette.sweepAccentColor else palette.activeStart
    val inactiveBaseColor = LyricStylePresets.resolveInactiveBaseTextColor(palette = palette, isDark = isDark)
    val staticInactiveColor = if (isPastLine) inactiveBaseColor.copy(alpha = 0.72f) else inactiveBaseColor
    val undimmedRuby = LyricStylePresets.resolveUnplayedRubyColor(isDark = isDark)
    val staticInactiveRubyColor = if (isDark && !isPastLine) {
        inactiveBaseColor.copy(alpha = 0.48f)
    } else {
        staticInactiveColor
    }

    val clampedBlurDp = if (sweepBlurDp.isFinite()) {
        sweepBlurDp.coerceIn(LyricVisualStyle.MIN_SWEEP_BLUR_DP, LyricVisualStyle.MAX_SWEEP_BLUR_DP)
    } else {
        0f
    }
    val clampedFeatherDp = sweepFeatherDp.coerceIn(LyricVisualStyle.MIN_SWEEP_FEATHER_DP, LyricVisualStyle.MAX_SWEEP_FEATHER_DP)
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

    val clampedProgress = progress.coerceIn(0f, 1f)
    val heldGlowBoost = if (allowHeldScale) {
        calculateHeldWordGlowBoost(isActiveLine, karaokeSweep, clampedProgress, unitDurationMs)
    } else {
        0f
    }
    val hasSweepBlur = isActiveLine && karaokeSweep && clampedBlurDp > 0.05f && clampedProgress > 0f && clampedProgress < 1f
    val clampedWake = unplayedWakeProgress.coerceIn(0f, 1f)
    val clampedSungMix = sungColorMix.coerceIn(0f, 1f)
    val awakeBaseColor = lerp(staticInactiveColor, undimmedActiveText, clampedWake)
    val awakeRubyColor = lerp(staticInactiveRubyColor, undimmedRuby, clampedWake)
    val effGlowBase = if (glowIntensity.isFinite()) {
        glowIntensity.coerceIn(LyricVisualStyle.MIN_GLOW_INTENSITY, LyricVisualStyle.MAX_GLOW_INTENSITY)
    } else {
        0f
    }
    val glowEntryEnv = if (karaokeSweep) computeSweepGlowEnvelope(clampedProgress) else 1f
    val sweepBlurEnv = if (hasSweepBlur) computeSweepBlurEnvelope(clampedProgress) else 0f
    val baseShadow = if (isActiveLine && (clampedProgress > 0f || !karaokeSweep) && (effGlowBase > 0.2f || heldGlowBoost > 0f || sweepBlurEnv > 0.02f)) {
        val effGlow = effGlowBase.coerceAtLeast(if (heldGlowBoost > 0f) 0.7f else 0f)
        val glowRadius = if (effGlowBase > 0.2f || heldGlowBoost > 0f) 16f * effGlow + 24f * heldGlowBoost else 0f
        val baseGlowAlpha = ((0.45f * effGlow + 0.42f * heldGlowBoost) * glowEntryEnv).coerceIn(0f, 0.98f)
        val peakSweepBlurAlpha = (0.58f + 0.34f * (clampedBlurDp / LyricVisualStyle.MAX_SWEEP_BLUR_DP)).coerceIn(0f, 0.95f)
        val sweepBlurRadius = blurPx * 2.4f * sweepBlurEnv
        val finalRadius = maxOf(glowRadius, sweepBlurRadius)
        val colorBlend = if (sweepBlurEnv > 0f && blurPx * 2.4f >= glowRadius) sweepBlurEnv else 0f
        val finalColor = lerp(
            palette.glowColor.copy(alpha = baseGlowAlpha),
            sweepAccent.copy(alpha = peakSweepBlurAlpha * sweepBlurEnv),
            colorBlend,
        )
        if (finalRadius > 0.1f && finalColor.alpha > 0.005f) {
            Shadow(
                color = finalColor,
                offset = Offset.Zero,
                blurRadius = finalRadius,
            )
        } else {
            null
        }
    } else {
        null
    }
    val unsungBaseShadow = if (isActiveLine && effGlowBase > 0.2f) {
        Shadow(
            color = awakeBaseColor.copy(alpha = (0.36f * effGlowBase).coerceIn(0f, 0.85f)),
            offset = Offset.Zero,
            blurRadius = 16f * effGlowBase,
        )
    } else {
        null
    }
    val effRubyGlow = effGlowBase
    val rubyShadow = if (isActiveLine && (clampedProgress > 0f || !karaokeSweep) && (effRubyGlow > 0.25f || sweepBlurEnv > 0.02f)) {
        val glowRadius = if (effRubyGlow > 0.25f) 10f * effRubyGlow else 0f
        val baseRubyAlpha = (0.35f * effRubyGlow * glowEntryEnv).coerceIn(0f, 0.95f)
        val peakSweepRubyAlpha = (0.50f + 0.35f * (clampedBlurDp / LyricVisualStyle.MAX_SWEEP_BLUR_DP)).coerceIn(0f, 0.92f)
        val sweepBlurRadius = blurPx * 1.6f * sweepBlurEnv
        val finalRadius = maxOf(glowRadius, sweepBlurRadius)
        val colorBlend = if (sweepBlurEnv > 0f && blurPx * 1.6f >= glowRadius) sweepBlurEnv else 0f
        val finalColor = lerp(
            palette.glowColor.copy(alpha = baseRubyAlpha),
            sweepAccent.copy(alpha = peakSweepRubyAlpha * sweepBlurEnv),
            colorBlend,
        )
        if (finalRadius > 0.1f && finalColor.alpha > 0.005f) {
            Shadow(
                color = finalColor,
                offset = Offset.Zero,
                blurRadius = finalRadius,
            )
        } else {
            null
        }
    } else {
        null
    }
    val unsungRubyShadow = if (isActiveLine && effRubyGlow > 0.25f) {
        Shadow(
            color = awakeRubyColor.copy(alpha = (0.28f * effRubyGlow).coerceIn(0f, 0.80f)),
            offset = Offset.Zero,
            blurRadius = 10f * effRubyGlow,
        )
    } else {
        null
    }

    // Use identical FontWeight across unsung and sung layers so both align pixel-for-pixel.
    val rubyWeight = if (isActiveLine || keepRubyWeightSteady) FontWeight.SemiBold else FontWeight.Normal

    @Composable
    fun AtomColumn(
        isSungLayer: Boolean,
        atomModifier: Modifier = Modifier,
    ) {
        val baseColor = when {
            isSungLayer && !karaokeSweep -> lerp(awakeBaseColor, sweepAccent, clampedSungMix)
            isSungLayer -> sweepAccent
            isActiveLine -> awakeBaseColor
            else -> awakeBaseColor
        }
        val rubyColor = when {
            isSungLayer && !karaokeSweep -> lerp(awakeRubyColor, sweepAccent, clampedSungMix)
            isSungLayer -> sweepAccent
            isActiveLine -> awakeRubyColor
            else -> awakeRubyColor
        }
        val activeBaseShadow = if (isSungLayer) baseShadow else unsungBaseShadow
        val activeRubyShadow = if (isSungLayer) rubyShadow else unsungRubyShadow

        val rubyComposable: @Composable () -> Unit = {
            if (showRubySlot) {
                RubyAnnotationText(
                    text = rubyText,
                    visible = hasRuby,
                    color = rubyColor,
                    rubyFontSize = rubyFontSize,
                    fontWeight = rubyWeight,
                    shadow = activeRubyShadow,
                )
            }
        }
        val baseComposable: @Composable () -> Unit = {
            BaseTextToken(
                text = text,
                color = baseColor,
                baseFontSize = baseFontSize,
                fontWeight = fontWeight,
                shadow = activeBaseShadow,
            )
        }
        Layout(
            content = {
                baseComposable()
                if (showRubySlot) {
                    rubyComposable()
                }
            },
            modifier = atomModifier,
        ) { measurables, constraints ->
            val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
            val baseP = measurables[0].measure(childConstraints)
            val rubyP = if (measurables.size > 1) measurables[1].measure(childConstraints) else null
            val layoutWidth = maxOf(baseP.width, rubyP?.width ?: 0)
            val baseX = (layoutWidth - baseP.width) / 2
            val rubyX = if (rubyP != null) (layoutWidth - rubyP.width) / 2 else 0
            val baseY: Int
            val rubyY: Int
            val totalHeight: Int
            if (rubyP == null) {
                baseY = 0
                rubyY = 0
                totalHeight = baseP.height
            } else {
                val gapPx = rubySpacing.roundToPx()
                if (rubyPosition == RubyPosition.UNDER) {
                    baseY = 0
                    rubyY = (baseP.height + gapPx).coerceAtLeast(0)
                    totalHeight = maxOf(baseP.height, rubyY + rubyP.height)
                } else {
                    rubyY = 0
                    baseY = (rubyP.height + gapPx).coerceAtLeast(0)
                    totalHeight = maxOf(rubyP.height, baseY + baseP.height)
                }
            }
            val lines: Map<AlignmentLine, Int> = if (hasRuby && rubyP != null && rubyP.width > 0) {
                mapOf(
                    RubyBaseStartLine to baseX,
                    RubyBaseEndLine to (baseX + baseP.width),
                    RubyTextStartLine to rubyX,
                    RubyTextEndLine to (rubyX + rubyP.width),
                )
            } else {
                mapOf(
                    RubyBaseStartLine to baseX,
                    RubyBaseEndLine to (baseX + baseP.width),
                )
            }
            layout(layoutWidth, totalHeight, alignmentLines = lines) {
                baseP.placeRelative(x = baseX, y = baseY)
                rubyP?.placeRelative(x = rubyX, y = rubyY)
            }
        }
    }

    val maxStableGlowRadius = maxOf(
        if (effGlowBase > 0.2f) 16f * effGlowBase else 0f,
        if (allowHeldScale && unitDurationMs >= 1000L) 16f * effGlowBase.coerceAtLeast(0.7f) + 24f else 0f,
        if (clampedBlurDp > 0.05f) blurPx * 2.4f else 0f,
    )
    val shadowPadPx = maxStableGlowRadius * 2.0f
    val glyphSafePadPx = remember(density, rubyFontSize, baseFontSize) {
        with(density) {
            maxOf(rubyFontSize.value * 0.35f, baseFontSize.value * 0.16f, 6f).dp.toPx()
        }
    }
    val extraPadPx = maxOf(blurPx * 3.5f, shadowPadPx, glyphSafePadPx)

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

    val unsungSweepModifier = Modifier.drawWithContent {
        if (useFastClip || featherCache == null) {
            drawUnsungClippedSweep(
                progress = clampedProgress,
                strokeBleedPx = 0f,
                extraPadPx = extraPadPx,
            )
        } else {
            drawUnsungFeatheredSweep(
                progress = clampedProgress,
                strokeBleedPx = 0f,
                featherPx = effectiveFeatherPx,
                extraPadPx = extraPadPx,
                cache = featherCache,
            )
        }
    }

    Layout(
        content = {
            when {
                !isActiveLine -> AtomColumn(isSungLayer = false)
                !karaokeSweep || clampedProgress >= 1f -> AtomColumn(isSungLayer = true)
                clampedProgress <= 0f -> AtomColumn(isSungLayer = false)
                else -> {
                    AtomColumn(isSungLayer = false, atomModifier = unsungSweepModifier)
                    AtomColumn(isSungLayer = true, atomModifier = sweepModifier)
                }
            }
        },
        modifier = Modifier.graphicsLayer {
            clip = false
            translationY = liftPx
            scaleX = wordScale
            scaleY = wordScale
        },
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints) }
        val width = placeables.maxOfOrNull { it.width } ?: 0
        val height = placeables.maxOfOrNull { it.height } ?: 0
        val first = placeables.firstOrNull()
        val lines = if (first != null) {
            forwardRubyLines(first, xOffset = (width - first.width) / 2)
        } else {
            emptyMap()
        }
        layout(width, height, alignmentLines = lines) {
            placeables.forEach { p ->
                p.placeRelative(
                    x = (width - p.width) / 2,
                    y = (height - p.height) / 2,
                )
            }
        }
    }
}
