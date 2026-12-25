package com.railtrace.app.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.railtrace.app.engine.FixSource
import com.railtrace.app.engine.RideSnapshot
import com.railtrace.app.engine.RouteStop
import com.railtrace.app.engine.TrainRoute
import com.railtrace.app.engine.WakeUpAlarm
import com.railtrace.app.ui.Fmt
import com.railtrace.app.ui.theme.RailTheme
import com.railtrace.app.ui.theme.tabular
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

private data class ProjectedStop(
    val stopIdx: Int,
    val stop: RouteStop,
    val nx: Float,
    val ny: Float,
    val xKm: Double,
    val yKm: Double,
)

private data class RouteProjection(
    val points: List<ProjectedStop>,
    val refLat: Double,
    val minXKm: Double,
    val maxXKm: Double,
    val minYKm: Double,
    val maxYKm: Double,
    val spanKm: Double,
) {
    fun projectLatLng(lat: Double, lng: Double): Pair<Float, Float> {
        val cosLat = cos(Math.toRadians(refLat))
        val xKm = lng * 111.32 * cosLat
        val yKm = lat * 110.57
        val nx = ((xKm - minXKm) / spanKm).toFloat()
        val ny = (1.0 - (yKm - minYKm) / spanKm).toFloat()
        return nx to ny
    }
}

private fun buildProjection(route: TrainRoute): RouteProjection? {
    val valid = route.stops.mapIndexedNotNull { idx, st ->
        val la = st.lat
        val lo = st.lng
        if (la != null && lo != null) Triple(idx, st, la to lo) else null
    }
    if (valid.size < 2) return null
    val refLat = valid.sumOf { it.third.first } / valid.size
    val cosLat = cos(Math.toRadians(refLat))
    val raw = valid.map { (idx, st, ll) ->
        val xKm = ll.second * 111.32 * cosLat
        val yKm = ll.first * 110.57
        Triple(idx, st, xKm to yKm)
    }
    val minX = raw.minOf { it.third.first }
    val maxX = raw.maxOf { it.third.first }
    val minY = raw.minOf { it.third.second }
    val maxY = raw.maxOf { it.third.second }
    val spanX = max(1.0, maxX - minX)
    val spanY = max(1.0, maxY - minY)
    val span = max(spanX, spanY)
    val padX = (span - spanX) / 2.0
    val padY = (span - spanY) / 2.0
    val effMinX = minX - padX
    val effMinY = minY - padY

    val pts = raw.map { (idx, st, xy) ->
        ProjectedStop(
            stopIdx = idx,
            stop = st,
            nx = ((xy.first - effMinX) / span).toFloat(),
            ny = (1.0 - (xy.second - effMinY) / span).toFloat(),
            xKm = xy.first,
            yKm = xy.second,
        )
    }
    return RouteProjection(
        points = pts,
        refLat = refLat,
        minXKm = effMinX,
        maxXKm = effMinX + span,
        minYKm = effMinY,
        maxYKm = effMinY + span,
        spanKm = span,
    )
}

/**
 * Flagship 100% Offline 2D Monochrome Architectural Vector Route Map.
 *
 * Renders the train's live route directly from `rail.db` over India's 2D vector coastline,
 * hairline coordinate graticule, dynamic kilometer scale bar, North needle, collision-avoided
 * station capsules, and a precision monochrome radar reticle + GPS accuracy ring.
 */
@Composable
fun OfflineRouteMapCanvas(
    route: TrainRoute,
    snapshot: RideSnapshot?,
    wakeUpAlarm: WakeUpAlarm?,
    onSelectStopAction: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = RailTheme.colors
    val reducedMotion = rememberReducedMotion()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val animatePulse = !reducedMotion && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)

    val projection = remember(route.trainNo, route.stops.size) { buildProjection(route) }
    if (projection == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(colors.mapBg),
            contentAlignment = Alignment.Center,
        ) {
            EmptyHint("This route has too few geocoded stations to draw an offline map.")
        }
        return
    }

    var zoom by remember(route.trainNo) { mutableFloatStateOf(1f) }
    var pan by remember(route.trainNo) { mutableStateOf(Offset.Zero) }
    var inspectedStopIdx by remember(route.trainNo) { mutableStateOf<Int?>(null) }

    val pulseFrac = if (animatePulse) {
        val t = rememberInfiniteTransition(label = "mapBeacon")
        t.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1800, easing = RailEaseOut), RepeatMode.Restart),
            label = "mapBeaconFrac",
        ).value
    } else 0.35f

    val progressKm = snapshot?.progressKm ?: 0.0
    val curIdx = snapshot?.currentStopIdx ?: 0
    val nextIdx = snapshot?.nextStopIdx
    val delayMin = snapshot?.delayMin ?: 0

    val screenStops = remember { HashMap<Int, Offset>() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.mapBg),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(route.trainNo) {
                    detectTransformGestures { centroid, panChange, zoomChange, _ ->
                        val oldZoom = zoom
                        val newZoom = (oldZoom * zoomChange).coerceIn(0.45f, 12f)
                        val zoomFactor = newZoom / oldZoom
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val relCentroid = centroid - center
                        pan = (pan - relCentroid) * zoomFactor + relCentroid + panChange
                        zoom = newZoom
                    }
                }
                .pointerInput(route.trainNo) {
                    detectTapGestures { tap ->
                        var bestIdx: Int? = null
                        var bestDist = 44f
                        for ((idx, pos) in screenStops) {
                            val d = hypot(tap.x - pos.x, tap.y - pos.y)
                            if (d < bestDist) {
                                bestDist = d
                                bestIdx = idx
                            }
                        }
                        inspectedStopIdx = bestIdx
                    }
                },
        ) {
            val pad = 42.dp.toPx()
            val usable = max(1f, min(size.width, size.height) - pad * 2f)
            val baseOriginX = (size.width - usable) / 2f
            val baseOriginY = (size.height - usable) / 2f
            val cx = size.width / 2f
            val cy = size.height / 2f

            fun toScreen(nx: Float, ny: Float): Offset {
                val bx = baseOriginX + nx * usable
                val by = baseOriginY + ny * usable
                return Offset(
                    x = cx + (bx - cx) * zoom + pan.x,
                    y = cy + (by - cy) * zoom + pan.y,
                )
            }

            fun latLngToScreen(lat: Double, lng: Double): Offset {
                val (nx, ny) = projection.projectLatLng(lat, lng)
                return toScreen(nx, ny)
            }

            // 1. Hairline topographic coordinate grid
            val gridStep = 44.dp.toPx()
            var gx = (pan.x % gridStep + gridStep) % gridStep
            while (gx < size.width) {
                drawLine(colors.mapGrid, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
                gx += gridStep
            }
            var gy = (pan.y % gridStep + gridStep) % gridStep
            while (gy < size.height) {
                drawLine(colors.mapGrid, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                gy += gridStep
            }

            // 2. India 2D vector landmass & coastline backdrop (gives instant geographic orientation!)
            val indiaPath = Path()
            IndiaVectorGeo.indiaOutline.forEachIndexed { idx, pt ->
                val o = latLngToScreen(pt.lat, pt.lng)
                if (idx == 0) indiaPath.moveTo(o.x, o.y) else indiaPath.lineTo(o.x, o.y)
            }
            indiaPath.close()
            drawPath(indiaPath, color = colors.mapLand.copy(alpha = 0.72f))
            drawPath(
                indiaPath,
                color = colors.mapStroke.copy(alpha = 0.65f),
                style = Stroke(width = 1.1.dp.toPx(), join = StrokeJoin.Round),
            )

            for (contour in IndiaVectorGeo.interiorContours) {
                val cp = Path()
                contour.forEachIndexed { idx, pt ->
                    val o = latLngToScreen(pt.lat, pt.lng)
                    if (idx == 0) cp.moveTo(o.x, o.y) else cp.lineTo(o.x, o.y)
                }
                drawPath(
                    cp,
                    color = colors.mapStroke.copy(alpha = 0.25f),
                    style = Stroke(
                        width = 0.8.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f),
                    ),
                )
            }

            val pts = projection.points
            screenStops.clear()
            val mapped = pts.map { p ->
                val o = toScreen(p.nx, p.ny)
                if (p.stop.hasTime) screenStops[p.stopIdx] = o
                p to o
            }

            // Compute live train point along the polyline by progressKm
            var trainScreen: Offset = mapped.first().second
            var splitSegIdx = 0
            var splitT = 0f
            for (i in 0 until mapped.size - 1) {
                val dA = mapped[i].first.stop.distanceKm
                val dB = mapped[i + 1].first.stop.distanceKm
                if (progressKm <= dB || i == mapped.size - 2) {
                    val span = max(0.001, dB - dA)
                    val f = ((progressKm - dA) / span).coerceIn(0.0, 1.0).toFloat()
                    val a = mapped[i].second
                    val b = mapped[i + 1].second
                    trainScreen = Offset(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f)
                    splitSegIdx = i
                    splitT = f
                    break
                }
            }

            // 3. Remaining route polyline (crisp monochrome dashed vector track)
            val remainingPath = Path().apply {
                moveTo(trainScreen.x, trainScreen.y)
                for (i in (splitSegIdx + 1) until mapped.size) {
                    val pt = mapped[i].second
                    lineTo(pt.x, pt.y)
                }
            }
            drawPath(
                path = remainingPath,
                color = colors.muted.copy(alpha = 0.65f),
                style = Stroke(
                    width = 2.6.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
                ),
            )

            // 4. Completed route polyline (stark architectural trace with subtle emerald telemetry core)
            val completedPath = Path().apply {
                moveTo(mapped.first().second.x, mapped.first().second.y)
                for (i in 1..splitSegIdx) {
                    val pt = mapped[i].second
                    lineTo(pt.x, pt.y)
                }
                if (splitT > 0f || splitSegIdx > 0) {
                    lineTo(trainScreen.x, trainScreen.y)
                }
            }
            drawPath(
                path = completedPath,
                color = colors.green.copy(alpha = 0.22f),
                style = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawPath(
                path = completedPath,
                color = colors.green,
                style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )

            // 5. Minimalist architectural station nodes (scheduled stops only; untimed nodes shape the polyline)
            val basePinRadius = 4.dp.toPx()
            for ((p, pos) in mapped) {
                if (!p.stop.hasTime) continue
                val isPassed = p.stopIdx <= (snapshot?.lastStationIdx ?: curIdx)
                val isNext = p.stopIdx == nextIdx
                val isAlarm = wakeUpAlarm?.stopIdx == p.stopIdx
                val isInspected = inspectedStopIdx == p.stopIdx
                val isEndpoint = p.stopIdx == 0 || p.stopIdx == route.stops.lastIndex

                val pinR = when {
                    isInspected || isNext || isAlarm -> 6.dp.toPx()
                    isEndpoint -> 5.2.dp.toPx()
                    else -> basePinRadius
                }
                val pinFill = when {
                    isAlarm -> colors.red
                    isNext -> colors.onBg
                    isPassed -> colors.green
                    else -> colors.mapBg
                }
                val pinStroke = when {
                    isInspected -> colors.onBg
                    isAlarm -> colors.red
                    isNext -> colors.onBg
                    isPassed -> colors.green
                    else -> colors.muted
                }
                drawCircle(color = pinFill, radius = pinR, center = pos)
                drawCircle(color = pinStroke, radius = pinR, center = pos, style = Stroke(width = 1.6.dp.toPx()))
                if (isNext) {
                    drawCircle(color = colors.bg, radius = 2.dp.toPx(), center = pos)
                }
            }

            // 6. GPS accuracy circle around raw GPS coordinates when GPS lock is fresh
            val gpsLat = snapshot?.lastGpsLat
            val gpsLng = snapshot?.lastGpsLng
            val gpsAccM = snapshot?.lastGpsAccuracy
            if (snapshot?.source == FixSource.GPS && gpsLat != null && gpsLng != null && gpsAccM != null) {
                val gpsPos = latLngToScreen(gpsLat, gpsLng)
                val pxPerKm = (usable * zoom) / projection.spanKm.toFloat()
                val ringPx = ((gpsAccM / 1000f) * pxPerKm).coerceIn(14.dp.toPx(), 54.dp.toPx())
                drawCircle(color = colors.onBg.copy(alpha = 0.08f), radius = ringPx, center = gpsPos)
                drawCircle(
                    color = colors.onBg.copy(alpha = 0.38f),
                    radius = ringPx,
                    center = gpsPos,
                    style = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f),
                    ),
                )
            }

            // 7. Precision Monochrome Dual-Ring Radar Reticle for Live Train Position
            val haloR = 11.dp.toPx() + 20.dp.toPx() * pulseFrac
            drawCircle(
                color = colors.onBg.copy(alpha = (1f - pulseFrac) * 0.55f),
                radius = haloR,
                center = trainScreen,
                style = Stroke(width = 1.2.dp.toPx()),
            )
            // Hairline crosshair ticks
            val tickInner = 10.dp.toPx()
            val tickOuter = 14.dp.toPx()
            drawLine(colors.onBg.copy(alpha = 0.65f), Offset(trainScreen.x - tickOuter, trainScreen.y), Offset(trainScreen.x - tickInner, trainScreen.y), strokeWidth = 1.dp.toPx())
            drawLine(colors.onBg.copy(alpha = 0.65f), Offset(trainScreen.x + tickInner, trainScreen.y), Offset(trainScreen.x + tickOuter, trainScreen.y), strokeWidth = 1.dp.toPx())
            drawLine(colors.onBg.copy(alpha = 0.65f), Offset(trainScreen.x, trainScreen.y - tickOuter), Offset(trainScreen.x, trainScreen.y - tickInner), strokeWidth = 1.dp.toPx())
            drawLine(colors.onBg.copy(alpha = 0.65f), Offset(trainScreen.x, trainScreen.y + tickInner), Offset(trainScreen.x, trainScreen.y + tickOuter), strokeWidth = 1.dp.toPx())

            drawCircle(color = colors.onBg, radius = 7.5.dp.toPx(), center = trainScreen)
            drawCircle(color = colors.bg, radius = 3.dp.toPx(), center = trainScreen)

            // 8. Collision-avoided crisp monochrome station capsules (scheduled stops only)
            val prioritized = mapped.filter { it.first.stop.hasTime }.sortedBy { (p, _) ->
                when {
                    p.stopIdx == inspectedStopIdx -> 0
                    p.stopIdx == nextIdx -> 1
                    p.stopIdx == wakeUpAlarm?.stopIdx -> 2
                    p.stopIdx == 0 || p.stopIdx == route.stops.lastIndex -> 3
                    p.stopIdx == curIdx -> 4
                    else -> 5
                }
            }
            val occupied = ArrayList<Rect>()
            occupied.add(Rect(trainScreen.x - 20f, trainScreen.y - 20f, trainScreen.x + 20f, trainScreen.y + 20f))

            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 10.5.dp.toPx()
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.dp.toPx()
            }
            val padH = 6.dp.toPx()
            val padV = 3.dp.toPx()
            val labelOffsetX = 11.dp.toPx()

            for ((p, pos) in prioritized) {
                if (pos.x < -40f || pos.x > size.width + 40f || pos.y < -20f || pos.y > size.height + 20f) continue
                val isKey = p.stopIdx == nextIdx || p.stopIdx == inspectedStopIdx || p.stopIdx == wakeUpAlarm?.stopIdx
                val label = if (isKey) "${p.stop.code} · ${p.stop.name.take(12)}" else p.stop.code
                val tw = textPaint.measureText(label)
                val th = textPaint.textSize
                val boxW = tw + padH * 2
                val boxH = th + padV * 2

                val candidateRight = Rect(pos.x + labelOffsetX, pos.y - boxH / 2f, pos.x + labelOffsetX + boxW, pos.y + boxH / 2f)
                val candidateLeft = Rect(pos.x - labelOffsetX - boxW, pos.y - boxH / 2f, pos.x - labelOffsetX, pos.y + boxH / 2f)
                val chosen = when {
                    occupied.none { it.overlaps(candidateRight) } -> candidateRight
                    occupied.none { it.overlaps(candidateLeft) } -> candidateLeft
                    else -> null
                } ?: continue

                occupied.add(chosen.inflate(4f))

                bgPaint.color = when {
                    p.stopIdx == nextIdx -> colors.onBg.toArgb()
                    p.stopIdx == wakeUpAlarm?.stopIdx -> colors.red.toArgb()
                    else -> colors.surface1.copy(alpha = 0.94f).toArgb()
                }
                borderPaint.color = when {
                    p.stopIdx == nextIdx -> colors.onBg.toArgb()
                    p.stopIdx == wakeUpAlarm?.stopIdx -> colors.red.toArgb()
                    else -> colors.outline.toArgb()
                }
                textPaint.color = when {
                    p.stopIdx == nextIdx -> colors.bg.toArgb()
                    p.stopIdx == wakeUpAlarm?.stopIdx -> Color.White.toArgb()
                    else -> colors.onBg.toArgb()
                }

                val nc = drawContext.canvas.nativeCanvas
                val radius = 5.dp.toPx()
                nc.drawRoundRect(chosen.left, chosen.top, chosen.right, chosen.bottom, radius, radius, bgPaint)
                nc.drawRoundRect(chosen.left, chosen.top, chosen.right, chosen.bottom, radius, radius, borderPaint)
                nc.drawText(label, chosen.left + padH, chosen.bottom - padV - 1.5.dp.toPx(), textPaint)
            }

            // 9. Dynamic Kilometer Scale Bar & Minimalist North Compass (bottom-left)
            val pxPerKm = (usable * zoom) / projection.spanKm.toFloat()
            val niceKm = listOf(5, 10, 25, 50, 100, 250, 500).firstOrNull { it * pxPerKm >= 50.dp.toPx() } ?: 250
            val barPx = (niceKm * pxPerKm).coerceAtMost(size.width * 0.30f)
            val sX = 14.dp.toPx()
            val sY = size.height - 16.dp.toPx()
            val tickH = 4.dp.toPx()
            drawLine(colors.muted, Offset(sX, sY), Offset(sX + barPx, sY), strokeWidth = 1.4.dp.toPx())
            drawLine(colors.muted, Offset(sX, sY - tickH), Offset(sX, sY + tickH), strokeWidth = 1.4.dp.toPx())
            drawLine(colors.muted, Offset(sX + barPx, sY - tickH), Offset(sX + barPx, sY + tickH), strokeWidth = 1.4.dp.toPx())

            val scalePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 9.dp.toPx()
                typeface = Typeface.MONOSPACE
                color = colors.muted.toArgb()
            }
            drawContext.canvas.nativeCanvas.drawText("$niceKm km", sX, sY - 6.dp.toPx(), scalePaint)

            // Minimalist North needle beside scale bar
            val nCx = sX + barPx + 20.dp.toPx()
            val nCy = sY - 2.dp.toPx()
            drawCircle(colors.outline, radius = 9.dp.toPx(), center = Offset(nCx, nCy), style = Stroke(width = 1.dp.toPx()))
            val northTri = Path().apply {
                moveTo(nCx, nCy - 6.dp.toPx())
                lineTo(nCx - 2.5.dp.toPx(), nCy + 1.dp.toPx())
                lineTo(nCx + 2.5.dp.toPx(), nCy + 1.dp.toPx())
                close()
            }
            drawPath(northTri, color = colors.onBg)
            val southTri = Path().apply {
                moveTo(nCx, nCy + 6.dp.toPx())
                lineTo(nCx - 2.5.dp.toPx(), nCy + 1.dp.toPx())
                lineTo(nCx + 2.5.dp.toPx(), nCy + 1.dp.toPx())
                close()
            }
            drawPath(southTri, color = colors.muted.copy(alpha = 0.5f))
        }

        // Top-left 100% Offline Vector badge
        Surface(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp),
            shape = CircleShape,
            color = colors.surface1.copy(alpha = 0.92f),
            border = BorderStroke(1.dp, colors.outline),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                PulsingDot(color = colors.green, size = 6.dp, pulsing = animatePulse)
                Text(
                    "100% OFFLINE 2D VECTOR",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = colors.onBg,
                )
            }
        }

        // Floating Zoom / Reset Controls on Top-Right (48dp touch targets)
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MapControlButton(
                icon = Icons.Rounded.Add,
                contentDescription = "Zoom in",
                onClick = { zoom = (zoom * 1.45f).coerceAtMost(12f) },
            )
            MapControlButton(
                icon = Icons.Rounded.Remove,
                contentDescription = "Zoom out",
                onClick = { zoom = (zoom / 1.45f).coerceAtLeast(0.45f) },
            )
            MapControlButton(
                icon = Icons.Rounded.CenterFocusStrong,
                contentDescription = "Reset bounds",
                onClick = {
                    zoom = 1f
                    pan = Offset.Zero
                },
            )
        }

        // Tapped Station Callout Overlay
        val tappedIdx = inspectedStopIdx
        val tappedStop = tappedIdx?.let { route.stops.getOrNull(it) }
        if (tappedIdx != null && tappedStop != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(12.dp),
                shape = RoundedCornerShape(14.dp),
                color = colors.surface1.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, colors.inkBorder),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${tappedStop.name} (${tappedStop.code})",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.onBg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val arr = tappedStop.schedArr
                            val etaStr = arr?.let {
                                Fmt.scheduleClock(route.originDepClockMin, it + delayMin) +
                                    Fmt.daySuffix(route.originDepClockMin, it + delayMin)
                            } ?: "--:--"
                            Text(
                                "km ${"%.0f".format(tappedStop.distanceKm)} · ETA $etaStr",
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = colors.muted,
                            )
                        }
                        IconButton(onClick = { inspectedStopIdx = null }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = colors.muted)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                inspectedStopIdx = null
                                onSelectStopAction(tappedIdx)
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, colors.outline),
                        ) {
                            Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Alarm / Anchor", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MapControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val colors = RailTheme.colors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surface1.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, colors.outline),
    ) {
        IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
            Icon(icon, contentDescription = contentDescription, tint = colors.onBg)
        }
    }
}
