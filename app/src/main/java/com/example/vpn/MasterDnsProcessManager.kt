package com.example.vpn

import com.example.core.security.SecretRedactor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile

/**
 * Controls the MasterDnsVPN engine through its JNI shared-library bridge.
 * No executable is extracted into writable app storage or launched with ProcessBuilder.
 */
class MasterDnsProcessManager(
    private val onLog: (isError: Boolean, line: String) -> Unit
) {
    @Volatile
    private var logJob: Job? = null

    @Volatile
    private var running = false

    private var knownSecrets: Collection<String> = emptyList()

    val isProcessAlive: Boolean
        get() = running && runCatching { MasterDnsNative.isRunning() }.getOrDefault(false)

    fun start(
        configPath: String,
        resolversPath: String,
        logPath: String,
        secretsToRedact: Collection<String>,
        scope: CoroutineScope
    ): Result<Unit> = runCatching {
        stop()
        require(File(configPath).isFile) { "MasterDnsVPN config not found: $configPath" }
        require(File(resolversPath).isFile) { "MasterDnsVPN resolver list not found: $resolversPath" }
        val logFile = File(logPath)
        logFile.parentFile?.mkdirs()
        runCatching { logFile.delete() }
        knownSecrets = secretsToRedact

        val started = try {
            MasterDnsNative.start(configPath, resolversPath, logPath)
        } catch (error: Throwable) {
            throw IllegalStateException("Unable to load or start libmasterdns_bridge.so: ${error.message}", error)
        }

        if (!started) {
            val detail = runCatching { MasterDnsNative.lastError() }.getOrNull().orEmpty()
            throw IllegalStateException(detail.ifBlank { "MasterDnsVPN JNI bridge returned false." })
        }

        running = true
        if (!isProcessAlive) {
            val detail = runCatching { MasterDnsNative.lastError() }.getOrNull().orEmpty()
            running = false
            throw IllegalStateException(detail.ifBlank { "MasterDnsVPN stopped immediately after startup." })
        }

        logJob = scope.launch(Dispatchers.IO) {
            var offset = 0L
            while (isActive && isProcessAlive) {
                if (logFile.isFile) {
                    runCatching {
                        RandomAccessFile(logFile, "r").use { file ->
                            if (file.length() < offset) offset = 0L
                            file.seek(offset)
                            while (true) {
                                val line = file.readLine() ?: break
                                offset = file.filePointer
                                val redacted = SecretRedactor.redact(line, knownSecrets)
                                if (redacted.isNotBlank()) onLog(false, redacted)
                            }
                        }
                    }.onFailure { error ->
                        onLog(true, "Unable to read MasterDnsVPN log: ${error.message}")
                    }
                }
                delay(400L)
            }
        }
    }

    fun stop() {
        logJob?.cancel()
        logJob = null
        if (running || runCatching { MasterDnsNative.isRunning() }.getOrDefault(false)) {
            val stopped = runCatching { MasterDnsNative.stop() }.getOrDefault(false)
            if (!stopped) {
                val detail = runCatching { MasterDnsNative.lastError() }.getOrNull().orEmpty()
                onLog(true, detail.ifBlank { "MasterDnsVPN native bridge did not confirm shutdown." })
            }
        }
        running = false
    }
}
