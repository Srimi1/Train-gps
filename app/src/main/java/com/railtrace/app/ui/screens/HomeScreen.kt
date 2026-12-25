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
import androidx.compose.ui.graphics.Color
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
import com.railtrace.app.ui.components.AnimatedExpressTrainBanner
import com.railtrace.app.ui.components.EditorialHeroHeadline
import com.railtrace.app.ui.components.EditorialOffsetCard
import com.railtrace.app.ui.components.Interactive360Globe
import com.railtrace.app.ui.components.MySkapBrandMark
import com.railtrace.app.ui.components.NavyGradientBand
import com.railtrace.app.ui.components.Panel
import com.railtrace.app.ui.components.Pill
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
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // MySkap-inspired Editorial Brand Header
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                MySkapBrandMark(size = 38.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "RailTrace",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.onBg,
                    )
                    Text(
                        "Onboard tracking · GPS + offline estimates",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                }
                Pill("v${BuildConfig.VERSION_NAME}", colors.amber)
            }
        }

        // Active Ride Deep-Navy Hero OR MySkap Editorial Hero + 360° Interactive India Globe
        if (ride != null) {
            item { ActiveRideHeroCard(ride, snap, onOpenLive) }
            item { SearchTriggerBar(onClick = { onFindTrain(null) }) }
        } else {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    EditorialHeroHeadline(
                        topLine = "Keep your",
                        accentItalicLine = "journey in view.",
                    )
                    Text(
                        "Track your onboard journey using GPS and offline route data. Without a signal, see an explicitly labeled timetable or cell estimate.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    SearchTriggerBar(onClick = { onFindTrain(null) })
                }
            }

            // Interactive 360° Spinning 3D Globe with animated India Rail Corridors
            item {
                Interactive360Globe(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(252.dp),
                    initialZoom = 1.68f,
                    autoRotateDefault = true,
                    showControls = true,
                )
            }

            // Live 60fps Animated Express Train Scene
            item {
                EditorialOffsetCard(contentPadding = 10.dp, cornerRadius = 18.dp, onClick = { onFindTrain(null) }) {
                    AnimatedExpressTrainBanner(height = 82.dp)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Ready to board?",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.onBg,
                            )
                            Text(
                                "Search by train number or station-to-station corridor",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.muted,
                            )
                        }
                        Surface(
                            shape = CircleShape,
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
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
                            Text("See all", style = MaterialTheme.typography.labelMedium, color = colors.amber)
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

    val paperInk = Color(0xFFFFFDF7)
    val skyMuted = Color(0xFFBCE4FF)
    val goldAccent = Color(0xFFFFCC54)

    NavyGradientBand(contentPadding = 16.dp, cornerRadius = 20.dp, onClick = onOpenLive) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color(0xFF145CFF),
                border = BorderStroke(1.dp, Color(0xFF8ED3FF).copy(alpha = 0.6f)),
            ) {
                Text(
                    ride.trainNo,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelLarge.tabular(),
                    color = paperInk,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                ride.route.name,
                style = MaterialTheme.typography.titleMedium,
                color = paperInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            StatusPill(snap)
        }

        Spacer(Modifier.height(10.dp))

        // Live speed-reactive animated train inside the Deep Navy Hero Card
        AnimatedExpressTrainBanner(
            height = 68.dp,
            speedKmh = snap?.speedKmh,
            stopped = snap?.arrived == true,
        )

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = Color.White.copy(alpha = 0.16f))
        Spacer(Modifier.height(10.dp))

        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (snap?.arrived == true) "ARRIVED" else "NEXT STOP",
                    style = MaterialTheme.typography.labelSmall,
                    color = skyMuted,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    if (snap?.arrived == true) {
                        ride.route.stops.last().name
                    } else {
                        nextStop?.let { "${it.name} (${it.code})" } ?: "Acquiring route position…"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = paperInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                val delayOnNavy = when {
                    snap?.delayMin == null -> skyMuted
                    snap.delayMin >= 3 -> Color(0xFFFF8A8A)
                    snap.delayMin <= -3 -> Color(0xFF8ED3FF)
                    else -> Color(0xFF6EE7B7)
                }
                Text(
                    buildString {
                        append(RideText.delayPhrase(snap?.delayMin))
                        if (remKm != null && snap?.arrived != true) append(" · ${Fmt.km(remKm)} left")
                    },
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = delayOnNavy,
                )
            }
            if (snap != null && !snap.arrived && nextStop != null) {
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        RideText.etaClock(snap.nextEtaAt),
                        style = MaterialTheme.typography.headlineMedium.tabular(),
                        color = goldAccent,
                    )
                    if (countdown != null) {
                        Text(
                            countdown,
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = skyMuted,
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
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = goldAccent,
            trackColor = Color.White.copy(alpha = 0.2f),
        )

        Spacer(Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Surface(
                shape = CircleShape,
                color = Color.White.copy(alpha = 0.14f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Rounded.GpsFixed, contentDescription = null, tint = Color(0xFF6EE7B7), modifier = Modifier.size(13.dp))
                    Text(
                        RideText.sourceChip(snap),
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = paperInk,
                    )
                }
            }
            val speedText = Fmt.speedKmh(snap?.speedKmh)
            if (speedText != null) {
                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.14f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Rounded.Speed, contentDescription = null, tint = goldAccent, modifier = Modifier.size(13.dp))
                        Text(speedText, style = MaterialTheme.typography.labelSmall.tabular(), color = goldAccent)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Text(
                "${(animFrac * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium.tabular(),
                color = skyMuted,
            )
        }

        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onOpenLive,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = paperInk,
                contentColor = Color(0xFF0D347F),
            ),
        ) {
            Text("Open Live Track & 360° Globe", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SearchTriggerBar(onClick: () -> Unit) {
    val colors = RailTheme.colors
    EditorialOffsetCard(
        containerColor = colors.surface1,
        contentPadding = 14.dp,
        cornerRadius = 16.dp,
        onClick = onClick,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(colors.amberContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.amber, modifier = Modifier.size(19.dp))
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
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.onBg)
        }
    }
}

@Composable
private fun FavoriteTrainChip(train: TrainSummary, onClick: () -> Unit) {
    val colors = RailTheme.colors
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = colors.surface1,
        border = BorderStroke(1.2.dp, if (colors.isDark) colors.outline else colors.inkBorder.copy(alpha = 0.75f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.Star,
                contentDescription = null,
                tint = colors.gold,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            Column {
                Text(
                    train.trainNo,
                    style = MaterialTheme.typography.labelLarge.tabular(),
                    color = colors.amber,
                )
                Text(
                    train.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onBg,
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
    Panel(contentPadding = 14.dp, cornerRadius = 16.dp, onClick = onClick) {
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
    Panel(contentPadding = 14.dp, cornerRadius = 16.dp, onClick = onOpenSettings) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Storage, contentDescription = null, tint = colors.amber, modifier = Modifier.size(20.dp))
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
