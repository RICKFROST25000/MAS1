package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.VpnService
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.MasterDnsApplication
import com.example.core.config.HevConfigGenerator
import com.example.core.config.MasterDnsConfigGenerator
import com.example.core.config.ProfileValidator
import com.example.core.config.ValidationResult
import com.example.core.model.DiagnosticLogEntry
import com.example.core.model.EngineAvailability
import com.example.core.model.LiveTunnelMetrics
import com.example.core.model.LogSeverity
import com.example.core.model.ResolverEntry
import com.example.core.model.StartupStage
import com.example.core.model.TunnelConnectionState
import com.example.core.model.VpnProfile
import com.example.data.AppPreferences
import com.example.vpn.EngineAssetInspector
import com.example.vpn.MasterDnsHevVpnService
import com.example.vpn.Socks5Probe
import com.example.vpn.Socks5ProbeResult
import com.example.vpn.TunnelStateHolder
import com.example.vpn.UdpAssociateResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProbeStatusUi(
    val running: Boolean = false,
    val lastResult: String? = null,
    val isSuccess: Boolean = false,
    val udpStatus: String? = null
)

data class MainUiState(
    val isReady: Boolean = false,
    val profiles: List<VpnProfile> = emptyList(),
    val selectedProfileId: Int = 1,
    val preferences: AppPreferences = AppPreferences(),
    val connectionState: TunnelConnectionState = TunnelConnectionState.DISCONNECTED,
    val activeProfileId: Int? = null,
    val tunnelError: String? = null,
    val metrics: LiveTunnelMetrics = LiveTunnelMetrics(),
    val startupStages: List<StartupStage> = emptyList(),
    val engineAvailability: EngineAvailability? = null,
    val logs: List<DiagnosticLogEntry> = emptyList(),
    val probeStatus: ProbeStatusUi = ProbeStatusUi(),
    val uiMessage: String? = null,
    val pendingVpnPermissionProfileId: Int? = null
) {
    val selectedProfile: VpnProfile?
        get() = profiles.firstOrNull { it.id == selectedProfileId } ?: profiles.firstOrNull()
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as MasterDnsApplication
    private val repository = app.repository
    private val prefsStore = app.prefsStore
    private val fileStore = app.fileStore
    private val engineInspector = EngineAssetInspector(application)

    private val _isReady = MutableStateFlow(false)
    private val _engineAvailability = MutableStateFlow<EngineAvailability?>(null)
    private val _probeStatus = MutableStateFlow(ProbeStatusUi())
    private val _uiMessage = MutableStateFlow<String?>(null)
    private val _pendingPermissionProfileId = MutableStateFlow<Int?>(null)

    private val _logs = repository.logsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val uiState: StateFlow<MainUiState> = combine(
        combine(_isReady, repository.profilesFlow, prefsStore.preferences) { ready, profiles, prefs ->
            Triple(ready, profiles, prefs)
        },
        combine(
            TunnelStateHolder.state,
            TunnelStateHolder.activeProfileId,
            TunnelStateHolder.errorMessage,
            TunnelStateHolder.metrics,
            TunnelStateHolder.stages
        ) { state, activeId, error, metrics, stages ->
            TunnelSnapshot(state, activeId, error, metrics, stages)
        },
        combine(_engineAvailability, _logs, _probeStatus, _uiMessage, _pendingPermissionProfileId) { engine, logs, probe, msg, permId ->
            ExtraSnapshot(engine, logs, probe, msg, permId)
        }
    ) { (ready, profiles, prefs), tunnel, extra ->
        MainUiState(
            isReady = ready,
            profiles = profiles,
            selectedProfileId = prefs.selectedProfileId,
            preferences = prefs,
            connectionState = tunnel.state,
            activeProfileId = tunnel.activeProfileId,
            tunnelError = tunnel.error,
            metrics = tunnel.metrics,
            startupStages = tunnel.stages,
            engineAvailability = extra.engine,
            logs = extra.logs,
            probeStatus = extra.probe,
            uiMessage = extra.uiMessage,
            pendingVpnPermissionProfileId = extra.pendingPermissionProfileId
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MainUiState())

    private data class TunnelSnapshot(
        val state: TunnelConnectionState,
        val activeProfileId: Int?,
        val error: String?,
        val metrics: LiveTunnelMetrics,
        val stages: List<StartupStage>
    )

    private data class ExtraSnapshot(
        val engine: EngineAvailability?,
        val logs: List<DiagnosticLogEntry>,
        val probe: ProbeStatusUi,
        val uiMessage: String?,
        val pendingPermissionProfileId: Int?
    )

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            val availability = engineInspector.inspect()
            _engineAvailability.value = availability
            repository.appendLog(
                severity = LogSeverity.INFO,
                tag = "INIT",
                message = "UI ready. ABI=${availability.selectedAbi ?: "unsupported"} | MasterDnsVPN=${availability.masterDnsAvailable} | HEV=${availability.hevAvailable}"
            )
            _isReady.value = true
        }
    }

    fun selectProfile(profileId: Int) {
        viewModelScope.launch {
            prefsStore.setSelectedProfileId(profileId.coerceIn(1, 3))
            repository.appendLog(LogSeverity.DEBUG, "PROFILE", "Selected Profile $profileId.", profileId)
        }
    }

    fun saveProfile(profile: VpnProfile): ValidationResult {
        val result = ProfileValidator.validateProfile(profile, requireEncryptionKey = false)
        if (!result.isValid) {
            _uiMessage.value = result.errors.first().message
            return result
        }
        viewModelScope.launch {
            repository.saveProfile(profile)
            repository.appendLog(
                LogSeverity.INFO,
                "PROFILE",
                "Saved Profile ${profile.id} (dup=${profile.packetDuplicationCount}/${profile.setupPacketDuplicationCount}, enc=${profile.encryptionMethod.displayName}).",
                profile.id
            )
            _uiMessage.value = "Profile ${profile.id} saved (${profile.effectiveNormalDuplication}× / ${profile.effectiveSetupDuplication}× dup)."
        }
        return result
    }

    fun resetProfile(profileId: Int) {
        viewModelScope.launch {
            repository.resetProfileToDefault(profileId)
            _uiMessage.value = "Profile $profileId restored to default configuration."
        }
    }

    fun addResolver(profileId: Int, address: String, portText: String, label: String): String? {
        val cleanAddress = address.trim()
        val port = portText.trim().toIntOrNull() ?: 53
        if (!ProfileValidator.isValidHostOrIp(cleanAddress)) {
            return "Enter a valid IPv4, IPv6, or DNS hostname."
        }
        if (port !in 1..65535) {
            return "Port must be between 1 and 65535."
        }
        viewModelScope.launch {
            repository.addResolver(profileId, cleanAddress, port, label)
            repository.appendLog(LogSeverity.INFO, "RESOLVER", "Added resolver $cleanAddress:$port to Profile $profileId.", profileId)
            _uiMessage.value = "Added resolver $cleanAddress:$port"
        }
        return null
    }

    fun toggleResolver(resolver: ResolverEntry) {
        viewModelScope.launch {
            repository.updateResolver(resolver.copy(enabled = !resolver.enabled))
        }
    }

    fun deleteResolver(resolver: ResolverEntry) {
        viewModelScope.launch {
            repository.deleteResolver(resolver)
            repository.appendLog(LogSeverity.INFO, "RESOLVER", "Removed resolver ${resolver.address}:${resolver.port} from Profile ${resolver.profileId}.", resolver.profileId)
        }
    }

    fun addPresetResolvers(profileId: Int) {
        viewModelScope.launch {
            val existing = repository.getProfile(profileId)?.resolvers.orEmpty().map { it.address }.toSet()
            val presets = listOf(
                Triple("1.1.1.1", 53, "Cloudflare"),
                Triple("8.8.8.8", 53, "Google"),
                Triple("9.9.9.9", 53, "Quad9"),
                Triple("208.67.222.222", 53, "OpenDNS")
            )
            var added = 0
            for ((addr, port, label) in presets) {
                if (addr !in existing) {
                    repository.addResolver(profileId, addr, port, label)
                    added++
                }
            }
            _uiMessage.value = if (added > 0) "Added $added preset resolvers to Profile $profileId." else "All preset resolvers already present."
        }
    }

    fun onConnectClicked(profile: VpnProfile, launchPermission: (Intent) -> Unit) {
        if (TunnelStateHolder.state.value.isActive) {
            disconnect()
            return
        }
        val validation = ProfileValidator.validateProfile(profile, requireEncryptionKey = true)
        if (!validation.isValid) {
            val firstError = validation.errors.joinToString(" ") { it.message }
            TunnelStateHolder.setState(TunnelConnectionState.ERROR, profile.id, error = firstError)
            viewModelScope.launch {
                repository.appendLog(LogSeverity.ERROR, "VALIDATE", firstError, profile.id)
            }
            return
        }
        val prepareIntent = VpnService.prepare(app)
        if (prepareIntent != null) {
            _pendingPermissionProfileId.value = profile.id
            launchPermission(prepareIntent)
            return
        }
        startVpnService(profile.id)
    }

    fun onVpnPermissionResult(granted: Boolean) {
        val profileId = _pendingPermissionProfileId.value
        _pendingPermissionProfileId.value = null
        if (granted && profileId != null) {
            startVpnService(profileId)
        } else {
            TunnelStateHolder.setState(
                TunnelConnectionState.ERROR,
                profileId,
                error = "Android VPN permission was denied."
            )
            viewModelScope.launch {
                repository.appendLog(LogSeverity.WARN, "VPN", "User declined Android VPN permission.", profileId)
            }
        }
    }

    private fun startVpnService(profileId: Int) {
        val intent = Intent(app, MasterDnsHevVpnService::class.java).apply {
            action = MasterDnsHevVpnService.ACTION_CONNECT
            putExtra(MasterDnsHevVpnService.EXTRA_PROFILE_ID, profileId)
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            app.startForegroundService(intent)
        } else {
            app.startService(intent)
        }
    }

    fun disconnect() {
        val intent = Intent(app, MasterDnsHevVpnService::class.java).apply {
            action = MasterDnsHevVpnService.ACTION_DISCONNECT
        }
        app.startService(intent)
    }

    fun refreshEngineAvailability() {
        viewModelScope.launch {
            val availability = engineInspector.inspect()
            _engineAvailability.value = availability
            _uiMessage.value = if (availability.allEnginesReady) {
                "Both native engines verified for ${availability.selectedAbi}."
            } else {
                "Engine check refreshed: native bundles missing for this build."
            }
        }
    }

    fun runSocks5Diagnostics(profile: VpnProfile) {
        if (_probeStatus.value.running) return
        _probeStatus.value = ProbeStatusUi(running = true)
        viewModelScope.launch(Dispatchers.IO) {
            val handshake = Socks5Probe.probeHandshake(profile.listenIp, profile.listenPort, timeoutMs = 1500)
            val msg = when (handshake) {
                is Socks5ProbeResult.Ready -> "Listening at ${profile.listenIp}:${profile.listenPort} (${handshake.latencyMs}ms)"
                is Socks5ProbeResult.Failed -> "Not reachable at ${profile.listenIp}:${profile.listenPort}: ${handshake.reason}"
            }
            val udpMsg = if (handshake is Socks5ProbeResult.Ready) {
                when (val udp = Socks5Probe.probeUdpAssociate(profile.listenIp, profile.listenPort, timeoutMs = 1500)) {
                    is UdpAssociateResult.Supported -> "UDP ASSOCIATE supported (relay port ${udp.bindPort}, ${udp.latencyMs}ms)"
                    is UdpAssociateResult.Unsupported -> "UDP ASSOCIATE unsupported: ${udp.reason}"
                    is UdpAssociateResult.Failed -> "UDP probe failed: ${udp.reason}"
                }
            } else {
                "Skipped (SOCKS5 listener offline)"
            }
            _probeStatus.value = ProbeStatusUi(
                running = false,
                lastResult = msg,
                isSuccess = handshake is Socks5ProbeResult.Ready,
                udpStatus = udpMsg
            )
            repository.appendLog(
                severity = if (handshake is Socks5ProbeResult.Ready) LogSeverity.INFO else LogSeverity.WARN,
                tag = "PROBE",
                message = "$msg | $udpMsg",
                profileId = profile.id
            )
        }
    }

    fun generateRedactedToml(profile: VpnProfile): String {
        val files = fileStore.filesForProfile(profile.id)
        return MasterDnsConfigGenerator.generateClientConfigToml(profile, files, redactSecret = true)
    }

    fun generateHevYaml(profile: VpnProfile): String = HevConfigGenerator.generateHevConfigYaml(profile)

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setDarkTheme(enabled) }
    }

    fun setAutoReconnect(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setAutoReconnect(enabled) }
    }

    fun setVerboseDiagnostics(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setVerboseDiagnostics(enabled) }
    }

    fun clearLogs() {
        viewModelScope.launch {
            repository.clearLogs()
            _uiMessage.value = "Diagnostic logs cleared."
        }
    }

    fun clearUiMessage() {
        _uiMessage.value = null
    }
}
