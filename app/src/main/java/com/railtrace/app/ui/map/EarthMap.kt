package com.railtrace.app.ui.map

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.railtrace.app.engine.RouteStop
import com.railtrace.app.journey.PositionSource
import com.railtrace.app.journey.TrainLocation
import com.railtrace.app.journey.TrainMotion
import com.railtrace.app.ui.Fmt
import java.util.Locale
import kotlin.math.cos

internal val LiveMint = Color(0xFF77F2BC)
internal val EstimateBlue = Color(0xFF7CCAF2)
internal val HoldAmber = Color(0xFFFFCB78)
private val MapInk = Color(0xFF0C1E29)
private val StationWhite = Color(0xFFF2FCFF)
private val Track = Color(0xFF81A7B8)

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
    val route = selected.route
    val points = remember(route) { project(route.stops) }
    if (points.isEmpty()) {
        Box(modifier.background(MapInk), contentAlignment = Alignment.Center) {
            Text("Route coordinates unavailable", color = StationWhite)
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
    val accent = when {
        location?.motion == TrainMotion.HOLDING -> HoldAmber
        location?.source == PositionSource.ESTIMATED -> EstimateBlue
        else -> LiveMint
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
    val routeLine = remember(stations) {
        Path().apply {
            moveTo(stations.first().point.x, stations.first().point.y)
            for (station in stations.drop(1)) lineTo(station.point.x, station.point.y)
        }
    }
    Box(
        modifier.clipToBounds().onSizeChanged { size = it }
            .background(Brush.verticalGradient(listOf(Color(0xFF173743), MapInk))),
    ) {
        Canvas(
            Modifier.fillMaxSize()
                .semantics {
                    contentDescription = "Train ${route.trainNo} route from ${route.stops.first().name} to ${route.stops.last().name}"
                }
                .transformable(transform, canPan = { zoom > 1f })
                .pointerInput(stations, tags) {
                    detectTapGestures { tap ->
                        val hit = tags.firstOrNull { it.bounds.contains(tap) }?.station
                            ?: stations.minByOrNull { (it.point - tap).getDistanceSquared() }
                                ?.takeIf { (it.point - tap).getDistance() <= 20.dp.toPx() }
                        inspected = hit?.stop?.takeUnless { it == inspected }
                    }
                },
        ) {
            val spacing = 20.dp.toPx()
            for (column in 0..(this.size.width / spacing).toInt()) {
                for (row in 0..(this.size.height / spacing).toInt()) {
                    drawCircle(Track.copy(alpha = .18f), .8.dp.toPx(), Offset(column * spacing, row * spacing))
                }
            }
            drawPath(routeLine, MapInk, style = Stroke(8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(routeLine, Track, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            val travelled = marker?.value?.toDouble()
            val train = travelled?.let { drawProgress(stations, it, accent) }
            val visible = Rect(Offset.Zero, this.size)
            for (station in stations) {
                if (!visible.contains(station.point)) continue
                val passed = travelled != null && station.stop.distanceKm <= travelled
                val tint = if (passed) accent else StationWhite
                if (station.stop.hasTime) {
                    drawCircle(MapInk, 6.dp.toPx(), station.point)
                    drawCircle(tint, 4.dp.toPx(), station.point, style = Stroke(2.dp.toPx()))
                } else {
                    drawCircle(tint, 1.6.dp.toPx(), station.point)
                }
            }
            for (tag in tags) {
                if (train != null && tag.bounds.inflate(16.dp.toPx()).contains(train)) continue
                val highlight = tag.station.stop == inspected || (tag.station == next && km != null)
                drawTag(tag, textPaint, if (highlight) accent else StationWhite, highlight)
            }
            if (train != null) drawTrainPin(train, accent)
        }
        Text("◉  Stop       •  Pass", color = StationWhite, fontSize = 12.sp,
            modifier = Modifier.align(Alignment.TopStart).padding(14.dp))
        IconButton(
            modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).background(MapInk, CircleShape),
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
            if (zoom > 1f) Icon(Icons.Rounded.CenterFocusStrong, "Fit entire route", tint = StationWhite)
            else Icon(Icons.Rounded.ZoomIn, "Zoom to station", tint = StationWhite)
        }
        inspected?.let { stop ->
            val detail = if (stop.hasTime) {
                "Stop · " + Fmt.scheduleClock(route.originDepClockMin, stop.schedArr) +
                    Fmt.daySuffix(route.originDepClockMin, stop.schedArr) + " IST · " + platform(stop)
            } else "Pass through"
            Text(
                "${stop.name} · $detail · ${Fmt.km(stop.distanceKm)}",
                color = StationWhite, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp)
                    .background(MapInk, CircleShape).padding(horizontal = 14.dp, vertical = 6.dp),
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
        val offset = 18 * dp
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

private fun DrawScope.drawTag(tag: NameTag, paint: Paint, color: Color, highlight: Boolean) {
    val rect = tag.bounds
    drawLine(color.copy(alpha = .55f), tag.station.point, rect.center, 1.dp.toPx())
    drawRoundRect(if (highlight) color else MapInk, rect.topLeft, rect.size, CornerRadius(6.dp.toPx()))
    paint.color = (if (highlight) MapInk else color).toArgb()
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

private fun DrawScope.drawTrainPin(point: Offset, color: Color) {
    val unit = 1.dp.toPx()
    drawCircle(color.copy(alpha = .17f), 22 * unit, point)
    drawCircle(MapInk, 16 * unit, point)
    drawCircle(color, 14 * unit, point)
    drawRoundRect(MapInk, point - Offset(7 * unit, 9 * unit), Size(14 * unit, 16 * unit), CornerRadius(4 * unit))
    drawRoundRect(color, point - Offset(5 * unit, 6 * unit), Size(10 * unit, 5 * unit), CornerRadius(unit))
    for (side in listOf(-1, 1)) {
        drawCircle(color, 1.25f * unit, point + Offset(3.7f * side * unit, 3 * unit))
        drawLine(MapInk, point + Offset(3 * side * unit, 6 * unit), point + Offset(6 * side * unit, 9 * unit),
            strokeWidth = 2 * unit, cap = StrokeCap.Round)
    }
}
