package com.example

import com.example.lyricon.LyriconBridge
import com.example.model.TtmlParseResult
import com.example.parser.TtmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyriconWordSpacingAndGapTest {

    @Test
    fun ttmlWhitespaceAndLyriconWords_preserveExactSpacePositionsAndMonotonicTiming() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <body>
                <div begin="0:16.147" end="0:17.866">
                  <p begin="0:16.147" end="0:17.866" itunes:key="L4">
                    <span begin="0:16.147" end="0:16.291">Lie</span><span begin="0:16.291" end="0:16.340">,</span> <span begin="0:16.340" end="0:16.730">Lie</span><span begin="0:16.730" end="0:16.861">,</span> <span begin="0:16.861" end="0:17.389">Lie</span><span begin="0:17.389" end="0:17.866">,</span>
                  </p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val parsed = TtmlParser.parse(xml)
        assertTrue(parsed is TtmlParseResult.Success)
        val line = (parsed as TtmlParseResult.Success).document.lines.first()

        // Space segments in TtmlParser must NOT revert to lineStartMs (16147)
        val spaceSegs = line.segments.filter { it.isWhitespace }
        assertEquals(2, spaceSegs.size)
        assertEquals(16_340L, spaceSegs[0].startMs)
        assertEquals(16_861L, spaceSegs[1].startMs)

        // LyriconBridge word builder must attach spaces to preceding words with strictly monotonic begin times
        val words = LyriconBridge.buildMonotonicLyricWords(line)
        assertEquals("Lie, Lie, Lie,", words.joinToString("") { it.text.orEmpty() })
        assertTrue(words.none { it.text.isNullOrBlank() })
        for (i in 1 until words.size) {
            assertTrue(
                "Expected monotonic begin at $i: ${words[i - 1].begin} <= ${words[i].begin}",
                words[i - 1].begin <= words[i].begin,
            )
        }
    }

    @Test
    fun findActiveGap_detectsIntroAndInterludeGapsAtLeast5Seconds() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml">
              <body>
                <div>
                  <p begin="0:06.000" end="0:08.000">Intro after 6s</p>
                  <p begin="0:11.000" end="0:13.000">Short 3s gap before this</p>
                  <p begin="0:20.000" end="0:22.000">Long 7s gap before this</p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val doc = (TtmlParser.parse(xml) as TtmlParseResult.Success).document

        // Intro gap: 0..6000 (6s >= 5s)
        val introGap = doc.findActiveGap(1_500L)
        assertNotNull(introGap)
        assertEquals(0, introGap!!.nextLineIndex)
        assertEquals(5, introGap.remainingSeconds(1_500L))
        assertEquals("••• 5s", LyriconBridge.formatCountdownLabel(introGap.remainingSeconds(1_500L)))

        // During line 0
        assertNull(doc.findActiveGap(6_500L))

        // Short 3s gap (8000..11000) must NOT show countdown
        assertNull(doc.findActiveGap(9_500L))

        // Long 7s gap (13000..20000) MUST show countdown
        val midGap = doc.findActiveGap(15_200L)
        assertNotNull(midGap)
        assertEquals(2, midGap!!.nextLineIndex)
        assertEquals(13_000L, midGap.startMs)
        assertEquals(20_000L, midGap.endMs)
        assertEquals(5, midGap.remainingSeconds(15_200L))
    }

    @Test
    fun lineByLineLyrics_doNotExposeWordTimingOrLyriconWords() {
        val ttmlLineOnly = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:tts="http://www.w3.org/ns/ttml#styling">
              <body>
                <div>
                  <p begin="0:05.000" end="0:10.000">
                    <span tts:ruby="base">燈</span><span tts:ruby="text">ㄉㄥ</span>
                    <ruby><rb>火</rb><rt>ㄏㄨㄛˇ</rt></ruby>
                  </p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val ttmlDoc = (TtmlParser.parse(ttmlLineOnly) as TtmlParseResult.Success).document
        val ttmlLine = ttmlDoc.lines.first()
        org.junit.Assert.assertFalse("Line-only TTML with ruby must not synthesize word timing", ttmlLine.hasWordTiming)
        assertTrue(LyriconBridge.buildLyricWordsForLine(ttmlLine, wordByWordEnabled = true).isEmpty())

        val lrcLineOnly = "[00:05.00]Simple line lyric\n[00:10.00]Second line"
        val lrcDoc = (com.example.parser.LrcParser.parse(lrcLineOnly) as TtmlParseResult.Success).document
        val lrcLine = lrcDoc.lines.first()
        org.junit.Assert.assertFalse("Standard LRC line must not have word timing", lrcLine.hasWordTiming)
        assertTrue(LyriconBridge.buildLyricWordsForLine(lrcLine, wordByWordEnabled = true).isEmpty())
    }

    @Test
    fun wordTimedDocument_singleSpanCreditsAndLyrics_promoteToWordSweepWithoutBreakingInfoCards() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"><ttm:name type="full">ソナーポケット</ttm:name></ttm:agent>
                  <ttm:agent type="other" xml:id="v2"/>
                </metadata>
              </head>
              <body>
                <div begin="0:00.172" end="0:13.041">
                  <p begin="0:00.172" end="0:00.368" itunes:key="L1" ttm:agent="v2"><span begin="0:00.172" end="0:00.368">ネバギバ! - ソナーポケット</span></p>
                  <p begin="0:00.368" end="0:00.592" itunes:key="L2" ttm:agent="v2"><span begin="0:00.368" end="0:00.592">TVアニメ「デジモンクロスウォーズ」OPテーマ</span></p>
                  <p begin="0:00.592" end="0:00.806" itunes:key="L3" ttm:agent="v2"><span begin="0:00.592" end="0:00.806">作詞：ソナーポケット</span></p>
                  <p begin="0:00.806" end="0:01.029" itunes:key="L4" ttm:agent="v2"><span begin="0:00.806" end="0:01.029">作曲：ソナーポケット・木之下慶行</span></p>
                  <p begin="0:01.029" end="0:01.130" itunes:key="L5" ttm:agent="v2"><span begin="0:01.029" end="0:01.130">編曲：木之下慶行</span></p>
                  <p begin="0:06.564" end="0:07.785" itunes:key="L6" ttm:agent="v1"><span begin="0:06.564" end="0:06.665">タ</span><span begin="0:06.665" end="0:06.875">フ</span><span begin="0:06.875" end="0:07.078">な</span><span begin="0:07.078" end="0:07.481">ハー</span><span begin="0:07.481" end="0:07.785">ト!</span></p>
                  <p begin="0:07.785" end="0:09.788" itunes:key="L7" ttm:agent="v1"><span begin="0:07.785" end="0:09.788">何度でも戦うと</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val doc = (TtmlParser.parse(xml) as TtmlParseResult.Success).document
        assertTrue(doc.hasWordTiming)
        org.junit.Assert.assertFalse(doc.hasMultipleSoloArtists)
        val credits = doc.lines.take(5)
        assertTrue(credits.all { it.isCredit && !it.hasWordTiming && it.segments.size == 1 && it.isRightAligned && !it.isCentered && it.agentId == "v2" })
        assertTrue(!doc.lines[5].isCredit && doc.lines[5].hasWordTiming && !doc.lines[5].isRightAligned)
        assertTrue(!doc.lines[6].isCredit)

        // Karaoke info card still detects L1..L5 cleanly
        val singable = com.example.ui.components.filterKaraokeSingableLines(doc.lines)
        val infoResult = com.example.ui.components.computeKaraokeInfoCardsWithCoverage(
            allLines = doc.lines,
            singableLines = singable,
            trackTitle = "ネバギバ!",
            trackArtist = "ソナーポケット",
            metadataTitle = doc.metadata.title,
            metadataArtist = doc.metadata.artist,
        )
        assertTrue(infoResult.cards.isNotEmpty())
        assertTrue((0..4).all { it in infoResult.coveredLineIndices })

        // Karaoke display promotion applies to single-span non-credit lyrics too
        val ktvDisplay = com.example.ui.components.resolveKaraokeDisplayLines(
            allLines = doc.lines,
            singableLines = singable,
            coveredLineIndices = infoResult.coveredLineIndices,
        )
        assertEquals(2, ktvDisplay.size)
        assertTrue(ktvDisplay.all { it.hasWordTiming })

        // Lyricon emits monotonic synthesized words for L1 (credit) while preserving alignment/timing
        val richLines = LyriconBridge.buildRichLyricLinesWithCountdowns(
            document = doc,
            config = com.example.model.LyricStyleConfig(lyriconWordByWord = true),
        )
        val l1Rich = richLines.first { it.text == "ネバギバ! - ソナーポケット" }
        assertTrue(l1Rich.isAlignedRight)
        assertEquals(172L, l1Rich.begin)
        assertEquals(368L, l1Rich.end)
        assertTrue("Expected synthesized multi-word sweep for L1 credit", l1Rich.words.orEmpty().size > 1)
        assertEquals("ネバギバ! - ソナーポケット", l1Rich.words.orEmpty().joinToString("") { it.text.orEmpty() })
        val l1Words = l1Rich.words.orEmpty()
        for (i in 1 until l1Words.size) {
            assertTrue(l1Words[i - 1].begin <= l1Words[i].begin)
        }

        val l7Rich = richLines.first { it.text == "何度でも戦うと" }
        assertTrue("Expected synthesized multi-word sweep for single-span L7", l7Rich.words.orEmpty().size > 1)
        assertEquals("何度でも戦うと", l7Rich.words.orEmpty().joinToString("") { it.text.orEmpty() })
        val l7Words = l7Rich.words.orEmpty()
        for (i in 1 until l7Words.size) {
            assertTrue(l7Words[i - 1].begin <= l7Words[i].begin)
        }

        // Also verify a mixed document WITHOUT itunes:timing="Word" where L2 is a genuinely
        // un-word-timed single-span non-credit lyric line alongside a word-timed L1.
        val mixedXml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml">
              <body>
                <div>
                  <p begin="0:01.000" end="0:03.000"><span begin="0:01.000" end="0:01.800">タフ</span><span begin="0:01.800" end="0:03.000">なハート</span></p>
                  <p begin="0:03.500" end="0:05.500">何度でも戦うと</p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        val mixedDoc = (TtmlParser.parse(mixedXml) as TtmlParseResult.Success).document
        assertTrue(mixedDoc.hasWordTiming)
        assertTrue(mixedDoc.lines[0].hasWordTiming)
        assertTrue(!mixedDoc.lines[1].isCredit && !mixedDoc.lines[1].hasWordTiming)

        val mixedKtv = com.example.ui.components.resolveKaraokeDisplayLines(
            allLines = mixedDoc.lines,
            singableLines = mixedDoc.lines,
            coveredLineIndices = emptySet(),
        )
        assertTrue(mixedKtv.all { it.hasWordTiming })

        val mixedRich = LyriconBridge.buildRichLyricLinesWithCountdowns(
            document = mixedDoc,
            config = com.example.model.LyricStyleConfig(lyriconWordByWord = true),
        )
        val l2Rich = mixedRich.first { it.text == "何度でも戦うと" }
        assertTrue("Expected synthesized multi-word sweep for single-span lyric L2", l2Rich.words.orEmpty().size > 1)
        assertEquals("何度でも戦うと", l2Rich.words.orEmpty().joinToString("") { it.text.orEmpty() })
        val l2Words = l2Rich.words.orEmpty()
        for (i in 1 until l2Words.size) {
            assertTrue(l2Words[i - 1].begin <= l2Words[i].begin)
        }
    }

    @Test
    fun firstLineSyncHelpers_forceSeekOnSongPushAndPreserveLineEndings() {
        // Duration must cover the final lyric timestamp even when metadata duration is still 0
        val line = io.github.proify.lyricon.lyric.model.RichLyricLine(
            begin = 0L,
            end = 185_000L,
            duration = 185_000L,
            isAlignedRight = false,
            metadata = null,
            text = "First line",
            words = emptyList(),
            secondary = null,
            secondaryWords = emptyList(),
            translation = null,
            translationWords = emptyList(),
            roma = null,
        )
        assertEquals(185_000L, LyriconBridge.resolveSongDurationMs(trackDurationMs = 0L, richLines = listOf(line)))
        assertEquals(200_000L, LyriconBridge.resolveSongDurationMs(trackDurationMs = 200_000L, richLines = listOf(line)))
        assertEquals(1L, LyriconBridge.resolveSongDurationMs(trackDurationMs = 0L, richLines = emptyList()))

        // Force seek must trigger on song push, pending track-switch seek, OR first real lyric line
        assertTrue(
            LyriconBridge.shouldForceSeekOnPlaybackPush(
                songPushed = true,
                resumed = false,
                exitedGap = false,
                offsetChanged = false,
                pendingForceSeek = false,
                isFirstRealLineForTrack = false,
            )
        )
        assertTrue(
            LyriconBridge.shouldForceSeekOnPlaybackPush(
                songPushed = false,
                resumed = false,
                exitedGap = false,
                offsetChanged = false,
                pendingForceSeek = true,
                isFirstRealLineForTrack = false,
            )
        )
        assertTrue(
            LyriconBridge.shouldForceSeekOnPlaybackPush(
                songPushed = false,
                resumed = false,
                exitedGap = false,
                offsetChanged = false,
                pendingForceSeek = false,
                isFirstRealLineForTrack = true,
            )
        )
        org.junit.Assert.assertFalse(
            LyriconBridge.shouldForceSeekOnPlaybackPush(
                songPushed = false,
                resumed = false,
                exitedGap = false,
                offsetChanged = false,
                pendingForceSeek = false,
                isFirstRealLineForTrack = false,
            )
        )
    }

    @Test
    fun buildRichLyricLines_usesSongTitlePlaceholderForAnyIntroAndPreservesInterludeCountdown() {
        val shortIntroXml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml">
              <body>
                <div>
                  <p begin="0:01.800" end="0:04.000">First line</p>
                  <p begin="0:10.000" end="0:12.000">After 6s gap</p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        val shortDoc = (TtmlParser.parse(shortIntroXml) as TtmlParseResult.Success).document
        val shortRich = LyriconBridge.buildRichLyricLinesWithCountdowns(
            document = shortDoc,
            config = com.example.model.LyricStyleConfig(lyriconWordByWord = false),
            songTitle = "My Song",
        )
        assertEquals("My Song", shortRich.first().text)
        assertEquals(0L, shortRich.first().begin)
        assertEquals(1_800L, shortRich.first().end)
        assertTrue(shortRich.any { it.text == "••• 6s" && it.begin == 4_000L })

        val longIntroXml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml">
              <body>
                <div>
                  <p begin="0:06.500" end="0:09.000">First line</p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        val longDoc = (TtmlParser.parse(longIntroXml) as TtmlParseResult.Success).document
        val longRich = LyriconBridge.buildRichLyricLinesWithCountdowns(
            document = longDoc,
            config = com.example.model.LyricStyleConfig(lyriconWordByWord = false),
            songTitle = "Opening Title",
        )
        assertEquals(2, longRich.size)
        assertEquals("Opening Title", longRich[0].text)
        assertEquals(0L, longRich[0].begin)
        assertEquals(6_500L, longRich[0].end)
        assertEquals("First line", longRich[1].text)

        val zeroStartXml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml">
              <body>
                <div>
                  <p begin="0:00.000" end="0:03.000">Immediate line</p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        val zeroDoc = (TtmlParser.parse(zeroStartXml) as TtmlParseResult.Success).document
        val zeroRich = LyriconBridge.buildRichLyricLinesWithCountdowns(
            document = zeroDoc,
            config = com.example.model.LyricStyleConfig(lyriconWordByWord = false),
            songTitle = "No Placeholder Needed",
        )
        assertEquals(1, zeroRich.size)
        assertEquals("Immediate line", zeroRich[0].text)
    }

    @Test
    fun buildRichLyricLines_pushesHarmonySecondaryTextWordsExtendedEndAndTranslation() {
        val leadSegs = listOf(
            com.example.model.LyricSegment("夢", 1_000L, 1_500L, ruby = "ゆめ"),
            com.example.model.LyricSegment("の中", 1_500L, 3_000L),
        )
        val bgSegs = listOf(
            com.example.model.LyricSegment("響", 2_200L, 2_900L, ruby = "ひび"),
            com.example.model.LyricSegment("いて", 2_900L, 4_200L),
        )
        val harmonyLine = com.example.model.LyricLine(
            index = 0,
            startMs = 1_000L,
            endMs = 3_000L,
            segments = leadSegs,
            translation = "在夢裡",
            backgroundSegments = bgSegs,
            backgroundTranslation = "迴響著",
            isWordTimed = true,
        )
        val bgOnlyLine = com.example.model.LyricLine(
            index = 1,
            startMs = 5_000L,
            endMs = 6_500L,
            segments = emptyList(),
            backgroundSegments = listOf(
                com.example.model.LyricSegment("Whoa", 5_000L, 6_500L),
            ),
            backgroundTranslation = "喔",
            isBackground = true,
            isWordTimed = true,
        )
        val doc = com.example.model.TtmlDocument(
            metadata = com.example.model.TtmlMetadata(title = "Harmony Test"),
            lines = listOf(harmonyLine, bgOnlyLine),
        )

        val richWithRuby = LyriconBridge.buildRichLyricLinesWithCountdowns(
            document = doc,
            config = com.example.model.LyricStyleConfig(
                lyriconWordByWord = true,
                lyriconPushRuby = true,
                lyriconPushTranslation = true,
            ),
        )
        assertEquals(3, richWithRuby.size)
        // Before harmony starts (1000..2200), secondary must be null so Lyricon displays main translation
        val preHarmony = richWithRuby[0]
        assertEquals(1_000L, preHarmony.begin)
        assertEquals(2_200L, preHarmony.end)
        assertEquals(1_200L, preHarmony.duration)
        assertEquals("夢(ゆめ)の中", preHarmony.text)
        assertNull(preHarmony.secondary)
        assertTrue(preHarmony.secondaryWords.isNullOrEmpty())
        assertEquals("在夢裡", preHarmony.translation)

        // Once harmony starts (2200..4200), secondary harmony and combined translation appear
        val duringHarmony = richWithRuby[1]
        assertEquals(2_200L, duringHarmony.begin)
        assertEquals(4_200L, duringHarmony.end)
        assertEquals(2_000L, duringHarmony.duration)
        assertEquals("夢(ゆめ)の中", duringHarmony.text)
        assertEquals("響(ひび)いて", duringHarmony.secondary)
        assertEquals("在夢裡 (迴響著)", duringHarmony.translation)
        val secWords = duringHarmony.secondaryWords.orEmpty()
        assertEquals(2, secWords.size)
        assertEquals("響(ひび)", secWords[0].text)
        assertEquals(2_200L, secWords[0].begin)
        assertEquals("いて", secWords[1].text)
        assertEquals(4_200L, secWords[1].end)

        // Background-only line promotes harmony into primary text so Lyricon never drops it
        val second = richWithRuby[2]
        assertEquals("Whoa", second.text)
        assertNull(second.secondary)
        assertEquals("喔", second.translation)

        // With translation disabled, no split is needed and secondary harmony text is pushed right away
        val richNoTrans = LyriconBridge.buildRichLyricLinesWithCountdowns(
            document = doc,
            config = com.example.model.LyricStyleConfig(
                lyriconWordByWord = false,
                lyriconPushRuby = false,
                lyriconPushTranslation = false,
            ),
        )
        assertEquals(2, richNoTrans.size)
        assertEquals("夢の中", richNoTrans[0].text)
        assertEquals("響いて", richNoTrans[0].secondary)
        assertTrue(richNoTrans[0].secondaryWords.isNullOrEmpty())
        assertNull(richNoTrans[0].translation)
        assertEquals("夢の中 (響いて)", LyriconBridge.formatLinePreviewText(harmonyLine, includeRuby = false))

        // Harmony without its own translation, starting after main lyric: main translation stays visible before harmony
        val mainOnlyTransLine = harmonyLine.copy(backgroundTranslation = null)
        val mainOnlyDoc = com.example.model.TtmlDocument(
            metadata = com.example.model.TtmlMetadata(title = "Main Only Trans"),
            lines = listOf(mainOnlyTransLine),
        )
        val mainOnlyRich = LyriconBridge.buildRichLyricLinesWithCountdowns(
            document = mainOnlyDoc,
            config = com.example.model.LyricStyleConfig(
                lyriconWordByWord = true,
                lyriconPushTranslation = true,
            ),
        )
        assertEquals(2, mainOnlyRich.size)
        assertEquals(1_000L, mainOnlyRich[0].begin)
        assertEquals(2_200L, mainOnlyRich[0].end)
        assertNull(mainOnlyRich[0].secondary)
        assertEquals("在夢裡", mainOnlyRich[0].translation)
        assertEquals(2_200L, mainOnlyRich[1].begin)
        assertEquals(4_200L, mainOnlyRich[1].end)
        assertEquals("響いて", mainOnlyRich[1].secondary)
        assertEquals("在夢裡", mainOnlyRich[1].translation)
    }

    @Test
    fun buildRichLyricLines_harmonyStartingWithMainLine_doesNotEmitEmptyPreHarmonySegment() {
        val simultaneousLine = com.example.model.LyricLine(
            index = 0,
            startMs = 2_000L,
            endMs = 4_000L,
            segments = listOf(com.example.model.LyricSegment("Hello", 2_000L, 4_000L)),
            translation = "你好",
            backgroundSegments = listOf(com.example.model.LyricSegment("Ooh", 2_000L, 4_500L)),
            backgroundTranslation = null,
            isWordTimed = true,
        )
        val doc = com.example.model.TtmlDocument(
            metadata = com.example.model.TtmlMetadata(title = "Simultaneous"),
            lines = listOf(simultaneousLine),
        )
        val rich = LyriconBridge.buildRichLyricLinesWithCountdowns(
            document = doc,
            config = com.example.model.LyricStyleConfig(lyriconWordByWord = true, lyriconPushTranslation = true),
            songTitle = "",
        )
        assertEquals(1, rich.size)
        assertEquals(2_000L, rich[0].begin)
        assertEquals(4_500L, rich[0].end)
        assertEquals("Ooh", rich[0].secondary)
        assertEquals("你好", rich[0].translation)
    }
}
