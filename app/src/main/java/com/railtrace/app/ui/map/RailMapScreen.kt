package com.railtrace.app.ui.map

import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.viewmodel.compose.viewModel
import com.railtrace.app.journey.RailNetwork
import com.railtrace.app.journey.ScheduledJourney
import com.railtrace.app.journey.TicketJourney
import com.railtrace.app.journey.TicketSearch
import com.railtrace.app.ui.components.RailTraceMark
import com.railtrace.app.ui.components.rememberReducedMotion
import com.railtrace.app.ui.theme.RailTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val JourneyDate = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)
private val TimeLabel = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH).withZone(RailNetwork.IndianRailways.zone)
internal fun journeyTime(ms: Long): String = TimeLabel.format(Instant.ofEpochMilli(ms))

@Composable
internal fun RailMapScreen(
    initialTrain: String? = null,
    onBack: (() -> Unit)? = null,
    onOpenTrain: ((String, String?, String?) -> Unit)? = null,
) {
    val vm: RailMapViewModel = viewModel()
    val fleet by vm.fleet.collectAsStateWithLifecycle()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val resumed = lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    val reduced = rememberReducedMotion()
    val colors = RailTheme.colors
    var imported by remember(initialTrain) { mutableStateOf<List<TicketOption>>(emptyList()) }
    var selection by remember(initialTrain) { mutableStateOf<FollowJourney?>(null) }
    var number by rememberSaveable(initialTrain) { mutableStateOf(initialTrain.orEmpty()) }
    var date by rememberSaveable(initialTrain) { mutableStateOf("") }
    var showViewer by remember { mutableStateOf(false) }
    val selected = selection

    LaunchedEffect(resumed) { if (resumed) vm.start() else vm.stop() }
    DisposableEffect(vm) { onDispose { vm.stop() } }
    BackHandler(enabled = selected != null && !showViewer) { selection = null }

    Column(Modifier.fillMaxSize().background(colors.bg)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected == null) RailTraceMark(size = 30.dp, livePulse = false)
            Column(Modifier.weight(1f)) {
                val service = selected?.journey?.service
                Text(
                    if (service == null) "RailTrace" else "${service.trainNo} · ${service.name}",
                    style = if (service == null) MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold, letterSpacing = (-.6).sp,
                    ) else MaterialTheme.typography.titleMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, color = colors.onBg,
                )
                if (selected != null && service != null) {
                    Text(
                        if (selected.boardingCode != null && selected.destinationCode != null && selected.boardDate != null)
                            "${selected.boardingCode} → ${selected.destinationCode}  ·  Board ${selected.boardDate.format(JourneyDate)}"
                        else "${service.fromCode} → ${service.toCode}  ·  ${selected.journey.key.originDate.format(JourneyDate)}",
                        color = colors.muted, style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            if (vm.privatePilot) IconButton(onClick = { showViewer = true }) {
                Icon(Icons.Rounded.VpnKey, "Pilot viewer access", tint = colors.onBg)
            }
            if (selected != null) IconButton(onClick = { selection = null }) {
                Icon(Icons.Rounded.Search, "Find a train", tint = colors.onBg)
            }
            if (onBack != null) IconButton(onClick = onBack) {
                Icon(Icons.Rounded.Close, "Close map", tint = colors.onBg)
            }
        }
        val feedNote = when {
            fleet.error -> "Live updates unavailable. Reopen the map to retry."
            fleet.feedStatus == "not_enrolled" -> "Check the viewer code and pilot hours."
            fleet.feedStatus == "limit" -> "Live updates paused. The pilot has reached its usage limit."
            fleet.feedStatus == "unavailable" -> "Waiting for the live feed. Check your connection."
            vm.privatePilot && fleet.feedStatus == "ok" && selected == null -> "Private viewer connected"
            else -> null
        }
        if (feedNote != null) Text(
            feedNote, Modifier.padding(horizontal = 18.dp, vertical = 5.dp),
            style = MaterialTheme.typography.bodySmall, color = colors.muted,
        )
        if (selected == null) {
            TrainFinder(vm, number, date, { number = it }, { date = it }, reduced, imported, { imported = it }) {
                selection = it
                number = it.journey.key.trainNo
            }
        } else {
            TrainJourneyView(selected, fleet, reduced, resumed && !showViewer, onOpenTrain)
        }
    }
    if (showViewer) {
        var code by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showViewer = false },
            title = { Text("Pilot viewer access") },
            text = {
                OutlinedTextField(
                    code, { code = it.trim().take(36) }, singleLine = true,
                    label = { Text("Viewer code") },
                    visualTransformation = PasswordVisualTransformation(),
                    supportingText = { Text("Use the private code during pilot hours. Viewing works without location permission.") },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = code.length == 36 && runCatching { java.util.UUID.fromString(code) }.isSuccess,
                    onClick = { vm.setViewerCode(code); showViewer = false },
                ) { Text("Open pilot feed") }
            },
            dismissButton = {
                TextButton(onClick = { vm.setViewerCode(null); showViewer = false }) { Text("Close pilot feed") }
            },
        )
    }
}

private data class TicketOption(val ticket: TicketJourney, val match: FindResult?)

@Composable
private fun TrainFinder(
    vm: RailMapViewModel,
    number: String,
    date: String,
    setNumber: (String) -> Unit,
    setDate: (String) -> Unit,
    reduced: Boolean,
    imported: List<TicketOption>,
    setImported: (List<TicketOption>) -> Unit,
    onChoose: (FollowJourney) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val colors = RailTheme.colors
    val actionColors = ButtonDefaults.buttonColors(
        containerColor = if (colors.isDark) JourneyPaper else JourneyInk,
        contentColor = if (colors.isDark) JourneyInk else JourneyPaper,
    )
    val fieldShape = RoundedCornerShape(10.dp)
    var useTicket by rememberSaveable { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<FindResult?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var detected by remember { mutableStateOf<TicketJourney?>(null) }

    fun clear() {
        setImported(emptyList())
        result = null
        error = null
        detected = null
    }
    suspend fun open(journey: ScheduledJourney, found: FindResult, ticket: TicketJourney? = detected) {
        val followed = vm.follow(journey, found.route)
        if (followed != null) {
            val board = followed.route.stops.singleOrNull { it.hasTime && it.code == ticket?.boardingCode }
            val destination = followed.route.stops.singleOrNull {
                it.hasTime && it.code == ticket?.destinationCode && (board == null || it.seq > board.seq)
            }
            onChoose(followed.copy(boardingCode = board?.code, destinationCode = destination?.code,
                boardDate = ticket?.date))
        } else error = "Route unavailable. Try another train."
    }
    fun request(block: suspend () -> Unit) {
        if (loading) return
        loading = true
        focus.clearFocus()
        scope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "The timetable could not be opened. Try again."
            } finally {
                loading = false
            }
        }
    }
    fun resolveTicket(receipt: TicketJourney?): TicketJourney? {
        fun resolve(code: String?) = when (code) {
            "MUV", "BSBS" -> "BNRS"
            "MGS" -> "DDU"
            "ALD" -> "PRYJ"
            "ALY" -> "PRRB"
            else -> code
        }
        return receipt?.copy(boardingCode = resolve(receipt.boardingCode), destinationCode = resolve(receipt.destinationCode))
    }
    suspend fun lookup(receipt: TicketJourney?) {
        val ticket = resolveTicket(receipt)
        val train = ticket?.trainNo ?: TicketSearch.normalizeDigits(number.trim())
        val parsedDate = if (ticket == null && date.isNotBlank()) TicketSearch.parseDate(date) else null
        error = when {
            !Regex("[0-9]{5}").matches(train) -> "Enter a 5-digit train number."
            ticket == null && date.isNotBlank() && parsedDate == null -> "Enter a date like 30-12-2026."
            else -> null
        }
        if (error != null) return
        val found = vm.find(train, parsedDate, ticket)
        when {
            found == null -> error = "Train $train is missing from this timetable."
            found.choices.isEmpty() -> error = "No trip matches this date and boarding station."
            ticket == null && found.choices.size == 1 -> open(found.choices.single(), found)
            else -> {
                text = ""
                detected = ticket
                result = found
            }
        }
    }
    fun search() {
        clear()
        request {
            val ticket = if (useTicket) TicketSearch.parse(text) else null
            if (useTicket && ticket == null) {
                error = "Paste ticket text that includes a train number and date."
            } else lookup(ticket)
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            useTicket = true
            clear()
            text = ""
            request {
                val tickets = readTicketPdf(context, uri).orEmpty()
                if (tickets.isEmpty()) {
                    error = "Couldn’t read this ticket. Paste its text below or search by train number."
                } else {
                    val options = tickets.mapNotNull(::resolveTicket).distinct().map { entry ->
                        TicketOption(entry, vm.find(entry.trainNo, null, entry))
                    }
                    setImported(options)
                }
            }
        }
    }
    if (imported.isNotEmpty()) {
        BackHandler { clear() }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(if (imported.size > 1) "Choose your journey" else "Check your journey",
                style = MaterialTheme.typography.headlineLarge, color = colors.onBg)
            Text("Check boarding dates and stations before you follow. Times are in IST.",
                style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            for ((ticket, found) in imported) {
                HorizontalDivider(color = colors.outline)
                Text("${ticket.trainNo}  ·  ${ticket.date.format(JourneyDate)}",
                    style = MaterialTheme.typography.headlineSmall, color = colors.onBg)
                if (found == null || found.choices.isEmpty()) {
                    Text("No timetable match. Check the train number or enter it manually.", color = colors.muted)
                    continue
                }
                val board = found.route.stops.singleOrNull { it.hasTime && it.code == ticket.boardingCode }
                val end = found.route.stops.singleOrNull {
                    it.hasTime && it.code == ticket.destinationCode && (board == null || it.seq > board.seq)
                }
                for (choice in found.choices) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        fun clock(min: Int?) = if (min == null) "" else journeyTime(choice.startMs + min * 60_000L)
                        Text(board?.let { "Board  ${clock(it.schedDep)}   ${it.name} (${it.code})" }
                            ?: "Choose boarding station when tracking", color = colors.onBg)
                        Text(end?.let { "Arrive  ${clock(it.schedArr)}   ${it.name} (${it.code})" }
                            ?: "Choose destination when tracking", color = colors.onBg)
                        if (choice.key.originDate != ticket.date || board == null) {
                            Text("Train starts at ${found.service.fromCode} on ${choice.key.originDate.format(JourneyDate)}",
                                style = MaterialTheme.typography.bodySmall, color = colors.muted)
                        }
                    }
                    Button(
                        onClick = { request { open(choice, found, ticket) } }, enabled = !loading,
                        colors = actionColors, shape = fieldShape, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text("Follow ${ticket.trainNo}") }
                }
            }
            error?.let { Text(it, color = colors.onBg) }
            TextButton(onClick = { clear(); useTicket = false }, enabled = !loading) { Text("Clear tickets and search") }
        }
        return
    }
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        RailPanorama(reduced)
        val found = result
        Text(
            if (found == null) "Find your train" else "Choose your departure",
            style = MaterialTheme.typography.headlineLarge.copy(letterSpacing = (-1).sp),
            modifier = Modifier.padding(top = 5.dp), color = colors.onBg,
        )
        if (found == null) {
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                listOf("Train number", "Ticket PDF or text").forEachIndexed { index, label ->
                    val active = useTicket == (index == 1)
                    Column(
                        Modifier.weight(1f).selectable(
                            selected = active, enabled = !loading, role = Role.Tab,
                            onClick = {
                                useTicket = index == 1
                                if (!useTicket) text = ""
                                clear()
                            },
                        ),
                    ) {
                        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                            Text(label, style = MaterialTheme.typography.labelLarge,
                                color = if (active) colors.onBg else colors.muted)
                        }
                        HorizontalDivider(thickness = 2.dp, color = if (active) colors.onBg else colors.outline)
                    }
                }
            }
            if (useTicket) {
                Button(
                    onClick = {
                        try {
                            picker.launch(arrayOf("application/pdf"))
                        } catch (_: ActivityNotFoundException) {
                            error = "File picker unavailable. Paste your ticket text below."
                        }
                    },
                    enabled = !loading, shape = fieldShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    colors = actionColors,
                ) {
                    Icon(Icons.Rounded.PictureAsPdf, null, Modifier.size(20.dp))
                    Text(if (loading && text.isEmpty()) "Reading ticket…" else "Open ticket PDF", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
                }
                Text("Your ticket is read on this phone. Confirm your station alarm when you start onboard tracking.",
                    color = colors.muted, style = MaterialTheme.typography.bodySmall)
                error?.let { Text(it, color = colors.red, style = MaterialTheme.typography.bodyMedium) }
                OutlinedTextField(
                    text, { text = it.take(8_000); clear() }, Modifier.fillMaxWidth(),
                    label = { Text("Or paste ticket text") }, shape = fieldShape, minLines = 3, maxLines = 5, enabled = !loading,
                    supportingText = { Text("Include the train number, date and destination.") },
                )
                TextButton(enabled = !loading, onClick = {
                    val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    text = clip.primaryClip?.getItemAt(0)?.text?.toString()?.take(8_000).orEmpty()
                    clear()
                }) {
                    Icon(Icons.Rounded.ContentPaste, null, Modifier.size(16.dp))
                    Text("Paste ticket", Modifier.padding(start = 7.dp))
                }
            } else {
                OutlinedTextField(
                    number, { setNumber(TicketSearch.normalizeDigits(it).filter(Char::isDigit).take(5)); clear() },
                    Modifier.fillMaxWidth(), singleLine = true, label = { Text("Train number") },
                    textStyle = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = FontFamily.Monospace, letterSpacing = 2.sp,
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    enabled = !loading, placeholder = { Text("15126") }, shape = fieldShape,
                )
                OutlinedTextField(
                    date, { setDate(it.take(20)); clear() }, Modifier.fillMaxWidth(),
                    label = { Text("Origin date (optional)") }, placeholder = { Text("DD-MM-YYYY") },
                    supportingText = { Text("Leave blank for the current or next journey.") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
                    enabled = !loading, singleLine = true, shape = fieldShape,
                )
            }
            Button(
                onClick = ::search, enabled = !loading && (!useTicket || text.isNotBlank()), shape = fieldShape,
                modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                colors = actionColors,
            ) {
                Icon(Icons.Rounded.Search, null, Modifier.size(20.dp))
                Text(
                    if (loading) "Finding train…" else if (useTicket) "Read ticket" else "Find journey",
                    Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium,
                )
            }
        } else {
            Text("${found.service.trainNo} · ${found.service.name}", fontWeight = FontWeight.Bold)
            detected?.let { receipt ->
                Text("Boarding date · ${receipt.date.format(JourneyDate)}")
                Text("Check your stations before following. Confirm the alarm during onboard tracking.",
                    color = colors.muted, style = MaterialTheme.typography.bodyMedium)
            }
            for (choice in found.choices) {
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = !loading) { request { open(choice, found) } }
                        .padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        detected?.let { receipt ->
                            fun station(code: String?): String {
                                if (code == null) return "Not detected"
                                val stop = found.route.stops.firstOrNull { it.code == code && it.hasTime }
                                return if (stop == null) "$code (check station)" else "${stop.name} ($code)"
                            }
                            Text("Boarding · ${station(receipt.boardingCode)}", fontWeight = FontWeight.SemiBold)
                            Text("Destination · ${station(receipt.destinationCode)}", fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(bottom = 8.dp))
                        }
                        Text("Origin departure · ${choice.key.originDate.format(JourneyDate)}", fontWeight = FontWeight.SemiBold)
                        Text("${found.service.fromCode} → ${found.service.toCode}  ·  ${journeyTime(choice.startMs)} IST")
                    }
                    Text("Follow", color = colors.onBg, style = MaterialTheme.typography.labelLarge)
                }
            }
            TextButton(onClick = ::clear, enabled = !loading) { Text("Edit search") }
        }
        if (!useTicket || found != null) {
            error?.let { Text(it, color = colors.red, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}
