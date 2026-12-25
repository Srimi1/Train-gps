package com.railtrace.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.railtrace.app.R
import com.railtrace.app.data.RideMarkRecord
import com.railtrace.app.data.RideRecord
import com.railtrace.app.tracking.RideText
import com.railtrace.app.ui.AppViewModel
import com.railtrace.app.ui.Fmt
import com.railtrace.app.ui.components.EmptyHint
import com.railtrace.app.ui.components.Panel
import com.railtrace.app.ui.components.Pill
import com.railtrace.app.ui.components.RailLottieAnimation
import com.railtrace.app.ui.components.ScreenHeader
import com.railtrace.app.ui.components.SectionTitle
import com.railtrace.app.ui.components.TrainNumberBadge
import com.railtrace.app.ui.delayColor
import com.railtrace.app.ui.sourceStringColor
import com.railtrace.app.ui.theme.RailTheme
import com.railtrace.app.ui.theme.tabular

@Composable
fun RideHistoryScreen(
    vm: AppViewModel,
    onOpenRide: (Long) -> Unit,
    onFindTrain: () -> Unit,
) {
    val rides by vm.history.collectAsStateWithLifecycle()
    val colors = RailTheme.colors

    LaunchedEffect(Unit) { vm.refreshHistory() }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
            Text("Ride History", style = MaterialTheme.typography.headlineMedium, color = colors.onBg)
            Text(
                "Saved locally on your phone with station crossing logs",
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
        }

        if (rides.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    RailLottieAnimation(
                        rawRes = R.raw.anim_empty_tracks,
                        fallbackIcon = Icons.Rounded.History,
                        fallbackTint = colors.muted,
                        size = 96.dp,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("No rides recorded yet", style = MaterialTheme.typography.titleLarge, color = colors.onBg)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Start tracking any train to automatically log every GPS, cell-tower, and manual station crossing here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = onFindTrain,
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Find a train")
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(rides, key = { it.id }) { ride ->
                    HistoryRideRow(ride = ride, onClick = { onOpenRide(ride.id) })
                }
            }
        }
    }
}

@Composable
private fun HistoryRideRow(ride: RideRecord, onClick: () -> Unit) {
    val colors = RailTheme.colors
    Panel(contentPadding = 14.dp, cornerRadius = 16.dp, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TrainNumberBadge(ride.trainNo)
                    Text(
                        ride.trainName,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onBg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Boarded ${ride.boardName.ifBlank { ride.boardCode }} (${ride.boardCode}) · ${Fmt.dateTime(ride.startedAt)}",
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "${Fmt.rideDuration(ride.startedAt, ride.endedAt)} · ${ride.markCount} crossing${if (ride.markCount == 1) "" else "s"}",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = colors.muted,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (ride.delayMin != null) {
                Pill(RideText.shortDelayBadge(ride.delayMin), delayColor(ride.delayMin))
            }
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.muted)
        }
    }
}

@Composable
fun RideHistoryDetailScreen(
    vm: AppViewModel,
    rideId: Long,
    onBack: () -> Unit,
    onTrackAgain: (trainNo: String, boardCode: String?) -> Unit,
    onDeleted: () -> Unit,
) {
    val state by vm.rideDetail.collectAsStateWithLifecycle()
    val colors = RailTheme.colors
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(rideId) { vm.loadRideDetail(rideId) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "Ride Log",
            subtitle = state.ride?.let { "${it.trainNo} · ${it.trainName}" },
            onBack = onBack,
            trailing = {
                if (state.ride != null) {
                    IconButton(
                        onClick = { confirmDelete = true },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete ride", tint = colors.red)
                    }
                }
            },
        )

        val st = state
        when {
            st.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.amber)
            }

            st.error != null || st.ride == null -> {
                EmptyHint(st.error ?: "Ride record could not be loaded.")
            }

            else -> {
                val ride = st.ride
                val marks = st.marks

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 28.dp),
                ) {
                    item(key = "summary") {
                        Panel(contentPadding = 16.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TrainNumberBadge(ride.trainNo)
                                Text(
                                    ride.trainName,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = colors.onBg,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Boarded at ${ride.boardName.ifBlank { ride.boardCode }} (${ride.boardCode}) · ${Fmt.date(ride.startedAt)}",
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = colors.muted,
                            )

                            Spacer(Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                RideMetricBox(
                                    label = "Crossings",
                                    value = "${marks.size}",
                                    modifier = Modifier.weight(1f),
                                )
                                RideMetricBox(
                                    label = "Duration",
                                    value = Fmt.rideDuration(ride.startedAt, ride.endedAt),
                                    modifier = Modifier.weight(1f),
                                )
                                RideMetricBox(
                                    label = "Final Delay",
                                    value = RideText.shortDelayBadge(ride.delayMin),
                                    valueColor = delayColor(ride.delayMin),
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            Spacer(Modifier.height(14.dp))
                            Button(
                                onClick = { onTrackAgain(ride.trainNo, ride.boardCode.ifBlank { null }) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Track This Train Again", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        SectionTitle("Station crossing log (${marks.size})")
                        Spacer(Modifier.height(6.dp))
                    }

                    if (marks.isEmpty()) {
                        item(key = "no-marks") {
                            Panel(contentPadding = 16.dp) {
                                Text(
                                    "No intermediate station crossings were logged during this ride.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.muted,
                                )
                            }
                        }
                    } else {
                        itemsIndexed(marks, key = { _, m -> m.id }) { idx, mark ->
                            CrossingMarkRow(
                                mark = mark,
                                isFirst = idx == 0,
                                isLast = idx == marks.lastIndex,
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = colors.surface1,
            titleContentColor = colors.onBg,
            textContentColor = colors.muted,
            shape = RoundedCornerShape(24.dp),
            title = { Text("Delete ride log?") },
            text = { Text("This removes the ride summary and all recorded station crossings from this device.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDelete = false
                        vm.deleteRide(rideId, onDone = onDeleted)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.red, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Cancel", color = colors.onBg)
                }
            },
        )
    }
}

@Composable
private fun RideMetricBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = RailTheme.colors.onBg,
) {
    val colors = RailTheme.colors
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = colors.surface2,
        border = BorderStroke(1.dp, colors.outline),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                value,
                style = MaterialTheme.typography.titleMedium.tabular(),
                color = valueColor,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            Spacer(Modifier.height(2.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.muted)
        }
    }
}

@Composable
private fun CrossingMarkRow(
    mark: RideMarkRecord,
    isFirst: Boolean,
    isLast: Boolean,
) {
    val colors = RailTheme.colors
    val delayCol = delayColor(mark.delayMin)
    val srcCol = sourceStringColor(mark.source)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
    ) {
        Column(
            modifier = Modifier
                .width(28.dp)
                .fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .width(2.5.dp)
                    .weight(1f)
                    .background(if (isFirst) Color.Transparent else colors.outline),
            )
            Box(
                Modifier
                    .size(13.dp)
                    .clip(CircleShape)
                    .background(delayCol),
            )
            Box(
                Modifier
                    .width(2.5.dp)
                    .weight(1f)
                    .background(if (isLast) Color.Transparent else colors.outline),
            )
        }

        Spacer(Modifier.width(8.dp))

        Surface(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 4.dp),
            shape = RoundedCornerShape(14.dp),
            color = colors.surface1,
            border = BorderStroke(1.dp, colors.outline),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            mark.stationName.ifBlank { mark.stationCode },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = colors.onBg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Text(
                            mark.stationCode,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = colors.muted,
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        Fmt.clock(mark.observedAt),
                        style = MaterialTheme.typography.labelMedium.tabular(),
                        color = colors.muted,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (mark.delayMin != null) {
                        Pill(RideText.shortDelayBadge(mark.delayMin), delayCol)
                    }
                    if (mark.source.isNotBlank()) {
                        Pill(mark.source.uppercase(), srcCol)
                    }
                }
            }
        }
    }
}
