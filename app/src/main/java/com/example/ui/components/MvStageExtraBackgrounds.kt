package com.example.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Six brand-new dazzling MV stage backgrounds.
 * Every single motion uses exact integer multiples of `p in [0, 2*PI)` / `norm in [0, 1)`
 * so animations loop endlessly with zero jump or snap.
 */

internal fun DrawScope.drawHyperWarp(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
    isDarkTheme: Boolean,
) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val cy = h * 0.48f
    val maxR = kotlin.math.hypot(w, h) * 0.58f
    val mode = mvGlowBlend(isDarkTheme)
    val norm = mvPhaseNorm(p)
    val baseMul = if (isDarkTheme) 1f else 0.58f
    val palette = arrayOf(primary, secondary, glow, spark)

    // Glowing hyperspace core bloom
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                spark.copy(alpha = (0.30f * baseMul).coerceIn(0f, 1f)),
                glow.copy(alpha = (0.28f * baseMul).coerceIn(0f, 1f)),
                primary.copy(alpha = (0.14f * baseMul).coerceIn(0f, 1f)),
                Color.Transparent,
            ),
            center = Offset(cx, cy),
            radius = maxR * 0.56f,
        ),
        radius = maxR * 0.56f,
        center = Offset(cx, cy),
        blendMode = mode,
    )

    // 72 radiating light-speed streaks accelerating outward (exact integer cycles!)
    val streakCount = 72
    for (i in 0 until streakCount) {
        val seed = (i * 59 + 13) % 100
        val angle = (i / streakCount.toFloat()) * MV_TWO_PI + sin(p + i * 0.37f) * 0.015f
        val speedCycles = 2 + (seed % 3) // 2, 3, or 4 full warps per loop
        val phaseOff = ((i * 43) % 100) / 100f
        val t = (norm * speedCycles + phaseOff) % 1f
        val depth = t * t // accelerate rapidly as stars approach camera
        val tailDepth = ((t - 0.14f - (seed % 4) * 0.025f).coerceAtLeast(0f)).let { it * it }
        val rHead = maxR * (0.04f + depth * 1.05f)
        val rTail = maxR * (0.04f + tailDepth * 1.05f)

        val cosA = cos(angle)
        val sinA = sin(angle)
        val start = Offset(cx + cosA * rTail, cy + sinA * rTail)
        val end = Offset(cx + cosA * rHead, cy + sinA * rHead)

        val fadeIn = (t / 0.15f).coerceIn(0f, 1f)
        val alpha = (fadeIn * (0.35f + 0.62f * t) * baseMul).coerceIn(0f, 0.95f)
        val col = palette[i % 4]
        val width = (0.9f + t * 2.8f).dp.toPx()

        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, col.copy(alpha = (alpha * 0.72f).coerceIn(0f, 1f)), spark.copy(alpha = alpha)),
                start = start,
                end = end,
            ),
            start = start,
            end = end,
            strokeWidth = width,
            cap = StrokeCap.Round,
            blendMode = mode,
        )
    }

    // Subtle concentric warp shockwaves
    repeat(3) { idx ->
        val t = (norm * 2f + idx / 3f) % 1f
        val r = maxR * (0.08f + t * t * 0.92f)
        val a = ((1f - t) * sin(t * MV_PI) * 0.34f * baseMul).coerceIn(0f, 0.45f)
        drawCircle(
            color = lerp(primary, secondary, t).copy(alpha = a),
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = (1.8f + t * 2.2f).dp.toPx()),
            blendMode = mode,
        )
    }
}

internal fun DrawScope.drawCyberTunnel(
    p: Float,
    primary: Color,
    secondary: Color,
    glow: Color,
    spark: Color,
    isDarkTheme: Boolean,
) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val cy = h * 0.48f
    val maxDim = maxOf(w, h)
    val mode = mvGlowBlend(isDarkTheme)
    val norm = mvPhaseNorm(p)
    val baseMul = if (isDarkTheme) 1f else 0.56f
    val cyan = if (isDarkTheme) lerp(primary, Color(0xFF00F5D4), 0.45f) else primary
    val pink = if (isDarkTheme) lerp(secondary, Color(0xFFFF2E93), 0.45f) else secondary
    val sides = 8

    // Subtle swaying vanishing point (exact integer Lissajous!)
    val vx = cx + w * 0.045f * sin(p)
    val vy = cy + h * 0.035f * cos(p * 2f)

    // Atmospheric neon core fog
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                pink.copy(alpha = (0.30f * baseMul).coerceIn(0f, 1f)),
                cyan.copy(alpha = (0.18f * baseMul).coerceIn(0f, 1f)),
                Color.Transparent,
            ),
            center = Offset(vx, vy),
            radius = maxDim * 0.46f,
        ),
        radius = maxDim * 0.46f,
        center = Offset(vx, vy),
        blendMode = mode,
    )

    // 8 laser rails extending from vanishing point outward
    for (v in 0 until sides) {
        val theta = p + v * (MV_TWO_PI / sides)
        val endX = vx + cos(theta) * maxDim * 0.90f
        val endY = vy + sin(theta) * maxDim * 0.90f
        val railCol = if (v % 2 == 0) cyan else pink
        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, railCol.copy(alpha = (0.34f * baseMul).coerceIn(0f, 1f)), spark.copy(alpha = (0.48f * baseMul).coerceIn(0f, 1f))),
                start = Offset(vx, vy),
                end = Offset(endX, endY),
            ),
            start = Offset(vx, vy),
            end = Offset(endX, endY),
            strokeWidth = 1.6.dp.toPx(),
            blendMode = mode,
        )
    }

    // 14 rushing octagonal neon tunnel rings (exact integer 3 cycles per loop!)
    val ringCount = 14
    for (i in 0 until ringCount) {
        val t = (norm * 3f + i / ringCount.toFloat()) % 1f
        val depth = t.pow(2.2f)
        val radius = maxDim * (0.03f + depth * 0.96f)
        val ringCenter = Offset(
            vx + (cx - vx) * depth,
            vy + (cy - vy) * depth,
        )
        val rotAngle = p + (1f - t) * 0.3f * sin(p)
        val path = Path()
        for (v in 0 until sides) {
            val theta = rotAngle + v * (MV_TWO_PI / sides)
            val px = ringCenter.x + cos(theta) * radius
            val py = ringCenter.y + sin(theta) * radius
            if (v == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        val ringCol = lerp(cyan, pink, ((sin(p * 2f + i * 0.6f) + 1f) * 0.5f))
        val alpha = (sin(t * MV_PI).coerceIn(0f, 1f) * (0.28f + 0.52f * t) * baseMul).coerceIn(0f, 0.85f)
        drawPath(
            path = path,
            color = ringCol.copy(alpha = (alpha * 0.36f).coerceIn(0f, 1f)),
            style = Stroke(width = (3.0f + depth * 7.5f).dp.toPx()),
            blendMode = mode,
        )
        drawPath(
            path = path,
            color = lerp(ringCol, spark, 0.35f).copy(alpha = alpha),
            style = Stroke(width = (1.1f + depth * 2.2f).dp.toPx()),
            blendMode = mode,
        )
    }

    drawFloatingDust(p, cyan, pink, glow, count = 20, driftUp = false, isDarkTheme = isDarkTheme)
}

internal fun DrawScope.drawMeteorShower(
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

    // Deep atmospheric horizon aurora gradient
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                primary.copy(alpha = (0.14f * baseMul).coerceIn(0f, 1f)),
                secondary.copy(alpha = (0.10f * baseMul).coerceIn(0f, 1f)),
                glow.copy(alpha = (0.22f * baseMul).coerceIn(0f, 1f)),
            ),
        ),
        blendMode = mode,
    )

    // Twinkling background starfield
    MvStars.forEachIndexed { idx, star ->
        val twinkle = 0.30f + 0.70f * ((sin(p * star.twinkleHarmonic + star.phase) + 1f) * 0.5f)
        val a = (star.alpha * twinkle * 0.85f * baseMul).coerceIn(0f, 0.92f)
        val pos = Offset(star.x * w, star.y * h)
        if (idx % 12 == 0) {
            drawSparkStar(pos, star.radiusDp.dp.toPx() * 1.4f, spark, a, mode)
        } else {
            drawCircle(
                color = spark.copy(alpha = a),
                radius = star.radiusDp.dp.toPx(),
                center = pos,
                blendMode = mode,
            )
        }
    }

    // 14 staggered blazing meteors streaking diagonally (exact integer cycles!)
    val meteorPalette = arrayOf(glow, lerp(primary, Color(0xFF7BF1FF), 0.4f), lerp(secondary, Color(0xFFFFA6C9), 0.4f), spark)
    for (i in 0 until 14) {
        val seed = (i * 71 + 19) % 100
        val cycles = 2 + (seed % 3) // 2, 3, or 4 showers per loop
        val off = ((i * 29 + 11) % 100) / 100f
        val cycle = (norm * cycles + off) % 1f
        val activeWindow = 0.34f
        if (cycle < activeWindow) {
            val t = cycle / activeWindow
            val alpha = (sin(t * MV_PI).coerceIn(0f, 1f) * 0.92f * baseMul).coerceIn(0f, 0.96f)
            val startAnchorX = w * (((i * 31 + 7) % 110 - 10) / 100f)
            val startAnchorY = h * (((i * 23 + 3) % 45 - 12) / 100f)
            val travelX = w * (0.42f + (seed % 4) * 0.08f)
            val travelY = h * (0.48f + (seed % 3) * 0.09f)
            val headX = startAnchorX + travelX * t
            val headY = startAnchorY + travelY * t
            val tailLen = 0.28f + (seed % 5) * 0.045f
            val tailX = headX - travelX * tailLen
            val tailY = headY - travelY * tailLen
            val mc = meteorPalette[i % 4]

            // Wide soft glow trail
            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, mc.copy(alpha = (alpha * 0.35f).coerceIn(0f, 1f)), mc.copy(alpha = (alpha * 0.65f).coerceIn(0f, 1f))),
                    start = Offset(tailX, tailY),
                    end = Offset(headX, headY),
                ),
                start = Offset(tailX, tailY),
                end = Offset(headX, headY),
                strokeWidth = 6.5.dp.toPx(),
                cap = StrokeCap.Round,
                blendMode = mode,
            )
            // Razor-bright inner streak
            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, mc.copy(alpha = alpha), spark.copy(alpha = alpha)),
                    start = Offset(tailX, tailY),
                    end = Offset(headX, headY),
                ),
                start = Offset(tailX, tailY),
                end = Offset(headX, headY),
                strokeWidth = 2.0.dp.toPx(),
                cap = StrokeCap.Round,
                blendMode = mode,
            )
            // Blazing diffraction head star
            drawSparkStar(Offset(headX, headY), 3.6.dp.toPx(), spark, alpha, mode)
        }
    }
}

private data class PetalSpec(
    val baseX: Float,
    val speedCycles: Int,
    val swayHarmonic: Int,
    val rotCycles: Int,
    val phaseOffset: Float,
    val sizeDp: Float,
    val swayAmp: Float,
    val tintMix: Float,
)

private val MvSakuraPetals = List(42) { i ->
    val seed = (i * 67 + 23) % 100
    PetalSpec(
        baseX = ((i * 37 + 9) % 106 - 3) / 100f,
        speedCycles = 1 + (seed % 3), // 1, 2, or 3 full drifts per loop
        swayHarmonic = 1 + (seed % 3),
        rotCycles = (if (i % 2 == 0) 1 else -1) * (1 + (seed % 2)),
        phaseOffset = ((i * 43) % 100) / 100f,
        sizeDp = 6.5f + (seed % 6) * 2.2f,
        swayAmp = 0.04f + (seed % 5) * 0.014f,
        tintMix = (seed % 10) / 10f,
    )
}

internal fun DrawScope.drawSakuraPetals(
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
    val baseMul = if (isDarkTheme) 1f else 0.72f

    // Romantic twilight blush + soft golden backlight shaft
    val blossomPink = lerp(Color(0xFFFFB7D5), primary, 0.25f)
    val blossomDeep = lerp(Color(0xFFFF6BA8), secondary, 0.30f)
    val blossomWhite = if (isDarkTheme) Color(0xFFFFEFF6) else Color(0xFFFFD6E8)

    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                blossomDeep.copy(alpha = (0.18f * baseMul).coerceIn(0f, 1f)),
                blossomPink.copy(alpha = (0.10f * baseMul).coerceIn(0f, 1f)),
                glow.copy(alpha = (0.14f * baseMul).coerceIn(0f, 1f)),
            ),
        ),
        blendMode = mode,
    )
    drawBeam(
        origin = Offset(w * 0.85f, -h * 0.06f),
        tipCenter = Offset(w * (0.38f + 0.10f * sin(p)), h * 1.05f),
        halfSpread = w * 0.28f,
        color = blossomPink.copy(alpha = (0.18f * baseMul).coerceIn(0f, 1f)),
        blendMode = mode,
    )
    drawBokehOrbs(p, blossomPink, blossomDeep, blossomWhite, alphaMul = 0.85f, isDarkTheme = isDarkTheme)

    // Tumbling drifting sakura blossom petals (exact integer cycles & rotations!)
    MvSakuraPetals.forEach { petal ->
        val progress = (norm * petal.speedCycles + petal.phaseOffset) % 1f
        val px = w * ((petal.baseX - 0.08f) + progress * 0.22f + sin(p * petal.swayHarmonic + petal.phaseOffset * MV_TWO_PI) * petal.swayAmp)
        val py = h * (progress * 1.24f - 0.12f)
        val fadeEdge = sin(progress * MV_PI).coerceIn(0f, 1f)
        val sz = petal.sizeDp.dp.toPx()
        val angleDeg = (norm * 360f * petal.rotCycles + petal.phaseOffset * 360f) % 360f
        val flutterScale = 0.42f + 0.58f * ((cos(p * petal.swayHarmonic * 2 + petal.phaseOffset * MV_TWO_PI) + 1f) * 0.5f)
        val petalColor = lerp(blossomWhite, blossomDeep, petal.tintMix)
        val alpha = ((0.38f + 0.46f * fadeEdge) * baseMul).coerceIn(0f, 0.90f)

        rotate(degrees = angleDeg, pivot = Offset(px, py)) {
            val wPetal = sz * flutterScale
            val path = Path().apply {
                moveTo(px, py + sz * 0.55f)
                cubicTo(px - wPetal * 1.05f, py + sz * 0.12f, px - wPetal * 0.82f, py - sz * 0.65f, px - wPetal * 0.14f, py - sz * 0.48f)
                lineTo(px, py - sz * 0.28f)
                lineTo(px + wPetal * 0.14f, py - sz * 0.48f)
                cubicTo(px + wPetal * 0.82f, py - sz * 0.65f, px + wPetal * 1.05f, py + sz * 0.12f, px, py + sz * 0.55f)
                close()
            }
            drawPath(
                path = path,
                brush = Brush.verticalGradient(
                    colors = listOf(blossomWhite.copy(alpha = alpha), petalColor.copy(alpha = (alpha * 0.78f).coerceIn(0f, 1f))),
                    startY = py - sz * 0.65f,
                    endY = py + sz * 0.55f,
                ),
            )
            drawPath(
                path = path,
                color = spark.copy(alpha = (alpha * 0.35f).coerceIn(0f, 1f)),
                style = Stroke(width = 0.7.dp.toPx()),
            )
        }
    }

    drawFloatingDust(p, blossomPink, blossomWhite, glow, count = 24, driftUp = false, isDarkTheme = isDarkTheme)
}

internal fun DrawScope.drawAudioMandala(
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
    val mode = mvGlowBlend(isDarkTheme)
    val baseMul = if (isDarkTheme) 1f else 0.62f

    // Warm radiant sacred center bloom
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                glow.copy(alpha = ((0.36f + 0.10f * sin(p * 2f)) * baseMul).coerceIn(0f, 1f)),
                primary.copy(alpha = (0.20f * baseMul).coerceIn(0f, 1f)),
                secondary.copy(alpha = (0.10f * baseMul).coerceIn(0f, 1f)),
                Color.Transparent,
            ),
            center = center,
            radius = minDim * 0.62f,
        ),
        radius = minDim * 0.62f,
        center = center,
        blendMode = mode,
    )

    // Outer rotating 16-petal luminous lotus mandala
    val lotusCount = 16
    val lotusBase = minDim * 0.25f
    for (i in 0 until lotusCount) {
        val a = p + i * (MV_TWO_PI / lotusCount)
        val wave = (sin(p * 3f + i * (MV_TWO_PI / 4f)) + 1f) * 0.5f
        val tipR = lotusBase + minDim * (0.18f + 0.08f * wave)
        val sideSpan = (MV_TWO_PI / lotusCount) * 0.44f
        val base = Offset(center.x + cos(a) * (lotusBase * 0.72f), center.y + sin(a) * (lotusBase * 0.72f))
        val tip = Offset(center.x + cos(a) * tipR, center.y + sin(a) * tipR)
        val ctrl1 = Offset(center.x + cos(a - sideSpan) * (lotusBase + minDim * 0.09f), center.y + sin(a - sideSpan) * (lotusBase + minDim * 0.09f))
        val ctrl2 = Offset(center.x + cos(a + sideSpan) * (lotusBase + minDim * 0.09f), center.y + sin(a + sideSpan) * (lotusBase + minDim * 0.09f))
        val petal = Path().apply {
            moveTo(base.x, base.y)
            quadraticTo(ctrl1.x, ctrl1.y, tip.x, tip.y)
            quadraticTo(ctrl2.x, ctrl2.y, base.x, base.y)
            close()
        }
        val pc = if (i % 2 == 0) primary else secondary
        drawPath(
            path = petal,
            color = pc.copy(alpha = ((0.14f + 0.12f * wave) * baseMul).coerceIn(0f, 0.5f)),
            blendMode = mode,
        )
        drawPath(
            path = petal,
            color = lerp(pc, spark, 0.4f).copy(alpha = ((0.30f + 0.25f * wave) * baseMul).coerceIn(0f, 0.75f)),
            style = Stroke(width = 1.3.dp.toPx()),
            blendMode = mode,
        )
    }

    // 48-bar radial animated spectrum ring (exact integer rotation & beat!)
    val barCount = 48
    val innerR = minDim * 0.20f
    for (i in 0 until barCount) {
        val u = i / barCount.toFloat()
        val angle = -p + u * MV_TWO_PI
        val energy = (
            sin(u * MV_TWO_PI * 4f + p * 3f) * 0.45f +
                cos(u * MV_TWO_PI * 8f - p * 2f) * 0.35f +
                sin(p * 4f + u * MV_TWO_PI * 2f) * 0.20f +
                1f
            ) * 0.5f
        val barLen = minDim * (0.045f + energy * 0.18f)
        val p1 = Offset(center.x + cos(angle) * innerR, center.y + sin(angle) * innerR)
        val p2 = Offset(center.x + cos(angle) * (innerR + barLen), center.y + sin(angle) * (innerR + barLen))
        val c = lerp(primary, secondary, ((sin(u * MV_TWO_PI) + 1f) * 0.5f))
        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(c.copy(alpha = (0.35f * baseMul).coerceIn(0f, 1f)), spark.copy(alpha = ((0.55f + 0.35f * energy) * baseMul).coerceIn(0f, 1f))),
                start = p1,
                end = p2,
            ),
            start = p1,
            end = p2,
            strokeWidth = (2.6f + energy * 1.4f).dp.toPx(),
            cap = StrokeCap.Round,
            blendMode = mode,
        )
    }

    // Counter-rotating sacred inner hexagram ring
    repeat(2) { tri ->
        val path = Path()
        val triR = innerR * 0.88f
        for (v in 0 until 3) {
            val theta = p * 2f + tri * (MV_PI / 3f) + v * (MV_TWO_PI / 3f)
            val px = center.x + cos(theta) * triR
            val py = center.y + sin(theta) * triR
            if (v == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        drawPath(
            path = path,
            color = glow.copy(alpha = (0.34f * baseMul).coerceIn(0f, 1f)),
            style = Stroke(width = 1.6.dp.toPx()),
            blendMode = mode,
        )
    }
    drawCircle(
        color = spark.copy(alpha = (0.32f * baseMul).coerceIn(0f, 1f)),
        radius = innerR * 0.92f,
        center = center,
        style = Stroke(width = 1.2.dp.toPx()),
        blendMode = mode,
    )
    drawFloatingDust(p, primary, secondary, glow, count = 24, driftUp = false, isDarkTheme = isDarkTheme)
}

internal fun DrawScope.drawPlasmaStorm(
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
    val baseMul = if (isDarkTheme) 1f else 0.60f
    val electricCyan = if (isDarkTheme) lerp(primary, Color(0xFF00E5FF), 0.50f) else primary
    val electricViolet = if (isDarkTheme) lerp(secondary, Color(0xFFBB00FF), 0.45f) else secondary
    val electricPink = if (isDarkTheme) lerp(glow, Color(0xFFFF2E88), 0.35f) else glow

    // Pulsing charged energy aura clouds
    val c1 = Offset(w * (0.28f + 0.16f * sin(p)), h * (0.30f + 0.14f * cos(p * 2f)))
    val c2 = Offset(w * (0.72f - 0.16f * cos(p)), h * (0.70f - 0.14f * sin(p * 2f)))
    val rMax = maxOf(w, h) * 0.52f
    drawCircle(
        brush = Brush.radialGradient(listOf(electricViolet.copy(alpha = (0.34f * baseMul).coerceIn(0f, 1f)), Color.Transparent), c1, rMax),
        radius = rMax,
        center = c1,
        blendMode = mode,
    )
    drawCircle(
        brush = Brush.radialGradient(listOf(electricCyan.copy(alpha = (0.32f * baseMul).coerceIn(0f, 1f)), Color.Transparent), c2, rMax),
        radius = rMax,
        center = c2,
        blendMode = mode,
    )

    // 5 high-energy plasma ribbons weaving across the stage (exact integer harmonics!)
    val colors = arrayOf(electricCyan, electricViolet, electricPink, electricCyan, electricViolet)
    repeat(5) { arc ->
        val path = Path()
        val steps = 40
        val yBase = h * (0.20f + arc * 0.15f)
        val arcAmp = h * (0.08f + (arc % 2) * 0.04f)
        val energy = 0.55f + 0.45f * sin(p * (2 + arc % 3) + arc * 1.4f)
        for (i in 0..steps) {
            val u = i / steps.toFloat()
            val x = u * w
            val envelope = sin(u * MV_PI)
            val jag = sin(u * MV_TWO_PI * (4 + arc) + p * 4f + arc) * 0.45f +
                cos(u * MV_TWO_PI * (7 + arc) - p * 3f) * 0.28f +
                sin(u * MV_TWO_PI * 2f + p * 2f) * 0.27f
            val y = yBase + jag * arcAmp * (0.35f + 0.65f * envelope)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val col = colors[arc]
        // Outer wide plasma glow
        drawPath(
            path = path,
            color = col.copy(alpha = (0.26f * energy * baseMul).coerceIn(0f, 0.70f)),
            style = Stroke(width = 11.dp.toPx(), cap = StrokeCap.Round),
            blendMode = mode,
        )
        // Mid saturated arc
        drawPath(
            path = path,
            color = col.copy(alpha = (0.58f * energy * baseMul).coerceIn(0f, 0.88f)),
            style = Stroke(width = 3.8.dp.toPx(), cap = StrokeCap.Round),
            blendMode = mode,
        )
        // Hot white electric core
        drawPath(
            path = path,
            color = spark.copy(alpha = (0.72f * energy * baseMul).coerceIn(0f, 0.94f)),
            style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round),
            blendMode = mode,
        )
    }

    // 4 crackling radial electric discharge nodes
    val nodeCoords = listOf(
        Offset(w * (0.22f + 0.08f * sin(p * 2f)), h * (0.36f + 0.06f * cos(p))),
        Offset(w * (0.78f - 0.08f * cos(p * 2f)), h * (0.64f - 0.06f * sin(p))),
        Offset(w * (0.50f + 0.12f * sin(p)), h * (0.26f + 0.05f * cos(p * 2f))),
        Offset(w * (0.50f - 0.12f * cos(p)), h * (0.76f - 0.05f * sin(p * 2f))),
    )
    nodeCoords.forEachIndexed { idx, pos ->
        val flash = (0.45f + 0.55f * sin(p * (3 + idx) + idx * 1.7f)).coerceIn(0f, 1f)
        drawSparkStar(pos, (3.2f + 2.2f * flash).dp.toPx(), lerp(colors[idx], spark, 0.5f), flash * 0.85f * baseMul, mode)
    }
    drawFloatingDust(p, electricCyan, electricPink, spark, count = 28, driftUp = true, isDarkTheme = isDarkTheme)
}
