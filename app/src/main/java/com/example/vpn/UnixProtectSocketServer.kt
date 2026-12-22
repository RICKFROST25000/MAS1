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
                handleClient(client)
            }
        }
    }

    private fun handleClient(client: LocalSocket) {
        try {
            client.use { sock ->
                val inp = sock.inputStream
                val out = sock.outputStream
                // Read trigger byte sent alongside SCM_RIGHTS ancillary FD
                val buffer = ByteArray(1)
                inp.read(buffer)
                val fds = sock.ancillaryFileDescriptors
                if (fds.isNullOrEmpty()) {
                    out.write(0x00)
                    out.flush()
                    return
                }
                var allProtected = true
                for (fd in fds) {
                    val pfd = ParcelFileDescriptor.dup(fd)
                    pfd.use {
                        val ok = protectFn(it.fd)
                        if (ok) {
                            protectedCount.incrementAndGet()
                        } else {
                            allProtected = false
                        }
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
