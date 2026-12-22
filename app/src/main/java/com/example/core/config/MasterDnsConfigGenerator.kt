package com.example.core.config

import com.example.core.model.ProfileConfigFiles
import com.example.core.model.VpnProfile

/**
 * Generates upstream-compatible client_config.toml and resolvers.txt files
 * matching masterking32/MasterDnsVPN schema (v2026.11.18.210322-7198b45).
 */
object MasterDnsConfigGenerator {

    fun escapeTomlString(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }

    fun generateResolversFile(profile: VpnProfile): String {
        val header = buildString {
            appendLine("# MasterDnsVPN resolver list — Profile ${profile.id}: ${profile.name}")
            appendLine("# Generated automatically. Only enabled resolvers are included.")
        }
        val lines = profile.enabledResolvers.map { it.toFormattedEndpoint() }
        return header + lines.joinToString(separator = "\n", postfix = if (lines.isNotEmpty()) "\n" else "")
    }

    fun generateClientConfigToml(
        profile: VpnProfile,
        files: ProfileConfigFiles,
        redactSecret: Boolean = false
    ): String {
        val domainsList = profile.domains
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(", ") { escapeTomlString(it) }

        val keyDisplay = if (redactSecret && profile.encryptionKey.isNotEmpty()) {
            "[REDACTED:${profile.encryptionKey.length}_CHARS]"
        } else {
            profile.encryptionKey
        }

        val effectiveNormal = profile.effectiveNormalDuplication
        val effectiveSetup = profile.effectiveSetupDuplication

        return buildString {
            appendLine("# MasterDnsVPN client_config.toml")
            appendLine("# Profile ${profile.id}: ${profile.name}")
            appendLine("# Upstream pinned: masterking32/MasterDnsVPN v2026.11.18.210322-7198b45")
            appendLine()
            appendLine("DOMAINS = [$domainsList]")
            appendLine("LISTEN_IP = ${escapeTomlString(profile.listenIp)}")
            appendLine("LISTEN_PORT = ${profile.listenPort}")
            appendLine("RESOLVERS_FILE = ${escapeTomlString(files.resolversFilePath)}")
            appendLine()
            appendLine("# Encryption (must match server DATA_ENCRYPTION_METHOD and encrypt_key.txt)")
            appendLine("DATA_ENCRYPTION_METHOD = ${profile.encryptionMethod.code}")
            appendLine("ENCRYPTION_KEY = ${escapeTomlString(keyDisplay)}")
            appendLine()
            appendLine("# Packet duplication (single authoritative duplication layer; never duplicated in HEV)")
            appendLine("PACKET_DUPLICATION_COUNT = $effectiveNormal")
            appendLine("SETUP_PACKET_DUPLICATION_COUNT = $effectiveSetup")
            appendLine()
            appendLine("# Resolver pool and connection tuning")
            appendLine("RESOLVER_BALANCING_STRATEGY = ${escapeTomlString(profile.resolverBalancing.configValue)}")
            appendLine("FAST_START = ${profile.fastStartEnabled}")
            appendLine("CONNECT_TIMEOUT_SEC = ${profile.connectTimeoutSec}")
            appendLine("IPV6_ENABLED = ${profile.ipv6Enabled}")
            appendLine()
            appendLine("# Android VpnService upstream UDP socket protection (Unix socket SCM_RIGHTS)")
            appendLine("PROTECT_SOCKET_PATH = ${escapeTomlString(files.protectSocketPath)}")
            appendLine()
            appendLine("# SOCKS5 UDP relay compatibility mode")
            appendLine("SOCKS5_UDP_ASSOCIATE = ${profile.udpMode == com.example.core.model.UdpForwardingMode.UDP_NATIVE}")
        }
    }
}
