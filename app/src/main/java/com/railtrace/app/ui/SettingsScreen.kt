package com.railtrace.app.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.railtrace.app.BuildConfig
import com.railtrace.app.data.Settings

@Composable
fun SettingsScreen(vm: AppViewModel, onOpenDebug: () -> Unit, showMsg: (String) -> Unit) {
    val ctx = LocalContext.current
    val home by vm.home.collectAsStateWithLifecycle()
    var backend by remember { mutableStateOf(Settings(ctx).backendUrl) }
    var survey by remember { mutableStateOf(Settings(ctx).surveyEnabled) }
    var busy by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { vm.refreshHome() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Text("Settings", style = MaterialTheme.typography.displaySmall, color = Palette.OnBg)
                Text(
                    "Backend, community data sharing and the offline database",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.Muted,
                )
            }
        }

        item {
            Panel {
                Text("Backend (optional)", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "RailTrace works fully offline. Add the URL of your deployed Cloudflare Worker to upload cell-tower samples and receive database packs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.Muted,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = backend,
                    onValueChange = { backend = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("https://railtrace.example.workers.dev", color = Palette.Muted) },
                    shape = RoundedCornerShape(14.dp),
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = {
                            Settings(ctx).backendUrl = backend
                            backend = Settings(ctx).backendUrl
                            showMsg(if (backend.isBlank()) "Backend URL cleared" else "Backend URL saved")
                        },
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("Save")
                    }
                    OutlinedButton(
                        onClick = {
                            Settings(ctx).backendUrl = backend
                            backend = Settings(ctx).backendUrl
                            busy = "health"
                            vm.testBackend { ok, msg ->
                                busy = null
                                showMsg(if (ok) "Backend reachable: $msg" else "Backend check failed: $msg")
                            }
                        },
                        enabled = busy == null,
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(if (busy == "health") "Checking…" else "Test connection")
                    }
                }
            }
        }

        item {
            Panel(borderColor = if (survey) Palette.Amber.copy(alpha = 0.5f) else Palette.Outline) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Share cell-tower samples", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (survey) "On" else "Off (default)",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (survey) Palette.Amber else Palette.Muted,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = survey,
                        onCheckedChange = { checked ->
                            survey = checked
                            Settings(ctx).surveyEnabled = checked
                            vm.refreshHome()
                        },
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "While you ride, RailTrace can record the cell-tower IDs your phone sees together with your GPS position, then upload them in batches to your backend. These samples map towers to railway stations so cell-only tracking improves for everyone.\n\nNothing leaves the phone unless this switch is on and a backend URL is set. Samples upload while tracking (every minute, in batches of 40+) and when you press the button below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.Muted,
                )
                Spacer(Modifier.height(10.dp))
                KeyValue("Queued samples", "${home.surveyQueue}")
                KeyValue("Uploaded so far", "${home.uploadedTotal}")
                if (home.uploadSummary.isNotBlank()) KeyValue("Last upload", home.uploadSummary)
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        busy = "upload"
                        vm.uploadNow { msg ->
                            busy = null
                            showMsg(msg)
                        }
                    },
                    enabled = busy == null,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.CloudUpload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (busy == "upload") "Uploading…" else "Upload queued samples now")
                }
            }
        }

        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Offline database", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Installed: ${home.dbVersion.ifBlank { "checking…" }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Palette.Muted,
                        )
                    }
                    Pill("All-India", Palette.Blue)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "The bundled database ships inside the APK. If your backend publishes a newer pack, it is downloaded, checksum-verified and installed here; the bundled copy stays as a fallback.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.Muted,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        busy = "pack"
                        vm.checkPackUpdate { msg ->
                            busy = null
                            showMsg(msg)
                        }
                    },
                    enabled = busy == null,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (busy == "pack") "Checking…" else "Check for database update")
                }
            }
        }

        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Diagnostics", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Live engine state, cell labels and database metadata",
                            style = MaterialTheme.typography.bodySmall,
                            color = Palette.Muted,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    OutlinedButton(
                        onClick = onOpenDebug,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Palette.Outline),
                    ) {
                        Icon(Icons.Rounded.BugReport, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Open")
                    }
                }
            }
        }

        item {
            Panel {
                Text("About RailTrace", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Version ${BuildConfig.VERSION_NAME} · personal sideload build. Everything needed for tracking runs on the phone: no account, no ads, no analytics.\n\n" +
                        "Offline data\n" +
                        "• Timetables, stations and trains: DataMeet Railways community dataset (CC BY-SA).\n" +
                        "• Cell towers: OpenCelliD (CC BY-SA 4.0) and Mozilla Location Service final export (CC0), plus optional crowdsourced samples.\n\n" +
                        "Position comes from GPS when available, otherwise from the nearest cell tower's stations matched against the route and timetable. Timetables can change — always check official railway information before travelling.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.Muted,
                )
            }
        }
    }
}
