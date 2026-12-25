package com.railtrace.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.railtrace.app.data.Settings
import com.railtrace.app.tracking.RideText
import com.railtrace.app.tracking.TrackingController
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun DebugScreen(vm: AppViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val dbg by vm.debug.collectAsStateWithLifecycle()
    val snapshot by TrackingController.snapshot.collectAsStateWithLifecycle()
    val active by TrackingController.active.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        while (true) {
            vm.refreshDebug()
            delay(2_000L)
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title = "Diagnostics", subtitle = "Refreshes every 2 seconds", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Active ride", style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (active == null) "No ride being tracked" else "Live engine state",
                                style = MaterialTheme.typography.bodySmall,
                                color = Palette.Muted,
                            )
                        }
                        OutlinedButton(
                            onClick = { vm.refreshDebug() },
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Refresh")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    val ride = active
                    if (ride == null) {
                        KeyValue("Status", "idle")
                    } else {
                        KeyValue("Train", "${ride.trainNo} ${ride.trainName}")
                        KeyValue("Boarded at", "${ride.route.stops[ride.boardStopIdx].name} (${ride.route.stops[ride.boardStopIdx].code})")
                        KeyValue("Started", Fmt.date(ride.startedAt))
                        KeyValue("Route stops", "${ride.route.stops.size}")
                        KeyValue("Route km", "%.1f".format(Locale.US, ride.route.totalKm))
                        val s = snapshot
                        if (s == null) {
                            KeyValue("Snapshot", "(starting)")
                        } else {
                            Spacer(Modifier.height(4.dp))
                            KeyValue("Status", s.status.name)
                            KeyValue("Source", s.source?.name ?: "-")
                            KeyValue("Estimated", s.estimated.toString())
                            KeyValue("Progress km", "%.2f / %.2f".format(Locale.US, s.progressKm, s.totalKm))
                            KeyValue("Measured km", s.measuredKm?.let { "%.2f".format(Locale.US, it) } ?: "-")
                            KeyValue("Confidence", "%.0f%%".format(Locale.US, s.confidence * 100))
                            KeyValue("Delay min", s.delayMin?.toString() ?: "-")
                            KeyValue("Delay samples", "${s.delaySamples} (spread ${s.delaySpreadMin})")
                            KeyValue("Stop idx last/cur/next", "${s.lastStationIdx} / ${s.currentStopIdx ?: "-"} / ${s.nextStopIdx ?: "-"}")
                            KeyValue("Next ETA", Fmt.clock(s.nextEtaAt))
                            KeyValue("Last fix", s.lastFixAt?.let { "${Fmt.clock(it)} (${RideText.ageText(s.now - it)})" } ?: "-")
                            KeyValue("Last GPS", s.lastGpsAt?.let { "${Fmt.clock(it)} (${RideText.ageText(s.now - it)})" } ?: "-")
                            KeyValue("GPS accuracy", s.lastGpsAccuracy?.let { "%.0f m".format(Locale.US, it) } ?: "-")
                            KeyValue("Last cell scan", s.lastCellAt?.let { "${Fmt.clock(it)} (${RideText.ageText(s.now - it)})" } ?: "-")
                            KeyValue("Cell label", s.lastCellLabel ?: "-", mono = true)
                        }
                    }
                }
            }

            item {
                Panel {
                    Text("Database", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    KeyValue("Version", dbg.dbVersion)
                    KeyValue("Trains", "${dbg.trains}")
                    KeyValue("Stations", "${dbg.stations}")
                    KeyValue("Cell towers", "${dbg.towers}")
                    for ((k, v) in dbg.meta) {
                        if (k == "build_args") continue
                        KeyValue(k, v, mono = k == "sources")
                    }
                }
            }

            item {
                Panel {
                    Text("Backend & survey queue", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    KeyValue("Backend URL", dbg.backendUrl, mono = true)
                    KeyValue("Survey enabled", Settings(ctx).surveyEnabled.toString())
                    KeyValue("Queued samples", "${dbg.surveyQueue}")
                    KeyValue("Uploaded total", "${Settings(ctx).uploadedTotal}")
                    KeyValue("Last upload", dbg.uploadSummary)
                    KeyValue("Device ID", Settings(ctx).deviceId.take(8) + "…", mono = true)
                }
            }

            item {
                Text(
                    "Values above refresh while this screen is open and a ride is active. Cell labels are formatted as radio mcc-mnc/area/cell.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.Muted,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}
