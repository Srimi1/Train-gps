package com.railtrace.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.railtrace.app.BuildConfig
import com.railtrace.app.sync.TransportPolicy
import com.railtrace.app.data.Settings
import com.railtrace.app.data.ThemeMode
import com.railtrace.app.ui.AppViewModel
import com.railtrace.app.ui.components.KeyValue
import com.railtrace.app.ui.components.Panel
import com.railtrace.app.ui.components.Pill
import com.railtrace.app.ui.components.isIgnoringBatteryOptimizations
import com.railtrace.app.ui.components.openBatteryOptimizationSettings
import com.railtrace.app.ui.theme.RailTheme
import com.railtrace.app.ui.theme.tabular
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    vm: AppViewModel,
    onOpenDebug: () -> Unit,
    showMsg: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val colors = RailTheme.colors
    val home by vm.home.collectAsStateWithLifecycle()
    val themeMode by vm.themeMode.collectAsStateWithLifecycle()
    val keepScreenOn by vm.keepScreenOn.collectAsStateWithLifecycle()
    val packProgress by vm.packProgress.collectAsStateWithLifecycle()
    val backendHealth by vm.backendHealth.collectAsStateWithLifecycle()

    var backendUrl by remember { mutableStateOf(Settings(ctx).backendUrl) }
    var editingUrl by remember { mutableStateOf(false) }
    var survey by remember { mutableStateOf(Settings(ctx).surveyEnabled) }
    var alarmKm by remember { mutableIntStateOf(Settings(ctx).defaultAlarmLeadKm) }
    var alarmMin by remember { mutableIntStateOf(Settings(ctx).defaultAlarmLeadMin) }
    var batteryOk by remember { mutableStateOf(isIgnoringBatteryOptimizations(ctx)) }
    var busy by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        vm.refreshHome()
        batteryOk = isIgnoringBatteryOptimizations(ctx)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Text("Settings", style = MaterialTheme.typography.headlineMedium, color = colors.onBg)
                Text(
                    "Appearance, wake-up alarms, Supabase sync & offline database",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }
        }

        // 1. Appearance & Display
        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Palette, contentDescription = null, tint = colors.amber, modifier = Modifier.size(20.dp))
                    Text("Appearance", style = MaterialTheme.typography.titleMedium, color = colors.onBg)
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ThemeMode.entries.forEach { mode ->
                        val selected = themeMode == mode
                        FilterChip(
                            selected = selected,
                            onClick = { vm.setThemeMode(mode) },
                            label = {
                                Text(
                                    mode.label,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.amber,
                                selectedLabelColor = colors.onAmber,
                                containerColor = colors.surface2,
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
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = colors.outline)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Keep screen on during Live Ride", style = MaterialTheme.typography.bodyLarge, color = colors.onBg)
                        Text(
                            "Prevents display sleep while watching live route telemetry",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.muted,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = keepScreenOn,
                        onCheckedChange = { vm.setKeepScreenOn(it) },
                    )
                }
            }
        }

        // 2. Alerts & Background Reliability
        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = colors.amber, modifier = Modifier.size(20.dp))
                    Text("Alerts & Reliability", style = MaterialTheme.typography.titleMedium, color = colors.onBg)
                }
                Spacer(Modifier.height(10.dp))
                Text("Default wake-up alarm distance lead", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 5, 10, 20).forEach { kmOpt ->
                        FilterChip(
                            selected = alarmKm == kmOpt,
                            onClick = {
                                alarmKm = kmOpt
                                Settings(ctx).defaultAlarmLeadKm = kmOpt
                            },
                            label = { Text(if (kmOpt == 0) "Off" else "$kmOpt km") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.amber,
                                selectedLabelColor = colors.onAmber,
                            ),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Default wake-up alarm time lead", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 10, 15, 30).forEach { minOpt ->
                        FilterChip(
                            selected = alarmMin == minOpt,
                            onClick = {
                                if (minOpt == 1) {
                                    alarmKm = 0
                                    Settings(ctx).defaultAlarmLeadKm = 0
                                }
                                alarmMin = minOpt
                                Settings(ctx).defaultAlarmLeadMin = minOpt
                            },
                            label = { Text("$minOpt min") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.amber,
                                selectedLabelColor = colors.onAmber,
                            ),
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = colors.outline)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.BatterySaver,
                        contentDescription = null,
                        tint = if (batteryOk) colors.green else colors.amber,
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Battery Optimization", style = MaterialTheme.typography.bodyLarge, color = colors.onBg)
                        Text(
                            if (batteryOk) "Unrestricted · background tracking protected"
                            else "Optimized · tap Configure for overnight trips",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.muted,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = {
                            openBatteryOptimizationSettings(ctx)
                            batteryOk = isIgnoringBatteryOptimizations(ctx)
                        },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(if (batteryOk) "Review" else "Configure", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        // 3. Supabase Backend & Community Cell-Tower Sync
        item {
            Panel(borderColor = if (survey) colors.amber.copy(alpha = 0.55f) else colors.outline) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CloudDone, contentDescription = null, tint = colors.blue, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Supabase Sync & Community", style = MaterialTheme.typography.titleMedium, color = colors.onBg, modifier = Modifier.weight(1f))
                    when {
                        backendHealth.checked && backendHealth.ok -> Pill("Live", colors.green, leadingDot = true)
                        backendHealth.checked -> Pill("Offline", colors.red)
                        else -> Pill("Ready", colors.blue)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "RailTrace runs 100% offline. Supabase powers optional opt-in cell-tower crowdsourcing and over-the-air database updates.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )

                val stats = backendHealth.stats
                if (stats != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SyncStatCell("Samples", "%,d".format(Locale.US, stats.samples), Modifier.weight(1f))
                        SyncStatCell("Devices", "%,d".format(Locale.US, stats.devices), Modifier.weight(1f))
                        SyncStatCell("Towers", "%,d".format(Locale.US, stats.towers), Modifier.weight(1f))
                    }
                }

                Spacer(Modifier.height(10.dp))
                if (editingUrl) {
                    OutlinedTextField(
                        value = backendUrl,
                        onValueChange = { backendUrl = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Supabase Edge Function URL") },
                        shape = RoundedCornerShape(14.dp),
                        textStyle = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (TransportPolicy.normalizeBackend(backendUrl, BuildConfig.DEBUG) == null) {
                                    showMsg("Enter an HTTPS endpoint or leave it blank")
                                } else {
                                    Settings(ctx).backendUrl = backendUrl
                                    backendUrl = Settings(ctx).backendUrl
                                    survey = Settings(ctx).surveyEnabled
                                    editingUrl = false
                                    vm.refreshHome()
                                    showMsg("Backend endpoint saved")
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Save")
                        }
                        OutlinedButton(
                            onClick = {
                                Settings(ctx).resetBackendToDefault()
                                survey = Settings(ctx).surveyEnabled
                                backendUrl = Settings(ctx).backendUrl
                                editingUrl = false
                                vm.refreshHome()
                                showMsg("Reset to default RailTrace Supabase backend")
                            },
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Reset default")
                        }
                    }
                } else {
                    KeyValue(
                        label = "Endpoint",
                        value = if (Settings(ctx).isUsingDefaultBackend) "RailTrace Supabase (ap-south-1)" else backendUrl.ifBlank { "(disabled)" },
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                busy = "health"
                                vm.testBackend { _, msg ->
                                    busy = null
                                    showMsg(msg)
                                }
                            },
                            enabled = busy == null,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(if (busy == "health") "Testing…" else "Test Connection")
                        }
                        OutlinedButton(
                            onClick = { editingUrl = true },
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Custom URL")
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = colors.outline)
                Spacer(Modifier.height(10.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Share cell-tower samples", style = MaterialTheme.typography.bodyLarge, color = colors.onBg)
                        Text(
                            if (survey) "Opted in · towers, approximate location, time and install ID" else "Off · no survey data uploaded",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (survey) colors.amber else colors.muted,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = survey,
                        enabled = Settings(ctx).isUsingDefaultBackend,
                        onCheckedChange = { checked ->
                            Settings(ctx).surveyEnabled = checked
                            survey = Settings(ctx).surveyEnabled
                            vm.refreshHome()
                        },
                    )
                }
                Spacer(Modifier.height(8.dp))
                KeyValue("Queued on device", "${home.surveyQueue}")
                KeyValue("Uploaded lifetime", "${home.uploadedTotal}")
                if (home.uploadSummary.isNotBlank()) KeyValue("Last sync", home.uploadSummary)
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        busy = "upload"
                        vm.uploadNow { msg ->
                            busy = null
                            showMsg(msg)
                        }
                    },
                    enabled = busy == null && survey,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                ) {
                    Icon(Icons.Rounded.CloudUpload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (busy == "upload") "Uploading…" else "Upload queued samples now")
                }
            }
        }

        // 4. Offline Database Pack Updater
        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Storage, contentDescription = null, tint = colors.blue, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Offline Database Pack", style = MaterialTheme.typography.titleMedium, color = colors.onBg)
                        Text(
                            "Installed: v${home.dbVersion.ifBlank { "…" }}",
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = colors.muted,
                        )
                    }
                    Pill("All-India", colors.blue)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Ships bundled inside the APK with SHA-256 verified OTA pack upgrades via Supabase Storage. The bundled database always remains as a safe fallback.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )

                if (packProgress.running) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            packProgress.stage,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.amber,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "${packProgress.percent}%",
                            style = MaterialTheme.typography.labelMedium.tabular(),
                            color = colors.amber,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { (packProgress.percent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = colors.amber,
                        trackColor = colors.surface3,
                    )
                }

                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        vm.checkPackUpdate { msg -> showMsg(msg) }
                    },
                    enabled = !packProgress.running,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (packProgress.running) "Updating…" else "Check for database update")
                }
            }
        }

        // 5. Engineering Diagnostics
        item {
            Panel(onClick = onOpenDebug) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.BugReport, contentDescription = null, tint = colors.amber)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Engineering Diagnostics", style = MaterialTheme.typography.titleMedium, color = colors.onBg)
                        Text(
                            "Live 2s engine telemetry, raw cell IDs, DB & Supabase sync",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.muted,
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.muted)
                }
            }
        }

        // 6. About & Attributions
        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("About RailTrace", style = MaterialTheme.typography.titleMedium, color = colors.onBg, modifier = Modifier.weight(1f))
                    TextButton(onClick = { vm.reopenOnboarding() }) {
                        Text("Setup guide", color = colors.amber)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) · Zero login, zero ads, zero analytics.\n\n" +
                        "Open Datasets\n" +
                        "• Timetables & stations: DataMeet Railways (CC BY-SA).\n" +
                        "• Cell towers: OpenCelliD (CC BY-SA 4.0), Mozilla Location Service (CC0) & opt-in RailTrace surveys.\n\n" +
                        "Positions are estimated from offline timetables, GPS fixes, and cell-tower crossings. Verify schedules with official Indian Railways sources before travelling.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }
        }
    }
}

@Composable
private fun SyncStatCell(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = RailTheme.colors
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = colors.surface2,
        border = BorderStroke(1.dp, colors.outline),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(value, style = MaterialTheme.typography.titleMedium.tabular(), color = colors.onBg, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.muted)
        }
    }
}
