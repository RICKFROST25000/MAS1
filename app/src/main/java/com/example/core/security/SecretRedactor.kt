package com.example.core.security

/**
 * Redacts encryption keys, tokens, and secrets before logs are stored or displayed.
 */
object SecretRedactor {

    private val keyAssignmentRegex = Regex(
        """(?i)(ENCRYPTION_KEY|encryption[_-]?key|password|secret|token|api[_-]?key)\s*([=:])\s*("[^"]*"|'[^']*'|[^\s,;]+)"""
    )
    private val cliKeyFlagRegex = Regex(
        """(?i)(--?(?:key|encryption-key|password|token))(\s+|=)([^\s]+)""",
    )
    private val longBase64OrHexRegex = Regex(
        """\b[A-Za-z0-9+/=_-]{32,}\b"""
    )

    fun redact(input: String, knownSecrets: Collection<String> = emptyList()): String {
        var sanitized = input
        for (secret in knownSecrets) {
            val trimmed = secret.trim()
            if (trimmed.length >= 4) {
                sanitized = sanitized.replace(trimmed, "[REDACTED]")
            }
        }
        sanitized = keyAssignmentRegex.replace(sanitized) { match ->
            "${match.groupValues[1]}${match.groupValues[2]} \"[REDACTED]\""
        }
        sanitized = cliKeyFlagRegex.replace(sanitized) { match ->
            "${match.groupValues[1]}${match.groupValues[2]}[REDACTED]"
        }
        sanitized = longBase64OrHexRegex.replace(sanitized) { match ->
            val value = match.value
            // Keep SHA/commit-like or path-like strings with slashes if clearly file paths? Paths already break at /
            if (value.any { it.isDigit() } && value.any { it.isLetter() } && !value.contains("masterdnsvpn", true)) {
                "[REDACTED_TOKEN]"
            } else {
                value
            }
        }
        return sanitized
    }
}
