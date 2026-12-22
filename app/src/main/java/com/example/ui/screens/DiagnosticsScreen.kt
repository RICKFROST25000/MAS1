package com.example.ui.screens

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.model.LogSeverity
import com.example.core.model.StartupStepStatus
import com.example.core.model.UpstreamPins
import com.example.core.model.VpnProfile
import com.example.ui.FormatUtils
import com.example.ui.MainUiState
import com.example.ui.components.InfoRow
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryPill
import com.example.ui.theme.AmberTertiary
import com.example.ui.theme.CobaltSecondary
import com.example.ui.theme.EmeraldConnected
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RoseError

@Composable
fun DiagnosticsScreen(
    state: MainUiState,
    onRunProbe: (VpnProfile) -> Unit,
    onRefreshEngines: () -> Unit,
    onClearLogs: () -> Unit,
    onToggleDarkTheme: (Boolean) -> Unit,
    onToggleAutoReconnect: (Boolean) -> Unit,
    onToggleVerbose: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedSection by remember { mutableStateOf("engine") }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionHeader(
                title = "Diagnostics & System",
                subtitle = "Native engine checks, 10-step lifecycle, redacted logs, and upstream pins"
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("engine" to "Engines", "logs" to "Logs", "about" to "About").forEach { (key, label) ->
                    FilterChip(
                        selected = selectedSection == key,
                        onClick = { selectedSection = key },
                        label = { Text(label) },
                        modifier = Modifier.testTag("diag_tab_$key")
                    )
                }
            }
        }

        when (selectedSection) {
            "engine" -> {
                // Native Engine Availability Card
                item {
                    val engine = state.engineAvailability
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text("Native Engine Status", style = MaterialTheme.typography.titleMedium)
                                }
                                IconButton(
                                    onClick = onRefreshEngines,
                                    modifier = Modifier.testTag("refresh_engines_button")
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh engine availability")
                                }
                            }
                            InfoRow("Device ABIs", engine?.supportedDeviceAbis?.joinToString(", ") ?: "Detecting...", monospaceValue = true)
                            InfoRow("Selected ABI", engine?.selectedAbi ?: "Unsupported", monospaceValue = true)
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            EngineStatusItem("MasterDnsVPN Engine", engine?.masterDnsAvailable == true, engine?.masterDnsDetail ?: "Inspecting...")
                            EngineStatusItem("HEV SOCKS5 Tunnel", engine?.hevAvailable == true, engine?.hevDetail ?: "Inspecting...")
                        }
                    }
                }

                // Real SOCKS5 Listener Probe
                item {
                    val profile = state.selectedProfile
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Live SOCKS5 & UDP ASSOCIATE Probe", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Executes a real RFC 1928 handshake and UDP ASSOCIATE check against ${profile?.listenIp ?: "127.0.0.1"}:${profile?.listenPort ?: 18000}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = { profile?.let(onRunProbe) },
                                enabled = profile != null && !state.probeStatus.running,
                                modifier = Modifier.testTag("run_socks5_probe_button")
                            ) {
                                if (state.probeStatus.running) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(if (state.probeStatus.running) "Probing..." else "Run SOCKS5 Probe")
                            }
                            if (state.probeStatus.lastResult != null) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (state.probeStatus.isSuccess) EmeraldConnected.copy(alpha = 0.12f) else AmberTertiary.copy(alpha = 0.12f)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = state.probeStatus.lastResult,
                                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = if (state.probeStatus.isSuccess) EmeraldConnected else AmberTertiary
                                        )
                                        state.probeStatus.udpStatus?.let {
                                            Text(
                                                text = it,
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 10-Step Startup Lifecycle Checklist
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("10-Step VPN Startup Lifecycle", style = MaterialTheme.typography.titleMedium)
                            state.startupStages.forEach { stage ->
                                val (icon, color) = when (stage.status) {
                                    StartupStepStatus.PASSED -> Icons.Rounded.CheckCircle to EmeraldConnected
                                    StartupStepStatus.FAILED -> Icons.Rounded.ErrorOutline to RoseError
                                    StartupStepStatus.ACTIVE -> Icons.Rounded.Schedule to CobaltSecondary
                                    else -> Icons.Rounded.RadioButtonUnchecked to MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${stage.order}. ${stage.title}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (stage.detail.isNotBlank()) {
                                            Text(
                                                text = stage.detail,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = color
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            "logs" -> {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Secret-Redacted Logs (${state.logs.size})",
                            style = MaterialTheme.typography.titleMedium
                        )
                        OutlinedButton(
                            onClick = onClearLogs,
                            modifier = Modifier.testTag("clear_logs_button")
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Clear")
                        }
                    }
                }
                if (state.logs.isEmpty()) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Text(
                                text = "No diagnostic events recorded yet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(24.dp)
                            )
                        }
                    }
                } else {
                    items(state.logs, key = { it.id }) { log ->
                        val color = when (log.severity) {
                            LogSeverity.ERROR -> RoseError
                            LogSeverity.WARN -> AmberTertiary
                            LogSeverity.INFO -> MaterialTheme.colorScheme.primary
                            LogSeverity.DEBUG -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${FormatUtils.formatTime(log.timestampMs)} · [${log.tag}]",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.SemiBold),
                                        color = color
                                    )
                                    Text(
                                        text = log.profileId?.let { "P$it · ${log.severity.name}" } ?: log.severity.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = color
                                    )
                                }
                                Text(
                                    text = log.message,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            "about" -> {
                // Advanced Preferences
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("App Preferences", style = MaterialTheme.typography.titleMedium)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Dark Telemetry Theme", style = MaterialTheme.typography.bodyMedium)
                                Switch(checked = state.preferences.darkTheme, onCheckedChange = onToggleDarkTheme)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Auto-Recover Network Changes", style = MaterialTheme.typography.bodyMedium)
                                    Text("Monitor Wi-Fi/cellular handoffs via NetworkCallback", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(checked = state.preferences.autoReconnectOnNetworkChange, onCheckedChange = onToggleAutoReconnect)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Verbose Diagnostics", style = MaterialTheme.typography.bodyMedium)
                                Switch(checked = state.preferences.verboseDiagnostics, onCheckedChange = onToggleVerbose)
                            }
                        }
                    }
                }

                // Upstream Pins & Architecture Info
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("About & Pinned Upstream Sources", style = MaterialTheme.typography.titleMedium)
                            }
                            InfoRow("MasterDnsVPN Tag", UpstreamPins.MASTERDNS_TAG, monospaceValue = true)
                            InfoRow("MasterDnsVPN Commit", UpstreamPins.MASTERDNS_COMMIT, monospaceValue = true)
                            InfoRow("HEV SOCKS5 Tunnel", "v${UpstreamPins.HEV_TAG}", monospaceValue = true)
                            InfoRow("HEV JNI Contract", UpstreamPins.HEV_JNI_CLASS, monospaceValue = true)
                            InfoRow("Supported ABIs", UpstreamPins.SUPPORTED_ABIS.joinToString(", "), monospaceValue = true)
                            InfoRow("Default Local SOCKS5", "${UpstreamPins.DEFAULT_LISTEN_IP}:${UpstreamPins.DEFAULT_LISTEN_PORT}", monospaceValue = true)
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Text(
                                text = "Architecture Note: This client preserves a single authoritative packet duplication layer inside MasterDnsVPN (1–12 normal, normal–12 setup). HEV operates strictly as the TUN-to-SOCKS5 forwarding layer. One Android VpnService tunnel runs at a time across three independently stored profiles.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Native Packaging Note: Executables are never renamed to .so files. Use the included GitHub Actions workflow (.github/workflows/build-vpn-apk.yml) to build genuine ABI-matched MasterDnsVPN and HEV artifacts.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun EngineStatusItem(
    name: String,
    available: Boolean,
    detail: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            TelemetryPill(
                text = if (available) "VERIFIED" else "NOT BUNDLED",
                color = if (available) EmeraldConnected else AmberTertiary
            )
        }
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
