package com.example

import com.example.model.TtmlParseResult
import com.example.parser.LyricFormatParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {

    @Test
    fun parseStandardLrc_supportsOffsetMultiTimestampAndTranslationMerge() {
        val lrc = """
            [ti:Starlight]
            [ar:Yunmu]
            [offset:500]
            [00:10.00]Hello night
            [00:10.00]你好，夜晚
            [00:15.50][00:30.00]Chorus line
        """.trimIndent()

        val result = LyricFormatParser.parse(lrc, fallbackDurationMs = 40_000L)
        assertTrue(result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document

        assertEquals("Starlight", doc.metadata.title)
        assertEquals("Yunmu", doc.metadata.artist)
        assertEquals(3, doc.lines.size)
        assertEquals(10_500L, doc.lines[0].startMs)
        assertEquals("Hello night", doc.lines[0].plainText)
        assertEquals("你好，夜晚", doc.lines[0].translation)
        assertEquals(16_000L, doc.lines[1].startMs)
        assertEquals(30_500L, doc.lines[2].startMs)
        assertFalse(doc.hasWordTiming)
        assertEquals("逐行 LRC", LyricFormatParser.detectFormatLabel(lrc))
    }

    @Test
    fun parseEnhancedWordLrc_supportsAngleBracketWordTags() {
        val angleElrc = """
            [00:05.00]<00:05.00>Lie, <00:05.50>Lie, <00:06.10>Lie
            [00:08.00]<00:08.00>Sweet <00:08.60>truth
        """.trimIndent()

        val angleResult = LyricFormatParser.parse(angleElrc)
        assertTrue(angleResult is TtmlParseResult.Success)
        val angleDoc = (angleResult as TtmlParseResult.Success).document
        assertTrue(angleDoc.hasWordTiming)
        assertEquals(2, angleDoc.lines.size)
        assertEquals(3, angleDoc.lines[0].segments.size)
        assertEquals(5_000L, angleDoc.lines[0].segments[0].startMs)
        assertEquals(5_500L, angleDoc.lines[0].segments[0].endMs)
        assertEquals("增強型逐字 LRC", LyricFormatParser.detectFormatLabel(angleElrc))
    }

    @Test
    fun parseWordByWordLrc_supportsInlineBracketTagsAndDeduplicatesLeadingTimestamp() {
        val inlineLrc = "[00:01.00]紅[00:01.40]燈[00:01.80]閃[00:02.20]爍"
        val inlineResult = LyricFormatParser.parse(inlineLrc)
        assertTrue(inlineResult is TtmlParseResult.Success)
        val inlineDoc = (inlineResult as TtmlParseResult.Success).document
        assertTrue(inlineDoc.hasWordTiming)
        assertEquals("紅燈閃爍", inlineDoc.lines[0].plainText)
        assertEquals(4, inlineDoc.lines[0].segments.size)
        assertEquals("逐字 LRC", LyricFormatParser.detectFormatLabel(inlineLrc))

        val dupLeadingLrc = "[00:12.00][00:12.00]你[00:12.30]好[00:12.60]世[00:12.90]界[00:13.40]"
        val dupResult = LyricFormatParser.parse(dupLeadingLrc)
        assertTrue(dupResult is TtmlParseResult.Success)
        val dupDoc = (dupResult as TtmlParseResult.Success).document
        assertEquals(1, dupDoc.lines.size)
        assertEquals("你好世界", dupDoc.lines[0].plainText)
        assertEquals(4, dupDoc.lines[0].segments.size)
        assertEquals(12_000L, dupDoc.lines[0].segments[0].startMs)
        assertEquals(12_300L, dupDoc.lines[0].segments[0].endMs)
        assertEquals(13_400L, dupDoc.lines[0].segments[3].endMs)
        assertEquals("逐字 LRC", LyricFormatParser.detectFormatLabel(dupLeadingLrc))
    }

    @Test
    fun parsePlainText_fallsBackGracefully() {
        val plain = """
            First line
            Second line
        """.trimIndent()

        val result = LyricFormatParser.parse(plain, fallbackDurationMs = 10_000L)
        assertTrue(result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document
        assertEquals(2, doc.lines.size)
        assertEquals("First line", doc.lines[0].plainText)
        assertEquals("純文字歌詞", LyricFormatParser.detectFormatLabel(plain))
    }

    @Test
    fun detectFormatLabel_identifiesTtmlAndEmpty() {
        assertEquals("TTML", LyricFormatParser.detectFormatLabel("<?xml version=\"1.0\"?><tt></tt>"))
        assertEquals("無歌詞", LyricFormatParser.detectFormatLabel("   "))
    }
}
