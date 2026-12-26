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

    @Test
    fun embeddedExtractor_prefersTmllLyricOverElrcInFlacAndId3v24() {
        val elrc = "[00:01.00]<00:01.00>Hello <00:01.50>world"
        val ttml = "\uFEFF<!-- embedded -->\n<tt\nxmlns=\"http://www.w3.org/ns/ttml\"><body><div><p begin=\"0s\" end=\"2s\">Hi</p></div></body></tt>"

        // Build minimal FLAC with VORBIS_COMMENT containing both LYRICS (ELRC) and TTMLLYRIC (TTML)
        val comments = listOf("LYRICS=$elrc", "TTMLLYRIC=$ttml")
        val vcOut = java.io.ByteArrayOutputStream()
        fun writeLeInt(out: java.io.ByteArrayOutputStream, v: Int) {
            out.write(v and 0xFF)
            out.write((v ushr 8) and 0xFF)
            out.write((v ushr 16) and 0xFF)
            out.write((v ushr 24) and 0xFF)
        }
        writeLeInt(vcOut, 0) // vendor len
        writeLeInt(vcOut, comments.size)
        for (c in comments) {
            val bytes = c.toByteArray(Charsets.UTF_8)
            writeLeInt(vcOut, bytes.size)
            vcOut.write(bytes)
        }
        val vcBytes = vcOut.toByteArray()
        val flacOut = java.io.ByteArrayOutputStream()
        flacOut.write("fLaC".toByteArray(Charsets.ISO_8859_1))
        flacOut.write(0x80 or 4) // last block, type 4 = VORBIS_COMMENT
        flacOut.write((vcBytes.size ushr 16) and 0xFF)
        flacOut.write((vcBytes.size ushr 8) and 0xFF)
        flacOut.write(vcBytes.size and 0xFF)
        flacOut.write(vcBytes)

        val flacParsed = com.example.parser.EmbeddedMediaMetadataExtractor.parseFlac(flacOut.toByteArray())
        assertTrue(LyricFormatParser.isTtmlContent(flacParsed.lyrics))
        assertEquals(
            "TTML",
            LyricFormatParser.detectLibraryBadgeLabel(flacParsed.lyrics, com.example.model.TrackItem.LYRICS_SOURCE_EMBEDDED),
        )

        // Build minimal ID3v2.4 with USLT (ELRC) + TXXX TTMLLYRIC (TTML) with data-length-indicator flag
        fun writeSyncSafe(out: java.io.ByteArrayOutputStream, v: Int) {
            out.write((v ushr 21) and 0x7F)
            out.write((v ushr 14) and 0x7F)
            out.write((v ushr 7) and 0x7F)
            out.write(v and 0x7F)
        }
        val usltPayload = java.io.ByteArrayOutputStream().apply {
            write(3) // UTF-8
            write("eng".toByteArray(Charsets.ISO_8859_1))
            write(0) // empty desc terminator
            write(elrc.toByteArray(Charsets.UTF_8))
        }.toByteArray()
        val txxxBody = java.io.ByteArrayOutputStream().apply {
            write(3) // UTF-8
            write("TTMLLYRIC".toByteArray(Charsets.UTF_8))
            write(0)
            write(ttml.toByteArray(Charsets.UTF_8))
            write(0) // trailing null
        }.toByteArray()
        val txxxPayloadWithDli = java.io.ByteArrayOutputStream().apply {
            writeSyncSafe(this, txxxBody.size)
            write(txxxBody)
        }.toByteArray()
        val framesOut = java.io.ByteArrayOutputStream().apply {
            write("USLT".toByteArray(Charsets.ISO_8859_1))
            writeSyncSafe(this, usltPayload.size)
            write(0); write(0)
            write(usltPayload)
            write("TXXX".toByteArray(Charsets.ISO_8859_1))
            writeSyncSafe(this, txxxPayloadWithDli.size)
            write(0); write(0x01) // data length indicator flag
            write(txxxPayloadWithDli)
        }.toByteArray()
        val id3Out = java.io.ByteArrayOutputStream().apply {
            write("ID3".toByteArray(Charsets.ISO_8859_1))
            write(4); write(0); write(0) // v2.4.0, no global flags
            writeSyncSafe(this, framesOut.size)
            write(framesOut)
        }.toByteArray()

        val id3Parsed = com.example.parser.EmbeddedMediaMetadataExtractor.parseId3v2(id3Out)
        assertTrue(LyricFormatParser.isTtmlContent(id3Parsed.lyrics))
        assertEquals(
            "TTML",
            LyricFormatParser.detectLibraryBadgeLabel(id3Parsed.lyrics, com.example.model.TrackItem.LYRICS_SOURCE_EMBEDDED),
        )
    }

    @Test
    fun parseEnhancedWordLrc_v1v2MarkersAlignOnlyWithoutAgentLabel() {
        val elrc = """
            [00:01.00]v1:<00:01.00>First <00:01.50>line
            [00:03.00]v2: <00:03.00>Second <00:03.50>line
            [00:05.00]v1000:<00:05.00>Chorus
        """.trimIndent()
        val result = LyricFormatParser.parse(elrc)
        assertTrue(result is TtmlParseResult.Success)
        val lines = (result as TtmlParseResult.Success).document.lines
        assertEquals(3, lines.size)

        assertEquals("First line", lines[0].plainText)
        assertEquals("v1", lines[0].agentId)
        assertEquals(null, lines[0].agentLabel)
        assertFalse(lines[0].isRightAligned)
        assertFalse(lines[0].isCentered)

        assertEquals("Second line", lines[1].plainText)
        assertEquals("v2", lines[1].agentId)
        assertEquals(null, lines[1].agentLabel)
        assertTrue(lines[1].isRightAligned)
        assertFalse(lines[1].isCentered)

        assertEquals("Chorus", lines[2].plainText)
        assertEquals("v1000", lines[2].agentId)
        assertEquals(null, lines[2].agentLabel)
        assertTrue(lines[2].isCentered)
    }

    @Test
    fun parseEnhancedAndWordLrc_marksLineTimedCreditsForKaraokeInfoCards() {
        val yuDie = """
            [00:00.76]雨蝶 - 李翊君
            [00:01.58]词：许常德/琼瑶
            [00:02.69]曲：张宇
            [00:03.37]
            [00:30.896]<00:30.896>爱到<00:31.564>心<00:32.244>破<00:32.546>碎<00:32.996> <00:33.105>也别去怪<00:34.361>谁<00:34.765>
            [00:38.360]<00:38.360>就算<00:39.082>流干泪<00:40.870>心成灰<00:42.821>
        """.trimIndent()
        val result = LyricFormatParser.parse(yuDie)
        assertTrue(result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document
        assertEquals(5, doc.lines.size)
        assertTrue(doc.lines.take(3).all { it.isCredit && !it.hasWordTiming })
        assertFalse(doc.lines[3].isCredit)
        assertTrue(doc.lines[3].hasWordTiming)

        // Same intro credits WITHOUT a blank terminator line before singing
        val noBlankTerminator = """
            [00:00.76]雨蝶 - 李翊君
            [00:01.58]词：许常德/琼瑶
            [00:02.69]曲：张宇
            [00:30.896]<00:30.896>爱到<00:31.564>心<00:32.244>破<00:32.546>碎<00:32.996>
        """.trimIndent()
        val noBlankDoc = (LyricFormatParser.parse(noBlankTerminator) as TtmlParseResult.Success).document
        assertTrue(noBlankDoc.lines.take(3).all { it.isCredit })
        assertFalse(noBlankDoc.lines[3].isCredit)

        // Inline word-by-word LRC with line-timed intro + mid-song credits
        val wordLrcWithMidCredits = """
            [00:00.50]雨蝶 - 李翊君
            [00:01.20]词：许常德/琼瑶
            [00:02.00]曲：张宇
            [00:02.80]
            [00:20.00]爱[00:20.50]到[00:21.00]心[00:21.50]碎[00:22.00]
            [00:23.00]雨蝶 - 李翊君
            [00:24.00]词：许常德/琼瑶
            [00:25.00]曲：张宇
            [00:26.00]
            [00:40.00]我[00:40.50]向[00:41.00]你[00:41.50]飞[00:42.00]
        """.trimIndent()
        val wordDoc = (LyricFormatParser.parse(wordLrcWithMidCredits) as TtmlParseResult.Success).document
        assertTrue(wordDoc.lines.subList(0, 3).all { it.isCredit })
        assertFalse(wordDoc.lines[3].isCredit)
        assertTrue(wordDoc.lines.subList(4, 7).all { it.isCredit })
        assertFalse(wordDoc.lines[7].isCredit)
    }

    @Test
    fun parseLineTimedLrc_marksCreditsAndProducesKaraokeInfoCards() {
        val lineTimedLrc = """
            [00:00.50]雨蝶 - 李翊君
            [00:01.80]词：许常德/琼瑶
            [00:03.10]曲：张宇
            [00:20.00]爱到心破碎也别去怪谁
            [00:26.00]就算流干泪心成灰
            [00:32.00]
            [00:35.00]雨蝶 - 李翊君
            [00:36.20]词：许常德/琼瑶
            [00:37.50]曲：张宇
            [00:52.00]我向你飞雨温柔地坠
        """.trimIndent()
        val result = LyricFormatParser.parse(lineTimedLrc)
        assertTrue(result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document
        assertTrue("Expected intro credits marked", doc.lines.take(3).all { it.isCredit && !it.hasWordTiming })
        assertFalse(doc.lines[3].isCredit)
        assertFalse(doc.lines[4].isCredit)
        assertTrue("Expected mid-song credits marked", doc.lines.subList(5, 8).all { it.isCredit && !it.hasWordTiming })
        assertFalse(doc.lines[8].isCredit)

        val singable = com.example.ui.components.filterKaraokeSingableLines(doc.lines)
        val infoResult = com.example.ui.components.computeKaraokeInfoCardsWithCoverage(
            allLines = doc.lines,
            singableLines = singable,
            trackTitle = "雨蝶",
            trackArtist = "李翊君",
        )
        assertEquals("Expected intro + mid-song info cards", 2, infoResult.cards.size)
        assertEquals(0L, infoResult.cards[0].displayStartMs)
        assertTrue(infoResult.cards[0].displayEndMs >= 1_800L)
        assertTrue(infoResult.coveredLineIndices.containsAll(listOf(0, 1, 2, 5, 6, 7)))
    }

    @Test
    fun parseOverlappingWordAndEnhancedLrc_preservesPreviousLineEndMs() {
        val elrc = """
            [00:12.524]<00:12.524>莫斯<00:12.817>科的<00:13.151>夫司<00:13.443>基<00:13.735>爱上<00:14.033>牛肉<00:14.352>面疙<00:14.640>瘩 <00:15.117>
            [00:14.957]<00:14.957>各种<00:15.265>颜色<00:15.557>的皮<00:15.840>肤 <00:16.200>各种<00:16.440>颜色<00:16.737>的头<00:16.999>发 <00:17.484>
            [00:17.331]<00:17.331>嘴里<00:17.643>念的<00:17.942>说的<00:18.243>开始<00:18.534>流行<00:18.826>中国<00:19.092>话 <00:19.742>
            [02:37.994]<02:37.994>我们<02:38.593>说的<02:39.723>话 <02:40.521><02:40.695>让<02:40.987>世界<02:41.605>都认<02:42.237>真<02:42.786>听<02:43.086>话 <02:45.429>
            [02:42.793]<02:42.793>全世<02:43.423>界<02:43.997>都<02:44.614>在学<02:45.831>中国<02:47.005>话 <02:47.561>
        """.trimIndent()

        val result = LyricFormatParser.parse(elrc)
        assertTrue(result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document
        assertEquals(5, doc.lines.size)

        // Line 0 keeps full endMs 15_117 even though line 1 starts at 14_957
        assertEquals(15_117L, doc.lines[0].endMs)
        assertEquals(15_117L, doc.lines[0].segments.last().endMs)
        assertEquals(listOf(0, 1), doc.findActiveLineIndices(15_000L))

        // Line 1 keeps full endMs 17_484 even though line 2 starts at 17_331
        assertEquals(17_484L, doc.lines[1].endMs)
        assertEquals(17_484L, doc.lines[1].segments.last().endMs)
        assertEquals(listOf(1, 2), doc.findActiveLineIndices(17_400L))

        // Large overlap: line 3 ends at 165_429 while line 4 begins at 162_793
        assertEquals(165_429L, doc.lines[3].endMs)
        assertEquals(163_086L, doc.lines[3].segments.last().startMs)
        assertEquals(165_429L, doc.lines[3].segments.last().endMs)
        assertEquals(listOf(3, 4), doc.findActiveLineIndices(163_500L))

        // Inline word-by-word LRC overlap behaves the same
        val wordLrc = """
            [00:10.000]你[00:10.500]好[00:12.000]
            [00:11.200]世[00:11.700]界[00:12.500]
        """.trimIndent()
        val wordDoc = (LyricFormatParser.parse(wordLrc) as TtmlParseResult.Success).document
        assertEquals(12_000L, wordDoc.lines[0].endMs)
        assertEquals(listOf(0, 1), wordDoc.findActiveLineIndices(11_500L))
    }
}
