package com.example.vpn

import android.net.LocalServerSocket
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * Unix domain socket server matching masterking32/MasterDnsVPN's upstream
 * Android VpnService socket protection protocol (SCM_RIGHTS FD passing).
 *
 * For every upstream UDP socket FD received, invokes protectFn(fd) so outbound
 * DNS resolver packets bypass the active TUN interface and never create routing loops.
 */
class UnixProtectSocketServer(
    private val socketPath: String,
    private val protectFn: (Int) -> Boolean,
    private val onLog: (String) -> Unit
) {
    private var serverSocket: LocalServerSocket? = null
    private var acceptJob: Job? = null
    private val protectedCount = AtomicInteger(0)

    val totalProtectedFds: Int
        get() = protectedCount.get()

    fun start(scope: CoroutineScope): Result<Unit> = runCatching {
        stop()
        val file = File(socketPath)
        file.parentFile?.mkdirs()
        if (file.exists()) {
            file.delete()
        }
        // Use LocalSocket bound to filesystem path so native Go client can connect via AF_UNIX
        val boundSocket = LocalSocket()
        boundSocket.bind(LocalSocketAddress(socketPath, LocalSocketAddress.Namespace.FILESYSTEM))
        val localServer = LocalServerSocket(boundSocket.fileDescriptor)
        serverSocket = localServer

        acceptJob = scope.launch(Dispatchers.IO) {
            onLog("Protect socket server listening on $socketPath")
            while (isActive) {
                val client = runCatching { localServer.accept() }.getOrNull() ?: break
                launch(Dispatchers.IO) { handleClient(client) }
            }
        }
    }

    private fun handleClient(client: LocalSocket) {
        try {
            client.use { sock ->
                val inp = sock.inputStream
                val out = sock.outputStream
                // The Go peer sends one trigger byte together with SCM_RIGHTS.
                val trigger = inp.read()
                val fds = sock.ancillaryFileDescriptors
                if (trigger != 0x01 || fds.isNullOrEmpty()) {
                    out.write(0x00)
                    out.flush()
                    return
                }
                var allProtected = true
                for (fd in fds) {
                    val ok = runCatching {
                        ParcelFileDescriptor.dup(fd).use { duplicate ->
                            protectFn(duplicate.fd)
                        }
                    }.getOrDefault(false)
                    if (ok) {
                        protectedCount.incrementAndGet()
                    } else {
                        allProtected = false
                    }
                }
                out.write(if (allProtected) 0x01 else 0x00)
                out.flush()
            }
        } catch (err: Exception) {
            onLog("Protect socket client error: ${err.message}")
        }
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { File(socketPath).delete() }
    }
}
