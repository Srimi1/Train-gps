package com.railtrace.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.railtrace.app.engine.FixSource
import com.railtrace.app.engine.RideSnapshot
import com.railtrace.app.engine.RouteStop
import com.railtrace.app.engine.TrackStatus
import com.railtrace.app.tracking.ActiveRide
import com.railtrace.app.tracking.RideText
import com.railtrace.app.tracking.TrackingController
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun LiveRideScreen(vm: AppViewModel, onBack: () -> Unit, onFindTrain: () -> Unit) {
    val active by TrackingController.active.collectAsStateWithLifecycle()
    val snapshot by TrackingController.snapshot.collectAsStateWithLifecycle()
    val ride = active
    val s = snapshot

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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 0.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            ScreenHeader(
                title = "Live ride",
                subtitle = "${ride.trainNo} · ${ride.route.name}",
                onBack = onBack,
            )
        }
        item { DelayHeroCard(ride, s) }
        item { NextStopCard(ride, s) }
        item { ProgressCard(ride, s) }
        item { ManualAnchorCard(ride, s, onAnchor = { vm.manualAnchor(it) }) }
        item { UpcomingCard(ride, s) }
        item {
            OutlinedButton(
                onClick = { vm.stopRide() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Palette.Red.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Palette.Red),
            ) {
                Icon(Icons.Rounded.Close, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("End ride", style = MaterialTheme.typography.labelLarge)
            }
        }
        item {
            Text(
                "Cell-tower and manual estimates are inferred from the timetable; GPS fixes are used directly when available. Treat the position as an estimate, not a safety system.",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.Muted,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun DelayHeroCard(ride: ActiveRide, s: RideSnapshot?) {
    val delay = s?.delayMin
    val col = delayColor(delay)
    Panel(borderColor = col.copy(alpha = 0.45f)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("DELAY", style = MaterialTheme.typography.labelMedium, color = Palette.Muted)
                Spacer(Modifier.height(4.dp))
                Text(RideText.delayPhrase(delay), style = MaterialTheme.typography.headlineMedium, color = col)
                Spacer(Modifier.height(4.dp))
                val samples = s?.delaySamples ?: 0
                Text(
                    if (samples == 0) "No station crossings measured yet"
                    else "$samples station sample${if (samples == 1) "" else "s"} · spread ±${s?.delaySpreadMin ?: 0} min",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.Muted,
                )
            }
            Spacer(Modifier.width(8.dp))
            StatusPill(s)
        }
        Spacer(Modifier.height(12.dp))
        val conf = s?.confidence ?: 0f
        LinearProgressIndicator(
            progress = { conf.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = Palette.Amber,
            trackColor = Palette.Surface3,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Confidence ${(conf * 100).roundToInt()}% · ${RideText.sourceLabel(s?.source, s?.estimated ?: true)}",
            style = MaterialTheme.typography.labelSmall,
            color = Palette.Muted,
        )
    }
}

@Composable
private fun NextStopCard(ride: ActiveRide, s: RideSnapshot?) {
    val stops = ride.route.stops
    val arrived = s?.arrived == true
    val nextIdx = s?.nextStopIdx
    val next = nextIdx?.let { stops.getOrNull(it) }
    Panel {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(if (arrived) "DESTINATION" else "NEXT STOP", style = MaterialTheme.typography.labelMedium, color = Palette.Muted)
                Spacer(Modifier.height(4.dp))
                if (arrived) {
                    val cur = stops.getOrNull(s?.currentStopIdx ?: stops.lastIndex) ?: stops.last()
                    Text(cur.name, style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${cur.code} · journey complete${RideText.delaySuffix(s?.delayMin)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.Muted,
                    )
                } else if (next != null) {
                    Text(next.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${next.code} · km ${"%.0f".format(Locale.US, next.distanceKm)} from origin",
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.Muted,
                    )
                    val arr = next.schedArr
                    if (arr != null) {
                        Text(
                            "Scheduled ${Fmt.scheduleClock(ride.route.originDepClockMin, arr)}${Fmt.daySuffix(ride.route.originDepClockMin, arr)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Palette.Muted,
                        )
                    }
                } else {
                    Text("Waiting for route data", style = MaterialTheme.typography.titleMedium, color = Palette.Muted)
                }
            }
            if (!arrived && next != null) {
                Spacer(Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text("ETA", style = MaterialTheme.typography.labelMedium, color = Palette.Muted)
                    Text(
                        RideText.etaClock(s?.nextEtaAt),
                        style = MaterialTheme.typography.headlineMedium,
                        color = Palette.Amber,
                    )
                    Text(
                        if (s?.nextEtaAt != null) "delay-adjusted" else "no estimate",
                        style = MaterialTheme.typography.labelSmall,
                        color = Palette.Muted,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProgressCard(ride: ActiveRide, s: RideSnapshot?) {
    val total = ride.route.totalKm
    val prog = s?.progressKm ?: 0.0
    val frac = if (total > 0.0) (prog / total).coerceIn(0.0, 1.0).toFloat() else 0f
    val stops = ride.route.stops
    val srcColor = when (s?.source) {
        FixSource.GPS -> Palette.Green
        FixSource.CELL -> Palette.Blue
        FixSource.MANUAL -> Palette.Amber
        null -> Palette.Muted
    }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("POSITION", style = MaterialTheme.typography.labelMedium, color = Palette.Muted, modifier = Modifier.weight(1f))
            Text(
                "${Fmt.km(prog)} of ${Fmt.km(total)} · ${(frac * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = Palette.OnBg,
            )
        }
        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { frac },
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp)),
            color = Palette.Amber,
            trackColor = Palette.Surface3,
        )
        Spacer(Modifier.height(8.dp))
        Row {
            Text(
                stops.first().name,
                style = MaterialTheme.typography.bodySmall,
                color = Palette.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stops.last().name,
                style = MaterialTheme.typography.bodySmall,
                color = Palette.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
            )
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = Palette.Outline)
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(srcColor, size = 9.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                "Source: ${RideText.sourceLabel(s?.source, s?.estimated ?: true)}",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        val measured = s?.measuredKm
        if (measured != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                buildString {
                    append("Last direct fix at km ${"%.1f".format(Locale.US, measured)}")
                    if (s.estimated) append(" · movement since then is interpolated from the timetable")
                },
                style = MaterialTheme.typography.bodySmall,
                color = Palette.Muted,
            )
        }
        Spacer(Modifier.height(8.dp))
        val ref = s?.now ?: System.currentTimeMillis()
        val gpsAt = s?.lastGpsAt
        val cellAt = s?.lastCellAt
        val fixAt = s?.lastFixAt
        Text(
            buildString {
                if (gpsAt != null) {
                    append("GPS ${RideText.ageText(ref - gpsAt)}")
                    s.lastGpsAccuracy?.let { append(" (±${it.roundToInt()} m)") }
                } else {
                    append("GPS: no fix yet")
                }
                append(" · ")
                append(if (cellAt != null) "Cell scan ${RideText.ageText(ref - cellAt)}" else "Cell scan: none yet")
            },
            style = MaterialTheme.typography.labelSmall,
            color = Palette.Muted,
        )
        if (fixAt != null) {
            Text(
                "Last accepted fix: ${RideText.ageText(ref - fixAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = Palette.Muted,
            )
        }
    }
}

@Composable
private fun ManualAnchorCard(ride: ActiveRide, s: RideSnapshot?, onAnchor: (Int) -> Unit) {
    val stops = ride.route.stops
    var menu by remember { mutableStateOf(false) }
    val nextIdx = s?.nextStopIdx
    val next = nextIdx?.let { stops.getOrNull(it) }
    val last = s?.lastStationIdx ?: ride.boardStopIdx
    Panel {
        Text("Correct the position", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            "If the estimate drifted, tell RailTrace which station the train has just reached or passed. This is treated as a strong manual anchor.",
            style = MaterialTheme.typography.bodySmall,
            color = Palette.Muted,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (next != null && nextIdx != null && s?.status != TrackStatus.ARRIVED) {
                Button(
                    onClick = { onAnchor(nextIdx) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    Text("Reached ${next.code}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Box(Modifier.weight(1f)) {
                OutlinedButton(
                    onClick = { menu = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    border = BorderStroke(1.dp, Palette.Outline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Palette.OnBg),
                ) {
                    Text("Another station…", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                DropdownMenu(
                    expanded = menu,
                    onDismissRequest = { menu = false },
                    containerColor = Palette.Surface2,
                ) {
                    val from = (last - 5).coerceAtLeast(0)
                    val to = (last + 12).coerceAtMost(stops.lastIndex)
                    for (i in from..to) {
                        val st = stops[i]
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "${st.seq + 1}. ${st.name} (${st.code})",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            onClick = {
                                menu = false
                                onAnchor(i)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpcomingCard(ride: ActiveRide, s: RideSnapshot?) {
    val stops = ride.route.stops
    val start = (s?.nextStopIdx ?: (ride.boardStopIdx + 1)).coerceIn(0, stops.size)
    val delay = s?.delayMin ?: 0
    val upcoming = ArrayList<Pair<Int, RouteStop>>()
    for (i in start until stops.size) {
        val st = stops[i]
        if (st.hasTime) upcoming.add(i to st)
        if (upcoming.size >= 7) break
    }
    if (upcoming.isEmpty()) return
    Panel {
        Text("UPCOMING STOPS", style = MaterialTheme.typography.labelMedium, color = Palette.Muted)
        Spacer(Modifier.height(6.dp))
        for ((i, st) in upcoming) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        st.name,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        buildString {
                            append(st.code)
                            st.day?.let { append(" · Day $it") }
                            if (st.distanceKm > 0.0) append(" · km ${"%.0f".format(Locale.US, st.distanceKm)}")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Palette.Muted,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    val arr = st.schedArr
                    if (arr != null) {
                        val adj = arr + delay
                        Text(
                            Fmt.scheduleClock(ride.route.originDepClockMin, adj) + Fmt.daySuffix(ride.route.originDepClockMin, adj),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (i == s?.nextStopIdx) Palette.Amber else Palette.OnBg,
                        )
                        Text(
                            "sched ${Fmt.scheduleClock(ride.route.originDepClockMin, arr)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Palette.Muted,
                        )
                    } else {
                        Text("--:--", style = MaterialTheme.typography.titleMedium, color = Palette.Muted)
                    }
                }
            }
        }
    }
}
