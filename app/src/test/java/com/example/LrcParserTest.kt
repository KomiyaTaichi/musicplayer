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

    @Test
    fun parseEnhancedWordLrc_convertsTrailingBracketTagToAngleEnd() {
        val elrc = "[00:05.00]<00:05.00>Hello <00:05.50>world[00:06.80]"
        val result = LyricFormatParser.parse(elrc)
        assertTrue(result is TtmlParseResult.Success)
        val line = (result as TtmlParseResult.Success).document.lines.first()
        assertEquals("Hello world", line.plainText)
        assertTrue(line.hasWordTiming)
        assertEquals(6_800L, line.segments.last().endMs)
        assertEquals(6_800L, line.endMs)
    }

    @Test
    fun parseEnhancedWordLrc_singleWordLineKeepsWordTiming() {
        val elrc = "[00:05.00]<00:05.00>Shine<00:07.50>"
        val result = LyricFormatParser.parse(elrc)
        assertTrue(result is TtmlParseResult.Success)
        val line = (result as TtmlParseResult.Success).document.lines.first()
        assertEquals("Shine", line.plainText)
        assertEquals(1, line.segments.size)
        assertTrue(line.hasWordTiming)
        assertEquals(5_000L, line.segments[0].startMs)
        assertEquals(7_500L, line.segments[0].endMs)
    }

    @Test
    fun parseStandardLrc_deduplicatesIdenticalOpeningLine() {
        val lrc = """
            [00:02.00]Opening line
            [00:02.00]Opening line
            [00:06.00]Next line
        """.trimIndent()
        val result = LyricFormatParser.parse(lrc)
        assertTrue(result is TtmlParseResult.Success)
        val lines = (result as TtmlParseResult.Success).document.lines
        assertEquals(2, lines.size)
        assertEquals("Opening line", lines[0].plainText)
        assertEquals("Next line", lines[1].plainText)
    }

    @Test
    fun detectLibraryBadgeLabel_prefixesExternalAndLabelsFormats() {
        val ttml = "<?xml version=\"1.0\"?><tt><body><div><p begin=\"0s\" end=\"2s\">Hi</p></div></body></tt>"
        val elrc = "[00:01.00]<00:01.00>Hi <00:01.50>there"
        val lrc = "[00:01.00]Hi there"

        assertEquals("無歌詞", LyricFormatParser.detectLibraryBadgeLabel(null, ""))
        assertEquals("無歌詞", LyricFormatParser.detectLibraryBadgeLabel("   ", com.example.model.TrackItem.LYRICS_SOURCE_EXTERNAL))
        assertEquals("TTML", LyricFormatParser.detectLibraryBadgeLabel(ttml, com.example.model.TrackItem.LYRICS_SOURCE_EMBEDDED))
        assertEquals("LRC逐字", LyricFormatParser.detectLibraryBadgeLabel(elrc, com.example.model.TrackItem.LYRICS_SOURCE_EMBEDDED))
        assertEquals("LRC逐行", LyricFormatParser.detectLibraryBadgeLabel(lrc, com.example.model.TrackItem.LYRICS_SOURCE_EMBEDDED))
        assertEquals("外部·TTML", LyricFormatParser.detectLibraryBadgeLabel(ttml, com.example.model.TrackItem.LYRICS_SOURCE_EXTERNAL))
        assertEquals("外部·LRC逐字", LyricFormatParser.detectLibraryBadgeLabel(elrc, "external"))
        assertEquals("外部·LRC逐行", LyricFormatParser.detectLibraryBadgeLabel(lrc, com.example.model.TrackItem.LYRICS_SOURCE_EXTERNAL))
        assertTrue(LyricFormatParser.isVisibleLibraryBadge("TTML"))
        assertTrue(LyricFormatParser.isVisibleLibraryBadge("外部·TTML"))
        assertFalse(LyricFormatParser.isVisibleLibraryBadge("LRC逐字"))
        assertFalse(LyricFormatParser.isVisibleLibraryBadge("外部·LRC逐字"))
        assertFalse(LyricFormatParser.isVisibleLibraryBadge("LRC逐行"))
        assertFalse(LyricFormatParser.isVisibleLibraryBadge("外部·LRC逐行"))
        assertFalse(LyricFormatParser.isVisibleLibraryBadge("無歌詞"))
    }

    @Test
    fun hasEmbeddedTtml_and_mergePair_followLibraryBadgePriority() {
        val embeddedTtml = "<?xml version=\"1.0\"?><tt><body><div><p begin=\"0s\" end=\"2s\">Emb</p></div></body></tt>"
        val externalTtml = "<?xml version=\"1.0\"?><tt><body><div><p begin=\"0s\" end=\"2s\">Ext</p></div></body></tt>"
        val embeddedLrc = "[00:01.00]Line"

        assertTrue(LyricFormatParser.hasEmbeddedTtml(embeddedTtml, com.example.model.TrackItem.LYRICS_SOURCE_EMBEDDED))
        assertFalse(LyricFormatParser.hasEmbeddedTtml(externalTtml, com.example.model.TrackItem.LYRICS_SOURCE_EXTERNAL))
        assertFalse(LyricFormatParser.hasEmbeddedTtml(embeddedLrc, com.example.model.TrackItem.LYRICS_SOURCE_EMBEDDED))
        assertFalse(LyricFormatParser.hasEmbeddedTtml(null, ""))

        val extTrack = com.example.model.TrackItem(
            id = "ms_1",
            title = "Song",
            artist = "Artist",
            album = "Album",
            durationMs = 180_000L,
            ttmlXml = externalTtml,
            lyricsSource = com.example.model.TrackItem.LYRICS_SOURCE_EXTERNAL,
        )
        val embTtmlTrack = extTrack.copy(
            id = "local_1",
            ttmlXml = embeddedTtml,
            lyricsSource = com.example.model.TrackItem.LYRICS_SOURCE_EMBEDDED,
        )
        val embLrcTrack = extTrack.copy(
            id = "local_2",
            ttmlXml = embeddedLrc,
            lyricsSource = com.example.model.TrackItem.LYRICS_SOURCE_EMBEDDED,
        )

        val mergedBothTtml = com.example.model.TrackDeduplicator.mergePair(extTrack, embTtmlTrack)
        assertEquals(
            "TTML",
            LyricFormatParser.detectLibraryBadgeLabel(mergedBothTtml.ttmlXml, mergedBothTtml.lyricsSource),
        )

        val mergedLrcVsExtTtml = com.example.model.TrackDeduplicator.mergePair(embLrcTrack, extTrack)
        assertEquals(
            "外部·TTML",
            LyricFormatParser.detectLibraryBadgeLabel(mergedLrcVsExtTtml.ttmlXml, mergedLrcVsExtTtml.lyricsSource),
        )
    }
}
