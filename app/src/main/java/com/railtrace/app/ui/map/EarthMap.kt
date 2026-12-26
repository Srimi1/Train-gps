package com.railtrace.app.ui.map

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.railtrace.app.engine.RouteStop
import com.railtrace.app.journey.PositionSource
import com.railtrace.app.journey.TrainLocation
import com.railtrace.app.journey.TrainMotion
import com.railtrace.app.ui.Fmt
import com.railtrace.app.ui.theme.RailTheme
import java.util.Locale
import kotlin.math.cos

private data class MapPalette(val paper: Color, val ink: Color, val track: Color)
private val NightMap = MapPalette(Color(0xFF111111), Color.White, Color(0xFF959595))
private val DayMap = MapPalette(Color(0xFFF7F7F7), Color(0xFF0A0A0A), Color(0xFF787878))

private data class MapStation(val stop: RouteStop, val point: Offset)
private data class NameTag(val station: MapStation, val bounds: Rect, val text: String)

/** North-up local projection. Use the same strictly increasing mileage as JourneyPath. */
private fun project(stops: List<RouteStop>): List<MapStation> {
    var previous = -1.0
    val plotted = stops.filter { stop ->
        val lat = stop.lat
        val lng = stop.lng
        val usable = lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0 &&
            stop.distanceKm.isFinite() && stop.distanceKm > previous
        if (usable) previous = stop.distanceKm
        usable
    }
    if (plotted.size < 2) return emptyList()
    val latitude = (plotted.minOf { it.lat!! } + plotted.maxOf { it.lat!! }) / 2
    val longitude = (plotted.minOf { it.lng!! } + plotted.maxOf { it.lng!! }) / 2
    val eastScale = cos(Math.toRadians(latitude)) * 111.32
    return plotted.map {
        MapStation(it, Offset(((it.lng!! - longitude) * eastScale).toFloat(), ((latitude - it.lat!!) * 110.57).toFloat()))
    }
}

@Composable
internal fun SingleTrainMap(
    selected: FollowJourney,
    location: TrainLocation?,
    reduced: Boolean,
    modifier: Modifier = Modifier,
    platform: (RouteStop) -> String,
) {
    val palette = if (RailTheme.colors.isDark) NightMap else DayMap
    val route = selected.route
    val points = remember(route) { project(route.stops) }
    if (points.isEmpty()) {
        Box(modifier.background(palette.paper), contentAlignment = Alignment.Center) {
            Text("Route coordinates unavailable", color = palette.ink)
        }
        return
    }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember(selected) { mutableFloatStateOf(1f) }
    var pan by remember(selected) { mutableStateOf(Offset.Zero) }
    var inspected by remember(selected) { mutableStateOf<RouteStop?>(null) }
    val transform = rememberTransformableState { zoomChange, move, _ ->
        val next = (zoom * zoomChange).coerceIn(1f, 40f)
        val offset = pan * (next / zoom) + move
        val bound = (next - 1f) / 2f
        pan = Offset(
            offset.x.coerceIn(-bound * size.width, bound * size.width),
            offset.y.coerceIn(-bound * size.height, bound * size.height),
        )
        zoom = next
    }
    val density = LocalDensity.current
    val stations = remember(points, size, zoom, pan, density) {
        val halfWidth = (size.width / 2f - with(density) { 32.dp.toPx() }).coerceAtLeast(1f)
        val halfHeight = (size.height / 2f - with(density) { 62.dp.toPx() }).coerceAtLeast(1f)
        val scale = minOf(
            halfWidth / points.maxOf { kotlin.math.abs(it.point.x) }.coerceAtLeast(.01f),
            halfHeight / points.maxOf { kotlin.math.abs(it.point.y) }.coerceAtLeast(.01f),
        ) * zoom
        val center = Offset(size.width / 2f, size.height / 2f) + pan
        points.map { it.copy(point = center + it.point * scale) }
    }
    val km = location?.km?.takeIf { location.point != null }
    val marker = key(selected.journey.key, location?.source) {
        km?.let {
            animateFloatAsState(
                targetValue = it.toFloat(),
                animationSpec = tween(if (reduced) 0 else 850, easing = LinearEasing),
                label = "Train distance along route",
            )
        }
    }
    val next = stations.firstOrNull { it.stop.hasTime && it.stop.distanceKm > (km ?: -1.0) }
    val textPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textSize = with(density) { 12.sp.toPx() }
        }
    }
    val tags = remember(stations, next, inspected, textPaint) {
        nameTags(stations, next, inspected, textPaint, size, density.density)
    }
    // Preserve every route vertex for interpolation. At overview scale, only draw
    // station symbols with room around them. Zoom reveals the intermediate points.
    val symbols = remember(stations, tags, next, inspected, density) {
        val priority = listOfNotNull(stations.firstOrNull { it.stop == inspected }, next) +
            tags.map { it.station } + listOf(stations.first(), stations.last())
        val selectedSymbols = mutableListOf<MapStation>()
        val bounds = Rect(Offset.Zero, Size(size.width.toFloat(), size.height.toFloat()))
        val gap = density.density
        for (station in (priority + stations.filter { it.stop.hasTime } + stations).distinct()) {
            if (!bounds.contains(station.point)) continue
            if (selectedSymbols.none {
                    val minDistance = if (station.stop.hasTime || it.stop.hasTime) 12f * gap else 8f * gap
                    (station.point - it.point).getDistanceSquared() < minDistance * minDistance
                }) selectedSymbols.add(station)
        }
        selectedSymbols
    }
    val dash = remember(density) {
        with(density) { PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())) }
    }
    val routeLine = remember(stations) {
        Path().apply {
            moveTo(stations.first().point.x, stations.first().point.y)
            for (station in stations.drop(1)) lineTo(station.point.x, station.point.y)
        }
    }
    Box(
        modifier.clipToBounds().onSizeChanged { size = it }
            .background(palette.paper),
    ) {
        Canvas(
            Modifier.fillMaxSize()
                .semantics {
                    contentDescription = "Train ${route.trainNo} route from ${route.stops.first().name} to ${route.stops.last().name}"
                }
                .transformable(transform, canPan = { zoom > 1f })
                .pointerInput(symbols, tags) {
                    detectTapGestures { tap ->
                        val hit = tags.firstOrNull { it.station in symbols && it.bounds.contains(tap) }?.station
                            ?: symbols.minByOrNull { (it.point - tap).getDistanceSquared() }
                                ?.takeIf { (it.point - tap).getDistance() <= 20.dp.toPx() }
                        inspected = hit?.stop?.takeUnless { it == inspected }
                    }
                },
        ) {
            val spacing = 24.dp.toPx()
            for (column in 0..(this.size.width / spacing).toInt()) {
                for (row in 0..(this.size.height / spacing).toInt()) {
                    drawCircle(palette.ink.copy(alpha = .12f), .7.dp.toPx(), Offset(column * spacing, row * spacing))
                }
            }
            drawPath(routeLine, palette.paper, style = Stroke(8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(routeLine, palette.track, style = Stroke(
                2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash,
            ))
            val travelled = marker?.value?.toDouble()
            val train = travelled?.let { drawProgress(stations, it, palette.ink) }
            for (station in symbols) {
                val passed = travelled != null && station.stop.distanceKm <= travelled
                drawStation(station.point, station.stop.hasTime, passed, palette)
            }
            for (tag in tags) {
                if (tag.station !in symbols) continue
                if (train != null && tag.bounds.inflate(20.dp.toPx()).contains(train)) continue
                val highlight = tag.station.stop == inspected || (tag.station == next && km != null)
                drawTag(tag, textPaint, palette, highlight)
            }
            if (train != null) drawTrainPin(
                train, palette, if (location?.source == PositionSource.ESTIMATED) dash else null,
                location?.motion == TrainMotion.HOLDING,
            )
        }
        Row(
            Modifier.align(Alignment.TopStart).padding(10.dp)
                .background(palette.paper, RoundedCornerShape(4.dp)).padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (stop in listOf(true, false)) {
                Canvas(Modifier.size(14.dp)) { drawStation(center, stop, false, palette) }
                Text(if (stop) "Stop" else "Pass", color = palette.ink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
        IconButton(
            modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).background(palette.paper, CircleShape)
                .border(1.dp, palette.ink.copy(alpha = .32f), CircleShape),
            onClick = {
                if (zoom > 1f) {
                    zoom = 1f
                    pan = Offset.Zero
                    inspected = null
                } else {
                    val focus = stations.firstOrNull { it.stop == inspected } ?: next ?: stations.first()
                    val center = Offset(size.width / 2f, size.height / 2f)
                    zoom = 3f
                    pan = (center - focus.point) * zoom
                }
            },
        ) {
            if (zoom > 1f) Icon(Icons.Rounded.CenterFocusStrong, "Fit entire route", tint = palette.ink)
            else Icon(Icons.Rounded.ZoomIn, "Zoom to station", tint = palette.ink)
        }
        inspected?.let { stop ->
            val detail = if (stop.hasTime) {
                "Stop · " + Fmt.scheduleClock(route.originDepClockMin, stop.schedArr) +
                    Fmt.daySuffix(route.originDepClockMin, stop.schedArr) + " IST · " + platform(stop)
            } else "Pass through"
            Text(
                "${stop.name} · $detail · ${Fmt.km(stop.distanceKm)}",
                color = palette.paper, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp)
                    .background(palette.ink, RoundedCornerShape(6.dp)).padding(horizontal = 14.dp, vertical = 7.dp),
            )
        }
    }
}

private fun nameTags(
    stations: List<MapStation>,
    next: MapStation?,
    inspected: RouteStop?,
    paint: Paint,
    size: IntSize,
    dp: Float,
): List<NameTag> {
    val tags = mutableListOf<NameTag>()
    val primary = listOfNotNull(stations.firstOrNull { it.stop == inspected }, next, stations.first(), stations.last())
    val candidates = (primary + stations.filter { it.stop.hasTime }).distinct()
    for (station in candidates) {
        val point = station.point
        if (point.x !in 0f..size.width.toFloat() || point.y !in 0f..size.height.toFloat()) continue
        val name = station.stop.name.lowercase(Locale.ROOT).split(" ").joinToString(" ") { it.replaceFirstChar(Char::uppercaseChar) }
        val text = if (paint.measureText(name) <= size.width * .34f) name else station.stop.code
        val width = paint.measureText(text) + 14 * dp
        val height = paint.textSize + 10 * dp
        val margin = 7 * dp
        if (width > size.width - 2 * margin) continue
        val left = (point.x - width / 2).coerceIn(margin, size.width - width - margin)
        val offset = 21 * dp
        val above = Rect(Offset(left, point.y - height - offset), Size(width, height))
        val below = Rect(Offset(left, point.y + offset), Size(width, height))
        val right = Rect(Offset(point.x + offset, point.y - height / 2), Size(width, height))
        val west = Rect(Offset(point.x - width - offset, point.y - height / 2), Size(width, height))
        val options = if (tags.size % 2 == 0) listOf(above, right, below, west) else listOf(below, west, above, right)
        val chosen = options.firstOrNull { rect ->
            rect.left >= margin && rect.right <= size.width - margin &&
                rect.top > 46 * dp && rect.bottom < size.height - 40 * dp &&
                tags.none { it.bounds.inflate(margin).overlaps(rect) } &&
                stations.none { rect.inflate(margin).contains(it.point) }
        } ?: continue
        tags += NameTag(station, chosen, text)
        if (tags.size >= 7) break
    }
    return tags
}

private fun DrawScope.drawStation(point: Offset, stop: Boolean, passed: Boolean, palette: MapPalette) {
    if (stop) {
        drawCircle(palette.paper, 6.5.dp.toPx(), point)
        drawCircle(palette.ink, 4.5.dp.toPx(), point, style = Stroke(2.dp.toPx()))
        if (passed) drawCircle(palette.ink, 2.dp.toPx(), point)
    } else {
        drawCircle(palette.paper, 3.2.dp.toPx(), point)
        drawCircle(palette.ink, 2.dp.toPx(), point)
    }
}

private fun DrawScope.drawTag(tag: NameTag, paint: Paint, palette: MapPalette, highlight: Boolean) {
    val rect = tag.bounds
    val radius = CornerRadius(4.dp.toPx())
    val point = tag.station.point
    val delta = rect.center - point
    drawLine(palette.track, point + delta * (6.dp.toPx() / delta.getDistance()), rect.center, 1.dp.toPx())
    drawRoundRect(if (highlight) palette.ink else palette.paper, rect.topLeft, rect.size, radius)
    if (!highlight) drawRoundRect(
        palette.ink.copy(alpha = .28f), rect.topLeft, rect.size, radius, style = Stroke(1.dp.toPx()),
    )
    paint.color = (if (highlight) palette.paper else palette.ink).toArgb()
    drawContext.canvas.nativeCanvas.drawText(
        tag.text, rect.left + 7.dp.toPx(), rect.center.y - (paint.ascent() + paint.descent()) / 2, paint,
    )
}

private fun DrawScope.drawProgress(stations: List<MapStation>, km: Double, color: Color): Offset {
    val start = stations.first().point
    val path = Path().apply { moveTo(start.x, start.y) }
    var position = start
    for (i in 1..stations.lastIndex) {
        val a = stations[i - 1]
        val b = stations[i]
        val ratio = ((km - a.stop.distanceKm) / (b.stop.distanceKm - a.stop.distanceKm)).coerceIn(0.0, 1.0)
        position = a.point + (b.point - a.point) * ratio.toFloat()
        path.lineTo(position.x, position.y)
        if (ratio < 1) break
    }
    drawPath(path, color, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    return position
}

private fun DrawScope.drawTrainPin(point: Offset, palette: MapPalette, estimateDash: PathEffect?, holding: Boolean) {
    val unit = 1.dp.toPx()
    val color = palette.ink
    drawCircle(palette.paper, 21 * unit, point)
    drawCircle(color, 19 * unit, point, style = Stroke(1.5f * unit, pathEffect = estimateDash))
    drawCircle(color, 16 * unit, point)
    drawRoundRect(palette.paper, point - Offset(7 * unit, 9 * unit), Size(14 * unit, 16 * unit), CornerRadius(4 * unit))
    drawRoundRect(color, point - Offset(5 * unit, 6 * unit), Size(10 * unit, 5 * unit), CornerRadius(unit))
    for (side in listOf(-1, 1)) {
        drawCircle(color, 1.25f * unit, point + Offset(3.7f * side * unit, 3 * unit))
        drawLine(palette.paper, point + Offset(3 * side * unit, 6 * unit), point + Offset(6 * side * unit, 9 * unit),
            strokeWidth = 2 * unit, cap = StrokeCap.Round)
    }
    if (holding) {
        val badge = point + Offset(13 * unit, -13 * unit)
        drawCircle(palette.paper, 8 * unit, badge)
        drawCircle(color, 6.5f * unit, badge)
        for (side in listOf(-1, 1)) {
            val x = side * 2 * unit
            drawLine(palette.paper, badge + Offset(x, -3 * unit), badge + Offset(x, 3 * unit), 2 * unit)
        }
    }
}
