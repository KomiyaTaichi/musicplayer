package com.example

import com.example.parser.EmbeddedMediaMetadataExtractor
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WavTagExtractionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun parseWav_readsTrailingLowercaseId3v24ChunkAfterData() {
        val cover = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x01, 0x02)
        val lyrics = "[00:01.00]Wave line one\n[00:02.00]Wave line two"
        val id3 = buildId3v24(
            frames = listOf(
                buildTextFrameV24("TIT2", "夜明けの波"),
                buildTextFrameV24("TPE1", "青鳥飛魚"),
                buildTextFrameV24("TPE2", "Various Artists"),
                buildTextFrameV24("TALB", "Sea Breeze"),
                buildTextFrameV24("TRCK", "3/12"),
                buildTextFrameV24("TPOS", "2/2"),
                buildUsltFrameV24(lyrics),
                buildTxxxFrameV24("REPLAYGAIN_TRACK_GAIN", "-4.50 dB"),
                buildTxxxFrameV24("REPLAYGAIN_TRACK_PEAK", "0.95"),
                buildApicFrameV24("image/jpeg", cover),
            ),
        )
        val wav = buildWav(
            chunks = listOf(
                "fmt " to buildPcmFmt(sampleRate = 48_000, bitDepth = 24, channels = 2),
                "data" to ByteArray(288), // 1 ms at 48kHz * 24-bit * 2ch (288 B/ms)
                "id3 " to id3,
            ),
        )

        val withCover = EmbeddedMediaMetadataExtractor.parseWav(wav, includeCover = true)
        assertEquals("夜明けの波", withCover.title)
        assertEquals("青鳥飛魚", withCover.artist)
        assertEquals("Various Artists", withCover.albumArtist)
        assertEquals("Sea Breeze", withCover.album)
        assertEquals(3, withCover.trackNumber)
        assertEquals(2, withCover.discNumber)
        assertEquals(lyrics, withCover.lyrics)
        assertEquals(-4.5f, withCover.replayGain.gainDb ?: 0f, 0.001f)
        assertEquals(0.95f, withCover.replayGain.peak ?: 0f, 0.001f)
        assertArrayEquals(cover, withCover.coverBytes)

        val withoutCover = EmbeddedMediaMetadataExtractor.parseWav(wav, includeCover = false)
        assertEquals("夜明けの波", withoutCover.title)
        assertNull(withoutCover.coverBytes)
    }

    @Test
    fun parseWav_readsUppercaseId3v23ChunkWithUtf16AndOddPadding() {
        val id3 = buildId3v23Utf16(
            frames = listOf(
                "TIT2" to "星降る夜",
                "TPE1" to "テスト歌手",
                "TALB" to "深夜アルバム",
                "TRCK" to "07/10",
            ),
        )
        val wav = buildWav(
            chunks = listOf(
                "fmt " to buildPcmFmt(sampleRate = 44_100, bitDepth = 16, channels = 2),
                // Odd-sized data chunk (padded with 0x00)
                "data" to ByteArray(101),
                // Uppercase `ID3 ` chunk id
                "ID3 " to id3,
            ),
        )

        val parsed = EmbeddedMediaMetadataExtractor.parseWav(wav)
        assertEquals("星降る夜", parsed.title)
        assertEquals("テスト歌手", parsed.artist)
        assertEquals("深夜アルバム", parsed.album)
        assertEquals(7, parsed.trackNumber)
    }

    @Test
    fun parseWav_readsListInfoWithUtf8AndUnpaddedOddSubChunk() {
        val listPayload = buildListInfo(
            entries = listOf(
                "INAM" to "海洋之歌",
                "IART" to "海風樂團",
                "IPRD" to "蔚藍精選",
                "ITRK" to "5",
            ),
            padOddChunks = false,
        )
        val wav = buildWav(
            chunks = listOf(
                "fmt " to buildPcmFmt(sampleRate = 44_100, bitDepth = 16, channels = 2),
                "data" to ByteArray(64),
                "LIST" to listPayload,
            ),
            padOddChunks = false,
        )

        val parsed = EmbeddedMediaMetadataExtractor.parseWav(wav)
        assertEquals("海洋之歌", parsed.title)
        assertEquals("海風樂團", parsed.artist)
        assertEquals("蔚藍精選", parsed.album)
        assertEquals(5, parsed.trackNumber)
    }

    @Test
    fun parseWav_prefersId3v2OverListInfoRegardlessOfChunkOrderAndFallsBackForMissingFields() {
        val listPayload = buildListInfo(
            entries = listOf(
                "INAM" to "INFO Title",
                "IART" to "INFO Artist",
                "IPRD" to "INFO Album",
                "ITRK" to "9",
            ),
        )
        val id3 = buildId3v24(
            frames = listOf(
                buildTextFrameV24("TIT2", "ID3 Title"),
                buildTextFrameV24("TPE1", "ID3 Artist"),
            ),
        )
        val wav = buildWav(
            chunks = listOf(
                "fmt " to buildPcmFmt(sampleRate = 44_100, bitDepth = 16, channels = 2),
                "LIST" to listPayload,
                "data" to ByteArray(32),
                "id3 " to id3,
            ),
        )

        val parsed = EmbeddedMediaMetadataExtractor.parseWav(wav)
        assertEquals("ID3 Title", parsed.title)
        assertEquals("ID3 Artist", parsed.artist)
        assertEquals("INFO Album", parsed.album)
        assertEquals(9, parsed.trackNumber)
    }

    @Test
    fun parseWav_readsRawUnwrappedTrailingId3v2Tag() {
        val id3 = buildId3v24(
            frames = listOf(
                buildTextFrameV24("TIT2", "Raw Tail Title"),
                buildTextFrameV24("TPE1", "Raw Tail Artist"),
                buildTextFrameV24("TALB", "Raw Tail Album"),
            ),
        )
        val baseWav = buildWav(
            chunks = listOf(
                "fmt " to buildPcmFmt(sampleRate = 44_100, bitDepth = 16, channels = 2),
                "data" to ByteArray(32),
            ),
        )
        val wav = baseWav + id3

        val parsed = EmbeddedMediaMetadataExtractor.parseWav(wav)
        assertEquals("Raw Tail Title", parsed.title)
        assertEquals("Raw Tail Artist", parsed.artist)
        assertEquals("Raw Tail Album", parsed.album)
    }

    @Test
    fun parseWavFromChannel_readsSpecsDurationRf64AndTrailingId3() {
        val cover = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val id3 = buildId3v24(
            frames = listOf(
                buildTextFrameV24("TIT2", "RF64 Song"),
                buildTextFrameV24("TPE1", "RF64 Artist"),
                buildTextFrameV24("TALB", "RF64 Album"),
                buildTextFrameV24("TRCK", "4/8"),
                buildTextFrameV24("TPOS", "1/1"),
                buildApicFrameV24("image/png", cover),
            ),
        )
        val pcmSize = 176_400 // exactly 1000ms at 44.1kHz, 16-bit, stereo
        val ds64 = ByteArrayOutputStream().apply {
            writeLeLong(this, 0L) // riffSize (unused by parser)
            writeLeLong(this, pcmSize.toLong()) // dataSize
            writeLeLong(this, 44_100L) // sampleCount
            writeLeInt(this, 0) // tableLength
        }.toByteArray()
        val wav = buildWav(
            signature = "RF64",
            chunks = listOf(
                "ds64" to ds64,
                "fmt " to buildPcmFmt(sampleRate = 44_100, bitDepth = 16, channels = 2),
                "data" to ByteArray(pcmSize),
                "id3 " to id3,
            ),
            overrideSizeForData = 0xFFFFFFFFL,
        )

        val file: File = tempFolder.newFile("sample_rf64.wav")
        file.writeBytes(wav)

        RandomAccessFile(file, "r").use { raf ->
            val result = EmbeddedMediaMetadataExtractor.parseWavFromChannel(
                ch = raf.channel,
                fileSize = file.length(),
                includeCover = true,
            )
            assertEquals("RF64 Song", result.title)
            assertEquals("RF64 Artist", result.artist)
            assertEquals("RF64 Album", result.album)
            assertEquals(4, result.trackNumber)
            assertEquals(1, result.discNumber)
            assertEquals(1000L, result.durationMs)
            assertEquals("WAV", result.headerSpecs.format)
            assertEquals(44_100, result.headerSpecs.sampleRateHz)
            assertEquals(16, result.headerSpecs.bitDepth)
            assertEquals(2, result.headerSpecs.channels)
            assertEquals(1411, result.headerSpecs.bitrateKbps)
            assertArrayEquals(cover, result.coverBytes)
        }
    }

    @Test
    fun parseWav_readsNullTerminatedId3ChunkId() {
        val id3 = buildId3v24(
            frames = listOf(
                buildTextFrameV24("TIT2", "Null Id3 Title"),
                buildTextFrameV24("TPE1", "Null Id3 Artist"),
                buildTextFrameV24("TALB", "Null Id3 Album"),
            ),
        )
        val wav = buildWav(
            chunks = listOf(
                "fmt " to buildPcmFmt(sampleRate = 44_100, bitDepth = 16, channels = 2),
                "data" to ByteArray(64),
                "id3\u0000" to id3,
            ),
        )

        val parsed = EmbeddedMediaMetadataExtractor.parseWav(wav)
        assertEquals("Null Id3 Title", parsed.title)
        assertEquals("Null Id3 Artist", parsed.artist)
        assertEquals("Null Id3 Album", parsed.album)

        val file: File = tempFolder.newFile("null_id3_chunk.wav")
        file.writeBytes(wav)
        RandomAccessFile(file, "r").use { raf ->
            val chParsed = EmbeddedMediaMetadataExtractor.parseWavFromChannel(
                ch = raf.channel,
                fileSize = file.length(),
                includeCover = true,
            )
            assertEquals("Null Id3 Title", chParsed.title)
            assertEquals("Null Id3 Artist", chParsed.artist)
            assertEquals("Null Id3 Album", chParsed.album)
        }
    }

    @Test
    fun parseWav_skipsStrayZeroPaddingBytesBetweenDataAndId3Chunk() {
        val id3 = buildId3v24(
            frames = listOf(
                buildTextFrameV24("TIT2", "Zero Pad Title"),
                buildTextFrameV24("TPE1", "Zero Pad Artist"),
                buildTextFrameV24("TALB", "Zero Pad Album"),
            ),
        )
        val baseWav = buildWav(
            chunks = listOf(
                "fmt " to buildPcmFmt(sampleRate = 44_100, bitDepth = 16, channels = 2),
                "data" to ByteArray(64),
            ),
        )
        val id3Chunk = ByteArrayOutputStream().apply {
            write("id3 ".toByteArray(Charsets.ISO_8859_1))
            writeLeInt(this, id3.size)
            write(id3)
        }.toByteArray()
        val wav = baseWav + byteArrayOf(0, 0, 0, 0) + id3Chunk

        val parsed = EmbeddedMediaMetadataExtractor.parseWav(wav)
        assertEquals("Zero Pad Title", parsed.title)
        assertEquals("Zero Pad Artist", parsed.artist)
        assertEquals("Zero Pad Album", parsed.album)

        val file: File = tempFolder.newFile("zero_pad.wav")
        file.writeBytes(wav)
        RandomAccessFile(file, "r").use { raf ->
            val chParsed = EmbeddedMediaMetadataExtractor.parseWavFromChannel(
                ch = raf.channel,
                fileSize = file.length(),
                includeCover = true,
            )
            assertEquals("Zero Pad Title", chParsed.title)
            assertEquals("Zero Pad Artist", chParsed.artist)
            assertEquals("Zero Pad Album", chParsed.album)
        }
    }

    @Test
    fun parseWavFromChannel_fallsBackOnLargeGlobalUnsyncId3v23WithoutCover() {
        val id3 = buildId3v23UnsyncWithPadding(
            frames = listOf(
                "TIT2" to "Unsync Big Title",
                "TPE1" to "Unsync Big Artist",
                "TALB" to "Unsync Big Album",
            ),
            paddingBytes = 300 * 1024,
        )
        val wav = buildWav(
            chunks = listOf(
                "fmt " to buildPcmFmt(sampleRate = 48_000, bitDepth = 24, channels = 2),
                "data" to ByteArray(288),
                "id3 " to id3,
            ),
        )

        val file: File = tempFolder.newFile("unsync_big.wav")
        file.writeBytes(wav)
        RandomAccessFile(file, "r").use { raf ->
            val chParsed = EmbeddedMediaMetadataExtractor.parseWavFromChannel(
                ch = raf.channel,
                fileSize = file.length(),
                includeCover = false,
            )
            assertEquals("Unsync Big Title", chParsed.title)
            assertEquals("Unsync Big Artist", chParsed.artist)
            assertEquals("Unsync Big Album", chParsed.album)
            assertNull(chParsed.coverBytes)
        }
    }

    @Test
    fun parseWav_readsId3v22ChunkAndRawTail() {
        val cover = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        val id3v22 = buildId3v22(
            frames = listOf(
                buildTextFrameV22("TT2", "Legacy Title"),
                buildTextFrameV22("TP1", "Legacy Artist"),
                buildTextFrameV22("TP2", "Legacy Album Artist"),
                buildTextFrameV22("TAL", "Legacy Album"),
                buildTextFrameV22("TRK", "2/9"),
                buildTextFrameV22("TPA", "1/2"),
                buildPicFrameV22("JPG", cover),
            ),
        )
        val wavChunk = buildWav(
            chunks = listOf(
                "fmt " to buildPcmFmt(sampleRate = 44_100, bitDepth = 16, channels = 2),
                "data" to ByteArray(64),
                "id3 " to id3v22,
            ),
        )
        val parsedChunk = EmbeddedMediaMetadataExtractor.parseWav(wavChunk, includeCover = true)
        assertEquals("Legacy Title", parsedChunk.title)
        assertEquals("Legacy Artist", parsedChunk.artist)
        assertEquals("Legacy Album Artist", parsedChunk.albumArtist)
        assertEquals("Legacy Album", parsedChunk.album)
        assertEquals(2, parsedChunk.trackNumber)
        assertEquals(1, parsedChunk.discNumber)
        assertArrayEquals(cover, parsedChunk.coverBytes)

        val wavRawTail = buildWav(
            chunks = listOf(
                "fmt " to buildPcmFmt(sampleRate = 44_100, bitDepth = 16, channels = 2),
                "data" to ByteArray(64),
            ),
        ) + id3v22
        val parsedTail = EmbeddedMediaMetadataExtractor.parseWav(wavRawTail, includeCover = true)
        assertEquals("Legacy Title", parsedTail.title)
        assertEquals("Legacy Artist", parsedTail.artist)
        assertArrayEquals(cover, parsedTail.coverBytes)

        val file: File = tempFolder.newFile("id3v22.wav")
        file.writeBytes(wavRawTail)
        RandomAccessFile(file, "r").use { raf ->
            val chParsed = EmbeddedMediaMetadataExtractor.parseWavFromChannel(
                ch = raf.channel,
                fileSize = file.length(),
                includeCover = true,
            )
            assertEquals("Legacy Title", chParsed.title)
            assertEquals("Legacy Artist", chParsed.artist)
            assertArrayEquals(cover, chParsed.coverBytes)
        }
    }

    private fun buildId3v23UnsyncWithPadding(
        frames: List<Pair<String, String>>,
        paddingBytes: Int,
    ): ByteArray {
        val rawBody = ByteArrayOutputStream().apply {
            frames.forEach { (id, value) ->
                val payload = ByteArrayOutputStream().apply {
                    write(1) // UTF-16 with BOM (contains 0xFF 0xFE bytes)
                    write(0xFF)
                    write(0xFE)
                    write(value.toByteArray(Charsets.UTF_16LE))
                }.toByteArray()
                write(id.toByteArray(Charsets.ISO_8859_1))
                writeBeInt(this, payload.size)
                write(0)
                write(0)
                write(payload)
            }
            write(ByteArray(paddingBytes))
        }.toByteArray()
        val unsyncedBody = ByteArrayOutputStream().apply {
            for (i in rawBody.indices) {
                val b = rawBody[i].toInt() and 0xFF
                write(b)
                if (b == 0xFF && i + 1 < rawBody.size) {
                    val next = rawBody[i + 1].toInt() and 0xFF
                    if (next == 0x00 || (next and 0xE0) == 0xE0) {
                        write(0x00)
                    }
                }
            }
        }.toByteArray()
        return ByteArrayOutputStream().apply {
            write("ID3".toByteArray(Charsets.ISO_8859_1))
            write(3)
            write(0)
            write(0x80) // global unsynchronisation flag
            writeSyncSafe(this, unsyncedBody.size)
            write(unsyncedBody)
        }.toByteArray()
    }

    private fun buildId3v22(frames: List<ByteArray>): ByteArray {
        val body = ByteArrayOutputStream().apply {
            frames.forEach { write(it) }
        }.toByteArray()
        return ByteArrayOutputStream().apply {
            write("ID3".toByteArray(Charsets.ISO_8859_1))
            write(2)
            write(0)
            write(0)
            writeSyncSafe(this, body.size)
            write(body)
        }.toByteArray()
    }

    private fun buildFrameV22(id: String, payload: ByteArray): ByteArray {
        return ByteArrayOutputStream().apply {
            write(id.toByteArray(Charsets.ISO_8859_1))
            write((payload.size ushr 16) and 0xFF)
            write((payload.size ushr 8) and 0xFF)
            write(payload.size and 0xFF)
            write(payload)
        }.toByteArray()
    }

    private fun buildTextFrameV22(id: String, value: String): ByteArray {
        val payload = ByteArrayOutputStream().apply {
            write(1) // UTF-16 with BOM
            write(0xFF)
            write(0xFE)
            write(value.toByteArray(Charsets.UTF_16LE))
        }.toByteArray()
        return buildFrameV22(id, payload)
    }

    private fun buildPicFrameV22(format: String, imageBytes: ByteArray): ByteArray {
        val payload = ByteArrayOutputStream().apply {
            write(0) // ISO-8859-1 description
            write(format.toByteArray(Charsets.ISO_8859_1))
            write(3) // front cover
            write(0) // empty description terminator
            write(imageBytes)
        }.toByteArray()
        return buildFrameV22("PIC", payload)
    }

    private fun buildWav(
        signature: String = "RIFF",
        chunks: List<Pair<String, ByteArray>>,
        padOddChunks: Boolean = true,
        overrideSizeForData: Long? = null,
    ): ByteArray {
        val body = ByteArrayOutputStream().apply {
            write("WAVE".toByteArray(Charsets.ISO_8859_1))
            chunks.forEach { (id, payload) ->
                write(id.toByteArray(Charsets.ISO_8859_1))
                val sizeField = if (id == "data" && overrideSizeForData != null) {
                    overrideSizeForData.toInt()
                } else {
                    payload.size
                }
                writeLeInt(this, sizeField)
                write(payload)
                if (padOddChunks && (payload.size and 1) == 1) {
                    write(0)
                }
            }
        }.toByteArray()
        return ByteArrayOutputStream().apply {
            write(signature.toByteArray(Charsets.ISO_8859_1))
            writeLeInt(this, body.size)
            write(body)
        }.toByteArray()
    }

    private fun buildPcmFmt(sampleRate: Int, bitDepth: Int, channels: Int): ByteArray {
        val blockAlign = channels * (bitDepth / 8)
        val byteRate = sampleRate * blockAlign
        return ByteArrayOutputStream().apply {
            writeLeShort(this, 1) // PCM
            writeLeShort(this, channels)
            writeLeInt(this, sampleRate)
            writeLeInt(this, byteRate)
            writeLeShort(this, blockAlign)
            writeLeShort(this, bitDepth)
        }.toByteArray()
    }

    private fun buildListInfo(entries: List<Pair<String, String>>, padOddChunks: Boolean = true): ByteArray {
        return ByteArrayOutputStream().apply {
            write("INFO".toByteArray(Charsets.ISO_8859_1))
            entries.forEach { (id, value) ->
                val raw = value.toByteArray(Charsets.UTF_8) + byteArrayOf(0)
                write(id.toByteArray(Charsets.ISO_8859_1))
                writeLeInt(this, raw.size)
                write(raw)
                if (padOddChunks && (raw.size and 1) == 1) {
                    write(0)
                }
            }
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

    private fun buildId3v23Utf16(frames: List<Pair<String, String>>): ByteArray {
        val body = ByteArrayOutputStream().apply {
            frames.forEach { (id, value) ->
                val payload = ByteArrayOutputStream().apply {
                    write(1) // UTF-16 with BOM
                    write(0xFF)
                    write(0xFE)
                    write(value.toByteArray(Charsets.UTF_16LE))
                }.toByteArray()
                write(id.toByteArray(Charsets.ISO_8859_1))
                writeBeInt(this, payload.size)
                write(0)
                write(0)
                write(payload)
            }
        }.toByteArray()
        return ByteArrayOutputStream().apply {
            write("ID3".toByteArray(Charsets.ISO_8859_1))
            write(3)
            write(0)
            write(0)
            writeSyncSafe(this, body.size)
            write(body)
        }.toByteArray()
    }

    private fun buildFrameV24(id: String, payload: ByteArray): ByteArray {
        return ByteArrayOutputStream().apply {
            write(id.toByteArray(Charsets.ISO_8859_1))
            writeSyncSafe(this, payload.size)
            write(0)
            write(0)
            write(payload)
        }.toByteArray()
    }

    private fun buildTextFrameV24(id: String, value: String): ByteArray {
        val payload = ByteArrayOutputStream().apply {
            write(3) // UTF-8
            write(value.toByteArray(Charsets.UTF_8))
        }.toByteArray()
        return buildFrameV24(id, payload)
    }

    private fun buildUsltFrameV24(text: String): ByteArray {
        val payload = ByteArrayOutputStream().apply {
            write(3)
            write("eng".toByteArray(Charsets.ISO_8859_1))
            write(0)
            write(text.toByteArray(Charsets.UTF_8))
        }.toByteArray()
        return buildFrameV24("USLT", payload)
    }

    private fun buildTxxxFrameV24(desc: String, text: String): ByteArray {
        val payload = ByteArrayOutputStream().apply {
            write(3)
            write(desc.toByteArray(Charsets.UTF_8))
            write(0)
            write(text.toByteArray(Charsets.UTF_8))
        }.toByteArray()
        return buildFrameV24("TXXX", payload)
    }

    private fun buildApicFrameV24(mime: String, imageBytes: ByteArray): ByteArray {
        val payload = ByteArrayOutputStream().apply {
            write(3)
            write(mime.toByteArray(Charsets.ISO_8859_1))
            write(0)
            write(3) // front cover
            write(0) // empty description
            write(imageBytes)
        }.toByteArray()
        return buildFrameV24("APIC", payload)
    }

    private fun writeSyncSafe(out: ByteArrayOutputStream, v: Int) {
        out.write((v ushr 21) and 0x7F)
        out.write((v ushr 14) and 0x7F)
        out.write((v ushr 7) and 0x7F)
        out.write(v and 0x7F)
    }

    private fun writeLeShort(out: ByteArrayOutputStream, v: Int) {
        out.write(v and 0xFF)
        out.write((v ushr 8) and 0xFF)
    }

    private fun writeLeInt(out: ByteArrayOutputStream, v: Int) {
        out.write(v and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 24) and 0xFF)
    }

    private fun writeLeLong(out: ByteArrayOutputStream, v: Long) {
        for (shift in 0..56 step 8) {
            out.write(((v ushr shift) and 0xFFL).toInt())
        }
    }

    private fun writeBeInt(out: ByteArrayOutputStream, v: Int) {
        out.write((v ushr 24) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }
}
