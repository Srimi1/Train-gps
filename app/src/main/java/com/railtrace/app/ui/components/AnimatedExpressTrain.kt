package com.railtrace.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlin.math.PI
import kotlin.math.sin

/**
 * Native 60fps Animated Express Train Banner in the MySkap Deep Royal Navy (`#0D347F`),
 * Electric Cobalt (`#145CFF`), Ivory (`#FFFDF7`), and Warm Amber (`#FFCC54`) gamut.
 *
 * Dynamically adapts parallax velocity to live GPS [speedKmh] (cruising smoothly when idle,
 * slowing to a gentle stop when [stopped] is true), and respects Android reduced-motion settings.
 */
@Composable
fun AnimatedExpressTrainBanner(
    modifier: Modifier = Modifier,
    height: Dp = 86.dp,
    speedKmh: Float? = null,
    stopped: Boolean = false,
) {
    val reducedMotion = rememberReducedMotion()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val isResumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)

    // Normalize velocity factor: 1.0x when cruising/demo, scales up to 2.2x at 130 km/h
    val speedFactor = when {
        stopped -> 0f
        speedKmh != null && speedKmh < 2f -> 0f
        speedKmh != null -> (speedKmh / 65f).coerceIn(0.18f, 2.2f)
        else -> 1.0f
    }

    var phase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(speedFactor, isResumed, reducedMotion) {
        if (speedFactor <= 0f || !isResumed || reducedMotion) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dtSec = ((now - lastNanos) / 1_000_000_000.0).toFloat().coerceAtMost(0.05f)
                    phase = (phase + dtSec * 1.45f * speedFactor) % 1000f
                }
                lastNanos = now
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF0B48D1), Color(0xFF0D347F)),
                ),
            ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val trackY = h * 0.80f
            val bobY = if (speedFactor > 0f && !reducedMotion) sin(phase * 2.0 * PI * 2.5).toFloat() * 1.1.dp.toPx() else 0f

            // 1. MySkap radial sky-blue glow behind the train
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF52B8FC).copy(alpha = 0.42f), Color.Transparent),
                    center = Offset(w * 0.16f, h * 0.12f),
                    radius = w * 0.52f,
                ),
                radius = w * 0.52f,
                center = Offset(w * 0.16f, h * 0.12f),
            )

            // 2. Parallax distant hills (slowest layer)
            val hillShift = (phase * 24.dp.toPx()) % (w * 0.6f)
            val hillPath = Path().apply {
                moveTo(-hillShift, trackY)
                var x = -hillShift
                while (x < w + w * 0.6f) {
                    cubicTo(
                        x + w * 0.15f, trackY - h * 0.30f,
                        x + w * 0.35f, trackY - h * 0.26f,
                        x + w * 0.60f, trackY,
                    )
                    x += w * 0.60f
                }
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(hillPath, color = Color(0xFF082152).copy(alpha = 0.55f))

            // 3. Overhead electric catenary wire + zipping traction masts
            val wireY = h * 0.19f
            drawLine(
                color = Color(0xFF8ED3FF).copy(alpha = 0.38f),
                start = Offset(0f, wireY),
                end = Offset(w, wireY),
                strokeWidth = 1.dp.toPx(),
            )
            val mastSpacing = 92.dp.toPx()
            val mastOffset = (phase * 105.dp.toPx()) % mastSpacing
            var mx = w - mastOffset
            while (mx > -mastSpacing) {
                drawLine(
                    color = Color(0xFF8ED3FF).copy(alpha = 0.26f),
                    start = Offset(mx, wireY - 4.dp.toPx()),
                    end = Offset(mx, trackY),
                    strokeWidth = 2.dp.toPx(),
                )
                drawLine(
                    color = Color(0xFF8ED3FF).copy(alpha = 0.32f),
                    start = Offset(mx - 10.dp.toPx(), wireY),
                    end = Offset(mx + 6.dp.toPx(), wireY),
                    strokeWidth = 1.5.dp.toPx(),
                )
                mx -= mastSpacing
            }

            // 4. Railway track bed + animated sleepers rushing underneath
            drawRect(
                color = Color(0xFF061538),
                topLeft = Offset(0f, trackY),
                size = Size(w, h - trackY),
            )
            drawLine(
                color = Color(0xFF52B8FC).copy(alpha = 0.72f),
                start = Offset(0f, trackY),
                end = Offset(w, trackY),
                strokeWidth = 2.2.dp.toPx(),
            )
            val sleeperGap = 18.dp.toPx()
            val sleeperOffset = (phase * 150.dp.toPx()) % sleeperGap
            var sx = w - sleeperOffset
            while (sx > -sleeperGap) {
                drawLine(
                    color = Color(0xFF8ED3FF).copy(alpha = 0.35f),
                    start = Offset(sx, trackY + 2.dp.toPx()),
                    end = Offset(sx - 5.dp.toPx(), trackY + 8.dp.toPx()),
                    strokeWidth = 2.4.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                sx -= sleeperGap
            }

            // 5. Aerodynamic Indian Express Train (Coach + Locomotive heading right ->)
            val bodyH = h * 0.42f
            val bodyTop = trackY - bodyH - 5.dp.toPx() + bobY
            val locoRight = w * 0.76f
            val locoW = minOf(122.dp.toPx(), w * 0.38f)
            val locoLeft = locoRight - locoW
            val coachGap = 5.dp.toPx()
            val coachW = locoW * 0.85f
            val coachLeft = locoLeft - coachGap - coachW

            // Warm Amber Headlight Cone glowing forward!
            val beamPath = Path().apply {
                moveTo(locoRight - 2.dp.toPx(), bodyTop + bodyH * 0.62f)
                lineTo(minOf(w, locoRight + 90.dp.toPx()), bodyTop + bodyH * 0.15f)
                lineTo(minOf(w, locoRight + 90.dp.toPx()), trackY)
                close()
            }
            drawPath(
                beamPath,
                brush = Brush.horizontalGradient(
                    colors = listOf(Color(0xFFFFCC54).copy(alpha = 0.46f), Color.Transparent),
                    startX = locoRight,
                    endX = minOf(w, locoRight + 90.dp.toPx()),
                ),
            )

            // Trailing Passenger Coach (Ivory + Electric Cobalt stripe)
            if (coachLeft + coachW > 0f) {
                drawRoundRect(
                    color = Color(0xFFF4F0E7),
                    topLeft = Offset(coachLeft, bodyTop),
                    size = Size(coachW, bodyH),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                )
                // Cobalt racing stripe
                drawRect(
                    color = Color(0xFF145CFF),
                    topLeft = Offset(coachLeft, bodyTop + bodyH * 0.56f),
                    size = Size(coachW, bodyH * 0.22f),
                )
                // Coach windows
                val winW = 11.dp.toPx()
                val winH = bodyH * 0.28f
                var wx = coachLeft + 9.dp.toPx()
                while (wx + winW < coachLeft + coachW - 6.dp.toPx()) {
                    drawRoundRect(
                        color = Color(0xFF0D347F),
                        topLeft = Offset(wx, bodyTop + bodyH * 0.18f),
                        size = Size(winW, winH),
                        cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
                    )
                    wx += winW + 6.dp.toPx()
                }
                // Bogie wheels
                drawCircle(Color(0xFF111316), radius = 4.dp.toPx(), center = Offset(coachLeft + 18.dp.toPx(), trackY - 2.dp.toPx()))
                drawCircle(Color(0xFF111316), radius = 4.dp.toPx(), center = Offset(coachLeft + coachW - 18.dp.toPx(), trackY - 2.dp.toPx()))
            }

            // Coupler bar
            drawRect(
                color = Color(0xFF111316),
                topLeft = Offset(locoLeft - coachGap, bodyTop + bodyH * 0.45f),
                size = Size(coachGap, 6.dp.toPx()),
            )

            // Pantograph reaching to overhead catenary wire!
            val pantoX = locoLeft + locoW * 0.34f
            drawLine(
                color = Color(0xFFFFCC54),
                start = Offset(pantoX - 8.dp.toPx(), bodyTop),
                end = Offset(pantoX + 4.dp.toPx(), (bodyTop + wireY) / 2f),
                strokeWidth = 1.6.dp.toPx(),
            )
            drawLine(
                color = Color(0xFFFFCC54),
                start = Offset(pantoX + 4.dp.toPx(), (bodyTop + wireY) / 2f),
                end = Offset(pantoX - 4.dp.toPx(), wireY + 1.dp.toPx()),
                strokeWidth = 1.6.dp.toPx(),
            )
            drawLine(
                color = Color(0xFFF4F0E7),
                start = Offset(pantoX - 11.dp.toPx(), wireY + 1.dp.toPx()),
                end = Offset(pantoX + 3.dp.toPx(), wireY + 1.dp.toPx()),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )

            // Aerodynamic Nose Locomotive (MySkap Ivory + Electric Cobalt + Gold Headlamp)
            val nosePath = Path().apply {
                moveTo(locoLeft + 6.dp.toPx(), bodyTop)
                lineTo(locoRight - 28.dp.toPx(), bodyTop)
                cubicTo(
                    locoRight - 8.dp.toPx(), bodyTop,
                    locoRight, bodyTop + bodyH * 0.42f,
                    locoRight, bodyTop + bodyH * 0.85f,
                )
                lineTo(locoRight - 4.dp.toPx(), bodyTop + bodyH)
                lineTo(locoLeft + 6.dp.toPx(), bodyTop + bodyH)
                cubicTo(
                    locoLeft, bodyTop + bodyH,
                    locoLeft, bodyTop + bodyH - 6.dp.toPx(),
                    locoLeft, bodyTop + bodyH - 6.dp.toPx(),
                )
                lineTo(locoLeft, bodyTop + 6.dp.toPx())
                cubicTo(
                    locoLeft, bodyTop,
                    locoLeft + 6.dp.toPx(), bodyTop,
                    locoLeft + 6.dp.toPx(), bodyTop,
                )
                close()
            }
            drawPath(nosePath, color = Color(0xFFFFFDF7))
            drawPath(nosePath, color = Color(0xFF111316), style = Stroke(width = 1.3.dp.toPx()))

            // Signature Electric Cobalt accent band along locomotive
            val stripePath = Path().apply {
                moveTo(locoLeft + 1.dp.toPx(), bodyTop + bodyH * 0.56f)
                lineTo(locoRight - 6.dp.toPx(), bodyTop + bodyH * 0.56f)
                lineTo(locoRight - 2.dp.toPx(), bodyTop + bodyH * 0.78f)
                lineTo(locoLeft + 1.dp.toPx(), bodyTop + bodyH * 0.78f)
                close()
            }
            drawPath(stripePath, color = Color(0xFF145CFF))

            // Aerodynamic windshield
            val glassPath = Path().apply {
                moveTo(locoRight - 30.dp.toPx(), bodyTop + bodyH * 0.14f)
                lineTo(locoRight - 14.dp.toPx(), bodyTop + bodyH * 0.16f)
                lineTo(locoRight - 7.dp.toPx(), bodyTop + bodyH * 0.46f)
                lineTo(locoRight - 30.dp.toPx(), bodyTop + bodyH * 0.46f)
                close()
            }
            drawPath(glassPath, color = Color(0xFF0D347F))

            // Side passenger windows on loco
            var lwx = locoLeft + 10.dp.toPx()
            val lwEnd = locoRight - 38.dp.toPx()
            while (lwx + 11.dp.toPx() < lwEnd) {
                drawRoundRect(
                    color = Color(0xFF0D347F),
                    topLeft = Offset(lwx, bodyTop + bodyH * 0.18f),
                    size = Size(11.dp.toPx(), bodyH * 0.28f),
                    cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
                )
                lwx += 17.dp.toPx()
            }

            // Glowing Amber Headlamp
            drawCircle(
                color = Color(0xFFFFCC54),
                radius = 3.5.dp.toPx(),
                center = Offset(locoRight - 5.dp.toPx(), bodyTop + bodyH * 0.68f),
            )

            // Locomotive bogies
            drawCircle(Color(0xFF111316), radius = 4.2.dp.toPx(), center = Offset(locoLeft + 20.dp.toPx(), trackY - 2.dp.toPx()))
            drawCircle(Color(0xFF111316), radius = 4.2.dp.toPx(), center = Offset(locoRight - 24.dp.toPx(), trackY - 2.dp.toPx()))

            // Subtle cobalt wind speed-streaks when moving
            if (speedFactor > 0.2f && !reducedMotion) {
                val streakShift = (phase * 180.dp.toPx()) % (w * 0.5f)
                for (k in 0..2) {
                    val sy = bodyTop + bodyH * (0.2f + k * 0.28f)
                    val sx2 = (w * 0.45f - streakShift + k * 42.dp.toPx() + w) % w
                    if (sx2 < locoLeft - 10.dp.toPx()) {
                        drawLine(
                            color = Color(0xFFBCE4FF).copy(alpha = 0.28f),
                            start = Offset(sx2, sy),
                            end = Offset(sx2 + 22.dp.toPx(), sy),
                            strokeWidth = 1.4.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
        }
    }
}
