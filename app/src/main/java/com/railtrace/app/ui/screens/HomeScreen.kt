package com.railtrace.app.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.railtrace.app.BuildConfig
import com.railtrace.app.data.RideRecord
import com.railtrace.app.data.TrainSummary
import com.railtrace.app.engine.RideSnapshot
import com.railtrace.app.tracking.ActiveRide
import com.railtrace.app.tracking.RideText
import com.railtrace.app.tracking.TrackingController
import com.railtrace.app.ui.AppViewModel
import com.railtrace.app.ui.Fmt
import com.railtrace.app.ui.HomeState
import com.railtrace.app.ui.components.IndiaVectorNetworkMap
import com.railtrace.app.ui.components.InstrumentCard
import com.railtrace.app.ui.components.MonochromeTrainSchematic
import com.railtrace.app.ui.components.Panel
import com.railtrace.app.ui.components.Pill
import com.railtrace.app.ui.components.RailTraceMark
import com.railtrace.app.ui.components.SectionTitle
import com.railtrace.app.ui.components.StatusPill
import com.railtrace.app.ui.components.TrainNumberBadge
import com.railtrace.app.ui.delayColor
import com.railtrace.app.ui.theme.RailTheme
import com.railtrace.app.ui.theme.tabular
import java.util.Locale

@Composable
fun HomeScreen(
    vm: AppViewModel,
    onFindTrain: (String?) -> Unit,
    onOpenTrain: (String) -> Unit,
    onOpenLive: () -> Unit,
    onOpenRideDetail: (Long) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val home by vm.home.collectAsStateWithLifecycle()
    val active by TrackingController.active.collectAsStateWithLifecycle()
    val snap by TrackingController.snapshot.collectAsStateWithLifecycle()
    val colors = RailTheme.colors
    val ride = active

    LaunchedEffect(ride?.rideId) { vm.refreshHome() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Minimal Monochrome Brand Header
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                RailTraceMark(size = 38.dp, livePulse = true)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "RailTrace",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBg,
                    )
                    Text(
                        "Onboard tracking · GPS + offline 2D vector",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = colors.surface1,
                    border = BorderStroke(1.dp, colors.outline),
                ) {
                    Text(
                        "v${BuildConfig.VERSION_NAME}",
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = colors.muted,
                    )
                }
            }
        }

        // Active Ride Monochrome Instrument Hero OR 2D Offline Vector Base
        if (ride != null) {
            item { ActiveRideHeroCard(ride, snap, onOpenLive) }
            item { SearchTriggerBar(onClick = { onFindTrain(null) }) }
        } else {
            item { SearchTriggerBar(onClick = { onFindTrain(null) }) }

            // Flagship 100% Offline 2D Monochrome India Rail Vector Map
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.mapBg,
                    border = BorderStroke(1.dp, colors.outline),
                ) {
                    IndiaVectorNetworkMap(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(276.dp),
                        onSelectHub = { code -> onFindTrain(code) },
                    )
                }
            }

            // Minimalist 2D Architectural Wireframe Train Schematic Card
            item {
                InstrumentCard(contentPadding = 12.dp, cornerRadius = 16.dp, onClick = { onFindTrain(null) }) {
                    MonochromeTrainSchematic(
                        height = 76.dp,
                        speedKmh = null,
                        stopped = false,
                        showSpeedBadge = true,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Track your onboard journey offline",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.onBg,
                            )
                            Text(
                                "GPS fix + explicitly labeled cell or timetable estimates",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.muted,
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colors.amber,
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = "Search trains",
                                tint = colors.onAmber,
                                modifier = Modifier.padding(8.dp).size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        // Pinned / Favorite Trains Strip
        if (home.favorites.isNotEmpty()) {
            item { SectionTitle("Favorite trains") }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(home.favorites, key = { it.trainNo }) { train ->
                        FavoriteTrainChip(train = train, onClick = { onOpenTrain(train.trainNo) })
                    }
                }
            }
        }

        // Recent Searches Chips
        if (home.recentSearches.isNotEmpty()) {
            item { SectionTitle("Recent searches") }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(home.recentSearches, key = { it }) { q ->
                        Surface(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { onFindTrain(q) },
                            shape = CircleShape,
                            color = colors.surface1,
                            border = BorderStroke(1.dp, colors.outline),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = colors.muted,
                                    modifier = Modifier.size(15.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(q, style = MaterialTheme.typography.labelMedium, color = colors.onBg)
                            }
                        }
                    }
                }
            }
        }

        if (home.error != null) {
            item {
                Panel(borderColor = colors.red.copy(alpha = 0.55f)) {
                    Text("Offline database notice", style = MaterialTheme.typography.titleMedium, color = colors.red)
                    Spacer(Modifier.height(4.dp))
                    Text(home.error ?: "", style = MaterialTheme.typography.bodySmall, color = colors.muted)
                }
            }
        }

        // Recent Rides Section
        if (home.recent.isNotEmpty()) {
            item {
                SectionTitle(
                    text = "Recent rides",
                    trailing = {
                        TextButton(
                            onClick = onOpenHistory,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text("See all", style = MaterialTheme.typography.labelMedium, color = colors.onBg)
                        }
                    },
                )
            }
            items(home.recent.take(4), key = { it.id }) { r ->
                RecentRideCard(record = r, onClick = { onOpenRideDetail(r.id) })
            }
        }

        // Compact Offline Readiness Footer Card
        item {
            OfflineReadinessFooter(home = home, onOpenSettings = onOpenSettings)
        }
    }
}

@Composable
private fun ActiveRideHeroCard(
    ride: ActiveRide,
    snap: RideSnapshot?,
    onOpenLive: () -> Unit,
) {
    val colors = RailTheme.colors
    val nextStop = snap?.nextStopIdx?.let { ride.route.stops.getOrNull(it) }
    val rawFrac = if (ride.route.totalKm > 0.0 && snap != null) {
        (snap.progressKm / ride.route.totalKm).coerceIn(0.0, 1.0).toFloat()
    } else 0f
    val animFrac by animateFloatAsState(
        targetValue = rawFrac,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "homeProgress",
    )
    val remKm = if (nextStop != null) (nextStop.distanceKm - snap.progressKm).coerceAtLeast(0.0) else null
    val countdown = RideText.countdownText(snap?.nextEtaAt, snap?.now ?: System.currentTimeMillis())

    InstrumentCard(
        containerColor = colors.surface1,
        borderColor = colors.inkBorder,
        contentPadding = 16.dp,
        cornerRadius = 16.dp,
        onClick = onOpenLive,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TrainNumberBadge(ride.trainNo)
            Spacer(Modifier.width(8.dp))
            Text(
                ride.route.name,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onBg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            StatusPill(snap)
        }

        Spacer(Modifier.height(10.dp))

        MonochromeTrainSchematic(
            height = 68.dp,
            speedKmh = snap?.speedKmh,
            stopped = snap?.arrived == true || snap?.speedKmh == null || snap.speedKmh < 2f,
            showSpeedBadge = true,
        )

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = colors.outline)
        Spacer(Modifier.height(10.dp))

        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (snap?.arrived == true) "ARRIVED" else "NEXT STOP",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    if (snap?.arrived == true) {
                        ride.route.stops.last().name
                    } else {
                        nextStop?.let { "${it.name} (${it.code})" } ?: "Acquiring route position…"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onBg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    buildString {
                        append(RideText.delayPhrase(snap?.delayMin))
                        if (remKm != null && snap?.arrived != true) append(" · ${Fmt.km(remKm)} left")
                    },
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = delayColor(snap?.delayMin),
                )
            }
            if (snap != null && !snap.arrived && nextStop != null) {
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        RideText.etaClock(snap.nextEtaAt),
                        style = MaterialTheme.typography.headlineMedium.tabular(),
                        color = colors.onBg,
                    )
                    if (countdown != null) {
                        Text(
                            countdown,
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = colors.muted,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(
            progress = { animFrac },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = colors.onBg,
            trackColor = colors.surface3,
        )

        Spacer(Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Surface(
                shape = CircleShape,
                color = colors.surface2,
                border = BorderStroke(1.dp, colors.outline),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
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
            val speedText = Fmt.speedKmh(snap?.speedKmh)
            if (speedText != null) {
                Surface(
                    shape = CircleShape,
                    color = colors.surface2,
                    border = BorderStroke(1.dp, colors.outline),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Rounded.Speed, contentDescription = null, tint = colors.onBg, modifier = Modifier.size(13.dp))
                        Text(speedText, style = MaterialTheme.typography.labelSmall.tabular(), color = colors.onBg)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Text(
                "${(animFrac * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium.tabular(),
                color = colors.muted,
            )
        }

        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onOpenLive,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.amber,
                contentColor = colors.onAmber,
            ),
        ) {
            Text("Open Live Track & 2D Map", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SearchTriggerBar(onClick: () -> Unit) {
    val colors = RailTheme.colors
    InstrumentCard(
        containerColor = colors.surface1,
        borderColor = colors.outline,
        contentPadding = 13.dp,
        cornerRadius = 14.dp,
        onClick = onClick,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(colors.surface2),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.onBg, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(
                "Search train number, name, or station…",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.muted)
        }
    }
}

@Composable
private fun FavoriteTrainChip(train: TrainSummary, onClick: () -> Unit) {
    val colors = RailTheme.colors
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = colors.surface1,
        border = BorderStroke(1.dp, colors.outline),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.Star,
                contentDescription = null,
                tint = colors.onBg,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(8.dp))
            Column {
                Text(
                    train.trainNo,
                    style = MaterialTheme.typography.labelLarge.tabular(),
                    color = colors.onBg,
                )
                Text(
                    train.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun RecentRideCard(record: RideRecord, onClick: () -> Unit) {
    val colors = RailTheme.colors
    Panel(contentPadding = 14.dp, cornerRadius = 14.dp, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TrainNumberBadge(record.trainNo)
                    Text(
                        record.trainName,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onBg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Boarded ${record.boardName.ifBlank { record.boardCode }} · ${Fmt.dateTime(record.startedAt)}",
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "${Fmt.rideDuration(record.startedAt, record.endedAt)} · ${record.markCount} crossing${if (record.markCount == 1) "" else "s"}",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = colors.muted,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (record.delayMin != null) {
                Pill(RideText.shortDelayBadge(record.delayMin), delayColor(record.delayMin))
            }
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.muted)
        }
    }
}

@Composable
private fun OfflineReadinessFooter(home: HomeState, onOpenSettings: () -> Unit) {
    val colors = RailTheme.colors
    Panel(contentPadding = 14.dp, cornerRadius = 14.dp, onClick = onOpenSettings) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Storage, contentDescription = null, tint = colors.onBg, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Offline DB ${home.dbVersion.ifBlank { "…" }}",
                    style = MaterialTheme.typography.labelLarge.tabular(),
                    color = colors.onBg,
                )
                Text(
                    if (home.loading) "Loading all-India dataset…"
                    else "%,d trains · %,d stations · %,d towers".format(
                        Locale.US,
                        home.trains,
                        home.stations,
                        home.towers,
                    ),
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            val syncColor = if (home.backendConfigured) colors.green else colors.muted
            Surface(
                shape = CircleShape,
                color = syncColor.copy(alpha = 0.14f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = if (home.backendConfigured) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = syncColor,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        if (home.backendConfigured) "Supabase" else "Offline",
                        style = MaterialTheme.typography.labelSmall,
                        color = syncColor,
                    )
                }
            }
        }
    }
}
