package com.example.core.config

import com.example.core.model.UdpForwardingMode
import com.example.core.model.VpnProfile

/**
 * Generates YAML configuration matching heiher/hev-socks5-tunnel (v2.21.0)
 * passed to hev.htproxy.TProxyService.TProxyStartService(configPath, tunFd).
 */
object HevConfigGenerator {

    fun generateHevConfigYaml(profile: VpnProfile): String {
        // HEV only supports "tcp" and "udp" as UDP relay transports. Neither
        // value disables UDP. MasterDnsVPN currently accepts DNS/53 only.
        val udpSetting = when (profile.udpMode) {
            UdpForwardingMode.DISABLED -> "tcp" // Legacy profiles are treated as TCP relay mode.
            UdpForwardingMode.UDP_OVER_TCP -> "tcp"
            UdpForwardingMode.UDP_NATIVE -> "udp"
        }
        val safeLogLevel = profile.hevLogLevel.lowercase()
            .takeIf { it in setOf("debug", "info", "warn", "error") } ?: "warn"

        return buildString {
            appendLine("# HEV SOCKS5 Tunnel config.yaml")
            appendLine("# Upstream pinned: heiher/hev-socks5-tunnel v2.21.0")
            appendLine("# Profile ${profile.id}: ${profile.name}")
            appendLine("# Packet duplication is intentionally NOT configured in HEV.")
            appendLine("tunnel:")
            appendLine("  name: tun0")
            appendLine("  mtu: ${profile.tunMtu}")
            appendLine("  multi-queue: false")
            appendLine("  ipv4: ${profile.tunIpv4}")
            if (profile.ipv6Enabled) {
                appendLine("  ipv6: '${profile.tunIpv6}'")
            }
            appendLine("  icmp: 'off'")
            appendLine()
            appendLine("socks5:")
            appendLine("  address: ${profile.listenIp}")
            appendLine("  port: ${profile.listenPort}")
            appendLine("  # UDP transport; MasterDnsVPN's current SOCKS5 UDP path is DNS/53 only.")
            appendLine("  udp: '$udpSetting'")
            appendLine()
            appendLine("misc:")
            appendLine("  task-stack-size: 81920")
            appendLine("  connect-timeout: ${profile.connectTimeoutSec * 1000}")
            appendLine("  read-write-timeout: 60000")
            appendLine("  log-level: $safeLogLevel")
        }
    }
}
