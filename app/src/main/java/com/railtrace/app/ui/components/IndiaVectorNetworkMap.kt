package com.railtrace.app.ui.components

import android.graphics.Paint
import android.graphics.Typeface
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.railtrace.app.ui.theme.RailTheme
import com.railtrace.app.ui.theme.tabular
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * 100% Offline 2D Monochrome Architectural Vector Map of the Indian Railways network.
 *
 * Serves as the visual base of RailTrace: crisp flat 2D vector coastline, subtle topographic
 * lat/lng graticule, trunk corridors with smoothly gliding monochrome telemetry pulses,
 * pinch-to-zoom, pan, scale bar, and interactive hub selection.
 */
@Composable
fun IndiaVectorNetworkMap(
    modifier: Modifier = Modifier,
    onSelectHub: ((String) -> Unit)? = null,
) {
    val colors = RailTheme.colors
    val reducedMotion = rememberReducedMotion()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val animate = !reducedMotion && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)

    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var selectedHub by remember { mutableStateOf<IndiaVectorGeo.RailHub?>(null) }
    var phase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = ((now - lastNanos) / 1_000_000_000.0).toFloat().coerceAtMost(0.05f)
                    phase = (phase + dt * 0.14f) % 100f
                }
                lastNanos = now
            }
        }
    }

    val hubScreenPos = remember { HashMap<String, Offset>() }

    // Equirectangular projection centered on India (lat 22.0°N, lng 82.8°E)
    val minLat = 6.5
    val maxLat = 36.8
    val minLng = 67.5
    val maxLng = 98.0
    val refCos = cos(Math.toRadians(22.0))
    val spanXKm = (maxLng - minLng) * 111.32 * refCos
    val spanYKm = (maxLat - minLat) * 110.57
    val spanKm = max(spanXKm, spanYKm)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.mapBg),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, panChange, zoomChange, _ ->
                        val oldZoom = zoom
                        val newZoom = (oldZoom * zoomChange).coerceIn(0.9f, 5.5f)
                        val factor = newZoom / oldZoom
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val rel = centroid - center
                        pan = (pan - rel) * factor + rel + panChange
                        zoom = newZoom
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { tap ->
                        var best: IndiaVectorGeo.RailHub? = null
                        var bestDist = 44f
                        for (hub in IndiaVectorGeo.hubs) {
                            val pos = hubScreenPos[hub.code] ?: continue
                            val d = hypot(tap.x - pos.x, tap.y - pos.y)
                            if (d < bestDist) {
                                bestDist = d
                                best = hub
                            }
                        }
                        selectedHub = best
                    }
                },
        ) {
            val pad = 18.dp.toPx()
            val usable = max(1f, min(size.width, size.height) - pad * 2f)
            val baseX = (size.width - usable) / 2f
            val baseY = (size.height - usable) / 2f
            val cx = size.width / 2f
            val cy = size.height / 2f
            val padX = (spanKm - spanXKm) / 2.0
            val padY = (spanKm - spanYKm) / 2.0

            fun toScreen(lat: Double, lng: Double): Offset {
                val xKm = (lng - minLng) * 111.32 * refCos + padX
                val yKm = (lat - minLat) * 110.57 + padY
                val nx = (xKm / spanKm).toFloat()
                val ny = (1.0 - yKm / spanKm).toFloat()
                val bx = baseX + nx * usable
                val by = baseY + ny * usable
                return Offset(
                    x = cx + (bx - cx) * zoom + pan.x,
                    y = cy + (by - cy) * zoom + pan.y,
                )
            }

            // 1. Hairline topographic lat/lng graticule
            val coordPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 8.5.dp.toPx()
                typeface = Typeface.MONOSPACE
                color = colors.muted.copy(alpha = 0.45f).toArgb()
            }
            for (lat in listOf(10, 16, 22, 28, 34)) {
                val p0 = toScreen(lat.toDouble(), minLng - 4)
                val p1 = toScreen(lat.toDouble(), maxLng + 4)
                if (p0.y in 0f..size.height) {
                    drawLine(colors.mapGrid, Offset(0f, p0.y), Offset(size.width, p1.y), strokeWidth = 1f)
                    drawContext.canvas.nativeCanvas.drawText("${lat}°N", 8.dp.toPx(), p0.y - 3.dp.toPx(), coordPaint)
                }
            }
            for (lng in listOf(70, 76, 82, 88, 94)) {
                val p0 = toScreen(minLat - 4, lng.toDouble())
                val p1 = toScreen(maxLat + 4, lng.toDouble())
                if (p0.x in 0f..size.width) {
                    drawLine(colors.mapGrid, Offset(p0.x, 0f), Offset(p1.x, size.height), strokeWidth = 1f)
                }
            }

            // 2. India & Sri Lanka 2D vector landmasses
            fun drawLandPolygon(points: List<IndiaVectorGeo.GeoPoint>, strokeWidthDp: Float) {
                val path = Path()
                points.forEachIndexed { idx, pt ->
                    val o = toScreen(pt.lat, pt.lng)
                    if (idx == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
                }
                path.close()
                drawPath(path, color = colors.mapLand)
                drawPath(
                    path,
                    color = colors.mapStroke,
                    style = Stroke(width = strokeWidthDp.dp.toPx(), join = StrokeJoin.Round),
                )
            }
            drawLandPolygon(IndiaVectorGeo.indiaOutline, 1.25f)
            drawLandPolygon(IndiaVectorGeo.sriLanka, 0.9f)

            // 3. Subtle interior cartographic ridge contours
            for (contour in IndiaVectorGeo.interiorContours) {
                val path = Path()
                contour.forEachIndexed { idx, pt ->
                    val o = toScreen(pt.lat, pt.lng)
                    if (idx == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
                }
                drawPath(
                    path,
                    color = colors.mapStroke.copy(alpha = 0.32f),
                    style = Stroke(
                        width = 0.85.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f),
                    ),
                )
            }

            // 4. Trunk railway corridors + gliding monochrome telemetry pulses
            val hubs = IndiaVectorGeo.hubs
            IndiaVectorGeo.trunkCorridors.forEachIndexed { cIdx, seq ->
                val pts = seq.map { idx -> toScreen(hubs[idx].lat, hubs[idx].lng) }
                if (pts.size < 2) return@forEachIndexed

                val path = Path().apply {
                    moveTo(pts.first().x, pts.first().y)
                    for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                }
                drawPath(
                    path,
                    color = colors.onBg.copy(alpha = if (cIdx < 4) 0.38f else 0.22f),
                    style = Stroke(
                        width = if (cIdx < 4) 1.5.dp.toPx() else 1.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )

                // Compute polyline total pixel length for constant-velocity pulse gliding
                var totalLen = 0f
                val segLens = FloatArray(pts.size - 1)
                for (i in 0 until pts.size - 1) {
                    val d = hypot(pts[i + 1].x - pts[i].x, pts[i + 1].y - pts[i].y)
                    segLens[i] = d
                    totalLen += d
                }
                if (totalLen > 1f) {
                    fun pointAt(frac: Float): Offset {
                        val target = frac.coerceIn(0f, 1f) * totalLen
                        var acc = 0f
                        for (i in segLens.indices) {
                            val nextAcc = acc + segLens[i]
                            if (target <= nextAcc || i == segLens.lastIndex) {
                                val f = if (segLens[i] > 0f) ((target - acc) / segLens[i]).coerceIn(0f, 1f) else 0f
                                return Offset(
                                    pts[i].x + (pts[i + 1].x - pts[i].x) * f,
                                    pts[i].y + (pts[i + 1].y - pts[i].y) * f,
                                )
                            }
                            acc = nextAcc
                        }
                        return pts.last()
                    }

                    // Primary forward pulse with tapered monochrome trail
                    val rawF = (phase * (0.85f + (cIdx % 3) * 0.22f) + cIdx * 0.19f) % 1f
                    val f = if (cIdx % 2 == 0) rawF else 1f - rawF
                    val tailSteps = 8
                    val tailSpan = 0.085f
                    for (s in 0 until tailSteps) {
                        val aFrac = (f - (if (cIdx % 2 == 0) 1 else -1) * (s.toFloat() / tailSteps) * tailSpan).coerceIn(0f, 1f)
                        val bFrac = (f - (if (cIdx % 2 == 0) 1 else -1) * ((s + 1f) / tailSteps) * tailSpan).coerceIn(0f, 1f)
                        val pA = pointAt(aFrac)
                        val pB = pointAt(bFrac)
                        val alpha = ((1f - s.toFloat() / tailSteps) * 0.75f).coerceIn(0f, 1f)
                        drawLine(
                            color = colors.onBg.copy(alpha = alpha),
                            start = pA,
                            end = pB,
                            strokeWidth = 2.4.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                    val head = pointAt(f)
                    drawCircle(color = colors.onBg.copy(alpha = 0.22f), radius = 6.dp.toPx(), center = head)
                    drawCircle(color = colors.onBg, radius = 2.6.dp.toPx(), center = head)
                }
            }

            // 5. Station Hub Nodes & Monochrome Labels
            hubScreenPos.clear()
            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 9.5.dp.toPx()
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            val pillFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            val pillStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.dp.toPx()
            }

            for (hub in hubs) {
                val pos = toScreen(hub.lat, hub.lng)
                hubScreenPos[hub.code] = pos
                val isSelected = selectedHub?.code == hub.code
                val showLabel = hub.major || isSelected || zoom >= 1.55f

                val nodeR = when {
                    isSelected -> 5.2.dp.toPx()
                    hub.major -> 3.6.dp.toPx()
                    else -> 2.4.dp.toPx()
                }
                if (isSelected) {
                    drawCircle(
                        color = colors.onBg.copy(alpha = 0.25f),
                        radius = 10.dp.toPx(),
                        center = pos,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
                drawCircle(
                    color = if (isSelected || hub.major) colors.onBg else colors.muted,
                    radius = nodeR,
                    center = pos,
                )
                drawCircle(
                    color = colors.mapBg,
                    radius = nodeR * 0.45f,
                    center = pos,
                )

                if (showLabel && pos.x in 16f..(size.width - 16f) && pos.y in 24f..(size.height - 20f)) {
                    val tw = labelPaint.measureText(hub.code)
                    val ph = 4.5.dp.toPx()
                    val pv = 2.dp.toPx()
                    val bw = tw + ph * 2
                    val bh = labelPaint.textSize + pv * 2
                    val placeLeft = hub.code == "MMCT" || hub.code == "ADI" || hub.code == "BRC" || hub.code == "TVC"
                    val lx = if (placeLeft) pos.x - 8.dp.toPx() - bw else pos.x + 8.dp.toPx()
                    val ly = pos.y - bh / 2f

                    pillFill.color = (if (isSelected) colors.onBg else colors.surface1.copy(alpha = 0.9f)).toArgb()
                    pillStroke.color = (if (isSelected) colors.onBg else colors.outline).toArgb()
                    labelPaint.color = (if (isSelected) colors.bg else colors.onBg).toArgb()

                    val nc = drawContext.canvas.nativeCanvas
                    val r = 4.dp.toPx()
                    nc.drawRoundRect(lx, ly, lx + bw, ly + bh, r, r, pillFill)
                    nc.drawRoundRect(lx, ly, lx + bw, ly + bh, r, r, pillStroke)
                    nc.drawText(hub.code, lx + ph, ly + bh - pv - 1.dp.toPx(), labelPaint)
                }
            }

            // 6. Dynamic monochrome scale bar (bottom-left)
            val pxPerKm = (usable * zoom) / spanKm.toFloat()
            val niceKm = listOf(50, 100, 250, 500, 1000).firstOrNull { it * pxPerKm >= 46.dp.toPx() } ?: 500
            val barPx = (niceKm * pxPerKm).coerceAtMost(size.width * 0.28f)
            val sX = 14.dp.toPx()
            val sY = size.height - 14.dp.toPx()
            val tickH = 4.dp.toPx()
            drawLine(colors.muted, Offset(sX, sY), Offset(sX + barPx, sY), strokeWidth = 1.4.dp.toPx())
            drawLine(colors.muted, Offset(sX, sY - tickH), Offset(sX, sY + tickH), strokeWidth = 1.4.dp.toPx())
            drawLine(colors.muted, Offset(sX + barPx, sY - tickH), Offset(sX + barPx, sY + tickH), strokeWidth = 1.4.dp.toPx())
            drawContext.canvas.nativeCanvas.drawText("$niceKm km", sX, sY - 6.dp.toPx(), coordPaint)
        }

        // Top-left 2D Vector Tag
        Surface(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp),
            shape = CircleShape,
            color = colors.surface1.copy(alpha = 0.90f),
            border = BorderStroke(1.dp, colors.outline),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                PulsingDot(color = colors.green, size = 6.dp, pulsing = animate)
                Text(
                    "2D OFFLINE VECTOR · INDIA",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = colors.onBg,
                )
            }
        }

        // Top-right minimal zoom controls
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            VectorMapBtn(Icons.Rounded.Add, "Zoom in") { zoom = (zoom * 1.4f).coerceAtMost(5.5f) }
            VectorMapBtn(Icons.Rounded.Remove, "Zoom out") { zoom = (zoom / 1.4f).coerceAtLeast(0.9f) }
            if (zoom != 1f || pan != Offset.Zero) {
                VectorMapBtn(Icons.Rounded.CenterFocusStrong, "Reset view") {
                    zoom = 1f
                    pan = Offset.Zero
                }
            }
        }

        // Tapped Hub Callout Bar
        val hub = selectedHub
        if (hub != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(10.dp),
                shape = RoundedCornerShape(12.dp),
                color = colors.surface1.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, colors.inkBorder),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${hub.code} · ${hub.name}",
                            style = MaterialTheme.typography.labelLarge.tabular(),
                            color = colors.onBg,
                        )
                        Text(
                            "%.2f°N  %.2f°E · Offline junction".format(hub.lat, hub.lng),
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = colors.muted,
                        )
                    }
                    if (onSelectHub != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colors.amber,
                            onClick = { onSelectHub(hub.code) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Trains", style = MaterialTheme.typography.labelSmall, color = colors.onAmber)
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = "Search trains",
                                    tint = colors.onAmber,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                    IconButton(onClick = { selectedHub = null }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = colors.muted, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun VectorMapBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val colors = RailTheme.colors
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.surface1.copy(alpha = 0.90f),
        border = BorderStroke(1.dp, colors.outline),
    ) {
        IconButton(onClick = onClick, modifier = Modifier.size(36.dp)) {
            Icon(icon, contentDescription = contentDescription, tint = colors.onBg, modifier = Modifier.size(17.dp))
        }
    }
}
