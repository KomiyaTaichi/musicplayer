package com.example

import com.example.data.SampleCatalog
import com.example.model.RubyPosition
import com.example.model.TtmlParseResult
import com.example.parser.TtmlParser
import com.example.parser.TtmlTimeParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TtmlParserTest {

    @Test
    fun parseTimeExpressions_supportsClockOffsetFrameAndTicks() {
        assertEquals(12_345L, TtmlTimeParser.parseToMillis("00:00:12.345"))
        assertEquals(75_500L, TtmlTimeParser.parseToMillis("01:15.5"))
        assertEquals(3_250L, TtmlTimeParser.parseToMillis("3.25s"))
        assertEquals(450L, TtmlTimeParser.parseToMillis("450ms"))
        assertEquals(90_000L, TtmlTimeParser.parseToMillis("1.5m"))
        assertEquals(1_000L, TtmlTimeParser.parseToMillis("30f", frameRate = 30.0))
        assertEquals(2_000L, TtmlTimeParser.parseToMillis("2000t", tickRate = 1000.0))
    }

    @Test
    fun parseTtml2RubyContainer_extractsJapaneseFuriganaAndWordTiming() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:tts="http://www.w3.org/ns/ttml#styling"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                xml:lang="ja">
              <head>
                <metadata>
                  <ttm:title>Tokyo Rain</ttm:title>
                  <ttm:agent type="person" xml:id="v1"><ttm:name>Mina</ttm:name></ttm:agent>
                </metadata>
              </head>
              <body dur="00:10.000">
                <div itunes:songPart="Chorus">
                  <p begin="00:01.000" end="00:05.000" ttm:agent="v1">
                    <span tts:ruby="container" begin="00:01.000" end="00:03.000">
                      <span tts:ruby="base">東京</span>
                      <span tts:ruby="text">とうきょう</span>
                    </span>
                    <span begin="00:03.000" end="00:03.800">の</span>
                    <span tts:ruby="container" begin="00:03.800" end="00:05.000">
                      <span tts:ruby="base">雨</span>
                      <span tts:ruby="text" tts:rubyPosition="after">あめ</span>
                    </span>
                    <span ttm:role="x-translation">Rain in Tokyo</span>
                    <span ttm:role="x-roman">Toukyou no ame</span>
                    <span ttm:role="x-bg" begin="00:04.000" end="00:05.000">oh oh</span>
                  </p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue(result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document

        assertEquals("Tokyo Rain", doc.metadata.title)
        assertEquals(1, doc.lines.size)
        assertEquals(2, doc.totalRubyAnnotations)

        val line = doc.lines.first()
        assertEquals("Chorus", line.songPart)
        assertEquals("Rain in Tokyo", line.translation)
        assertEquals("Toukyou no ame", line.romanization)
        assertEquals("東京の雨", line.plainText)
        assertEquals("東京(とうきょう)の雨(あめ)", line.rubyAnnotatedText)
        assertEquals("oh oh", line.backgroundSegments.joinToString("") { it.text })

        val tokyo = line.segments.first { it.text == "東京" }
        assertEquals("とうきょう", tokyo.ruby)
        assertEquals(1_000L, tokyo.startMs)
        assertEquals(3_000L, tokyo.endMs)
        assertEquals(RubyPosition.OVER, tokyo.rubyPosition)

        val rain = line.segments.first { it.text == "雨" }
        assertEquals("あめ", rain.ruby)
        assertEquals(RubyPosition.UNDER, rain.rubyPosition)
    }

    @Test
    fun parseZhuyinAndHtmlRubyFallbacks_alignsBaseWithReading() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:tts="http://www.w3.org/ns/ttml#styling">
              <body>
                <div>
                  <p begin="00:00.000" end="00:04.000">
                    <span tts:ruby="base">燈</span><span tts:ruby="text">ㄉㄥ</span>
                    <ruby><rb>火</rb><rt>ㄏㄨㄛˇ</rt></ruby>
                  </p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue(result is TtmlParseResult.Success)
        val line = (result as TtmlParseResult.Success).document.lines.first()
        val rubySegs = line.segments.filter { it.hasRuby }
        assertEquals(2, rubySegs.size)
        assertEquals("燈", rubySegs[0].text)
        assertEquals("ㄉㄥ", rubySegs[0].ruby)
        assertEquals("火", rubySegs[1].text)
        assertEquals("ㄏㄨㄛˇ", rubySegs[1].ruby)
    }

    @Test
    fun parseSampleCatalog_allTracksValidWithRubyAnnotations() {
        SampleCatalog.tracks.forEach { track ->
            assertNotNull("Track ${track.id} missing TTML", track.ttmlXml)
            val result = TtmlParser.parse(track.ttmlXml!!)
            assertTrue("Failed parsing ${track.id}: $result", result is TtmlParseResult.Success)
            val doc = (result as TtmlParseResult.Success).document
            assertTrue("Track ${track.id} has no lines", doc.lines.isNotEmpty())
            assertTrue("Track ${track.id} has no ruby", doc.totalRubyAnnotations > 0)
        }
    }

    @Test
    fun parseMalformedXml_returnsErrorGracefully() {
        val badResult = TtmlParser.parse("<tt><body><p>unclosed")
        assertTrue(badResult is TtmlParseResult.Error)

        val emptyResult = TtmlParser.parse("   ")
        assertTrue(emptyResult is TtmlParseResult.Error)
    }
}
