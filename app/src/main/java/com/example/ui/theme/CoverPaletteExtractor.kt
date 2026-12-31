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
import coil.request.CachePolicy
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
    val vividPrimary: Color = readableLyricAccent,
    val vividSecondary: Color = readableLyricEnd,
    val averageLuminance: Float = 0.25f,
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

    // Conservative tinted light ambient canvas luminance (#E6EAF2) to guarantee crisp dark text atop pastel orbs.
    private val worstCaseLightBackdropLuminance = relativeLuminance(
        r = 0xE6 / 255f,
        g = 0xEA / 255f,
        b = 0xF2 / 255f,
    )
    private const val MIN_LIGHT_LYRIC_CONTRAST_RATIO = 5.4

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

    fun clearCache() {
        cache.clear()
    }

    fun removeCacheForUri(coverUri: String?) {
        val raw = coverUri?.trim()?.takeIf { it.isNotEmpty() } ?: return
        val base = raw.substringBefore('?')
        val prefix = "$base?"
        synchronized(cache) {
            cache.remove(raw)
            if (base != raw) {
                cache.remove(base)
            }
            val iterator = cache.keys.iterator()
            while (iterator.hasNext()) {
                if (iterator.next().startsWith(prefix)) {
                    iterator.remove()
                }
            }
        }
    }

    suspend fun extractFromCoverUri(
        context: Context,
        coverUri: String?,
        refreshVersion: Int = 0,
    ): ExtractedCoverColors? {
        if (coverUri.isNullOrBlank()) return null
        val paletteKey = if (refreshVersion > 0) "$coverUri|v=$refreshVersion" else coverUri
        cache[paletteKey]?.let { return it }

        val result = withContext(Dispatchers.IO) {
            runCatching {
                val isLocalFile = coverUri.startsWith("file://", ignoreCase = true) || coverUri.startsWith("/")
                val coilKey = "$coverUri|v=$refreshVersion|s=palette64"
                val request = ImageRequest.Builder(context)
                    .data(coverUri)
                    .memoryCacheKey(coilKey)
                    .diskCacheKey(coilKey)
                    .apply {
                        if (isLocalFile) {
                            diskCachePolicy(CachePolicy.DISABLED)
                        }
                    }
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
            cache[paletteKey] = result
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
            val isNeutralExtreme = v < 0.10f || (v > 0.96f && s < 0.08f)
            if (isNeutralExtreme || s < 0.12f) continue

            chromaticSamples++
            val bucket = (((h / 360f) * bucketCount).toInt()).coerceIn(0, bucketCount - 1)
            val lumPreference = (1.0 - abs(v - 0.56f) * 0.72).coerceAtLeast(0.28)
            val satWeight = 0.25 + s * 1.40
            // Gently attenuate extreme neon yellows/cyans that look harsh when sampled as a raw dominant hue
            val rawLum = relativeLuminance(r, g, b)
            val glarePenalty = if (rawLum > 0.72) 0.78 else 1.0
            val weight = satWeight * lumPreference * glarePenalty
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
            val avgLum = if (totalSamples > 0) {
                relativeLuminance(
                    (avgR / totalSamples).toFloat(),
                    (avgG / totalSamples).toFloat(),
                    (avgB / totalSamples).toFloat(),
                ).toFloat().coerceIn(0f, 1f)
            } else {
                0.25f
            }
            return ExtractedCoverColors(
                auraPrimary = aura1,
                auraSecondary = aura2,
                auraTertiary = aura3,
                readableLyricAccent = lyricPrimary,
                readableLyricEnd = lyricEnd,
                readableRubyTint = blendTowardWhite(lyricPrimary, 0.30f),
                readableGlow = hsvToColor(212f, 0.28f, 0.78f),
                vividPrimary = hsvToColor(212f, 0.32f, 0.74f),
                vividSecondary = hsvToColor(200f, 0.24f, 0.78f),
                averageLuminance = avgLum,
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

        // Clamp ambient aura brightness, saturation, and relative luminance so even yellow/cyan covers stay velvety
        val auraPrimary = dimForDarkAura(
            hue = primaryHsv[0],
            saturation = primaryHsv[1],
            value = primaryHsv[2],
            maxV = 0.42f,
            minV = 0.20f,
            maxS = 0.56f,
            maxLuminance = 0.065,
        )
        val auraSecondary = dimForDarkAura(
            hue = secondaryHsv[0],
            saturation = secondaryHsv[1],
            value = secondaryHsv[2],
            maxV = 0.36f,
            minV = 0.17f,
            maxS = 0.52f,
            maxLuminance = 0.048,
        )
        val auraTertiary = dimForDarkAura(
            hue = tertiaryHsv[0],
            saturation = tertiaryHsv[1],
            value = tertiaryHsv[2],
            maxV = 0.32f,
            minV = 0.15f,
            maxS = 0.48f,
            maxLuminance = 0.038,
        )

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

        val vividPrimary = hsvToColor(
            h = primaryHsv[0],
            s = primaryHsv[1].coerceIn(0.32f, 0.88f),
            v = primaryHsv[2].coerceIn(0.58f, 0.94f),
        )
        val vividSecondary = hsvToColor(
            h = secondaryHsv[0],
            s = secondaryHsv[1].coerceIn(0.28f, 0.82f),
            v = secondaryHsv[2].coerceIn(0.60f, 0.94f),
        )
        val avgLum = relativeLuminance(
            (avgR / totalSamples).toFloat(),
            (avgG / totalSamples).toFloat(),
            (avgB / totalSamples).toFloat(),
        ).toFloat().coerceIn(0f, 1f)

        return ExtractedCoverColors(
            auraPrimary = auraPrimary,
            auraSecondary = auraSecondary,
            auraTertiary = auraTertiary,
            readableLyricAccent = lyricAccent,
            readableLyricEnd = lyricEnd,
            readableRubyTint = rubyTint,
            readableGlow = glow,
            vividPrimary = vividPrimary,
            vividSecondary = vividSecondary,
            averageLuminance = avgLum,
        )
    }

    /**
     * Produces a dimmed ambient color from raw cover RGB/Hex fallback values.
     */
    fun dimFallbackColor(color: Color, maxValue: Float = 0.40f, maxSaturation: Float = 0.54f): Color {
        val hsv = rgbToHsv(color.red, color.green, color.blue)
        return dimForDarkAura(
            hue = hsv[0],
            saturation = hsv[1],
            value = hsv[2],
            maxV = maxValue,
            minV = 0.18f,
            maxS = maxSaturation,
            maxLuminance = 0.062,
        )
    }

    /**
     * Produces a soft, airy pastel aura color for light-mode backgrounds so dark text stays sharp.
     */
    fun softenForLightAura(color: Color, maxSaturation: Float = 0.44f, minValue: Float = 0.80f): Color {
        val hsv = rgbToHsv(color.red, color.green, color.blue)
        val s = hsv[1].coerceIn(0.08f, maxSaturation)
        val v = hsv[2].coerceIn(minValue, 0.96f)
        return blendTowardWhite(hsvToColor(hsv[0], s, v), 0.24f)
    }

    internal fun dimForDarkAura(
        hue: Float,
        saturation: Float,
        value: Float,
        maxV: Float,
        minV: Float,
        maxS: Float,
        maxLuminance: Double = 0.068,
    ): Color {
        val clampedS = saturation.coerceIn(0.14f, maxS)
        var clampedV = value.coerceIn(minV, maxV)
        var color = hsvToColor(hue, clampedS, clampedV)
        while (clampedV > 0.12f && relativeLuminance(color.red, color.green, color.blue) > maxLuminance) {
            clampedV = (clampedV - 0.025f).coerceAtLeast(0.12f)
            color = hsvToColor(hue, clampedS, clampedV)
        }
        return color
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

    /**
     * Ensures an accent color maintains crisp contrast against a light backdrop by preserving hue
     * while deepening brightness/value (and gently deepening toward slate ink for bright yellow/lime hues).
     */
    internal fun ensureReadableOnLightBackdrop(
        hue: Float,
        saturation: Float,
        value: Float,
        minContrast: Double = MIN_LIGHT_LYRIC_CONTRAST_RATIO,
    ): Color {
        val s = saturation.coerceIn(0.08f, 0.82f)
        var v = value.coerceIn(0.20f, 0.64f)
        var color = hsvToColor(hue, s, v)
        if (contrastWithLightBackdrop(color) >= minContrast) return color

        while (v > 0.16f && contrastWithLightBackdrop(color) < minContrast) {
            v = (v - 0.04f).coerceAtLeast(0.16f)
            color = hsvToColor(hue, s, v)
        }
        if (contrastWithLightBackdrop(color) >= minContrast) return color

        var blend = 0.10f
        while (blend <= 0.85f) {
            val blended = blendTowardInk(hsvToColor(hue, s, v), blend)
            if (contrastWithLightBackdrop(blended) >= minContrast) return blended
            blend += 0.06f
        }
        return Color(0xFF1A2234)
    }

    fun ensureReadableOnDarkColor(color: Color, minContrast: Double = MIN_LYRIC_CONTRAST_RATIO): Color {
        return ensureReadableForeground(
            foreground = color,
            background = Color(0xFF1B2030),
            minContrast = minContrast,
            preferLight = true,
        )
    }

    fun ensureReadableOnLightColor(color: Color, minContrast: Double = MIN_LIGHT_LYRIC_CONTRAST_RATIO): Color {
        return ensureReadableForeground(
            foreground = color,
            background = Color(0xFFE6EAF2),
            minContrast = minContrast,
            preferLight = false,
        )
    }

    /**
     * Produces a vivid, hue-preserving karaoke sweep color for the Lyrics page and Cover mini lyrics.
     * Unlike [ensureReadableLyricAccent], which lifts hues toward frost white for extreme 7.2:1 contrast
     * (and can look washed out against unplayed white text), this keeps saturation rich so the moving
     * sweep edge is unmistakably clear in both dark and light themes while remaining WCAG AA legible.
     */
    fun ensureVibrantSweepColor(baseColor: Color, isDark: Boolean): Color {
        val hsv = rgbToHsv(baseColor.red, baseColor.green, baseColor.blue)
        val hue = hsv[0]
        val isAchromatic = hsv[1] < 0.08f
        if (isDark) {
            if (isAchromatic) return Color.White
            var sat = hsv[1].coerceIn(0.54f, 0.90f)
            var value = hsv[2].coerceIn(0.84f, 0.98f)
            val minContrast = 5.0
            var candidate = hsvToColor(hue, sat, value)
            if (contrastWithBackdrop(candidate) >= minContrast) return candidate

            while (value < 0.99f && contrastWithBackdrop(candidate) < minContrast) {
                value = (value + 0.03f).coerceAtMost(0.99f)
                candidate = hsvToColor(hue, sat, value)
            }
            while (sat > 0.44f && contrastWithBackdrop(candidate) < minContrast) {
                sat = (sat - 0.04f).coerceAtLeast(0.44f)
                candidate = hsvToColor(hue, sat, value)
            }
            return if (contrastWithBackdrop(candidate) >= 4.5) {
                candidate
            } else {
                ensureReadableForeground(candidate, Color(0xFF1B2030), minContrast = 4.6, preferLight = true)
            }
        } else {
            if (isAchromatic) return Color(0xFF1A243C)
            val sat = hsv[1].coerceIn(0.62f, 0.92f)
            var value = hsv[2].coerceIn(0.42f, 0.66f)
            val minContrast = 4.6
            var candidate = hsvToColor(hue, sat, value)
            if (contrastWithLightBackdrop(candidate) >= minContrast) return candidate

            while (value > 0.24f && contrastWithLightBackdrop(candidate) < minContrast) {
                value = (value - 0.04f).coerceAtLeast(0.24f)
                candidate = hsvToColor(hue, sat, value)
            }
            return if (contrastWithLightBackdrop(candidate) >= 4.5) {
                candidate
            } else {
                ensureReadableForeground(candidate, Color(0xFFE6EAF2), minContrast = 4.6, preferLight = false)
            }
        }
    }

    /**
     * Produces a vivid, unmistakable solid fill color for Karaoke Classic lyrics.
     * When a stroke border is active, contrasts against [borderColor] directly (so dark borders keep
     * bright vivid fills even in light mode, and light borders keep deep vivid fills even in dark mode).
     * Avoids bleaching saturated hues into flat white so sung letters remain distinct from unsung white text.
     */
    fun ensureKaraokeFillColor(
        baseColor: Color,
        borderColor: Color,
        hasBorder: Boolean,
        isDarkTheme: Boolean,
    ): Color {
        val referenceBg = if (hasBorder) {
            borderColor
        } else if (isDarkTheme) {
            Color(0xFF141826)
        } else {
            Color(0xFFE8ECF4)
        }
        val refLum = relativeLuminance(referenceBg.red, referenceBg.green, referenceBg.blue)
        val wantBrightFill = refLum < 0.35

        val hsv = rgbToHsv(baseColor.red, baseColor.green, baseColor.blue)
        val hue = hsv[0]
        var sat = if (hsv[1] < 0.08f) hsv[1] else hsv[1].coerceIn(0.46f, 0.88f)
        var value = hsv[2]

        if (wantBrightFill) {
            // Keep saturated hues vivid & distinct from unsung Color.White
            value = value.coerceIn(0.76f, 0.96f)
            var candidate = hsvToColor(hue, sat, value)
            if (contrastRatio(relativeLuminance(candidate.red, candidate.green, candidate.blue), refLum) >= 4.5) {
                return candidate
            }
            // Lift value first while preserving rich saturation
            while (value < 0.99f) {
                value = (value + 0.03f).coerceAtMost(0.99f)
                candidate = hsvToColor(hue, sat, value)
                if (contrastRatio(relativeLuminance(candidate.red, candidate.green, candidate.blue), refLum) >= 4.5) {
                    return candidate
                }
            }
            // Gently lower saturation (never bleaching to flat white) for deep indigo/blue/red
            while (sat > 0.34f) {
                sat = (sat - 0.04f).coerceAtLeast(0.34f)
                candidate = hsvToColor(hue, sat, value)
                if (contrastRatio(relativeLuminance(candidate.red, candidate.green, candidate.blue), refLum) >= 4.5) {
                    return candidate
                }
            }
            return ensureReadableForeground(candidate, referenceBg, minContrast = 4.5, preferLight = true)
        } else {
            value = value.coerceIn(0.28f, 0.62f)
            var candidate = hsvToColor(hue, sat, value)
            if (contrastRatio(relativeLuminance(candidate.red, candidate.green, candidate.blue), refLum) >= 4.5) {
                return candidate
            }
            while (value > 0.20f) {
                value = (value - 0.04f).coerceAtLeast(0.20f)
                candidate = hsvToColor(hue, sat, value)
                if (contrastRatio(relativeLuminance(candidate.red, candidate.green, candidate.blue), refLum) >= 4.5) {
                    return candidate
                }
            }
            return ensureReadableForeground(candidate, referenceBg, minContrast = 4.5, preferLight = false)
        }
    }

    /**
     * Adjusts [foreground] minimally until its WCAG contrast against [background] reaches [minContrast].
     * Preserves hue by stepping HSV value first, then blending toward frost white or deep ink.
     */
    fun ensureReadableForeground(
        foreground: Color,
        background: Color,
        minContrast: Double = 4.5,
        preferLight: Boolean = relativeLuminance(background.red, background.green, background.blue) < 0.25,
    ): Color {
        val bgLum = relativeLuminance(background.red, background.green, background.blue)
        val fgLum = relativeLuminance(foreground.red, foreground.green, foreground.blue)
        if (contrastRatio(fgLum, bgLum) >= minContrast) return foreground

        val adjustedPreferred = shiftTowardContrast(
            color = foreground,
            bgLum = bgLum,
            minContrast = minContrast,
            lighten = preferLight,
        )
        if (contrastRatio(
                relativeLuminance(adjustedPreferred.red, adjustedPreferred.green, adjustedPreferred.blue),
                bgLum,
            ) >= minContrast
        ) {
            return adjustedPreferred
        }

        val adjustedOpposite = shiftTowardContrast(
            color = foreground,
            bgLum = bgLum,
            minContrast = minContrast,
            lighten = !preferLight,
        )
        val prefRatio = contrastRatio(
            relativeLuminance(adjustedPreferred.red, adjustedPreferred.green, adjustedPreferred.blue),
            bgLum,
        )
        val oppRatio = contrastRatio(
            relativeLuminance(adjustedOpposite.red, adjustedOpposite.green, adjustedOpposite.blue),
            bgLum,
        )
        return if (oppRatio > prefRatio) adjustedOpposite else adjustedPreferred
    }

    /**
     * Picks a high-contrast text/icon color on top of a filled button or badge surface.
     * Preserves [preferred] when already accessible, otherwise chooses the higher-contrast ink.
     */
    fun ensureBestOnColor(
        preferred: Color,
        surface: Color,
        minContrast: Double = 4.8,
    ): Color {
        val surfLum = relativeLuminance(surface.red, surface.green, surface.blue)
        val prefLum = relativeLuminance(preferred.red, preferred.green, preferred.blue)
        if (contrastRatio(prefLum, surfLum) >= minContrast) return preferred

        val whiteContrast = contrastRatio(relativeLuminance(1f, 1f, 1f), surfLum)
        val darkInk = Color(0xFF0E1320)
        val darkContrast = contrastRatio(relativeLuminance(darkInk.red, darkInk.green, darkInk.blue), surfLum)
        return if (darkContrast >= whiteContrast) darkInk else Color.White
    }

    private fun shiftTowardContrast(
        color: Color,
        bgLum: Double,
        minContrast: Double,
        lighten: Boolean,
    ): Color {
        val hsv = rgbToHsv(color.red, color.green, color.blue)
        var s = hsv[1]
        var v = hsv[2]
        var candidate = color
        if (lighten) {
            while (v < 0.98f) {
                v = (v + 0.04f).coerceAtMost(0.98f)
                candidate = hsvToColor(hsv[0], s, v)
                if (contrastRatio(relativeLuminance(candidate.red, candidate.green, candidate.blue), bgLum) >= minContrast) {
                    return candidate.copy(alpha = color.alpha)
                }
            }
            var blend = 0.08f
            while (blend <= 1.0f) {
                val blended = blendTowardWhite(candidate, blend.coerceAtMost(1f))
                if (contrastRatio(relativeLuminance(blended.red, blended.green, blended.blue), bgLum) >= minContrast) {
                    return blended.copy(alpha = color.alpha)
                }
                blend += 0.06f
            }
            return Color(0xFFF5F7FC).copy(alpha = color.alpha)
        } else {
            while (v > 0.14f) {
                v = (v - 0.04f).coerceAtLeast(0.14f)
                s = s.coerceAtMost(0.86f)
                candidate = hsvToColor(hsv[0], s, v)
                if (contrastRatio(relativeLuminance(candidate.red, candidate.green, candidate.blue), bgLum) >= minContrast) {
                    return candidate.copy(alpha = color.alpha)
                }
            }
            var blend = 0.08f
            while (blend <= 1.0f) {
                val blended = blendTowardInk(candidate, blend.coerceAtMost(1f))
                if (contrastRatio(relativeLuminance(blended.red, blended.green, blended.blue), bgLum) >= minContrast) {
                    return blended.copy(alpha = color.alpha)
                }
                blend += 0.06f
            }
            return Color(0xFF0E1320).copy(alpha = color.alpha)
        }
    }

    internal fun contrastWithBackdrop(color: Color): Double {
        val lum = relativeLuminance(color.red, color.green, color.blue)
        return contrastRatio(lum, worstCaseBackdropLuminance)
    }

    internal fun contrastWithLightBackdrop(color: Color): Double {
        val lum = relativeLuminance(color.red, color.green, color.blue)
        return contrastRatio(lum, worstCaseLightBackdropLuminance)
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

    private fun blendTowardInk(color: Color, fraction: Float): Color {
        val f = fraction.coerceIn(0f, 1f)
        val targetR = 0.08f
        val targetG = 0.10f
        val targetB = 0.16f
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
fun rememberCoverColors(coverUri: String?, refreshVersion: Int = 0): ExtractedCoverColors? {
    val context = LocalContext.current
    var colors by remember {
        mutableStateOf(CoverPaletteExtractor.peekFallbackCached(coverUri))
    }

    LaunchedEffect(coverUri, refreshVersion) {
        if (coverUri.isNullOrBlank()) {
            colors = null
            return@LaunchedEffect
        }
        val exactKey = if (refreshVersion > 0) "$coverUri|v=$refreshVersion" else coverUri
        CoverPaletteExtractor.peekExactCached(exactKey)?.let { cached ->
            colors = cached
            return@LaunchedEffect
        }
        val extracted = CoverPaletteExtractor.extractFromCoverUri(context, coverUri, refreshVersion)
        if (extracted != null) {
            colors = extracted
        }
    }

    return colors
}
