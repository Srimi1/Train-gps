package com.railtrace.app.ui.map

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.railtrace.app.engine.RouteStop
import com.railtrace.app.journey.ScheduledJourney
import java.time.Instant

/** Passenger handoff only. Never put the journey, PNR or station in the external URL. */
@Composable
internal fun PlatformCheck(journey: ScheduledJourney, stop: RouteStop, assignment: String, onClose: () -> Unit) {
    val offset = stop.schedDep ?: return
    val at = journey.startMs + offset * 60_000L
    val day = Instant.ofEpochMilli(at).atZone(journey.key.network.zone).toLocalDate()
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Platform check") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${stop.name} (${stop.code})", style = MaterialTheme.typography.titleLarge)
                Text("Train ${journey.key.trainNo} · ${day.format(JourneyDate)} · ${journeyTime(at)} IST")
                Text(assignment, style = MaterialTheme.typography.titleMedium)
                Text("Open Indian Railways’ NTES and look up this train under Live Station. Platform details may be unavailable or change. Check the station boards and announcements.")
                if (failed) Text("Open enquiry.indianrail.gov.in/mntes/ in a browser.")
            }
        },
        confirmButton = {
            Button(onClick = {
                val link = Uri.parse("https://enquiry.indianrail.gov.in/mntes/")
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, link))
                } catch (_: ActivityNotFoundException) {
                    failed = true
                } catch (_: SecurityException) {
                    failed = true
                }
            }) { Text("Open NTES") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}
