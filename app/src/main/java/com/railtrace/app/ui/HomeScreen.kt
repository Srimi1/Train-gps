package com.railtrace.app.ui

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.railtrace.app.BuildConfig
import com.railtrace.app.data.RideRecord
import com.railtrace.app.engine.RideSnapshot
import com.railtrace.app.tracking.ActiveRide
import com.railtrace.app.tracking.RideText
import com.railtrace.app.tracking.TrackingController
import java.util.Locale

@Composable
fun HomeScreen(
    vm: AppViewModel,
    onFindTrain: () -> Unit,
    onOpenLive: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val home by vm.home.collectAsStateWithLifecycle()
    val active by TrackingController.active.collectAsStateWithLifecycle()
    val snap by TrackingController.snapshot.collectAsStateWithLifecycle()
    val ride = active
    LaunchedEffect(ride?.rideId) { vm.refreshHome() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("RailTrace", style = MaterialTheme.typography.displaySmall, color = Palette.OnBg)
                    Text(
                        "Offline train tracker · all-India timetable",
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.Muted,
                    )
                }
                Pill("v${BuildConfig.VERSION_NAME}", Palette.Amber)
            }
        }
        if (ride != null) {
            item { ActiveRideCard(ride, snap, onOpenLive) }
        } else {
            item { NoRideCard(onFindTrain) }
        }
        if (home.error != null) {
            item {
                Panel(borderColor = Palette.Red.copy(alpha = 0.5f)) {
                    Text("Database problem", style = MaterialTheme.typography.titleMedium, color = Palette.Red)
                    Spacer(Modifier.height(4.dp))
                    Text(home.error ?: "", style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
                }
            }
        }
        item { DatabaseCard(home, onOpenSettings) }
        if (home.recent.isNotEmpty()) {
            item { SectionTitle("Recent rides") }
            items(home.recent, key = { it.id }) { r -> RecentRideRow(r) }
        }
        item { FooterNote() }
    }
}

@Composable
private fun ActiveRideCard(ride: ActiveRide, snap: RideSnapshot?, onOpenLive: () -> Unit) {
    Panel(borderColor = Palette.Amber.copy(alpha = 0.5f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Palette.Amber.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Train, contentDescription = null, tint = Palette.Amber)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "${ride.trainNo} · ${ride.route.name}",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    RideText.statusLine(ride, snap),
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            StatusPill(snap)
        }
        Spacer(Modifier.height(14.dp))
        val frac = if (ride.route.totalKm > 0.0 && snap != null) {
            (snap.progressKm / ride.route.totalKm).coerceIn(0.0, 1.0).toFloat()
        } else 0f
        LinearProgressIndicator(
            progress = { frac },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = Palette.Amber,
            trackColor = Palette.Surface3,
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                RideText.delayPhrase(snap?.delayMin),
                style = MaterialTheme.typography.titleMedium,
                color = delayColor(snap?.delayMin),
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = onOpenLive,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text("Open live view")
            }
        }
    }
}

@Composable
private fun NoRideCard(onFindTrain: () -> Unit) {
    Panel {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Palette.Blue.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = Palette.Blue)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("No active ride", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Pick your train and boarding station. RailTrace follows it using nearby cell towers and GPS, and estimates delay from station crossings — no internet needed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.Muted,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onFindTrain,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Find your train", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun DatabaseCard(home: HomeState, onOpenSettings: () -> Unit) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Offline database", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Pill("v${home.dbVersion.ifBlank { "…" }}", Palette.Blue)
        }
        Spacer(Modifier.height(8.dp))
        if (home.loading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp),
                color = Palette.Amber,
                trackColor = Palette.Surface3,
            )
        } else {
            KeyValue("Trains", "%,d".format(Locale.US, home.trains))
            KeyValue("Stations", "%,d".format(Locale.US, home.stations))
            KeyValue("Scheduled stops", "%,d".format(Locale.US, home.stops))
            KeyValue("Cell towers mapped", "%,d".format(Locale.US, home.towers))
            home.meta["built_at"]?.let { KeyValue("Built", it.take(10)) }
        }
        Spacer(Modifier.height(6.dp))
        TextButton(
            onClick = onOpenSettings,
            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
        ) {
            Text("Manage data, surveys & updates", color = Palette.Amber)
        }
    }
}

@Composable
private fun RecentRideRow(r: RideRecord) {
    Panel(contentPadding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "${r.trainNo} · ${r.trainName}",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "Boarded at ${r.boardName.ifBlank { r.boardCode }} · ${Fmt.dateTime(r.startedAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            when {
                r.delayMin != null -> Pill(RideText.delayPhrase(r.delayMin), delayColor(r.delayMin))
                r.endedAt == null -> Pill("Ended", Palette.Muted)
                else -> Unit
            }
        }
    }
}

@Composable
private fun FooterNote() {
    Text(
        "Works fully offline. Timetables: DataMeet Railways (CC BY-SA). Cell towers: OpenCelliD (CC BY-SA 4.0), Mozilla Location Service (CC0) and RailTrace contributors.",
        style = MaterialTheme.typography.bodySmall,
        color = Palette.Muted,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, start = 8.dp, end = 8.dp),
    )
}
