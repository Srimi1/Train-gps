package com.railtrace.app.ui.screens

import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.airbnb.lottie.compose.LottieConstants
import com.railtrace.app.R
import com.railtrace.app.data.Settings
import com.railtrace.app.engine.RideSnapshot
import com.railtrace.app.engine.RouteStop
import com.railtrace.app.engine.TrackStatus
import com.railtrace.app.engine.WakeUpAlarm
import com.railtrace.app.tracking.ActiveRide
import com.railtrace.app.tracking.RideText
import com.railtrace.app.tracking.TrackingController
import com.railtrace.app.ui.AppViewModel
import com.railtrace.app.ui.Fmt
import com.railtrace.app.ui.components.EmptyHint
import com.railtrace.app.ui.components.InstrumentCard
import com.railtrace.app.ui.components.MonochromeTrainSchematic
import com.railtrace.app.ui.components.OfflineRouteMapCanvas
import com.railtrace.app.ui.components.Panel
import com.railtrace.app.ui.components.Pill
import com.railtrace.app.ui.components.PulsingDot
import com.railtrace.app.ui.components.RailLottieAnimation
import com.railtrace.app.ui.components.ScreenHeader
import com.railtrace.app.ui.components.SegmentedToggle
import com.railtrace.app.ui.components.StatusPill
import com.railtrace.app.ui.delayColor
import com.railtrace.app.ui.theme.RailTheme
import com.railtrace.app.ui.theme.tabular
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun LiveRideScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onFindTrain: () -> Unit,
    showMsg: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val colors = RailTheme.colors
    val scope = rememberCoroutineScope()

    val active by TrackingController.active.collectAsStateWithLifecycle()
    val snapshot by TrackingController.snapshot.collectAsStateWithLifecycle()
    val wakeUpAlarm by TrackingController.wakeUpAlarm.collectAsStateWithLifecycle()
    val keepScreenOn by vm.keepScreenOn.collectAsStateWithLifecycle()

    DisposableEffect(keepScreenOn, ctx) {
        val window = (ctx as? Activity)?.window
        if (keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    var uiClockMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            uiClockMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val ride = active
    val snap = snapshot
    if (ride == null) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(title = "Live ride", onBack = onBack)
            EmptyHint("No ride is being tracked right now.")
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Button(onClick = onFindTrain, shape = RoundedCornerShape(16.dp)) {
                    Text("Find a train")
                }
            }
        }
        return
    }

    var tab by rememberSaveable { mutableIntStateOf(0) } // 0 = Timeline, 1 = 2D Vector Map
    var showAllPassed by rememberSaveable { mutableStateOf(false) }
    var actionStopIdx by remember { mutableStateOf<Int?>(null) }
    var showCorrectionSheet by remember { mutableStateOf(false) }
    var showEndDialog by remember { mutableStateOf(false) }

    val stops = ride.route.stops
    val curIdx = (snap?.currentStopIdx ?: ride.boardStopIdx).coerceIn(0, stops.lastIndex)
    val nextIdx = snap?.nextStopIdx
    val nextStop = nextIdx?.let { stops.getOrNull(it) }
    val alarm = wakeUpAlarm

    val listState = rememberLazyListState()
    val timedStops = remember(stops) { stops.mapIndexedNotNull { idx, st -> if (st.hasTime) idx to st else null } }
    val numPassed = timedStops.count { it.first < curIdx }
    val collapsedCount = if (!showAllPassed && numPassed > 2) numPassed - 1 else 0
    val visibleStops = remember(timedStops, collapsedCount) { timedStops.drop(collapsedCount) }

    var didInitialScroll by remember(ride.rideId) { mutableStateOf(false) }
    LaunchedEffect(ride.rideId, curIdx) {
        if (!didInitialScroll) {
            didInitialScroll = true
            val targetItem = (numPassed - collapsedCount + 1).coerceAtLeast(0)
            listState.scrollToItem(targetItem)
        }
    }

    val trainListItemIndex = remember(numPassed, collapsedCount) {
        (numPassed - collapsedCount + 2).coerceAtLeast(1)
    }
    val showCenterFab by remember(trainListItemIndex) {
        derivedStateOf {
            val visible = listState.layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) false
            else visible.none { it.index == trainListItemIndex || it.index == trainListItemIndex - 1 }
        }
    }

    Column(Modifier.fillMaxSize()) {
        // Compact Instrument Top App Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = colors.onBg)
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        ride.trainNo,
                        style = MaterialTheme.typography.titleMedium.tabular().copy(fontFamily = FontFamily.Monospace),
                        color = colors.onBg,
                        fontWeight = FontWeight.Bold,
                    )
                    StatusPill(snap)
                }
                Text(
                    ride.route.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = {
                    val target = alarm?.stopIdx ?: nextIdx ?: stops.lastIndex
                    actionStopIdx = target
                },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = if (alarm != null) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone,
                    contentDescription = "Wake-up alarm",
                    tint = if (alarm != null) colors.onBg else colors.muted,
                )
            }
            IconButton(
                onClick = { showEndDialog = true },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(Icons.Rounded.StopCircle, contentDescription = "End ride", tint = colors.red)
            }
        }

        // Clean 2-Way View Switcher (Timeline | 2D Vector Map)
        Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            SegmentedToggle(
                options = listOf("Timeline", "2D Vector Map"),
                selectedIndex = tab.coerceIn(0, 1),
                onSelect = { tab = it },
                icons = listOf(Icons.Rounded.Route, Icons.Rounded.Map),
            )
        }

        // Active Wake-Up Alarm Banner
        if (alarm != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(14.dp),
                color = if (alarm.triggered) colors.red.copy(alpha = 0.14f) else colors.amberContainer,
                border = BorderStroke(1.dp, if (alarm.triggered) colors.red else colors.amber.copy(alpha = 0.6f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = if (alarm.triggered) colors.red else colors.amber,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (alarm.triggered) {
                            "Wake-up alarm triggered: approaching ${alarm.stationName} (${alarm.stationCode})"
                        } else {
                            if (alarm.leadKm == 0.0 && alarm.leadMin == 1)
                                "Alarm on · 1 min before ${alarm.stationName} (${alarm.stationCode}) · Estimated"
                            else "Alarm armed for ${alarm.stationName} (${alarm.stationCode}) · ${alarm.leadKm.roundToInt()} km / ${alarm.leadMin}m before"
                        },
                        style = MaterialTheme.typography.labelMedium.tabular(),
                        color = colors.onBg,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            vm.clearWakeUpAlarm()
                            showMsg("Wake-up alarm cleared")
                        },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(Icons.Rounded.NotificationsOff, contentDescription = "Clear alarm", tint = colors.muted)
                    }
                }
            }
        }

        when (tab) {
            0 -> {
                // Interactive Vertical Railway Timeline Tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 84.dp),
                    ) {
                        item(key = "hero") {
                            LiveTelemetryHeroCard(ride = ride, snap = snap, uiClockMs = uiClockMs)
                            Spacer(Modifier.height(12.dp))
                        }

                        if (com.railtrace.app.tracking.CommunitySharing.available) {
                            item(key = "community-gps") {
                                CommunitySharingPanel(ride)
                                Spacer(Modifier.height(12.dp))
                            }
                        }
                        if (numPassed > 2) {
                            item(key = "collapse-passed") {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { showAllPassed = !showAllPassed },
                                    shape = RoundedCornerShape(12.dp),
                                    color = colors.surface2,
                                    border = BorderStroke(1.dp, colors.outline),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                    ) {
                                        Icon(
                                            imageVector = if (showAllPassed) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            contentDescription = null,
                                            tint = colors.muted,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            if (showAllPassed) "Hide earlier passed stops ($numPassed)"
                                            else "Show $collapsedCount earlier passed stop${if (collapsedCount == 1) "" else "s"}",
                                            style = MaterialTheme.typography.labelMedium.tabular(),
                                            color = colors.muted,
                                        )
                                    }
                                }
                            }
                        }

                        itemsIndexed(visibleStops, key = { _, pair -> "${pair.first}-${pair.second.code}" }) { _, (origIdx, stop) ->
                            val isPassed = origIdx <= (snap?.lastStationIdx ?: ride.boardStopIdx)
                            val isNext = origIdx == nextIdx
                            val isAlarmStop = alarm?.stopIdx == origIdx
                            val delay = snap?.delayMin ?: 0

                            LiveTimelineStopRow(
                                stop = stop,
                                originDepClockMin = ride.route.originDepClockMin,
                                delayMin = delay,
                                isFirst = origIdx == 0,
                                isLast = origIdx == stops.lastIndex,
                                isPassed = isPassed,
                                isNext = isNext,
                                isAlarmArmed = isAlarmStop,
                                onClick = { actionStopIdx = origIdx },
                            )

                            if (origIdx == curIdx && nextStop != null && !snap.arrived) {
                                val segStart = stop.distanceKm
                                val segEnd = nextStop.distanceKm
                                val rawRatio = if (segEnd > segStart) {
                                    ((snap.progressKm - segStart) / (segEnd - segStart)).coerceIn(0.0, 1.0).toFloat()
                                } else 0.5f
                                val animRatio by animateFloatAsState(
                                    targetValue = rawRatio,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow,
                                    ),
                                    label = "trainMarkerRatio",
                                )
                                ProportionalTrainMarkerRow(
                                    progressKm = snap.progressKm,
                                    speedKmh = snap.speedKmh,
                                    segFraction = animRatio,
                                    estimated = snap.estimated,
                                )
                            }
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = showCenterFab,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(16.dp),
                    ) {
                        ExtendedFloatingActionButton(
                            onClick = {
                                scope.launch {
                                    listState.animateScrollToItem((trainListItemIndex - 1).coerceAtLeast(0))
                                }
                            },
                            containerColor = colors.amber,
                            contentColor = colors.onAmber,
                            icon = { Icon(Icons.Rounded.MyLocation, contentDescription = null) },
                            text = { Text("Center on Train", style = MaterialTheme.typography.labelLarge) },
                        )
                    }
                }
            }

            else -> {
                // 100% Offline 2D Vector Route Map Tab
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OfflineRouteMapCanvas(
                        route = ride.route,
                        snapshot = snap,
                        wakeUpAlarm = alarm,
                        onSelectStopAction = { idx -> actionStopIdx = idx },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                    CompactMapTelemetryFooter(ride = ride, snap = snap, uiClockMs = uiClockMs)
                }
            }
        }

        // Sticky Bottom Position Correction Action Bar
        Surface(
            color = colors.surface1,
            border = BorderStroke(1.dp, colors.outline),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (nextStop != null && snap.status != TrackStatus.ARRIVED) {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            vm.manualAnchor(nextIdx)
                            showMsg("Anchored at ${nextStop.name} (${nextStop.code})")
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reached ${nextStop.code}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                OutlinedButton(
                    onClick = { showCorrectionSheet = true },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, colors.outline),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                ) {
                    Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Correct Position", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    val sheetStopIdx = actionStopIdx
    if (sheetStopIdx != null) {
        val st = stops.getOrNull(sheetStopIdx)
        if (st != null) {
            StopActionBottomSheet(
                stopIdx = sheetStopIdx,
                stop = st,
                originDepClockMin = ride.route.originDepClockMin,
                delayMin = snap?.delayMin ?: 0,
                currentAlarm = alarm,
                defaultLeadKm = Settings(ctx).defaultAlarmLeadKm,
                defaultLeadMin = Settings(ctx).defaultAlarmLeadMin,
                onDismiss = { actionStopIdx = null },
                onSetAlarm = { leadKm, leadMin ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    actionStopIdx = null
                    when {
                        !st.hasTime || sheetStopIdx <= (snap?.lastStationIdx ?: ride.boardStopIdx) ->
                            showMsg("Choose a scheduled stop ahead.")
                        !TrackingController.canNotifyAlarm(ctx) ->
                            showMsg("Enable station alarm notifications in Android settings first.")
                        else -> {
                            vm.setWakeUpAlarm(sheetStopIdx, leadKm.toDouble(), leadMin)
                            showMsg("Wake-up alarm set for ${st.name} (${st.code})")
                        }
                    }
                },
                onClearAlarm = {
                    vm.clearWakeUpAlarm()
                    actionStopIdx = null
                    showMsg("Wake-up alarm cleared")
                },
                onAnchorHere = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    vm.manualAnchor(sheetStopIdx)
                    actionStopIdx = null
                    showMsg("Anchored train at ${st.name} (${st.code})")
                },
            )
        }
    }

    if (showCorrectionSheet) {
        PositionCorrectionSheet(
            stops = stops,
            currentIdx = curIdx,
            onDismiss = { showCorrectionSheet = false },
            onSelectStop = { idx ->
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                vm.manualAnchor(idx)
                showCorrectionSheet = false
                showMsg("Anchored train at ${stops[idx].name} (${stops[idx].code})")
            },
        )
    }

    if (showEndDialog) {
        val stopsCrossed = (curIdx - ride.boardStopIdx).coerceAtLeast(0)
        val distCovered = ((snap?.progressKm ?: 0.0) - stops[ride.boardStopIdx].distanceKm).coerceAtLeast(0.0)
        AlertDialog(
            onDismissRequest = { showEndDialog = false },
            containerColor = colors.surface1,
            titleContentColor = colors.onBg,
            textContentColor = colors.muted,
            shape = RoundedCornerShape(24.dp),
            title = { Text("End live tracking?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "${ride.trainNo} · ${ride.route.name}",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onBg,
                    )
                    Text(
                        "Duration: ${Fmt.rideDuration(ride.startedAt, uiClockMs)} · Stops crossed: $stopsCrossed · Covered: ${Fmt.km(distCovered)}",
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = colors.muted,
                    )
                    Text(
                        "Your ride log and recorded station crossings will be saved in History.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showEndDialog = false
                        vm.stopRide()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.red, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("End Ride")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEndDialog = false }) {
                    Text("Keep Tracking", color = colors.onBg)
                }
            },
        )
    }
}

@Composable
private fun LiveTelemetryHeroCard(
    ride: ActiveRide,
    snap: RideSnapshot?,
    uiClockMs: Long,
) {
    val colors = RailTheme.colors
    val stops = ride.route.stops
    val arrived = snap?.arrived == true
    val nextStop = snap?.nextStopIdx?.let { stops.getOrNull(it) }
    val confAnim by animateFloatAsState(
        targetValue = (snap?.confidence ?: 0f).coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy),
        label = "confAnim",
    )
    val remKm = if (nextStop != null) (nextStop.distanceKm - snap.progressKm).coerceAtLeast(0.0) else null
    val countdown = RideText.countdownText(snap?.nextEtaAt, uiClockMs)

    InstrumentCard(
        containerColor = colors.surface1,
        borderColor = colors.inkBorder,
        contentPadding = 16.dp,
        cornerRadius = 16.dp,
    ) {
        val positionStatus = when {
            arrived -> "ARRIVAL CONFIRMED"
            snap == null || snap.source == null -> "TIMETABLE ONLY · NO LIVE FIX"
            snap.status == TrackStatus.STALE -> "SIGNAL STALE · ESTIMATED POSITION"
            snap.estimated -> "APPROXIMATE POSITION · NOT LIVE GPS"
            else -> "CURRENT ONBOARD GPS FIX"
        }
        val statusTint = when {
            arrived || (snap?.source != null && !snap.estimated && snap.status != TrackStatus.STALE) -> colors.green
            snap?.status == TrackStatus.STALE -> colors.red
            else -> colors.muted
        }
        Text(positionStatus, style = MaterialTheme.typography.labelMedium, color = statusTint)
        Spacer(Modifier.height(8.dp))
        // Monochrome 2D Architectural Wireframe Train Strip synced to live GPS speed
        MonochromeTrainSchematic(
            height = 68.dp,
            speedKmh = snap?.speedKmh,
            stopped = arrived || snap?.speedKmh == null || snap.speedKmh < 2f,
            showSpeedBadge = true,
        )
        Spacer(Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (arrived) "DESTINATION REACHED" else if (snap?.estimated != false) "ESTIMATED NEXT STOP" else "NEXT STOP",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                )
                Spacer(Modifier.height(2.dp))
                if (arrived) {
                    val dest = stops.last()
                    Text(dest.name, style = MaterialTheme.typography.headlineMedium, color = colors.onBg)
                    Text(
                        "${dest.code} · Journey complete",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.green,
                    )
                } else if (nextStop != null) {
                    Text(
                        nextStop.name,
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.onBg,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        buildString {
                            append(nextStop.code)
                            if (remKm != null) append(" · ${Fmt.km(remKm)} left")
                            if (countdown != null) append(" · $countdown")
                        },
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = colors.muted,
                    )
                } else {
                    Text("Acquiring route…", style = MaterialTheme.typography.titleLarge, color = colors.muted)
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(horizontalAlignment = Alignment.End) {
                if (arrived) {
                    RailLottieAnimation(
                        rawRes = R.raw.anim_arrived_check,
                        fallbackIcon = Icons.Rounded.CheckCircle,
                        fallbackTint = colors.green,
                        size = 52.dp,
                        iterations = 1,
                    )
                } else if (nextStop != null) {
                    val schedArr = nextStop.schedArr
                    if (schedArr != null) {
                        Text(
                            "Sched ${Fmt.scheduleClock(ride.route.originDepClockMin, schedArr)}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = colors.muted,
                        )
                    }
                    Text(
                        RideText.etaClock(snap.nextEtaAt),
                        style = MaterialTheme.typography.headlineLarge.tabular(),
                        color = colors.onBg,
                    )
                    Pill(RideText.delayPhrase(snap.delayMin), delayColor(snap.delayMin))
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        val samples = snap?.delaySamples ?: 0
        Row(verticalAlignment = Alignment.CenterVertically) {
            val lottieRaw = when (snap?.status) {
                TrackStatus.TRACKING -> R.raw.anim_train_live
                TrackStatus.ARRIVED -> R.raw.anim_arrived_check
                else -> R.raw.anim_radar_pulse
            }
            val fallbackIc = when (snap?.status) {
                TrackStatus.TRACKING -> Icons.Rounded.Train
                TrackStatus.ARRIVED -> Icons.Rounded.CheckCircle
                else -> Icons.Rounded.Radar
            }
            RailLottieAnimation(
                rawRes = lottieRaw,
                fallbackIcon = fallbackIc,
                fallbackTint = colors.onBg,
                size = 28.dp,
                iterations = if (snap?.status == TrackStatus.ARRIVED) 1 else LottieConstants.IterateForever,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                if (samples == 0) "No measured delay yet. GPS or a manual station fix is needed."
                else "$samples crossing sample${if (samples == 1) "" else "s"} · spread ±${snap?.delaySpreadMin ?: 0} min",
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = colors.muted,
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = colors.outline)
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = colors.surface2,
                border = BorderStroke(1.dp, colors.outline),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Rounded.GpsFixed, contentDescription = null, tint = colors.green, modifier = Modifier.size(13.dp))
                    Text(
                        RideText.sourceChip(snap),
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = colors.onBg,
                    )
                }
            }

            val spd = Fmt.speedKmh(snap?.speedKmh)
            if (spd != null) {
                Surface(
                    shape = CircleShape,
                    color = colors.surface2,
                    border = BorderStroke(1.dp, colors.outline),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Rounded.Speed, contentDescription = null, tint = colors.onBg, modifier = Modifier.size(13.dp))
                        Text(spd, style = MaterialTheme.typography.labelSmall.tabular(), color = colors.onBg)
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            val fixAge = snap?.lastFixAt?.let { RideText.ageText(uiClockMs - it) } ?: "searching"
            Text(
                "${(confAnim * 100).roundToInt()}% · $fixAge",
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = colors.muted,
            )
        }

        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { confAnim },
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp)),
            color = colors.onBg,
            trackColor = colors.surface3,
        )
    }
}

@Composable
private fun CompactMapTelemetryFooter(
    ride: ActiveRide,
    snap: RideSnapshot?,
    uiClockMs: Long,
) {
    val colors = RailTheme.colors
    val nextStop = snap?.nextStopIdx?.let { ride.route.stops.getOrNull(it) }
    val remKm = if (nextStop != null) (nextStop.distanceKm - snap.progressKm).coerceAtLeast(0.0) else null
    val countdown = RideText.countdownText(snap?.nextEtaAt, uiClockMs)
    val spd = Fmt.speedKmh(snap?.speedKmh)

    Panel(contentPadding = 12.dp, cornerRadius = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (snap?.arrived == true) "ARRIVED · ${ride.route.stops.last().name}"
                    else "NEXT · ${nextStop?.let { "${it.name} (${it.code})" } ?: "Acquiring…"}",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onBg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    buildString {
                        if (remKm != null) append("${Fmt.km(remKm)} left")
                        if (countdown != null) append(" · $countdown")
                        if (spd != null) append(" · $spd")
                        append(" · ${RideText.sourceChip(snap)}")
                    }.trimStart(' ', '·'),
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    RideText.etaClock(snap?.nextEtaAt),
                    style = MaterialTheme.typography.titleLarge.tabular(),
                    color = colors.amber,
                )
                Text(
                    RideText.shortDelayBadge(snap?.delayMin),
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = delayColor(snap?.delayMin),
                )
            }
        }
    }
}

@Composable
private fun LiveTimelineStopRow(
    stop: RouteStop,
    originDepClockMin: Int,
    delayMin: Int,
    isFirst: Boolean,
    isLast: Boolean,
    isPassed: Boolean,
    isNext: Boolean,
    isAlarmArmed: Boolean,
    onClick: () -> Unit,
) {
    val colors = RailTheme.colors
    val halt = Fmt.haltDuration(stop.arrMin, stop.depMin)
    val topSpineColor = when {
        isFirst -> Color.Transparent
        isPassed -> colors.green
        isNext -> colors.amber
        else -> colors.outline
    }
    val bottomSpineColor = when {
        isLast -> Color.Transparent
        isPassed -> colors.green
        else -> colors.outline
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
    ) {
        Column(
            modifier = Modifier
                .width(32.dp)
                .fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .width(3.dp)
                    .weight(1f)
                    .background(topSpineColor),
            )
            Box(
                Modifier
                    .size(if (isNext) 18.dp else if (isPassed) 16.dp else 12.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isNext -> colors.amber
                            isPassed -> colors.green
                            else -> colors.surface3
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (isPassed) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = if (colors.isDark) Color(0xFF032012) else Color.White,
                        modifier = Modifier.size(11.dp),
                    )
                }
            }
            Box(
                Modifier
                    .width(3.dp)
                    .weight(1f)
                    .background(bottomSpineColor),
            )
        }

        Spacer(Modifier.width(8.dp))

        Surface(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 3.dp),
            shape = RoundedCornerShape(14.dp),
            color = when {
                isNext -> colors.amberContainer.copy(alpha = if (colors.isDark) 0.65f else 0.9f)
                isPassed -> Color.Transparent
                else -> colors.surface1
            },
            border = when {
                isNext -> BorderStroke(1.4.dp, colors.amber)
                isPassed -> null
                else -> BorderStroke(1.dp, colors.outline)
            },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            stop.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isNext) FontWeight.Bold else if (isPassed) FontWeight.Normal else FontWeight.Medium,
                            color = if (isPassed) colors.muted else colors.onBg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Text(
                            stop.code,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = if (isNext) colors.amber else colors.muted,
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        buildString {
                            append("km ${"%.0f".format(Locale.US, stop.distanceKm)}")
                            stop.day?.let { append(" · Day $it") }
                            if (halt != null) append(" · $halt")
                        },
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = colors.muted,
                    )
                }

                Spacer(Modifier.width(8.dp))

                Column(horizontalAlignment = Alignment.End) {
                    val arr = stop.schedArr
                    if (arr != null) {
                        val adj = arr + delayMin
                        Text(
                            Fmt.scheduleClock(originDepClockMin, adj) + Fmt.daySuffix(originDepClockMin, adj),
                            style = MaterialTheme.typography.titleMedium.tabular(),
                            color = when {
                                isNext -> colors.amber
                                isPassed -> colors.muted
                                else -> colors.onBg
                            },
                        )
                        Text(
                            "sched ${Fmt.scheduleClock(originDepClockMin, arr)}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = colors.muted,
                        )
                    } else {
                        Text("--:--", style = MaterialTheme.typography.titleMedium.tabular(), color = colors.muted)
                    }
                }

                if (!isPassed) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = if (isAlarmArmed) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone,
                        contentDescription = "Set alarm or anchor",
                        tint = if (isAlarmArmed) colors.amber else colors.muted.copy(alpha = 0.65f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProportionalTrainMarkerRow(
    progressKm: Double,
    speedKmh: Float?,
    segFraction: Float,
    estimated: Boolean,
) {
    val colors = RailTheme.colors
    val topWeight = segFraction.coerceIn(0.12f, 0.88f)
    val bottomWeight = (1f - topWeight).coerceIn(0.12f, 0.88f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(62.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .width(32.dp)
                .fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .width(3.dp)
                    .weight(topWeight)
                    .background(colors.green),
            )
            Box(
                Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(colors.amber),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Train,
                    contentDescription = "Live train position",
                    tint = colors.onAmber,
                    modifier = Modifier.size(15.dp),
                )
            }
            Box(
                Modifier
                    .width(3.dp)
                    .weight(bottomWeight)
                    .background(colors.amber.copy(alpha = 0.55f)),
            )
        }

        Spacer(Modifier.width(8.dp))

        Surface(
            modifier = Modifier.weight(1f),
            shape = CircleShape,
            color = colors.amberContainer,
            border = BorderStroke(1.3.dp, colors.amber),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PulsingDot(color = colors.amber, size = 7.dp, pulsing = true)
                Text(
                    buildString {
                        append("km ${"%.1f".format(Locale.US, progressKm)}")
                        Fmt.speedKmh(speedKmh)?.let { append(" · $it") }
                        append(if (estimated) " · Estimated position" else " · GPS position")
                    },
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = colors.amber,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StopActionBottomSheet(
    stopIdx: Int,
    stop: RouteStop,
    originDepClockMin: Int,
    delayMin: Int,
    currentAlarm: WakeUpAlarm?,
    defaultLeadKm: Int,
    defaultLeadMin: Int,
    onDismiss: () -> Unit,
    onSetAlarm: (leadKm: Int, leadMin: Int) -> Unit,
    onClearAlarm: () -> Unit,
    onAnchorHere: () -> Unit,
) {
    val colors = RailTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var leadKm by remember(stopIdx) { mutableIntStateOf(currentAlarm?.takeIf { it.stopIdx == stopIdx }?.leadKm?.roundToInt() ?: defaultLeadKm) }
    var leadMin by remember(stopIdx) { mutableIntStateOf(currentAlarm?.takeIf { it.stopIdx == stopIdx }?.leadMin ?: defaultLeadMin) }
    val isSameAlarm = currentAlarm?.stopIdx == stopIdx

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface1,
        contentColor = colors.onBg,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val eta = stop.schedArr?.let {
                Fmt.scheduleClock(originDepClockMin, it + delayMin) + Fmt.daySuffix(originDepClockMin, it + delayMin)
            } ?: "--:--"

            Text("${stop.name} (${stop.code})", style = MaterialTheme.typography.titleLarge, color = colors.onBg)
            Text(
                "Stop #${stop.seq + 1} · km ${"%.0f".format(Locale.US, stop.distanceKm)} · Delay-adjusted ETA $eta",
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = colors.muted,
            )

            Panel(color = colors.surface2, contentPadding = 14.dp, cornerRadius = 16.dp) {
                Text("Wake-Up Alarm", style = MaterialTheme.typography.titleMedium, color = colors.onBg)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Alert me with sound & vibration before reaching ${stop.code}:",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
                Spacer(Modifier.height(8.dp))
                Text("Distance lead", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 20, 0).forEach { kmOpt ->
                        FilterChip(
                            selected = leadKm == kmOpt,
                            onClick = { leadKm = kmOpt },
                            label = { Text(if (kmOpt == 0) "Off" else "$kmOpt km") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.amber,
                                selectedLabelColor = colors.onAmber,
                            ),
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("Time lead", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 10, 15, 30, 0).forEach { minOpt ->
                        FilterChip(
                            selected = leadMin == minOpt,
                            onClick = { leadMin = minOpt; if (minOpt == 1) leadKm = 0 },
                            label = { Text(if (minOpt == 0) "Off" else "$minOpt min") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.amber,
                                selectedLabelColor = colors.onAmber,
                            ),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onSetAlarm(leadKm, leadMin) },
                        enabled = leadKm > 0 || leadMin > 0,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isSameAlarm) "Update Alarm" else "Set Wake-Up Alarm")
                    }
                    if (isSameAlarm) {
                        OutlinedButton(
                            onClick = onClearAlarm,
                            modifier = Modifier.height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text("Clear")
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onAnchorHere,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, colors.amber.copy(alpha = 0.6f)),
            ) {
                Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = colors.amber)
                Spacer(Modifier.width(8.dp))
                Text("Anchor: \"Train is at ${stop.code} now\"", color = colors.amber)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PositionCorrectionSheet(
    stops: List<RouteStop>,
    currentIdx: Int,
    onDismiss: () -> Unit,
    onSelectStop: (Int) -> Unit,
) {
    val colors = RailTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var filter by remember { mutableStateOf("") }
    val filtered = remember(stops, filter) {
        val q = filter.trim()
        if (q.isEmpty()) stops.mapIndexedNotNull { idx, s -> if (s.hasTime) idx to s else null }
        else stops.mapIndexedNotNull { idx, s ->
            if (s.hasTime && (s.name.contains(q, ignoreCase = true) || s.code.contains(q, ignoreCase = true))) idx to s else null
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface1,
        contentColor = colors.onBg,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
        ) {
            Text("Correct Train Position", style = MaterialTheme.typography.titleLarge, color = colors.onBg)
            Text(
                "Tap the station the train has just reached or passed. This creates a high-confidence manual anchor.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = filter,
                onValueChange = { filter = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Search any stop on this route…", color = colors.muted) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.amber) },
                trailingIcon = if (filter.isNotEmpty()) {
                    {
                        IconButton(onClick = { filter = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = colors.muted)
                        }
                    }
                } else null,
                shape = RoundedCornerShape(14.dp),
            )
            Spacer(Modifier.height(10.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(filtered, key = { "${it.first}-${it.second.code}" }) { (idx, st) ->
                    val isCur = idx == currentIdx
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isCur) colors.amberContainer else Color.Transparent)
                            .clickable { onSelectStop(idx) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${idx + 1}",
                            style = MaterialTheme.typography.labelMedium.tabular(),
                            color = colors.muted,
                            modifier = Modifier.width(28.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                st.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onBg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${st.code} · km ${"%.0f".format(Locale.US, st.distanceKm)}",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = colors.muted,
                            )
                        }
                        if (isCur) {
                            Pill("Current", colors.amber)
                        }
                    }
                }
            }
        }
    }
}
