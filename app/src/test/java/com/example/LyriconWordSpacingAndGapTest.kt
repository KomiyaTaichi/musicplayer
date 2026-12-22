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
}
