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
import androidx.compose.material.icons.rounded.MyLocation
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
    /** Normalized [0..1] X and Y coordinates in map bounding-box space (Y increases downward). */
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
 * 100% Offline interactive Compose Canvas route map rendered directly from `rail.db` coordinates.
 * Supports pinch-to-zoom, pan, reset bounds, clickable station pins with smart collision-avoided
 * labels, completed vs remaining polyline, and a pulsing live train beacon + GPS accuracy ring.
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
                .background(colors.surface1),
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
            animationSpec = infiniteRepeatable(tween(1500), RepeatMode.Restart),
            label = "mapBeaconFrac",
        ).value
    } else 0.35f

    val progressKm = snapshot?.progressKm ?: 0.0
    val curIdx = snapshot?.currentStopIdx ?: 0
    val nextIdx = snapshot?.nextStopIdx
    val delayMin = snapshot?.delayMin ?: 0

    // Store latest screen coordinates of stops for tap hit-testing
    val screenStops = remember { HashMap<Int, Offset>() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(20.dp))
            .background(if (colors.isDark) Color(0xFF0D141D) else Color(0xFFEEF3F8)),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(route.trainNo) {
                    detectTransformGestures { centroid, panChange, zoomChange, _ ->
                        val oldZoom = zoom
                        val newZoom = (oldZoom * zoomChange).coerceIn(0.85f, 12f)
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
                        var bestDist = 42f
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

            // 1. Subtle topographic coordinate grid
            val gridStep = 48.dp.toPx()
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

            val pts = projection.points
            screenStops.clear()
            val mapped = pts.map { p ->
                val o = toScreen(p.nx, p.ny)
                screenStops[p.stopIdx] = o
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

            // 2. Remaining polyline (dashed slate/blue)
            val remainingPath = Path().apply {
                moveTo(trainScreen.x, trainScreen.y)
                for (i in (splitSegIdx + 1) until mapped.size) {
                    val pt = mapped[i].second
                    lineTo(pt.x, pt.y)
                }
            }
            drawPath(
                path = remainingPath,
                color = colors.muted.copy(alpha = if (colors.isDark) 0.55f else 0.7f),
                style = Stroke(
                    width = 3.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f),
                ),
            )

            // 3. Completed polyline (solid vibrant green/amber)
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
                color = colors.green.copy(alpha = 0.28f),
                style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawPath(
                path = completedPath,
                color = colors.green,
                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )

            // 4. Station pins
            val basePinRadius = 4.5.dp.toPx()
            for ((p, pos) in mapped) {
                val isPassed = p.stopIdx <= curIdx && (snapshot?.lastFixAt != null || p.stopIdx <= route.stops.indexOfFirst { it.distanceKm >= progressKm }.coerceAtLeast(0))
                val isNext = p.stopIdx == nextIdx
                val isAlarm = wakeUpAlarm?.stopIdx == p.stopIdx
                val isInspected = inspectedStopIdx == p.stopIdx
                val isEndpoint = p.stopIdx == 0 || p.stopIdx == route.stops.lastIndex

                val pinR = when {
                    isInspected || isNext || isAlarm -> 7.dp.toPx()
                    isEndpoint -> 6.dp.toPx()
                    else -> basePinRadius
                }
                val pinFill = when {
                    isAlarm -> colors.red
                    isNext -> colors.amber
                    isPassed -> colors.green
                    else -> colors.surface1
                }
                val pinStroke = when {
                    isInspected -> colors.amber
                    isAlarm -> colors.red
                    isNext -> colors.amber
                    isPassed -> colors.green
                    else -> colors.muted
                }
                drawCircle(color = pinFill, radius = pinR, center = pos)
                drawCircle(color = pinStroke, radius = pinR, center = pos, style = Stroke(width = 2.dp.toPx()))
            }

            // 5. Optional GPS accuracy ring around live GPS coordinates when GPS is fresh
            val gpsLat = snapshot?.lastGpsLat
            val gpsLng = snapshot?.lastGpsLng
            val gpsAccM = snapshot?.lastGpsAccuracy
            if (snapshot?.source == FixSource.GPS && gpsLat != null && gpsLng != null && gpsAccM != null) {
                val (gnx, gny) = projection.projectLatLng(gpsLat, gpsLng)
                val gpsPos = toScreen(gnx, gny)
                val pxPerKm = (usable * zoom) / projection.spanKm.toFloat()
                val ringPx = ((gpsAccM / 1000f) * pxPerKm).coerceIn(14.dp.toPx(), 56.dp.toPx())
                drawCircle(color = colors.blue.copy(alpha = 0.14f), radius = ringPx, center = gpsPos)
                drawCircle(
                    color = colors.blue.copy(alpha = 0.5f),
                    radius = ringPx,
                    center = gpsPos,
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }

            // 6. Pulsing Live Train Beacon
            val haloR = (12.dp.toPx() + 18.dp.toPx() * pulseFrac)
            drawCircle(
                color = colors.amber.copy(alpha = (1f - pulseFrac) * 0.45f),
                radius = haloR,
                center = trainScreen,
            )
            drawCircle(color = colors.amber, radius = 9.dp.toPx(), center = trainScreen)
            drawCircle(color = colors.onAmber, radius = 3.5.dp.toPx(), center = trainScreen)

            // 7. Collision-avoided station code labels (priority order: inspected, next, alarm, endpoints, others)
            val prioritized = mapped.sortedBy { (p, _) ->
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
            // Reserve beacon rect so labels don't overlap the live train dot
            occupied.add(Rect(trainScreen.x - 18f, trainScreen.y - 18f, trainScreen.x + 18f, trainScreen.y + 18f))

            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 11.dp.toPx()
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
            }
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

                val candidateRight = Rect(
                    pos.x + labelOffsetX,
                    pos.y - boxH / 2f,
                    pos.x + labelOffsetX + boxW,
                    pos.y + boxH / 2f,
                )
                val candidateLeft = Rect(
                    pos.x - labelOffsetX - boxW,
                    pos.y - boxH / 2f,
                    pos.x - labelOffsetX,
                    pos.y + boxH / 2f,
                )
                val chosen = when {
                    occupied.none { it.overlaps(candidateRight) } -> candidateRight
                    occupied.none { it.overlaps(candidateLeft) } -> candidateLeft
                    else -> null
                } ?: continue

                occupied.add(chosen.inflate(4f))

                bgPaint.color = when {
                    p.stopIdx == nextIdx -> colors.amber.toArgb()
                    p.stopIdx == wakeUpAlarm?.stopIdx -> colors.red.toArgb()
                    else -> colors.surface1.copy(alpha = 0.92f).toArgb()
                }
                borderPaint.color = when {
                    p.stopIdx == nextIdx -> colors.amber.toArgb()
                    p.stopIdx == wakeUpAlarm?.stopIdx -> colors.red.toArgb()
                    else -> colors.outline.toArgb()
                }
                textPaint.color = when {
                    p.stopIdx == nextIdx -> colors.onAmber.toArgb()
                    p.stopIdx == wakeUpAlarm?.stopIdx -> Color.White.toArgb()
                    else -> colors.onBg.toArgb()
                }

                val nc = drawContext.canvas.nativeCanvas
                val radius = 6.dp.toPx()
                nc.drawRoundRect(chosen.left, chosen.top, chosen.right, chosen.bottom, radius, radius, bgPaint)
                nc.drawRoundRect(chosen.left, chosen.top, chosen.right, chosen.bottom, radius, radius, borderPaint)
                nc.drawText(label, chosen.left + padH, chosen.bottom - padV - 1.5.dp.toPx(), textPaint)
            }
        }

        // Top-left 100% Offline badge
        Surface(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp),
            shape = CircleShape,
            color = colors.surface1.copy(alpha = 0.92f),
            border = BorderStroke(1.dp, colors.outline),
        ) {
            Text(
                "100% OFFLINE VECTOR MAP",
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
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
                onClick = { zoom = (zoom / 1.45f).coerceAtLeast(0.85f) },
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
                shape = RoundedCornerShape(16.dp),
                color = colors.surface1.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, colors.amber.copy(alpha = 0.6f)),
                shadowElevation = 6.dp,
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
                            shape = RoundedCornerShape(12.dp),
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
        shape = RoundedCornerShape(14.dp),
        color = colors.surface1.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, colors.outline),
        shadowElevation = 3.dp,
    ) {
        IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
            Icon(icon, contentDescription = contentDescription, tint = colors.onBg)
        }
    }
}
