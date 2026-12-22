package com.example.core.config

import com.example.core.model.UpstreamPins
import com.example.core.model.VpnProfile

data class ValidationIssue(
    val field: String,
    val message: String,
    val isWarning: Boolean = false
)

data class ValidationResult(
    val issues: List<ValidationIssue>
) {
    val isValid: Boolean
        get() = issues.none { !it.isWarning }

    val errors: List<ValidationIssue>
        get() = issues.filter { !it.isWarning }

    val warnings: List<ValidationIssue>
        get() = issues.filter { it.isWarning }
}

data class DuplicationImpact(
    val requestedNormal: Int,
    val effectiveNormal: Int,
    val requestedSetup: Int,
    val effectiveSetup: Int,
    val estimatedBandwidthMultiplier: Float,
    val cpuImpactLabel: String,
    val reliabilityNote: String,
    val serverClamped: Boolean
)

object ProfileValidator {

    private val ipv4Regex = Regex(
        "^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$"
    )
    private val ipv6Regex = Regex("^[0-9a-fA-F:]{2,45}$")
    private val domainRegex = Regex(
        "^(?=.{1,253}$)(?:[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?\\.)+[a-zA-Z]{2,63}$"
    )

    fun validateDuplication(
        normal: Int,
        setup: Int,
        serverLimit: Int = UpstreamPins.MAX_DUPLICATION
    ): ValidationResult {
        val issues = mutableListOf<ValidationIssue>()
        if (normal !in UpstreamPins.MIN_DUPLICATION..UpstreamPins.MAX_DUPLICATION) {
            issues += ValidationIssue(
                field = "packetDuplicationCount",
                message = "Normal packet duplication must be between ${UpstreamPins.MIN_DUPLICATION} and ${UpstreamPins.MAX_DUPLICATION} (got $normal)."
            )
        }
        if (setup !in UpstreamPins.MIN_DUPLICATION..UpstreamPins.MAX_DUPLICATION) {
            issues += ValidationIssue(
                field = "setupPacketDuplicationCount",
                message = "Setup packet duplication must be between ${UpstreamPins.MIN_DUPLICATION} and ${UpstreamPins.MAX_DUPLICATION} (got $setup)."
            )
        }
        if (setup < normal) {
            issues += ValidationIssue(
                field = "setupPacketDuplicationCount",
                message = "Setup packet duplication ($setup) cannot be lower than normal packet duplication ($normal)."
            )
        }
        if (serverLimit !in UpstreamPins.MIN_DUPLICATION..UpstreamPins.MAX_DUPLICATION) {
            issues += ValidationIssue(
                field = "serverMaxDuplicationLimit",
                message = "Server duplication limit must be between ${UpstreamPins.MIN_DUPLICATION} and ${UpstreamPins.MAX_DUPLICATION} (got $serverLimit)."
            )
        }
        if (normal > serverLimit) {
            issues += ValidationIssue(
                field = "packetDuplicationCount",
                message = "Requested normal duplication ($normal) exceeds server limit ($serverLimit); effective value will clamp to $serverLimit.",
                isWarning = true
            )
        }
        if (setup > serverLimit) {
            issues += ValidationIssue(
                field = "setupPacketDuplicationCount",
                message = "Requested setup duplication ($setup) exceeds server limit ($serverLimit); effective value will clamp to $serverLimit.",
                isWarning = true
            )
        }
        return ValidationResult(issues)
    }

    fun calculateDuplicationImpact(profile: VpnProfile): DuplicationImpact {
        val effectiveNormal = profile.effectiveNormalDuplication
        val effectiveSetup = profile.effectiveSetupDuplication
        val clamped = effectiveNormal != profile.packetDuplicationCount ||
            effectiveSetup != profile.setupPacketDuplicationCount
        val cpuLabel = when {
            effectiveNormal <= 2 -> "Low"
            effectiveNormal <= 5 -> "Moderate"
            effectiveNormal <= 8 -> "Elevated"
            else -> "High"
        }
        val reliabilityNote = when {
            effectiveNormal == 1 -> "Zero redundancy: lowest bandwidth cost, relies purely on ARQ retries under loss."
            effectiveNormal <= 4 -> "Balanced redundancy for typical filtered networks without saturating resolvers."
            effectiveNormal <= 8 -> "Strong survivability on high-loss mobile links; multiplies DNS query traffic by ${effectiveNormal}×."
            else -> "Extreme redundancy for severe packet loss. Can trigger resolver rate-limiting and higher battery/CPU load."
        }
        return DuplicationImpact(
            requestedNormal = profile.packetDuplicationCount,
            effectiveNormal = effectiveNormal,
            requestedSetup = profile.setupPacketDuplicationCount,
            effectiveSetup = effectiveSetup,
            estimatedBandwidthMultiplier = effectiveNormal.toFloat(),
            cpuImpactLabel = cpuLabel,
            reliabilityNote = reliabilityNote,
            serverClamped = clamped
        )
    }

    fun isValidHostOrIp(value: String): Boolean {
        val trimmed = value.trim().removeSurrounding("[", "]")
        if (trimmed.isEmpty()) return false
        return ipv4Regex.matches(trimmed) ||
            (trimmed.contains(":") && ipv6Regex.matches(trimmed)) ||
            domainRegex.matches(trimmed)
    }

    fun isValidDomain(value: String): Boolean {
        return domainRegex.matches(value.trim())
    }

    fun validateProfile(profile: VpnProfile, requireEncryptionKey: Boolean = true): ValidationResult {
        val issues = mutableListOf<ValidationIssue>()

        if (profile.id !in 1..UpstreamPins.REQUIRED_PROFILE_COUNT) {
            issues += ValidationIssue("id", "Profile slot must be 1, 2, or 3.")
        }
        if (profile.name.isBlank()) {
            issues += ValidationIssue("name", "Profile name cannot be empty.")
        }
        val cleanDomains = profile.domains.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanDomains.isEmpty()) {
            issues += ValidationIssue("domains", "At least one tunnel domain is required.")
        } else {
            cleanDomains.filterNot { isValidDomain(it) }.forEach { bad ->
                issues += ValidationIssue("domains", "Invalid tunnel domain: $bad")
            }
        }
        if (profile.listenIp != "127.0.0.1" && profile.listenIp != "::1" && !isValidHostOrIp(profile.listenIp)) {
            issues += ValidationIssue("listenIp", "Listen IP must be a valid local address (default 127.0.0.1).")
        }
        if (profile.listenPort !in 1024..65535) {
            issues += ValidationIssue("listenPort", "SOCKS5 listen port must be between 1024 and 65535.")
        }
        if (profile.enabledResolvers.isEmpty()) {
            issues += ValidationIssue("resolvers", "At least one enabled DNS resolver is required.")
        } else {
            profile.enabledResolvers.forEach { r ->
                if (!isValidHostOrIp(r.address)) {
                    issues += ValidationIssue("resolvers", "Invalid resolver host/IP: ${r.address}")
                }
                if (r.port !in 1..65535) {
                    issues += ValidationIssue("resolvers", "Invalid port ${r.port} for resolver ${r.address}")
                }
            }
        }
        if (profile.encryptionMethod.requiresKey && profile.encryptionKey.isBlank()) {
            issues += ValidationIssue(
                field = "encryptionKey",
                message = "Encryption key is required for ${profile.encryptionMethod.displayName} (match server encrypt_key.txt).",
                isWarning = !requireEncryptionKey
            )
        }
        if (profile.tunMtu !in 1280..9000) {
            issues += ValidationIssue("tunMtu", "TUN MTU must be between 1280 and 9000 bytes.")
        }
        if (profile.connectTimeoutSec !in 3..120) {
            issues += ValidationIssue("connectTimeoutSec", "Connect timeout must be between 3 and 120 seconds.")
        }
        if (profile.maxRetries !in 0..10) {
            issues += ValidationIssue("maxRetries", "Max retry attempts must be between 0 and 10.")
        }

        issues += validateDuplication(
            normal = profile.packetDuplicationCount,
            setup = profile.setupPacketDuplicationCount,
            serverLimit = profile.serverMaxDuplicationLimit
        ).issues

        return ValidationResult(issues)
    }
}
