package com.railtrace.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.railtrace.app.BuildConfig
import com.railtrace.app.tracking.RideText
import com.railtrace.app.tracking.TrackingController
import com.railtrace.app.ui.AppViewModel
import com.railtrace.app.ui.Fmt
import com.railtrace.app.ui.components.KeyValue
import com.railtrace.app.ui.components.Panel
import com.railtrace.app.ui.components.ScreenHeader
import com.railtrace.app.ui.theme.RailTheme
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun DebugScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    showMsg: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val colors = RailTheme.colors
    val dbg by vm.debug.collectAsStateWithLifecycle()
    val snapshot by TrackingController.snapshot.collectAsStateWithLifecycle()
    val active by TrackingController.active.collectAsStateWithLifecycle()
    val alarm by TrackingController.wakeUpAlarm.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        while (true) {
            vm.refreshDebug()
            delay(2_000L)
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "Diagnostics",
            subtitle = "Live 2s engineering telemetry · v${BuildConfig.VERSION_NAME}",
            onBack = onBack,
            trailing = {
                IconButton(
                    onClick = { vm.refreshDebug() },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = colors.onBg)
                }
            },
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Button(
                    onClick = {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("RailTrace Diagnostics", vm.buildDiagnosticsText()))
                        showMsg("Diagnostics copied to clipboard")
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(48.dp),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Copy Diagnostics")
                }
            }

            item {
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Tracking Engine", style = MaterialTheme.typography.titleMedium, color = colors.onBg)
                            Text(
                                if (active == null) "Idle" else "Live 2s snapshot",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.muted,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    val ride = active
                    if (ride == null) {
                        KeyValue("Status", "IDLE", mono = true)
                    } else {
                        KeyValue("Train", "${ride.trainNo} ${ride.trainName}")
                        KeyValue("Boarded", "${ride.route.stops[ride.boardStopIdx].code} (${ride.route.stops[ride.boardStopIdx].name})")
                        KeyValue("Started", Fmt.date(ride.startedAt), mono = true)
                        KeyValue("Route", "${ride.route.stops.size} stops · ${"%.1f".format(Locale.US, ride.route.totalKm)} km", mono = true)
                        val s = snapshot
                        if (s == null) {
                            KeyValue("Snapshot", "(initializing)", mono = true)
                        } else {
                            KeyValue("Status", s.status.name, mono = true)
                            KeyValue("Source", s.source?.name ?: "-", mono = true)
                            KeyValue("Estimated", s.estimated.toString(), mono = true)
                            KeyValue("Progress km", "%.2f / %.2f".format(Locale.US, s.progressKm, s.totalKm), mono = true)
                            KeyValue("Measured km", s.measuredKm?.let { "%.2f".format(Locale.US, it) } ?: "-", mono = true)
                            KeyValue("Live speed", Fmt.speedKmh(s.speedKmh) ?: "-", mono = true)
                            KeyValue("Confidence", "%.0f%%".format(Locale.US, s.confidence * 100), mono = true)
                            KeyValue("Delay min", s.delayMin?.toString() ?: "-", mono = true)
                            KeyValue("Delay samples", "${s.delaySamples} (spread ±${s.delaySpreadMin}m)", mono = true)
                            KeyValue("Stop idx (last/cur/next)", "${s.lastStationIdx} / ${s.currentStopIdx ?: "-"} / ${s.nextStopIdx ?: "-"}", mono = true)
                            KeyValue("Next ETA", Fmt.clock(s.nextEtaAt), mono = true)
                            KeyValue("Last fix", s.lastFixAt?.let { "${Fmt.clock(it)} (${RideText.ageText(s.now - it)})" } ?: "-", mono = true)
                            KeyValue("Last GPS", s.lastGpsAt?.let { "${Fmt.clock(it)} (${RideText.ageText(s.now - it)})" } ?: "-", mono = true)
                            KeyValue("GPS accuracy", s.lastGpsAccuracy?.let { "%.1f m".format(Locale.US, it) } ?: "-", mono = true)
                            KeyValue("Last cell scan", s.lastCellAt?.let { "${Fmt.clock(it)} (${RideText.ageText(s.now - it)})" } ?: "-", mono = true)
                            KeyValue("Cell tower ID", s.lastCellLabel ?: "-", mono = true)
                            KeyValue(
                                "Wake-up alarm",
                                alarm?.let { "${it.stationCode} (km=${it.leadKm.toInt()}, min=${it.leadMin}, fired=${it.triggered})" } ?: "none",
                                mono = true,
                            )
                        }
                    }
                }
            }

            item {
                Panel {
                    Text("Offline SQLite Database", style = MaterialTheme.typography.titleMedium, color = colors.onBg)
                    Spacer(Modifier.height(6.dp))
                    KeyValue("Active version", dbg.dbVersion, mono = true)
                    KeyValue("Trains", "%,d".format(Locale.US, dbg.trains), mono = true)
                    KeyValue("Stations", "%,d".format(Locale.US, dbg.stations), mono = true)
                    KeyValue("Cell towers", "%,d".format(Locale.US, dbg.towers), mono = true)
                    for ((k, v) in dbg.meta) {
                        if (k == "build_args") continue
                        KeyValue(k, v, mono = true)
                    }
                }
            }

            item {
                Panel {
                    Text("Supabase Sync & Survey Queue", style = MaterialTheme.typography.titleMedium, color = colors.onBg)
                    Spacer(Modifier.height(6.dp))
                    KeyValue("Endpoint", dbg.backendUrl, mono = true)
                    KeyValue("Default backend", dbg.usingDefaultBackend.toString(), mono = true)
                    KeyValue("Survey opt-in", dbg.surveyEnabled.toString(), mono = true)
                    KeyValue("Queued samples", "${dbg.surveyQueue}", mono = true)
                    KeyValue("Uploaded total", "${dbg.uploadedTotal}", mono = true)
                    KeyValue("Last upload", dbg.uploadSummary)
                    KeyValue("Anon device ID", dbg.deviceIdShort, mono = true)
                }
            }

            item {
                Text(
                    "Cell IDs follow radio mcc-mnc/area/cell. Diagnostics never include PII or secret keys.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}
