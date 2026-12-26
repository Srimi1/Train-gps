package com.railtrace.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.railtrace.app.data.TrainSummary
import com.railtrace.app.engine.RouteStop
import com.railtrace.app.ui.AppViewModel
import com.railtrace.app.ui.Fmt
import com.railtrace.app.ui.components.EmptyHint
import com.railtrace.app.ui.components.Panel
import com.railtrace.app.ui.components.Pill
import com.railtrace.app.ui.components.ScreenHeader
import com.railtrace.app.ui.components.TrainNumberBadge
import com.railtrace.app.ui.theme.RailTheme
import com.railtrace.app.ui.theme.tabular
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun TrainDetailScreen(
    vm: AppViewModel,
    trainNo: String,
    initialBoardCode: String?,
    destinationCode: String?,
    onBack: () -> Unit,
    onOpenMap: () -> Unit,
    onStartRide: (String, Int, Int?) -> Unit,
    activeTrainNo: String?,
    onOpenLive: () -> Unit,
    showMsg: (String) -> Unit,
) {
    val state by vm.detail.collectAsStateWithLifecycle()
    val favorites by vm.favoriteNos.collectAsStateWithLifecycle()
    val colors = RailTheme.colors
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var selected by rememberSaveable(trainNo) { mutableIntStateOf(0) }
    var initializedFromCode by rememberSaveable(trainNo) { mutableStateOf(false) }
    var alarmIndex by rememberSaveable(trainNo) { mutableStateOf<Int?>(null) }
    var stopFilter by rememberSaveable(trainNo) { mutableStateOf("") }
    var findingNearest by remember { mutableStateOf(false) }

    LaunchedEffect(trainNo) { vm.loadDetail(trainNo) }

    // Pre-select boarding station when navigated from Station-to-Station or Ride History
    LaunchedEffect(state.route, initialBoardCode) {
        val route = state.route ?: return@LaunchedEffect
        if (route.trainNo != trainNo) return@LaunchedEffect
        if (!initializedFromCode && !initialBoardCode.isNullOrBlank()) {
            val idx = route.stops.indexOfFirst { it.code.equals(initialBoardCode, ignoreCase = true) }
            if (idx >= 0) {
                selected = idx
                initializedFromCode = true
            }
        }
    }

    val isFav = favorites.contains(trainNo)

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "Train $trainNo",
            subtitle = state.summary?.name,
            onBack = onBack,
            trailing = {
                IconButton(
                    onClick = { vm.toggleFavorite(trainNo) },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = if (isFav) "Remove favorite" else "Favorite train",
                        tint = if (isFav) colors.gold else colors.muted,
                    )
                }
            },
        )

        val st = state
        when {
            st.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.amber)
            }

            st.error != null || st.route == null || st.summary == null -> {
                EmptyHint(st.error ?: "This train could not be loaded.")
            }

            else -> {
                val summary = st.summary
                val route = st.route
                val stops = route.stops
                val sel = selected.coerceIn(0, stops.lastIndex)

                val validAlarm = alarmIndex?.takeIf { it > sel && stops.getOrNull(it)?.hasTime == true }
                LaunchedEffect(sel) { if (validAlarm == null) alarmIndex = null }
                val filteredPairs = remember(stops, stopFilter) {
                    val q = stopFilter.trim()
                    if (q.isEmpty()) {
                        stops.mapIndexedNotNull { idx, stop -> if (stop.hasTime) idx to stop else null }
                    } else {
                        stops.mapIndexedNotNull { idx, stop ->
                            if (stop.hasTime && (stop.name.contains(q, ignoreCase = true) || stop.code.contains(q, ignoreCase = true))) {
                                idx to stop
                            } else null
                        }
                    }
                }

                if (activeTrainNo == trainNo) {
                    Panel(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
                        borderColor = colors.amber.copy(alpha = 0.6f),
                        contentPadding = 12.dp,
                        cornerRadius = 14.dp,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "This train is being tracked right now.",
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onBg,
                            )
                            TextButton(onClick = onOpenLive) {
                                Text("Open live", color = colors.amber)
                            }
                        }
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 20.dp),
                ) {
                    item(key = "summary") {
                        TrainSummaryHeaderCard(summary)
                        Spacer(Modifier.height(12.dp))
                    }

                    item(key = "controls") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = {
                                    findingNearest = true
                                    vm.findNearestStop(route) { idx, distKm, err ->
                                        findingNearest = false
                                        if (err != null || idx == null) {
                                            showMsg(err ?: "Could not determine nearest station")
                                        } else {
                                            selected = idx
                                            stopFilter = ""
                                            val nearest = stops[idx]
                                            showMsg(
                                                "Nearest stop: ${nearest.name} (${nearest.code}) · ${Fmt.km(distKm ?: 0.0)} away",
                                            )
                                            scope.launch {
                                                listState.animateScrollToItem((stops.take(idx).count { it.hasTime } + 2).coerceAtLeast(0))
                                            }
                                        }
                                    }
                                },
                                enabled = !findingNearest,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, colors.amber.copy(alpha = 0.55f)),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.MyLocation,
                                    contentDescription = null,
                                    tint = colors.amber,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (findingNearest) "Locating…" else "Nearest (GPS)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.amber,
                                )
                            }

                            OutlinedTextField(
                                value = stopFilter,
                                onValueChange = { stopFilter = it },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                placeholder = {
                                    Text(
                                        "Filter ${stops.count { it.hasTime }} stops…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.muted,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.Search,
                                        contentDescription = null,
                                        tint = colors.muted,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                trailingIcon = if (stopFilter.isNotEmpty()) {
                                    {
                                        IconButton(onClick = { stopFilter = "" }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Clear filter", tint = colors.muted)
                                        }
                                    }
                                } else null,
                                shape = RoundedCornerShape(14.dp),
                                textStyle = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    itemsIndexed(filteredPairs, key = { _, pair -> "${pair.first}-${pair.second.code}" }) { listIdx, (origIdx, stop) ->
                        val prevDay = if (listIdx > 0) filteredPairs[listIdx - 1].second.day else null
                        val stopDay = stop.day
                        val showDayDivider = stopDay != null && (listIdx == 0 || stopDay != prevDay)
                        if (showDayDivider) {
                            DayDividerBadge(day = stopDay)
                        }
                        TimelineStopPickerRow(
                            stop = stop,
                            originDepClockMin = route.originDepClockMin,
                            isFirst = origIdx == 0,
                            isLast = origIdx == stops.lastIndex,
                            selected = origIdx == sel,
                            onClick = { selected = origIdx },
                        )
                    }

                    if (filteredPairs.isEmpty()) {
                        item(key = "no-match") {
                            EmptyHint("No stops match \"$stopFilter\".")
                        }
                    }
                }

                // Sticky Elevated Bottom Boarding Bar
                Surface(
                    color = colors.surface1,
                    shadowElevation = 12.dp,
                    border = BorderStroke(1.dp, colors.outline),
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                    ) {
                        val haltOrdinal = stops.take(sel + 1).count { it.hasTime }.coerceAtLeast(1)
                        val haltTotal = stops.count { it.hasTime }.coerceAtLeast(1)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(colors.amber),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Boarding at ${stops[sel].name} (${stops[sel].code}) · stop $haltOrdinal of $haltTotal",
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = colors.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = onOpenMap, modifier = Modifier.fillMaxWidth()) {
                            Text("Follow on map")
                        }
                        if (route.trainNo == trainNo && activeTrainNo == null) {
                            DestinationAlarm(stops, sel, destinationCode, validAlarm) { alarmIndex = it }
                        }
                        Button(
                            onClick = { onStartRide(trainNo, sel, validAlarm) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Icon(Icons.Rounded.MyLocation, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Track Onboard (GPS)", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrainSummaryHeaderCard(s: TrainSummary) {
    val colors = RailTheme.colors
    val todayIst = remember { java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")) }
    Panel(contentPadding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TrainNumberBadge(s.trainNo)
            if (s.type.isNotBlank()) Pill(Fmt.categoryLabel(s.type), colors.blue)
            Spacer(Modifier.weight(1f))
            Text(
                "${s.nStops} stops",
                style = MaterialTheme.typography.labelMedium.tabular(),
                color = colors.muted,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(s.name, style = MaterialTheme.typography.titleLarge, color = colors.onBg)
        if (s.runDaysMask != null && (s.runDaysMask and 0x7F) != 0) {
            Spacer(Modifier.height(10.dp))
            RunDaysChipsRow(mask = s.runDaysMask, todayIst = todayIst)
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    Fmt.scheduleClock(0, s.depClock),
                    style = MaterialTheme.typography.headlineSmall.tabular(),
                    color = colors.amber,
                )
                Text(
                    "${s.fromCode} · ${s.fromName.ifBlank { s.fromCode }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onBg,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 8.dp),
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = colors.muted)
                Text(
                    Fmt.duration(s.durationMin),
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = colors.muted,
                )
                Text(
                    Fmt.km(s.distanceKm),
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = colors.muted,
                )
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text(
                    Fmt.scheduleClock(0, s.arrClock),
                    style = MaterialTheme.typography.headlineSmall.tabular(),
                    color = colors.amber,
                )
                Text(
                    "${s.toCode} · ${s.toName.ifBlank { s.toCode }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onBg,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

@Composable
private fun RunDaysChipsRow(mask: Int, todayIst: java.time.LocalDate) {
    val colors = RailTheme.colors
    val todayIdx = todayIst.dayOfWeek.value - 1 // 0 = Mon .. 6 = Sun
    val runsToday = (mask and (1 shl todayIdx)) != 0
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Fmt.WEEKDAY_LETTERS.forEachIndexed { idx, letter ->
            val active = (mask and (1 shl idx)) != 0
            val isToday = idx == todayIdx
            Surface(
                modifier = Modifier.size(24.dp),
                shape = RoundedCornerShape(6.dp),
                color = when {
                    active && isToday -> colors.amber
                    active -> colors.amberContainer
                    else -> colors.surface2
                },
                border = BorderStroke(
                    width = if (isToday) 1.5.dp else 1.dp,
                    color = when {
                        active -> colors.amber.copy(alpha = if (isToday) 1f else 0.55f)
                        isToday -> colors.muted
                        else -> colors.outline
                    },
                ),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        letter,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        ),
                        color = when {
                            active && isToday -> colors.onAmber
                            active -> colors.amber
                            else -> colors.muted.copy(alpha = 0.45f)
                        },
                    )
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = if (runsToday) Fmt.runDaysShort(mask) else "${Fmt.runDaysShort(mask)} · Not today",
            style = MaterialTheme.typography.labelSmall.tabular(),
            color = if (runsToday) colors.muted else colors.red,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DayDividerBadge(day: Int) {
    val colors = RailTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(colors.outline),
        )
        Surface(
            modifier = Modifier.padding(horizontal = 10.dp),
            shape = CircleShape,
            color = colors.surface2,
            border = BorderStroke(1.dp, colors.outline),
        ) {
            Text(
                "DAY $day",
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = colors.muted,
            )
        }
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(colors.outline),
        )
    }
}

@Composable
private fun TimelineStopPickerRow(
    stop: RouteStop,
    originDepClockMin: Int,
    isFirst: Boolean,
    isLast: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = RailTheme.colors
    val cardBg by animateColorAsState(
        targetValue = if (selected) colors.amberContainer else colors.surface1,
        label = "stopBg",
    )
    val cardBorder by animateColorAsState(
        targetValue = if (selected) colors.amber else colors.outline,
        label = "stopBorder",
    )
    val halt = Fmt.haltDuration(stop.arrMin, stop.depMin)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
    ) {
        // Vertical railway track spine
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
                    .size(if (selected) 16.dp else 11.dp)
                    .clip(CircleShape)
                    .background(if (selected) colors.amber else colors.surface3),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = colors.onAmber,
                        modifier = Modifier.size(11.dp),
                    )
                }
            }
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
                .padding(vertical = 4.dp)
                .clip(RoundedCornerShape(15.dp))
                .clickable(onClick = onClick),
            shape = RoundedCornerShape(15.dp),
            color = cardBg,
            border = BorderStroke(if (selected) 1.5.dp else 1.dp, cardBorder),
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
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = colors.onBg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (selected) colors.amber.copy(alpha = 0.22f) else colors.surface2,
                        ) {
                            Text(
                                stop.code,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = if (selected) colors.amber else colors.muted,
                            )
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        buildString {
                            append("km ${"%.0f".format(Locale.US, stop.distanceKm)}")
                            if (halt != null) append(" · $halt")
                            if (selected) append(" · Boarding")
                        },
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = if (selected) colors.amber else colors.muted,
                    )
                }

                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    val arr = stop.schedArr
                    val dep = stop.schedDep
                    if (arr != null) {
                        Text(
                            "Arr ${Fmt.scheduleClock(originDepClockMin, arr)}${Fmt.daySuffix(originDepClockMin, arr)}",
                            style = MaterialTheme.typography.labelMedium.tabular(),
                            color = if (selected) colors.amber else colors.onBg,
                        )
                    }
                    if (dep != null && (arr == null || dep != arr)) {
                        Text(
                            "Dep ${Fmt.scheduleClock(originDepClockMin, dep)}${Fmt.daySuffix(originDepClockMin, dep)}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = colors.muted,
                        )
                    }
                    if (arr == null && dep == null) {
                        Text("--:--", style = MaterialTheme.typography.labelSmall.tabular(), color = colors.muted)
                    }
                }
            }
        }
    }
}
