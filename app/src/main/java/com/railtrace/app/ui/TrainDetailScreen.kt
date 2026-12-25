package com.railtrace.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.railtrace.app.data.TrainSummary
import com.railtrace.app.engine.RouteStop
import java.util.Locale

@Composable
fun TrainDetailScreen(
    vm: AppViewModel,
    trainNo: String,
    onBack: () -> Unit,
    onStartRide: (String, Int) -> Unit,
    activeTrainNo: String?,
    onOpenLive: () -> Unit,
) {
    val state by vm.detail.collectAsStateWithLifecycle()
    var selected by rememberSaveable(trainNo) { mutableIntStateOf(0) }
    LaunchedEffect(trainNo) { vm.loadDetail(trainNo) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "Train $trainNo",
            subtitle = state.summary?.name,
            onBack = onBack,
        )
        val st = state
        when {
            st.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Palette.Amber)
            }

            st.error != null || st.route == null || st.summary == null -> {
                EmptyHint(st.error ?: "This train could not be loaded.")
            }

            else -> {
                val summary = st.summary
                val route = st.route
                val stops = route.stops
                val sel = selected.coerceIn(0, stops.lastIndex)

                if (activeTrainNo == trainNo) {
                    Panel(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        borderColor = Palette.Amber.copy(alpha = 0.5f),
                        contentPadding = 12.dp,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "This train is being tracked right now.",
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            TextButton(onClick = onOpenLive) { Text("Open live", color = Palette.Amber) }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item { SummaryCard(summary) }
                    item { SectionTitle("Route · tap a stop to set your boarding station") }
                    itemsIndexed(stops, key = { idx, s -> "${s.seq}-$idx" }) { idx, stop ->
                        StopRow(
                            stop = stop,
                            originDepClockMin = route.originDepClockMin,
                            selected = idx == sel,
                            onClick = { selected = idx },
                        )
                    }
                }

                Surface(color = Palette.Surface1, shadowElevation = 15.dp) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    ) {
                        Text(
                            "Boarding at ${stops[sel].name} (${stops[sel].code}) · stop ${sel + 1} of ${stops.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Palette.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { onStartRide(trainNo, sel) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Icon(Icons.Rounded.MyLocation, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Start tracking from ${stops[sel].code}", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(s: TrainSummary) {
    Panel {
        Text(s.name, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(4.dp))
        Text(
            listOf(s.type, Fmt.km(s.distanceKm), Fmt.duration(s.durationMin), "${s.nStops} stops")
                .filter { it.isNotBlank() }
                .joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = Palette.Muted,
        )
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    Fmt.scheduleClock(0, s.depClock),
                    style = MaterialTheme.typography.headlineSmall,
                    color = Palette.Amber,
                )
                Text(
                    "${s.fromCode} · ${s.fromName.ifBlank { s.fromCode }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.OnBg.copy(alpha = 0.85f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                "→",
                style = MaterialTheme.typography.headlineSmall,
                color = Palette.Muted,
                modifier = Modifier.padding(horizontal = 10.dp),
            )
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text(
                    Fmt.scheduleClock(0, s.arrClock),
                    style = MaterialTheme.typography.headlineSmall,
                    color = Palette.Amber,
                )
                Text(
                    "${s.toCode} · ${s.toName.ifBlank { s.toCode }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.OnBg.copy(alpha = 0.85f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                )
            }
        }
    }
}

@Composable
private fun StopRow(stop: RouteStop, originDepClockMin: Int, selected: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) Color(0xFF1E1A10) else Palette.Surface1,
        border = BorderStroke(1.dp, if (selected) Palette.Amber else Palette.Outline),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(if (selected) Palette.Amber else Palette.Surface3),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "${stop.seq + 1}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) Color(0xFF1A1200) else Palette.Muted,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stop.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    buildString {
                        append(stop.code)
                        stop.day?.let { append(" · Day $it") }
                        append(" · km ")
                        append("%.1f".format(Locale.US, stop.distanceKm))
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = Palette.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                val arr = stop.schedArr
                val dep = stop.schedDep
                if (arr != null) {
                    Text(
                        "Arr ${Fmt.scheduleClock(originDepClockMin, arr)}${Fmt.daySuffix(originDepClockMin, arr)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) Palette.Amber else Palette.OnBg,
                    )
                }
                if (dep != null && (arr == null || dep != arr)) {
                    Text(
                        "Dep ${Fmt.scheduleClock(originDepClockMin, dep)}${Fmt.daySuffix(originDepClockMin, dep)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Palette.Muted,
                    )
                }
                if (arr == null && dep == null) {
                    Text("no time", style = MaterialTheme.typography.labelSmall, color = Palette.Muted)
                }
            }
            if (selected) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = "Selected boarding station",
                    tint = Palette.Amber,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
