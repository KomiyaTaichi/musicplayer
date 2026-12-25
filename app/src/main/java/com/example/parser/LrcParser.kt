package com.example.parser

import com.example.model.LyricLine
import com.example.model.LyricSegment
import com.example.model.TtmlDocument
import com.example.model.TtmlMetadata
import com.example.model.TtmlParseResult
import com.example.model.applyArtistAlternatingAlignment

/**
 * Parses LRC lyric variants into [TtmlDocument] so all downstream rendering, karaoke sweep,
 * and Lyricon sync pipelines share one unified model:
 * - Enhanced word-by-word LRC (`[mm:ss.xx]<mm:ss.xx>word <mm:ss.xx>word`)
 * - Word-by-word LRC (`[mm:ss.xx]word[mm:ss.xx]word`)
 * - Standard line-by-line LRC (`[mm:ss.xx]line`, with duplicate-timestamp translation merge)
 * - Plain unsynced lyrics fallback
 */
object LrcParser {

    private val lineTimestampRegex = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val enhancedWordTagRegex = Regex("""<(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?>""")
    private val trailingBracketTagRegex = Regex("""\[(\d{1,2}:\d{2}(?:[.:]\d{1,3})?)]\s*$""")
    private val metaTagRegex = Regex("""^\[([a-zA-Z]+):([^]]*)]$""")
    private val speakerPrefixRegex = Regex("""^(v\d+)\s*:\s*""", RegexOption.IGNORE_CASE)

    private data class TimedRawLine(
        val startMs: Long,
        val explicitEndMs: Long?,
        val rawBody: String,
        val inlineWordSegments: List<LyricSegment>? = null,
        val agentId: String? = null,
    )

    fun looksLikeLrc(text: String): Boolean {
        return lineTimestampRegex.containsMatchIn(text)
    }

    fun parse(rawText: String, fallbackDurationMs: Long = 0L): TtmlParseResult {
        val cleaned = rawText.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) {
            return TtmlParseResult.Error("歌詞內容為空白")
        }

        val lines = cleaned.lineSequence().map { it.trimEnd() }.toList()

        var title: String? = null
        var artist: String? = null
        var offsetMs = 0L
        val rawTimedLines = mutableListOf<TimedRawLine>()

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue

            val metaMatch = metaTagRegex.matchEntire(trimmed)
            if (metaMatch != null && !lineTimestampRegex.matches(trimmed)) {
                val key = metaMatch.groupValues[1].lowercase()
                val value = metaMatch.groupValues[2].trim()
                when (key) {
                    "ti" -> if (value.isNotEmpty()) title = value
                    "ar" -> if (value.isNotEmpty()) artist = value
                    "offset" -> offsetMs = value.toLongOrNull() ?: 0L
                }
                continue
            }

            // Collect all leading [mm:ss.xx] timestamps on the line (deduplicating identical repeats)
            var cursor = 0
            val leadingTimes = mutableListOf<Long>()
            while (true) {
                val match = lineTimestampRegex.find(trimmed, cursor) ?: break
                if (match.range.first != cursor) break
                val ms = toMillis(
                    minutes = match.groupValues[1].toLongOrNull() ?: 0L,
                    seconds = match.groupValues[2].toLongOrNull() ?: 0L,
                    frac = match.groupValues[3],
                )
                leadingTimes.add((ms + offsetMs).coerceAtLeast(0L))
                cursor = match.range.last + 1
            }

            if (leadingTimes.isEmpty()) continue
            val rawContent = trimmed.substring(cursor)
            val speakerMatch = speakerPrefixRegex.find(rawContent.trimStart())
            val lineAgentId = speakerMatch?.groupValues?.getOrNull(1)?.lowercase()
            val content = if (speakerMatch != null) {
                rawContent.trimStart().substring(speakerMatch.range.last + 1)
            } else {
                rawContent
            }

            // Parse enhanced <mm:ss.xx> or inline [mm:ss.xx] word-by-word LRC tags
            val hasEnhancedAngleTags = enhancedWordTagRegex.containsMatchIn(content)
            val normalizedContent = if (hasEnhancedAngleTags) {
                content.replace(trailingBracketTagRegex) { m -> "<${m.groupValues[1]}>" }
            } else {
                content
            }
            for (lineStart in leadingTimes.distinct()) {
                val enhancedSegments = when {
                    hasEnhancedAngleTags ->
                        parseEnhancedWordTags(normalizedContent, enhancedWordTagRegex, lineStart, offsetMs)
                    lineTimestampRegex.containsMatchIn(normalizedContent) ->
                        parseEnhancedWordTags(normalizedContent, lineTimestampRegex, lineStart, offsetMs)
                    else -> null
                }

                rawTimedLines.add(
                    TimedRawLine(
                        startMs = lineStart,
                        explicitEndMs = enhancedSegments?.lastOrNull()?.endMs,
                        rawBody = normalizedContent.trim(),
                        inlineWordSegments = enhancedSegments,
                        agentId = lineAgentId,
                    )
                )
            }
        }

        if (rawTimedLines.isEmpty()) {
            return parsePlainTextFallback(cleaned, fallbackDurationMs)
        }

        return buildDocument(
            rawTimedLines = rawTimedLines,
            metadata = TtmlMetadata(
                title = title,
                artist = artist,
                durationMs = fallbackDurationMs.takeIf { it > 0 },
            ),
            rawText = cleaned,
            fallbackDurationMs = fallbackDurationMs,
        )
    }

    private fun parseEnhancedWordTags(
        content: String,
        tagRegex: Regex,
        lineStartMs: Long,
        offsetMs: Long,
    ): List<LyricSegment>? {
        val matches = tagRegex.findAll(content).toList()
        if (matches.isEmpty()) return null

        val rawChunks = mutableListOf<Pair<Long, String>>()
        // Capture any text appearing before the first inline word tag
        val prefix = content.substring(0, matches.first().range.first)
        if (prefix.isNotEmpty()) {
            rawChunks.add(lineStartMs to prefix)
        }

        for (i in matches.indices) {
            val m = matches[i]
            val tMs = (toMillis(
                minutes = m.groupValues[1].toLongOrNull() ?: 0L,
                seconds = m.groupValues[2].toLongOrNull() ?: 0L,
                frac = m.groupValues[3],
            ) + offsetMs).coerceAtLeast(lineStartMs)
            val textEnd = if (i + 1 < matches.size) matches[i + 1].range.first else content.length
            val chunkText = content.substring(m.range.last + 1, textEnd)
            rawChunks.add(tMs to chunkText)
        }

        val nonEmpty = rawChunks.filter { it.second.isNotEmpty() }
        if (nonEmpty.isEmpty()) return null

        val segments = mutableListOf<LyricSegment>()
        for (i in nonEmpty.indices) {
            val (startMs, text) = nonEmpty[i]
            val nextStart = rawChunks.dropWhile { it.first < startMs }
                .firstOrNull { it.first > startMs }?.first
            val endMs = if (i + 1 < nonEmpty.size && nonEmpty[i + 1].first > startMs) {
                nonEmpty[i + 1].first
            } else {
                nextStart ?: (startMs + 450L)
            }
            segments.add(
                LyricSegment(
                    text = text,
                    startMs = startMs,
                    endMs = endMs.coerceAtLeast(startMs + 1L),
                    isWhitespace = text.isBlank(),
                )
            )
        }
        return segments
    }

    private fun buildDocument(
        rawTimedLines: List<TimedRawLine>,
        metadata: TtmlMetadata,
        rawText: String,
        fallbackDurationMs: Long,
    ): TtmlParseResult {
        // Keep stable order for lines sharing the exact same startMs so line #2 merges as translation!
        val indexed = rawTimedLines.mapIndexed { idx, line -> idx to line }
            .sortedWith(compareBy({ it.second.startMs }, { it.first }))

        val grouped = mutableListOf<Pair<TimedRawLine, String?>>()
        var i = 0
        while (i < indexed.size) {
            val current = indexed[i].second
            val next = indexed.getOrNull(i + 1)?.second
            if (next != null && next.startMs == current.startMs) {
                val currentText = plainTextOf(current)
                val nextText = plainTextOf(next)
                if (currentText.isNotEmpty() && currentText == nextText) {
                    // Skip exact duplicate timestamp + identical text line (e.g. duplicated opening lyric line)
                    val preferred = if (current.inlineWordSegments != null) current else next
                    grouped.add(preferred to null)
                    i += 2
                    continue
                }
            }
            if (next != null && next.startMs == current.startMs &&
                current.rawBody.isNotBlank() && next.rawBody.isNotBlank() &&
                next.inlineWordSegments == null && current.rawBody != next.rawBody
            ) {
                grouped.add(current to next.rawBody.trim())
                i += 2
            } else if (next != null && next.startMs == current.startMs &&
                current.inlineWordSegments != null && next.inlineWordSegments != null
            ) {
                // Both have word timing — keep primary with translation text from second
                grouped.add(current to next.inlineWordSegments.joinToString("") { it.text }.trim())
                i += 2
            } else {
                grouped.add(current to null)
                i++
            }
        }

        val finalLines = mutableListOf<LyricLine>()
        for (idx in grouped.indices) {
            val (item, translation) = grouped[idx]
            val isBlankTerminator = item.rawBody.isBlank() && item.inlineWordSegments.isNullOrEmpty()
            if (isBlankTerminator) {
                // An empty timestamped line explicitly marks the end time of the preceding line
                if (finalLines.isNotEmpty()) {
                    val prev = finalLines.last()
                    val cappedEnd = item.startMs.coerceAtLeast(prev.startMs + 100L)
                    if (cappedEnd < prev.endMs) {
                        val updatedSegs = prev.segments.mapIndexed { sIdx, seg ->
                            val newStart = seg.startMs.coerceAtMost(cappedEnd - 1L).coerceAtLeast(prev.startMs)
                            val newEnd = if (sIdx == prev.segments.lastIndex && seg.endMs > cappedEnd) {
                                cappedEnd
                            } else {
                                seg.endMs.coerceAtMost(cappedEnd).coerceAtLeast(newStart + 1L)
                            }
                            seg.copy(startMs = newStart, endMs = newEnd)
                        }
                        finalLines[finalLines.lastIndex] = prev.copy(endMs = cappedEnd, segments = updatedSegs)
                    }
                }
                continue
            }

            val nextStart = grouped.getOrNull(idx + 1)?.first?.startMs
            val lineEnd = when {
                item.explicitEndMs != null && item.explicitEndMs > item.startMs ->
                    if (nextStart != null && nextStart > item.startMs) minOf(item.explicitEndMs, nextStart) else item.explicitEndMs
                nextStart != null && nextStart > item.startMs -> nextStart
                fallbackDurationMs > item.startMs -> fallbackDurationMs
                else -> item.startMs + 4000L
            }.coerceAtLeast(item.startMs + 100L)

            val segments = if (!item.inlineWordSegments.isNullOrEmpty()) {
                item.inlineWordSegments.map { seg ->
                    val segEnd = seg.endMs.coerceAtMost(lineEnd).coerceAtLeast(seg.startMs + 1L)
                    seg.copy(endMs = segEnd)
                }
            } else {
                listOf(
                    LyricSegment(
                        text = item.rawBody,
                        startMs = item.startMs,
                        endMs = lineEnd,
                    )
                )
            }

            if (segments.any { !it.isWhitespace }) {
                val agentId = item.agentId
                finalLines.add(
                    LyricLine(
                        index = finalLines.size,
                        startMs = item.startMs,
                        endMs = lineEnd,
                        segments = segments,
                        translation = translation?.takeIf { it.isNotBlank() },
                        agentId = agentId,
                        agentLabel = null,
                        isCentered = agentId.equals("v1000", ignoreCase = true),
                        isWordTimed = !item.inlineWordSegments.isNullOrEmpty(),
                    )
                )
            }
        }

        val hasWordTiming = finalLines.any { it.isWordTimed }
        val creditsMarkedLines = if (hasWordTiming) {
            TtmlParser.markLeadingCreditLines(
                lines = finalLines,
                otherAgentIds = emptySet(),
            )
        } else {
            finalLines
        }
        val alignedLines = applyArtistAlternatingAlignment(creditsMarkedLines)
        return TtmlParseResult.Success(
            TtmlDocument(
                metadata = metadata.copy(
                    durationMs = alignedLines.maxOfOrNull { it.endMs } ?: fallbackDurationMs.takeIf { it > 0 },
                ),
                lines = alignedLines,
                rawXml = rawText,
            )
        )
    }

    private fun parsePlainTextFallback(cleaned: String, fallbackDurationMs: Long): TtmlParseResult {
        val textLines = cleaned.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (textLines.isEmpty()) return TtmlParseResult.Error("找不到有效的歌詞內容")

        val totalMs = if (fallbackDurationMs > 0) fallbackDurationMs else textLines.size * 4000L
        val perLineMs = (totalMs / textLines.size).coerceAtLeast(2500L)
        val lines = textLines.mapIndexed { idx, lineText ->
            val start = idx * perLineMs
            val end = start + perLineMs
            LyricLine(
                index = idx,
                startMs = start,
                endMs = end,
                segments = listOf(LyricSegment(lineText, start, end)),
            )
        }
        return TtmlParseResult.Success(
            TtmlDocument(
                metadata = TtmlMetadata(durationMs = lines.last().endMs),
                lines = lines,
                rawXml = cleaned,
            )
        )
    }

    private fun plainTextOf(line: TimedRawLine): String {
        val raw = if (!line.inlineWordSegments.isNullOrEmpty()) {
            line.inlineWordSegments.joinToString("") { it.text }
        } else {
            line.rawBody
        }
        return raw.trim()
    }

    private fun toMillis(minutes: Long, seconds: Long, frac: String): Long {
        val millis = when (frac.length) {
            0 -> 0L
            1 -> (frac.toLongOrNull() ?: 0L) * 100L
            2 -> (frac.toLongOrNull() ?: 0L) * 10L
            else -> frac.take(3).toLongOrNull() ?: 0L
        }
        return minutes * 60_000L + seconds * 1_000L + millis
    }
}
