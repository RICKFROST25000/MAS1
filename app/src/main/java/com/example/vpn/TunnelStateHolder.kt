package com.example.vpn

import com.example.core.model.LiveTunnelMetrics
import com.example.core.model.StartupStage
import com.example.core.model.StartupStepStatus
import com.example.core.model.TunnelConnectionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Process-wide observable state bridge between MasterDnsHevVpnService and ViewModel/UI.
 */
object TunnelStateHolder {

    private val initialStages = listOf(
        StartupStage(1, "Validate selected profile"),
        StartupStage(2, "Check Android VPN permission"),
        StartupStage(3, "Start MasterDnsVPN engine"),
        StartupStage(4, "Verify MasterDnsVPN process"),
        StartupStage(5, "Verify SOCKS5 listener"),
        StartupStage(6, "Create Android TUN interface"),
        StartupStage(7, "Start HEV SOCKS5 Tunnel"),
        StartupStage(8, "Verify HEV engine running"),
        StartupStage(9, "Perform connectivity checks"),
        StartupStage(10, "Confirm active tunnel")
    )

    private val _state = MutableStateFlow(TunnelConnectionState.DISCONNECTED)
    val state: StateFlow<TunnelConnectionState> = _state.asStateFlow()

    private val _activeProfileId = MutableStateFlow<Int?>(null)
    val activeProfileId: StateFlow<Int?> = _activeProfileId.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _metrics = MutableStateFlow(LiveTunnelMetrics())
    val metrics: StateFlow<LiveTunnelMetrics> = _metrics.asStateFlow()

    private val _stages = MutableStateFlow(initialStages)
    val stages: StateFlow<List<StartupStage>> = _stages.asStateFlow()

    fun resetStages() {
        _stages.value = initialStages
    }

    fun updateStage(order: Int, status: StartupStepStatus, detail: String = "") {
        _stages.update { list ->
            list.map { stage ->
                if (stage.order == order) stage.copy(status = status, detail = detail) else stage
            }
        }
    }

    fun setState(newState: TunnelConnectionState, profileId: Int? = _activeProfileId.value, error: String? = null) {
        _state.value = newState
        _activeProfileId.value = profileId
        _errorMessage.value = error
    }

    fun updateMetrics(transform: (LiveTunnelMetrics) -> LiveTunnelMetrics) {
        _metrics.update(transform)
    }

    fun resetMetrics() {
        _metrics.value = LiveTunnelMetrics()
    }
}
