package com.example.vpn

import com.example.core.security.SecretRedactor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * Manages the lifecycle of the real MasterDnsVPN Go client process.
 * Captures stdout/stderr with automatic secret redaction and enforces clean shutdown.
 */
class MasterDnsProcessManager(
    private val onLog: (isError: Boolean, line: String) -> Unit
) {
    @Volatile
    private var process: Process? = null
    private var logJob: Job? = null
    private var knownSecrets: Collection<String> = emptyList()

    val isProcessAlive: Boolean
        get() = process?.isAlive == true

    fun start(
        binaryPath: String,
        configPath: String,
        workingDir: File,
        secretsToRedact: Collection<String>,
        scope: CoroutineScope
    ): Result<Unit> = runCatching {
        stop()
        knownSecrets = secretsToRedact
        val binary = File(binaryPath)
        require(binary.exists()) { "MasterDnsVPN binary not found at $binaryPath" }
        require(binary.canExecute()) { "MasterDnsVPN binary is not executable (check Android W^X / packaging mode)" }

        val pb = ProcessBuilder(binary.absolutePath, "-config", configPath)
            .directory(workingDir)
            .redirectErrorStream(false)

        val proc = pb.start()
        process = proc

        logJob = scope.launch(Dispatchers.IO) {
            val outJob = launch { streamLogs(proc.inputStream, isError = false) }
            val errJob = launch { streamLogs(proc.errorStream, isError = true) }
            outJob.join()
            errJob.join()
        }
    }

    private fun CoroutineScope.streamLogs(stream: java.io.InputStream, isError: Boolean) {
        runCatching {
            BufferedReader(InputStreamReader(stream)).use { reader ->
                while (isActive) {
                    val line = reader.readLine() ?: break
                    val redacted = SecretRedactor.redact(line, knownSecrets)
                    onLog(isError, redacted)
                }
            }
        }
    }

    fun stop(gracePeriodMs: Long = 2000L) {
        val current = process ?: return
        process = null
        logJob?.cancel()
        logJob = null
        runCatching { current.outputStream.close() }
        runCatching { current.destroy() }
        val exited = runCatching {
            current.waitFor(gracePeriodMs, TimeUnit.MILLISECONDS)
        }.getOrDefault(false)
        if (!exited) {
            runCatching { current.destroyForcibly() }
        }
    }
}
