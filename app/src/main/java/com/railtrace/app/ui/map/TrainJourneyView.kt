package com.railtrace.app.ui.map

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.railtrace.app.engine.RouteStop
import com.railtrace.app.journey.PositionSource
import com.railtrace.app.journey.TrainLocation
import com.railtrace.app.journey.TrainMotion
import com.railtrace.app.journey.locateJourney
import com.railtrace.app.ui.theme.RailTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale
import kotlin.math.abs

internal val JourneyMint = Color(0xFF83F0C8)
internal val JourneyInk = Color(0xFF082521)
private val Pale = Color(0xFFBAD0D3)
private enum class JourneyPage(val label: String) { MAP("Map"), STOPS("Stations"), SCENE("3D view") }

@Composable
internal fun TrainJourneyView(
    selected: FollowJourney, fleet: FleetState, reduced: Boolean, visible: Boolean, onOpenTrain: ((String, String?, String?) -> Unit)?,
) {
    val colors = RailTheme.colors
    val journey = selected.journey
    val path = selected.path
    var page by remember(journey) { mutableStateOf(if (path == null) JourneyPage.STOPS else JourneyPage.MAP) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(visible) {
        while (visible && isActive) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val location = locateJourney(journey, path, fleet.currentReport(journey.key.id), fleet.catalogVersion, now)
    val stops = selected.route.stops
    val current = location.stopCode?.let { code ->
        stops.filter { it.code == code && it.hasTime }.minByOrNull { abs(it.distanceKm - (location.km ?: 0.0)) }
    }
    val beforeStart = now < journey.startMs && location.motion == null
    val last = current ?: location.km?.let { km -> stops.lastOrNull { it.hasTime && it.distanceKm <= km } }
    val next = when {
        beforeStart -> stops.firstOrNull { it.hasTime }
        current != null -> stops.firstOrNull { it.seq > current.seq && it.hasTime }
        else -> location.km?.let { km -> stops.firstOrNull { it.hasTime && it.distanceKm > km } }
    }
    val passing = if (current == null && location.km != null && next != null) {
        stops.firstOrNull { !it.hasTime && it.distanceKm > location.km && it.seq < next.seq }
    } else null
    fun platform(stop: RouteStop) = fleet.platformFor(journey, stop, now)?.let { "Platform $it" } ?: "Platform unconfirmed"

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                .background(colors.surface2, RoundedCornerShape(14.dp)).padding(3.dp),
        ) {
            JourneyPage.entries.forEach { option ->
                val active = page == option
                Surface(
                    onClick = { page = option }, modifier = Modifier.weight(1f),
                    enabled = option == JourneyPage.STOPS || path != null,
                    shape = RoundedCornerShape(12.dp), color = if (active) JourneyMint else Color.Transparent,
                    contentColor = if (active) JourneyInk else if (path == null) colors.muted else colors.onBg,
                ) {
                    Box(Modifier.heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                        Text(option.label, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        if (page == JourneyPage.STOPS) {
            val index = stops.indexOfFirst { it == (current ?: last ?: next) }.coerceAtLeast(0)
            val list = rememberLazyListState(initialFirstVisibleItemIndex = index)
            Text(
                "Timetable · IST    /    ${stops.count { it.hasTime }} scheduled stations",
                Modifier.padding(horizontal = 18.dp, vertical = 8.dp), color = colors.muted,
                style = MaterialTheme.typography.labelMedium,
            )
            LazyColumn(Modifier.weight(1f), state = list) {
                itemsIndexed(stops, key = { _, stop -> stop.seq }) { i, stop ->
                    val label = when {
                        stop == current -> "At station"
                        stop == next -> if (beforeStart) "Origin" else "Next stop"
                        stop == last -> "Previous stop"
                        stop == passing -> "Passing next"
                        location.km != null && stop.distanceKm < location.km -> "Behind"
                        else -> null
                    }
                    val times = if (stop.hasTime) {
                        val arrival = stop.schedArr!!
                        val departure = stop.schedDep!!
                        val day = (arrival + selected.route.originDepClockMin) / 1440 + 1
                        val start = journeyTime(journey.startMs + arrival * 60_000L)
                        val end = journeyTime(journey.startMs + departure * 60_000L)
                        "Day $day · " + if (arrival == departure) start else "$start – $end"
                    } else null
                    StationLine(stop, times, label, if (stop.hasTime) platform(stop) else null,
                        stop == next || stop == current, i == 0, i == stops.lastIndex)
                }
            }
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(280.dp)) {
                    if (page == JourneyPage.SCENE && path != null) {
                        JourneyScene(selected, location, reduced, visible)
                    } else {
                        SingleTrainMap(selected, location, reduced, Modifier.fillMaxSize(), ::platform)
                    }
                }
                val source = location.source?.label ?: when {
                    location.motion != null -> location.motion.label
                    beforeStart -> "Scheduled departure"
                    now > journey.endMs -> "Scheduled journey ended"
                    else -> "Position unavailable"
                }
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                        .background(Color(0xFF122A34), RoundedCornerShape(20.dp)).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(source, style = MaterialTheme.typography.labelLarge,
                            color = if (location.source == PositionSource.ESTIMATED) Color(0xFF9BD5FF) else JourneyMint)
                        if (location.source != null && location.motion != null) {
                            val icon = when (location.motion) {
                                TrainMotion.HOLDING -> Icons.Rounded.HourglassTop
                                TrainMotion.STATION_STOP, TrainMotion.ESTIMATED_STOP -> Icons.Rounded.PauseCircleOutline
                                else -> Icons.Rounded.Train
                            }
                            Icon(icon, null, modifier = Modifier.size(16.dp), tint = Pale)
                            Text(location.motion.label, style = MaterialTheme.typography.labelMedium, color = Pale)
                        }
                    }
                    if (last != null || next != null) {
                        val left = last ?: next!!
                        val right = if (beforeStart) stops.lastOrNull { it.hasTime } else if (last == null) null else next
                        val fraction = if (right == null || right.distanceKm <= left.distanceKm || location.km == null) 0f
                            else ((location.km - left.distanceKm) / (right.distanceKm - left.distanceKm)).toFloat().coerceIn(0f, 1f)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            val heading = when {
                                beforeStart -> "From"
                                current != null -> "At station"
                                last == null -> "Next stop"
                                else -> "Previous stop"
                            }
                            StationHeading(heading, left, Modifier.weight(1f))
                            if (right != null) StationHeading(if (beforeStart) "Destination" else "Next stop",
                                right, Modifier.weight(1f), end = true)
                        }
                        if (right != null) ProgressTrack(fraction, location.km != null, reduced)
                        val stop = current ?: next
                        if (stop != null) {
                            val departs = beforeStart || (current != null && next != null)
                            val offset = if (departs) stop.schedDep else stop.schedArr
                            val verb = if (departs) "Dep" else "Arr"
                            val scheduled = journeyTime(journey.startMs + offset!! * 60_000L)
                            Text("Sched. $verb $scheduled IST · ${platform(stop)}", color = Color.White,
                                style = MaterialTheme.typography.bodyMedium)
                        }
                        if (passing != null) Text("Passes ${passing.name} · No stop", color = Pale,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    location.observedMs?.let {
                        Text("Last report ${journeyTime(it)} IST", color = Pale, style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (onOpenTrain != null) TextButton(
                    onClick = { onOpenTrain(journey.key.trainNo, selected.boardingCode, selected.destinationCode) }, modifier = Modifier.padding(start = 10.dp),
                ) {
                    Icon(Icons.Rounded.GpsFixed, null, Modifier.size(17.dp))
                    Text("Track onboard & set alarm", Modifier.padding(start = 7.dp))
                }
            }
        }
    }
}

@Composable
private fun StationHeading(label: String, stop: RouteStop, modifier: Modifier, end: Boolean = false) {
    Column(modifier, horizontalAlignment = if (end) Alignment.End else Alignment.Start) {
        Text(label, color = Pale, style = MaterialTheme.typography.labelMedium)
        Text(stop.name.ifBlank { stop.code }, color = Color.White, style = MaterialTheme.typography.titleLarge,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ProgressTrack(fraction: Float, active: Boolean, reduced: Boolean) {
    val progress by animateFloatAsState(fraction, tween(if (reduced) 0 else 850), label = "Leg progress")
    Canvas(Modifier.fillMaxWidth().height(22.dp)) {
        val margin = 10.dp.toPx()
        val left = Offset(margin, center.y)
        val right = Offset(size.width - margin, center.y)
        val point = Offset(margin + (size.width - margin * 2) * progress, center.y)
        drawLine(Color(0xFF52727F), left, right, 3.dp.toPx(), StrokeCap.Round)
        if (active) drawLine(JourneyMint, left, point, 3.dp.toPx(), StrokeCap.Round)
        drawCircle(Pale, 4.dp.toPx(), left)
        drawCircle(Pale, 4.dp.toPx(), right)
        if (active) {
            drawCircle(JourneyMint.copy(.24f), 10.dp.toPx(), point)
            drawCircle(JourneyMint, 5.dp.toPx(), point)
        }
    }
}

@Composable
private fun StationLine(
    stop: RouteStop, times: String?, label: String?, platform: String?, highlight: Boolean, first: Boolean, last: Boolean,
) {
    val colors = RailTheme.colors
    val accent = if (colors.isDark) JourneyMint else colors.green
    Row(Modifier.fillMaxWidth().background(if (highlight) accent.copy(.08f) else Color.Transparent)
        .height(IntrinsicSize.Min).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.fillMaxHeight().width(24.dp)) {
            drawLine(colors.inkBorder, Offset(center.x, if (first) center.y else 0f),
                Offset(center.x, if (last) center.y else size.height), 2.dp.toPx())
            val radius = if (stop.hasTime) 6.dp.toPx() else 3.dp.toPx()
            drawCircle(if (highlight) accent else colors.muted, radius)
            if (stop.hasTime && !highlight) drawCircle(colors.bg, radius * .55f)
        }
        Column(Modifier.weight(1f).padding(start = 10.dp, top = 11.dp, bottom = 11.dp)) {
            label?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = if (highlight) accent else colors.muted) }
            Text("${stop.name} · ${stop.code}", color = if (stop.hasTime) colors.onBg else colors.muted,
                style = if (stop.hasTime) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium)
            Text(times ?: "Passes through · No stop", style = MaterialTheme.typography.bodySmall, color = colors.blue)
            if (platform != null) Text(platform, style = MaterialTheme.typography.bodySmall, color = colors.muted)
        }
        Text(String.format(Locale.ENGLISH, "%.1f km", stop.distanceKm), style = MaterialTheme.typography.labelMedium,
            color = colors.muted)
    }
}

@Composable
private fun JourneyScene(selected: FollowJourney, location: TrainLocation, reduced: Boolean, visible: Boolean) {
    val path = selected.path ?: return
    val context = LocalContext.current
    val type = selected.journey.service.type
    var recenter by remember { mutableIntStateOf(0) }
    var failed by remember(type) { mutableStateOf(false) }
    val model by produceState<ByteArray?>(null, type) {
        try {
            value = withContext(Dispatchers.IO) {
                context.assets.open("trains/${trainAsset(type)}.glb").use { it.readBytes() }
            }
        } catch (_: IOException) {
            failed = true
        }
    }
    Box(Modifier.fillMaxSize().background(JourneyInk), contentAlignment = Alignment.Center) {
        val bytes = model
        when {
            failed -> Text("3D preview unavailable", color = Color.White)
            bytes == null -> CircularProgressIndicator(color = JourneyMint)
            else -> {
                TrainScene(bytes, path, location.km ?: path.firstKm, location.motion, recenter, reduced, visible,
                    modifier = Modifier.fillMaxSize(), stations = selected.route.stops)
                Text(if (location.km == null) "3D preview" else "Drag to rotate · Pinch to zoom",
                    Modifier.align(Alignment.BottomStart).padding(10.dp).background(JourneyInk.copy(.85f), CircleShape)
                        .padding(horizontal = 12.dp, vertical = 6.dp), color = Color.White, style = MaterialTheme.typography.labelMedium)
                IconButton(onClick = { recenter++ }, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                    .background(JourneyInk.copy(.85f), CircleShape)) {
                    Icon(Icons.Rounded.GpsFixed, "Center train", tint = Color.White)
                }
            }
        }
    }
}
