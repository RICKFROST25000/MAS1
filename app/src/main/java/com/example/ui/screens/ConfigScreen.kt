package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.core.config.ProfileValidator
import com.example.core.config.ValidationResult
import com.example.core.model.EncryptionMethod
import com.example.core.model.ResolverBalancingStrategy
import com.example.core.model.UdpForwardingMode
import com.example.core.model.UpstreamPins
import com.example.core.model.VpnProfile
import com.example.ui.MainUiState
import com.example.ui.components.InfoRow
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryPill
import com.example.ui.theme.AmberTertiary
import com.example.ui.theme.CobaltSecondary
import com.example.ui.theme.EmeraldConnected
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfigScreen(
    state: MainUiState,
    onSelectProfile: (Int) -> Unit,
    onSaveProfile: (VpnProfile) -> ValidationResult,
    onResetProfile: (Int) -> Unit,
    generateTomlPreview: (VpnProfile) -> String,
    generateYamlPreview: (VpnProfile) -> String,
    modifier: Modifier = Modifier
) {
    val active = state.selectedProfile ?: return

    // Local editing state reset cleanly when switching profiles
    var name by remember(active.id) { mutableStateOf(active.name) }
    var domainsText by remember(active.id) { mutableStateOf(active.domains.joinToString(", ")) }
    var listenIp by remember(active.id) { mutableStateOf(active.listenIp) }
    var listenPort by remember(active.id) { mutableStateOf(active.listenPort.toString()) }
    var encryptionMethod by remember(active.id) { mutableStateOf(active.encryptionMethod) }
    var encryptionKey by remember(active.id) { mutableStateOf(active.encryptionKey) }
    var showKey by remember { mutableStateOf(false) }

    var normalDup by remember(active.id) { mutableIntStateOf(active.packetDuplicationCount) }
    var setupDup by remember(active.id) { mutableIntStateOf(active.setupPacketDuplicationCount) }
    var serverLimit by remember(active.id) { mutableIntStateOf(active.serverMaxDuplicationLimit) }

    var balancing by remember(active.id) { mutableStateOf(active.resolverBalancing) }
    var udpMode by remember(active.id) { mutableStateOf(active.udpMode) }
    var fastStart by remember(active.id) { mutableStateOf(active.fastStartEnabled) }
    var ipv6Enabled by remember(active.id) { mutableStateOf(active.ipv6Enabled) }
    var tunMtu by remember(active.id) { mutableStateOf(active.tunMtu.toString()) }
    var timeoutSec by remember(active.id) { mutableStateOf(active.connectTimeoutSec.toString()) }
    var maxRetries by remember(active.id) { mutableStateOf(active.maxRetries.toString()) }

    // Keep local draft synced if user clicks Reset
    LaunchedEffect(active.name, active.packetDuplicationCount, active.setupPacketDuplicationCount, active.domains) {
        name = active.name
        domainsText = active.domains.joinToString(", ")
        listenIp = active.listenIp
        listenPort = active.listenPort.toString()
        encryptionMethod = active.encryptionMethod
        encryptionKey = active.encryptionKey
        normalDup = active.packetDuplicationCount
        setupDup = active.setupPacketDuplicationCount
        serverLimit = active.serverMaxDuplicationLimit
        balancing = active.resolverBalancing
        udpMode = active.udpMode
        fastStart = active.fastStartEnabled
        ipv6Enabled = active.ipv6Enabled
        tunMtu = active.tunMtu.toString()
        timeoutSec = active.connectTimeoutSec.toString()
        maxRetries = active.maxRetries.toString()
    }

    var encMenuExpanded by remember { mutableStateOf(false) }
    var balMenuExpanded by remember { mutableStateOf(false) }
    var udpMenuExpanded by remember { mutableStateOf(false) }
    var showPreviewDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    var validationIssues by remember { mutableStateOf<ValidationResult?>(null) }

    val draftProfile = remember(
        active, name, domainsText, listenIp, listenPort, encryptionMethod, encryptionKey,
        normalDup, setupDup, serverLimit, balancing, udpMode, fastStart, ipv6Enabled, tunMtu, timeoutSec, maxRetries
    ) {
        active.copy(
            name = name.trim(),
            domains = domainsText.split(",").map { it.trim() }.filter { it.isNotEmpty() },
            listenIp = listenIp.trim(),
            listenPort = listenPort.trim().toIntOrNull() ?: UpstreamPins.DEFAULT_LISTEN_PORT,
            encryptionMethod = encryptionMethod,
            encryptionKey = encryptionKey,
            packetDuplicationCount = normalDup,
            setupPacketDuplicationCount = setupDup,
            serverMaxDuplicationLimit = serverLimit,
            resolverBalancing = balancing,
            udpMode = udpMode,
            fastStartEnabled = fastStart,
            ipv6Enabled = ipv6Enabled,
            tunMtu = tunMtu.trim().toIntOrNull() ?: UpstreamPins.DEFAULT_TUN_MTU,
            connectTimeoutSec = timeoutSec.trim().toIntOrNull() ?: 15,
            maxRetries = maxRetries.trim().toIntOrNull() ?: 4
        )
    }

    val impact = remember(draftProfile) { ProfileValidator.calculateDuplicationImpact(draftProfile) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Profile Switcher
        item {
            SectionHeader(
                title = "Profile Configuration",
                subtitle = "Changes are isolated to Profile ${active.id}"
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.profiles.forEach { p ->
                    FilterChip(
                        selected = p.id == state.selectedProfileId,
                        onClick = { onSelectProfile(p.id) },
                        label = { Text("Profile ${p.id}") },
                        modifier = Modifier.testTag("config_profile_chip_${p.id}")
                    )
                }
            }
        }

        // Packet Duplication Card (prominent, authoritative single layer)
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Packet Duplication (MasterDnsVPN)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        TelemetryPill(
                            text = "${impact.effectiveNormal}× / ${impact.effectiveSetup}× EFF",
                            color = if (impact.serverClamped) AmberTertiary else MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = "Single duplication layer inside MasterDnsVPN only (never duplicated in HEV). Higher duplication improves delivery reliability under lossy links at the cost of extra DNS queries, bandwidth, and CPU — it does not automatically increase raw speed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Normal Duplication (1..12)
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Normal Packet Duplication", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = "Req: $normalDup · Eff: ${impact.effectiveNormal}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = normalDup.toFloat(),
                            onValueChange = { raw ->
                                val v = raw.roundToInt().coerceIn(1, 12)
                                normalDup = v
                                if (setupDup < v) setupDup = v
                            },
                            valueRange = 1f..12f,
                            steps = 10,
                            modifier = Modifier.testTag("normal_duplication_slider")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(1, 4, 8, 12).forEach { preset ->
                                FilterChip(
                                    selected = normalDup == preset,
                                    onClick = {
                                        normalDup = preset
                                        if (setupDup < preset) setupDup = preset
                                    },
                                    label = { Text("${preset}×") },
                                    modifier = Modifier.testTag("dup_preset_$preset")
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Setup Duplication (normal..12)
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Setup / Handshake Duplication", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = "Req: $setupDup · Eff: ${impact.effectiveSetup}",
                                style = MaterialTheme.typography.labelMedium,
                                color = CobaltSecondary
                            )
                        }
                        Slider(
                            value = setupDup.toFloat(),
                            onValueChange = { raw ->
                                setupDup = raw.roundToInt().coerceIn(normalDup, 12)
                            },
                            valueRange = normalDup.toFloat().coerceAtMost(12f)..12f,
                            steps = (12 - normalDup - 1).coerceAtLeast(0),
                            modifier = Modifier.testTag("setup_duplication_slider")
                        )
                        Text(
                            text = "Must stay ≥ normal duplication ($normalDup) and ≤ 12.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Server Capability Ceiling
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Server Max Duplication Limit", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = "${serverLimit}× ceiling",
                                style = MaterialTheme.typography.labelMedium,
                                color = AmberTertiary
                            )
                        }
                        Slider(
                            value = serverLimit.toFloat(),
                            onValueChange = { serverLimit = it.roundToInt().coerceIn(1, 12) },
                            valueRange = 1f..12f,
                            steps = 10,
                            modifier = Modifier.testTag("server_limit_slider")
                        )
                    }

                    // Impact Readout
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            InfoRow("Bandwidth Cost Multiplier", "${impact.estimatedBandwidthMultiplier.toInt()}× query volume", monospaceValue = true)
                            InfoRow("CPU & Battery Overhead", impact.cpuImpactLabel, valueColor = if (impact.effectiveNormal > 8) AmberTertiary else EmeraldConnected)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = impact.reliabilityNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Core MasterDnsVPN Identity & Encryption
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("MasterDnsVPN Endpoint & Encryption", style = MaterialTheme.typography.titleMedium)

                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Profile Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("profile_name_input")
                    )

                    OutlinedTextField(
                        value = domainsText,
                        onValueChange = { domainsText = it },
                        label = { Text("Tunnel Domain(s), comma-separated") },
                        supportingText = { Text("Must match server DOMAIN configuration identically") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("profile_domains_input")
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = listenIp,
                            onValueChange = { listenIp = it },
                            label = { Text("SOCKS5 IP") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("listen_ip_input")
                        )
                        OutlinedTextField(
                            value = listenPort,
                            onValueChange = { listenPort = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Port") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.width(116.dp).testTag("listen_port_input")
                        )
                    }

                    ExposedDropdownMenuBox(
                        expanded = encMenuExpanded,
                        onExpandedChange = { encMenuExpanded = !encMenuExpanded }
                    ) {
                        OutlinedTextField(
                            value = "${encryptionMethod.code} · ${encryptionMethod.displayName}",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("DATA_ENCRYPTION_METHOD") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = encMenuExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        )
                        ExposedDropdownMenu(
                            expanded = encMenuExpanded,
                            onDismissRequest = { encMenuExpanded = false }
                        ) {
                            EncryptionMethod.entries.forEach { method ->
                                DropdownMenuItem(
                                    text = { Text("${method.code} · ${method.displayName}") },
                                    onClick = {
                                        encryptionMethod = method
                                        encMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = encryptionKey,
                        onValueChange = { encryptionKey = it },
                        label = { Text("ENCRYPTION_KEY (encrypt_key.txt)") },
                        placeholder = { Text("Required before connecting") },
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(
                                    imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showKey) "Hide encryption key" else "Show encryption key"
                                )
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("encryption_key_input")
                    )
                }
            }
        }

        // Advanced Engine & HEV Settings
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Advanced Connection & HEV Settings", style = MaterialTheme.typography.titleMedium)

                    ExposedDropdownMenuBox(
                        expanded = balMenuExpanded,
                        onExpandedChange = { balMenuExpanded = !balMenuExpanded }
                    ) {
                        OutlinedTextField(
                            value = balancing.displayName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Resolver Balancing Strategy") },
                            supportingText = { Text(balancing.description) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = balMenuExpanded) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        )
                        ExposedDropdownMenu(
                            expanded = balMenuExpanded,
                            onDismissRequest = { balMenuExpanded = false }
                        ) {
                            ResolverBalancingStrategy.entries.forEach { strat ->
                                DropdownMenuItem(
                                    text = { Text(strat.displayName) },
                                    onClick = {
                                        balancing = strat
                                        balMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    ExposedDropdownMenuBox(
                        expanded = udpMenuExpanded,
                        onExpandedChange = { udpMenuExpanded = !udpMenuExpanded }
                    ) {
                        OutlinedTextField(
                            value = udpMode.displayName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("UDP Forwarding Mode") },
                            supportingText = { Text(udpMode.note) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = udpMenuExpanded) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        )
                        ExposedDropdownMenu(
                            expanded = udpMenuExpanded,
                            onDismissRequest = { udpMenuExpanded = false }
                        ) {
                            UdpForwardingMode.entries.forEach { mode ->
                                DropdownMenuItem(
                                    text = { Text(mode.displayName) },
                                    onClick = {
                                        udpMode = mode
                                        udpMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = tunMtu,
                            onValueChange = { tunMtu = it.filter { ch -> ch.isDigit() } },
                            label = { Text("TUN MTU") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = timeoutSec,
                            onValueChange = { timeoutSec = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Timeout (s)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = maxRetries,
                            onValueChange = { maxRetries = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Retries") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("FastStart Resolver Pool", style = MaterialTheme.typography.bodyLarge)
                            Text("Start immediately with validated subset", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = fastStart, onCheckedChange = { fastStart = it })
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable IPv6 Tunnel Route", style = MaterialTheme.typography.bodyLarge)
                            Text("Only enable when VPS and HEV chain support IPv6", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = ipv6Enabled, onCheckedChange = { ipv6Enabled = it })
                    }
                }
            }
        }

        // Validation Issues Summary
        validationIssues?.let { res ->
            if (res.issues.isNotEmpty()) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = if (res.isValid) AmberTertiary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(1.dp, if (res.isValid) AmberTertiary else MaterialTheme.colorScheme.error)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.WarningAmber, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(
                                    if (res.isValid) "Saved with warnings" else "Fix validation errors",
                                    style = MaterialTheme.typography.titleSmall
                                )
                            }
                            res.issues.forEach { issue ->
                                Text("• ${issue.message}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        // Actions
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        validationIssues = onSaveProfile(draftProfile)
                    },
                    modifier = Modifier.weight(1f).testTag("save_profile_button")
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save Profile ${active.id}")
                }
                OutlinedButton(
                    onClick = { showPreviewDialog = true },
                    modifier = Modifier.testTag("preview_config_button")
                ) {
                    Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Preview")
                }
            }
            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = { showResetDialog = true },
                modifier = Modifier.testTag("reset_profile_button")
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Reset Profile ${active.id} to Defaults")
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }

    if (showPreviewDialog) {
        val toml = remember(draftProfile) { generateTomlPreview(draftProfile) }
        val yaml = remember(draftProfile) { generateYamlPreview(draftProfile) }
        AlertDialog(
            onDismissRequest = { showPreviewDialog = false },
            title = { Text("Generated Configs (Profile ${active.id})") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Text("MasterDnsVPN client_config.toml", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(4.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest
                        ) {
                            Text(
                                text = toml,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    item {
                        Text("HEV hev_config.yaml", style = MaterialTheme.typography.labelLarge, color = CobaltSecondary)
                        Spacer(Modifier.height(4.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest
                        ) {
                            Text(
                                text = yaml,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPreviewDialog = false }) { Text("Close") }
            }
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Reset Profile ${active.id}?") },
            text = { Text("Restores Profile ${active.id} settings and resolver list to defaults. Profiles ${listOf(1, 2, 3).filter { it != active.id }.joinToString(" & ")} will remain untouched.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onResetProfile(active.id)
                        showResetDialog = false
                    }
                ) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text("Cancel") }
            }
        )
    }
}
