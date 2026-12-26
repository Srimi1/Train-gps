package com.railtrace.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.railtrace.app.journey.RailNetwork
import com.railtrace.app.journey.TicketSearch
import com.railtrace.app.tracking.ActiveRide
import com.railtrace.app.tracking.CommunitySharing
import com.railtrace.app.tracking.TrackingController
import com.railtrace.app.ui.theme.RailTheme
import java.time.Instant

@Composable
internal fun CommunitySharingPanel(ride: ActiveRide) {
    if (!CommunitySharing.available) return
    val status by CommunitySharing.status.collectAsStateWithLifecycle()
    val colors = RailTheme.colors
    var show by remember(ride.rideId) { mutableStateOf(false) }
    Surface(color = colors.surface1, shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("Community GPS", fontWeight = FontWeight.SemiBold, color = colors.onBg,
                style = MaterialTheme.typography.titleSmall)
            Text(
                status.message.ifBlank { "Share train progress during this ride using a pilot invite." },
                color = colors.muted, style = MaterialTheme.typography.bodySmall,
            )
            if (status.active) {
                OutlinedButton(onClick = TrackingController::stopCommunitySharing) { Text("Stop sharing") }
            } else {
                OutlinedButton(onClick = { show = true }) { Text("Share train progress") }
            }
        }
    }
    if (show) {
        var code by remember { mutableStateOf("") }
        var date by remember {
            val local = Instant.ofEpochMilli(ride.startedAt).atZone(RailNetwork.IndianRailways.zone).toLocalDate()
            val offset = ride.route.stops[ride.boardStopIdx].schedDep ?: 0
            val originDate = local.minusDays(((ride.route.originDepClockMin + offset) / 1440).toLong())
            mutableStateOf(originDate.toString())
        }
        var error by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { show = false },
            title = { Text("Share train progress for this ride") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("Your phone sends progress along this route, GPS accuracy and time. The map shows a combined train position when multiple invited phones agree. You can stop sharing any time.")
                    OutlinedTextField(
                        code, { code = it.take(48); error = false }, label = { Text("Pilot invite") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        date, { date = it.take(20); error = false }, label = { Text("Date train left its origin") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    if (error) Text("Check the invite and journey date.", color = colors.red)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val origin = TicketSearch.parseDate(date)
                    if (origin == null || !TrackingController.startCommunitySharing(origin, code)) error = true
                    else show = false
                }) { Text("Agree and share") }
            },
            dismissButton = { TextButton(onClick = { show = false }) { Text("Cancel") } },
        )
    }
}
