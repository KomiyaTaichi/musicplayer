package com.example.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.example.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal const val MV_TWO_PI = (2.0 * PI).toFloat()
internal const val MV_PI = PI.toFloat()
private const val MV_BG_CYCLE_NANOS = 24_000_000_000.0
internal const val MV_COVER_MOTION_CYCLE_NANOS = 96_000_000_000.0

private val mvScratchPathLocal = object : ThreadLocal<Path>() {
    override fun initialValue(): Path = Path()
}
private val mvScratchCrestPathLocal = object : ThreadLocal<Path>() {
    override fun initialValue(): Path = Path()
}

internal fun resetMvScratchPath(): Path =
    (mvScratchPathLocal.get() ?: Path().also { mvScratchPathLocal.set(it) }).apply { reset() }

internal fun resetMvScratchCrestPath(): Path =
    (mvScratchCrestPathLocal.get() ?: Path().also { mvScratchCrestPathLocal.set(it) }).apply { reset() }

internal data class CoverViewportTransform(
    val baseWidthPx: Float,
    val baseHeightPx: Float,
    val scale: Float,
    val translationX: Float,
    val translationY: Float,
)

/**
 * Computes the uncropped base cover rectangle plus a smooth, non-centered pan/zoom transform
 * that is mathematically guaranteed to keep every pixel of the viewport strictly inside the
 * cover image content (zero blank seams or exposed background edges at any aspect ratio or phase).
 */
internal fun computeCoverDynamicViewportTransform(
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    imageAspectRatio: Float?,
    motionEnabled: Boolean,
    phase: Float,
): CoverViewportTransform {
    val viewW = viewportWidthPx.coerceAtLeast(1f)
    val viewH = viewportHeightPx.coerceAtLeast(1f)
    val viewRatio = viewW / viewH
    val imgRatio = imageAspectRatio?.takeIf { it.isFinite() && it > 0.05f && it < 20f } ?: viewRatio

    val baseW: Float
    val baseH: Float
    if (imgRatio >= viewRatio) {
        baseH = viewH
        baseW = viewH * imgRatio
    } else {
        baseW = viewW
        baseH = viewW / imgRatio
    }

    if (!motionEnabled) {
        return CoverViewportTransform(
            baseWidthPx = baseW,
            baseHeightPx = baseH,
            scale = 1.0f,
            translationX = 0f,
            translationY = 0f,
        )
    }

    // Gentle organic breathing zoom keeps slack along both axes even when image and viewport ratios match
    val zoom = 1.06f + 0.025f * cos(phase)
    val maxPanX = ((baseW * zoom - viewW) * 0.5f).coerceAtLeast(0f)
    val maxPanY = ((baseH * zoom - viewH) * 0.5f).coerceAtLeast(0f)
    val safeMaxPanX = (maxPanX - 1f).coerceAtLeast(0f)
    val safeMaxPanY = (maxPanY - 1f).coerceAtLeast(0f)

    // Slow seamless elliptical drift across the available cover area (single harmonic -> serene pacing)
    val tx = (sin(phase) * safeMaxPanX * 0.78f).coerceIn(-safeMaxPanX, safeMaxPanX)
    val ty = (sin(phase + 0.65f) * safeMaxPanY * 0.72f).coerceIn(-safeMaxPanY, safeMaxPanY)

    return CoverViewportTransform(
        baseWidthPx = baseW,
        baseHeightPx = baseH,
        scale = zoom,
        translationX = tx,
        translationY = ty,
    )
}

enum class MvBackgroundStyle(@StringRes val labelRes: Int) {
    COVER_GLOW(R.string.mv_bg_cover_glow),
    COVER_CLEAR_GLOW(R.string.mv_bg_cover_clear_glow),
    GEOMETRIC(R.string.mv_bg_geometric),
    AURORA_RIBBONS(R.string.mv_bg_aurora),
    PRISM_BEAMS(R.string.mv_bg_prism),
    STARFIELD_NEBULA(R.string.mv_bg_starfield),
    VINYL_ORBIT(R.string.mv_bg_vinyl),
    CYBER_WAVE(R.string.mv_bg_wave),
    RAIN_GLASS(R.string.mv_bg_rain),
    SUNSET_HORIZON(R.string.mv_bg_horizon),
    LIQUID_SILK(R.string.mv_bg_silk),
    KALEIDOSCOPE(R.string.mv_bg_kaleidoscope),
    FIREFLIES(R.string.mv_bg_fireflies),
    HYPER_WARP(R.string.mv_bg_hyper_warp),
    CYBER_TUNNEL(R.string.mv_bg_cyber_tunnel),
    METEOR_SHOWER(R.string.mv_bg_meteor_shower),
    SAKURA_PETALS(R.string.mv_bg_sakura),
    AUDIO_MANDALA(R.string.mv_bg_mandala),
    PLASMA_STORM(R.string.mv_bg_plasma),
    ;

    companion object {
        fun fromId(id: String?): MvBackgroundStyle {
            return entries.firstOrNull { it.name == id } ?: COVER_GLOW
        }
    }
}

/**
 * Every animated particle/shape spec strictly uses integer harmonic multipliers (`Int`)
 * against the master loop phase `p in [0, 2*PI)` / `norm in [0, 1)` so every single
 * background loops forever with zero jump, snap, or seam.
 */
internal data class StarSpec(
    val x: Float,
    val y: Float,
    val radiusDp: Float,
    val twinkleHarmonic: Int,
    val driftCycles: Int,
    val phase: Float,
    val alpha: Float,
    val colorSlot: Int,
)

internal val MvStars = List(72) { i ->
    val seed = (i * 97 + 29) % 100
    StarSpec(
        x = ((i * 43 + 17) % 98 + 1) / 100f,
        y = ((i * 61 + 13) % 96 + 2) / 100f,
        radiusDp = 0.9f + (seed % 5) * 0.55f,
        twinkleHarmonic = 1 + (seed % 4),
        driftCycles = if (i % 5 == 0) 2 else 1,
        phase = i * 0.77f,
        alpha = 0.30f + (seed % 10) * 0.068f,
        colorSlot = i % 3,
    )
}

private data class BokSpec(
    val baseX: Float,
    val baseY: Float,
    val radiusDp: Float,
    val driftX: Float,
    val driftY: Float,
    val freqX: Int,
    val freqY: Int,
    val phase: Float,
    val alpha: Float,
    val colorSlot: Int,
)

private val MvDepthOrbs = List(20) { i ->
    val seed = (i * 73 + 19) % 100
    BokSpec(
        baseX = ((i * 37 + 11) % 94 + 3) / 100f,
        baseY = ((i * 53 + 23) % 88 + 6) / 100f,
        radiusDp = 14f + (seed % 34),
        driftX = 0.035f + (seed % 5) * 0.009f,
        driftY = 0.040f + ((i * 17) % 6) * 0.009f,
        freqX = 1 + (seed % 2),
        freqY = 1 + ((i * 3) % 2),
        phase = i * 1.13f,
        alpha = 0.09f + (seed % 9) * 0.016f,
        colorSlot = i % 3,
    )
}

private data class RainSpec(
    val x: Float,
    val speedCycles: Int,
    val lengthDp: Float,
    val phaseOffset: Float,
    val alpha: Float,
    val strokeDp: Float,
    val useSecondary: Boolean,
)

private val MvRainDrops = List(46) { i ->
    val seed = (i * 89 + 41) % 100
    RainSpec(
        x = ((i * 29 + 7) % 98 + 1) / 100f,
        speedCycles = 3 + (seed % 4), // integer cycles per loop (3, 4, 5, 6)
        lengthDp = 34f + (seed % 7) * 15f,
        phaseOffset = ((i * 37) % 100) / 100f,
        alpha = 0.14f + (seed % 7) * 0.032f,
        strokeDp = 1.0f + (seed % 3) * 0.6f,
        useSecondary = i % 3 == 0,
    )
}

private data class FireflySpec(
    val baseX: Float,
    val speedCycles: Int,
    val swayHarmonic: Int,
    val flickerHarmonic: Int,
    val phaseOffset: Float,
    val swayAmp: Float,
    val radiusDp: Float,
    val alpha: Float,
    val colorSlot: Int,
)

private val MvFireflies = List(48) { i ->
    val seed = (i * 83 + 31) % 100
    FireflySpec(
        baseX = ((i * 31 + 13) % 94 + 3) / 100f,
        speedCycles = 1 + (seed % 3), // 1, 2, 3 full ascents per loop
        swayHarmonic = 1 + (seed % 3),
        flickerHarmonic = 2 + (seed % 4),
        phaseOffset = ((i * 41) % 100) / 100f,
        swayAmp = 0.024f + (seed % 5) * 0.010f,
        radiusDp = 2.0f + (seed % 5) * 1.15f,
        alpha = 0.36f + (seed % 8) * 0.075f,
        colorSlot = i % 3,
    )
}

private data class GeoShapeSpec(
    val baseX: Float,
    val baseY: Float,
    val sizeFraction: Float,
    val sides: Int, // 0 = concentric rings, 3 = triangle, 4 = diamond, 5 = pentagon, 6 = hexagon
    val rotCycles: Int,
    val driftX: Float,
    val driftY: Float,
    val phase: Float,
    val filled: Boolean,
    val colorSlot: Int,
)

private val MvGeoShapes = listOf(
    GeoShapeSpec(0.12f, 0.22f, 0.14f, 6, 1, 0.030f, 0.025f, 0.2f, false, 0),
    GeoShapeSpec(0.86f, 0.20f, 0.12f, 3, -2, 0.025f, 0.030f, 1.1f, true, 1),
    GeoShapeSpec(0.16f, 0.80f, 0.13f, 4, 1, 0.030f, 0.025f, 2.0f, true, 2),
    GeoShapeSpec(0.84f, 0.78f, 0.15f, 6, -1, 0.028f, 0.030f, 2.8f, false, 1),
    GeoShapeSpec(0.50f, 0.14f, 0.085f, 0, 1, 0.038f, 0.020f, 0.8f, false, 2),
    GeoShapeSpec(0.48f, 0.88f, 0.10f, 5, 2, 0.030f, 0.022f, 3.6f, false, 0),
    GeoShapeSpec(0.06f, 0.52f, 0.08f, 4, -2, 0.020f, 0.035f, 4.4f, false, 0),
    GeoShapeSpec(0.94f, 0.50f, 0.085f, 0, -1, 0.020f, 0.030f, 5.1f, false, 2),
)

@Composable
fun MvDynamicStageOverlay(
    style: MvBackgroundStyle,
    primaryColor: Color,
    secondaryColor: Color,
    glowColor: Color,
    isPlaying: Boolean,
    enabled: Boolean,
    isDarkTheme: Boolean = true,
    modifier: Modifier = Modifier,
) {
    var phase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(enabled, isPlaying) {
        if (!enabled || !isPlaying) return@LaunchedEffect
        var lastNanos = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dt = (now - lastNanos).coerceIn(0L, 100_000_000L)
            lastNanos = now
            phase = (phase + ((dt / MV_BG_CYCLE_NANOS) * MV_TWO_PI.toDouble()).toFloat()) % MV_TWO_PI
        }
    }

    val spark = if (isDarkTheme) Color.White else Color(0xFF1F2B47)
    val effectivePhase = if (enabled) phase else 0.42f

    Canvas(modifier = modifier) {
        when (style) {
            MvBackgroundStyle.COVER_GLOW,
            MvBackgroundStyle.COVER_CLEAR_GLOW -> drawCoverGlowAura(effectivePhase, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
            MvBackgroundStyle.GEOMETRIC -> drawGeometricShapes(effectivePhase, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
            MvBackgroundStyle.AURORA_RIBBONS -> drawAuroraRibbons(effectivePhase, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
            MvBackgroundStyle.PRISM_BEAMS -> drawPrismBeams(effectivePhase, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
            MvBackgroundStyle.STARFIELD_NEBULA -> drawStarfieldNebula(effectivePhase, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
            MvBackgroundStyle.VINYL_ORBIT -> drawVinylOrbit(effectivePhase, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
            MvBackgroundStyle.CYBER_WAVE -> drawCyberWaves(effectivePhase, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
            MvBackgroundStyle.RAIN_GLASS -> drawRainGlass(effectivePhase, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
            MvBackgroundStyle.SUNSET_HORIZON -> drawSunsetHorizon(effectivePhase, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
            MvBackgroundStyle.LIQUID_SILK -> drawLiquidSilk(effectivePhase, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
            MvBackgroundStyle.KALEIDOSCOPE -> drawKaleidoscope(effectivePhase, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
            MvBackgroundStyle.FIREFLIES -> drawFireflies(effectivePhase, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
            MvBackgroundStyle.HYPER_WARP -> drawHyperWarp(effectivePhase, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
            MvBackgroundStyle.CYBER_TUNNEL -> drawCyberTunnel(effectivePhase, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
            MvBackgroundStyle.METEOR_SHOWER -> drawMeteorShower(effectivePhase, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
            MvBackgroundStyle.SAKURA_PETALS -> drawSakuraPetals(effectivePhase, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
            MvBackgroundStyle.AUDIO_MANDALA -> drawAudioMandala(effectivePhase, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
            MvBackgroundStyle.PLASMA_STORM -> drawPlasmaStorm(effectivePhase, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
        }
    }
}

internal fun mvGlowBlend(isDarkTheme: Boolean): BlendMode =
    if (isDarkTheme) BlendMode.Screen else BlendMode.SrcOver

internal fun mvPhaseNorm(p: Float): Float = ((p / MV_TWO_PI) % 1f + 1f) % 1f

internal fun DrawScope.drawBeam(
    origin: Offset,
    tipCenter: Offset,
    halfSpread: Float,
    color: Color,
    blendMode: BlendMode = BlendMode.SrcOver,
) {
    val path = resetMvScratchPath().apply {
        moveTo(origin.x - halfSpread * 0.08f, origin.y)
        lineTo(origin.x + halfSpread * 0.08f, origin.y)
        lineTo(tipCenter.x + halfSpread, tipCenter.y)
        lineTo(tipCenter.x - halfSpread, tipCenter.y)
        close()
    }
    drawPath(
        path = path,
        brush = Brush.verticalGradient(
            colors = listOf(
                color.copy(alpha = (color.alpha * 1.1f).coerceIn(0f, 1f)),
                color.copy(alpha = (color.alpha * 0.42f).coerceIn(0f, 1f)),
                Color.Transparent,
            ),
            startY = origin.y,
            endY = tipCenter.y,
        ),
        blendMode = blendMode,
    )
}

internal fun DrawScope.drawSparkStar(
    center: Offset,
    radius: Float,
    color: Color,
    alpha: Float,
    blendMode: BlendMode = BlendMode.SrcOver,
) {
    val a = alpha.coerceIn(0f, 1f)
    if (a <= 0.01f) return
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = (a * 0.65f).coerceIn(0f, 1f)), Color.Transparent),
            center = center,
            radius = radius * 3.8f,
        ),
        radius = radius * 3.8f,
        center = center,
        blendMode = blendMode,
    )
    val spikeLen = radius * 2.8f
    val strokeW = (radius * 0.34f).coerceAtLeast(1f)
    drawLine(
        brush = Brush.horizontalGradient(
            colors = listOf(Color.Transparent, color.copy(alpha = a), Color.Transparent),
            startX = center.x - spikeLen,
            endX = center.x + spikeLen,
        ),
        start = Offset(center.x - spikeLen, center.y),
        end = Offset(center.x + spikeLen, center.y),
        strokeWidth = strokeW,
        cap = StrokeCap.Round,
        blendMode = blendMode,
    )
    drawLine(
        brush = Brush.verticalGradient(
            colors = listOf(Color.Transparent, color.copy(alpha = a), Color.Transparent),
            startY = center.y - spikeLen,
            endY = center.y + spikeLen,
        ),
        start = Offset(center.x, center.y - spikeLen),
        end = Offset(center.x, center.y + spikeLen),
        strokeWidth = strokeW,
        cap = StrokeCap.Round,
        blendMode = blendMode,
    )
    drawCircle(
        color = color.copy(alpha = a),
        radius = (radius * 0.6f).coerceAtLeast(1f),
        center = center,
        blendMode = blendMode,
    )
}

internal fun DrawScope.drawBokehOrbs(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color = primary,
    alphaMul: Float = 1f,
    isDarkTheme: Boolean = true,
) {
    val w = size.width
    val h = size.height
    val mode = mvGlowBlend(isDarkTheme)
    val palette = arrayOf(primary, secondary, glow)
    MvDepthOrbs.forEach { orb ->
        val cx = w * (orb.baseX + orb.driftX * sin(p * orb.freqX + orb.phase))
        val cy = h * (orb.baseY + orb.driftY * cos(p * orb.freqY + orb.phase))
        val breathe = 0.90f + 0.14f * sin(p * orb.freqX + orb.phase * 1.3f)
        val r = orb.radiusDp.dp.toPx() * breathe
        val c = palette[orb.colorSlot]
        val twinkle = 0.68f + 0.32f * sin(p * 2f + orb.phase)
        val a = (orb.alpha * twinkle * alphaMul).coerceIn(0f, if (isDarkTheme) 0.56f else 0.30f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    c.copy(alpha = a),
                    c.copy(alpha = (a * 0.38f).coerceIn(0f, 1f)),
                    Color.Transparent,
                ),
                center = Offset(cx, cy),
                radius = r,
            ),
            radius = r,
            center = Offset(cx, cy),
            blendMode = mode,
        )
        // Subtle crisp bokeh glass rim
        drawCircle(
            color = c.copy(alpha = (a * 0.32f).coerceIn(0f, 0.30f)),
            radius = r * 0.72f,
            center = Offset(cx, cy),
            style = Stroke(width = 0.85.dp.toPx()),
            blendMode = mode,
        )
    }
}

/**
 * Shared seamless floating luminous dust particles (exact integer cycles per loop).
 */
internal fun DrawScope.drawFloatingDust(
    p: Float,
    primary: Color,
    secondary: Color,
    accent: Color,
    count: Int = 28,
    driftUp: Boolean = true,
    isDarkTheme: Boolean = true,
) {
    val w = size.width
    val h = size.height
    val norm = mvPhaseNorm(p)
    val mode = mvGlowBlend(isDarkTheme)
    val palette = arrayOf(primary, secondary, accent)
    for (i in 0 until count) {
        val seed = (i * 53 + 17) % 100
        val speedCycles = 1 + (seed % 3) // exact int: 1, 2, or 3
        val swayHarmonic = 1 + ((i * 7) % 3) // exact int: 1, 2, or 3
        val phaseOff = ((i * 37) % 100) / 100f
        val baseX = ((i * 29 + 11) % 94 + 3) / 100f
        val progress = (norm * speedCycles + phaseOff) % 1f
        val y = if (driftUp) {
            h * (1.06f - progress * 1.14f)
        } else {
            h * (((i * 43 + 7) % 92 + 4) / 100f + 0.045f * sin(p * speedCycles + phaseOff * MV_TWO_PI))
        }
        val x = w * (baseX + sin(p * swayHarmonic + phaseOff * MV_TWO_PI) * (0.018f + (seed % 4) * 0.008f))
        val fadeEdge = if (driftUp) {
            sin(progress * MV_PI).coerceIn(0f, 1f)
        } else {
            0.50f + 0.50f * sin(p * 2f + i)
        }
        val alpha = ((0.22f + (seed % 6) * 0.07f) * fadeEdge).coerceIn(0f, if (isDarkTheme) 0.72f else 0.45f)
        val radius = (1.5f + (seed % 4) * 0.95f).dp.toPx()
        val col = palette[i % 3]
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(col.copy(alpha = alpha), Color.Transparent),
                center = Offset(x, y),
                radius = radius * 3.4f,
            ),
            radius = radius * 3.4f,
            center = Offset(x, y),
            blendMode = mode,
        )
        drawCircle(
            color = accent.copy(alpha = (alpha * 1.15f).coerceIn(0f, 0.88f)),
            radius = radius * 0.55f,
            center = Offset(x, y),
            blendMode = mode,
        )
    }
}

private fun DrawScope.drawAuroraRibbons(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
    isDarkTheme: Boolean,
) {
    val w = size.width
    val h = size.height
    val mode = mvGlowBlend(isDarkTheme)
    val baseMul = if (isDarkTheme) 1f else 0.62f

    // Luminous top aurora sky wash
    val auroraA = if (isDarkTheme) lerp(primary, Color(0xFF00F5D4), 0.42f) else primary
    val auroraB = if (isDarkTheme) lerp(secondary, Color(0xFF9B5DE5), 0.42f) else secondary
    val auroraC = if (isDarkTheme) lerp(glow, Color(0xFF00BBF9), 0.38f) else glow

    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                auroraA.copy(alpha = (0.20f * baseMul).coerceIn(0f, 1f)),
                auroraB.copy(alpha = (0.12f * baseMul).coerceIn(0f, 1f)),
                Color.Transparent,
            ),
            startY = 0f,
            endY = h * 0.7f,
        ),
        blendMode = mode,
    )

    // Sweeping upper vertical aurora curtains
    val rayCount = 18
    for (r in 0 until rayCount) {
        val u = r / (rayCount - 1).toFloat()
        val sway = 0.025f * sin(p + u * MV_TWO_PI)
        val x = w * (u + sway)
        val shimmer = 0.5f + 0.5f * sin(p * 2f + r * 0.7f)
        val rayCol = lerp(auroraA, auroraB, u)
        val topY = h * (0.04f + 0.14f * sin(u * MV_PI + p))
        val bottomY = h * (0.56f + 0.18f * cos(u * MV_TWO_PI - p))
        drawLine(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Transparent,
                    rayCol.copy(alpha = (0.22f * shimmer * baseMul).coerceIn(0f, 1f)),
                    auroraC.copy(alpha = (0.06f * shimmer * baseMul).coerceIn(0f, 1f)),
                    Color.Transparent,
                ),
                startY = topY,
                endY = bottomY,
            ),
            start = Offset(x, topY),
            end = Offset(x + w * 0.02f * sin(p + r), bottomY),
            strokeWidth = (w / rayCount) * 0.72f,
            cap = StrokeCap.Round,
            blendMode = mode,
        )
    }

    // 4 vivid layered flowing silk aurora waves (exact integer harmonics!)
    val colors = arrayOf(auroraA, auroraB, auroraC, lerp(auroraA, auroraB, 0.5f))
    repeat(4) { layer ->
        val path = resetMvScratchPath()
        val crestPath = resetMvScratchCrestPath()
        val yBase = h * (0.34f + layer * 0.14f)
        val amp = h * (0.075f + layer * 0.018f)
        val freq = 2 + layer
        val phaseShift = layer * 1.4f
        val speedInt = 1 + (layer % 2)
        val steps = 48
        path.moveTo(0f, h)
        for (i in 0..steps) {
            val u = i / steps.toFloat()
            val x = u * w
            val y = yBase +
                sin(u * MV_TWO_PI * (freq * 0.5f) + p * speedInt + phaseShift) * amp +
                cos(u * MV_TWO_PI * ((freq + 1) * 0.5f) - p * 2f) * (amp * 0.42f)
            path.lineTo(x, y)
            if (i == 0) crestPath.moveTo(x, y) else crestPath.lineTo(x, y)
        }
        path.lineTo(w, h)
        path.close()

        val cTop = colors[layer].copy(alpha = ((0.30f - layer * 0.035f) * baseMul).coerceIn(0f, 1f))
        drawPath(
            path = path,
            brush = Brush.verticalGradient(
                colors = listOf(cTop, cTop.copy(alpha = (cTop.alpha * 0.25f).coerceIn(0f, 1f)), Color.Transparent),
                startY = yBase - amp * 1.4f,
                endY = h,
            ),
            blendMode = mode,
        )
        drawPath(
            path = crestPath,
            color = lerp(colors[layer], spark, 0.45f).copy(alpha = (0.48f * baseMul).coerceIn(0f, 0.72f)),
            style = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round),
            blendMode = mode,
        )
    }

    drawBokehOrbs(p, auroraA, auroraB, auroraC, alphaMul = 0.85f, isDarkTheme = isDarkTheme)
    drawFloatingDust(p, auroraA, auroraB, spark, count = 32, driftUp = true, isDarkTheme = isDarkTheme)
}

private fun DrawScope.drawPrismBeams(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
    isDarkTheme: Boolean,
) {
    val w = size.width
    val h = size.height
    val mode = mvGlowBlend(isDarkTheme)
    val baseMul = if (isDarkTheme) 1f else 0.58f
    val cyan = if (isDarkTheme) lerp(primary, Color(0xFF4CC9F0), 0.35f) else primary
    val magenta = if (isDarkTheme) lerp(secondary, Color(0xFFF72585), 0.32f) else secondary
    val amber = if (isDarkTheme) lerp(glow, Color(0xFFFFD166), 0.35f) else glow

    // 5 criss-crossing volumetric concert spotlights (exact integer sweeps!)
    drawBeam(
        origin = Offset(w * 0.04f, -h * 0.06f),
        tipCenter = Offset(w * (0.58f + 0.30f * sin(p)), h * 1.05f),
        halfSpread = w * 0.21f,
        color = cyan.copy(alpha = (0.34f * baseMul).coerceIn(0f, 1f)),
        blendMode = mode,
    )
    drawBeam(
        origin = Offset(w * 0.96f, -h * 0.06f),
        tipCenter = Offset(w * (0.42f - 0.30f * cos(p)), h * 1.05f),
        halfSpread = w * 0.21f,
        color = magenta.copy(alpha = (0.32f * baseMul).coerceIn(0f, 1f)),
        blendMode = mode,
    )
    drawBeam(
        origin = Offset(w * (0.50f + 0.16f * sin(p * 2f)), -h * 0.10f),
        tipCenter = Offset(w * (0.50f - 0.26f * cos(p * 2f)), h * 1.02f),
        halfSpread = w * 0.16f,
        color = amber.copy(alpha = (0.28f * baseMul).coerceIn(0f, 1f)),
        blendMode = mode,
    )
    drawBeam(
        origin = Offset(w * 0.26f, h * 1.06f),
        tipCenter = Offset(w * (0.72f - 0.22f * sin(p)), -h * 0.05f),
        halfSpread = w * 0.14f,
        color = primary.copy(alpha = (0.18f * baseMul).coerceIn(0f, 1f)),
        blendMode = mode,
    )
    drawBeam(
        origin = Offset(w * 0.74f, h * 1.06f),
        tipCenter = Offset(w * (0.28f + 0.22f * cos(p)), -h * 0.05f),
        halfSpread = w * 0.14f,
        color = secondary.copy(alpha = (0.18f * baseMul).coerceIn(0f, 1f)),
        blendMode = mode,
    )

    // Open outer prism halo rings (removed bright central glare blob behind lyrics)
    val center = Offset(w * 0.5f, h * 0.5f)
    repeat(3) { idx ->
        val r = minOf(w, h) * (0.34f + idx * 0.14f + 0.025f * sin(p * (idx + 1) + idx))
        val c = when (idx) {
            0 -> cyan
            1 -> magenta
            else -> amber
        }
        drawCircle(
            color = c.copy(alpha = ((0.18f - idx * 0.03f) * baseMul).coerceIn(0f, 1f)),
            radius = r,
            center = center,
            style = Stroke(width = (1.5f - idx * 0.25f).dp.toPx()),
            blendMode = mode,
        )
    }

    drawBokehOrbs(p, cyan, magenta, amber, alphaMul = 0.85f, isDarkTheme = isDarkTheme)
    drawFloatingDust(p, cyan, amber, spark, count = 34, driftUp = true, isDarkTheme = isDarkTheme)
}

private fun DrawScope.drawStarfieldNebula(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
    isDarkTheme: Boolean,
) {
    val w = size.width
    val h = size.height
    val mode = mvGlowBlend(isDarkTheme)
    val norm = mvPhaseNorm(p)
    val baseMul = if (isDarkTheme) 1f else 0.58f

    // Perimeter-balanced cosmic nebula wisps (prevents muddy center stacking)
    val n1 = Offset(w * (0.14f + 0.09f * sin(p)), h * (0.22f + 0.08f * cos(p)))
    val n2 = Offset(w * (0.86f - 0.10f * cos(p)), h * (0.76f - 0.08f * sin(p)))
    val n3 = Offset(w * (0.80f + 0.07f * sin(p * 2f)), h * (0.20f + 0.06f * cos(p * 2f)))
    val n4 = Offset(w * (0.20f + 0.08f * cos(p + 1.2f)), h * (0.80f - 0.07f * sin(p)))
    val bigR = maxOf(w, h) * 0.44f
    drawCircle(
        brush = Brush.radialGradient(listOf(primary.copy(alpha = (0.22f * baseMul).coerceIn(0f, 1f)), Color.Transparent), n1, bigR),
        radius = bigR,
        center = n1,
        blendMode = mode,
    )
    drawCircle(
        brush = Brush.radialGradient(listOf(secondary.copy(alpha = (0.20f * baseMul).coerceIn(0f, 1f)), Color.Transparent), n2, bigR * 0.94f),
        radius = bigR * 0.94f,
        center = n2,
        blendMode = mode,
    )
    drawCircle(
        brush = Brush.radialGradient(listOf(glow.copy(alpha = (0.16f * baseMul).coerceIn(0f, 1f)), Color.Transparent), n3, bigR * 0.80f),
        radius = bigR * 0.80f,
        center = n3,
        blendMode = mode,
    )
    drawCircle(
        brush = Brush.radialGradient(listOf(lerp(primary, secondary, 0.5f).copy(alpha = (0.15f * baseMul).coerceIn(0f, 1f)), Color.Transparent), n4, bigR * 0.72f),
        radius = bigR * 0.72f,
        center = n4,
        blendMode = mode,
    )

    // Twinkling multi-depth stars with diffraction spikes on hero stars (exact integer wrap!)
    val starPalette = arrayOf(spark, secondary, glow)
    MvStars.forEachIndexed { idx, star ->
        val twinkle = 0.25f + 0.75f * ((sin(p * star.twinkleHarmonic + star.phase) + 1f) * 0.5f)
        val sx = ((star.x + norm * star.driftCycles) % 1f) * w
        val sy = star.y * h
        val r = star.radiusDp.dp.toPx()
        val c = starPalette[star.colorSlot]
        val a = (star.alpha * twinkle * baseMul).coerceIn(0f, 0.98f)
        if (idx % 9 == 0) {
            drawSparkStar(Offset(sx, sy), r * 1.45f, c, a, mode)
        } else {
            drawCircle(color = c.copy(alpha = a), radius = r, center = Offset(sx, sy), blendMode = mode)
            if (r > 1.8.dp.toPx()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(c.copy(alpha = (a * 0.42f).coerceIn(0f, 1f)), Color.Transparent),
                        center = Offset(sx, sy),
                        radius = r * 4.5f,
                    ),
                    radius = r * 4.5f,
                    center = Offset(sx, sy),
                    blendMode = mode,
                )
            }
        }
    }

    // 4 graceful diagonal shooting meteors (exact integer cycles per loop!)
    repeat(4) { idx ->
        val cycles = 1 + (idx % 2)
        val cycle = (norm * cycles + idx * 0.27f) % 1f
        if (cycle < 0.24f) {
            val t = cycle / 0.24f
            val alpha = (sin(t * MV_PI).coerceIn(0f, 1f) * 0.85f * baseMul).coerceIn(0f, 1f)
            val startX = w * (0.12f + idx * 0.22f + t * 0.36f)
            val startY = h * (0.06f + (idx % 3) * 0.14f + t * 0.38f)
            val tailX = startX - w * 0.12f
            val tailY = startY - h * 0.13f
            val mc = if (idx % 2 == 0) glow else secondary
            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, mc.copy(alpha = (alpha * 0.6f).coerceIn(0f, 1f)), spark.copy(alpha = alpha)),
                    start = Offset(tailX, tailY),
                    end = Offset(startX, startY),
                ),
                start = Offset(tailX, tailY),
                end = Offset(startX, startY),
                strokeWidth = 2.2.dp.toPx(),
                cap = StrokeCap.Round,
                blendMode = mode,
            )
            drawSparkStar(Offset(startX, startY), 3.0.dp.toPx(), spark, alpha, mode)
        }
    }
}

private fun DrawScope.drawVinylOrbit(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
    isDarkTheme: Boolean,
) {
    val w = size.width
    val h = size.height
    val center = Offset(w * 0.5f, h * 0.5f)
    val minDim = minOf(w, h)
    val baseR = minDim * 0.28f
    val mode = mvGlowBlend(isDarkTheme)
    val norm = mvPhaseNorm(p)
    val baseMul = if (isDarkTheme) 1f else 0.62f

    // Subtle open halo ring around the center (no heavy central glowing disc)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.Transparent,
                primary.copy(alpha = ((0.10f + 0.03f * sin(p * 2f)) * baseMul).coerceIn(0f, 1f)),
                secondary.copy(alpha = (0.06f * baseMul).coerceIn(0f, 1f)),
                Color.Transparent,
            ),
            center = center,
            radius = maxOf(w, h) * 0.54f,
        ),
        radius = maxOf(w, h) * 0.54f,
        center = center,
        blendMode = mode,
    )

    // Rotating concentric luminous vinyl groove arcs (exact integer rotations!)
    repeat(7) { i ->
        val radius = baseR + i * minDim * 0.082f
        val rotCycles = if (i % 2 == 0) 1 else -1
        val startAngle = ((norm * 360f * rotCycles) + i * 51f) % 360f
        val sweep = 118f + (i % 3) * 52f
        val ringColor = when (i % 3) {
            0 -> primary
            1 -> secondary
            else -> glow
        }
        drawArc(
            color = ringColor.copy(alpha = ((0.38f - i * 0.03f).coerceAtLeast(0.12f) * baseMul).coerceIn(0f, 1f)),
            startAngle = startAngle,
            sweepAngle = sweep,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width = (2.0f + (i % 2) * 1.4f).dp.toPx(), cap = StrokeCap.Round),
            blendMode = mode,
        )
        drawArc(
            color = spark.copy(alpha = (0.16f * baseMul).coerceIn(0f, 1f)),
            startAngle = startAngle + 188f,
            sweepAngle = 56f,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round),
            blendMode = mode,
        )

        // Orbiting glowing comet node + tail arc
        val rad = (startAngle + sweep) * (MV_PI / 180f)
        val dotPos = Offset(center.x + cos(rad) * radius, center.y + sin(rad) * radius)
        drawSparkStar(dotPos, (2.2f + (i % 2) * 0.9f).dp.toPx(), lerp(ringColor, spark, 0.45f), 0.78f * baseMul, mode)
    }

    // 3 expanding harmonic pulse ripples radiating outward (exact integer cycles!)
    repeat(3) { idx ->
        val t = (norm * 2f + idx / 3f) % 1f
        val pulseR = baseR + t * minDim * 0.65f
        val pulseAlpha = ((1f - t) * 0.34f * baseMul).coerceIn(0f, 0.42f)
        drawCircle(
            color = lerp(glow, secondary, t).copy(alpha = pulseAlpha),
            radius = pulseR,
            center = center,
            style = Stroke(width = (2.0f * (1f - t * 0.5f)).dp.toPx()),
            blendMode = mode,
        )
    }
    drawFloatingDust(p, primary, secondary, spark, count = 24, driftUp = false, isDarkTheme = isDarkTheme)
}

private fun DrawScope.drawCyberWaves(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
    isDarkTheme: Boolean,
) {
    val w = size.width
    val h = size.height
    val mode = mvGlowBlend(isDarkTheme)
    val baseMul = if (isDarkTheme) 1f else 0.62f
    val barCount = 48
    val spacing = w / barCount.toFloat()

    // Lush glowing equalizer bars with upper mirror reflection glow along bottom stage
    for (i in 0 until barCount) {
        val u = i / barCount.toFloat()
        val envelope = sin(u * MV_PI).coerceIn(0f, 1f)
        val wave = (
            sin(u * MV_TWO_PI * 2f + p * 3f) * 0.45f +
                cos(u * MV_TWO_PI * 3.5f - p * 2f) * 0.35f +
                sin(u * MV_TWO_PI * 1f + p * 1f) * 0.20f +
                1f
            ) * 0.5f
        val barHeight = h * (0.045f + 0.28f * wave * (0.32f + 0.68f * envelope))
        val x = i * spacing + spacing * 0.5f
        val c = lerp(primary, secondary, u)
        drawLine(
            brush = Brush.verticalGradient(
                colors = listOf(
                    lerp(c, spark, 0.35f).copy(alpha = (0.50f * baseMul).coerceIn(0f, 1f)),
                    c.copy(alpha = (0.28f * baseMul).coerceIn(0f, 1f)),
                    c.copy(alpha = (0.04f * baseMul).coerceIn(0f, 1f)),
                ),
                startY = h - barHeight,
                endY = h,
            ),
            start = Offset(x, h),
            end = Offset(x, h - barHeight),
            strokeWidth = (spacing * 0.50f).coerceAtLeast(2.2.dp.toPx()),
            cap = StrokeCap.Round,
            blendMode = mode,
        )
        // Floating glowing peak bead
        val beadY = (h - barHeight - 8.dp.toPx() - 8.dp.toPx() * wave).coerceAtLeast(8.dp.toPx())
        drawCircle(
            color = spark.copy(alpha = ((0.35f + 0.48f * wave * envelope) * baseMul).coerceIn(0f, 0.85f)),
            radius = (1.8f + wave * 1.5f).dp.toPx(),
            center = Offset(x, beadY),
            blendMode = mode,
        )
    }

    // 5 luminous harmonic sine ribbons across mid-lower stage (exact integer harmonics!)
    repeat(5) { layer ->
        val path = resetMvScratchPath()
        val yMid = h * (0.48f + layer * 0.085f)
        val amp = h * (0.036f + layer * 0.011f)
        val steps = 60
        val spatialFreq = 1.5f + layer * 0.5f
        val timeHarmonic = 1 + (layer % 3)
        for (i in 0..steps) {
            val u = i / steps.toFloat()
            val x = u * w
            val y = yMid +
                sin(u * MV_TWO_PI * spatialFreq + p * timeHarmonic) * amp +
                cos(u * MV_TWO_PI * 2.5f - p * 2f) * (amp * 0.36f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val baseCol = when (layer % 4) {
            0 -> spark
            1 -> primary
            2 -> secondary
            else -> glow
        }
        drawPath(
            path = path,
            color = baseCol.copy(alpha = ((0.18f + (4 - layer) * 0.04f) * baseMul).coerceIn(0f, 1f)),
            style = Stroke(width = (5.0f - layer * 0.6f).dp.toPx(), cap = StrokeCap.Round),
            blendMode = mode,
        )
        drawPath(
            path = path,
            color = lerp(baseCol, spark, 0.4f).copy(alpha = (0.48f * baseMul).coerceIn(0f, 1f)),
            style = Stroke(width = (1.6f + (4 - layer) * 0.25f).dp.toPx(), cap = StrokeCap.Round),
            blendMode = mode,
        )
    }
    drawFloatingDust(p, primary, secondary, spark, count = 26, driftUp = true, isDarkTheme = isDarkTheme)
}

private fun DrawScope.drawRainGlass(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
    isDarkTheme: Boolean,
) {
    val w = size.width
    val h = size.height
    val mode = mvGlowBlend(isDarkTheme)
    val norm = mvPhaseNorm(p)
    val baseMul = if (isDarkTheme) 1f else 0.62f

    // Warm/cool bokeh pools diffused behind rainy glass
    drawBokehOrbs(p, primary, secondary, glow, alphaMul = 1.5f, isDarkTheme = isDarkTheme)

    // Atmospheric top/bottom wash
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                glow.copy(alpha = (0.20f * baseMul).coerceIn(0f, 1f)),
                Color.Transparent,
                primary.copy(alpha = (0.18f * baseMul).coerceIn(0f, 1f)),
            ),
        ),
        blendMode = mode,
    )

    // Expanding circular glass raindrop ripples (exact integer cycles!)
    repeat(10) { idx ->
        val rippleSpeed = 1 + (idx % 2)
        val t = (norm * rippleSpeed + idx * 0.13f) % 1f
        val rx = w * (((idx * 37 + 15) % 88 + 6) / 100f)
        val ry = h * (((idx * 53 + 19) % 84 + 8) / 100f)
        val radius = (6f + t * 52f).dp.toPx()
        val alpha = ((1f - t) * 0.34f * baseMul).coerceIn(0f, 0.45f)
        val rc = if (idx % 2 == 0) primary else secondary
        drawCircle(
            color = rc.copy(alpha = alpha),
            radius = radius,
            center = Offset(rx, ry),
            style = Stroke(width = (1.6f * (1f - t * 0.5f)).dp.toPx()),
            blendMode = mode,
        )
        drawCircle(
            color = spark.copy(alpha = (alpha * 0.6f).coerceIn(0f, 1f)),
            radius = radius * 0.52f,
            center = Offset(rx, ry),
            style = Stroke(width = 0.8.dp.toPx()),
            blendMode = mode,
        )
    }

    // Slanted glistening luminous rain streaks with bright specular droplet heads
    MvRainDrops.forEach { drop ->
        val progress = (norm * drop.speedCycles + drop.phaseOffset) % 1f
        val headY = (progress * 1.35f - 0.18f) * h
        val lenPx = drop.lengthDp.dp.toPx()
        val headX = drop.x * w - progress * w * 0.05f
        val tailX = headX + lenPx * 0.10f
        val tailY = headY - lenPx
        val c = if (drop.useSecondary) secondary else primary
        val a = (drop.alpha * baseMul).coerceIn(0f, 0.72f)
        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, c.copy(alpha = a), spark.copy(alpha = (a * 1.25f).coerceIn(0f, 0.90f))),
                start = Offset(tailX, tailY),
                end = Offset(headX, headY),
            ),
            start = Offset(tailX, tailY),
            end = Offset(headX, headY),
            strokeWidth = drop.strokeDp.dp.toPx(),
            cap = StrokeCap.Round,
            blendMode = mode,
        )
        drawCircle(
            color = spark.copy(alpha = (a * 1.15f).coerceIn(0f, 0.92f)),
            radius = (drop.strokeDp * 1.15f).dp.toPx(),
            center = Offset(headX, headY),
            blendMode = mode,
        )
    }
}

private fun DrawScope.drawSunsetHorizon(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
    isDarkTheme: Boolean,
) {
    val w = size.width
    val h = size.height
    val mode = mvGlowBlend(isDarkTheme)
    val norm = mvPhaseNorm(p)
    val horizonY = h * 0.68f
    val sunCenter = Offset(w * 0.5f, horizonY)
    val sunRadius = minOf(w, h) * (0.24f + 0.015f * sin(p * 2f))
    val floorTop = if (isDarkTheme) primary.copy(alpha = 0.12f) else Color(0x44ECEFF9)
    val floorBottom = if (isDarkTheme) secondary.copy(alpha = 0.10f) else primary.copy(alpha = 0.16f)
    val sunTopCol = if (isDarkTheme) Color(0xFFFFF3B0) else glow
    val sunMidCol = lerp(glow, Color(0xFFFF6B6B), 0.35f)
    val sunBotCol = lerp(primary, Color(0xFFC77DFF), 0.38f)

    // Smooth open twilight sunset sky wash (no dark opaque bands)
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                secondary.copy(alpha = if (isDarkTheme) 0.14f else 0.08f),
                sunBotCol.copy(alpha = if (isDarkTheme) 0.22f else 0.13f),
                sunMidCol.copy(alpha = if (isDarkTheme) 0.26f else 0.16f),
                Color.Transparent,
            ),
            startY = 0f,
            endY = horizonY + h * 0.06f,
        ),
    )

    // Soft diffused sunset horizon aurora arch (removed bulky opaque sun disc & black scan-bars)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                sunTopCol.copy(alpha = if (isDarkTheme) 0.26f else 0.18f),
                sunMidCol.copy(alpha = if (isDarkTheme) 0.20f else 0.14f),
                sunBotCol.copy(alpha = if (isDarkTheme) 0.10f else 0.06f),
                Color.Transparent,
            ),
            center = sunCenter,
            radius = sunRadius * 2.6f,
        ),
        radius = sunRadius * 2.6f,
        center = sunCenter,
        blendMode = mode,
    )
    drawArc(
        brush = Brush.horizontalGradient(
            colors = listOf(Color.Transparent, sunMidCol.copy(alpha = 0.34f), sunTopCol.copy(alpha = 0.48f), sunMidCol.copy(alpha = 0.34f), Color.Transparent),
            startX = sunCenter.x - sunRadius,
            endX = sunCenter.x + sunRadius,
        ),
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(sunCenter.x - sunRadius, sunCenter.y - sunRadius),
        size = Size(sunRadius * 2f, sunRadius * 2f),
        style = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round),
        blendMode = mode,
    )

    // Translucent neon perspective grid reflection floor (bright and clean all the way to edges)
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(floorTop, floorBottom),
            startY = horizonY,
            endY = h,
        ),
        topLeft = Offset(0f, horizonY),
        size = Size(w, h - horizonY),
    )
    drawLine(
        brush = Brush.horizontalGradient(
            colors = listOf(Color.Transparent, sunBotCol.copy(alpha = 0.7f), spark.copy(alpha = 0.85f), sunBotCol.copy(alpha = 0.7f), Color.Transparent),
        ),
        start = Offset(0f, horizonY),
        end = Offset(w, horizonY),
        strokeWidth = 2.4.dp.toPx(),
        blendMode = mode,
    )

    // Shimmering vertical sun reflection bars on the water/grid floor
    for (r in 0..8) {
        val t = r / 8f
        val y = horizonY + (t * t) * (h - horizonY) * 0.88f
        val halfW = sunRadius * (1.1f - t * 0.52f) * (0.85f + 0.15f * sin(p * 3f + r))
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, sunMidCol.copy(alpha = (0.36f * (1f - t * 0.6f)).coerceIn(0f, 1f)), Color.Transparent),
                startX = w * 0.5f - halfW,
                endX = w * 0.5f + halfW,
            ),
            start = Offset(w * 0.5f - halfW, y),
            end = Offset(w * 0.5f + halfW, y),
            strokeWidth = (2.8f + t * 2f).dp.toPx(),
            cap = StrokeCap.Round,
            blendMode = mode,
        )
    }

    // Receding perspective bars (exact integer 3 cycles per loop!)
    repeat(8) { i ->
        val t = (norm * 3f + i / 8f) % 1f
        val curved = t * t
        val y = horizonY + curved * (h - horizonY)
        drawLine(
            color = sunBotCol.copy(alpha = (0.14f + 0.34f * curved).coerceIn(0f, 0.55f)),
            start = Offset(0f, y),
            end = Offset(w, y),
            strokeWidth = (1.0f + curved * 1.8f).dp.toPx(),
            blendMode = mode,
        )
    }
    for (i in -6..6) {
        val topX = w * 0.5f + i * (w * 0.048f)
        val bottomX = w * 0.5f + i * (w * 0.24f)
        drawLine(
            brush = Brush.verticalGradient(
                colors = listOf(secondary.copy(alpha = 0.18f), sunBotCol.copy(alpha = 0.36f)),
                startY = horizonY,
                endY = h,
            ),
            start = Offset(topX, horizonY),
            end = Offset(bottomX, h),
            strokeWidth = 1.2.dp.toPx(),
            blendMode = mode,
        )
    }
    drawFloatingDust(p, sunTopCol, sunBotCol, spark, count = 28, driftUp = true, isDarkTheme = isDarkTheme)
}

private fun DrawScope.drawLiquidSilk(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
    isDarkTheme: Boolean,
) {
    val w = size.width
    val h = size.height
    val maxDim = maxOf(w, h)
    val mode = mvGlowBlend(isDarkTheme)
    val baseMul = if (isDarkTheme) 1f else 0.58f

    // Perimeter-balanced silky color pools (eliminates bright muddy mound dead center)
    val centers = listOf(
        Offset(w * (0.14f + 0.12f * sin(p)), h * (0.20f + 0.10f * cos(p))),
        Offset(w * (0.86f - 0.12f * cos(p)), h * (0.78f - 0.10f * sin(p * 2f))),
        Offset(w * (0.84f - 0.10f * sin(p + 1.4f)), h * (0.18f + 0.10f * sin(p * 2f))),
        Offset(w * (0.16f + 0.10f * cos(p * 2f)), h * (0.82f - 0.10f * sin(p))),
        Offset(w * (0.50f + 0.22f * sin(p)), h * (0.06f + 0.06f * cos(p * 2f))),
        Offset(w * (0.50f + 0.20f * cos(p + 2.8f)), h * (0.94f - 0.06f * cos(p))),
    )
    val colors = listOf(primary, secondary, glow, lerp(primary, glow, 0.5f), lerp(secondary, glow, 0.5f), primary)
    val radii = listOf(0.46f, 0.44f, 0.40f, 0.38f, 0.36f, 0.36f)
    centers.forEachIndexed { idx, c ->
        val r = maxDim * radii[idx] * (0.92f + 0.10f * sin(p * 2f + idx * 1.1f))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    colors[idx].copy(alpha = (0.22f * baseMul).coerceIn(0f, 1f)),
                    colors[idx].copy(alpha = (0.09f * baseMul).coerceIn(0f, 1f)),
                    Color.Transparent,
                ),
                center = c,
                radius = r,
            ),
            radius = r,
            center = c,
            blendMode = mode,
        )
    }

    // Dual-stroke iridescent silk contour waves (exact integer harmonics!)
    repeat(4) { layer ->
        val path = resetMvScratchPath()
        val steps = 54
        val baseY = h * (0.22f + layer * 0.20f)
        val freq = 1f + layer * 0.5f
        val timeInt = 1 + (layer % 2)
        for (i in 0..steps) {
            val u = i / steps.toFloat()
            val x = u * w
            val y = baseY +
                sin(u * MV_TWO_PI * freq + p * timeInt + layer) * (h * 0.11f) +
                cos(u * MV_TWO_PI * 1.5f - p + layer * 0.8f) * (h * 0.04f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val lineCol = colors[layer % colors.size]
        drawPath(
            path = path,
            color = lineCol.copy(alpha = (0.22f * baseMul).coerceIn(0f, 1f)),
            style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round),
            blendMode = mode,
        )
        drawPath(
            path = path,
            color = spark.copy(alpha = (0.28f * baseMul).coerceIn(0f, 1f)),
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
            blendMode = mode,
        )
    }
    drawFloatingDust(p, primary, secondary, spark, count = 26, driftUp = false, isDarkTheme = isDarkTheme)
}

private fun DrawScope.drawKaleidoscope(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
    isDarkTheme: Boolean,
) {
    val w = size.width
    val h = size.height
    val center = Offset(w * 0.5f, h * 0.5f)
    val minDim = minOf(w, h)
    val maxR = maxOf(w, h) * 0.66f
    val mode = mvGlowBlend(isDarkTheme)
    val baseMul = if (isDarkTheme) 1f else 0.60f

    // Delicate open crystal kaleidoscope framing the lyrics (no solid center glare blob or center star)
    repeat(3) { ring ->
        val petals = 12 - ring * 2
        val rotCycles = when (ring) {
            0 -> 1
            1 -> -1
            else -> 2
        }
        val rInner = minDim * (0.24f + ring * 0.10f)
        val rOuter = minDim * (0.44f + ring * 0.13f + 0.025f * sin(p * 2f + ring))
        val halfAngle = (MV_PI / petals) * (0.54f - ring * 0.05f)
        val baseColor = when (ring) {
            0 -> glow
            1 -> primary
            else -> secondary
        }
        for (i in 0 until petals) {
            val angle = p * rotCycles + i * (MV_TWO_PI / petals)
            val tip = Offset(center.x + cos(angle) * rOuter, center.y + sin(angle) * rOuter)
            val midR = rInner + (rOuter - rInner) * 0.52f
            val left = Offset(center.x + cos(angle - halfAngle) * midR, center.y + sin(angle - halfAngle) * midR)
            val right = Offset(center.x + cos(angle + halfAngle) * midR, center.y + sin(angle + halfAngle) * midR)
            val base = Offset(center.x + cos(angle) * rInner, center.y + sin(angle) * rInner)
            val diamond = resetMvScratchPath().apply {
                moveTo(base.x, base.y)
                lineTo(left.x, left.y)
                lineTo(tip.x, tip.y)
                lineTo(right.x, right.y)
                close()
            }
            val shimmer = (0.09f + 0.06f * sin(p * 2f + i * 0.8f + ring)) * baseMul
            drawPath(
                path = diamond,
                brush = Brush.radialGradient(
                    colors = listOf(
                        baseColor.copy(alpha = (shimmer * 0.72f).coerceIn(0f, 0.28f)),
                        lerp(baseColor, secondary, 0.4f).copy(alpha = (shimmer * 0.25f).coerceIn(0f, 0.14f)),
                    ),
                    center = base,
                    radius = rOuter - rInner,
                ),
                blendMode = mode,
            )
            drawPath(
                path = diamond,
                color = lerp(baseColor, spark, 0.45f).copy(alpha = (shimmer * 2.1f).coerceIn(0f, 0.58f)),
                style = Stroke(width = 1.2.dp.toPx()),
                blendMode = mode,
            )
        }
    }
    drawFloatingDust(p, primary, secondary, spark, count = 26, driftUp = false, isDarkTheme = isDarkTheme)
}

private fun DrawScope.drawFireflies(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
    isDarkTheme: Boolean,
) {
    val w = size.width
    val h = size.height
    val mode = mvGlowBlend(isDarkTheme)
    val norm = mvPhaseNorm(p)
    val baseMul = if (isDarkTheme) 1f else 0.62f

    // Enchanted twilight forest light shafts (exact integer sway!)
    drawBeam(
        origin = Offset(w * 0.12f, -h * 0.08f),
        tipCenter = Offset(w * (0.42f + 0.10f * sin(p)), h * 1.05f),
        halfSpread = w * 0.24f,
        color = glow.copy(alpha = (0.20f * baseMul).coerceIn(0f, 1f)),
        blendMode = mode,
    )
    drawBeam(
        origin = Offset(w * 0.72f, -h * 0.08f),
        tipCenter = Offset(w * (0.76f - 0.09f * cos(p)), h * 1.05f),
        halfSpread = w * 0.20f,
        color = secondary.copy(alpha = (0.18f * baseMul).coerceIn(0f, 1f)),
        blendMode = mode,
    )

    // Lush lower mist glow
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                primary.copy(alpha = (0.14f * baseMul).coerceIn(0f, 1f)),
                glow.copy(alpha = (0.22f * baseMul).coerceIn(0f, 1f)),
            ),
            startY = h * 0.45f,
            endY = h,
        ),
        blendMode = mode,
    )

    // Rising glowing firefly embers with soft golden trails (exact integer cycles!)
    val flyPalette = arrayOf(glow, lerp(glow, Color(0xFFFFEA70), 0.45f), secondary)
    MvFireflies.forEach { fly ->
        val progress = (norm * fly.speedCycles + fly.phaseOffset) % 1f
        val y = h * (1.08f - progress * 1.20f)
        val x = w * (fly.baseX + sin(p * fly.swayHarmonic + fly.phaseOffset * MV_TWO_PI) * fly.swayAmp)
        val fadeEdge = sin(progress * MV_PI).coerceIn(0f, 1f)
        val flicker = 0.48f + 0.52f * sin(p * fly.flickerHarmonic + fly.phaseOffset * MV_TWO_PI)
        val alpha = (fly.alpha * fadeEdge * flicker * baseMul).coerceIn(0f, 0.96f)
        val c = flyPalette[fly.colorSlot]
        val r = fly.radiusDp.dp.toPx()

        // Short delicate trailing wisp
        val prevProgress = (progress - 0.03f).coerceAtLeast(0f)
        val py = h * (1.08f - prevProgress * 1.20f)
        val px = w * (fly.baseX + sin((p - 0.18f) * fly.swayHarmonic + fly.phaseOffset * MV_TWO_PI) * fly.swayAmp)
        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, c.copy(alpha = (alpha * 0.48f).coerceIn(0f, 1f))),
                start = Offset(px, py),
                end = Offset(x, y),
            ),
            start = Offset(px, py),
            end = Offset(x, y),
            strokeWidth = (r * 0.65f).coerceAtLeast(1f),
            cap = StrokeCap.Round,
            blendMode = mode,
        )

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(spark.copy(alpha = alpha), c.copy(alpha = (alpha * 0.58f).coerceIn(0f, 1f)), Color.Transparent),
                center = Offset(x, y),
                radius = r * 5.0f,
            ),
            radius = r * 5.0f,
            center = Offset(x, y),
            blendMode = mode,
        )
        drawCircle(
            color = spark.copy(alpha = alpha),
            radius = r * 0.7f,
            center = Offset(x, y),
            blendMode = mode,
        )
    }
}

private fun DrawScope.drawCoverGlowAura(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
    isDarkTheme: Boolean,
) {
    val w = size.width
    val h = size.height
    val maxDim = maxOf(w, h)
    val rimAlpha = if (isDarkTheme) 0.52f else 0.28f
    val mode = mvGlowBlend(isDarkTheme)

    // 4 vivid corner aurora halos breathing smoothly on exact integer harmonics
    val c1 = Offset(w * (0.08f + 0.08f * sin(p)), h * (0.14f + 0.08f * cos(p)))
    val c2 = Offset(w * (0.92f - 0.08f * cos(p)), h * (0.86f - 0.08f * sin(p)))
    val c3 = Offset(w * (0.88f - 0.07f * sin(p * 2f)), h * (0.12f + 0.06f * cos(p * 2f)))
    val c4 = Offset(w * (0.12f + 0.07f * cos(p)), h * (0.88f - 0.06f * sin(p * 2f)))

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(glow.copy(alpha = rimAlpha), primary.copy(alpha = rimAlpha * 0.42f), Color.Transparent),
            center = c1,
            radius = maxDim * 0.52f,
        ),
        radius = maxDim * 0.52f,
        center = c1,
        blendMode = mode,
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(secondary.copy(alpha = rimAlpha * 0.94f), Color.Transparent),
            center = c2,
            radius = maxDim * 0.50f,
        ),
        radius = maxDim * 0.50f,
        center = c2,
        blendMode = mode,
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(primary.copy(alpha = rimAlpha * 0.72f), Color.Transparent),
            center = c3,
            radius = maxDim * 0.42f,
        ),
        radius = maxDim * 0.42f,
        center = c3,
        blendMode = mode,
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(lerp(glow, secondary, 0.5f).copy(alpha = rimAlpha * 0.65f), Color.Transparent),
            center = c4,
            radius = maxDim * 0.40f,
        ),
        radius = maxDim * 0.40f,
        center = c4,
        blendMode = mode,
    )

    // Soft organic corner aurora halos breathing smoothly with zero hard border stroke
    drawFloatingDust(p, glow, secondary, spark, count = 20, driftUp = true, isDarkTheme = isDarkTheme)
}

private fun DrawScope.drawGeometricShapes(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
    isDarkTheme: Boolean,
) {
    val w = size.width
    val h = size.height
    val minDim = minOf(w, h)
    val mode = mvGlowBlend(isDarkTheme)
    val paletteColors = listOf(primary, secondary, glow)
    val fillBase = if (isDarkTheme) 0.08f else 0.07f
    val strokeBase = if (isDarkTheme) 0.36f else 0.24f

    val centers = MvGeoShapes.map { spec ->
        Offset(
            x = w * (spec.baseX + spec.driftX * sin(p + spec.phase)),
            y = h * (spec.baseY + spec.driftY * cos(p + spec.phase)),
        )
    }

    // Glowing constellation threads connecting shapes
    for (i in centers.indices) {
        val next = (i + 2) % centers.size
        val cA = paletteColors[i % paletteColors.size]
        val cB = paletteColors[next % paletteColors.size]
        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(cA.copy(alpha = if (isDarkTheme) 0.22f else 0.14f), cB.copy(alpha = if (isDarkTheme) 0.22f else 0.14f)),
                start = centers[i],
                end = centers[next],
            ),
            start = centers[i],
            end = centers[next],
            strokeWidth = 1.2.dp.toPx(),
            blendMode = mode,
        )
    }

    MvGeoShapes.forEachIndexed { idx, spec ->
        val c = centers[idx]
        val r = minDim * spec.sizeFraction * (0.93f + 0.08f * sin(p * 2f + spec.phase))
        val col = paletteColors[spec.colorSlot % paletteColors.size]
        val angle = p * spec.rotCycles + spec.phase

        if (spec.sides == 0) {
            if (spec.filled) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(col.copy(alpha = fillBase * 1.4f), col.copy(alpha = fillBase * 0.2f)),
                        center = c,
                        radius = r,
                    ),
                    radius = r,
                    center = c,
                    blendMode = mode,
                )
            }
            drawCircle(
                color = col.copy(alpha = strokeBase),
                radius = r,
                center = c,
                style = Stroke(width = 2.0.dp.toPx()),
                blendMode = mode,
            )
            drawCircle(
                color = spark.copy(alpha = strokeBase * 0.55f),
                radius = r * 0.56f,
                center = c,
                style = Stroke(width = 1.1.dp.toPx()),
                blendMode = mode,
            )
        } else {
            val path = Path()
            val innerPath = Path()
            for (v in 0 until spec.sides) {
                val theta = angle + v * (MV_TWO_PI / spec.sides)
                val px = c.x + cos(theta) * r
                val py = c.y + sin(theta) * r
                val ix = c.x + cos(-theta) * (r * 0.55f)
                val iy = c.y + sin(-theta) * (r * 0.55f)
                if (v == 0) {
                    path.moveTo(px, py)
                    innerPath.moveTo(ix, iy)
                } else {
                    path.lineTo(px, py)
                    innerPath.lineTo(ix, iy)
                }
            }
            path.close()
            innerPath.close()
            if (spec.filled) {
                drawPath(
                    path = path,
                    brush = Brush.radialGradient(
                        colors = listOf(col.copy(alpha = fillBase * 1.55f), col.copy(alpha = fillBase * 0.28f)),
                        center = c,
                        radius = r,
                    ),
                    blendMode = mode,
                )
            }
            drawPath(
                path = path,
                color = col.copy(alpha = (strokeBase * 0.45f).coerceIn(0f, 1f)),
                style = Stroke(width = 5.0.dp.toPx()),
                blendMode = mode,
            )
            drawPath(
                path = path,
                color = lerp(col, spark, 0.35f).copy(alpha = strokeBase),
                style = Stroke(width = 1.8.dp.toPx()),
                blendMode = mode,
            )
            drawPath(
                path = innerPath,
                color = spark.copy(alpha = strokeBase * 0.42f),
                style = Stroke(width = 1.0.dp.toPx()),
                blendMode = mode,
            )
        }
    }

    centers.forEachIndexed { idx, c ->
        val nodeCol = paletteColors[idx % paletteColors.size]
        val pulse = 0.65f + 0.35f * sin(p * 2f + idx * 1.1f)
        drawSparkStar(c, 3.0.dp.toPx(), lerp(nodeCol, spark, 0.5f), (0.62f * pulse).coerceIn(0f, 1f), mode)
    }
    drawFloatingDust(p, primary, secondary, glow, count = 28, driftUp = true, isDarkTheme = isDarkTheme)
}
