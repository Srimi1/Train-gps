package com.railtrace.app.ui.screens

import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.railtrace.app.engine.RouteStop

@Composable
internal fun DestinationAlarm(
    stops: List<RouteStop>, boarding: Int, suggestedCode: String?, armed: Int?, onConfirm: (Int?) -> Unit,
) {
    val choices = remember(stops, boarding) { stops.indices.filter { it > boarding && stops[it].hasTime } }
    val suggested = choices.singleOrNull { stops[it].code == suggestedCode }
    var open by rememberSaveable(suggestedCode) { mutableStateOf(suggestedCode != null) }
    val label = when {
        armed != null -> "1 min before " + stops[armed].name + " · Edit"
        suggested != null -> "Set alarm for " + stops[suggested].name
        else -> "Destination alarm · Off"
    }
    TextButton(onClick = { open = true }, enabled = choices.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Rounded.NotificationsActive, null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
    if (!open || choices.isEmpty()) return
    var selected by remember(choices) { mutableStateOf(armed ?: suggested) }
    val list = rememberLazyListState(choices.indexOfFirst { it == selected }.coerceAtLeast(0))
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Destination alarm") },
        text = {
            Column {
                Text("Choose your stop. You’ll get one alert about a minute before arrival while tracking is on. Timing is estimated.")
                if (suggestedCode != null && suggested == null) {
                    Text("Check your ticket. $suggestedCode could not be matched to a single later stop.")
                }
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 252.dp).selectableGroup(), state = list) {
                    items(choices) { index ->
                        val stop = stops[index]
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(selected == index, role = Role.RadioButton) { selected = index }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected == index, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Text("${stop.name} (${stop.code})")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(enabled = selected != null, onClick = { onConfirm(selected); open = false }) {
                Text("Set 1 min alert")
            }
        },
        dismissButton = {
            TextButton(onClick = { onConfirm(null); open = false }) { Text("No alarm") }
        },
    )
}
