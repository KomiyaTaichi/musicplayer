package com.example

import com.example.model.RubyPosition
import com.example.model.TtmlParseResult
import com.example.parser.TtmlParser
import com.example.parser.TtmlTimeParser
import org.junit.Assert.assertEquals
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
}
