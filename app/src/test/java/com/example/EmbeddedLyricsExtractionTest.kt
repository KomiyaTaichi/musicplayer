package com.example

import com.example.parser.EmbeddedMediaMetadataExtractor
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Test

class EmbeddedLyricsExtractionTest {

    private val ttml = """<?xml version="1.0" encoding="UTF-8"?><tt xmlns="http://www.w3.org/ns/ttml"><body><div><p begin="00:00.500" end="00:02.000"><span>Hello</span></p></div></body></tt>"""
    private val elrc = "[00:00.50]<00:00.50>Hello <00:01.00>world"
    private val lineLrc = "[00:00.50]Hello world"
    private val plain = "Hello world\nSecond line"

    @Test
    fun parseFlac_returnsAllDistinctEmbeddedLyricFormatsSortedRichestFirst() {
        val flac = buildFlacWithComments(
            listOf(
                "UNSYNCEDLYRICS=$plain",
                "SYNCEDLYRICS=$lineLrc",
                "LYRICS=$elrc",
                "TTMLLYRIC=$ttml",
            )
        )

        val parsed = EmbeddedMediaMetadataExtractor.parseFlac(flac)

        assertEquals(ttml, parsed.lyrics)
        assertEquals(4, parsed.allLyrics.size)
        assertEquals(listOf("TTML", "增強型逐字 LRC", "逐行 LRC", "純文字歌詞"), parsed.allLyrics.map { it.formatLabel })
        assertEquals(listOf("TTMLLYRIC", "LYRICS", "SYNCEDLYRICS", "UNSYNCEDLYRICS"), parsed.allLyrics.map { it.tagLabel })
    }

    @Test
    fun parseId3v2_returnsAllDistinctFormatsIncludingSylt() {
        val id3 = buildId3v24(
            frames = listOf(
                buildUsltFrame(plain),
                buildTxxxFrame("LRC", lineLrc),
                buildTxxxFrame("ELRC", elrc),
                buildTxxxFrame("TTMLLYRIC", ttml),
                buildSyltFrame(listOf(500 to "Hello sylt")),
            )
        )

        val parsed = EmbeddedMediaMetadataExtractor.parseId3v2(id3)

        assertEquals(ttml, parsed.lyrics)
        assertEquals(5, parsed.allLyrics.size)
        assertEquals(
            listOf("TTML", "增強型逐字 LRC", "逐行 LRC", "逐行 LRC", "純文字歌詞"),
            parsed.allLyrics.map { it.formatLabel },
        )
        assertEquals(
            listOf("TXXX:TTMLLYRIC", "TXXX:ELRC", "TXXX:LRC", "SYLT", "USLT"),
            parsed.allLyrics.map { it.tagLabel },
        )
    }

    @Test
    fun parseId3v2_deduplicatesIdenticalContentAndMergesTagLabels() {
        val id3 = buildId3v24(
            frames = listOf(
                buildUsltFrame(lineLrc),
                buildTxxxFrame("LYRICS", lineLrc),
            )
        )

        val parsed = EmbeddedMediaMetadataExtractor.parseId3v2(id3)

        assertEquals(1, parsed.allLyrics.size)
        assertEquals(lineLrc, parsed.allLyrics.first().content)
        assertEquals("USLT / TXXX:LYRICS", parsed.allLyrics.first().tagLabel)
    }

    private fun buildFlacWithComments(comments: List<String>): ByteArray {
        val vcOut = ByteArrayOutputStream()
        writeLeInt(vcOut, 0)
        writeLeInt(vcOut, comments.size)
        comments.forEach { comment ->
            val bytes = comment.toByteArray(Charsets.UTF_8)
            writeLeInt(vcOut, bytes.size)
            vcOut.write(bytes)
        }
        val vcBytes = vcOut.toByteArray()
        return ByteArrayOutputStream().apply {
            write("fLaC".toByteArray(Charsets.ISO_8859_1))
            write(0x80 or 4)
            write((vcBytes.size ushr 16) and 0xFF)
            write((vcBytes.size ushr 8) and 0xFF)
            write(vcBytes.size and 0xFF)
            write(vcBytes)
        }.toByteArray()
    }

    private fun buildId3v24(frames: List<ByteArray>): ByteArray {
        val body = ByteArrayOutputStream().apply {
            frames.forEach { write(it) }
        }.toByteArray()
        return ByteArrayOutputStream().apply {
            write("ID3".toByteArray(Charsets.ISO_8859_1))
            write(4)
            write(0)
            write(0)
            writeSyncSafe(this, body.size)
            write(body)
        }.toByteArray()
    }

    private fun buildFrame(id: String, payload: ByteArray): ByteArray {
        return ByteArrayOutputStream().apply {
            write(id.toByteArray(Charsets.ISO_8859_1))
            writeSyncSafe(this, payload.size)
            write(0)
            write(0)
            write(payload)
        }.toByteArray()
    }

    private fun buildUsltFrame(text: String): ByteArray {
        val payload = ByteArrayOutputStream().apply {
            write(3)
            write("eng".toByteArray(Charsets.ISO_8859_1))
            write(0)
            write(text.toByteArray(Charsets.UTF_8))
        }.toByteArray()
        return buildFrame("USLT", payload)
    }

    private fun buildTxxxFrame(desc: String, text: String): ByteArray {
        val payload = ByteArrayOutputStream().apply {
            write(3)
            write(desc.toByteArray(Charsets.UTF_8))
            write(0)
            write(text.toByteArray(Charsets.UTF_8))
        }.toByteArray()
        return buildFrame("TXXX", payload)
    }

    private fun buildSyltFrame(lines: List<Pair<Int, String>>): ByteArray {
        val payload = ByteArrayOutputStream().apply {
            write(3)
            write("eng".toByteArray(Charsets.ISO_8859_1))
            write(2) // milliseconds
            write(1) // lyrics
            write(0) // empty description terminator
            lines.forEach { (ms, line) ->
                write(line.toByteArray(Charsets.UTF_8))
                write(0)
                writeBeInt(this, ms)
            }
        }.toByteArray()
        return buildFrame("SYLT", payload)
    }

    private fun writeSyncSafe(out: ByteArrayOutputStream, v: Int) {
        out.write((v ushr 21) and 0x7F)
        out.write((v ushr 14) and 0x7F)
        out.write((v ushr 7) and 0x7F)
        out.write(v and 0x7F)
    }

    private fun writeLeInt(out: ByteArrayOutputStream, v: Int) {
        out.write(v and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 24) and 0xFF)
    }

    private fun writeBeInt(out: ByteArrayOutputStream, v: Int) {
        out.write((v ushr 24) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }
}
