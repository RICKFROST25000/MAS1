package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.MasterDnsApplication
import com.example.R
import com.example.core.config.AbiSelector
import com.example.core.config.ProfileValidator
import com.example.core.model.LogSeverity
import com.example.core.model.StartupStepStatus
import com.example.core.model.TunnelConnectionState
import com.example.core.model.UdpForwardingMode
import com.example.core.model.VpnProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * Real Android VpnService implementing the complete 10-step startup lifecycle,
 * reverse-order shutdown, single-instance guard, SCM_RIGHTS socket protection,
 * network transition monitoring, bounded exponential backoff, and stats polling.
 */
class MasterDnsHevVpnService : VpnService() {

    companion object {
        const val ACTION_CONNECT = "com.example.vpn.ACTION_CONNECT"
        const val ACTION_DISCONNECT = "com.example.vpn.ACTION_DISCONNECT"
        const val EXTRA_PROFILE_ID = "extra_profile_id"
        private const val NOTIFICATION_CHANNEL_ID = "masterdns_vpn_channel"
        private const val NOTIFICATION_ID = 41001

        private val singleInstanceGuard = SingleInstanceGuard()
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tunnelJob: Job? = null
    private var statsJob: Job? = null

    private var tunInterface: ParcelFileDescriptor? = null
    private var protectServer: UnixProtectSocketServer? = null
    private val masterDnsProcess = MasterDnsProcessManager { isError, line ->
        logAsync(
            severity = if (isError) LogSeverity.WARN else LogSeverity.INFO,
            tag = "MASTERDNS",
            message = line,
            profileId = currentProfileId
        )
    }
    private val hevBridge = HevTunnelBridge()
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var currentProfileId: Int? = null
    private var sessionStartMs: Long = 0L
    private var lastBytesUp: Long = 0L
    private var lastBytesDown: Long = 0L

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                serviceScope.launch { shutdownTunnel("User disconnected") }
                return START_NOT_STICKY
            }
            ACTION_CONNECT -> {
                val profileId = intent.getIntExtra(EXTRA_PROFILE_ID, 1).coerceIn(1, 3)
                if (!singleInstanceGuard.tryAcquire()) {
                    logAsync(LogSeverity.WARN, "VPN", "Duplicate tunnel start ignored — an instance is already active.", profileId)
                    return START_NOT_STICKY
                }
                currentProfileId = profileId
                startForeground(NOTIFICATION_ID, buildNotification("Starting tunnel...", profileId))
                tunnelJob = serviceScope.launch {
                    runStartupSequence(profileId)
                }
                return START_STICKY
            }
            else -> return START_NOT_STICKY
        }
    }

    override fun onRevoke() {
        logAsync(LogSeverity.WARN, "VPN", "VPN permission revoked by system.", currentProfileId)
        serviceScope.launch { shutdownTunnel("VPN permission revoked") }
        super.onRevoke()
    }

    override fun onDestroy() {
        runCatching { unregisterNetworkCallback() }
        masterDnsProcess.stop()
        runCatching { hevBridge.stopService() }
        runCatching { protectServer?.stop() }
        runCatching { tunInterface?.close() }
        tunInterface = null
        singleInstanceGuard.release()
        serviceScope.cancel()
        super.onDestroy()
    }

    private suspend fun runStartupSequence(profileId: Int) {
        val app = application as MasterDnsApplication
        val repository = app.repository
        val fileStore = app.fileStore
        val inspector = EngineAssetInspector(this)

        TunnelStateHolder.resetStages()
        TunnelStateHolder.resetMetrics()
        TunnelStateHolder.setState(TunnelConnectionState.VALIDATING_PROFILE, profileId)

        // Stage 1: Validate selected profile
        TunnelStateHolder.updateStage(1, StartupStepStatus.ACTIVE, "Checking profile $profileId")
        val profile = repository.getProfile(profileId)
        if (profile == null) {
            failStartup(1, profileId, "Profile $profileId could not be loaded from local storage.")
            return
        }
        val validation = ProfileValidator.validateProfile(profile, requireEncryptionKey = true)
        if (!validation.isValid) {
            val msg = validation.errors.joinToString(" | ") { it.message }
            failStartup(1, profileId, msg)
            return
        }
        TunnelStateHolder.updateStage(1, StartupStepStatus.PASSED, "Valid (${profile.effectiveNormalDuplication}× / ${profile.effectiveSetupDuplication}× dup)")
        logAsync(LogSeverity.INFO, "VPN", "Profile ${profile.id} validated: ${profile.domains.joinToString()}", profileId)

        // Stage 2: Check Android VPN permission
        TunnelStateHolder.setState(TunnelConnectionState.REQUESTING_PERMISSION, profileId)
        TunnelStateHolder.updateStage(2, StartupStepStatus.ACTIVE, "Checking VpnService.prepare()")
        if (prepare(this) != null) {
            failStartup(2, profileId, "Android VPN permission is required before starting the tunnel.")
            return
        }
        TunnelStateHolder.updateStage(2, StartupStepStatus.PASSED, "Permission granted")

        // Verify real engine availability before spawning anything
        val availability = inspector.inspect()
        if (!availability.allEnginesReady) {
            val details = buildString {
                if (!availability.masterDnsAvailable) append("MasterDnsVPN: ${availability.masterDnsDetail}. ")
                if (!availability.hevAvailable) append("HEV: ${availability.hevDetail}")
            }.trim()
            failStartup(3, profileId, details)
            return
        }

        val configFiles = fileStore.writeProfileConfigs(profile)
        val backoff = BackoffPolicy(baseDelayMs = 1000L, maxDelayMs = 16_000L, maxAttempts = profile.maxRetries.coerceAtLeast(1))

        // Start Unix protect socket server (SCM_RIGHTS)
        val protect = UnixProtectSocketServer(
            socketPath = configFiles.protectSocketPath,
            protectFn = { fd -> protect(fd) },
            onLog = { msg -> logAsync(LogSeverity.DEBUG, "PROTECT", msg, profileId) }
        )
        protect.start(serviceScope).onFailure { err ->
            failStartup(3, profileId, "Failed to start VpnService protect socket: ${err.message}")
            return
        }
        protectServer = protect

        // Stage 3: Start MasterDnsVPN engine
        TunnelStateHolder.setState(TunnelConnectionState.STARTING_MASTERDNS, profileId)
        TunnelStateHolder.updateStage(3, StartupStepStatus.ACTIVE, "Launching for ${availability.selectedAbi}")
        val selectedAbi = availability.selectedAbi ?: run {
            failStartup(3, profileId, "No supported Android ABI is available.")
            return
        }
        val masterDnsLogPath = File(configFiles.profileDirPath, "masterdns.log").absolutePath
        val startResult = masterDnsProcess.start(
            configPath = configFiles.masterDnsConfigPath,
            resolversPath = configFiles.resolversFilePath,
            logPath = masterDnsLogPath,
            secretsToRedact = listOfNotNull(profile.encryptionKey.takeIf { it.isNotBlank() }),
            scope = serviceScope
        )
        if (startResult.isFailure) {
            failStartup(3, profileId, "MasterDnsVPN launch failed: ${startResult.exceptionOrNull()?.message}")
            return
        }
        TunnelStateHolder.updateStage(3, StartupStepStatus.PASSED, "Spawned with profile TOML")

        // Stage 4: Verify MasterDnsVPN process
        TunnelStateHolder.setState(TunnelConnectionState.VERIFYING_PROCESS, profileId)
        TunnelStateHolder.updateStage(4, StartupStepStatus.ACTIVE, "Checking process stability")
        delay(400L)
        if (!masterDnsProcess.isProcessAlive) {
            failStartup(4, profileId, "MasterDnsVPN process exited unexpectedly. Check Diagnostics logs.")
            return
        }
        TunnelStateHolder.updateStage(4, StartupStepStatus.PASSED, "Process alive")

        // Stage 5: Probe real SOCKS5 listener readiness
        TunnelStateHolder.setState(TunnelConnectionState.PROBING_SOCKS5, profileId)
        TunnelStateHolder.updateStage(5, StartupStepStatus.ACTIVE, "Probing ${profile.listenIp}:${profile.listenPort}")
        var socksReady: Socks5ProbeResult.Ready? = null
        for (attempt in 1..profile.maxRetries.coerceAtLeast(1) + 2) {
            val probe = Socks5Probe.probeHandshake(profile.listenIp, profile.listenPort, timeoutMs = 1500)
            if (probe is Socks5ProbeResult.Ready) {
                socksReady = probe
                break
            }
            if (!masterDnsProcess.isProcessAlive) break
            TunnelStateHolder.updateMetrics { it.copy(retryCount = attempt) }
            delay(backoff.delayForAttempt(attempt).coerceAtMost(4000L))
        }
        if (socksReady == null) {
            failStartup(5, profileId, "SOCKS5 listener at ${profile.listenIp}:${profile.listenPort} did not respond to RFC 1928 handshake.")
            return
        }
        val udpProbe = Socks5Probe.probeUdpAssociate(profile.listenIp, profile.listenPort, timeoutMs = 1500)
        val udpSupported = udpProbe is UdpAssociateResult.Supported
        TunnelStateHolder.updateMetrics {
            it.copy(socks5LatencyMs = socksReady.latencyMs, udpAssociateSupported = udpSupported)
        }
        TunnelStateHolder.updateStage(5, StartupStepStatus.PASSED, "Ready (${socksReady.latencyMs}ms, UDP=${if (udpSupported) "yes" else "no"})")
        if (profile.udpMode == UdpForwardingMode.UDP_NATIVE && !udpSupported) {
            failStartup(5, profileId, "UDP-in-UDP was selected but MasterDnsVPN did not accept SOCKS5 UDP ASSOCIATE.")
            return
        }

        // Stage 6: Create Android TUN interface
        TunnelStateHolder.setState(TunnelConnectionState.CREATING_TUN, profileId)
        TunnelStateHolder.updateStage(6, StartupStepStatus.ACTIVE, "Configuring MTU ${profile.tunMtu}")
        val tun = runCatching {
            val builder = Builder()
                .setSession("MasterDNS VPN · Profile ${profile.id}")
                .setMtu(profile.tunMtu)
                .addAddress(profile.tunIpv4, 30)
                .addRoute("0.0.0.0", 0)
                .addDnsServer("1.1.1.1")
            // Keep this UID inside the VPN so its direct connectivity check tests the
            // real TUN route. MasterDnsVPN resolver sockets are protected individually
            // through FD_CONTROL_UNIX_SOCKET instead of excluding the whole application.
            if (profile.ipv6Enabled) {
                builder.addAddress(profile.tunIpv6, 126)
                builder.addRoute("::", 0)
            }
            builder.establish()
        }.getOrNull()
        if (tun == null) {
            failStartup(6, profileId, "Failed to establish Android TUN interface.")
            return
        }
        tunInterface = tun
        TunnelStateHolder.updateStage(6, StartupStepStatus.PASSED, "TUN established (fd=${tun.fd})")

        // Stage 7: Start HEV SOCKS5 Tunnel
        TunnelStateHolder.setState(TunnelConnectionState.STARTING_HEV, profileId)
        TunnelStateHolder.updateStage(7, StartupStepStatus.ACTIVE, "Calling TProxyStartService")
        val hevResult = hevBridge.startService(configFiles.hevConfigPath, tun.fd)
        if (hevResult.isFailure || hevResult.getOrDefault(false) != true) {
            failStartup(7, profileId, "HEV failed to start: ${hevResult.exceptionOrNull()?.message ?: "TProxyStartService returned false"}")
            return
        }
        TunnelStateHolder.updateStage(7, StartupStepStatus.PASSED, "HEV started")

        // Stage 8: Verify HEV is running
        TunnelStateHolder.setState(TunnelConnectionState.VERIFYING_HEV, profileId)
        TunnelStateHolder.updateStage(8, StartupStepStatus.ACTIVE, "Checking TProxyIsRunning")
        delay(250L)
        if (!hevBridge.isRunning()) {
            failStartup(8, profileId, "HEV reported not running immediately after start.")
            return
        }
        TunnelStateHolder.updateStage(8, StartupStepStatus.PASSED, "HEV active")

        // Stage 9: Direct app-UID traffic test. This socket is intentionally not
        // protected, so Android must route it through the VPN TUN and HEV.
        TunnelStateHolder.setState(TunnelConnectionState.CHECKING_CONNECTIVITY, profileId)
        TunnelStateHolder.updateStage(9, StartupStepStatus.ACTIVE, "Testing direct TCP traffic through Android VPN routing")
        val connectCheck = Socks5Probe.probeDirectTcpConnect("1.1.1.1", 443, timeoutMs = 6000)
        if (connectCheck !is Socks5ProbeResult.Ready) {
            val detail = (connectCheck as? Socks5ProbeResult.Failed)?.reason ?: "Unknown error"
            failStartup(9, profileId, "End-to-end VPN traffic test failed: $detail")
            return
        }
        TunnelStateHolder.updateStage(9, StartupStepStatus.PASSED, "Direct VPN-routed TCP connection verified (${connectCheck.latencyMs}ms)")

        // Stage 10: Connected
        sessionStartMs = System.currentTimeMillis()
        lastBytesUp = 0L
        lastBytesDown = 0L
        TunnelStateHolder.updateStage(10, StartupStepStatus.PASSED, "Tunnel live")
        TunnelStateHolder.setState(TunnelConnectionState.CONNECTED, profileId)
        updateNotification("Connected · ${profile.name}", profileId)
        registerNetworkCallback(profile)
        startStatsPolling(profile)
        logAsync(LogSeverity.INFO, "VPN", "Connected on Profile ${profile.id} (${profile.effectiveNormalDuplication}× / ${profile.effectiveSetupDuplication}×).", profileId)
    }

    private suspend fun failStartup(stageOrder: Int, profileId: Int, reason: String) {
        TunnelStateHolder.updateStage(stageOrder, StartupStepStatus.FAILED, reason)
        logAsync(LogSeverity.ERROR, "VPN", "Startup failed at step $stageOrder: $reason", profileId)
        shutdownTunnel(reason, markAsError = true)
    }

    private suspend fun shutdownTunnel(reason: String, markAsError: Boolean = false) {
        val profileId = currentProfileId
        TunnelStateHolder.setState(TunnelConnectionState.DISCONNECTING, profileId)
        statsJob?.cancel()
        statsJob = null
        unregisterNetworkCallback()

        // Reverse shutdown order: HEV -> TUN -> MasterDnsVPN -> Protect Socket
        runCatching { hevBridge.stopService() }
        runCatching { tunInterface?.close() }
        tunInterface = null
        masterDnsProcess.stop()
        runCatching { protectServer?.stop() }
        protectServer = null

        val durationSec = if (sessionStartMs > 0L) ((System.currentTimeMillis() - sessionStartMs) / 1000L) else 0L
        if (profileId != null && sessionStartMs > 0L) {
            runCatching {
                (application as MasterDnsApplication).repository.recordSessionStats(
                    profileId = profileId,
                    bytesUp = lastBytesUp,
                    bytesDown = lastBytesDown,
                    durationSec = durationSec
                )
            }
        }
        sessionStartMs = 0L
        singleInstanceGuard.release()

        if (markAsError) {
            TunnelStateHolder.setState(TunnelConnectionState.ERROR, profileId, error = reason)
        } else {
            TunnelStateHolder.setState(TunnelConnectionState.DISCONNECTED, null, error = null)
        }
        logAsync(if (markAsError) LogSeverity.ERROR else LogSeverity.INFO, "VPN", "Shutdown complete: $reason", profileId)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startStatsPolling(profile: VpnProfile) {
        statsJob?.cancel()
        statsJob = serviceScope.launch {
            while (isActive) {
                delay(1000L)
                if (!masterDnsProcess.isProcessAlive || !hevBridge.isRunning()) {
                    logAsync(LogSeverity.ERROR, "VPN", "Engine stopped unexpectedly during session.", profile.id)
                    shutdownTunnel("Engine stopped unexpectedly", markAsError = true)
                    break
                }
                val stats = hevBridge.getStats()
                val duration = if (sessionStartMs > 0L) (System.currentTimeMillis() - sessionStartMs) / 1000L else 0L
                val txBytes = stats?.txBytes ?: lastBytesUp
                val rxBytes = stats?.rxBytes ?: lastBytesDown
                val upRate = (txBytes - lastBytesUp).coerceAtLeast(0L)
                val downRate = (rxBytes - lastBytesDown).coerceAtLeast(0L)
                lastBytesUp = txBytes
                lastBytesDown = rxBytes

                TunnelStateHolder.updateMetrics {
                    it.copy(
                        uploadBytesPerSec = upRate,
                        downloadBytesPerSec = downRate,
                        sessionBytesUp = txBytes,
                        sessionBytesDown = rxBytes,
                        sessionDurationSec = duration,
                        txPackets = stats?.txPackets ?: it.txPackets,
                        rxPackets = stats?.rxPackets ?: it.rxPackets,
                        protectedFdCount = protectServer?.totalProtectedFds ?: 0
                    )
                }
            }
        }
    }

    private fun registerNetworkCallback(profile: VpnProfile) {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val caps = cm.getNetworkCapabilities(network)
                val netLabel = when {
                    caps == null -> "Unknown"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                    else -> "Other"
                }
                TunnelStateHolder.updateMetrics { it.copy(activeNetworkType = netLabel) }
                logAsync(LogSeverity.INFO, "NET", "Network available: $netLabel", profile.id)
            }

            override fun onLost(network: Network) {
                TunnelStateHolder.updateMetrics { it.copy(activeNetworkType = "Offline") }
                logAsync(LogSeverity.WARN, "NET", "Underlying network lost; awaiting transition recovery.", profile.id)
            }
        }
        networkCallback = cb
        runCatching { cm.registerNetworkCallback(request, cb) }
    }

    private fun unregisterNetworkCallback() {
        val cb = networkCallback ?: return
        networkCallback = null
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        runCatching { cm.unregisterNetworkCallback(cb) }
    }

    private fun logAsync(severity: LogSeverity, tag: String, message: String, profileId: Int?) {
        val app = application as? MasterDnsApplication ?: return
        serviceScope.launch {
            app.repository.appendLog(severity, tag, message, profileId)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                getString(R.string.vpn_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.vpn_notification_channel_desc)
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(text: String, profileId: Int) {
        getSystemService(NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID, buildNotification(text, profileId))
    }

    private fun buildNotification(statusText: String, profileId: Int): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val disconnectIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, MasterDnsHevVpnService::class.java).apply { action = ACTION_DISCONNECT },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.vpn_notification_title))
            .setContentText("P$profileId · $statusText")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.vpn_action_disconnect), disconnectIntent)
            .build()
    }
}
