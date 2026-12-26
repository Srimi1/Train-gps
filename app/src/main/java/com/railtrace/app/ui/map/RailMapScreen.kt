package com.railtrace.app.ui.map

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.viewmodel.compose.viewModel
import com.railtrace.app.journey.PositionSource
import com.railtrace.app.journey.RailNetwork
import com.railtrace.app.journey.ScheduledJourney
import com.railtrace.app.journey.TicketJourney
import com.railtrace.app.journey.TicketSearch
import com.railtrace.app.journey.TrainLocation
import com.railtrace.app.journey.TrainMotion
import com.railtrace.app.journey.locateJourney
import com.railtrace.app.ui.components.RailTraceMark
import com.railtrace.app.ui.components.rememberReducedMotion
import com.railtrace.app.ui.theme.RailTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class MapPage { EARTH, INDIA, ROUTE, FOLLOW }
private val SheetBackground = Color(0xFF142331)
private val TextBright = Color(0xFFF1F6F8)
private val TextMuted = Color(0xFFADC4D3)
private val Ist = RailNetwork.IndianRailways.zone
private val DateLabel = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)
private val TimeLabel = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH).withZone(Ist)
private fun time(ms: Long): String = TimeLabel.format(Instant.ofEpochMilli(ms))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RailMapScreen(initialTrain: String? = null, onBack: (() -> Unit)? = null) {
    val vm: RailMapViewModel = viewModel()
    val fleet by vm.fleet.collectAsStateWithLifecycle()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val resumed = lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    val reduced = rememberReducedMotion()
    val colors = RailTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf(MapPage.EARTH) }
    var camera by remember { mutableStateOf(EarthCamera.Earth) }
    var selection by remember { mutableStateOf<FollowJourney?>(null) }
    var travel by remember { mutableIntStateOf(0) }
    var transitioning by remember { mutableStateOf(false) }
    var find by remember { mutableStateOf(initialTrain != null) }
    var showViewer by remember { mutableStateOf(false) }
    var stops by remember { mutableStateOf(false) }
    var matches by remember { mutableStateOf<List<MapTrain>>(emptyList()) }
    var recenter by remember { mutableIntStateOf(0) }
    var clock by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val frameTime = remember { mutableLongStateOf(System.currentTimeMillis()) }
    val frame = remember { mutableStateOf(FleetFrame()) }
    val latestFleet by rememberUpdatedState(fleet)
    val selected = selection
    val path = selected?.path
    val routePoints = remember(path) { path?.points.orEmpty() }
    val location = if (selected != null) locateJourney(
        selected.journey, path, fleet.currentReport(selected.journey.key.id), fleet.catalogVersion, clock,
    ) else null
    val usingScene = selected != null && page == MapPage.FOLLOW && path != null
    val model = androidx.compose.runtime.produceState<ByteArray?>(initialValue = null, usingScene, selected?.journey?.service?.type) {
        value = if (usingScene) withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open("trains/${trainAsset(selected.journey.service.type)}.glb").use { it.readBytes() }
            }.getOrNull()
        } else null
    }.value

    LaunchedEffect(resumed) {
        if (resumed) vm.start() else vm.stop()
    }
    androidx.compose.runtime.DisposableEffect(vm) { onDispose { vm.stop() } }
    LaunchedEffect(resumed, reduced, page, fleet.journeys.isEmpty()) {
        if (!resumed) return@LaunchedEffect
        while (isActive) {
            val now = System.currentTimeMillis()
            clock = now
            if (page != MapPage.EARTH && page != MapPage.FOLLOW) {
                frame.value = withContext(Dispatchers.Default) { latestFleet.frame(now, !reduced) }
            }
            delay(950L)
        }
    }
    LaunchedEffect(resumed, reduced, page) {
        if (!resumed || reduced || page == MapPage.EARTH || page == MapPage.FOLLOW) return@LaunchedEffect
        var last = 0L
        while (isActive) {
            withFrameMillis { at ->
                if (at - last >= 30) {
                    frameTime.longValue = System.currentTimeMillis()
                    last = at
                }
            }
        }
    }

    suspend fun fly(destination: EarthCamera, duration: Int) {
        if (reduced || duration <= 0) {
            camera = destination
            return
        }
        val first = camera
        var longitudeDelta = destination.longitude - first.longitude
        if (longitudeDelta > 180f) longitudeDelta -= 360f
        if (longitudeDelta < -180f) longitudeDelta += 360f
        animate(0f, 1f, animationSpec = tween(duration, easing = FastOutSlowInEasing)) { t, _ ->
            camera = EarthCamera(
                first.latitude + (destination.latitude - first.latitude) * t,
                first.longitude + longitudeDelta * t,
                first.zoom + (destination.zoom - first.zoom) * t,
            )
        }
    }

    // A request ID cancels the current flight as soon as a user chooses a different view.
    var flight by remember { mutableStateOf<MapPage?>(null) }
    LaunchedEffect(flight, travel) {
        val destination = flight ?: return@LaunchedEffect
        transitioning = true
        try {
            when (destination) {
                MapPage.EARTH -> {
                    page = MapPage.EARTH
                    fly(EarthCamera.Earth, 650)
                }
                MapPage.INDIA -> {
                    page = MapPage.INDIA
                    fly(EarthCamera.India, 760)
                }
                MapPage.ROUTE -> {
                    page = MapPage.ROUTE
                    fly(EarthCamera.fit(routePoints), 620)
                }
                MapPage.FOLLOW -> {
                    val journey = selection ?: return@LaunchedEffect
                    if (reduced) {
                        page = if (journey.path == null) MapPage.ROUTE else MapPage.FOLLOW
                        camera = EarthCamera.fit(routePoints)
                    } else {
                        if (page == MapPage.EARTH) {
                            page = MapPage.INDIA
                            fly(EarthCamera.India, 670)
                        }
                        page = MapPage.ROUTE
                        fly(EarthCamera.fit(routePoints), 550)
                        val now = System.currentTimeMillis()
                        val point = locateJourney(
                            journey.journey, journey.path, latestFleet.currentReport(journey.journey.key.id),
                            latestFleet.catalogVersion, now,
                        ).point ?: routePoints.firstOrNull()?.let {
                            com.railtrace.app.journey.MapPosition(it.lat, it.lng, 0.0)
                        }
                        if (point != null) {
                            delay(180L)
                            fly(EarthCamera(point.lat.toFloat(), point.lng.toFloat(), maxOf(16f, camera.zoom)), 620)
                            page = MapPage.FOLLOW
                        }
                    }
                }
            }
        } finally {
            transitioning = false
        }
    }
    fun go(to: MapPage) { flight = to; travel++ }
    fun choose(journey: ScheduledJourney, found: FindResult? = null) {
        find = false
        matches = emptyList()
        scope.launch {
            val loaded = vm.follow(journey, found?.route)
            ensureActive()
            if (loaded != null) {
                selection = loaded
                go(MapPage.FOLLOW)
            }
        }
    }

    Column(
        Modifier.fillMaxSize().background(colors.bg),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 6.dp, bottom = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RailTraceMark(size = 30.dp, livePulse = false)
            Column(Modifier.weight(1f)) {
                Text("RailTrace", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = colors.onBg)
                Text("Rail map", style = MaterialTheme.typography.labelMedium, color = colors.muted)
            }
            if (vm.privatePilot) IconButton(onClick = { showViewer = true }) {
                Icon(Icons.Rounded.VpnKey, "Pilot viewer access", tint = colors.onBg)
            }
            IconButton(onClick = { find = true }) { Icon(Icons.Rounded.Search, "Find a train", tint = colors.onBg) }
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.Rounded.Close, "Close map", tint = colors.onBg) }
        }
        Box(Modifier.fillMaxWidth().weight(1f).background(Color(0xFF080F1A))) {
            if (usingScene && model != null) {
                TrainScene(
                    model, path, location?.km ?: path.firstKm, location?.motion,
                    recenter, reduced, visible = !find && !stops && matches.isEmpty(),
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                EarthMap(
                    land = fleet.land,
                    camera = camera,
                    trains = { frame.value },
                    moment = { frameTime.longValue },
                    network = fleet.network,
                    route = if (page == MapPage.ROUTE || page == MapPage.FOLLOW) routePoints else emptyList(),
                    selectedId = selected?.journey?.key?.id,
                    onCameraGesture = {
                        flight = null
                        camera = it
                        if (page == MapPage.EARTH && it.zoom > .69f) page = MapPage.INDIA
                    },
                    onTrainsTapped = { nearby ->
                        if (nearby.size == 1) choose(nearby.first().journey) else matches = nearby
                    },
                    onIndiaTapped = { go(MapPage.INDIA) },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Row(
                Modifier.align(Alignment.TopStart).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xCF080F1A), Color.Transparent)))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                MapControl("Earth", Icons.Rounded.Language, page == MapPage.EARTH) { go(MapPage.EARTH) }
                MapControl("India", Icons.Rounded.Map, page == MapPage.INDIA) { go(MapPage.INDIA) }
                if (selected != null) {
                    MapControl("Route", Icons.Rounded.Train, page == MapPage.ROUTE) { go(MapPage.ROUTE) }
                    if (path != null) MapControl("3D", Icons.Rounded.ViewInAr, page == MapPage.FOLLOW) {
                        if (page == MapPage.FOLLOW) recenter++ else go(MapPage.FOLLOW)
                    }
                }
            }
            if (fleet.loading || transitioning || (usingScene && model == null)) {
                CircularProgressIndicator(
                    Modifier.align(Alignment.Center).size(26.dp), color = LiveMint, strokeWidth = 2.dp,
                )
            }
            if (page == MapPage.EARTH && selected == null) {
                Column(
                    Modifier.align(Alignment.BottomStart).padding(18.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Indian Railways", color = TextBright, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Passenger trains across India", color = TextMuted, style = MaterialTheme.typography.bodyMedium)
                    Button(
                        onClick = { go(MapPage.INDIA) },
                        colors = ButtonDefaults.buttonColors(containerColor = LiveMint, contentColor = Color(0xFF07211A)),
                    ) { Text("Explore India") }
                }
            }
            if (page == MapPage.INDIA && selected == null) {
                val counts = frame.value
                Column(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE7080F1A))))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val shown = counts.trains.size
                    Text(
                        if (fleet.error) "Train catalog unavailable" else "$shown trains on the map",
                        color = TextBright, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        val liveText = if (counts.simulated > 0) "● ${counts.simulated} Simulated live" else "● ${counts.live} Live"
                        Text(liveText, color = LiveMint, style = MaterialTheme.typography.labelMedium)
                        Text("◇ ${(shown - counts.live - counts.simulated).coerceAtLeast(0)} Estimated",
                            color = EstimateBlue, style = MaterialTheme.typography.labelMedium)
                    }
                    val coverage = when {
                        fleet.error -> "Reopen the map to retry."
                        fleet.feedStatus == "not_enrolled" -> "Pilot feed unavailable. Check your viewer code and pilot hours."
                        vm.privatePilot && fleet.feedStatus == "viewer_required" -> "Use Pilot viewer access to open a private feed."
                        counts.unavailable > 0 -> "${counts.unavailable} active schedules without a usable position"
                        fleet.feedStatus != "ok" && counts.live == 0 -> "Waiting for a live feed. Times come from the timetable."
                        else -> "Tap a train or search by number"
                    }
                    Text(coverage, color = TextMuted, style = MaterialTheme.typography.labelSmall)
                }
            }
            if (usingScene) {
                Text(
                    if (location?.point == null) "3D preview" else "Drag to rotate · Pinch to zoom",
                    Modifier.align(Alignment.BottomCenter).padding(10.dp)
                        .background(Color(0xDD142331), RoundedCornerShape(20.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelSmall, color = TextMuted,
                )
            }
        }
        if (selected != null) {
            JourneyCard(
                selected, location, clock, onStops = { stops = true },
                onClear = { selection = null; go(MapPage.INDIA) },
                onFollow = { if (usingScene) recenter++ else go(MapPage.FOLLOW) },
            )
        } else {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Indian Railways", Modifier.weight(1f), color = colors.muted, style = MaterialTheme.typography.labelLarge)
                TextButton(onClick = { find = true }) {
                    Icon(Icons.Rounded.Search, null, Modifier.size(16.dp))
                    Text("Find a train", Modifier.padding(start = 7.dp))
                }
            }
        }
    }
    if (showViewer) {
        var code by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showViewer = false },
            title = { Text("Pilot viewer access") },
            text = {
                OutlinedTextField(
                    code, { code = it.trim().take(36) }, singleLine = true,
                    label = { Text("Viewer code") },
                    visualTransformation = PasswordVisualTransformation(),
                    supportingText = { Text("Use the code for this private pilot. Viewing works without location permission.") },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = code.length == 36 && runCatching { java.util.UUID.fromString(code) }.isSuccess,
                    onClick = { vm.setViewerCode(code); showViewer = false },
                ) { Text("Open pilot feed") }
            },
            dismissButton = {
                TextButton(onClick = { vm.setViewerCode(null); showViewer = false }) { Text("Close pilot feed") }
            },
        )
    }
    if (find) {
        FindJourneySheet(vm, initialTrain, onDismiss = { find = false }, onChoose = ::choose)
    }
    if (matches.isNotEmpty()) {
        ModalBottomSheet(onDismissRequest = { matches = emptyList() }) {
            Text("Trains here", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
            LazyColumn(Modifier.fillMaxHeight(.62f)) {
                items(matches, key = { it.journey.key.id }) { match ->
                    val service = match.journey.service
                    JourneyChoice(
                        title = "${service.trainNo} · ${service.name}",
                        detail = "${service.fromCode} → ${service.toCode}  ·  ${match.location.source?.label.orEmpty()}",
                    ) { choose(match.journey) }
                }
            }
        }
    }
    if (stops && selected != null) {
        ModalBottomSheet(onDismissRequest = { stops = false }) {
            Text("Route stops", Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
                style = MaterialTheme.typography.titleLarge)
            val scheduledStops = remember(selected.route) { selected.route.stops.filter { it.hasTime } }
            LazyColumn(Modifier.fillMaxHeight(.71f)) {
                items(scheduledStops, key = { it.seq }) { stop ->
                    val scheduled = "${time(selected.journey.startMs + stop.schedArr!! * 60_000L)} IST"
                    val state = when {
                        stop.code == location?.stopCode -> location.motion?.label.orEmpty()
                        (location?.km ?: -1.0) > stop.distanceKm -> "Behind current position"
                        else -> "Scheduled"
                    }
                    Row(Modifier.padding(horizontal = 20.dp, vertical = 11.dp).fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text("${stop.name} · ${stop.code}", fontWeight = FontWeight.SemiBold)
                            Text(state, style = MaterialTheme.typography.labelMedium)
                        }
                        Text(scheduled, style = MaterialTheme.typography.labelMedium)
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 20.dp))
                }
            }
        }
    }
}

@Composable
private fun MapControl(
    text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, chosen: Boolean, select: () -> Unit,
) {
    Surface(
        onClick = select,
        shape = RoundedCornerShape(20.dp),
        color = if (chosen) Color(0xFFDEF4ED) else Color(0xEA192C39),
        contentColor = if (chosen) Color(0xFF15382F) else TextBright,
    ) {
        Row(
            Modifier.heightIn(min = 43.dp).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(icon, null, Modifier.size(15.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun JourneyCard(
    follow: FollowJourney,
    location: TrainLocation?,
    now: Long,
    onStops: () -> Unit,
    onClear: () -> Unit,
    onFollow: () -> Unit,
) {
    val trip = follow.journey
    val service = trip.service
    val upcoming = now < trip.startMs
    val color = when (location?.source) {
        PositionSource.COMMUNITY, PositionSource.RAILWAY, PositionSource.SIMULATED -> LiveMint
        PositionSource.ESTIMATED -> EstimateBlue
        else -> TextMuted
    }
    val stop = when (location?.motion) {
        TrainMotion.HOLDING -> Icons.Rounded.HourglassTop
        TrainMotion.STATION_STOP, TrainMotion.ESTIMATED_STOP -> Icons.Rounded.Train
        TrainMotion.STOPPED_UNKNOWN -> Icons.Rounded.PauseCircleOutline
        else -> null
    }
    val previous = follow.route.stops.lastOrNull { it.hasTime && it.distanceKm <= (location?.km ?: -1.0) }
    val next = follow.route.stops.firstOrNull { it.hasTime && it.distanceKm > (location?.km ?: -1.0) }
    Surface(color = SheetBackground, contentColor = TextBright) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 7.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${service.trainNo} · ${service.name}", maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "${service.fromCode} → ${service.toCode}  ·  Origin ${trip.key.originDate.format(DateLabel)}",
                        color = TextMuted, style = MaterialTheme.typography.labelMedium,
                    )
                }
                IconButton(onClick = onClear) { Icon(Icons.Rounded.Close, "Close selected train") }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) {
                val source = location?.source
                val label = source?.label ?: when (location?.motion) {
                    TrainMotion.CANCELLED, TrainMotion.DIVERTED -> location.motion.label
                    else -> if (upcoming) "Scheduled · ${time(trip.startMs)} IST" else "Location unavailable"
                }
                Text(label, color = color, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                if (stop != null) {
                    Icon(stop, null, tint = if (location?.motion == TrainMotion.HOLDING) HoldAmber else color,
                        modifier = Modifier.size(17.dp))
                    Text(location?.motion?.label.orEmpty(), style = MaterialTheme.typography.labelMedium)
                }
            }
            val info = buildList {
                if (location?.stopCode != null) add("At ${location.stopCode}")
                else if (previous != null && next != null) add("${previous.code} → ${next.code}")
                location?.observedMs?.let { add("Update ${time(it)} IST") }
            }.joinToString("  ·  ")
            if (info.isNotBlank()) Text(info, Modifier.padding(top = 3.dp), color = TextMuted, style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onStops, colors = ButtonDefaults.textButtonColors(contentColor = TextBright)) {
                    Text("Route stops")
                }
                if (follow.path != null) TextButton(
                    onClick = onFollow, colors = ButtonDefaults.textButtonColors(contentColor = LiveMint),
                ) {
                    Icon(Icons.Rounded.GpsFixed, null, Modifier.size(16.dp))
                    Text("Center train", Modifier.padding(start = 7.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FindJourneySheet(
    vm: RailMapViewModel,
    initialTrain: String?,
    onDismiss: () -> Unit,
    onChoose: (ScheduledJourney, FindResult) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var useTicket by remember { mutableStateOf(false) }
    var number by remember { mutableStateOf(initialTrain.orEmpty()) }
    var date by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<FindResult?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var detected by remember { mutableStateOf<TicketJourney?>(null) }
    fun clear() { result = null; error = null; detected = null }
    fun search() {
        val ticket = if (useTicket) TicketSearch.parse(text) else null
        val train = ticket?.trainNo ?: TicketSearch.normalizeDigits(number.trim())
        val parsedDate = if (ticket == null && date.isNotBlank()) TicketSearch.parseDate(date) else null
        clear()
        if (useTicket && ticket == null) {
            error = "Could not read the train number and date. Paste the ticket text or use train number."
            return
        }
        if (!Regex("[0-9]{5}").matches(train)) {
            error = "Enter a 5-digit train number."
            return
        }
        if (!useTicket && date.isNotBlank() && parsedDate == null) {
            error = "Enter a date like 26-12-2026."
            return
        }
        focus.clearFocus()
        keyboard?.hide()
        loading = true
        scope.launch {
            val found = try {
                vm.find(train, parsedDate, ticket)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                loading = false
                error = "The timetable could not be opened. Try again."
                return@launch
            }
            text = ""
            detected = ticket
            result = found
            error = when {
                found == null -> "Train $train is missing from this timetable."
                found.choices.isEmpty() -> "No trip matches this date and boarding station."
                else -> null
            }
            loading = false
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(.84f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Text("Find a train", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            if (result?.choices.isNullOrEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!useTicket, { useTicket = false; clear() }, { Text("Train number") }, enabled = !loading)
                    FilterChip(useTicket, { useTicket = true; clear() }, { Text("Ticket text") }, enabled = !loading)
                }
                if (useTicket) {
                    OutlinedTextField(text, { text = it.take(8_000); clear() }, Modifier.fillMaxWidth(),
                        label = { Text("Ticket text") }, minLines = 3, maxLines = 5, enabled = !loading,
                        supportingText = { Text("The app reads your train number and date on this device.") })
                    TextButton(enabled = !loading, onClick = {
                        val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        text = clip.primaryClip?.getItemAt(0)?.text?.toString()?.take(8_000).orEmpty()
                        clear()
                    }) {
                        Icon(Icons.Rounded.ContentPaste, null, Modifier.size(16.dp))
                        Text("Paste ticket", Modifier.padding(start = 7.dp))
                    }
                } else {
                    OutlinedTextField(number, { number = TicketSearch.normalizeDigits(it).filter(Char::isDigit).take(5); clear() },
                        Modifier.fillMaxWidth(), singleLine = true, label = { Text("Train number") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), enabled = !loading,
                        placeholder = { Text("15126") })
                    OutlinedTextField(date, { date = it.take(20); clear() }, Modifier.fillMaxWidth(),
                        label = { Text("Origin date (optional)") }, placeholder = { Text("DD-MM-YYYY") },
                        enabled = !loading, singleLine = true)
                }
                Button(onClick = ::search, enabled = !loading) {
                    Text(if (loading) "Finding train…" else if (useTicket) "Read ticket" else "Find journey")
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            }
            val found = result
            if (found != null && found.choices.isNotEmpty()) {
                HorizontalDivider()
                Text("${found.service.trainNo} · ${found.service.name}", fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall)
                detected?.let { receipt ->
                    Text("Boarding date ${receipt.date.format(DateLabel)}${receipt.boardingCode?.let { " · $it" }.orEmpty()}",
                        style = MaterialTheme.typography.bodySmall)
                }
                for (choice in found.choices) {
                    JourneyChoice(
                        title = "Origin departure · ${choice.key.originDate.format(DateLabel)}",
                        detail = "${found.service.fromCode} → ${found.service.toCode}  ·  ${time(choice.startMs)} IST",
                    ) { onChoose(choice, found) }
                }
                TextButton(onClick = ::clear) { Text("Edit search") }
            }
        }
    }
}

@Composable
private fun JourneyChoice(title: String, detail: String, select: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = select).padding(vertical = 13.dp, horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            Text(detail, style = MaterialTheme.typography.labelMedium)
        }
        Text("Follow", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
    }
}
