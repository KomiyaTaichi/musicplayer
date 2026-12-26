package com.example.parser

import android.content.Context
import com.example.R
import com.example.model.TtmlParseResult

/**
 * Unified auto-detecting lyric parser supporting:
 * - TTML / TTML2 / Apple Music / AMLL XML
 * - Enhanced word-by-word LRC (`[mm:ss.xx]<mm:ss.xx>word`)
 * - Word-by-word LRC (`[mm:ss.xx]word[mm:ss.xx]word`)
 * - Standard line-by-line LRC (`[mm:ss.xx]line`, with bilingual duplicate-timestamp translation merge)
 * - Plain unsynced lyrics fallback
 */
object LyricFormatParser {

    fun parse(rawContent: String, fallbackDurationMs: Long = 0L): TtmlParseResult {
        val trimmed = rawContent.removePrefix("\uFEFF").trim()
        if (trimmed.isEmpty()) {
            return TtmlParseResult.Error("歌詞內容為空白")
        }

        val isXmlTtml = trimmed.startsWith("<?xml", ignoreCase = true) ||
            trimmed.startsWith("<tt", ignoreCase = true) ||
            trimmed.contains("<tt ", ignoreCase = true) ||
            trimmed.contains("<tt>", ignoreCase = true)

        return if (isXmlTtml) {
            TtmlParser.parse(trimmed)
        } else {
            LrcParser.parse(trimmed, fallbackDurationMs)
        }
    }

    private val ttmlRootTagRegex = Regex("""<(?:[a-zA-Z0-9_-]+:)?tt(?:\s|>|/)""", RegexOption.IGNORE_CASE)
    internal val ENHANCED_LRC_WORD_REGEX = Regex("""<\d{1,2}:\d{2}(?:[.:]\d{1,3})?>""")
    internal val DUAL_TIMESTAMP_LRC_REGEX = Regex("""\[\d{1,2}:\d{2}(?:[.:]\d{1,3})?][^\]\r\n]+\[\d{1,2}:\d{2}(?:[.:]\d{1,3})?]""")

    fun isTtmlContent(rawContent: String?): Boolean {
        if (rawContent.isNullOrEmpty()) return false
        if (rawContent.indexOf('<') < 0) return false
        var start = 0
        val len = rawContent.length
        while (start < len && (rawContent[start] == '\uFEFF' || rawContent[start].isWhitespace())) {
            start++
        }
        if (start >= len) return false
        if (rawContent.regionMatches(start, "<?xml", 0, 5, ignoreCase = true)) {
            return true
        }
        return ttmlRootTagRegex.containsMatchIn(rawContent)
    }

    /**
     * Returns true when [rawContent] is TTML and comes from embedded track metadata
     * (not external file lyrics).
     */
    fun hasEmbeddedTtml(rawContent: String?, lyricsSource: String): Boolean {
        return isTtmlContent(rawContent) &&
            !lyricsSource.equals(com.example.model.TrackItem.LYRICS_SOURCE_EXTERNAL, ignoreCase = true)
    }

    fun detectFormatLabel(rawContent: String): String {
        val trimmed = rawContent.removePrefix("\uFEFF").trim()
        return when {
            isTtmlContent(trimmed) -> "TTML"
            ENHANCED_LRC_WORD_REGEX.containsMatchIn(trimmed) -> "增強型逐字 LRC"
            DUAL_TIMESTAMP_LRC_REGEX.containsMatchIn(trimmed) -> "逐字 LRC"
            LrcParser.looksLikeLrc(trimmed) -> "逐行 LRC"
            trimmed.isNotEmpty() -> "純文字歌詞"
            else -> "無歌詞"
        }
    }

    fun detectFormatLabel(context: Context, rawContent: String): String {
        val trimmed = rawContent.removePrefix("\uFEFF").trim()
        return when {
            isTtmlContent(trimmed) -> "TTML"
            ENHANCED_LRC_WORD_REGEX.containsMatchIn(trimmed) -> context.getString(R.string.lyric_format_enhanced_lrc)
            DUAL_TIMESTAMP_LRC_REGEX.containsMatchIn(trimmed) -> context.getString(R.string.lyric_format_word_lrc)
            LrcParser.looksLikeLrc(trimmed) -> context.getString(R.string.lyric_format_line_lrc)
            trimmed.isNotEmpty() -> context.getString(R.string.lyric_format_plain_text)
            else -> context.getString(R.string.lyric_format_none)
        }
    }

    /**
     * Maps canonical parser error strings to localized display text.
     */
    fun localizedErrorMessage(context: Context, message: String): String = when (message) {
        "歌詞內容為空白" -> context.getString(R.string.lyric_err_empty)
        "找不到有效的歌詞內容" -> context.getString(R.string.lyric_err_no_valid_content)
        else -> message
    }

    /**
     * Compact badge label for library lists and detail rows:
     * - No lyrics -> "無歌詞"
     * - Embedded: "TTML", "LRC逐字", "LRC逐行" (or "純文字")
     * - External: prefixes "外部·" (e.g. "外部·TTML", "外部·LRC逐字", "外部·LRC逐行")
     */
    fun detectLibraryBadgeLabel(rawContent: String?, lyricsSource: String): String {
        val trimmed = rawContent?.removePrefix("\uFEFF")?.trim().orEmpty()
        if (trimmed.isEmpty()) return "無歌詞"
        val base = when {
            isTtmlContent(trimmed) -> "TTML"
            ENHANCED_LRC_WORD_REGEX.containsMatchIn(trimmed) -> "LRC逐字"
            DUAL_TIMESTAMP_LRC_REGEX.containsMatchIn(trimmed) -> "LRC逐字"
            LrcParser.looksLikeLrc(trimmed) -> "LRC逐行"
            else -> "純文字"
        }
        return if (lyricsSource.equals(com.example.model.TrackItem.LYRICS_SOURCE_EXTERNAL, ignoreCase = true)) {
            "外部·$base"
        } else {
            base
        }
    }

    fun detectLibraryBadgeLabel(context: Context, rawContent: String?, lyricsSource: String): String {
        val trimmed = rawContent?.removePrefix("\uFEFF")?.trim().orEmpty()
        if (trimmed.isEmpty()) return context.getString(R.string.lyric_format_none)
        val base = when {
            isTtmlContent(trimmed) -> "TTML"
            ENHANCED_LRC_WORD_REGEX.containsMatchIn(trimmed) -> context.getString(R.string.lyric_badge_lrc_word)
            DUAL_TIMESTAMP_LRC_REGEX.containsMatchIn(trimmed) -> context.getString(R.string.lyric_badge_lrc_word)
            LrcParser.looksLikeLrc(trimmed) -> context.getString(R.string.lyric_badge_lrc_line)
            else -> context.getString(R.string.track_details_plain_text)
        }
        return if (lyricsSource.equals(com.example.model.TrackItem.LYRICS_SOURCE_EXTERNAL, ignoreCase = true)) {
            context.getString(R.string.lyric_badge_external_prefix, base)
        } else {
            base
        }
    }

    /**
     * Fast TTML-only badge check for library track lists; avoids copying large LRC strings
     * or running LRC regexes for rows whose lyric badges would be hidden anyway.
     */
    fun detectLibraryTtmlBadgeFast(rawContent: String?, lyricsSource: String): String? {
        if (!isTtmlContent(rawContent)) return null
        return if (lyricsSource.equals(com.example.model.TrackItem.LYRICS_SOURCE_EXTERNAL, ignoreCase = true)) {
            "外部·TTML"
        } else {
            "TTML"
        }
    }

    /**
     * Library track lists only display embedded/external TTML badges; all other
     * lyric labels ("無歌詞", "LRC逐字", "LRC逐行", etc.) are hidden.
     */
    fun isVisibleLibraryBadge(badgeLabel: String): Boolean {
        return badgeLabel == "TTML" || badgeLabel == "外部·TTML"
    }
}
