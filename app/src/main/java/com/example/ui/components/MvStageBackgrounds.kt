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
import androidx.compose.ui.unit.dp
import com.example.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val MV_BG_CYCLE_NANOS = 26_000_000_000.0

enum class MvBackgroundStyle(@StringRes val labelRes: Int) {
    COVER_GLOW(R.string.mv_bg_cover_glow),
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
    ;

    companion object {
        fun fromId(id: String?): MvBackgroundStyle {
            return entries.firstOrNull { it.name == id } ?: COVER_GLOW
        }
    }
}

private data class StarSpec(
    val x: Float,
    val y: Float,
    val radiusDp: Float,
    val speed: Float,
    val phase: Float,
    val alpha: Float,
    val useSecondary: Boolean,
)

private val MvStars = List(54) { i ->
    val seed = (i * 97 + 29) % 100
    StarSpec(
        x = ((i * 43 + 17) % 98 + 1) / 100f,
        y = ((i * 61 + 13) % 96 + 2) / 100f,
        radiusDp = 0.9f + (seed % 5) * 0.55f,
        speed = 0.9f + (seed % 7) * 0.35f,
        phase = i * 0.77f,
        alpha = 0.25f + (seed % 10) * 0.065f,
        useSecondary = i % 3 == 0,
    )
}

private data class BokSpec(
    val baseX: Float,
    val baseY: Float,
    val radiusDp: Float,
    val driftX: Float,
    val driftY: Float,
    val speed: Float,
    val phase: Float,
    val alpha: Float,
    val useSecondary: Boolean,
)

private val MvDepthOrbs = List(16) { i ->
    val seed = (i * 73 + 19) % 100
    BokSpec(
        baseX = ((i * 37 + 11) % 94 + 3) / 100f,
        baseY = ((i * 53 + 23) % 88 + 6) / 100f,
        radiusDp = 10f + (seed % 28),
        driftX = 0.03f + (seed % 5) * 0.008f,
        driftY = 0.04f + ((i * 17) % 6) * 0.008f,
        speed = 0.55f + (seed % 7) * 0.14f,
        phase = i * 1.13f,
        alpha = 0.06f + (seed % 9) * 0.012f,
        useSecondary = i % 2 == 0,
    )
}

private data class RainSpec(
    val x: Float,
    val speedMul: Float,
    val lengthDp: Float,
    val phaseOffset: Float,
    val alpha: Float,
    val strokeDp: Float,
    val useSecondary: Boolean,
)

private val MvRainDrops = List(34) { i ->
    val seed = (i * 89 + 41) % 100
    RainSpec(
        x = ((i * 29 + 7) % 98 + 1) / 100f,
        speedMul = 0.85f + (seed % 6) * 0.22f,
        lengthDp = 36f + (seed % 7) * 14f,
        phaseOffset = (i * 0.37f) % 1f,
        alpha = 0.09f + (seed % 7) * 0.025f,
        strokeDp = 1.0f + (seed % 3) * 0.55f,
        useSecondary = i % 3 == 0,
    )
}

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
            phase = (phase + ((dt / MV_BG_CYCLE_NANOS) * 2.0 * PI).toFloat()) % (2.0 * PI).toFloat()
        }
    }

    val spark = if (isDarkTheme) Color.White else Color(0xFF1F2B47)

    if (!enabled) {
        Canvas(modifier = modifier) {
            when (style) {
                MvBackgroundStyle.COVER_GLOW -> drawCoverGlowAura(0f, primaryColor, secondaryColor, glowColor, isDarkTheme)
                MvBackgroundStyle.GEOMETRIC -> drawGeometricShapes(0.4f, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
                MvBackgroundStyle.AURORA_RIBBONS -> drawAuroraRibbons(0.4f, primaryColor, secondaryColor, glowColor)
                MvBackgroundStyle.PRISM_BEAMS -> drawPrismBeams(0.4f, primaryColor, secondaryColor, glowColor, spark)
                MvBackgroundStyle.STARFIELD_NEBULA -> drawStarfieldNebula(0.4f, primaryColor, secondaryColor, glowColor, spark)
                MvBackgroundStyle.VINYL_ORBIT -> drawVinylOrbit(0.4f, primaryColor, secondaryColor, glowColor, spark)
                MvBackgroundStyle.CYBER_WAVE -> drawCyberWaves(0.4f, primaryColor, secondaryColor, glowColor, spark)
                MvBackgroundStyle.RAIN_GLASS -> drawRainGlass(0.4f, primaryColor, secondaryColor, glowColor, spark)
                MvBackgroundStyle.SUNSET_HORIZON -> drawSunsetHorizon(0.4f, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
                MvBackgroundStyle.LIQUID_SILK -> drawLiquidSilk(0.4f, primaryColor, secondaryColor, glowColor, spark)
                MvBackgroundStyle.KALEIDOSCOPE -> drawKaleidoscope(0.4f, primaryColor, secondaryColor, glowColor, spark)
                MvBackgroundStyle.FIREFLIES -> drawFireflies(0.4f, primaryColor, secondaryColor, glowColor, spark)
            }
        }
        return
    }

    Canvas(modifier = modifier) {
        val p = phase
        when (style) {
            MvBackgroundStyle.COVER_GLOW -> drawCoverGlowAura(p, primaryColor, secondaryColor, glowColor, isDarkTheme)
            MvBackgroundStyle.GEOMETRIC -> drawGeometricShapes(p, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
            MvBackgroundStyle.AURORA_RIBBONS -> drawAuroraRibbons(p, primaryColor, secondaryColor, glowColor)
            MvBackgroundStyle.PRISM_BEAMS -> drawPrismBeams(p, primaryColor, secondaryColor, glowColor, spark)
            MvBackgroundStyle.STARFIELD_NEBULA -> drawStarfieldNebula(p, primaryColor, secondaryColor, glowColor, spark)
            MvBackgroundStyle.VINYL_ORBIT -> drawVinylOrbit(p, primaryColor, secondaryColor, glowColor, spark)
            MvBackgroundStyle.CYBER_WAVE -> drawCyberWaves(p, primaryColor, secondaryColor, glowColor, spark)
            MvBackgroundStyle.RAIN_GLASS -> drawRainGlass(p, primaryColor, secondaryColor, glowColor, spark)
            MvBackgroundStyle.SUNSET_HORIZON -> drawSunsetHorizon(p, primaryColor, secondaryColor, glowColor, spark, isDarkTheme)
            MvBackgroundStyle.LIQUID_SILK -> drawLiquidSilk(p, primaryColor, secondaryColor, glowColor, spark)
            MvBackgroundStyle.KALEIDOSCOPE -> drawKaleidoscope(p, primaryColor, secondaryColor, glowColor, spark)
            MvBackgroundStyle.FIREFLIES -> drawFireflies(p, primaryColor, secondaryColor, glowColor, spark)
        }
    }
}

private fun DrawScope.drawAuroraRibbons(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
) {
    val w = size.width
    val h = size.height

    // 3 flowing silk aurora curtains sweeping across the mid-lower stage
    repeat(3) { layer ->
        val path = Path()
        val yBase = h * (0.42f + layer * 0.16f)
        val amp = h * (0.07f + layer * 0.025f)
        val freq = 1.6f + layer * 0.55f
        val speed = p * (1.2f + layer * 0.35f) + layer * 1.9f
        val steps = 42
        path.moveTo(0f, h)
        for (i in 0..steps) {
            val u = i / steps.toFloat()
            val x = u * w
            val y = yBase +
                sin(u * PI.toFloat() * freq + speed) * amp +
                cos(u * PI.toFloat() * (freq * 1.7f) - speed * 0.6f) * (amp * 0.42f)
            path.lineTo(x, y)
        }
        path.lineTo(w, h)
        path.close()

        val cTop = when (layer) {
            0 -> primary.copy(alpha = 0.22f)
            1 -> secondary.copy(alpha = 0.18f)
            else -> glow.copy(alpha = 0.15f)
        }
        drawPath(
            path = path,
            brush = Brush.verticalGradient(
                colors = listOf(cTop, cTop.copy(alpha = 0.03f), Color.Transparent),
                startY = yBase - amp * 1.4f,
                endY = h,
            ),
        )
        // Delicate luminous ridge highlight along the crest of each aurora curtain
        val crestPath = Path()
        for (i in 0..steps) {
            val u = i / steps.toFloat()
            val x = u * w
            val y = yBase +
                sin(u * PI.toFloat() * freq + speed) * amp +
                cos(u * PI.toFloat() * (freq * 1.7f) - speed * 0.6f) * (amp * 0.42f)
            if (i == 0) crestPath.moveTo(x, y) else crestPath.lineTo(x, y)
        }
        drawPath(
            path = crestPath,
            color = cTop.copy(alpha = (cTop.alpha * 1.45f).coerceAtMost(0.45f)),
            style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round),
        )
    }

    // Soft top sweeping glow curtains
    drawBeam(
        origin = Offset(w * (0.20f + 0.16f * sin(p)), -h * 0.08f),
        tipCenter = Offset(w * (0.46f + 0.18f * cos(p * 0.8f)), h * 0.85f),
        halfSpread = w * 0.22f,
        color = primary.copy(alpha = 0.16f),
    )
    drawBeam(
        origin = Offset(w * (0.82f - 0.14f * cos(p * 0.9f)), -h * 0.08f),
        tipCenter = Offset(w * (0.54f - 0.16f * sin(p * 0.7f)), h * 0.82f),
        halfSpread = w * 0.20f,
        color = secondary.copy(alpha = 0.14f),
    )

    drawBokehOrbs(p, primary, secondary, alphaMul = 1.15f)
    drawFloatingDust(p, primary, secondary, glow, count = 26, driftUp = true)
}

private fun DrawScope.drawPrismBeams(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
) {
    val w = size.width
    val h = size.height

    // Dramatic criss-crossing volumetric stage spotlights
    val leftSweep = sin(p * 1.2f)
    val rightSweep = cos(p * 1.05f)
    drawBeam(
        origin = Offset(w * 0.06f, -h * 0.06f),
        tipCenter = Offset(w * (0.56f + 0.28f * leftSweep), h * 1.05f),
        halfSpread = w * 0.18f,
        color = primary.copy(alpha = 0.26f),
    )
    drawBeam(
        origin = Offset(w * 0.94f, -h * 0.06f),
        tipCenter = Offset(w * (0.44f - 0.28f * rightSweep), h * 1.05f),
        halfSpread = w * 0.18f,
        color = secondary.copy(alpha = 0.24f),
    )
    drawBeam(
        origin = Offset(w * (0.50f + 0.14f * sin(p * 0.7f)), -h * 0.10f),
        tipCenter = Offset(w * (0.50f - 0.20f * cos(p * 0.7f)), h * 0.98f),
        halfSpread = w * 0.14f,
        color = glow.copy(alpha = 0.18f),
    )

    // Delicate diagonal prismatic light shafts
    val r = maxOf(w, h) * 0.50f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(spark.copy(alpha = 0.09f), primary.copy(alpha = 0.08f), Color.Transparent),
            center = Offset(w * 0.5f, h * 0.45f),
            radius = r,
        ),
        radius = r,
        center = Offset(w * 0.5f, h * 0.45f),
    )
    drawCircle(
        color = primary.copy(alpha = 0.14f + 0.05f * sin(p * 2f)),
        radius = minOf(w, h) * (0.34f + 0.025f * cos(p * 1.5f)),
        center = Offset(w * 0.5f, h * 0.5f),
        style = Stroke(width = 1.5.dp.toPx()),
    )
    drawCircle(
        color = secondary.copy(alpha = 0.10f + 0.04f * cos(p * 2f)),
        radius = minOf(w, h) * (0.46f + 0.03f * sin(p * 1.3f)),
        center = Offset(w * 0.5f, h * 0.5f),
        style = Stroke(width = 1.dp.toPx()),
    )

    drawBokehOrbs(p, primary, secondary, alphaMul = 1.1f)
    drawFloatingDust(p, primary, glow, spark, count = 28, driftUp = true)
}

private fun DrawScope.drawStarfieldNebula(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
) {
    val w = size.width
    val h = size.height

    // Deep cosmic drifting nebula clouds
    val n1 = Offset(w * (0.28f + 0.10f * sin(p * 0.8f)), h * (0.38f + 0.08f * cos(p * 0.7f)))
    val n2 = Offset(w * (0.72f - 0.11f * cos(p * 0.9f)), h * (0.60f - 0.09f * sin(p * 0.6f)))
    val n3 = Offset(w * (0.50f + 0.08f * sin(p * 1.1f)), h * (0.28f + 0.06f * cos(p * 1.2f)))
    val bigR = maxOf(w, h) * 0.45f
    drawCircle(
        brush = Brush.radialGradient(listOf(primary.copy(alpha = 0.24f), Color.Transparent), n1, bigR),
        radius = bigR,
        center = n1,
    )
    drawCircle(
        brush = Brush.radialGradient(listOf(secondary.copy(alpha = 0.22f), Color.Transparent), n2, bigR * 0.92f),
        radius = bigR * 0.92f,
        center = n2,
    )
    drawCircle(
        brush = Brush.radialGradient(listOf(glow.copy(alpha = 0.16f), Color.Transparent), n3, bigR * 0.75f),
        radius = bigR * 0.75f,
        center = n3,
    )

    // Twinkling multi-depth stars
    MvStars.forEach { star ->
        val twinkle = (0.35f + 0.65f * ((sin(p * star.speed * 2.4f + star.phase) + 1f) * 0.5f))
        val sx = ((star.x + (p / (2f * PI.toFloat())) * 0.04f * star.speed) % 1f) * w
        val sy = star.y * h
        val r = star.radiusDp.dp.toPx()
        val c = if (star.useSecondary) secondary else spark
        drawCircle(
            color = c.copy(alpha = (star.alpha * twinkle).coerceIn(0f, 0.95f)),
            radius = r,
            center = Offset(sx, sy),
        )
        if (r > 1.8.dp.toPx()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(c.copy(alpha = 0.24f * twinkle), Color.Transparent),
                    center = Offset(sx, sy),
                    radius = r * 4f,
                ),
                radius = r * 4f,
                center = Offset(sx, sy),
            )
        }
    }

    // Two delicate diagonal shooting meteor streaks
    repeat(2) { idx ->
        val cycle = ((p / (2f * PI.toFloat())) * (1.5f + idx * 0.5f) + idx * 0.45f) % 1f
        if (cycle < 0.22f) {
            val t = cycle / 0.22f
            val alpha = sin(t * PI.toFloat()).coerceIn(0f, 1f) * 0.65f
            val startX = w * (0.15f + idx * 0.48f + t * 0.32f)
            val startY = h * (0.08f + idx * 0.12f + t * 0.36f)
            val tailX = startX - w * 0.09f
            val tailY = startY - h * 0.11f
            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, spark.copy(alpha = alpha)),
                    start = Offset(tailX, tailY),
                    end = Offset(startX, startY),
                ),
                start = Offset(tailX, tailY),
                end = Offset(startX, startY),
                strokeWidth = 1.6.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
}

private fun DrawScope.drawVinylOrbit(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
) {
    val w = size.width
    val h = size.height
    val center = Offset(w * 0.5f, h * 0.5f)
    val baseR = minOf(w, h) * 0.19f

    // Warm central radiant disc glow
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                primary.copy(alpha = 0.22f + 0.06f * sin(p * 2f)),
                secondary.copy(alpha = 0.10f),
                Color.Transparent,
            ),
            center = center,
            radius = maxOf(w, h) * 0.48f,
        ),
        radius = maxOf(w, h) * 0.48f,
        center = center,
    )

    // Rotating concentric luminous vinyl groove arcs
    repeat(6) { i ->
        val radius = baseR + i * minOf(w, h) * 0.095f
        val startAngle = ((p * (180f / PI.toFloat())) * (if (i % 2 == 0) 1f else -0.7f) + i * 52f) % 360f
        val sweep = 110f + (i % 3) * 58f
        val ringColor = when (i % 3) {
            0 -> primary
            1 -> secondary
            else -> glow
        }
        drawArc(
            color = ringColor.copy(alpha = (0.28f - i * 0.03f).coerceAtLeast(0.08f)),
            startAngle = startAngle,
            sweepAngle = sweep,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width = (1.6f + (i % 2) * 1.1f).dp.toPx(), cap = StrokeCap.Round),
        )
        // Subtle companion opposite arc
        drawArc(
            color = spark.copy(alpha = 0.10f),
            startAngle = startAngle + 190f,
            sweepAngle = 48f,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round),
        )

        // Orbiting glowing node speck
        val rad = (startAngle + sweep) * (PI.toFloat() / 180f)
        val dotPos = Offset(center.x + cos(rad) * radius, center.y + sin(rad) * radius)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(spark.copy(alpha = 0.55f), ringColor.copy(alpha = 0.25f), Color.Transparent),
                dotPos,
                10.dp.toPx(),
            ),
            radius = 10.dp.toPx(),
            center = dotPos,
        )
    }

    // Gently expanding harmonic pulse ripples radiating outward from the disc center
    val norm = p / (2f * PI.toFloat())
    repeat(2) { idx ->
        val t = (norm * 1.4f + idx * 0.5f) % 1f
        val pulseR = baseR + t * minOf(w, h) * 0.62f
        val pulseAlpha = ((1f - t) * 0.22f).coerceIn(0f, 0.22f)
        drawCircle(
            color = glow.copy(alpha = pulseAlpha),
            radius = pulseR,
            center = center,
            style = Stroke(width = 1.4.dp.toPx()),
        )
    }
    drawFloatingDust(p, primary, secondary, spark, count = 18, driftUp = false)
}

private fun DrawScope.drawCyberWaves(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
) {
    val w = size.width
    val h = size.height
    val barCount = 44
    val spacing = w / barCount.toFloat()

    // Soft rhythmic equalizer bars emerging cleanly along bottom edge
    for (i in 0 until barCount) {
        val u = i / barCount.toFloat()
        val envelope = sin(u * PI.toFloat()).coerceIn(0f, 1f)
        val wave = (
            sin(u * 12f + p * 3.2f) * 0.45f +
                cos(u * 21f - p * 2.1f) * 0.35f +
                sin(u * 5f + p * 1.4f) * 0.20f +
                1f
            ) * 0.5f
        val barHeight = (h * (0.04f + 0.24f * wave * (0.35f + 0.65f * envelope)))
        val x = i * spacing + spacing * 0.5f
        val c = if (i % 2 == 0) primary else secondary
        drawLine(
            brush = Brush.verticalGradient(
                colors = listOf(c.copy(alpha = 0.32f), c.copy(alpha = 0.05f)),
                startY = h - barHeight,
                endY = h,
            ),
            start = Offset(x, h),
            end = Offset(x, h - barHeight),
            strokeWidth = (spacing * 0.46f).coerceAtLeast(2.dp.toPx()),
            cap = StrokeCap.Round,
        )
        // Floating glowing peak bead hovering above each equalizer bar
        val beadY = (h - barHeight - 8.dp.toPx() - 6.dp.toPx() * wave).coerceAtLeast(8.dp.toPx())
        drawCircle(
            color = spark.copy(alpha = (0.28f + 0.36f * wave * envelope).coerceIn(0f, 0.65f)),
            radius = (1.6f + wave * 1.4f).dp.toPx(),
            center = Offset(x, beadY),
        )
    }

    // 4 luminous harmonic line ribbons floating across the mid-lower stage
    repeat(4) { layer ->
        val path = Path()
        val yMid = h * (0.58f + layer * 0.08f)
        val amp = h * (0.032f + layer * 0.012f)
        val steps = 56
        for (i in 0..steps) {
            val u = i / steps.toFloat()
            val x = u * w
            val y = yMid +
                sin(u * PI.toFloat() * (2.4f + layer * 0.6f) + p * (2.0f + layer * 0.4f)) * amp +
                cos(u * PI.toFloat() * 4.2f - p * 1.5f) * (amp * 0.35f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val lineColor = when (layer) {
            0 -> spark.copy(alpha = 0.22f)
            1 -> primary.copy(alpha = 0.34f)
            2 -> secondary.copy(alpha = 0.28f)
            else -> glow.copy(alpha = 0.22f)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = (1.2f + (3 - layer) * 0.5f).dp.toPx(), cap = StrokeCap.Round),
        )
    }
    drawFloatingDust(p, primary, secondary, spark, count = 20, driftUp = true)
}

private fun DrawScope.drawRainGlass(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
) {
    val w = size.width
    val h = size.height

    // Warm/cool soft bokeh pools behind glass
    drawBokehOrbs(p, primary, secondary, alphaMul = 1.45f)

    // Top ambient glow wash
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                glow.copy(alpha = 0.14f),
                Color.Transparent,
                primary.copy(alpha = 0.12f),
            ),
        ),
    )

    // Slanted dreamy luminous rain droplets streaking softly downward
    val normalizedPhase = p / (2f * PI.toFloat())
    MvRainDrops.forEach { drop ->
        val progress = (normalizedPhase * drop.speedMul * 4.0f + drop.phaseOffset) % 1f
        val headY = (progress * 1.35f - 0.18f) * h
        val lenPx = drop.lengthDp.dp.toPx()
        val headX = drop.x * w - progress * w * 0.04f
        val tailX = headX + lenPx * 0.09f
        val tailY = headY - lenPx
        val c = if (drop.useSecondary) secondary else primary
        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, c.copy(alpha = drop.alpha), spark.copy(alpha = drop.alpha * 0.85f)),
                start = Offset(tailX, tailY),
                end = Offset(headX, headY),
            ),
            start = Offset(tailX, tailY),
            end = Offset(headX, headY),
            strokeWidth = drop.strokeDp.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawBeam(
    origin: Offset,
    tipCenter: Offset,
    halfSpread: Float,
    color: Color,
) {
    val path = Path().apply {
        moveTo(origin.x - halfSpread * 0.08f, origin.y)
        lineTo(origin.x + halfSpread * 0.08f, origin.y)
        lineTo(tipCenter.x + halfSpread, tipCenter.y)
        lineTo(tipCenter.x - halfSpread, tipCenter.y)
        close()
    }
    drawPath(
        path = path,
        brush = Brush.verticalGradient(
            colors = listOf(color, color.copy(alpha = color.alpha * 0.35f), Color.Transparent),
            startY = origin.y,
            endY = tipCenter.y,
        ),
    )
}

private fun DrawScope.drawBokehOrbs(
    p: Float,
    primary: Color,
    secondary: Color,
    alphaMul: Float = 1f,
) {
    val w = size.width
    val h = size.height
    MvDepthOrbs.forEach { orb ->
        val t = p * orb.speed + orb.phase
        val cx = w * (orb.baseX + orb.driftX * sin(t))
        val cy = h * (orb.baseY + orb.driftY * cos(t * 0.85f))
        val r = orb.radiusDp.dp.toPx()
        val c = if (orb.useSecondary) secondary else primary
        val twinkle = 0.65f + 0.35f * sin(t * 1.5f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    c.copy(alpha = (orb.alpha * twinkle * alphaMul).coerceIn(0f, 0.45f)),
                    Color.Transparent,
                ),
                center = Offset(cx, cy),
                radius = r,
            ),
            radius = r,
            center = Offset(cx, cy),
        )
    }
}

/**
 * Shared lightweight floating luminous dust/spark particles with deterministic positions
 * and gentle sinusoidal sway so backgrounds feel richly alive at 60fps.
 */
private fun DrawScope.drawFloatingDust(
    p: Float,
    primary: Color,
    secondary: Color,
    accent: Color,
    count: Int = 24,
    driftUp: Boolean = true,
) {
    val w = size.width
    val h = size.height
    val norm = p / (2f * PI.toFloat())
    for (i in 0 until count) {
        val seed = (i * 53 + 17) % 100
        val speed = 0.55f + (seed % 5) * 0.19f
        val phaseOff = (i * 0.37f) % 1f
        val baseX = ((i * 29 + 11) % 94 + 3) / 100f
        val progress = (norm * speed + phaseOff) % 1f
        val y = if (driftUp) {
            h * (1.06f - progress * 1.14f)
        } else {
            h * (((i * 43 + 7) % 92 + 4) / 100f + 0.035f * sin(p * speed + phaseOff * 6.28f))
        }
        val x = w * (baseX + sin(p * speed * 1.6f + phaseOff * 9f) * (0.014f + (seed % 4) * 0.006f))
        val fadeEdge = if (driftUp) sin(progress * PI.toFloat()).coerceIn(0f, 1f) else (0.55f + 0.45f * sin(p * 2.2f + i))
        val alpha = ((0.18f + (seed % 6) * 0.06f) * fadeEdge).coerceIn(0f, 0.58f)
        val radius = (1.4f + (seed % 4) * 0.9f).dp.toPx()
        val col = when (i % 3) {
            0 -> primary
            1 -> secondary
            else -> accent
        }
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(col.copy(alpha = alpha), Color.Transparent),
                center = Offset(x, y),
                radius = radius * 3.2f,
            ),
            radius = radius * 3.2f,
            center = Offset(x, y),
        )
        drawCircle(
            color = accent.copy(alpha = (alpha * 1.1f).coerceAtMost(0.75f)),
            radius = radius * 0.55f,
            center = Offset(x, y),
        )
    }
}

private data class FireflySpec(
    val baseX: Float,
    val speedMul: Float,
    val phaseOffset: Float,
    val swayAmp: Float,
    val radiusDp: Float,
    val alpha: Float,
    val useSecondary: Boolean,
)

private val MvFireflies = List(38) { i ->
    val seed = (i * 83 + 31) % 100
    FireflySpec(
        baseX = ((i * 31 + 13) % 94 + 3) / 100f,
        speedMul = 0.55f + (seed % 7) * 0.16f,
        phaseOffset = (i * 0.41f) % 1f,
        swayAmp = 0.018f + (seed % 5) * 0.008f,
        radiusDp = 2.0f + (seed % 5) * 1.1f,
        alpha = 0.28f + (seed % 8) * 0.075f,
        useSecondary = i % 3 == 0,
    )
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
    val horizonY = h * 0.62f
    val sunCenter = Offset(w * 0.5f, horizonY - h * 0.04f)
    val sunRadius = minOf(w, h) * (0.24f + 0.015f * sin(p * 1.6f))
    val floorEdge = if (isDarkTheme) Color.Black.copy(alpha = 0.36f) else primary.copy(alpha = 0.12f)
    val floorTop = if (isDarkTheme) Color(0xBB070912) else Color(0x88EDF1F9)
    val floorBottom = if (isDarkTheme) Color(0x8804050B) else primary.copy(alpha = 0.18f)

    // Wide horizon atmospheric haze
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                secondary.copy(alpha = 0.18f),
                primary.copy(alpha = 0.28f),
                floorEdge,
            ),
            startY = h * 0.1f,
            endY = h,
        ),
    )

    // Radiant breathing sun/moon halo
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                (if (isDarkTheme) Color.White else glow).copy(alpha = 0.34f),
                glow.copy(alpha = 0.30f),
                primary.copy(alpha = 0.14f),
                Color.Transparent,
            ),
            center = sunCenter,
            radius = sunRadius * 2.2f,
        ),
        radius = sunRadius * 2.2f,
        center = sunCenter,
    )

    // Sliced retro-cinema sun disc
    drawCircle(
        brush = Brush.verticalGradient(
            colors = listOf(
                (if (isDarkTheme) Color.White else glow).copy(alpha = 0.42f),
                glow.copy(alpha = 0.32f),
                primary.copy(alpha = 0.18f),
            ),
            startY = sunCenter.y - sunRadius,
            endY = horizonY,
        ),
        radius = sunRadius,
        center = sunCenter,
    )

    // Perspective horizon plane with subtle scrolling grid lines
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
            colors = listOf(Color.Transparent, glow.copy(alpha = 0.55f), spark.copy(alpha = 0.50f), glow.copy(alpha = 0.55f), Color.Transparent),
        ),
        start = Offset(0f, horizonY),
        end = Offset(w, horizonY),
        strokeWidth = 1.6.dp.toPx(),
    )

    val norm = (p / (2f * PI.toFloat()))
    // Horizontal receding perspective bars
    repeat(7) { i ->
        val t = ((norm * 2.0f + i / 7f) % 1f)
        val curved = t * t
        val y = horizonY + curved * (h - horizonY)
        drawLine(
            color = primary.copy(alpha = (0.08f + 0.24f * curved).coerceIn(0f, 0.36f)),
            start = Offset(0f, y),
            end = Offset(w, y),
            strokeWidth = (0.8f + curved * 1.4f).dp.toPx(),
        )
    }
    // Radiating perspective meridians
    for (i in -5..5) {
        val topX = w * 0.5f + i * (w * 0.055f)
        val bottomX = w * 0.5f + i * (w * 0.22f)
        drawLine(
            brush = Brush.verticalGradient(
                colors = listOf(secondary.copy(alpha = 0.12f), primary.copy(alpha = 0.24f)),
                startY = horizonY,
                endY = h,
            ),
            start = Offset(topX, horizonY),
            end = Offset(bottomX, h),
            strokeWidth = 1.dp.toPx(),
        )
    }
    drawFloatingDust(p, glow, primary, spark, count = 22, driftUp = true)
}

private fun DrawScope.drawLiquidSilk(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
) {
    val w = size.width
    val h = size.height
    val maxDim = maxOf(w, h)

    // 5 slow-morphing luminous silk pools drifting and blending organically
    val centers = listOf(
        Offset(w * (0.24f + 0.18f * sin(p * 0.9f)), h * (0.34f + 0.16f * cos(p * 0.7f))),
        Offset(w * (0.76f - 0.17f * cos(p * 0.8f)), h * (0.64f - 0.15f * sin(p * 0.9f))),
        Offset(w * (0.50f + 0.22f * sin(p * 0.6f + 1.4f)), h * (0.50f + 0.18f * sin(p * 1.1f))),
        Offset(w * (0.20f + 0.16f * cos(p * 1.2f)), h * (0.78f - 0.12f * sin(p * 0.8f))),
        Offset(w * (0.82f - 0.16f * sin(p * 1.0f)), h * (0.24f + 0.14f * cos(p * 1.3f))),
    )
    val colors = listOf(primary, secondary, glow, secondary, primary)
    val radii = listOf(0.46f, 0.44f, 0.40f, 0.36f, 0.34f)
    centers.forEachIndexed { idx, c ->
        val r = maxDim * radii[idx] * (0.92f + 0.08f * sin(p * 1.4f + idx * 1.3f))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    colors[idx].copy(alpha = 0.28f),
                    colors[idx].copy(alpha = 0.10f),
                    Color.Transparent,
                ),
                center = c,
                radius = r,
            ),
            radius = r,
            center = c,
        )
    }

    // Translucent sweeping silk contour arcs
    repeat(3) { layer ->
        val path = Path()
        val steps = 48
        val baseY = h * (0.28f + layer * 0.24f)
        for (i in 0..steps) {
            val u = i / steps.toFloat()
            val x = u * w
            val y = baseY +
                sin(u * PI.toFloat() * (1.8f + layer * 0.4f) + p * (1.1f + layer * 0.3f) + layer) * (h * 0.11f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = spark.copy(alpha = 0.11f - layer * 0.02f),
            style = Stroke(width = (1.6f + layer * 0.5f).dp.toPx(), cap = StrokeCap.Round),
        )
    }
    drawFloatingDust(p, primary, secondary, glow, count = 22, driftUp = false)
}

private fun DrawScope.drawKaleidoscope(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
) {
    val w = size.width
    val h = size.height
    val center = Offset(w * 0.5f, h * 0.5f)
    val maxR = maxOf(w, h) * 0.62f
    val petals = 8

    // Soft central ambient wash
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(glow.copy(alpha = 0.22f), primary.copy(alpha = 0.12f), Color.Transparent),
            center = center,
            radius = maxR,
        ),
        radius = maxR,
        center = center,
    )

    // Slowly counter-rotating symmetric prism petals
    repeat(2) { ring ->
        val dir = if (ring == 0) 1f else -0.65f
        val rInner = minOf(w, h) * (if (ring == 0) 0.16f else 0.26f)
        val rOuter = minOf(w, h) * (if (ring == 0) 0.52f else 0.66f)
        val halfAngle = (PI.toFloat() / petals) * (if (ring == 0) 0.62f else 0.46f)
        val baseColor = if (ring == 0) primary else secondary
        for (i in 0 until petals) {
            val angle = p * dir * 0.6f + i * (2f * PI.toFloat() / petals)
            val tip = Offset(center.x + cos(angle) * rOuter, center.y + sin(angle) * rOuter)
            val left = Offset(
                center.x + cos(angle - halfAngle) * (rInner + (rOuter - rInner) * 0.48f),
                center.y + sin(angle - halfAngle) * (rInner + (rOuter - rInner) * 0.48f),
            )
            val right = Offset(
                center.x + cos(angle + halfAngle) * (rInner + (rOuter - rInner) * 0.48f),
                center.y + sin(angle + halfAngle) * (rInner + (rOuter - rInner) * 0.48f),
            )
            val base = Offset(center.x + cos(angle) * rInner, center.y + sin(angle) * rInner)
            val diamond = Path().apply {
                moveTo(base.x, base.y)
                lineTo(left.x, left.y)
                lineTo(tip.x, tip.y)
                lineTo(right.x, right.y)
                close()
            }
            val shimmer = 0.08f + 0.06f * sin(p * 2f + i * 0.9f + ring)
            drawPath(
                path = diamond,
                color = baseColor.copy(alpha = shimmer),
            )
            drawPath(
                path = diamond,
                color = spark.copy(alpha = shimmer * 0.95f),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
    }
    drawFloatingDust(p, primary, secondary, spark, count = 20, driftUp = false)
}

private fun DrawScope.drawFireflies(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
) {
    val w = size.width
    val h = size.height

    // Soft slanted canopy light shafts from upper left
    drawBeam(
        origin = Offset(w * 0.14f, -h * 0.08f),
        tipCenter = Offset(w * (0.42f + 0.08f * sin(p * 0.7f)), h * 1.05f),
        halfSpread = w * 0.22f,
        color = glow.copy(alpha = 0.14f),
    )
    drawBeam(
        origin = Offset(w * 0.68f, -h * 0.08f),
        tipCenter = Offset(w * (0.76f - 0.07f * cos(p * 0.6f)), h * 1.05f),
        halfSpread = w * 0.18f,
        color = secondary.copy(alpha = 0.12f),
    )

    // Warm lower mist
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.Transparent, primary.copy(alpha = 0.14f)),
            startY = h * 0.55f,
            endY = h,
        ),
    )

    // Rising glowing firefly embers swaying softly upward
    val norm = p / (2f * PI.toFloat())
    MvFireflies.forEach { fly ->
        val progress = (norm * fly.speedMul * 2.2f + fly.phaseOffset) % 1f
        val y = h * (1.08f - progress * 1.22f)
        val x = w * (fly.baseX + sin(p * 2.2f * fly.speedMul + fly.phaseOffset * 9f) * fly.swayAmp)
        val fadeEdge = sin(progress * PI.toFloat()).coerceIn(0f, 1f)
        val flicker = 0.55f + 0.45f * sin(p * 4.5f + fly.phaseOffset * 18f)
        val alpha = (fly.alpha * fadeEdge * flicker).coerceIn(0f, 0.92f)
        val c = if (fly.useSecondary) secondary else glow
        val r = fly.radiusDp.dp.toPx()

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(spark.copy(alpha = alpha * 0.9f), c.copy(alpha = alpha * 0.55f), Color.Transparent),
                center = Offset(x, y),
                radius = r * 4.6f,
            ),
            radius = r * 4.6f,
            center = Offset(x, y),
        )
        drawCircle(
            color = spark.copy(alpha = (alpha * 1.0f).coerceAtMost(0.95f)),
            radius = r * 0.65f,
            center = Offset(x, y),
        )
    }
}

private fun DrawScope.drawCoverGlowAura(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    isDarkTheme: Boolean,
) {
    val w = size.width
    val h = size.height
    val maxDim = maxOf(w, h)
    val rimAlpha = if (isDarkTheme) 0.42f else 0.24f
    val mode = if (isDarkTheme) BlendMode.Screen else BlendMode.Plus

    // Perimeter luminous glow halos blooming from opposite corners so the center cover stays clear
    val c1 = Offset(w * (0.08f + 0.06f * sin(p * 0.7f)), h * (0.14f + 0.06f * cos(p * 0.6f)))
    val c2 = Offset(w * (0.92f - 0.06f * cos(p * 0.65f)), h * (0.86f - 0.06f * sin(p * 0.75f)))
    val c3 = Offset(w * (0.86f - 0.05f * sin(p * 0.5f)), h * (0.12f + 0.05f * cos(p * 0.55f)))

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(glow.copy(alpha = rimAlpha), primary.copy(alpha = rimAlpha * 0.36f), Color.Transparent),
            center = c1,
            radius = maxDim * 0.48f,
        ),
        radius = maxDim * 0.48f,
        center = c1,
        blendMode = mode,
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(secondary.copy(alpha = rimAlpha * 0.90f), Color.Transparent),
            center = c2,
            radius = maxDim * 0.46f,
        ),
        radius = maxDim * 0.46f,
        center = c2,
        blendMode = mode,
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(primary.copy(alpha = rimAlpha * 0.58f), Color.Transparent),
            center = c3,
            radius = maxDim * 0.36f,
        ),
        radius = maxDim * 0.36f,
        center = c3,
        blendMode = mode,
    )

    // Delicate inner luminous rim glow framing the viewport without obscuring the cover art
    val strokeW = (maxDim * 0.045f).coerceIn(18f, 52f)
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(
                glow.copy(alpha = if (isDarkTheme) 0.22f else 0.14f),
                primary.copy(alpha = if (isDarkTheme) 0.12f else 0.08f),
                secondary.copy(alpha = if (isDarkTheme) 0.20f else 0.12f),
            ),
            start = Offset.Zero,
            end = Offset(w, h),
        ),
        style = Stroke(width = strokeW),
        blendMode = mode,
    )
}

private data class GeoShapeSpec(
    val baseX: Float,
    val baseY: Float,
    val sizeFraction: Float,
    val sides: Int, // 0 = circle, 3 = triangle, 4 = diamond, 6 = hexagon
    val rotSpeed: Float,
    val driftX: Float,
    val driftY: Float,
    val phase: Float,
    val filled: Boolean,
    val colorSlot: Int,
)

private val MvGeoShapes = listOf(
    GeoShapeSpec(0.14f, 0.24f, 0.17f, 6, 0.45f, 0.03f, 0.025f, 0.2f, false, 0),
    GeoShapeSpec(0.84f, 0.22f, 0.14f, 3, -0.55f, 0.025f, 0.03f, 1.1f, true, 1),
    GeoShapeSpec(0.22f, 0.78f, 0.16f, 4, 0.40f, 0.035f, 0.02f, 2.0f, true, 2),
    GeoShapeSpec(0.80f, 0.74f, 0.20f, 6, -0.35f, 0.025f, 0.03f, 2.8f, false, 1),
    GeoShapeSpec(0.52f, 0.18f, 0.09f, 0, 0.25f, 0.04f, 0.02f, 0.8f, false, 2),
    GeoShapeSpec(0.46f, 0.84f, 0.11f, 3, 0.65f, 0.03f, 0.025f, 3.6f, false, 0),
    GeoShapeSpec(0.08f, 0.56f, 0.08f, 4, -0.75f, 0.02f, 0.035f, 4.4f, true, 0),
    GeoShapeSpec(0.92f, 0.48f, 0.09f, 0, -0.35f, 0.02f, 0.03f, 5.1f, true, 2),
    GeoShapeSpec(0.36f, 0.44f, 0.06f, 6, 0.90f, 0.035f, 0.03f, 1.9f, false, 1),
    GeoShapeSpec(0.67f, 0.54f, 0.07f, 4, -0.80f, 0.03f, 0.025f, 3.1f, false, 0),
)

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
    val paletteColors = listOf(primary, secondary, glow)
    val fillBase = if (isDarkTheme) 0.12f else 0.14f
    val strokeBase = if (isDarkTheme) 0.28f else 0.24f

    val centers = MvGeoShapes.map { spec ->
        val t = p + spec.phase
        Offset(
            x = w * (spec.baseX + spec.driftX * sin(t * 0.9f)),
            y = h * (spec.baseY + spec.driftY * cos(t * 0.75f)),
        )
    }

    // Subtle geometric constellation lines connecting nearby shapes
    for (i in 0 until centers.size) {
        val next = (i + 2) % centers.size
        drawLine(
            color = spark.copy(alpha = if (isDarkTheme) 0.07f else 0.08f),
            start = centers[i],
            end = centers[next],
            strokeWidth = 1.dp.toPx(),
        )
    }

    // Draw drifting rotating polygons & rings
    MvGeoShapes.forEachIndexed { idx, spec ->
        val c = centers[idx]
        val r = minDim * spec.sizeFraction * (0.94f + 0.06f * sin(p * 1.6f + spec.phase))
        val col = paletteColors[spec.colorSlot % paletteColors.size]
        val angle = p * spec.rotSpeed + spec.phase

        if (spec.sides == 0) {
            if (spec.filled) {
                drawCircle(
                    color = col.copy(alpha = fillBase),
                    radius = r,
                    center = c,
                )
            }
            drawCircle(
                color = col.copy(alpha = strokeBase),
                radius = r,
                center = c,
                style = Stroke(width = 1.5.dp.toPx()),
            )
            // Companion inner ring
            drawCircle(
                color = spark.copy(alpha = strokeBase * 0.45f),
                radius = r * 0.56f,
                center = c,
                style = Stroke(width = 0.9.dp.toPx()),
            )
        } else {
            val path = Path()
            for (v in 0 until spec.sides) {
                val theta = angle + v * (2f * PI.toFloat() / spec.sides)
                val px = c.x + cos(theta) * r
                val py = c.y + sin(theta) * r
                if (v == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            if (spec.filled) {
                drawPath(
                    path = path,
                    brush = Brush.radialGradient(
                        colors = listOf(col.copy(alpha = fillBase * 1.35f), col.copy(alpha = fillBase * 0.25f)),
                        center = c,
                        radius = r,
                    ),
                )
            }
            drawPath(
                path = path,
                color = col.copy(alpha = strokeBase),
                style = Stroke(width = 1.6.dp.toPx()),
            )
            // Subtle inner accent edge
            drawPath(
                path = path,
                color = spark.copy(alpha = strokeBase * 0.35f),
                style = Stroke(width = 0.75.dp.toPx()),
            )
        }
    }

    // Glowing anchor nodes gliding along shape centers + floating ambient dust
    centers.forEachIndexed { idx, c ->
        val nodeCol = paletteColors[idx % paletteColors.size]
        val pulse = 0.65f + 0.35f * sin(p * 2.2f + idx * 1.1f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(spark.copy(alpha = 0.45f * pulse), nodeCol.copy(alpha = 0.24f * pulse), Color.Transparent),
                center = c,
                radius = 12.dp.toPx(),
            ),
            radius = 12.dp.toPx(),
            center = c,
        )
    }
    drawFloatingDust(p, primary, secondary, glow, count = 24, driftUp = true)
}
