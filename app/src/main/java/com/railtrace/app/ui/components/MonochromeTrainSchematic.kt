package com.railtrace.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.railtrace.app.ui.theme.RailTheme
import com.railtrace.app.ui.theme.tabular
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 2D Black & White Architectural Wireframe Train Schematic animated at 60fps.
 *
 * Replaces cartoon illustrations with clean precision drafting linework:
 * - Fine technical grid + scrolling millimeter distance ruler synced smoothly to live [speedKmh]
 * - Pure monochrome wireframe side-profile of locomotive + coaches with rotating wheel spokes
 * - Articulated diamond pantograph sliding under a hairline overhead catenary wire
 * - Minimalist forward radar/distance scan arcs and catenary pole tick markers
 * - Respects `ANIMATOR_DURATION_SCALE == 0` and pauses cleanly when lifecycle is not resumed.
 */
@Composable
fun MonochromeTrainSchematic(
    modifier: Modifier = Modifier,
    height: Dp = 84.dp,
    speedKmh: Float? = null,
    stopped: Boolean = false,
    showSpeedBadge: Boolean = true,
) {
    val colors = RailTheme.colors
    val reducedMotion = rememberReducedMotion()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val isResumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)

    val targetFactor = when {
        stopped -> 0f
        speedKmh != null && speedKmh < 2f -> 0f
        speedKmh != null -> (speedKmh / 65f).coerceIn(0.15f, 2.3f)
        else -> 0.85f
    }
    val speedFactor by animateFloatAsState(
        targetValue = targetFactor,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
        label = "trainSpeedFactor",
    )

    var phase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isResumed, reducedMotion) {
        if (!isResumed || reducedMotion) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = ((now - lastNanos) / 1_000_000_000.0).toFloat().coerceAtMost(0.05f)
                    if (speedFactor > 0.01f) {
                        phase = (phase + dt * 1.35f * speedFactor) % 10_000f
                    }
                }
                lastNanos = now
            }
        }
    }

    val shape = RoundedCornerShape(12.dp)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
        shape = shape,
        color = colors.mapBg,
        border = BorderStroke(1.dp, colors.outline),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(shape)
                .background(colors.mapBg),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val railY = h * 0.78f
                val wireY = h * 0.16f
                val ink = colors.onBg
                val dim = colors.muted
                val grid = colors.mapGrid

                // 1. Subtle technical CAD dot/line grid
                val gridStep = 18.dp.toPx()
                var gx = gridStep
                while (gx < w) {
                    drawLine(grid, Offset(gx, 0f), Offset(gx, railY), strokeWidth = 0.75f)
                    gx += gridStep
                }
                var gy = gridStep
                while (gy < railY) {
                    drawLine(grid, Offset(0f, gy), Offset(w, gy), strokeWidth = 0.75f)
                    gy += gridStep
                }

                // 2. Overhead catenary hairline + scrolling traction mast silhouettes
                drawLine(
                    color = dim.copy(alpha = 0.45f),
                    start = Offset(0f, wireY),
                    end = Offset(w, wireY),
                    strokeWidth = 0.9.dp.toPx(),
                )
                drawLine(
                    color = dim.copy(alpha = 0.22f),
                    start = Offset(0f, wireY + 5.dp.toPx()),
                    end = Offset(w, wireY + 5.dp.toPx()),
                    strokeWidth = 0.7.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 10f), 0f),
                )

                val mastGap = 104.dp.toPx()
                val mastShift = (phase * 92.dp.toPx()) % mastGap
                var mx = w - mastShift
                while (mx > -mastGap) {
                    drawLine(
                        color = dim.copy(alpha = 0.25f),
                        start = Offset(mx, wireY - 4.dp.toPx()),
                        end = Offset(mx, railY),
                        strokeWidth = 1.dp.toPx(),
                    )
                    drawLine(
                        color = dim.copy(alpha = 0.32f),
                        start = Offset(mx - 7.dp.toPx(), wireY),
                        end = Offset(mx + 5.dp.toPx(), wireY),
                        strokeWidth = 1.dp.toPx(),
                    )
                    mx -= mastGap
                }

                // 3. Precision horizontal rail line + scrolling millimeter ruler ticks
                drawLine(
                    color = ink.copy(alpha = 0.85f),
                    start = Offset(0f, railY),
                    end = Offset(w, railY),
                    strokeWidth = 1.4.dp.toPx(),
                )
                drawLine(
                    color = dim.copy(alpha = 0.35f),
                    start = Offset(0f, railY + 3.dp.toPx()),
                    end = Offset(w, railY + 3.dp.toPx()),
                    strokeWidth = 0.8.dp.toPx(),
                )

                val tickGap = 14.dp.toPx()
                val tickShift = (phase * 145.dp.toPx()) % (tickGap * 5f)
                var tx = w - tickShift
                var tickIdx = 0
                while (tx > -tickGap * 5f) {
                    val major = tickIdx % 5 == 0
                    val th = if (major) 7.dp.toPx() else 3.5.dp.toPx()
                    drawLine(
                        color = dim.copy(alpha = if (major) 0.72f else 0.35f),
                        start = Offset(tx, railY + 3.dp.toPx()),
                        end = Offset(tx, railY + 3.dp.toPx() + th),
                        strokeWidth = if (major) 1.3.dp.toPx() else 0.9.dp.toPx(),
                    )
                    tx -= tickGap
                    tickIdx++
                }

                // 4. Monochrome Wireframe Train Geometry
                val microVib = if (speedFactor > 0.05f && !reducedMotion) {
                    sin(phase * 2.0 * PI * 3.0).toFloat() * 0.55.dp.toPx()
                } else 0f

                val bodyH = h * 0.42f
                val bodyTop = railY - bodyH - 5.5.dp.toPx() + microVib
                val locoRight = w * 0.78f
                val locoW = minOf(124.dp.toPx(), w * 0.38f)
                val locoLeft = locoRight - locoW
                val gap = 4.dp.toPx()
                val coachW = locoW * 0.82f
                val coach1Left = locoLeft - gap - coachW
                val coach2Left = coach1Left - gap - coachW

                val strokeMain = Stroke(width = 1.45.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val strokeFine = Stroke(width = 0.9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val wheelAngle = phase * 11f

                fun drawSpokedWheel(center: Offset, radius: Float) {
                    drawCircle(color = colors.mapBg, radius = radius, center = center)
                    drawCircle(color = ink, radius = radius, center = center, style = Stroke(width = 1.2.dp.toPx()))
                    val dx = cos(wheelAngle) * (radius - 1f)
                    val dy = sin(wheelAngle) * (radius - 1f)
                    drawLine(dim, Offset(center.x - dx, center.y - dy), Offset(center.x + dx, center.y + dy), strokeWidth = 0.9.dp.toPx())
                    drawLine(dim, Offset(center.x + dy, center.y - dx), Offset(center.x - dy, center.y + dx), strokeWidth = 0.9.dp.toPx())
                    drawCircle(color = ink, radius = 1.2.dp.toPx(), center = center)
                }

                fun drawCoach(left: Float) {
                    if (left + coachW < -8f) return
                    val cr = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    // Subtle monochrome body fill
                    drawRoundRect(
                        color = colors.surface1,
                        topLeft = Offset(left, bodyTop),
                        size = Size(coachW, bodyH),
                        cornerRadius = cr,
                    )
                    // Wireframe perimeter
                    drawRoundRect(
                        color = ink,
                        topLeft = Offset(left, bodyTop),
                        size = Size(coachW, bodyH),
                        cornerRadius = cr,
                        style = strokeMain,
                    )
                    // Technical horizontal beltline
                    drawLine(
                        color = dim.copy(alpha = 0.55f),
                        start = Offset(left + 2.dp.toPx(), bodyTop + bodyH * 0.62f),
                        end = Offset(left + coachW - 2.dp.toPx(), bodyTop + bodyH * 0.62f),
                        strokeWidth = 0.9.dp.toPx(),
                    )
                    // Minimalist drafting windows
                    val winW = 10.dp.toPx()
                    val winH = bodyH * 0.30f
                    var wx = left + 8.dp.toPx()
                    while (wx + winW < left + coachW - 6.dp.toPx()) {
                        drawRoundRect(
                            color = ink.copy(alpha = 0.82f),
                            topLeft = Offset(wx, bodyTop + bodyH * 0.18f),
                            size = Size(winW, winH),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                            style = strokeFine,
                        )
                        wx += winW + 5.5.dp.toPx()
                    }
                    // Bogie wheels
                    val wr = 3.6.dp.toPx()
                    drawSpokedWheel(Offset(left + 16.dp.toPx(), railY - wr), wr)
                    drawSpokedWheel(Offset(left + coachW - 16.dp.toPx(), railY - wr), wr)
                }

                drawCoach(coach2Left)
                drawCoach(coach1Left)

                // Couplers
                if (coach1Left + coachW > 0f) {
                    drawLine(
                        ink,
                        Offset(locoLeft - gap, bodyTop + bodyH * 0.72f),
                        Offset(locoLeft, bodyTop + bodyH * 0.72f),
                        strokeWidth = 1.6.dp.toPx(),
                    )
                }

                // Articulated diamond pantograph contacting overhead wire
                val pantoX = locoLeft + locoW * 0.34f
                val midY = (bodyTop + wireY) / 2f
                drawLine(dim, Offset(pantoX - 6.dp.toPx(), bodyTop), Offset(pantoX + 5.dp.toPx(), midY), strokeWidth = 1.1.dp.toPx())
                drawLine(dim, Offset(pantoX + 5.dp.toPx(), midY), Offset(pantoX - 3.dp.toPx(), wireY), strokeWidth = 1.1.dp.toPx())
                drawLine(ink, Offset(pantoX - 10.dp.toPx(), wireY), Offset(pantoX + 4.dp.toPx(), wireY), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
                if (speedFactor > 0.1f && !reducedMotion) {
                    val sparkAlpha = (0.35f + 0.55f * ((sin(phase * 14.0).toFloat() + 1f) / 2f))
                    drawCircle(color = ink.copy(alpha = sparkAlpha), radius = 2.dp.toPx(), center = Offset(pantoX - 3.dp.toPx(), wireY))
                }

                // Aerodynamic Monochrome Wireframe Lead Locomotive
                val nosePath = Path().apply {
                    moveTo(locoLeft + 4.dp.toPx(), bodyTop)
                    lineTo(locoRight - 26.dp.toPx(), bodyTop)
                    cubicTo(
                        locoRight - 9.dp.toPx(), bodyTop,
                        locoRight, bodyTop + bodyH * 0.44f,
                        locoRight, bodyTop + bodyH * 0.88f,
                    )
                    lineTo(locoRight - 3.dp.toPx(), bodyTop + bodyH)
                    lineTo(locoLeft + 4.dp.toPx(), bodyTop + bodyH)
                    lineTo(locoLeft, bodyTop + bodyH - 4.dp.toPx())
                    lineTo(locoLeft, bodyTop + 4.dp.toPx())
                    close()
                }
                drawPath(nosePath, color = colors.surface1)
                drawPath(nosePath, color = ink, style = strokeMain)

                // Crisp beltline & technical stripe
                drawLine(
                    color = ink,
                    start = Offset(locoLeft + 2.dp.toPx(), bodyTop + bodyH * 0.64f),
                    end = Offset(locoRight - 3.dp.toPx(), bodyTop + bodyH * 0.64f),
                    strokeWidth = 1.2.dp.toPx(),
                )

                // Cab windshield polygon (high contrast monochrome silhouette)
                val cabPath = Path().apply {
                    moveTo(locoRight - 28.dp.toPx(), bodyTop + bodyH * 0.14f)
                    lineTo(locoRight - 14.dp.toPx(), bodyTop + bodyH * 0.16f)
                    lineTo(locoRight - 7.dp.toPx(), bodyTop + bodyH * 0.48f)
                    lineTo(locoRight - 28.dp.toPx(), bodyTop + bodyH * 0.48f)
                    close()
                }
                drawPath(cabPath, color = ink)

                // Side cabin windows
                var lwx = locoLeft + 9.dp.toPx()
                val lwMax = locoRight - 36.dp.toPx()
                while (lwx + 10.dp.toPx() < lwMax) {
                    drawRoundRect(
                        color = ink.copy(alpha = 0.82f),
                        topLeft = Offset(lwx, bodyTop + bodyH * 0.18f),
                        size = Size(10.dp.toPx(), bodyH * 0.30f),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                        style = strokeFine,
                    )
                    lwx += 15.5.dp.toPx()
                }

                // Spoked locomotive wheels
                val wr = 3.8.dp.toPx()
                drawSpokedWheel(Offset(locoLeft + 18.dp.toPx(), railY - wr), wr)
                drawSpokedWheel(Offset(locoRight - 22.dp.toPx(), railY - wr), wr)

                // Forward monochrome radar / headlight telemetry waves
                val noseOrigin = Offset(locoRight + 2.dp.toPx(), bodyTop + bodyH * 0.64f)
                drawCircle(color = ink, radius = 2.dp.toPx(), center = noseOrigin)
                if (!stopped && !reducedMotion) {
                    for (k in 0..2) {
                        val wf = ((phase * 0.8f + k * 0.33f) % 1f)
                        val waveX = noseOrigin.x + 10.dp.toPx() + wf * 44.dp.toPx()
                        val halfArc = 5.dp.toPx() + wf * 14.dp.toPx()
                        if (waveX < w - 4f) {
                            drawLine(
                                color = ink.copy(alpha = (1f - wf) * 0.55f),
                                start = Offset(waveX, noseOrigin.y - halfArc),
                                end = Offset(waveX, noseOrigin.y + halfArc),
                                strokeWidth = 1.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }
            }

            if (showSpeedBadge) {
                val badgeText = when {
                    stopped -> "HALTED"
                    speedKmh != null -> "${speedKmh.roundToInt()} KM/H"
                    else -> "VECTOR · TELEMETRY"
                }
                Text(
                    text = badgeText,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = colors.muted,
                )
            }
        }
    }
}
