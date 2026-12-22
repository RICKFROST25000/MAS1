package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.TunnelConnectionState
import com.example.core.model.VpnProfile
import com.example.ui.FormatUtils
import com.example.ui.MainUiState
import com.example.ui.components.InfoRow
import com.example.ui.components.MetricCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryPill
import com.example.ui.theme.AmberTertiary
import com.example.ui.theme.CobaltSecondary
import com.example.ui.theme.EmeraldConnected
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RoseError

@Composable
fun DashboardScreen(
    state: MainUiState,
    onSelectProfile: (Int) -> Unit,
    onToggleConnect: (VpnProfile) -> Unit,
    onOpenConfig: () -> Unit,
    onOpenResolvers: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedProfile = state.selectedProfile
    val connState = state.connectionState
    val statusColor by animateColorAsState(
        targetValue = when (connState) {
            TunnelConnectionState.CONNECTED -> EmeraldConnected
            TunnelConnectionState.ERROR -> RoseError
            TunnelConnectionState.RECONNECTING -> AmberTertiary
            else -> if (connState.isTransitioning) CobaltSecondary else MaterialTheme.colorScheme.primary
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "statusColor"
    )

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero Connection Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.28f)),
                tonalElevation = 2.dp
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Image(
                        painter = painterResource(id = R.drawable.hero_tunnel_mesh_1797969873560),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .matchParentSize()
                            .alpha(0.32f)
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.45f),
                                        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TelemetryPill(
                                text = connState.label.uppercase(),
                                color = statusColor,
                                icon = when (connState) {
                                    TunnelConnectionState.CONNECTED -> Icons.Rounded.VerifiedUser
                                    TunnelConnectionState.ERROR -> Icons.Rounded.ErrorOutline
                                    else -> Icons.Rounded.Shield
                                }
                            )
                            TelemetryPill(
                                text = "ABI ${state.engineAvailability?.selectedAbi ?: "N/A"}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                icon = Icons.Rounded.Memory
                            )
                        }

                        Spacer(Modifier.height(22.dp))

                        OrbitalConnectButton(
                            connectionState = connState,
                            accentColor = statusColor,
                            enabled = selectedProfile != null,
                            onClick = { selectedProfile?.let(onToggleConnect) }
                        )

                        Spacer(Modifier.height(16.dp))

                        Text(
                            text = when (connState) {
                                TunnelConnectionState.CONNECTED -> "Tunnel Verified & Active"
                                TunnelConnectionState.DISCONNECTED -> "Tap to Connect"
                                TunnelConnectionState.ERROR -> "Startup Blocked"
                                else -> connState.label
                            },
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = selectedProfile?.let {
                                "${it.name} · ${it.listenIp}:${it.listenPort}"
                            } ?: "Loading profile...",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Error or Missing Native Engine Honest Banner
        if (!state.tunnelError.isNullOrBlank()) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tunnel_error_banner"),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = "Connection Error",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Connection Failed",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = state.tunnelError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.9f)
                            )
                            Spacer(Modifier.height(4.dp))
                            TextButton(
                                onClick = onOpenDiagnostics,
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                ),
                                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp)
                            ) {
                                Text("Inspect Engine Diagnostics")
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        } else if (state.engineAvailability != null && !state.engineAvailability.allEnginesReady) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenDiagnostics() }
                        .testTag("engine_missing_banner"),
                    shape = MaterialTheme.shapes.medium,
                    color = AmberTertiary.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, AmberTertiary.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = "Native Engines Not Bundled",
                            tint = AmberTertiary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Native Engine Binaries Not Bundled",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "UI & profile storage work normally. Run the GitHub Actions workflow to bundle MasterDnsVPN & HEV for live tunneling.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "Open Diagnostics",
                            tint = AmberTertiary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Three Independent Profiles Selector
        item {
            SectionHeader(
                title = "VPN Profiles",
                subtitle = "3 strictly isolated profiles · 1 active tunnel at a time"
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.profiles.forEach { profile ->
                    val isSelected = profile.id == state.selectedProfileId
                    val isLive = state.activeProfileId == profile.id && connState == TunnelConnectionState.CONNECTED
                    val borderColor = when {
                        isLive -> EmeraldConnected
                        isSelected -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.outlineVariant
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSelectProfile(profile.id) }
                            .testTag("profile_card_${profile.id}"),
                        shape = MaterialTheme.shapes.medium,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        border = BorderStroke(if (isSelected || isLive) 1.5.dp else 1.dp, borderColor)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "P${profile.id}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (isLive) EmeraldConnected else if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (isLive) EmeraldConnected else if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                                )
                            }
                            Text(
                                text = profile.name.substringAfter("· ").trim(),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${profile.effectiveNormalDuplication}× / ${profile.effectiveSetupDuplication}× dup",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                            Text(
                                text = "${profile.enabledResolvers.size} DNS",
                                style = MaterialTheme.typography.labelSmall,
                                color = CobaltSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Live Telemetry Grid
        item {
            SectionHeader(title = "Live Telemetry", subtitle = "Reported directly from HEV TProxyGetStats()")
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricCard(
                    label = "Upload",
                    value = FormatUtils.formatSpeed(state.metrics.uploadBytesPerSec),
                    caption = "Session ${FormatUtils.formatBytes(state.metrics.sessionBytesUp)}",
                    icon = Icons.Rounded.ArrowUpward,
                    accentColor = CobaltSecondary,
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    label = "Download",
                    value = FormatUtils.formatSpeed(state.metrics.downloadBytesPerSec),
                    caption = "Session ${FormatUtils.formatBytes(state.metrics.sessionBytesDown)}",
                    icon = Icons.Rounded.ArrowDownward,
                    accentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricCard(
                    label = "Session",
                    value = FormatUtils.formatDuration(state.metrics.sessionDurationSec),
                    caption = "Network: ${state.metrics.activeNetworkType}",
                    icon = Icons.Rounded.Timer,
                    accentColor = EmeraldConnected,
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    label = "Protected FDs",
                    value = state.metrics.protectedFdCount.toString(),
                    caption = "SOCKS5 RTT: ${state.metrics.socks5LatencyMs?.let { "${it}ms" } ?: "—"}",
                    icon = Icons.Rounded.Lock,
                    accentColor = AmberTertiary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Selected Profile Snapshot (Duplication + Resolvers)
        if (selectedProfile != null) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SectionHeader(
                            title = "Duplication & Tunnel Summary",
                            trailing = {
                                TextButton(
                                    onClick = onOpenConfig,
                                    modifier = Modifier.testTag("edit_profile_button")
                                ) {
                                    Text("Configure")
                                }
                            }
                        )
                        Spacer(Modifier.height(8.dp))
                        InfoRow("Tunnel Domain", selectedProfile.domains.firstOrNull() ?: "—", monospaceValue = true)
                        InfoRow("Encryption", selectedProfile.encryptionMethod.displayName, valueColor = MaterialTheme.colorScheme.primary)
                        InfoRow(
                            "Normal Duplication",
                            "Req ${selectedProfile.packetDuplicationCount}× · Eff ${selectedProfile.effectiveNormalDuplication}×",
                            monospaceValue = true
                        )
                        InfoRow(
                            "Setup Duplication",
                            "Req ${selectedProfile.setupPacketDuplicationCount}× · Eff ${selectedProfile.effectiveSetupDuplication}×",
                            monospaceValue = true
                        )
                        InfoRow("UDP Mode", selectedProfile.udpMode.displayName)
                        InfoRow(
                            "Enabled Resolvers",
                            "${selectedProfile.enabledResolvers.size} (${selectedProfile.enabledResolvers.firstOrNull()?.address ?: "None"})",
                            monospaceValue = true
                        )
                        InfoRow(
                            "Profile History",
                            "${selectedProfile.stats.totalSessions} sessions · ${FormatUtils.formatBytes(selectedProfile.stats.totalBytesDown)} rx",
                            monospaceValue = true
                        )
                        Spacer(Modifier.height(6.dp))
                        TextButton(
                            onClick = onOpenResolvers,
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("manage_resolvers_button")
                        ) {
                            Icon(Icons.Rounded.Dns, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Manage Profile ${selectedProfile.id} Resolvers")
                        }
                    }
                }
            }
        }

        // Traffic Pipeline Visualization
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Layers,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "ACTIVE DATA PIPELINE",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Android Apps → VpnService TUN → HEV SOCKS5 Tunnel → 127.0.0.1:${selectedProfile?.listenPort ?: 18000} → MasterDnsVPN → Protected DNS Resolvers → VPS",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                    )
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun OrbitalConnectButton(
    connectionState: TunnelConnectionState,
    accentColor: Color,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.42f,
        targetValue = 0.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    val showPulse = connectionState == TunnelConnectionState.CONNECTED || connectionState.isTransitioning

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(168.dp)
    ) {
        if (showPulse) {
            Box(
                modifier = Modifier
                    .size(144.dp)
                    .scale(pulseScale)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = pulseAlpha))
            )
        }
        Canvas(modifier = Modifier.size(152.dp)) {
            drawCircle(
                color = accentColor.copy(alpha = 0.22f),
                style = Stroke(width = 2.dp.toPx())
            )
            drawLine(
                color = accentColor.copy(alpha = 0.45f),
                start = Offset(size.width * 0.5f, 0f),
                end = Offset(size.width * 0.5f, 10.dp.toPx()),
                strokeWidth = 2.dp.toPx()
            )
            drawLine(
                color = accentColor.copy(alpha = 0.45f),
                start = Offset(size.width * 0.5f, size.height - 10.dp.toPx()),
                end = Offset(size.width * 0.5f, size.height),
                strokeWidth = 2.dp.toPx()
            )
        }
        Surface(
            modifier = Modifier
                .size(118.dp)
                .clip(CircleShape)
                .clickable(enabled = enabled, onClick = onClick)
                .testTag("connect_disconnect_button"),
            shape = CircleShape,
            color = accentColor.copy(alpha = if (connectionState == TunnelConnectionState.CONNECTED) 0.22f else 0.14f),
            border = BorderStroke(2.dp, accentColor)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Rounded.PowerSettingsNew,
                    contentDescription = if (connectionState.isActive) "Disconnect VPN" else "Connect VPN",
                    tint = accentColor,
                    modifier = Modifier.size(42.dp)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (connectionState.isActive) "STOP" else "START",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = accentColor
                )
            }
        }
    }
}
