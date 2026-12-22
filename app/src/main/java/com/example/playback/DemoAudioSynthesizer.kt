package com.example.playback

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Generates gentle ambient electric-piano/pad WAV files cached in [Context.cacheDir]
 * so bundled TTML showcase tracks play real soothing audio through ExoPlayer without network access.
 */
object DemoAudioSynthesizer {

    private const val SAMPLE_RATE = 22_050

    suspend fun getOrCreateDemoWav(context: Context, trackId: String, durationMs: Long = 36_000L): File =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "demo_audio").apply { mkdirs() }
            val outFile = File(dir, "$trackId.wav")
            if (outFile.exists() && outFile.length() > 1024L) return@withContext outFile

            val chords = when (trackId) {
                "demo_midnight_tokyo" -> listOf(
                    doubleArrayOf(220.0, 261.63, 329.63, 392.0),   // Am7
                    doubleArrayOf(174.61, 220.0, 261.63, 329.63),  // Fmaj7
                    doubleArrayOf(196.0, 246.94, 293.66, 392.0),   // G6
                    doubleArrayOf(164.81, 196.0, 246.94, 293.66),  // Em7
                )
                "demo_paper_lanterns" -> listOf(
                    doubleArrayOf(261.63, 329.63, 392.0, 493.88),  // Cmaj7
                    doubleArrayOf(220.0, 261.63, 329.63, 440.0),   // Am
                    doubleArrayOf(174.61, 220.0, 261.63, 349.23),  // Fmaj
                    doubleArrayOf(196.0, 246.94, 293.66, 392.0),   // G
                )
                else -> listOf(
                    doubleArrayOf(196.0, 246.94, 293.66, 369.99),  // Gmaj7
                    doubleArrayOf(164.81, 196.0, 246.94, 293.66),  // Em7
                    doubleArrayOf(130.81, 196.0, 246.94, 329.63),  // Cmaj7
                    doubleArrayOf(146.83, 220.0, 261.63, 329.63),  // D9sus4
                )
            }

            val totalSamples = ((durationMs / 1000.0) * SAMPLE_RATE).toInt()
            val pcmData = ByteArray(totalSamples * 2)
            val byteBuf = ByteBuffer.wrap(pcmData).order(ByteOrder.LITTLE_ENDIAN)

            val chordSeconds = 3.0
            val samplesPerChord = (chordSeconds * SAMPLE_RATE).toInt()

            for (i in 0 until totalSamples) {
                val chordIdx = (i / samplesPerChord) % chords.size
                val localIdx = i % samplesPerChord
                val localSec = localIdx.toDouble() / SAMPLE_RATE
                val globalSec = i.toDouble() / SAMPLE_RATE

                // Smooth attack + gentle decay envelope for each chord
                val attack = (localSec / 0.14).coerceIn(0.0, 1.0)
                val decay = exp(-localSec * 0.65)
                val env = attack * decay

                val chord = chords[chordIdx]
                var sampleVal = 0.0
                for (n in chord.indices) {
                    val freq = chord[n]
                    // Slight shimmer detune + warm second harmonic
                    val noteAttack = ((localSec - n * 0.09) / 0.08).coerceIn(0.0, 1.0)
                    val tone = sin(2.0 * PI * freq * globalSec) * 0.72 +
                        sin(2.0 * PI * (freq * 2.0) * globalSec) * 0.14 +
                        sin(2.0 * PI * (freq * 0.5) * globalSec) * 0.14
                    sampleVal += tone * noteAttack * env
                }

                // Soft sparkling upper melody note every 1.5s
                val melPeriod = (1.5 * SAMPLE_RATE).toInt()
                val melLocal = i % melPeriod
                val melSec = melLocal.toDouble() / SAMPLE_RATE
                val melNoteIdx = ((i / melPeriod) + chordIdx) % chord.size
                val melFreq = chord[melNoteIdx] * 2.0
                val melEnv = (melSec / 0.04).coerceIn(0.0, 1.0) * exp(-melSec * 2.4)
                val melTone = sin(2.0 * PI * melFreq * globalSec) * melEnv * 0.22

                // Gentle fade-in and fade-out at track boundaries
                val fadeIn = (globalSec / 0.5).coerceIn(0.0, 1.0)
                val fadeOut = ((durationMs / 1000.0 - globalSec) / 1.5).coerceIn(0.0, 1.0)

                val mixed = ((sampleVal / chord.size) * 0.55 + melTone) * fadeIn * fadeOut
                val pcm16 = (mixed.coerceIn(-0.95, 0.95) * Short.MAX_VALUE).toInt().toShort()
                byteBuf.putShort(pcm16)
            }

            FileOutputStream(outFile).use { out ->
                out.write(buildWavHeader(pcmData.size, SAMPLE_RATE, channels = 1, bitsPerSample = 16))
                out.write(pcmData)
            }
            outFile
        }

    private fun buildWavHeader(
        pcmByteLength: Int,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int,
    ): ByteArray {
        val totalDataLen = pcmByteLength + 36
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(totalDataLen)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16) // PCM chunk size
        header.putShort(1.toShort()) // Audio format = PCM
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(byteRate)
        header.putShort((channels * bitsPerSample / 8).toShort())
        header.putShort(bitsPerSample.toShort())
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(pcmByteLength)
        return header.array()
    }
}
