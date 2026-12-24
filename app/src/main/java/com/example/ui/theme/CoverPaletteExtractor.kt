package com.example.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import java.util.Collections
import java.util.LinkedHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

@Immutable
data class ExtractedCoverColors(
    val auraPrimary: Color,
    val auraSecondary: Color,
    val auraTertiary: Color,
    val readableLyricAccent: Color,
    val readableLyricEnd: Color,
    val readableRubyTint: Color,
    val readableGlow: Color,
)

/**
 * Pure-Kotlin cover palette extractor that derives:
 * 1. Low-glare, darkened ambient aura colors safe for dark-mode backgrounds.
 * 2. High-contrast, WCAG-safe readable karaoke sweep colors for active lyrics.
 */
object CoverPaletteExtractor {

    private const val MAX_CACHE_ENTRIES = 64
    private val cache: MutableMap<String, ExtractedCoverColors> = Collections.synchronizedMap(
        object : LinkedHashMap<String, ExtractedCoverColors>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ExtractedCoverColors>?): Boolean {
                return size > MAX_CACHE_ENTRIES
            }
        }
    )

    // Conservative worst-case dark ambient canvas luminance (#1B2030) to guarantee legibility even atop glow orbs.
    private val worstCaseBackdropLuminance = relativeLuminance(
        r = 0x1B / 255f,
        g = 0x20 / 255f,
        b = 0x30 / 255f,
    )
    private const val MIN_LYRIC_CONTRAST_RATIO = 7.2

    fun peekExactCached(coverUri: String?): ExtractedCoverColors? {
        if (coverUri.isNullOrBlank()) return null
        return cache[coverUri]
    }

    fun peekFallbackCached(coverUri: String?): ExtractedCoverColors? {
        if (coverUri.isNullOrBlank()) return null
        cache[coverUri]?.let { return it }
        val base = coverUri.substringBefore('?')
        if (base != coverUri) {
            cache[base]?.let { return it }
        }
        return null
    }

    suspend fun extractFromCoverUri(context: Context, coverUri: String?): ExtractedCoverColors? {
        if (coverUri.isNullOrBlank()) return null
        cache[coverUri]?.let { return it }

        val result = withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(coverUri)
                    .size(64, 64)
                    .scale(Scale.FIT)
                    .allowHardware(false)
                    .build()
                val res = context.imageLoader.execute(request)
                val drawable = (res as? SuccessResult)?.drawable ?: return@runCatching null
                val bitmap = (drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
                val argb = sampleBitmapPixels(bitmap)
                extractFromArgbPixels(argb)
            }.getOrNull()
        }

        if (result != null) {
            cache[coverUri] = result
        }
        return result
    }

    private fun sampleBitmapPixels(bitmap: Bitmap): IntArray {
        val scaled = if (bitmap.width > 64 || bitmap.height > 64) {
            Bitmap.createScaledBitmap(bitmap, 48, 48, true)
        } else {
            bitmap
        }
        val pixels = IntArray(scaled.width * scaled.height)
        scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
        if (scaled !== bitmap) scaled.recycle()
        return pixels
    }

    /**
     * Extracts ambient aura hues and a guaranteed-readable active lyric color from ARGB pixels.
     * Exposed as internal so JVM unit tests can validate contrast & hue logic without Android Bitmap.
     */
    internal fun extractFromArgbPixels(pixels: IntArray): ExtractedCoverColors {
        val bucketCount = 24
        val bucketWeight = DoubleArray(bucketCount)
        val bucketR = DoubleArray(bucketCount)
        val bucketG = DoubleArray(bucketCount)
        val bucketB = DoubleArray(bucketCount)
        val bucketSatSum = DoubleArray(bucketCount)

        var totalSamples = 0
        var chromaticSamples = 0
        var avgR = 0.0
        var avgG = 0.0
        var avgB = 0.0

        for (pixel in pixels) {
            val a = (pixel ushr 24) and 0xFF
            if (a < 128) continue
            val r = ((pixel ushr 16) and 0xFF) / 255f
            val g = ((pixel ushr 8) and 0xFF) / 255f
            val b = (pixel and 0xFF) / 255f

            totalSamples++
            avgR += r
            avgG += g
            avgB += b

            val hsv = rgbToHsv(r, g, b)
            val h = hsv[0]
            val s = hsv[1]
            val v = hsv[2]

            // Down-weight near-black shadows and blown-out pure whites so actual cover color wins
            val isNeutralExtreme = v < 0.08f || (v > 0.96f && s < 0.08f)
            if (isNeutralExtreme || s < 0.12f) continue

            chromaticSamples++
            val bucket = (((h / 360f) * bucketCount).toInt()).coerceIn(0, bucketCount - 1)
            val lumPreference = 1.0 - abs(v - 0.55f) * 0.6
            val weight = (0.25 + s * 1.35) * lumPreference
            bucketWeight[bucket] += weight
            bucketR[bucket] += r * weight
            bucketG[bucket] += g * weight
            bucketB[bucket] += b * weight
            bucketSatSum[bucket] += s * weight
        }

        // Monochrome / grayscale / nearly empty fallback
        if (totalSamples == 0 || chromaticSamples < max(4, (totalSamples * 0.04f).toInt())) {
            val baseTone = if (totalSamples > 0) {
                ((avgR + avgG + avgB) / (totalSamples * 3.0)).toFloat().coerceIn(0.20f, 0.42f)
            } else {
                0.28f
            }
            val aura1 = hsvToColor(218f, 0.18f, baseTone.coerceIn(0.18f, 0.30f))
            val aura2 = hsvToColor(250f, 0.14f, (baseTone * 0.85f).coerceIn(0.15f, 0.25f))
            val aura3 = hsvToColor(198f, 0.16f, (baseTone * 0.78f).coerceIn(0.14f, 0.24f))
            val lyricPrimary = ensureReadableLyricAccent(212f, 0.10f, 0.95f)
            val lyricEnd = ensureReadableLyricAccent(200f, 0.06f, 0.98f)
            return ExtractedCoverColors(
                auraPrimary = aura1,
                auraSecondary = aura2,
                auraTertiary = aura3,
                readableLyricAccent = lyricPrimary,
                readableLyricEnd = lyricEnd,
                readableRubyTint = blendTowardWhite(lyricPrimary, 0.30f),
                readableGlow = hsvToColor(212f, 0.28f, 0.78f),
            )
        }

        val sortedBuckets = (0 until bucketCount)
            .filter { bucketWeight[it] > 0.0 }
            .sortedByDescending { bucketWeight[it] }

        val primaryIdx = sortedBuckets.first()
        val primaryHsv = bucketAverageHsv(primaryIdx, bucketR, bucketG, bucketB, bucketWeight)

        val secondaryIdx = sortedBuckets.drop(1).firstOrNull { idx ->
            val candidateHsv = bucketAverageHsv(idx, bucketR, bucketG, bucketB, bucketWeight)
            hueDistance(primaryHsv[0], candidateHsv[0]) >= 38f &&
                bucketWeight[idx] >= bucketWeight[primaryIdx] * 0.16
        }
        val secondaryHsv = if (secondaryIdx != null) {
            bucketAverageHsv(secondaryIdx, bucketR, bucketG, bucketB, bucketWeight)
        } else {
            floatArrayOf((primaryHsv[0] + 42f) % 360f, (primaryHsv[1] * 0.85f).coerceAtLeast(0.28f), primaryHsv[2])
        }

        val tertiaryIdx = sortedBuckets.drop(1).firstOrNull { idx ->
            if (idx == secondaryIdx) return@firstOrNull false
            val candidateHsv = bucketAverageHsv(idx, bucketR, bucketG, bucketB, bucketWeight)
            hueDistance(primaryHsv[0], candidateHsv[0]) >= 34f &&
                hueDistance(secondaryHsv[0], candidateHsv[0]) >= 34f &&
                bucketWeight[idx] >= bucketWeight[primaryIdx] * 0.12
        }
        val tertiaryHsv = if (tertiaryIdx != null) {
            bucketAverageHsv(tertiaryIdx, bucketR, bucketG, bucketB, bucketWeight)
        } else {
            floatArrayOf((primaryHsv[0] + 324f) % 360f, (primaryHsv[1] * 0.75f).coerceAtLeast(0.22f), primaryHsv[2])
        }

        // Clamp ambient aura brightness & saturation so dark-mode background stays velvety & never glaring
        val auraPrimary = dimForDarkAura(primaryHsv[0], primaryHsv[1], primaryHsv[2], maxV = 0.42f, minV = 0.20f, maxS = 0.56f)
        val auraSecondary = dimForDarkAura(secondaryHsv[0], secondaryHsv[1], secondaryHsv[2], maxV = 0.36f, minV = 0.17f, maxS = 0.52f)
        val auraTertiary = dimForDarkAura(tertiaryHsv[0], tertiaryHsv[1], tertiaryHsv[2], maxV = 0.32f, minV = 0.15f, maxS = 0.48f)

        // Derive high-contrast, comfortable-to-read active lyric sweep color
        val lyricAccent = ensureReadableLyricAccent(
            hue = primaryHsv[0],
            saturation = primaryHsv[1].coerceIn(0.28f, 0.58f),
            value = max(primaryHsv[2], 0.86f),
        )
        val lyricEnd = ensureReadableLyricAccent(
            hue = secondaryHsv[0],
            saturation = secondaryHsv[1].coerceIn(0.20f, 0.48f),
            value = max(secondaryHsv[2], 0.90f),
        )
        val rubyTint = blendTowardWhite(lyricAccent, 0.34f)
        val glow = ensureReadableLyricAccent(
            hue = primaryHsv[0],
            saturation = primaryHsv[1].coerceIn(0.32f, 0.62f),
            value = 0.88f,
        )

        return ExtractedCoverColors(
            auraPrimary = auraPrimary,
            auraSecondary = auraSecondary,
            auraTertiary = auraTertiary,
            readableLyricAccent = lyricAccent,
            readableLyricEnd = lyricEnd,
            readableRubyTint = rubyTint,
            readableGlow = glow,
        )
    }

    /**
     * Produces a dimmed ambient color from raw cover RGB/Hex fallback values.
     */
    fun dimFallbackColor(color: Color, maxValue: Float = 0.40f, maxSaturation: Float = 0.54f): Color {
        val hsv = rgbToHsv(color.red, color.green, color.blue)
        return dimForDarkAura(hsv[0], hsv[1], hsv[2], maxV = maxValue, minV = 0.18f, maxS = maxSaturation)
    }

    internal fun dimForDarkAura(
        hue: Float,
        saturation: Float,
        value: Float,
        maxV: Float,
        minV: Float,
        maxS: Float,
    ): Color {
        val clampedS = saturation.coerceIn(0.14f, maxS)
        val clampedV = value.coerceIn(minV, maxV)
        return hsvToColor(hue, clampedS, clampedV)
    }

    /**
     * Iteratively lifts brightness and gently softens saturation toward luminous white until
     * WCAG contrast ratio against [worstCaseBackdropLuminance] meets [MIN_LYRIC_CONTRAST_RATIO].
     */
    internal fun ensureReadableLyricAccent(
        hue: Float,
        saturation: Float,
        value: Float,
    ): Color {
        var s = saturation.coerceIn(0.06f, 0.60f)
        var v = value.coerceIn(0.72f, 0.98f)
        var color = hsvToColor(hue, s, v)
        if (contrastWithBackdrop(color) >= MIN_LYRIC_CONTRAST_RATIO) return color

        // Step 1: raise HSV value up to 0.98
        while (v < 0.98f && contrastWithBackdrop(color) < MIN_LYRIC_CONTRAST_RATIO) {
            v = (v + 0.04f).coerceAtMost(0.98f)
            color = hsvToColor(hue, s, v)
        }
        if (contrastWithBackdrop(color) >= MIN_LYRIC_CONTRAST_RATIO) return color

        // Step 2: blend gradually toward soft frost white (#F4F7FC) for deep hues (blue/indigo/red)
        var blend = 0.08f
        while (blend <= 0.85f) {
            val blended = blendTowardWhite(hsvToColor(hue, s, v), blend)
            if (contrastWithBackdrop(blended) >= MIN_LYRIC_CONTRAST_RATIO) return blended
            blend += 0.06f
        }
        return Color(0xFFF0F4FC)
    }

    internal fun contrastWithBackdrop(color: Color): Double {
        val lum = relativeLuminance(color.red, color.green, color.blue)
        return contrastRatio(lum, worstCaseBackdropLuminance)
    }

    internal fun relativeLuminance(r: Float, g: Float, b: Float): Double {
        return 0.2126 * linearize(r) + 0.7152 * linearize(g) + 0.0722 * linearize(b)
    }

    internal fun contrastRatio(lumA: Double, lumB: Double): Double {
        val lighter = max(lumA, lumB)
        val darker = min(lumA, lumB)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun linearize(channel: Float): Double {
        val c = channel.coerceIn(0f, 1f).toDouble()
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun bucketAverageHsv(
        idx: Int,
        bucketR: DoubleArray,
        bucketG: DoubleArray,
        bucketB: DoubleArray,
        bucketWeight: DoubleArray,
    ): FloatArray {
        val w = bucketWeight[idx].coerceAtLeast(1e-6)
        return rgbToHsv(
            (bucketR[idx] / w).toFloat().coerceIn(0f, 1f),
            (bucketG[idx] / w).toFloat().coerceIn(0f, 1f),
            (bucketB[idx] / w).toFloat().coerceIn(0f, 1f),
        )
    }

    private fun hueDistance(h1: Float, h2: Float): Float {
        val d = abs(h1 - h2) % 360f
        return if (d > 180f) 360f - d else d
    }

    private fun blendTowardWhite(color: Color, fraction: Float): Color {
        val f = fraction.coerceIn(0f, 1f)
        val targetR = 0.96f
        val targetG = 0.97f
        val targetB = 0.99f
        return Color(
            red = color.red + (targetR - color.red) * f,
            green = color.green + (targetG - color.green) * f,
            blue = color.blue + (targetB - color.blue) * f,
            alpha = 1f,
        )
    }

    internal fun rgbToHsv(r: Float, g: Float, b: Float): FloatArray {
        val cMax = max(r, max(g, b))
        val cMin = min(r, min(g, b))
        val delta = cMax - cMin

        val h = when {
            delta < 1e-5f -> 0f
            cMax == r -> (60f * (((g - b) / delta) % 6f)).let { if (it < 0f) it + 360f else it }
            cMax == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        val s = if (cMax < 1e-5f) 0f else delta / cMax
        return floatArrayOf(h, s, cMax)
    }

    internal fun hsvToColor(h: Float, s: Float, v: Float): Color {
        val normH = ((h % 360f) + 360f) % 360f
        val c = v * s
        val x = c * (1f - abs((normH / 60f) % 2f - 1f))
        val m = v - c
        val (r1, g1, b1) = when {
            normH < 60f -> Triple(c, x, 0f)
            normH < 120f -> Triple(x, c, 0f)
            normH < 180f -> Triple(0f, c, x)
            normH < 240f -> Triple(0f, x, c)
            normH < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color(
            red = (r1 + m).coerceIn(0f, 1f),
            green = (g1 + m).coerceIn(0f, 1f),
            blue = (b1 + m).coerceIn(0f, 1f),
            alpha = 1f,
        )
    }
}

@Composable
fun rememberCoverColors(coverUri: String?): ExtractedCoverColors? {
    val context = LocalContext.current
    var colors by remember {
        mutableStateOf(CoverPaletteExtractor.peekFallbackCached(coverUri))
    }

    LaunchedEffect(coverUri) {
        if (coverUri.isNullOrBlank()) {
            colors = null
            return@LaunchedEffect
        }
        CoverPaletteExtractor.peekExactCached(coverUri)?.let { cached ->
            colors = cached
            return@LaunchedEffect
        }
        val extracted = CoverPaletteExtractor.extractFromCoverUri(context, coverUri)
        if (extracted != null) {
            colors = extracted
        }
    }

    return colors
}
