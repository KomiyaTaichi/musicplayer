package com.example

import com.example.model.RubyPosition
import com.example.model.TtmlParseResult
import com.example.parser.TtmlParser
import com.example.parser.TtmlTimeParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    fun parseAppleMusicITunesMetadata_extractsTranslationsAndAlignedRubyTransliterations() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:tts="http://www.w3.org/ns/ttml#styling"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"><ttm:name type="full">大黒摩季</ttm:name></ttm:agent>
                  <iTunesMetadata xmlns="http://music.apple.com/lyric-ttml-internal">
                    <translations>
                      <translation type="subtitle" xml:lang="zh-Hans">
                        <text for="L4">謊言, 偽證, 假象, 虛飾,</text>
                        <text for="L6">若是甜美的謊言 我願隨你步入迷局</text>
                        <text for="L7">真相總是悲切而刺痛 所以啊 Oh～</text>
                        <text for="L14">身披光芒 卻在黑暗中顫慄 宛如銀幕上的明星</text>
                      </translation>
                    </translations>
                    <transliterations>
                      <transliteration xml:lang="en-Latn">
                        <text for="L4">
                          <span begin="0:16.147" end="0:16.291" xmlns="http://www.w3.org/ns/ttml">ライ</span>
                          <span begin="0:16.340" end="0:16.730" xmlns="http://www.w3.org/ns/ttml">ライ</span>
                        </text>
                        <text for="L6">
                          <span begin="0:19.895" end="0:20.410" xmlns="http://www.w3.org/ns/ttml">あま</span>
                          <span begin="0:20.612" end="0:21.111" xmlns="http://www.w3.org/ns/ttml">うそ</span>
                        </text>
                        <text for="L7">
                          <span begin="0:23.942" end="0:24.351" xmlns="http://www.w3.org/ns/ttml">しん</span>
                          <span begin="0:24.351" end="0:24.652" xmlns="http://www.w3.org/ns/ttml">じつ</span>
                          <span begin="0:29.568" end="0:29.634" xmlns="http://www.w3.org/ns/ttml">だ</span>
                          <span begin="0:29.668" end="0:29.822" xmlns="http://www.w3.org/ns/ttml">か</span>
                          <span begin="0:29.901" end="0:31.010" xmlns="http://www.w3.org/ns/ttml">ら</span>
                          <span begin="0:31.306" end="0:31.694" xmlns="http://www.w3.org/ns/ttml">オー</span>
                        </text>
                        <text for="L14">
                          <span begin="0:59.531" end="0:59.962" xmlns="http://www.w3.org/ns/ttml">ひかり</span>
                          <span begin="1:03.556" end="1:03.757" xmlns="http://www.w3.org/ns/ttml">ぎん</span>
                          <span begin="1:03.757" end="1:04.083" xmlns="http://www.w3.org/ns/ttml">まく</span>
                        </text>
                      </transliteration>
                    </transliterations>
                  </iTunesMetadata>
                </metadata>
              </head>
              <body>
                <div begin="0:16.147" end="1:05.809">
                  <p begin="0:16.147" end="0:17.866" itunes:key="L4" ttm:agent="v1"><span begin="0:16.147" end="0:16.291">Lie</span><span begin="0:16.291" end="0:16.340">,</span> <span begin="0:16.340" end="0:16.730">Lie</span><span begin="0:16.730" end="0:16.861">,</span></p>
                  <p begin="0:19.895" end="0:23.232" itunes:key="L6" ttm:agent="v1"><span begin="0:19.895" end="0:20.410">甘</span><span begin="0:20.410" end="0:20.612">い</span><span begin="0:20.612" end="0:21.111">嘘</span><span begin="0:21.495" end="0:22.734">ならついてい</span><span begin="0:22.734" end="0:23.232">て</span></p>
                  <p begin="0:23.942" end="0:31.888" itunes:key="L7" ttm:agent="v1"><span begin="0:23.942" end="0:24.351">真</span><span begin="0:24.351" end="0:24.652">実</span> <span begin="0:29.568" end="0:29.634">DA</span><span begin="0:29.634" end="0:29.668">･</span><span begin="0:29.668" end="0:29.822">KA</span><span begin="0:29.822" end="0:29.901">･</span><span begin="0:29.901" end="0:31.010">RA</span> <span begin="0:31.306" end="0:31.694">Oh</span><span begin="0:31.694" end="0:31.888">〜</span></p>
                  <p begin="0:59.531" end="1:05.809" itunes:key="L14" ttm:agent="v1"><span begin="0:59.531" end="0:59.962">光</span><span begin="0:59.962" end="1:00.176">を</span> <span begin="1:03.556" end="1:03.757">銀</span><span begin="1:03.757" end="1:04.083">幕</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document

        assertEquals(4, doc.lines.size)
        assertTrue("Expected translations", doc.hasTranslations)

        val l4 = doc.lines[0]
        assertEquals("謊言, 偽證, 假象, 虛飾,", l4.translation)
        assertEquals("ライ", l4.segments.first { it.text == "Lie" }.ruby)

        val l6 = doc.lines[1]
        assertEquals("若是甜美的謊言 我願隨你步入迷局", l6.translation)
        assertEquals("あま", l6.segments.first { it.text == "甘" }.ruby)
        assertEquals("うそ", l6.segments.first { it.text == "嘘" }.ruby)

        val l7 = doc.lines[2]
        assertEquals("真相總是悲切而刺痛 所以啊 Oh～", l7.translation)
        assertEquals("しん", l7.segments.first { it.text == "真" }.ruby)
        assertEquals("じつ", l7.segments.first { it.text == "実" }.ruby)
        assertEquals("だ", l7.segments.first { it.text == "DA" }.ruby)
        assertEquals("か", l7.segments.first { it.text == "KA" }.ruby)
        assertEquals("ら", l7.segments.first { it.text == "RA" }.ruby)
        assertEquals("オー", l7.segments.first { it.text == "Oh" }.ruby)

        val l14 = doc.lines[3]
        assertEquals("身披光芒 卻在黑暗中顫慄 宛如銀幕上的明星", l14.translation)
        assertEquals("ひかり", l14.segments.first { it.text == "光" }.ruby)
        assertEquals("ぎん", l14.segments.first { it.text == "銀" }.ruby)
        assertEquals("まく", l14.segments.first { it.text == "幕" }.ruby)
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
        assertEquals("東京(とうきょう)の雨(あめ)", line.rubyAnnotatedText)
        assertEquals(RubyPosition.UNDER, line.segments.first { it.text == "雨" }.rubyPosition)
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
        val rubySegs = (result as TtmlParseResult.Success).document.lines.first().segments.filter { it.hasRuby }
        assertEquals(2, rubySegs.size)
        assertEquals("ㄉㄥ", rubySegs[0].ruby)
        assertEquals("ㄏㄨㄛˇ", rubySegs[1].ruby)
    }

    @Test
    fun parseChorusAndDuetAgents_centersChorusAndRightAlignsSecondSolo() {
        val xml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"><ttm:name>Sora</ttm:name></ttm:agent>
                  <ttm:agent type="person" xml:id="v2"><ttm:name>Kael</ttm:name></ttm:agent>
                  <ttm:agent type="group" xml:id="g1"><ttm:name>Ensemble</ttm:name></ttm:agent>
                  <ttm:agent type="person" xml:id="v3"><ttm:name>Chorus</ttm:name></ttm:agent>
                </metadata>
              </head>
              <body>
                <div>
                  <p begin="00:00.000" end="00:03.000" ttm:agent="v1">Solo A</p>
                  <p begin="00:03.000" end="00:06.000" ttm:agent="v2">Solo B</p>
                  <p begin="00:06.000" end="00:09.000" ttm:agent="g1">Group line</p>
                  <p begin="00:09.000" end="00:12.000" ttm:agent="v3">Chorus line</p>
                  <p begin="00:12.000" end="00:15.000" ttm:agent="v1000">All together</p>
                  <p begin="00:15.000" end="00:18.000" ttm:agent="v1 v2">Duet line</p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue(result is TtmlParseResult.Success)
        val lines = (result as TtmlParseResult.Success).document.lines
        assertEquals(6, lines.size)

        // Solo A (primary) -> left (default)
        assertTrue(!lines[0].isCentered && !lines[0].isRightAligned)
        // Solo B (secondary person) -> right
        assertTrue(!lines[1].isCentered && lines[1].isRightAligned)
        // type="group" -> centered
        assertTrue(lines[2].isCentered && !lines[2].isRightAligned)
        // name="Chorus" -> centered
        assertTrue(lines[3].isCentered && !lines[3].isRightAligned)
        // standard Apple Music/AMLL v1000 -> centered
        assertTrue(lines[4].isCentered && !lines[4].isRightAligned)
        // space-separated multi-agent "v1 v2" -> centered
        assertTrue(lines[5].isCentered && !lines[5].isRightAligned)
    }

    @Test
    fun parseAlternatingThreeArtists_flipsSideOnEverySwitchAndKeepsChorusCentered() {
        val xml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"><ttm:name>A</ttm:name></ttm:agent>
                  <ttm:agent type="person" xml:id="v2"><ttm:name>B</ttm:name></ttm:agent>
                  <ttm:agent type="person" xml:id="v3"><ttm:name>C</ttm:name></ttm:agent>
                  <ttm:agent type="group" xml:id="g1"><ttm:name>All</ttm:name></ttm:agent>
                </metadata>
              </head>
              <body>
                <div>
                  <p begin="00:00.000" end="00:02.000" ttm:agent="v1">A1</p>
                  <p begin="00:02.000" end="00:04.000" ttm:agent="v1">A2</p>
                  <p begin="00:04.000" end="00:06.000" ttm:agent="v2">B1</p>
                  <p begin="00:06.000" end="00:08.000" ttm:agent="v3">C1</p>
                  <p begin="00:08.000" end="00:10.000" ttm:agent="v1">A3</p>
                  <p begin="00:10.000" end="00:12.000" ttm:agent="g1">Chorus</p>
                  <p begin="00:12.000" end="00:14.000" ttm:agent="v2">B2</p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue(result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document
        assertTrue(doc.hasMultipleSoloArtists)
        val lines = doc.lines
        assertEquals(7, lines.size)

        // A -> Left, A -> Left
        assertTrue(!lines[0].isCentered && !lines[0].isRightAligned)
        assertTrue(!lines[1].isCentered && !lines[1].isRightAligned)
        // B -> Right (switched from A)
        assertTrue(!lines[2].isCentered && lines[2].isRightAligned)
        // C -> Left (switched from B)
        assertTrue(!lines[3].isCentered && !lines[3].isRightAligned)
        // A -> Left (locked primary artist)
        assertTrue(!lines[4].isCentered && !lines[4].isRightAligned)
        // Chorus -> Centered
        assertTrue(lines[5].isCentered && !lines[5].isRightAligned)
        // B -> Right (switched from last solo A on Left)
        assertTrue(!lines[6].isCentered && lines[6].isRightAligned)
    }

    @Test
    fun parseMalformedXml_returnsErrorGracefully() {
        assertTrue(TtmlParser.parse("<tt><body><p>unclosed") is TtmlParseResult.Error)
        assertTrue(TtmlParser.parse("   ") is TtmlParseResult.Error)
    }

    @Test
    fun parseSingleWordTimedLine_andDuplicateLines_handledCorrectly() {
        val xml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word">
              <body>
                <div>
                  <p begin="00:01.000" end="00:03.000"><span begin="00:01.000" end="00:03.000">夢</span></p>
                  <p begin="00:01.000" end="00:03.000">夢</p>
                  <p begin="00:04.000" end="00:06.000"><span begin="00:04.000" end="00:05.000">星</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        val result = TtmlParser.parse(xml)
        assertTrue(result is TtmlParseResult.Success)
        val lines = (result as TtmlParseResult.Success).document.lines
        assertEquals(2, lines.size)
        assertEquals("夢", lines[0].plainText)
        assertTrue(lines[0].hasWordTiming)
        assertEquals("星", lines[1].plainText)
        assertTrue(lines[1].hasWordTiming)
    }

    @Test
    fun parseAgentLabels_joinsMultipleWithSlashAndSuppressesGenericIds() {
        val xml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"><ttm:name type="full">Artist A</ttm:name></ttm:agent>
                  <ttm:agent type="person" xml:id="v2"><ttm:name type="full">Artist B</ttm:name></ttm:agent>
                  <ttm:agent type="person" xml:id="v3"></ttm:agent>
                </metadata>
              </head>
              <body>
                <div>
                  <p begin="00:01.000" end="00:03.000" ttm:agent="v1">Solo A</p>
                  <p begin="00:03.000" end="00:05.000" ttm:agent="v1 v2">Duet AB</p>
                  <p begin="00:05.000" end="00:07.000" ttm:agent="v3">Unnamed</p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        val result = TtmlParser.parse(xml)
        assertTrue(result is TtmlParseResult.Success)
        val lines = (result as TtmlParseResult.Success).document.lines
        assertEquals(3, lines.size)
        assertEquals("Artist A", lines[0].agentLabel)
        assertEquals("Artist A/Artist B", lines[1].agentLabel)
        assertTrue(lines[1].isCentered)
        assertEquals(null, lines[2].agentLabel)
    }

    @Test
    fun parseUnnamedAgents_alternatesWithoutLockingPrimaryLeft() {
        val xml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"></ttm:agent>
                  <ttm:agent type="person" xml:id="v2"></ttm:agent>
                  <ttm:agent type="person" xml:id="v3"></ttm:agent>
                </metadata>
              </head>
              <body>
                <div>
                  <p begin="00:00.000" end="00:02.000" ttm:agent="v1">L1</p>
                  <p begin="00:02.000" end="00:04.000" ttm:agent="v2">L2</p>
                  <p begin="00:04.000" end="00:06.000" ttm:agent="v3">L3</p>
                  <p begin="00:06.000" end="00:08.000" ttm:agent="v1">L4</p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        val result = TtmlParser.parse(xml)
        assertTrue(result is TtmlParseResult.Success)
        val lines = (result as TtmlParseResult.Success).document.lines
        assertEquals(4, lines.size)
        assertTrue(lines.all { it.agentLabel == null })
        // Pure alternating without artist name annotations: L -> R -> L -> R
        assertTrue(!lines[0].isRightAligned)
        assertTrue(lines[1].isRightAligned)
        assertTrue(!lines[2].isRightAligned)
        assertTrue(lines[3].isRightAligned)
    }

    @Test
    fun shouldShowAgentLabelAt_showsOnlyOnFirstLineOrWhenArtistChanges() {
        val xml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"><ttm:name>A</ttm:name></ttm:agent>
                  <ttm:agent type="person" xml:id="v2"><ttm:name>B</ttm:name></ttm:agent>
                </metadata>
              </head>
              <body>
                <div>
                  <p begin="00:00.000" end="00:02.000" ttm:agent="v1">A1</p>
                  <p begin="00:02.000" end="00:04.000" ttm:agent="v1">A2</p>
                  <p begin="00:04.000" end="00:06.000" ttm:agent="v2">B1</p>
                  <p begin="00:06.000" end="00:08.000" ttm:agent="v2">B2</p>
                  <p begin="00:08.000" end="00:10.000" ttm:agent="v1 v2">AB1</p>
                  <p begin="00:10.000" end="00:12.000" ttm:agent="v1 v2">AB2</p>
                  <p begin="00:12.000" end="00:14.000" ttm:agent="v1">A3</p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        val lines = (TtmlParser.parse(xml) as TtmlParseResult.Success).document.lines
        val flags = lines.indices.map { com.example.model.shouldShowAgentLabelAt(lines, it) }
        assertEquals(listOf(true, false, true, false, true, false, true), flags)
    }

    @Test
    fun parseChorusMultiArtistFormats_displaysAllArtistsJoinedWithSlash() {
        val xml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1">
                    <ttm:name type="full">Artist A</ttm:name>
                    <ttm:name type="family">A-Fam</ttm:name>
                  </ttm:agent>
                  <ttm:agent type="person" xml:id="v2">
                    <ttm:name type="full">Artist B</ttm:name>
                  </ttm:agent>
                  <ttm:agent type="group" xml:id="gNames">
                    <ttm:name type="full">Artist A</ttm:name>
                    <ttm:name type="full">Artist B</ttm:name>
                  </ttm:agent>
                  <ttm:agent type="group" xml:id="gActors">
                    <ttm:actor agent="v1"/>
                    <ttm:actor agent="v2"/>
                  </ttm:agent>
                </metadata>
              </head>
              <body>
                <div>
                  <p begin="00:00.000" end="00:02.000" ttm:agent="v1">Solo A</p>
                  <p begin="00:02.000" end="00:04.000" ttm:agent="gNames">Group names</p>
                  <p begin="00:04.000" end="00:06.000" ttm:agent="gActors">Group actors</p>
                  <p begin="00:06.000" end="00:08.000" ttm:agent="v1,v2">Comma duet</p>
                  <p begin="00:08.000" end="00:10.000">
                    <span begin="00:08.000" end="00:09.000" ttm:agent="v1">Hi </span>
                    <span begin="00:09.000" end="00:10.000" ttm:agent="v2">There</span>
                  </p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        val lines = (TtmlParser.parse(xml) as TtmlParseResult.Success).document.lines
        assertEquals(5, lines.size)
        assertEquals("Artist A", lines[0].agentLabel)
        assertEquals("Artist A/Artist B", lines[1].agentLabel)
        assertTrue(lines[1].isCentered)
        assertEquals("Artist A/Artist B", lines[2].agentLabel)
        assertTrue(lines[2].isCentered)
        assertEquals("Artist A/Artist B", lines[3].agentLabel)
        assertTrue(lines[3].isCentered)
        assertEquals("Artist A/Artist B", lines[4].agentLabel)
        assertTrue(lines[4].isCentered)
    }

    @Test
    fun attachTransliterationRuby_mergesMultiSegmentSpanAndPrioritizesExactMatches() {
        val xml = """
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <iTunesMetadata xmlns="http://music.apple.com/lyric-ttml-internal">
                    <transliterations>
                      <transliteration xml:lang="ja-Hira">
                        <text for="L1">
                          <span begin="0:01.000" end="0:03.000" xmlns="http://www.w3.org/ns/ttml">はるかぜ</span>
                          <span begin="0:03.200" end="0:03.900" xmlns="http://www.w3.org/ns/ttml">が</span>
                        </text>
                        <text for="L2">
                          <span begin="0:05.050" end="0:05.900" xmlns="http://www.w3.org/ns/ttml">あま</span>
                          <span begin="0:05.500" end="0:06.000" xmlns="http://www.w3.org/ns/ttml">そら</span>
                        </text>
                      </transliteration>
                    </transliterations>
                  </iTunesMetadata>
                </metadata>
              </head>
              <body>
                <div>
                  <p begin="0:01.000" end="0:04.000" itunes:key="L1">
                    <span begin="0:01.000" end="0:02.000">春</span><span begin="0:02.000" end="0:03.000">風</span><span begin="0:03.000" end="0:03.200">,</span><span begin="0:03.200" end="0:03.900">が</span>
                  </p>
                  <p begin="0:05.000" end="0:06.500" itunes:key="L2">
                    <span begin="0:05.000" end="0:05.500">雨</span><span begin="0:05.500" end="0:06.000">空</span>
                  </p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val lines = (result as TtmlParseResult.Success).document.lines

        val l1Merged = lines[0].segments.firstOrNull { it.text == "春風" }
        assertTrue("Expected merged segment 春風 in ${lines[0].segments}", l1Merged != null)
        assertEquals("はるかぜ", l1Merged!!.ruby)
        assertEquals("が", lines[0].segments.first { it.text == "が" }.ruby)
        assertEquals(null, lines[0].segments.first { it.text == "," }.ruby)

        // Exact token for 空 (05.500..06.000) must NOT be stolen by earlier loose token for 雨 (05.050..05.900)
        assertEquals("あま", lines[1].segments.first { it.text == "雨" }.ruby)
        assertEquals("そら", lines[1].segments.first { it.text == "空" }.ruby)
    }

    @Test
    fun parseHtmlGroupedRubyAndTrimmedContainerWhitespace_alignsEachBaseToItsReading() {
        val xml = """
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:tts="http://www.w3.org/ns/ttml#styling">
              <body>
                <div>
                  <p begin="00:00.000" end="00:04.000">
                    <ruby><rb>漢</rb><rb>字</rb><rt>かん</rt><rt>じ</rt></ruby>
                    <span tts:ruby="container" begin="00:02.000" end="00:04.000">
                      <span tts:ruby="base"> 夢 </span>
                      <span tts:ruby="text">ゆめ</span>
                    </span>
                  </p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val segs = (result as TtmlParseResult.Success).document.lines.first().segments

        val rubySegs = segs.filter { it.hasRuby }
        assertEquals(3, rubySegs.size)
        assertEquals("漢", rubySegs[0].text)
        assertEquals("かん", rubySegs[0].ruby)
        assertEquals("字", rubySegs[1].text)
        assertEquals("じ", rubySegs[1].ruby)
        assertEquals("夢", rubySegs[2].text)
        assertEquals("ゆめ", rubySegs[2].ruby)
    }

    @Test
    fun parseGacktFastMetadataRuby_alignsEveryKanjiExactlyWithoutLeftShift() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:tts="http://www.w3.org/ns/ttml#styling"
                xmlns:amll="http://www.example.com/ns/amll"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"><ttm:name type="full">GACKT</ttm:name></ttm:agent>
                  <ttm:agent type="other" xml:id="v2"/>
                  <iTunesMetadata xmlns="http://music.apple.com/lyric-ttml-internal">
                    <translations>
                      <translation type="subtitle" xml:lang="zh-Hans">
                        <text for="L6">你說如果是那樣的話 從今以後你都無法再一個人生活</text>
                      </translation>
                    </translations>
                    <transliterations>
                      <transliteration xml:lang="en-Latn">
                        <text for="L2"><span begin="0:01.782" end="0:01.828" xmlns="http://www.w3.org/ns/ttml">トリックスター</span><span begin="0:01.856" end="0:01.881" xmlns="http://www.w3.org/ns/ttml">え</span><span begin="0:01.881" end="0:01.906" xmlns="http://www.w3.org/ns/ttml">ど</span><span begin="0:01.906" end="0:01.931" xmlns="http://www.w3.org/ns/ttml">がわ</span><span begin="0:01.931" end="0:01.956" xmlns="http://www.w3.org/ns/ttml">らん</span><span begin="0:01.956" end="0:01.982" xmlns="http://www.w3.org/ns/ttml">ぽ</span><span begin="0:02.004" end="0:02.026" xmlns="http://www.w3.org/ns/ttml">しょう</span><span begin="0:02.026" end="0:02.048" xmlns="http://www.w3.org/ns/ttml">ねん</span><span begin="0:02.048" end="0:02.070" xmlns="http://www.w3.org/ns/ttml">たん</span><span begin="0:02.070" end="0:02.092" xmlns="http://www.w3.org/ns/ttml">てい</span><span begin="0:02.092" end="0:02.114" xmlns="http://www.w3.org/ns/ttml">だん</span></text>
                        <text for="L6"><span begin="0:18.077" end="0:18.689" xmlns="http://www.w3.org/ns/ttml">ひとり</span></text>
                      </transliteration>
                    </transliterations>
                  </iTunesMetadata>
                </metadata>
              </head>
              <body>
                <div begin="0:00.545" end="1:15.603">
                  <p begin="0:01.688" end="0:02.307" itunes:key="L2" ttm:agent="v2"><span begin="0:01.688" end="0:01.716">TV</span><span begin="0:01.716" end="0:01.777">アニメ</span><span begin="0:01.777" end="0:01.782">『</span><span begin="0:01.782" end="0:01.828">TRICKSTER</span> <span begin="0:01.828" end="0:01.856">-</span><span begin="0:01.856" end="0:01.881">江</span><span begin="0:01.881" end="0:01.906">戸</span><span begin="0:01.906" end="0:01.931">川</span><span begin="0:01.931" end="0:01.956">乱</span><span begin="0:01.956" end="0:01.982">歩</span><span begin="0:01.982" end="0:02.004">「</span><span begin="0:02.004" end="0:02.026">少</span><span begin="0:02.026" end="0:02.048">年</span><span begin="0:02.048" end="0:02.070">探</span><span begin="0:02.070" end="0:02.092">偵</span><span begin="0:02.092" end="0:02.114">団</span><span begin="0:02.114" end="0:02.136">」</span><span begin="0:02.136" end="0:02.173">より</span><span begin="0:02.173" end="0:02.182">-</span><span begin="0:02.182" end="0:02.192">』</span><span begin="0:02.192" end="0:02.220">OP</span><span begin="0:02.220" end="0:02.307">テーマ</span></p>
                  <p begin="0:14.850" end="0:21.035" itunes:key="L6" ttm:agent="v1"><span begin="0:14.850" end="0:14.975">“</span><span begin="0:14.975" end="0:15.226">そ</span><span begin="0:15.226" end="0:15.430">ん</span><span begin="0:15.430" end="0:15.532">な</span><span begin="0:15.532" end="0:15.747">こ</span><span begin="0:15.747" end="0:15.948">と</span><span begin="0:15.948" end="0:16.143">じゃ</span><span begin="0:16.143" end="0:16.356">こ</span><span begin="0:16.356" end="0:16.766">れ</span><span begin="0:16.766" end="0:16.969">か</span><span begin="0:16.969" end="0:17.379">ら</span> <span begin="0:18.077" end="0:18.689">一人</span><span begin="0:18.689" end="0:18.892">じゃ</span><span begin="0:18.892" end="0:18.995">や</span><span begin="0:18.995" end="0:19.197">っ</span><span begin="0:19.197" end="0:19.509">て</span><span begin="0:19.509" end="0:19.917">け</span><span begin="0:19.917" end="0:20.118">な</span><span begin="0:20.118" end="0:20.415">い</span><span begin="0:20.415" end="0:20.617">よ...”</span><span begin="0:20.617" end="0:21.035">と</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val lines = (result as TtmlParseResult.Success).document.lines
        assertEquals(2, lines.size)

        val l2 = lines[0].segments
        val rubyByText = l2.associate { it.text to it.ruby }
        assertEquals(null, l2.first { it.text == "『" }.ruby)
        assertEquals("トリックスター", rubyByText["TRICKSTER"])
        assertEquals(null, l2.first { it.text == "-" }.ruby)
        assertEquals("え", rubyByText["江"])
        assertEquals("ど", rubyByText["戸"])
        assertEquals("がわ", rubyByText["川"])
        assertEquals("らん", rubyByText["乱"])
        assertEquals("ぽ", rubyByText["歩"])
        assertEquals(null, l2.first { it.text == "「" }.ruby)
        assertEquals("しょう", rubyByText["少"])
        assertEquals("ねん", rubyByText["年"])
        assertEquals("たん", rubyByText["探"])
        assertEquals("てい", rubyByText["偵"])
        assertEquals("だん", rubyByText["団"])
        assertEquals(null, l2.first { it.text == "」" }.ruby)
        assertEquals(11, l2.count { it.hasRuby })

        val l6 = lines[1].segments
        assertEquals("ひとり", l6.first { it.text == "一人" }.ruby)
        assertEquals(1, l6.count { it.hasRuby })
    }

    @Test
    fun attachTransliterationRuby_withSlightDriftStillMatchesBestErrorAndSkipsPunctuation() {
        val xml = """
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <iTunesMetadata xmlns="http://music.apple.com/lyric-ttml-internal">
                    <transliterations>
                      <transliteration xml:lang="ja-Hira">
                        <text for="L1">
                          <span begin="0:02.008" end="0:02.030" xmlns="http://www.w3.org/ns/ttml">しょう</span>
                          <span begin="0:02.030" end="0:02.052" xmlns="http://www.w3.org/ns/ttml">ねん</span>
                        </text>
                      </transliteration>
                    </transliterations>
                  </iTunesMetadata>
                </metadata>
              </head>
              <body>
                <div>
                  <p begin="0:01.900" end="0:02.200" itunes:key="L1">
                    <span begin="0:01.982" end="0:02.004">「</span><span begin="0:02.004" end="0:02.026">少</span><span begin="0:02.026" end="0:02.048">年</span>
                  </p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val segs = (result as TtmlParseResult.Success).document.lines.first().segments
        assertEquals(null, segs.first { it.text == "「" }.ruby)
        assertEquals("しょう", segs.first { it.text == "少" }.ruby)
        assertEquals("ねん", segs.first { it.text == "年" }.ruby)
    }

    @Test
    fun attachTransliterationRuby_preservesSpokenSymbolAmpersandAndAllLineRubies() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <iTunesMetadata xmlns="http://music.apple.com/lyric-ttml-internal">
                    <transliterations>
                      <transliteration xml:lang="en-Latn">
                        <text for="L12">
                          <span begin="0:36.708" end="0:37.014" xmlns="http://www.w3.org/ns/ttml">あたら</span>
                          <span begin="0:37.525" end="0:37.727" xmlns="http://www.w3.org/ns/ttml">せ</span>
                          <span begin="0:37.727" end="0:37.831" xmlns="http://www.w3.org/ns/ttml">かい</span>
                        </text>
                        <text for="L14">
                          <span begin="0:49.719" end="0:50.025" xmlns="http://www.w3.org/ns/ttml">アンド</span>
                        </text>
                        <text for="L16">
                          <span begin="0:55.750" end="0:55.953" xmlns="http://www.w3.org/ns/ttml">か</span>
                        </text>
                        <text for="L17">
                          <span begin="0:59.806" end="0:59.907" xmlns="http://www.w3.org/ns/ttml">み</span>
                          <span begin="0:59.907" end="1:00.444" xmlns="http://www.w3.org/ns/ttml">まも</span>
                        </text>
                      </transliteration>
                    </transliterations>
                  </iTunesMetadata>
                </metadata>
              </head>
              <body>
                <div>
                  <p begin="0:36.708" end="0:40.144" itunes:key="L12"><span begin="0:36.708" end="0:37.014">新</span><span begin="0:37.014" end="0:37.179">しい</span><span begin="0:37.525" end="0:37.727">世</span><span begin="0:37.727" end="0:37.831">界</span><span begin="0:37.831" end="0:38.281">への</span></p>
                  <p begin="0:48.067" end="0:51.470" itunes:key="L14"><span begin="0:48.067" end="0:48.986">ゴールデン</span><span begin="0:48.986" end="0:49.719">サン</span><span begin="0:49.719" end="0:50.025">＆</span><span begin="0:50.025" end="0:50.941">シルバー</span><span begin="0:50.941" end="0:51.470">ムーン</span></p>
                  <p begin="0:55.750" end="0:58.999" itunes:key="L16"><span begin="0:55.750" end="0:55.953">変</span><span begin="0:55.953" end="0:56.157">わ</span><span begin="0:56.157" end="0:56.659">り</span></p>
                  <p begin="0:59.292" end="1:03.362" itunes:key="L17"><span begin="0:59.292" end="0:59.493">みん</span><span begin="0:59.806" end="0:59.907">見</span><span begin="0:59.907" end="1:00.444">守</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val lines = (result as TtmlParseResult.Success).document.lines

        val l12 = lines[0].segments
        assertEquals("あたら", l12.first { it.text == "新" }.ruby)
        assertEquals("せ", l12.first { it.text == "世" }.ruby)
        assertEquals("かい", l12.first { it.text == "界" }.ruby)

        val l14 = lines[1].segments
        assertEquals("アンド", l14.first { it.text == "＆" }.ruby)
        assertEquals(1, l14.count { it.hasRuby })

        assertEquals("か", lines[2].segments.first { it.text == "変" }.ruby)
        assertEquals("み", lines[3].segments.first { it.text == "見" }.ruby)
        assertEquals("まも", lines[3].segments.first { it.text == "守" }.ruby)
    }

    @Test
    fun parseRapidIntroCredits_marksCreditsSkipsWordSplitAndKeepsSingleArtist() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"><ttm:name type="full">王力宏</ttm:name></ttm:agent>
                  <ttm:agent type="other" xml:id="v2"/>
                </metadata>
              </head>
              <body>
                <div begin="0:00.001" end="3:08.969">
                  <p begin="0:00.001" end="0:00.534" itunes:key="L1" ttm:agent="v2"><span begin="0:00.001" end="0:00.534">天地龙鳞 - 王力宏</span></p>
                  <p begin="0:00.534" end="0:00.710" itunes:key="L2" ttm:agent="v2"><span begin="0:00.534" end="0:00.710">词：方文山</span></p>
                  <p begin="0:00.710" end="0:00.877" itunes:key="L3" ttm:agent="v2"><span begin="0:00.710" end="0:00.877">曲：王力宏</span></p>
                  <p begin="0:00.877" end="0:01.027" itunes:key="L4" ttm:agent="v2"><span begin="0:00.877" end="0:01.027">编曲：唐达</span></p>
                  <p begin="0:01.027" end="0:01.177" itunes:key="L5" ttm:agent="v2"><span begin="0:01.027" end="0:01.177">制作人：王力宏</span></p>
                  <p begin="0:01.177" end="0:01.350" itunes:key="L6" ttm:agent="v2"><span begin="0:01.177" end="0:01.350">——MV团队——</span></p>
                  <p begin="0:19.039" end="0:23.500" itunes:key="L66" ttm:agent="v1"><span begin="0:19.039" end="0:20.100">这</span><span begin="0:20.100" end="0:21.200">江</span><span begin="0:21.200" end="0:23.500">山</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document
        assertEquals(7, doc.lines.size)

        // All 6 rapid credit lines are preserved for regular lyrics, tagged isCredit, and NOT word-split
        val credits = doc.lines.subList(0, 6)
        assertTrue(credits.all { it.isCredit })
        assertTrue(credits.all { !it.hasWordTiming })
        assertTrue(credits.all { it.segments.size == 1 })

        // First real lyric line remains word-timed and left-aligned; v2 does NOT create fake duet
        val firstLyric = doc.lines[6]
        assertTrue(!firstLyric.isCredit)
        assertTrue(firstLyric.hasWordTiming)
        assertTrue(!firstLyric.isRightAligned)
        assertEquals("王力宏", firstLyric.agentLabel)
        assertTrue(!doc.hasMultipleSoloArtists)
        assertEquals("v1", doc.metadata.primaryAgentId)
    }

    @Test
    fun parseDynamiteMultiSecondIntroCredits_marksAllFourAsCreditsWithoutFlipFlopping() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"><ttm:name type="full">倉木麻衣</ttm:name></ttm:agent>
                  <ttm:agent type="other" xml:id="v2"/>
                </metadata>
              </head>
              <body>
                <div begin="0:00.272" end="1:39.395">
                  <p begin="0:00.272" end="0:02.290" itunes:key="L1" ttm:agent="v2"><span begin="0:00.272" end="0:02.290">DYNAMITE - 倉木麻衣</span></p>
                  <p begin="0:02.290" end="0:04.248" itunes:key="L2" ttm:agent="v2"><span begin="0:02.290" end="0:04.248">作词：倉木麻衣</span></p>
                  <p begin="0:04.248" end="0:06.077" itunes:key="L3" ttm:agent="v2"><span begin="0:04.248" end="0:06.077">作曲：Tesung Kim・Coach&amp;Sendo・Katerina Bramley</span></p>
                  <p begin="0:06.077" end="0:07.975" itunes:key="L4" ttm:agent="v2"><span begin="0:06.077" end="0:07.975">编曲：Coach&amp;Sendo</span></p>
                  <p begin="0:15.691" end="0:20.689" itunes:key="L5" ttm:agent="v1"><span begin="0:15.691" end="0:16.119">感</span><span begin="0:16.119" end="0:16.920">情</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document
        assertEquals(5, doc.lines.size)

        // All 4 multi-second v2 credit lines MUST be marked isCredit=true and un-split
        val credits = doc.lines.subList(0, 4)
        assertTrue("Expected all L1..L4 marked as credits: ${credits.map { it.plainText to it.isCredit }}", credits.all { it.isCredit })
        assertTrue(credits.all { !it.hasWordTiming })
        assertTrue(credits.all { it.segments.size == 1 })

        // First real lyric line remains word-timed and left-aligned
        val firstLyric = doc.lines[4]
        assertTrue(!firstLyric.isCredit)
        assertTrue(firstLyric.hasWordTiming)
        assertTrue(!firstLyric.isRightAligned)
        assertTrue(!doc.hasMultipleSoloArtists)
    }

    @Test
    fun parseBeSomewhereAndMidSongCredits_marksCreditsWithoutBreakingSingableLines() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"><ttm:name type="full">Buzy</ttm:name></ttm:agent>
                  <ttm:agent type="other" xml:id="v2"/>
                </metadata>
              </head>
              <body>
                <div begin="0:00.000" end="1:24.310">
                  <p begin="0:00.000" end="0:00.340" itunes:key="L1" ttm:agent="v2"><span begin="0:00.000" end="0:00.085">Be</span> <span begin="0:00.085" end="0:00.170">Somewhere(</span> <span begin="0:00.170" end="0:00.255">TV</span> <span begin="0:00.255" end="0:00.340">Version)</span></p>
                  <p begin="0:00.340" end="0:00.748" itunes:key="L2" ttm:agent="v2"><span begin="0:00.340" end="0:00.748">作詞：新藤晴一</span></p>
                  <p begin="0:00.748" end="0:01.169" itunes:key="L3" ttm:agent="v2"><span begin="0:00.748" end="0:01.169">作曲・編曲：本間昭光</span></p>
                  <p begin="0:01.169" end="0:01.573" itunes:key="L4" ttm:agent="v2"><span begin="0:01.169" end="0:01.573">歌：Buzy</span></p>
                  <p begin="0:02.470" end="0:05.040" itunes:key="L5" ttm:agent="v1"><span begin="0:02.470" end="0:03.270">Answer</span> <span begin="0:03.270" end="0:03.620">Must</span> <span begin="0:03.620" end="0:04.020">Be</span> <span begin="0:04.020" end="0:05.040">Somewhere</span></p>
                  <p begin="0:17.500" end="0:18.200" itunes:key="LM1" ttm:agent="v2"><span begin="0:17.500" end="0:18.200">作詞：新藤晴一</span></p>
                  <p begin="0:18.200" end="0:18.900" itunes:key="LM2" ttm:agent="v2"><span begin="0:18.200" end="0:18.900">作曲・編曲：本間昭光</span></p>
                  <p begin="0:22.520" end="0:28.490" itunes:key="L8" ttm:agent="v1"><span begin="0:22.520" end="0:22.800">身</span><span begin="0:22.800" end="0:23.160">動</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document
        assertEquals(8, doc.lines.size)

        // Intro L1..L4 and mid-song LM1..LM2 are ALL marked isCredit=true and collapsed to single segment
        val creditIndices = listOf(0, 1, 2, 3, 5, 6)
        creditIndices.forEach { idx ->
            assertTrue("Expected line $idx (${doc.lines[idx].plainText}) to be credit", doc.lines[idx].isCredit)
            assertTrue("Expected line $idx to not be word-timed", !doc.lines[idx].hasWordTiming)
            assertEquals(1, doc.lines[idx].segments.size)
        }

        // Sung lines L5 and L8 remain untouched, word-timed, and single-artist aligned
        assertTrue(!doc.lines[4].isCredit)
        assertTrue(doc.lines[4].hasWordTiming)
        assertTrue(!doc.lines[7].isCredit)
        assertTrue(doc.lines[7].hasWordTiming)
        assertTrue(!doc.hasMultipleSoloArtists)
    }

    @Test
    fun parseFormosaTraditionalChineseIntroCredits_allMarkedWithoutFlash() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"/>
                </metadata>
              </head>
              <body>
                <div begin="0:00.343" end="9:12.020">
                  <p begin="0:00.343" end="0:01.254" itunes:key="L1" ttm:agent="v1"><span begin="0:00.343" end="0:01.254">天也不懂情 - FORMOSA</span></p>
                  <p begin="0:01.254" end="0:01.860" itunes:key="L2" ttm:agent="v1"><span begin="0:01.254" end="0:01.860">作詞：陳自為</span></p>
                  <p begin="0:01.860" end="0:02.692" itunes:key="L3" ttm:agent="v1"><span begin="0:01.860" end="0:02.692">作曲：左宏元</span></p>
                  <p begin="0:02.692" end="0:03.505" itunes:key="L4" ttm:agent="v1"><span begin="0:02.692" end="0:03.505">編曲：尤景仰</span></p>
                  <p begin="0:03.505" end="0:04.313" itunes:key="L5" ttm:agent="v1"><span begin="0:03.505" end="0:04.313">製作人：左宏元</span></p>
                  <p begin="0:04.313" end="0:04.517" itunes:key="L6" ttm:agent="v1"><span begin="0:04.313" end="0:04.517">合唱編寫：林美璊</span></p>
                  <p begin="0:04.517" end="0:04.855" itunes:key="L7" ttm:agent="v1"><span begin="0:04.517" end="0:04.855">合聲：林美璊/謝文德</span></p>
                  <p begin="0:04.855" end="0:05.063" itunes:key="L8" ttm:agent="v1"><span begin="0:04.855" end="0:05.063">吉他：倪方來</span></p>
                  <p begin="0:05.063" end="0:05.270" itunes:key="L9" ttm:agent="v1"><span begin="0:05.063" end="0:05.270">笛·把烏：劉松輝</span></p>
                  <p begin="0:05.270" end="0:05.493" itunes:key="L10" ttm:agent="v1"><span begin="0:05.270" end="0:05.493">錄音師：謝信耀/劉芳志</span></p>
                  <p begin="0:05.493" end="0:05.830" itunes:key="L11" ttm:agent="v1"><span begin="0:05.493" end="0:05.830">混音工程：黃金河/郭遠洲</span></p>
                  <p begin="0:05.830" end="0:06.034" itunes:key="L12" ttm:agent="v1"><span begin="0:05.830" end="0:06.034">錄音室：雅絃錄音室</span></p>
                  <p begin="0:19.070" end="0:25.140" itunes:key="L13" ttm:agent="v1"><span begin="0:19.070" end="0:19.370">雲</span><span begin="0:19.370" end="0:20.230">淡</span><span begin="0:20.230" end="0:20.540">風</span><span begin="0:20.540" end="0:21.350">清</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document
        assertEquals(13, doc.lines.size)

        // All 12 Traditional Chinese intro credit lines (even tagged v1 person!) are marked isCredit=true and NOT word-split
        val credits = doc.lines.subList(0, 12)
        assertTrue("Expected all L1..L12 marked as credits: ${credits.map { it.plainText to it.isCredit }}", credits.all { it.isCredit })
        assertTrue(credits.all { !it.hasWordTiming })
        assertTrue(credits.all { it.segments.size == 1 })

        // First real lyric line remains word-timed
        assertTrue(!doc.lines[12].isCredit)
        assertTrue(doc.lines[12].hasWordTiming)
        assertTrue(!doc.hasMultipleSoloArtists)
    }

    @Test
    fun parseJapaneseAnimeIntroAndUtaCredit_marksAllAsCredits() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"/>
                </metadata>
              </head>
              <body>
                <div begin="0:00.001" end="1:18.490">
                  <p begin="0:00.001" end="0:00.626" itunes:key="L1" ttm:agent="v1"><span begin="0:00.001" end="0:00.626">流れ星☆キラリ (TV Version)</span></p>
                  <p begin="0:00.626" end="0:01.446" itunes:key="L2" ttm:agent="v1"><span begin="0:00.626" end="0:01.446">TVアニメ「HUNTER×HUNTER」EDテーマ</span></p>
                  <p begin="0:01.446" end="0:02.345" itunes:key="L3" ttm:agent="v1"><span begin="0:01.446" end="0:02.345">作詞：北川悠仁 &amp; 岩沢厚治</span></p>
                  <p begin="0:02.345" end="0:03.260" itunes:key="L4" ttm:agent="v1"><span begin="0:02.345" end="0:03.260">作曲：北川悠仁</span></p>
                  <p begin="0:03.260" end="0:03.961" itunes:key="L5" ttm:agent="v1"><span begin="0:03.260" end="0:03.961">編曲：前山田健一 &amp; ゆず</span></p>
                  <p begin="0:03.961" end="0:04.561" itunes:key="L6" ttm:agent="v1"><span begin="0:03.961" end="0:04.561">唄：ゆず</span></p>
                  <p begin="0:11.760" end="0:22.940" itunes:key="L7" ttm:agent="v1"><span begin="0:11.760" end="0:12.310">空</span><span begin="0:12.310" end="0:12.950">に</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document
        assertEquals(7, doc.lines.size)

        val credits = doc.lines.subList(0, 6)
        assertTrue("Expected all L1..L6 marked as credits: ${credits.map { it.plainText to it.isCredit }}", credits.all { it.isCredit })
        assertTrue(credits.all { !it.hasWordTiming })
        assertTrue(credits.all { it.segments.size == 1 })

        assertTrue(!doc.lines[6].isCredit)
        assertTrue(doc.lines[6].hasWordTiming)
        assertTrue(!doc.hasMultipleSoloArtists)
    }

    @Test
    fun parseTightGapIntroCredits_diaozhuoMarksCreditsAndKeepsFirstLyric() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"><ttm:name type="full">杜婧荧</ttm:name></ttm:agent>
                  <ttm:agent type="other" xml:id="v2"/>
                </metadata>
              </head>
              <body>
                <div begin="0:00.456" end="0:11.931">
                  <p begin="0:00.456" end="0:00.962" itunes:key="L1" ttm:agent="v2"><span begin="0:00.456" end="0:00.962">雕琢 - 杜婧荧</span></p>
                  <p begin="0:00.962" end="0:01.764" itunes:key="L2" ttm:agent="v2"><span begin="0:00.962" end="0:01.764">词：刘昭</span></p>
                  <p begin="0:01.764" end="0:02.578" itunes:key="L3" ttm:agent="v2"><span begin="0:01.764" end="0:02.578">曲：钱琦</span></p>
                  <p begin="0:03.889" end="0:05.086" itunes:key="L4" ttm:agent="v1"><span begin="0:03.889" end="0:04.124">岁</span><span begin="0:04.124" end="0:04.459">月</span><span begin="0:04.459" end="0:04.671">辽</span><span begin="0:04.671" end="0:05.086">阔</span></p>
                  <p begin="0:05.086" end="0:08.982" itunes:key="L5" ttm:agent="v1"><span begin="0:05.086" end="0:05.917">漫</span><span begin="0:05.917" end="0:08.982">天</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document
        assertEquals(5, doc.lines.size)

        val credits = doc.lines.subList(0, 3)
        assertTrue("Expected L1..L3 marked as credits: ${credits.map { it.plainText to it.isCredit }}", credits.all { it.isCredit })
        assertTrue(credits.all { !it.hasWordTiming })
        assertTrue(credits.all { it.segments.size == 1 })

        assertTrue(!doc.lines[3].isCredit)
        assertEquals(3_889L, doc.lines[3].startMs)
        assertTrue(doc.lines[3].hasWordTiming)
        assertTrue(!doc.hasMultipleSoloArtists)
    }

    @Test
    fun parseDuetTieInIntro_chuanyueMarksCreditsAndPreservesDuet() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"><ttm:name type="full">张萌</ttm:name></ttm:agent>
                  <ttm:agent type="person" xml:id="v2"><ttm:name type="full">王海祥</ttm:name></ttm:agent>
                  <ttm:agent type="other" xml:id="v99"/>
                  <ttm:agent type="group" xml:id="v1000"><ttm:name type="full">张萌</ttm:name><ttm:name type="full">王海祥</ttm:name></ttm:agent>
                </metadata>
              </head>
              <body>
                <div begin="0:00.343" end="0:36.130">
                  <p begin="0:00.343" end="0:01.971" itunes:key="L1" ttm:agent="v99"><span begin="0:00.343" end="0:00.667">穿越</span> <span begin="0:00.667" end="0:00.829">(TV</span><span begin="0:00.829" end="0:00.991">版)</span> <span begin="0:00.991" end="0:01.153">-</span> <span begin="0:01.153" end="0:01.315">张</span><span begin="0:01.315" end="0:01.971">萌/王海祥</span></p>
                  <p begin="0:01.971" end="0:03.289" itunes:key="L2" ttm:agent="v99"><span begin="0:01.971" end="0:03.289">电视剧《神话》片头曲</span></p>
                  <p begin="0:03.289" end="0:04.303" itunes:key="L3" ttm:agent="v99"><span begin="0:03.289" end="0:04.303">作词：严丹丹</span></p>
                  <p begin="0:04.303" end="0:05.317" itunes:key="L4" ttm:agent="v99"><span begin="0:04.303" end="0:05.317">作曲：刘佳/严丹丹</span></p>
                  <p begin="0:16.300" end="0:17.770" itunes:key="L5" ttm:agent="v1"><span begin="0:16.300" end="0:16.810">前</span><span begin="0:16.810" end="0:17.770">世</span></p>
                  <p begin="0:24.010" end="0:25.480" itunes:key="L9" ttm:agent="v2"><span begin="0:24.010" end="0:24.550">为</span><span begin="0:24.550" end="0:25.480">你</span></p>
                  <p begin="0:33.470" end="0:36.130" itunes:key="L14" ttm:agent="v1000"><span begin="0:33.470" end="0:33.620">纠</span><span begin="0:33.620" end="0:36.130">缠</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document
        assertEquals(7, doc.lines.size)

        val credits = doc.lines.subList(0, 4)
        assertTrue("Expected L1..L4 marked as credits: ${credits.map { it.plainText to it.isCredit }}", credits.all { it.isCredit })
        assertTrue(credits.all { !it.hasWordTiming })
        assertTrue(credits.all { it.segments.size == 1 })
        assertEquals("穿越 (TV版) - 张萌/王海祥", credits[0].plainText)
        assertTrue(TtmlParser.looksLikeCreditText("穿越 (TV版) - 张萌/王海祥"))
        assertTrue(TtmlParser.looksLikeCreditText("电视剧《神话》片头曲"))

        assertTrue(!doc.lines[4].isCredit)
        assertTrue(doc.lines[4].hasWordTiming)
        assertTrue(doc.hasMultipleSoloArtists)
        assertTrue(!doc.lines[4].isRightAligned)
        assertTrue(doc.lines[5].isRightAligned)
        assertTrue(doc.lines[6].isCentered)
    }

    @Test
    fun parseMidSongCredits_aiNoScenarioMarksAllThreeAndPreservesSingable() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"><ttm:name type="full">CHiCO</ttm:name></ttm:agent>
                  <ttm:agent type="other" xml:id="v2"/>
                </metadata>
              </head>
              <body>
                <div begin="0:00.830" end="0:27.187">
                  <p begin="0:00.830" end="0:06.286" itunes:key="L1" ttm:agent="v1"><span begin="0:00.830" end="0:01.524">世</span><span begin="0:01.524" end="0:06.286">界</span></p>
                  <p begin="0:06.371" end="0:12.029" itunes:key="L2" ttm:agent="v1"><span begin="0:06.371" end="0:06.776">ほ</span><span begin="0:06.776" end="0:12.029">ど</span></p>
                  <p begin="0:12.140" end="0:12.740" itunes:key="L3" ttm:agent="v2"><span begin="0:12.140" end="0:12.740">アイのシナリオ - CHiCO with HoneyWorks</span></p>
                  <p begin="0:12.740" end="0:13.471" itunes:key="L4" ttm:agent="v2"><span begin="0:12.740" end="0:13.471">词：HoneyWorks</span></p>
                  <p begin="0:13.471" end="0:14.079" itunes:key="L5" ttm:agent="v2"><span begin="0:13.471" end="0:14.079">曲：HoneyWorks</span></p>
                  <p begin="0:22.158" end="0:27.187" itunes:key="L6" ttm:agent="v1"><span begin="0:22.158" end="0:22.478">大</span><span begin="0:22.478" end="0:27.187">胆</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document
        assertEquals(6, doc.lines.size)

        assertTrue(!doc.lines[0].isCredit)
        assertTrue(!doc.lines[1].isCredit)
        val midCredits = doc.lines.subList(2, 5)
        assertTrue("Expected L3..L5 marked as credits: ${midCredits.map { it.plainText to it.isCredit }}", midCredits.all { it.isCredit })
        assertTrue(midCredits.all { !it.hasWordTiming && it.segments.size == 1 })
        assertTrue(!doc.lines[5].isCredit)
        assertTrue(!doc.hasMultipleSoloArtists)
    }

    @Test
    fun parseMidSongCredits_luoHuaSlightlyOverOneSecondMarksAllThreeAsCredits() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"><ttm:name type="full">李小璐</ttm:name></ttm:agent>
                  <ttm:agent type="other" xml:id="v2"/>
                </metadata>
              </head>
              <body>
                <div begin="0:00.780" end="0:43.930">
                  <p begin="0:14.190" end="0:18.070" itunes:key="L4" ttm:agent="v1"><span begin="0:14.190" end="0:14.660">花</span><span begin="0:14.660" end="0:18.070">慰</span></p>
                  <p begin="0:18.618" end="0:19.751" itunes:key="L5" ttm:agent="v2"><span begin="0:18.618" end="0:19.751">落花 - 李小璐</span></p>
                  <p begin="0:19.751" end="0:20.782" itunes:key="L6" ttm:agent="v2"><span begin="0:19.751" end="0:20.782">词：于正</span></p>
                  <p begin="0:20.782" end="0:21.875" itunes:key="L7" ttm:agent="v2"><span begin="0:20.782" end="0:21.875">曲：毛慧</span></p>
                  <p begin="0:41.380" end="0:43.930" itunes:key="L8" ttm:agent="v1"><span begin="0:41.380" end="0:41.860">一</span><span begin="0:41.860" end="0:43.930">回</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document
        assertEquals(5, doc.lines.size)

        assertTrue(!doc.lines[0].isCredit)
        val midCredits = doc.lines.subList(1, 4)
        assertTrue("Expected L5..L7 marked as credits: ${midCredits.map { it.plainText to it.isCredit }}", midCredits.all { it.isCredit })
        assertTrue(midCredits.all { !it.hasWordTiming && it.segments.size == 1 })
        assertTrue(!doc.lines[4].isCredit)
    }

    @Test
    fun parseOpeningSungLyricBeforeV2Credits_keepsOkLineSingableAndMarksCredits() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:tts="http://www.w3.org/ns/ttml#styling"
                xmlns:amll="http://www.example.com/ns/amll"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"><ttm:name type="full">松本梨香</ttm:name></ttm:agent>
                  <ttm:agent type="other" xml:id="v2"/>
                  <iTunesMetadata xmlns="http://music.apple.com/lyric-ttml-internal">
                    <translations>
                      <translation type="subtitle" xml:lang="zh-Hans">
                        <text for="L1">OK!</text>
                        <text for="L6">OK! 向下一个目标前进吧!</text>
                        <text for="L7">OK! 和你在一起就没问题!</text>
                      </translation>
                    </translations>
                  </iTunesMetadata>
                </metadata>
              </head>
              <body>
                <div begin="0:02.300" end="0:18.000">
                  <p begin="0:02.300" end="0:03.555" itunes:key="L1" ttm:agent="v1"><span begin="0:02.300" end="0:03.555">OK!</span></p>
                  <p begin="0:03.683" end="0:03.987" itunes:key="L2" ttm:agent="v2"><span begin="0:03.683" end="0:03.987">OK! - 松本梨香</span></p>
                  <p begin="0:03.987" end="0:04.087" itunes:key="L3" ttm:agent="v2"><span begin="0:03.987" end="0:04.087">作詞：戸田昭吾</span></p>
                  <p begin="0:04.087" end="0:04.298" itunes:key="L4" ttm:agent="v2"><span begin="0:04.087" end="0:04.298">作曲：たなかひろかず</span></p>
                  <p begin="0:04.298" end="0:04.513" itunes:key="L5" ttm:agent="v2"><span begin="0:04.298" end="0:04.513">編曲：たなかひろかず</span></p>
                  <p begin="0:09.905" end="0:13.270" itunes:key="L6" ttm:agent="v1"><span begin="0:09.905" end="0:10.500">OK!</span> <span begin="0:10.500" end="0:13.270">つぎにすすもうぜ!</span></p>
                  <p begin="0:14.000" end="0:18.000" itunes:key="L7" ttm:agent="v1"><span begin="0:14.000" end="0:14.600">OK!</span> <span begin="0:14.600" end="0:18.000">きみといればだいじょうぶ!</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document
        assertEquals(7, doc.lines.size)

        // Opening sung "OK!" MUST remain a real sung lyric, NOT a credit line
        val l1 = doc.lines[0]
        assertEquals("OK!", l1.plainText)
        assertEquals("OK!", l1.translation)
        assertTrue("Expected L1 'OK!' to NOT be marked as credit", !l1.isCredit)
        assertTrue("Expected L1 'OK!' to stay word-timed", l1.hasWordTiming)

        // Staff credits L2..L5 (agent="v2") MUST be marked as credits
        val credits = doc.lines.subList(1, 5)
        assertTrue("Expected L2..L5 marked as credits: ${credits.map { it.plainText to it.isCredit }}", credits.all { it.isCredit })
        assertTrue(credits.all { !it.hasWordTiming && it.segments.size == 1 })

        // Following sung lyrics L6..L7 stay singable
        assertTrue(!doc.lines[5].isCredit)
        assertTrue(!doc.lines[6].isCredit)
        assertTrue(!doc.hasMultipleSoloArtists)
    }

    @Test
    fun parseOpeningTranslatedLyricWithoutAgents_doesNotMergeIntoFollowingCredits() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <iTunesMetadata xmlns="http://music.apple.com/lyric-ttml-internal">
                    <translations>
                      <translation type="subtitle" xml:lang="zh-Hans">
                        <text for="L1">出发吧!</text>
                        <text for="L4">向明天跑去</text>
                      </translation>
                    </translations>
                  </iTunesMetadata>
                </metadata>
              </head>
              <body>
                <div begin="0:01.000" end="0:12.000">
                  <p begin="0:01.000" end="0:02.200" itunes:key="L1"><span begin="0:01.000" end="0:02.200">Go!</span></p>
                  <p begin="0:02.300" end="0:02.600" itunes:key="L2"><span begin="0:02.300" end="0:02.600">作詞：A</span></p>
                  <p begin="0:02.600" end="0:02.900" itunes:key="L3"><span begin="0:02.600" end="0:02.900">作曲：B</span></p>
                  <p begin="0:09.000" end="0:12.000" itunes:key="L4"><span begin="0:09.000" end="0:10.000">あ</span><span begin="0:10.000" end="0:12.000">したへ</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document
        assertEquals(4, doc.lines.size)
        assertTrue("Expected translated L1 'Go!' to NOT be marked as credit", !doc.lines[0].isCredit)
        assertTrue("Expected L2..L3 to be marked as credits", doc.lines[1].isCredit && doc.lines[2].isCredit)
        assertTrue(!doc.lines[3].isCredit)
    }

    @Test
    fun parseMidSongCompoundCreditsSingleAgent_poLangMarksAllCreditLinesAndKeepsLyrics() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:tts="http://www.w3.org/ns/ttml#styling"
                xmlns:amll="http://www.example.com/ns/amll"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"/>
                </metadata>
              </head>
              <body>
                <div begin="0:00.704" end="0:19.105">
                  <p begin="0:00.704" end="0:05.555" itunes:key="L1" ttm:agent="v1"><span begin="0:00.704" end="0:00.957">我</span><span begin="0:00.957" end="0:01.300">欲乘风</span><span begin="0:01.300" end="0:01.533">破</span><span begin="0:01.533" end="0:01.835">浪</span> <span begin="0:02.367" end="0:02.691">万</span><span begin="0:02.691" end="0:02.893">里</span><span begin="0:02.893" end="0:05.555">长</span></p>
                  <p begin="0:05.566" end="0:05.708" itunes:key="L2" ttm:agent="v1"><span begin="0:05.566" end="0:05.600">破浪</span> <span begin="0:05.600" end="0:05.617">(TV</span> <span begin="0:05.617" end="0:05.634">Version)</span> <span begin="0:05.634" end="0:05.651">-</span> <span begin="0:05.651" end="0:05.668">王</span><span begin="0:05.668" end="0:05.708">啸坤</span></p>
                  <p begin="0:05.708" end="0:05.910" itunes:key="L3" ttm:agent="v1"><span begin="0:05.708" end="0:05.910">作词：方羌羌</span></p>
                  <p begin="0:05.910" end="0:06.112" itunes:key="L4" ttm:agent="v1"><span begin="0:05.910" end="0:06.112">词OP：方羌羌</span></p>
                  <p begin="0:06.112" end="0:06.253" itunes:key="L5" ttm:agent="v1"><span begin="0:06.112" end="0:06.253">作曲：Nao</span></p>
                  <p begin="0:06.253" end="0:06.457" itunes:key="L6" ttm:agent="v1"><span begin="0:06.253" end="0:06.457">曲OP：好撑音乐有限公司</span></p>
                  <p begin="0:06.457" end="0:06.560" itunes:key="L7" ttm:agent="v1"><span begin="0:06.457" end="0:06.560">制作人：陈起贤</span></p>
                  <p begin="0:06.560" end="0:06.774" itunes:key="L8" ttm:agent="v1"><span begin="0:06.560" end="0:06.774">编曲：Nao</span></p>
                  <p begin="0:06.774" end="0:06.875" itunes:key="L9" ttm:agent="v1"><span begin="0:06.774" end="0:06.875">配唱制作人：陈起贤</span></p>
                  <p begin="0:06.875" end="0:07.096" itunes:key="L10" ttm:agent="v1"><span begin="0:06.875" end="0:07.096">和声&amp;和声编配：黄晟峰</span></p>
                  <p begin="0:07.096" end="0:07.316" itunes:key="L11" ttm:agent="v1"><span begin="0:07.096" end="0:07.316">人声录音师：柯嘉森</span></p>
                  <p begin="0:07.316" end="0:07.486" itunes:key="L12" ttm:agent="v1"><span begin="0:07.316" end="0:07.486">人声录音室：行人Studio</span></p>
                  <p begin="0:07.486" end="0:07.700" itunes:key="L13" ttm:agent="v1"><span begin="0:07.486" end="0:07.700">混音师：柯嘉森</span></p>
                  <p begin="0:07.700" end="0:07.851" itunes:key="L14" ttm:agent="v1"><span begin="0:07.700" end="0:07.851">混音室：强力录音室</span></p>
                  <p begin="0:07.851" end="0:08.074" itunes:key="L15" ttm:agent="v1"><span begin="0:07.851" end="0:08.074">母带工程师：柯嘉森</span></p>
                  <p begin="0:08.074" end="0:08.248" itunes:key="L16" ttm:agent="v1"><span begin="0:08.074" end="0:08.248">母带制作室：强力录音室</span></p>
                  <p begin="0:08.248" end="0:08.454" itunes:key="L17" ttm:agent="v1"><span begin="0:08.248" end="0:08.454">母带权利归属：乐室（北京）文化传媒有限公司</span></p>
                  <p begin="0:08.454" end="0:08.722" itunes:key="L18" ttm:agent="v1"><span begin="0:08.454" end="0:08.722">剪辑：狐狸小宮</span></p>
                  <p begin="0:15.969" end="0:19.105" itunes:key="L19" ttm:agent="v1"><span begin="0:15.969" end="0:16.460">月照四</span><span begin="0:16.460" end="0:16.816">方</span> <span begin="0:17.614" end="0:17.847">风</span><span begin="0:17.847" end="0:18.252">吹</span><span begin="0:18.252" end="0:18.353">过</span><span begin="0:18.353" end="0:18.760">山</span><span begin="0:18.760" end="0:19.105">岗</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document
        assertEquals(19, doc.lines.size)

        assertTrue("Expected L1 to remain singable", !doc.lines[0].isCredit && doc.lines[0].hasWordTiming)
        val credits = doc.lines.subList(1, 18)
        assertTrue(
            "Expected ALL L2..L18 marked as credits: ${credits.map { it.plainText to it.isCredit }}",
            credits.all { it.isCredit },
        )
        assertTrue(credits.all { !it.hasWordTiming && it.segments.size == 1 })
        assertTrue("Expected L19 to remain singable", !doc.lines[18].isCredit && doc.lines[18].hasWordTiming)
    }

    @Test
    fun parseMidSongCredits_unknownRapidKeyValueLinesAbsorbedAroundExplicitLabel() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"/>
                </metadata>
              </head>
              <body>
                <div begin="0:01.000" end="0:20.000">
                  <p begin="0:01.000" end="0:04.000" itunes:key="L1" ttm:agent="v1"><span begin="0:01.000" end="0:02.000">你</span><span begin="0:02.000" end="0:04.000">好</span></p>
                  <p begin="0:04.100" end="0:04.300" itunes:key="L2" ttm:agent="v1"><span begin="0:04.100" end="0:04.300">特邀顾问：张三</span></p>
                  <p begin="0:04.300" end="0:04.500" itunes:key="L3" ttm:agent="v1"><span begin="0:04.300" end="0:04.500">作词：李四</span></p>
                  <p begin="0:04.500" end="0:04.700" itunes:key="L4" ttm:agent="v1"><span begin="0:04.500" end="0:04.700">神秘职衔：王五</span></p>
                  <p begin="0:14.000" end="0:18.000" itunes:key="L5" ttm:agent="v1"><span begin="0:14.000" end="0:16.000">再</span><span begin="0:16.000" end="0:18.000">见</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document
        assertEquals(5, doc.lines.size)
        assertTrue(!doc.lines[0].isCredit)
        assertTrue("Expected L2..L4 marked as credits: ${doc.lines.subList(1, 4).map { it.plainText to it.isCredit }}", doc.lines.subList(1, 4).all { it.isCredit })
        assertTrue(!doc.lines[4].isCredit)
    }

    @Test
    fun parseWordTimedBackgroundHarmony_preservesPerWordTimings() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"><ttm:name type="full">林俊杰</ttm:name></ttm:agent>
                  <ttm:agent type="other" xml:id="v2"/>
                </metadata>
              </head>
              <body>
                <div begin="0:00.316" end="2:28.186">
                  <p begin="0:00.316" end="0:01.019" itunes:key="L1" ttm:agent="v2"><span begin="0:00.316" end="0:01.019">期待你的爱 - 林俊杰</span></p>
                  <p begin="2:21.454" end="2:24.997" itunes:key="L26" ttm:agent="v1"><span begin="2:21.454" end="2:21.790">想</span><span begin="2:21.790" end="2:22.004">要</span><span begin="2:22.004" end="2:22.307">找</span><span begin="2:22.307" end="2:22.928">回</span><span begin="2:22.928" end="2:23.527">来</span><span ttm:role="x-bg" begin="2:22.975" end="2:24.997"><span begin="2:22.975" end="2:23.279">(想</span><span begin="2:23.279" end="2:23.381">要</span><span begin="2:23.381" end="2:23.685">找</span><span begin="2:23.685" end="2:24.183">回</span><span begin="2:24.183" end="2:24.997">来)</span></span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document
        assertEquals(2, doc.lines.size)
        assertTrue(doc.lines[0].isCredit && doc.lines[0].isRightAligned)
        assertTrue(!doc.hasMultipleSoloArtists)

        val line = doc.lines[1]
        assertEquals(5, line.backgroundSegments.size)
        assertEquals("想要找回来", line.backgroundSegments.joinToString("") { it.text })
        assertEquals(142_975L, line.backgroundSegments[0].startMs)
        assertEquals(143_279L, line.backgroundSegments[0].endMs)
        assertEquals(144_183L, line.backgroundSegments[4].startMs)
        assertEquals(144_997L, line.backgroundSegments[4].endMs)
    }

    @Test
    fun parseForeignHarmonyWithRubyAndTranslation_stripsAllOuterParensAndAlignsBoth() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"><ttm:name type="full">倉木麻衣</ttm:name></ttm:agent>
                  <ttm:agent type="person" xml:id="v99"/>
                  <iTunesMetadata xmlns="http://music.apple.com/lyric-ttml-internal">
                    <translations>
                      <translation type="subtitle" xml:lang="zh-Hans">
                        <text for="L13">与你的爱恋永无终结 永远沉溺在梦中无法自拔 <span xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" ttm:role="x-bg">(永无终结 无法自拔)</span></text>
                      </translation>
                    </translations>
                    <transliterations>
                      <transliteration xml:lang="en-Latn">
                        <text for="L13"><span begin="0:43.310" end="0:44.030" xmlns="http://www.w3.org/ns/ttml">こい</span><span begin="0:45.122" end="0:45.395" xmlns="http://www.w3.org/ns/ttml">お</span><span begin="0:48.080" end="0:48.680" xmlns="http://www.w3.org/ns/ttml">ゆめ</span><span xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" ttm:role="x-bg"><span begin="0:46.360" end="0:46.652" xmlns="http://www.w3.org/ns/ttml">(お)</span></span></text>
                      </transliteration>
                    </transliterations>
                  </iTunesMetadata>
                </metadata>
              </head>
              <body>
                <div begin="0:00.100" end="1:20.000">
                  <p begin="0:00.100" end="0:00.500" itunes:key="L1" ttm:agent="v99"><span begin="0:00.100" end="0:00.500">渡月橋 - 倉木麻衣</span></p>
                  <p begin="0:00.500" end="0:01.000" itunes:key="L2" ttm:agent="v99"><span begin="0:00.500" end="0:01.000">作词：倉木麻衣</span></p>
                  <p begin="0:01.000" end="0:01.500" itunes:key="L3" ttm:agent="v99"><span begin="0:01.000" end="0:01.500">作曲：徳永暁人</span></p>
                  <p begin="0:01.500" end="0:02.000" itunes:key="L4" ttm:agent="v99"><span begin="0:01.500" end="0:02.000">编曲：徳永暁人</span></p>
                  <p begin="0:43.000" end="0:49.000" itunes:key="L13" ttm:agent="v1"><span begin="0:43.000" end="0:43.310">君</span><span begin="0:43.310" end="0:44.030">恋</span><span begin="0:45.122" end="0:45.395">終</span><span begin="0:45.395" end="0:46.200">わらない</span><span begin="0:48.080" end="0:48.680">夢</span><span ttm:role="x-bg" begin="0:46.360" end="0:48.000"><span begin="0:46.360" end="0:46.652">(終</span><span begin="0:46.652" end="0:46.850">わ</span><span begin="0:46.850" end="0:47.050">れ</span><span begin="0:47.050" end="0:47.200">な</span><span begin="0:47.200" end="0:47.350">い</span> <span begin="0:47.350" end="0:47.550">い</span><span begin="0:47.550" end="0:47.700">ら</span><span begin="0:47.700" end="0:47.850">れ</span><span begin="0:47.850" end="0:47.920">な</span><span begin="0:47.920" end="0:48.000">い)</span></span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val doc = (result as TtmlParseResult.Success).document
        assertEquals(5, doc.lines.size)
        assertTrue(doc.lines.subList(0, 4).all { it.isCredit && it.isRightAligned })
        assertTrue(!doc.hasMultipleSoloArtists)

        val line = doc.lines[4]
        assertEquals("こい", line.segments.first { it.text == "恋" }.ruby)
        assertEquals("お", line.segments.first { it.text == "終" }.ruby)
        assertEquals("ゆめ", line.segments.first { it.text == "夢" }.ruby)
        assertEquals("与你的爱恋永无终结 永远沉溺在梦中无法自拔", line.translation)
        assertEquals("与你的爱恋永无终结 永远沉溺在梦中无法自拔", line.distinctTranslation)

        assertEquals("終われない いられない", line.backgroundPlainText)
        assertEquals("お", line.backgroundSegments.first { it.text == "終" }.ruby)
        assertEquals("永无终结 无法自拔", line.backgroundTranslation)
        assertEquals("永无终结 无法自拔", line.distinctBackgroundTranslation)
        assertEquals(46_360L, line.backgroundSegments.first { it.text == "終" }.startMs)
        assertEquals(46_652L, line.backgroundSegments.first { it.text == "終" }.endMs)
    }

    @Test
    fun effectiveEndMs_keepsLineActiveUntilTrailingHarmonyEnds() {
        val lineWithTrailingHarmony = com.example.model.LyricLine(
            index = 0,
            startMs = 10_000L,
            endMs = 13_000L,
            segments = listOf(com.example.model.LyricSegment("Main", 10_000L, 12_800L)),
            backgroundSegments = listOf(
                com.example.model.LyricSegment("Echo", 12_500L, 15_000L),
            ),
            isWordTimed = true,
        )
        val nextLine = com.example.model.LyricLine(
            index = 1,
            startMs = 19_000L,
            endMs = 22_000L,
            segments = listOf(com.example.model.LyricSegment("Next", 19_000L, 22_000L)),
            isWordTimed = true,
        )
        val doc = com.example.model.TtmlDocument(
            metadata = com.example.model.TtmlMetadata(),
            lines = listOf(lineWithTrailingHarmony, nextLine),
        )
        assertEquals(15_000L, lineWithTrailingHarmony.effectiveEndMs)
        assertEquals(0, doc.findActiveLineIndex(14_500L))
        assertEquals(listOf(0), doc.findActiveLineIndices(14_500L))
        // Gap between 15_000 and 19_000 is 4_000ms (< 5_000ms), so NO gap should fire even though lead endMs was 13_000ms
        assertEquals(null, doc.findActiveGap(14_500L))
        assertEquals(emptyList<Int>(), doc.findActiveLineIndices(15_000L))
    }

    @Test
    fun parseAppleMusicJapaneseRubyAndRomaji_preservesFullRubyAndRoutesRomajiToSubtitle() {
        val xml = """
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:tts="http://www.w3.org/ns/ttml#styling"
                itunes:timing="Word" xml:lang="ja">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"/>
                  <iTunesMetadata xmlns="http://music.apple.com/lyric-ttml-internal">
                    <translations>
                      <translation type="subtitle" xml:lang="zh-Hans">
                        <text for="L1">在雨水沾湿的窗边</text>
                        <text for="L8">平淡无奇的时刻</text>
                        <text for="L9">如今 已是珍惜无比的瞬间</text>
                      </translation>
                    </translations>
                    <transliterations>
                      <transliteration xml:lang="ja-Latn">
                        <text for="L1"><span begin="23.701" end="26.445" xmlns="http://www.w3.org/ns/ttml">ame</span> <span begin="26.445" end="26.853" xmlns="http://www.w3.org/ns/ttml">nu</span><span begin="26.853" end="27.517" xmlns="http://www.w3.org/ns/ttml">re</span><span begin="27.517" end="29.725" xmlns="http://www.w3.org/ns/ttml">ru</span> <span begin="29.725" end="30.949" xmlns="http://www.w3.org/ns/ttml">mado</span><span begin="30.949" end="31.933" xmlns="http://www.w3.org/ns/ttml">be</span> <span begin="31.933" end="34.133" xmlns="http://www.w3.org/ns/ttml">de</span></text>
                        <text for="L8"><span begin="1:27.095" end="1:27.576" xmlns="http://www.w3.org/ns/ttml">na</span><span begin="1:27.576" end="1:28.136" xmlns="http://www.w3.org/ns/ttml">n</span><span begin="1:28.136" end="1:28.792" xmlns="http://www.w3.org/ns/ttml">de</span><span begin="1:28.792" end="1:29.056" xmlns="http://www.w3.org/ns/ttml">mo</span><span begin="1:29.056" end="1:29.504" xmlns="http://www.w3.org/ns/ttml">na</span><span begin="1:29.504" end="1:29.984" xmlns="http://www.w3.org/ns/ttml">i</span> <span begin="1:29.984" end="1:30.400" xmlns="http://www.w3.org/ns/ttml">hi</span><span begin="1:30.400" end="1:30.856" xmlns="http://www.w3.org/ns/ttml">to</span><span begin="1:30.856" end="1:31.104" xmlns="http://www.w3.org/ns/ttml">to</span><span begin="1:31.104" end="1:31.760" xmlns="http://www.w3.org/ns/ttml">ki</span> <span begin="1:31.760" end="1:32.416" xmlns="http://www.w3.org/ns/ttml">ga</span></text>
                        <text for="L9"><span begin="1:32.816" end="1:33.376" xmlns="http://www.w3.org/ns/ttml">ima</span> <span begin="1:33.376" end="1:34.137" xmlns="http://www.w3.org/ns/ttml">de</span><span begin="1:34.137" end="1:35.360" xmlns="http://www.w3.org/ns/ttml">wa</span> <span begin="1:35.360" end="1:35.680" xmlns="http://www.w3.org/ns/ttml">i</span><span begin="1:35.680" end="1:36.120" xmlns="http://www.w3.org/ns/ttml">to</span><span begin="1:36.120" end="1:36.582" xmlns="http://www.w3.org/ns/ttml">shi</span><span begin="1:36.582" end="1:36.958" xmlns="http://www.w3.org/ns/ttml">i</span> <span begin="1:36.958" end="1:37.715" xmlns="http://www.w3.org/ns/ttml">shun</span><span begin="1:37.715" end="1:38.419" xmlns="http://www.w3.org/ns/ttml">kan</span></text>
                      </transliteration>
                    </transliterations>
                  </iTunesMetadata>
                </metadata>
              </head>
              <body>
                <div itunes:songPart="Verse">
                  <p begin="23.701" end="34.133" itunes:key="L1" ttm:agent="v1"><span tts:ruby="container"><span tts:ruby="base">雨</span><span tts:ruby="textContainer"><span tts:ruby="text" begin="23.701" end="26.445">アメ</span></span></span><span begin="26.445" end="26.853">ぬ</span><span begin="26.853" end="27.517">れ</span><span begin="27.517" end="29.725">る</span> <span tts:ruby="container"><span tts:ruby="base">窓辺</span><span tts:ruby="textContainer"><span tts:ruby="text" begin="29.725" end="30.949">マド</span><span tts:ruby="text" begin="30.949" end="31.933">ベ</span></span></span><span begin="31.933" end="34.133">で</span></p>
                  <p begin="1:27.095" end="1:32.416" itunes:key="L8" ttm:agent="v1"><span begin="1:27.095" end="1:27.576">な</span><span begin="1:27.576" end="1:28.136">ん</span><span begin="1:28.136" end="1:28.792">で</span><span begin="1:28.792" end="1:29.056">も</span><span begin="1:29.056" end="1:29.504">な</span><span begin="1:29.504" end="1:29.984">い</span> <span begin="1:29.984" end="1:30.400">ひ</span><span begin="1:30.400" end="1:30.856">と</span><span begin="1:30.856" end="1:31.104">と</span><span begin="1:31.104" end="1:31.760">き</span> <span begin="1:31.760" end="1:32.416">が</span></p>
                  <p begin="1:32.816" end="1:38.419" itunes:key="L9" ttm:agent="v1"><span tts:ruby="container"><span tts:ruby="base">今</span><span tts:ruby="textContainer"><span tts:ruby="text" begin="1:32.816" end="1:33.376">イマ</span></span></span> <span begin="1:33.376" end="1:34.137">で</span><span begin="1:34.137" end="1:35.360">は</span> <span begin="1:35.360" end="1:35.680">い</span><span begin="1:35.680" end="1:36.120">と</span><span begin="1:36.120" end="1:36.582">し</span><span begin="1:36.582" end="1:36.958">い</span> <span tts:ruby="container"><span tts:ruby="base">瞬間</span><span tts:ruby="textContainer"><span tts:ruby="text" begin="1:36.958" end="1:37.715">シュン</span><span tts:ruby="text" begin="1:37.715" end="1:38.419">カン</span></span></span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val lines = (result as TtmlParseResult.Success).document.lines
        assertEquals(3, lines.size)

        val l1 = lines[0]
        assertEquals("雨(アメ)ぬれる 窓辺(マドベ)で", l1.rubyAnnotatedText)
        assertEquals("在雨水沾湿的窗边", l1.translation)
        assertEquals("ame nureru madobe de", l1.romanization)
        assertTrue(l1.hasTimedRomanization)
        assertEquals("ame nureru madobe de", l1.romanizationSegments.joinToString("") { it.text })
        val ame = l1.romanizationSegments.first { it.text == "ame" }
        assertEquals(23_701L, ame.startMs)
        assertEquals(26_445L, ame.endMs)
        val mado = l1.romanizationSegments.first { it.text == "mado" }
        assertEquals(29_725L, mado.startMs)
        assertEquals(30_949L, mado.endMs)
        val be = l1.romanizationSegments.first { it.text == "be" }
        assertEquals(30_949L, be.startMs)
        assertEquals(31_933L, be.endMs)
        val firstWs = l1.romanizationSegments.first { it.isWhitespace }
        assertEquals(26_445L, firstWs.startMs)
        assertEquals(26_445L, firstWs.endMs)
        val madobe = l1.segments.first { it.text == "窓辺" }
        assertEquals("マドベ", madobe.ruby)
        assertEquals(29_725L, madobe.startMs)
        assertEquals(31_933L, madobe.endMs)
        assertTrue(l1.segments.filter { !it.hasRuby }.all { it.ruby == null })
        assertEquals(null, l1.segments.first { it.text == "ぬ" }.ruby)
        assertEquals(null, l1.segments.first { it.text == "れ" }.ruby)
        assertEquals(null, l1.segments.first { it.text == "る" }.ruby)
        assertEquals(null, l1.segments.first { it.text == "で" }.ruby)

        val l8 = lines[1]
        assertEquals(0, l8.rubyCount)
        assertEquals("なんでもない ひととき が", l8.plainText)
        assertEquals("nandemonai hitotoki ga", l8.romanization)
        assertTrue(l8.hasTimedRomanization)
        assertEquals("nandemonai hitotoki ga", l8.romanizationSegments.joinToString("") { it.text })

        val l9 = lines[2]
        assertEquals("今(イマ) では いとしい 瞬間(シュンカン)", l9.rubyAnnotatedText)
        val shunkan = l9.segments.first { it.text == "瞬間" }
        assertEquals("シュンカン", shunkan.ruby)
        assertEquals(96_958L, shunkan.startMs)
        assertEquals(98_419L, shunkan.endMs)
        assertEquals("ima dewa itoshii shunkan", l9.romanization)
        assertTrue(l9.hasTimedRomanization)
        assertEquals("ima dewa itoshii shunkan", l9.romanizationSegments.joinToString("") { it.text })
    }

    @Test
    fun parseHarmonyRuby_stripsOuterParenthesesAcrossMultiTokenSpans() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"><ttm:name type="full">倉木麻衣</ttm:name></ttm:agent>
                  <iTunesMetadata xmlns="http://music.apple.com/lyric-ttml-internal">
                    <transliterations>
                      <transliteration xml:lang="en-Latn">
                        <text for="L22"><span begin="0:58.719" end="0:59.258">こう</span><span begin="0:59.258" end="0:59.472">かい</span><span ttm:role="x-bg"><span begin="1:00.290" end="1:01.010">(い)</span></span></text>
                        <text for="L23"><span begin="1:02.314" end="1:02.567">う</span><span ttm:role="x-bg"><span begin="1:03.085" end="1:03.898">(い</span><span begin="1:03.898" end="1:04.294">み)</span></span></text>
                      </transliteration>
                    </transliterations>
                  </iTunesMetadata>
                </metadata>
              </head>
              <body>
                <div begin="0:58.719" end="1:04.640">
                  <p begin="0:58.719" end="1:01.934" itunes:key="L22" ttm:agent="v1"><span begin="0:58.719" end="0:59.258">後</span><span begin="0:59.258" end="0:59.472">悔</span><span begin="0:59.472" end="0:59.573">し</span><span begin="0:59.573" end="0:59.984">ない</span><span begin="0:59.984" end="1:00.365">よう</span><span ttm:role="x-bg" begin="1:00.290" end="1:01.934"><span begin="1:00.290" end="1:01.010">(生</span><span begin="1:01.010" end="1:01.515">き</span><span begin="1:01.515" end="1:01.934">る)</span></span></p>
                  <p begin="1:01.890" end="1:04.640" itunes:key="L23" ttm:agent="v1"><span begin="1:01.890" end="1:02.001">こ</span><span begin="1:02.001" end="1:02.213">こ</span><span begin="1:02.213" end="1:02.314">に</span><span begin="1:02.314" end="1:02.567">生</span><span begin="1:02.567" end="1:02.668">ま</span><span begin="1:02.668" end="1:02.912">れ</span><span begin="1:02.912" end="1:03.621">た</span><span ttm:role="x-bg" begin="1:03.085" end="1:04.640"><span begin="1:03.085" end="1:03.898">(意</span><span begin="1:03.898" end="1:04.294">味</span><span begin="1:04.294" end="1:04.640">を)</span></span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue(result is TtmlParseResult.Success)
        val lines = (result as TtmlParseResult.Success).document.lines
        assertEquals(2, lines.size)

        // L22: single-token harmony ruby "(い)" -> "い"
        val l22 = lines[0]
        assertEquals("生きる", l22.backgroundPlainText)
        assertEquals("い", l22.backgroundSegments.first { it.text == "生" }.ruby)

        // L23: multi-token harmony ruby "(い" + "み)" -> "い" and "み" with NO parentheses
        val l23 = lines[1]
        assertEquals("意味を", l23.backgroundPlainText)
        assertEquals("い", l23.backgroundSegments.first { it.text == "意" }.ruby)
        assertEquals("み", l23.backgroundSegments.first { it.text == "味" }.ruby)
        assertEquals(63_085L, l23.backgroundSegments.first { it.text == "意" }.startMs)
        assertEquals(63_898L, l23.backgroundSegments.first { it.text == "意" }.endMs)
        assertEquals(63_898L, l23.backgroundSegments.first { it.text == "味" }.startMs)
        assertEquals(64_294L, l23.backgroundSegments.first { it.text == "味" }.endMs)
    }

    @Test
    fun parseHarmonyOnlyTransliteration_doesNotLeakIntoRomanization() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="organization" xml:id="v1"><ttm:name type="full">Snow Man</ttm:name></ttm:agent>
                  <iTunesMetadata xmlns="http://music.apple.com/lyric-ttml-internal">
                    <transliterations>
                      <transliteration xml:lang="en-Latn">
                        <text for="L25"><span ttm:role="x-bg"><span begin="2:01.000" end="2:01.500">(チェン</span><span begin="2:01.500" end="2:02.000">シー</span><span begin="2:02.000" end="2:02.500">ジン</span><span begin="2:02.500" end="2:03.000">シェン</span><span begin="2:03.200" end="2:03.700">ロウン</span><span begin="2:03.700" end="2:04.200">フェイ</span><span begin="2:04.200" end="2:04.800">ジュンエン</span><span begin="2:04.800" end="2:05.300">シー)</span></span></text>
                        <text for="L26"><span ttm:role="x-bg"><span begin="2:06.000" end="2:06.500">(チェン</span><span begin="2:06.500" end="2:07.000">シー)</span></span></text>
                        <text for="L27"><span ttm:role="x-bg"><span begin="2:08.000" end="2:08.500">(ホン</span><span begin="2:08.500" end="2:09.000">シェン)</span></span></text>
                      </transliteration>
                    </transliterations>
                  </iTunesMetadata>
                </metadata>
              </head>
              <body>
                <div begin="2:00.000" end="2:10.000">
                  <p begin="2:00.000" end="2:05.500" itunes:key="L25" ttm:agent="v1"><span begin="2:00.000" end="2:00.500">きみ</span><span begin="2:00.500" end="2:01.000">へと</span><span ttm:role="x-bg" begin="2:01.000" end="2:05.300"><span begin="2:01.000" end="2:01.500">(前</span><span begin="2:01.500" end="2:02.000">世</span><span begin="2:02.000" end="2:02.500">今</span><span begin="2:02.500" end="2:03.000">生</span> <span begin="2:03.200" end="2:03.700">輪</span><span begin="2:03.700" end="2:04.200">迴</span><span begin="2:04.200" end="2:04.800">轉</span><span begin="2:04.800" end="2:05.300">世)</span></span></p>
                  <p begin="2:06.000" end="2:07.000" itunes:key="L26" ttm:agent="v1" ttm:role="x-bg"><span begin="2:06.000" end="2:06.500">前</span><span begin="2:06.500" end="2:07.000">世</span></p>
                  <p begin="2:08.000" end="2:09.000" itunes:key="L27" ttm:agent="v1"><span ttm:role="x-bg" begin="2:08.000" end="2:09.000"><span begin="2:08.000" end="2:08.500">(紅</span><span begin="2:08.500" end="2:09.000">綫)</span></span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlParser.parse(xml)
        assertTrue("Expected success but got $result", result is TtmlParseResult.Success)
        val lines = (result as TtmlParseResult.Success).document.lines
        assertEquals(3, lines.size)

        // L25: kana-only main vocal + x-bg harmony; romanization must NOT receive x-bg ruby text
        val l25 = lines[0]
        assertNull("Expected no leaked romanization on L25, got: ${l25.romanization}", l25.romanization)
        assertEquals("前世今生 輪迴轉世", l25.backgroundPlainText)
        assertEquals(
            listOf("チェン", "シー", "ジン", "シェン", "ロウン", "フェイ", "ジュンエン", "シー"),
            l25.backgroundSegments.filter { !it.isWhitespace }.map { it.ruby },
        )

        // L26: standalone <p ttm:role="x-bg"> receives bg ruby tokens without leaking romanization
        val l26 = lines[1]
        assertNull("Expected no leaked romanization on L26, got: ${l26.romanization}", l26.romanization)
        assertEquals(listOf("チェン", "シー"), l26.segments.map { it.ruby })

        // L27: <p> with only <span ttm:role="x-bg"> child is retained with ruby and no leaked romanization
        val l27 = lines[2]
        assertNull("Expected no leaked romanization on L27, got: ${l27.romanization}", l27.romanization)
        assertEquals("紅綫", l27.backgroundPlainText)
        assertEquals(listOf("ホン", "シェン"), l27.backgroundSegments.map { it.ruby })
    }
}

