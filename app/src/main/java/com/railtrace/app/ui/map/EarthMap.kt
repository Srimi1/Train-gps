package com.railtrace.app.ui.map

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.railtrace.app.journey.GeoPoint
import com.railtrace.app.journey.MapPosition
import com.railtrace.app.journey.PositionSource
import com.railtrace.app.journey.ScheduledJourney
import com.railtrace.app.journey.TrainLocation
import com.railtrace.app.journey.TrainMotion
import org.json.JSONArray
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

data class EarthCamera(val latitude: Float, val longitude: Float, val zoom: Float) {
    companion object {
        val Earth = EarthCamera(19f, 75f, .43f)
        val India = EarthCamera(22.9f, 81f, 1.74f)

        fun fit(points: List<GeoPoint>): EarthCamera {
            if (points.isEmpty()) return India
            val minLat = points.minOf { it.lat }
            val maxLat = points.maxOf { it.lat }
            val minLng = points.minOf { it.lng }
            val maxLng = points.maxOf { it.lng }
            val lat = (minLat + maxLat) / 2
            val geographicWidth = (maxLng - minLng) * cos(Math.toRadians(lat))
            val diameter = maxOf(maxLat - minLat, geographicWidth, .35)
            return EarthCamera(lat.toFloat(), ((minLng + maxLng) / 2).toFloat(), (40.0 / diameter).toFloat().coerceIn(1.7f, 44f))
        }
    }
}

internal fun loadWorldLand(context: Context): List<FloatArray> =
    context.assets.open("map/land.json").bufferedReader().use { reader ->
        val json = JSONArray(reader.readText())
        List(json.length()) { index ->
            val array = json.getJSONArray(index)
            FloatArray(array.length()) { array.getDouble(it).toFloat() }
        }
    }

internal data class MapTrain(
    val journey: ScheduledJourney, val location: TrainLocation, val nextPoint: MapPosition? = null,
)
private const val RAD = PI / 180.0

private class Projection(camera: EarthCamera, val size: Size) {
    val center = Offset(size.width * .5f, size.height * .48f)
    val radius = min(size.width, size.height) * camera.zoom
    private val sinBase = sin(camera.latitude * RAD)
    private val cosBase = cos(camera.latitude * RAD)
    private val baseLng = camera.longitude * RAD

    fun vertex(lat: Double, lng: Double): Vertex {
        val phi = lat * RAD
        val dl = lng * RAD - baseLng
        val c = cos(phi)
        val s = sin(phi)
        val x = c * sin(dl)
        val y = cosBase * s - sinBase * c * cos(dl)
        return Vertex(
            center.x + (radius * x).toFloat(), center.y - (radius * y).toFloat(),
            (sinBase * s + cosBase * c * cos(dl)).toFloat(),
        )
    }

    fun visible(lat: Double, lng: Double, margin: Float = 20f): Offset? {
        val v = vertex(lat, lng)
        if (v.z < 0 || v.x !in -margin..(size.width + margin) ||
            v.y !in -margin..(size.height + margin)) return null
        return Offset(v.x, v.y)
    }
}

private data class Vertex(val x: Float, val y: Float, val z: Float) {
    fun horizon(other: Vertex): Vertex {
        val t = z / (z - other.z)
        return Vertex(x + (other.x - x) * t, y + (other.y - y) * t, 0f)
    }
}

private val Water = Color(0xFF122940)
private val WaterDeep = Color(0xFF0B1727)
private val Land = Color(0xFF224044)
private val Coast = Color(0xFF3A6265)
internal val LiveMint = Color(0xFF77F2BC)
internal val EstimateBlue = Color(0xFF7CCAF2)
internal val HoldAmber = Color(0xFFFFCB78)
private val MapNight = Color(0xFF080F1A)

@Composable
internal fun EarthMap(
    land: List<FloatArray>,
    camera: EarthCamera,
    trains: () -> FleetFrame,
    moment: () -> Long,
    route: List<GeoPoint>,
    network: List<RailSegment>,
    selectedId: String?,
    onCameraGesture: (EarthCamera) -> Unit,
    onTrainsTapped: (List<MapTrain>) -> Unit,
    onIndiaTapped: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentCamera = rememberUpdatedState(camera)
    val currentTrains = rememberUpdatedState(trains)
    val gesture = rememberUpdatedState(onCameraGesture)
    val trainTap = rememberUpdatedState(onTrainsTapped)
    val indiaTap = rememberUpdatedState(onIndiaTapped)
    val mapSize = remember { arrayOf(Size.Zero) }
    val earthOnly = camera.zoom < .66f

    androidx.compose.foundation.layout.Box(modifier.clipToBounds()) {
        Canvas(
            Modifier.fillMaxSize().semantics {
                contentDescription = if (earthOnly) "Interactive Earth. Select India for train tracking."
                    else "Rail map with individual train markers. Open Find a train to search by number."
            }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val old = currentCamera.value
                        val radius = min(size.width, size.height) * old.zoom
                        if (radius <= 0) return@detectTransformGestures
                        val scale = (180f / PI.toFloat()) / radius
                        val lat = (old.latitude + pan.y * scale).coerceIn(-77f, 77f)
                        val lng = (old.longitude - pan.x * scale /
                            cos(lat * RAD).toFloat().coerceAtLeast(.3f) + 540f) % 360f - 180f
                        gesture.value(EarthCamera(lat, lng, (old.zoom * zoom).coerceIn(.34f, 54f)))
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { tap ->
                        val model = currentCamera.value
                        val p = Projection(model, mapSize[0])
                        if (model.zoom < .66f) {
                            val target = p.visible(22.9, 81.0)
                            if (target != null && (target - tap).getDistance() < 44.dp.toPx()) indiaTap.value()
                            return@detectTapGestures
                        }
                        val pad = 25.dp.toPx()
                        val nearby = currentTrains.value().trains.mapNotNull { train ->
                            val point = train.location.point ?: return@mapNotNull null
                            val center = p.visible(point.lat, point.lng) ?: return@mapNotNull null
                            val d = (center - tap).getDistance()
                            if (d <= pad) train to d else null
                        }.sortedBy { it.second }.map { it.first }
                        if (nearby.isNotEmpty()) trainTap.value(nearby)
                    }
                },
        ) {
            mapSize[0] = size
            val p = Projection(camera, size)
            drawRect(MapNight)
            if (earthOnly) {
                drawCircle(
                    Brush.radialGradient(listOf(Color(0xFF214863), MapNight), p.center, p.radius * 1.36f),
                    p.radius * 1.36f, p.center,
                )
            }
            val globeClip = Path().apply {
                addOval(androidx.compose.ui.geometry.Rect(p.center, p.radius))
            }
            clipPath(globeClip) {
                drawCircle(
                    Brush.radialGradient(listOf(Water, WaterDeep), p.center - Offset(p.radius * .15f, p.radius * .25f), p.radius * 1.35f),
                    p.radius, p.center,
                )
                drawGrid(p, if (camera.zoom > 2f) 5 else if (earthOnly) 30 else 10)
                for (polygon in land) drawLand(p, polygon)
                if (!earthOnly) {
                    val railLines = Path()
                    for (line in network) {
                        val a = p.vertex(line.a.lat, line.a.lng)
                        val b = p.vertex(line.b.lat, line.b.lng)
                        if (a.z < 0 || b.z < 0 ||
                            maxOf(a.x, b.x) < 0 || minOf(a.x, b.x) > size.width ||
                            maxOf(a.y, b.y) < 0 || minOf(a.y, b.y) > size.height) continue
                        railLines.moveTo(a.x, a.y)
                        railLines.lineTo(b.x, b.y)
                    }
                    drawPath(railLines, Color(0xFF5D8887).copy(alpha = .61f),
                        style = Stroke(if (camera.zoom > 5f) 1.1.dp.toPx() else .69.dp.toPx()))
                }
                if (route.size > 1) {
                    val base = Path()
                    var wasVisible = false
                    for (point in route) {
                        val v = p.vertex(point.lat, point.lng)
                        if (v.z < 0) {
                            wasVisible = false
                        } else {
                            if (wasVisible) base.lineTo(v.x, v.y) else base.moveTo(v.x, v.y)
                            wasVisible = true
                        }
                    }
                    drawPath(base, Color(0xFF0D171B), style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
                    drawPath(base, EstimateBlue, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                }
            }
            if (earthOnly) {
                drawCircle(Color(0xFF547E94), p.radius, p.center, style = Stroke(1.dp.toPx()))
                p.visible(22.9, 81.0)?.let { point ->
                    drawCircle(LiveMint.copy(alpha = .15f), 14.dp.toPx(), point)
                    drawCircle(LiveMint.copy(alpha = .55f), 10.dp.toPx(), point, style = Stroke(1.dp.toPx()))
                    drawCircle(LiveMint, 4.dp.toPx(), point)
                }
            }
        }

        if (!earthOnly) {
            Canvas(Modifier.fillMaxSize()) {
                val p = Projection(camera, size)
                var selected: MapTrain? = null
                val detail = camera.zoom > 5f
                val frame = trains()
                val fraction = ((moment() - frame.startMs) / 1_000.0).coerceIn(0.0, 1.0)
                for (train in frame.trains) {
                    if (train.journey.key.id == selectedId) selected = train else drawTrain(p, train, detail, false, fraction)
                }
                if (selected != null) drawTrain(p, selected, detail = true, selected = true, fraction)
            }
        }
    }
}

private fun DrawScope.drawGrid(p: Projection, step: Int) {
    val stroke = Color(0xFF396273).copy(alpha = .24f)
    fun line(vertices: Sequence<Vertex>) {
        var previous: Vertex? = null
        for (vertex in vertices) {
            val prior = previous
            if (prior != null && prior.z >= 0 && vertex.z >= 0) {
                drawLine(stroke, Offset(prior.x, prior.y), Offset(vertex.x, vertex.y), .7.dp.toPx())
            }
            previous = vertex
        }
    }
    val large = p.radius > min(size.width, size.height)
    val latitudes = if (large) 0..50 else -60..60
    val longitudes = if (large) 50..110 else -180..180
    for (lat in latitudes step step) line((-180..180 step 4).asSequence().map { p.vertex(lat.toDouble(), it.toDouble()) })
    for (lng in longitudes step step) line((-86..86 step 4).asSequence().map { p.vertex(it.toDouble(), lng.toDouble()) })
}

private fun DrawScope.drawLand(p: Projection, polygon: FloatArray) {
    if (polygon.size < 6) return
    val path = Path()
    var hasPoint = false
    fun add(v: Vertex) {
        if (hasPoint) path.lineTo(v.x, v.y) else path.moveTo(v.x, v.y)
        hasPoint = true
    }
    var last = p.vertex(polygon.last().toDouble(), polygon[polygon.size - 2].toDouble())
    for (i in polygon.indices step 2) {
        val v = p.vertex(polygon[i + 1].toDouble(), polygon[i].toDouble())
        if ((last.z >= 0) != (v.z >= 0)) add(last.horizon(v))
        if (v.z >= 0) add(v)
        last = v
    }
    if (!hasPoint) return
    path.close()
    drawPath(path, Land)
    drawPath(path, Coast, style = Stroke(.72.dp.toPx()))
}

private fun DrawScope.drawTrain(p: Projection, train: MapTrain, detail: Boolean, selected: Boolean, fraction: Double) {
    val point = train.location.point ?: return
    val next = train.nextPoint
    val lat = if (next == null) point.lat else point.lat + (next.lat - point.lat) * fraction
    val lng = if (next == null) point.lng else point.lng + (next.lng - point.lng) * fraction
    val center = p.visible(lat, lng) ?: return
    val isEstimated = train.location.source == PositionSource.ESTIMATED
    val color = when {
        train.location.motion == TrainMotion.HOLDING -> HoldAmber
        isEstimated -> EstimateBlue
        else -> LiveMint
    }
    val rad = point.heading * RAD
    val ahead = p.vertex(lat + .007 * cos(rad), lng + .007 * sin(rad) /
        cos(lat * RAD).coerceAtLeast(.2))
    val angle = Math.toDegrees(kotlin.math.atan2((ahead.y - center.y).toDouble(), (ahead.x - center.x).toDouble()))
    val locomotive = if (detail) 8.5.dp.toPx() else 2.65.dp.toPx()
    val tall = if (detail) 4.1.dp.toPx() else 1.25.dp.toPx()
    if (selected) {
        drawCircle(color.copy(alpha = .25f), 21.dp.toPx(), center)
        drawCircle(color, 18.dp.toPx(), center, style = Stroke(1.dp.toPx()))
    }
    rotate(if (angle.isFinite()) angle.toFloat() else 0f, center) {
        val left = center.x - locomotive
        val top = center.y - tall
        val corner = CornerRadius(tall * .72f)
        drawRoundRect(if (isEstimated) MapNight else color, Offset(left, top), Size(2 * locomotive, 2 * tall), corner)
        if (isEstimated || detail) {
            drawRoundRect(if (detail) color else color.copy(alpha = .76f),
                Offset(left, top), Size(2 * locomotive, 2 * tall), corner,
                style = Stroke(if (detail) 1.dp.toPx() else .66.dp.toPx()))
        }
        if (detail) {
            drawRoundRect(color, Offset(left - locomotive * 1.5f, top + 1f),
                Size(locomotive * 1.31f, 2 * tall - 2), corner, style = Stroke(1.dp.toPx()))
            drawLine(MapNight, center + Offset(locomotive * .48f, -tall * .55f),
                center + Offset(locomotive * .48f, tall * .55f), 1.dp.toPx())
        }
    }
    if (detail && train.location.motion in listOf(TrainMotion.HOLDING, TrainMotion.STATION_STOP, TrainMotion.ESTIMATED_STOP)) {
        val b = center + Offset(0f, -12.dp.toPx())
        val d = 3.3.dp.toPx()
        if (train.location.motion == TrainMotion.HOLDING) {
            val hourglass = Path().apply {
                moveTo(b.x - d, b.y - d)
                lineTo(b.x + d, b.y - d)
                lineTo(b.x - d, b.y + d)
                lineTo(b.x + d, b.y + d)
                close()
            }
            drawPath(hourglass, HoldAmber)
        } else {
            drawRoundRect(color, b - Offset(d, d), Size(d * 2, d * 2), CornerRadius(d * .34f))
            drawLine(MapNight, b - Offset(d * .5f, 0f), b + Offset(d * .5f, 0f), 1.dp.toPx())
        }
    }
}
