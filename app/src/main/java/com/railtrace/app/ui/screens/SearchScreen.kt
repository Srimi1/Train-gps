package com.railtrace.app.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.railtrace.app.R
import com.railtrace.app.data.RailDb
import com.railtrace.app.data.StationSummary
import com.railtrace.app.data.TrainSummary
import com.railtrace.app.ui.AppViewModel
import com.railtrace.app.ui.Fmt
import com.railtrace.app.ui.PackProgressState
import com.railtrace.app.ui.TrainCategoryFilter
import com.railtrace.app.ui.components.Panel
import com.railtrace.app.ui.components.Pill
import com.railtrace.app.ui.components.RailLottieAnimation
import com.railtrace.app.ui.components.SegmentedToggle
import com.railtrace.app.ui.components.ShimmerCardSkeleton
import com.railtrace.app.ui.components.TrainNumberBadge
import com.railtrace.app.ui.theme.RailTheme
import com.railtrace.app.ui.theme.tabular
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun SearchScreen(
    vm: AppViewModel,
    initialQuery: String?,
    onInitialQueryConsumed: () -> Unit,
    onOpenTrain: (trainNo: String, boardCode: String?) -> Unit,
    showMsg: (String) -> Unit = {},
) {
    val colors = RailTheme.colors
    val homeState by vm.home.collectAsStateWithLifecycle()
    val packProgress by vm.packProgress.collectAsStateWithLifecycle()
    val trainResults by vm.search.collectAsStateWithLifecycle()
    val searchingTrains by vm.searching.collectAsStateWithLifecycle()
    val betweenResults by vm.betweenResults.collectAsStateWithLifecycle()
    val searchingBetween by vm.searchingBetween.collectAsStateWithLifecycle()
    val favorites by vm.favoriteNos.collectAsStateWithLifecycle()

    var mode by rememberSaveable { mutableIntStateOf(0) } // 0 = Train Search, 1 = Station-to-Station
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(TrainCategoryFilter.ALL) }
    var selectedDateOffset by rememberSaveable { mutableIntStateOf(0) }

    var fromCode by rememberSaveable { mutableStateOf("") }
    var fromName by rememberSaveable { mutableStateOf("") }
    var toCode by rememberSaveable { mutableStateOf("") }
    var toName by rememberSaveable { mutableStateOf("") }
    var pickingStationSlot by remember { mutableStateOf<String?>(null) } // "from" or "to"

    val todayIst = remember { LocalDate.now(ZoneId.of("Asia/Kolkata")) }
    val selectedDate = remember(todayIst, selectedDateOffset) {
        todayIst.plusDays(selectedDateOffset.coerceIn(0, 6).toLong())
    }
    val catalogVersion = homeState.dbVersion.ifBlank { RailDb.BUNDLED_VERSION }

    LaunchedEffect(initialQuery) {
        if (initialQuery != null) {
            mode = 0
            query = initialQuery
            onInitialQueryConsumed()
        }
    }

    LaunchedEffect(query, category, mode) {
        if (mode == 0) {
            delay(160)
            vm.search(query, favoritesOnly = category == TrainCategoryFilter.FAVORITES)
        }
    }

    LaunchedEffect(fromCode, toCode, mode) {
        if (mode == 1) {
            vm.searchBetweenStations(fromCode, toCode)
        }
    }

    val rawList = if (mode == 0) trainResults else betweenResults
    val isLoading = if (mode == 0) searchingTrains else searchingBetween
    val filtered = remember(rawList, category, favorites) {
        rawList.filter { category.matches(it, favorites) }
    }
    val runningOnDateCount = remember(filtered, selectedDate, mode) {
        if (mode == 1) filtered.count { it.runsOn(selectedDate) } else filtered.size
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 18.dp)) {
            Spacer(Modifier.height(14.dp))
            Text("Find a train", style = MaterialTheme.typography.headlineMedium, color = colors.onBg)
            Text(
                "Offline route search · times are scheduled, not live status",
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
            Spacer(Modifier.height(12.dp))

            SegmentedToggle(
                options = listOf("Train Search", "Station to Station"),
                selectedIndex = mode,
                onSelect = { mode = it },
                icons = listOf(Icons.Rounded.Train, Icons.Rounded.LocationOn),
            )
            Spacer(Modifier.height(12.dp))

            if (mode == 0) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Train number, name or code (e.g. 22439, 12951)", color = colors.muted) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.amber) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = colors.muted)
                            }
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                )
            } else {
                StationPairPickerCard(
                    fromCode = fromCode,
                    fromName = fromName,
                    toCode = toCode,
                    toName = toName,
                    onPickFrom = { pickingStationSlot = "from" },
                    onPickTo = { pickingStationSlot = "to" },
                    onSwap = {
                        val fc = fromCode; val fn = fromName
                        fromCode = toCode; fromName = toName
                        toCode = fc; toName = fn
                    },
                )
                Spacer(Modifier.height(8.dp))
                TravelDateChipRow(
                    todayIst = todayIst,
                    selectedOffset = selectedDateOffset,
                    onSelectOffset = { selectedDateOffset = it },
                )
            }

            Spacer(Modifier.height(10.dp))

            // Category Filter Chips
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(TrainCategoryFilter.entries) { cat ->
                    val selected = category == cat
                    FilterChip(
                        selected = selected,
                        onClick = { category = cat },
                        label = { Text(cat.label, style = MaterialTheme.typography.labelMedium) },
                        leadingIcon = if (cat == TrainCategoryFilter.FAVORITES) {
                            {
                                Icon(
                                    Icons.Rounded.Star,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.amber,
                            selectedLabelColor = colors.onAmber,
                            selectedLeadingIconColor = colors.onAmber,
                            containerColor = colors.surface1,
                            labelColor = colors.muted,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = colors.outline,
                            selectedBorderColor = colors.amber,
                        ),
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            val selDayLabel = Fmt.WEEKDAY_SHORT[selectedDate.dayOfWeek.value - 1].uppercase(Locale.US)
            Text(
                when {
                    isLoading -> "SEARCHING OFFLINE TIMETABLE…"
                    mode == 1 && (fromCode.isBlank() || toCode.isBlank()) -> "SELECT ORIGIN & DESTINATION STATIONS"
                    mode == 1 && runningOnDateCount < filtered.size ->
                        "$runningOnDateCount OF ${filtered.size} RUN ON $selDayLabel · $fromCode → $toCode"
                    mode == 1 -> "${filtered.size} DIRECT TRAIN${if (filtered.size == 1) "" else "S"} ($selDayLabel) · $fromCode → $toCode"
                    query.isBlank() && category == TrainCategoryFilter.FAVORITES -> "${filtered.size} FAVORITE TRAIN${if (filtered.size == 1) "" else "S"}"
                    query.isBlank() -> "FEATURED TRAINS · ${filtered.size} SHOWN"
                    else -> "${filtered.size} RESULT${if (filtered.size == 1) "" else "S"}"
                },
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = colors.muted,
            )
            Spacer(Modifier.height(4.dp))
        }

        if (isLoading && filtered.isEmpty()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(5) { ShimmerCardSkeleton() }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(filtered, key = { "${it.trainNo}-${it.boardStationCode ?: ""}" }) { train ->
                    DepartureBoardTrainCard(
                        train = train,
                        selectedDate = if (mode == 1) selectedDate else null,
                        isFavorite = favorites.contains(train.trainNo),
                        onToggleFavorite = { vm.toggleFavorite(train.trainNo) },
                        onClick = {
                            if (mode == 0 && query.trim().length >= 2) {
                                vm.recordSearch(query.trim())
                            } else if (mode == 1 && fromCode.isNotBlank() && toCode.isNotBlank()) {
                                vm.recordSearch("$fromCode-$toCode")
                            }
                            onOpenTrain(train.trainNo, train.boardStationCode)
                        },
                    )
                }

                if (filtered.isEmpty() && !isLoading) {
                    item {
                        SearchEmptyState(
                            mode = mode,
                            query = query,
                            category = category,
                            catalogVersion = catalogVersion,
                            packProgress = packProgress,
                            onCheckPackUpdate = {
                                vm.checkPackUpdate { msg ->
                                    showMsg(msg)
                                    if (mode == 0) {
                                        vm.search(query, favoritesOnly = category == TrainCategoryFilter.FAVORITES)
                                    } else {
                                        vm.searchBetweenStations(fromCode, toCode)
                                    }
                                }
                            },
                            onQuickQuery = { sample ->
                                mode = 0
                                category = TrainCategoryFilter.ALL
                                query = sample
                            },
                            onQuickPair = { f, fn, t, tn ->
                                mode = 1
                                category = TrainCategoryFilter.ALL
                                fromCode = f; fromName = fn
                                toCode = t; toName = tn
                            },
                        )
                    }
                }
            }
        }
    }

    val slot = pickingStationSlot
    if (slot != null) {
        StationPickerBottomSheet(
            title = if (slot == "from") "Select From Station" else "Select To Station",
            vm = vm,
            onDismiss = { pickingStationSlot = null },
            onSelect = { st ->
                if (slot == "from") {
                    fromCode = st.code
                    fromName = st.name
                } else {
                    toCode = st.code
                    toName = st.name
                }
                pickingStationSlot = null
            },
        )
    }
}

@Composable
private fun StationPairPickerCard(
    fromCode: String,
    fromName: String,
    toCode: String,
    toName: String,
    onPickFrom: () -> Unit,
    onPickTo: () -> Unit,
    onSwap: () -> Unit,
) {
    val colors = RailTheme.colors
    Panel(contentPadding = 12.dp, cornerRadius = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                StationFieldRow(
                    eyebrow = "FROM",
                    code = fromCode,
                    name = fromName,
                    placeholder = "Tap to pick boarding station",
                    onClick = onPickFrom,
                )
                HorizontalDivider(color = colors.outline, modifier = Modifier.padding(vertical = 6.dp))
                StationFieldRow(
                    eyebrow = "TO",
                    code = toCode,
                    name = toName,
                    placeholder = "Tap to pick destination station",
                    onClick = onPickTo,
                )
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onSwap),
                shape = CircleShape,
                color = colors.amberContainer,
                border = BorderStroke(1.dp, colors.amber.copy(alpha = 0.5f)),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.SwapVert,
                        contentDescription = "Swap stations",
                        tint = colors.amber,
                    )
                }
            }
        }
    }
}

@Composable
private fun StationFieldRow(
    eyebrow: String,
    code: String,
    name: String,
    placeholder: String,
    onClick: () -> Unit,
) {
    val colors = RailTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(eyebrow, style = MaterialTheme.typography.labelSmall, color = colors.muted)
        Spacer(Modifier.height(2.dp))
        if (code.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    code,
                    style = MaterialTheme.typography.titleMedium.tabular().copy(fontFamily = FontFamily.Monospace),
                    color = colors.amber,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onBg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StationPickerBottomSheet(
    title: String,
    vm: AppViewModel,
    onDismiss: () -> Unit,
    onSelect: (StationSummary) -> Unit,
) {
    val colors = RailTheme.colors
    val suggestions by vm.stationSuggestions.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(query) {
        delay(120)
        vm.searchStations(query)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface1,
        contentColor = colors.onBg,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = colors.onBg)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Station code or name (e.g. NDLS, Mumbai, BRC)", color = colors.muted) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.amber) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = colors.muted)
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                if (query.isBlank()) "MAJOR JUNCTIONS" else "${suggestions.size} MATCHING STATIONS",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
            Spacer(Modifier.height(6.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(suggestions, key = { it.code }) { st ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelect(st) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colors.surface2,
                            border = BorderStroke(1.dp, colors.outline),
                        ) {
                            Text(
                                st.code,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelLarge.tabular().copy(fontFamily = FontFamily.Monospace),
                                color = colors.amber,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                st.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onBg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val sub = listOf(st.state, st.zone).filter { it.isNotBlank() }.joinToString(" · ")
                            if (sub.isNotBlank()) {
                                Text(sub, style = MaterialTheme.typography.labelSmall, color = colors.muted)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TravelDateChipRow(
    todayIst: LocalDate,
    selectedOffset: Int,
    onSelectOffset: (Int) -> Unit,
) {
    val colors = RailTheme.colors
    val dayFmt = remember { DateTimeFormatter.ofPattern("EEE d", Locale.US) }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items((0..6).toList()) { off ->
            val dt = todayIst.plusDays(off.toLong())
            val label = when (off) {
                0 -> "Today · ${Fmt.WEEKDAY_SHORT[dt.dayOfWeek.value - 1]}"
                1 -> "Tomorrow · ${Fmt.WEEKDAY_SHORT[dt.dayOfWeek.value - 1]}"
                else -> dt.format(dayFmt)
            }
            val selected = selectedOffset == off
            FilterChip(
                selected = selected,
                onClick = { onSelectOffset(off) },
                label = { Text(label, style = MaterialTheme.typography.labelSmall.tabular()) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = colors.surface3,
                    selectedLabelColor = colors.amber,
                    containerColor = colors.surface1,
                    labelColor = colors.muted,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selected,
                    borderColor = colors.outline,
                    selectedBorderColor = colors.amber.copy(alpha = 0.7f),
                ),
            )
        }
    }
}

@Composable
private fun DepartureBoardTrainCard(
    train: TrainSummary,
    selectedDate: LocalDate? = null,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit,
) {
    val colors = RailTheme.colors
    val runsOnSelected = selectedDate?.let { train.runsOn(it) } ?: true
    val runDaysLabel = Fmt.runDaysShort(train.runDaysMask)
    Panel(
        contentPadding = 14.dp,
        cornerRadius = 18.dp,
        borderColor = if (runsOnSelected) colors.outline else colors.outline.copy(alpha = 0.5f),
        onClick = onClick,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TrainNumberBadge(train.trainNo)
            Spacer(Modifier.width(8.dp))
            Text(
                train.name,
                style = MaterialTheme.typography.titleMedium,
                color = if (runsOnSelected) colors.onBg else colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!runsOnSelected && selectedDate != null) {
                Spacer(Modifier.width(6.dp))
                Pill("Not on ${Fmt.WEEKDAY_SHORT[selectedDate.dayOfWeek.value - 1]}", colors.red)
            } else if (train.type.isNotBlank()) {
                Spacer(Modifier.width(6.dp))
                Pill(Fmt.categoryLabel(train.type), colors.blue)
            }
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = if (isFavorite) "Remove favorite" else "Add favorite",
                    tint = if (isFavorite) colors.gold else colors.muted,
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    Fmt.scheduleClock(0, train.depClock),
                    style = MaterialTheme.typography.headlineSmall.tabular(),
                    color = if (runsOnSelected) colors.onBg else colors.muted,
                )
                Text(
                    "${train.fromCode} · ${train.fromName.ifBlank { train.fromCode }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        Fmt.duration(train.durationMin),
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = if (runsOnSelected) colors.amber else colors.muted,
                    )
                    Spacer(Modifier.width(3.dp))
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = colors.muted,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    buildString {
                        append("${Fmt.km(train.distanceKm)} · ${train.nStops} stops")
                        if (runDaysLabel.isNotBlank()) append(" · $runDaysLabel")
                    },
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = colors.muted,
                    textAlign = TextAlign.Center,
                )
            }

            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text(
                    Fmt.scheduleClock(0, train.arrClock),
                    style = MaterialTheme.typography.headlineSmall.tabular(),
                    color = if (runsOnSelected) colors.onBg else colors.muted,
                )
                Text(
                    "${train.toCode} · ${train.toName.ifBlank { train.toCode }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

@Composable
private fun SearchEmptyState(
    mode: Int,
    query: String,
    category: TrainCategoryFilter,
    catalogVersion: String,
    packProgress: PackProgressState,
    onCheckPackUpdate: () -> Unit,
    onQuickQuery: (String) -> Unit,
    onQuickPair: (String, String, String, String) -> Unit,
) {
    val colors = RailTheme.colors
    val trimmed = query.trim()
    val isMissingLookup = mode == 0 && trimmed.isNotEmpty() && category != TrainCategoryFilter.FAVORITES
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        RailLottieAnimation(
            rawRes = R.raw.anim_empty_tracks,
            fallbackIcon = Icons.Rounded.Train,
            fallbackTint = colors.muted,
            size = 84.dp,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            when {
                category == TrainCategoryFilter.FAVORITES -> "No favorite trains saved yet"
                mode == 1 -> "Pick two stations to discover direct trains"
                trimmed.all { it.isDigit() } && trimmed.isNotEmpty() ->
                    "Train $trimmed isn't in offline catalog $catalogVersion"
                else -> "No trains match \"$trimmed\" in catalog $catalogVersion"
            },
            style = MaterialTheme.typography.titleMedium,
            color = colors.onBg,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            when {
                category == TrainCategoryFilter.FAVORITES ->
                    "Star any train from Search or Train Detail to keep it handy offline."
                mode == 1 -> "Try a popular corridor below or tap From / To above."
                else -> "Check the train number or check for a newer over-the-air database pack."
            },
            style = MaterialTheme.typography.bodySmall,
            color = colors.muted,
            textAlign = TextAlign.Center,
        )
        if (isMissingLookup) {
            Spacer(Modifier.height(14.dp))
            OutlinedButton(
                onClick = onCheckPackUpdate,
                enabled = !packProgress.running,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, colors.amber.copy(alpha = 0.6f)),
            ) {
                if (packProgress.running) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.amber,
                    )
                } else {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = colors.amber,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    if (packProgress.running) packProgress.stage.ifBlank { "Checking for update…" }
                    else "Check for database update",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.amber,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        if (mode == 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickChip("NDLS → MMCT") { onQuickPair("NDLS", "NEW DELHI", "MMCT", "MUMBAI CENTRAL") }
                QuickChip("HWH → NDLS") { onQuickPair("HWH", "HOWRAH JN", "NDLS", "NEW DELHI") }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickChip("22439") { onQuickQuery("22439") }
                QuickChip("12951") { onQuickQuery("12951") }
                QuickChip("Vande Bharat") { onQuickQuery("Vande Bharat") }
                QuickChip("Rajdhani") { onQuickQuery("Rajdhani") }
            }
        }
    }
}

@Composable
private fun QuickChip(label: String, onClick: () -> Unit) {
    val colors = RailTheme.colors
    Surface(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = colors.surface2,
        border = BorderStroke(1.dp, colors.amber.copy(alpha = 0.45f)),
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            style = MaterialTheme.typography.labelMedium.tabular(),
            color = colors.amber,
        )
    }
}
