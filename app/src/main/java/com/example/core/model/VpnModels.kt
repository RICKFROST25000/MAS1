package com.example.core.model

object UpstreamPins {
    const val MASTERDNS_REPO = "https://github.com/masterking32/MasterDnsVPN"
    const val MASTERDNS_TAG = "v2026.11.18.210322-7198b45"
    const val MASTERDNS_COMMIT = "7198b45b86c7def2e226e41bcca3eca8ca2ea502"

    const val HEV_REPO = "https://github.com/heiher/hev-socks5-tunnel"
    const val HEV_TAG = "2.21.0"
    const val HEV_COMMIT = "74a76b9eca60f34b72f333f8664d353a0c9adf20"
    const val HEV_JNI_CLASS = "hev.htproxy.TProxyService"
    const val HEV_NATIVE_LIB = "hev-socks5-tunnel"

    const val DEFAULT_LISTEN_IP = "127.0.0.1"
    const val DEFAULT_LISTEN_PORT = 18000
    const val DEFAULT_TUN_IPV4 = "198.18.0.1"
    const val DEFAULT_TUN_IPV6 = "fc00::1"
    const val DEFAULT_TUN_MTU = 8500

    const val MIN_DUPLICATION = 1
    const val DEFAULT_NORMAL_DUPLICATION = 4
    const val MAX_NORMAL_DUPLICATION = 10
    const val MAX_SETUP_DUPLICATION = 12
    const val MAX_DUPLICATION = MAX_SETUP_DUPLICATION
    const val REQUIRED_PROFILE_COUNT = 3

    val SUPPORTED_ABIS = listOf("arm64-v8a", "armeabi-v7a")
}

enum class EncryptionMethod(val code: Int, val displayName: String, val requiresKey: Boolean) {
    NONE(0, "None (Plaintext)", false),
    XOR(1, "XOR", true),
    CHACHA20(2, "ChaCha20", true),
    AES_128_GCM(3, "AES-128-GCM", true),
    AES_192_GCM(4, "AES-192-GCM", true),
    AES_256_GCM(5, "AES-256-GCM", true);

    companion object {
        fun fromCode(code: Int): EncryptionMethod = entries.firstOrNull { it.code == code } ?: AES_256_GCM
    }
}

enum class ResolverBalancingStrategy(val configValue: String, val displayName: String, val description: String) {
    ADAPTIVE_SCORE("9", "Adaptive Score", "Uses MasterDnsVPN common scoring across resolver health and latency"),
    ROUND_ROBIN("2", "Round Robin", "Rotates queries evenly across enabled resolvers"),
    LEAST_LATENCY("4", "Least Latency", "Prefers low-latency resolvers with failover"),
    RANDOM("1", "Random Spread", "Distributes selections randomly");

    companion object {
        fun fromValue(value: String): ResolverBalancingStrategy = when (value.trim().lowercase()) {
            "adaptive", "common_score", "9" -> ADAPTIVE_SCORE
            "round_robin", "2", "0" -> ROUND_ROBIN
            "least_latency", "4" -> LEAST_LATENCY
            "random", "1" -> RANDOM
            else -> ADAPTIVE_SCORE
        }
    }
}

enum class UdpForwardingMode(val hevValue: String, val displayName: String, val note: String) {
    // Legacy database value only. HEV has no UDP-disabled configuration.
    DISABLED("tcp", "Legacy DNS-over-TCP setting", "This older setting did not disable UDP and is migrated to the TCP relay mode."),
    UDP_OVER_TCP("tcp", "DNS UDP over TCP relay", "Recommended compatibility mode. MasterDnsVPN currently forwards SOCKS5 UDP destinations on port 53 only."),
    UDP_NATIVE("udp", "DNS UDP over UDP relay", "Uses HEV UDP-in-UDP. MasterDnsVPN currently forwards SOCKS5 UDP destinations on port 53 only.");

    companion object {
        fun fromValue(value: String): UdpForwardingMode = when (value.trim().uppercase()) {
            "DISABLED" -> UDP_OVER_TCP
            "UDP_OVER_TCP", "TCP" -> UDP_OVER_TCP
            "UDP_NATIVE", "UDP" -> UDP_NATIVE
            else -> UDP_OVER_TCP
        }
    }
}

data class ResolverEntry(
    val id: Long = 0L,
    val profileId: Int,
    val address: String,
    val port: Int = 53,
    val label: String = "",
    val enabled: Boolean = true,
    val lastLatencyMs: Int? = null
) {
    fun toFormattedEndpoint(): String {
        val clean = address.trim()
        return if (clean.contains(":") && !clean.startsWith("[")) {
            "[$clean]:$port"
        } else if (port == 53 && !clean.startsWith("[")) {
            clean
        } else {
            "$clean:$port"
        }
    }
}

data class ProfileStats(
    val profileId: Int,
    val totalBytesUp: Long = 0L,
    val totalBytesDown: Long = 0L,
    val totalSessions: Int = 0,
    val lastSessionDurationSec: Long = 0L,
    val lastConnectedEpochMs: Long? = null
)

data class VpnProfile(
    val id: Int,
    val name: String,
    val subtitle: String,
    val domains: List<String>,
    val listenIp: String = UpstreamPins.DEFAULT_LISTEN_IP,
    val listenPort: Int = UpstreamPins.DEFAULT_LISTEN_PORT,
    val encryptionMethod: EncryptionMethod = EncryptionMethod.AES_256_GCM,
    val encryptionKey: String = "",
    val packetDuplicationCount: Int = UpstreamPins.DEFAULT_NORMAL_DUPLICATION,
    val setupPacketDuplicationCount: Int = 6,
    val serverMaxDuplicationLimit: Int = UpstreamPins.MAX_DUPLICATION,
    val resolverBalancing: ResolverBalancingStrategy = ResolverBalancingStrategy.ADAPTIVE_SCORE,
    val fastStartEnabled: Boolean = true,
    val ipv6Enabled: Boolean = false,
    val udpMode: UdpForwardingMode = UdpForwardingMode.UDP_OVER_TCP,
    val tunIpv4: String = UpstreamPins.DEFAULT_TUN_IPV4,
    val tunIpv6: String = UpstreamPins.DEFAULT_TUN_IPV6,
    val tunMtu: Int = UpstreamPins.DEFAULT_TUN_MTU,
    val connectTimeoutSec: Int = 15,
    val maxRetries: Int = 4,
    val hevLogLevel: String = "warn",
    val resolvers: List<ResolverEntry> = emptyList(),
    val stats: ProfileStats = ProfileStats(id)
) {
    val effectiveNormalDuplication: Int
        get() = packetDuplicationCount.coerceIn(
            UpstreamPins.MIN_DUPLICATION,
            minOf(serverMaxDuplicationLimit, UpstreamPins.MAX_NORMAL_DUPLICATION)
                .coerceAtLeast(UpstreamPins.MIN_DUPLICATION)
        )

    val effectiveSetupDuplication: Int
        get() = setupPacketDuplicationCount.coerceIn(
            effectiveNormalDuplication,
            serverMaxDuplicationLimit.coerceIn(effectiveNormalDuplication, UpstreamPins.MAX_SETUP_DUPLICATION)
        )

    val enabledResolvers: List<ResolverEntry>
        get() = resolvers.filter { it.enabled && it.address.isNotBlank() }
}

data class ProfileConfigFiles(
    val profileDirPath: String,
    val masterDnsConfigPath: String,
    val resolversFilePath: String,
    val hevConfigPath: String,
    val protectSocketPath: String
)

enum class TunnelConnectionState(val label: String, val isTransitioning: Boolean = false) {
    DISCONNECTED("Disconnected"),
    VALIDATING_PROFILE("Validating Profile", true),
    REQUESTING_PERMISSION("Requesting VPN Permission", true),
    STARTING_MASTERDNS("Starting MasterDnsVPN", true),
    VERIFYING_PROCESS("Verifying Engine Process", true),
    PROBING_SOCKS5("Probing SOCKS5 Listener", true),
    CREATING_TUN("Creating TUN Interface", true),
    STARTING_HEV("Starting HEV Tunnel", true),
    VERIFYING_HEV("Verifying HEV Engine", true),
    CHECKING_CONNECTIVITY("Checking Connectivity", true),
    CONNECTED("Connected"),
    RECONNECTING("Recovering Network", true),
    DISCONNECTING("Disconnecting", true),
    ERROR("Error");

    val isActive: Boolean
        get() = this == CONNECTED || this == RECONNECTING || isTransitioning
}

enum class StartupStepStatus { PENDING, ACTIVE, PASSED, FAILED, SKIPPED }

data class StartupStage(
    val order: Int,
    val title: String,
    val status: StartupStepStatus = StartupStepStatus.PENDING,
    val detail: String = ""
)

data class LiveTunnelMetrics(
    val uploadBytesPerSec: Long = 0L,
    val downloadBytesPerSec: Long = 0L,
    val sessionBytesUp: Long = 0L,
    val sessionBytesDown: Long = 0L,
    val sessionDurationSec: Long = 0L,
    val txPackets: Long = 0L,
    val rxPackets: Long = 0L,
    val retryCount: Int = 0,
    val protectedFdCount: Int = 0,
    val socks5LatencyMs: Int? = null,
    val udpAssociateSupported: Boolean? = null,
    val activeNetworkType: String = "Unknown"
)

data class EngineAvailability(
    val selectedAbi: String?,
    val supportedDeviceAbis: List<String>,
    val masterDnsAvailable: Boolean,
    val masterDnsDetail: String,
    val hevAvailable: Boolean,
    val hevDetail: String,
    val hevJniContract: String = UpstreamPins.HEV_JNI_CLASS
) {
    val allEnginesReady: Boolean
        get() = selectedAbi != null && masterDnsAvailable && hevAvailable
}

enum class LogSeverity { DEBUG, INFO, WARN, ERROR }

data class DiagnosticLogEntry(
    val id: Long = 0L,
    val timestampMs: Long,
    val severity: LogSeverity,
    val tag: String,
    val message: String,
    val profileId: Int? = null
)

object DefaultProfilesFactory {
    fun createInitialProfiles(): List<VpnProfile> = listOf(
        VpnProfile(
            id = 1,
            name = "Profile 1 · Balanced",
            subtitle = "Primary daily tunnel with 4× normal / 6× setup",
            domains = listOf("t1.example-tunnel.net"),
            listenIp = UpstreamPins.DEFAULT_LISTEN_IP,
            listenPort = UpstreamPins.DEFAULT_LISTEN_PORT,
            encryptionMethod = EncryptionMethod.AES_256_GCM,
            encryptionKey = "",
            packetDuplicationCount = 4,
            setupPacketDuplicationCount = 6,
            serverMaxDuplicationLimit = 12,
            resolverBalancing = ResolverBalancingStrategy.ADAPTIVE_SCORE,
            fastStartEnabled = true,
            ipv6Enabled = false,
            udpMode = UdpForwardingMode.UDP_OVER_TCP,
            tunMtu = 8500,
            resolvers = listOf(
                ResolverEntry(profileId = 1, address = "1.1.1.1", port = 53, label = "Cloudflare Primary", enabled = true),
                ResolverEntry(profileId = 1, address = "8.8.8.8", port = 53, label = "Google Primary", enabled = true),
                ResolverEntry(profileId = 1, address = "9.9.9.9", port = 53, label = "Quad9 Filter-Free", enabled = true)
            )
        ),
        VpnProfile(
            id = 2,
            name = "Profile 2 · High Resilience",
            subtitle = "Lossy cellular profile with 8× normal / 10× setup",
            domains = listOf("t2.example-tunnel.net"),
            listenIp = UpstreamPins.DEFAULT_LISTEN_IP,
            listenPort = UpstreamPins.DEFAULT_LISTEN_PORT,
            encryptionMethod = EncryptionMethod.CHACHA20,
            encryptionKey = "",
            packetDuplicationCount = 8,
            setupPacketDuplicationCount = 10,
            serverMaxDuplicationLimit = 12,
            resolverBalancing = ResolverBalancingStrategy.RANDOM,
            fastStartEnabled = true,
            ipv6Enabled = false,
            udpMode = UdpForwardingMode.UDP_OVER_TCP,
            tunMtu = 1420,
            connectTimeoutSec = 25,
            maxRetries = 5,
            resolvers = listOf(
                ResolverEntry(profileId = 2, address = "8.8.4.4", port = 53, label = "Google Secondary", enabled = true),
                ResolverEntry(profileId = 2, address = "1.0.0.1", port = 53, label = "Cloudflare Secondary", enabled = true),
                ResolverEntry(profileId = 2, address = "94.140.14.14", port = 53, label = "AdGuard DNS", enabled = true)
            )
        ),
        VpnProfile(
            id = 3,
            name = "Profile 3 · Low Overhead",
            subtitle = "Minimal bandwidth profile with 1× normal / 4× setup",
            domains = listOf("t3.example-tunnel.net"),
            listenIp = UpstreamPins.DEFAULT_LISTEN_IP,
            listenPort = UpstreamPins.DEFAULT_LISTEN_PORT,
            encryptionMethod = EncryptionMethod.AES_128_GCM,
            encryptionKey = "",
            packetDuplicationCount = 1,
            setupPacketDuplicationCount = 4,
            serverMaxDuplicationLimit = 12,
            resolverBalancing = ResolverBalancingStrategy.LEAST_LATENCY,
            fastStartEnabled = false,
            ipv6Enabled = true,
            udpMode = UdpForwardingMode.UDP_OVER_TCP,
            tunMtu = 8500,
            resolvers = listOf(
                ResolverEntry(profileId = 3, address = "208.67.222.222", port = 53, label = "OpenDNS Primary", enabled = true),
                ResolverEntry(profileId = 3, address = "76.76.2.0", port = 53, label = "Control D", enabled = true)
            )
        )
    )
}
