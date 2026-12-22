package com.example.vpn

import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

sealed class Socks5ProbeResult {
    data class Ready(val latencyMs: Int) : Socks5ProbeResult()
    data class Failed(val reason: String) : Socks5ProbeResult()
}

sealed class UdpAssociateResult {
    data class Supported(val bindPort: Int, val latencyMs: Int) : UdpAssociateResult()
    data class Unsupported(val replyCode: Int, val reason: String) : UdpAssociateResult()
    data class Failed(val reason: String) : UdpAssociateResult()
}

/**
 * Verifies real RFC 1928 SOCKS5 listener readiness and UDP ASSOCIATE support.
 * Never assumes a process is ready merely because it started.
 */
object Socks5Probe {

    fun probeHandshake(
        host: String,
        port: Int,
        timeoutMs: Int = 2000
    ): Socks5ProbeResult {
        val startNanos = System.nanoTime()
        return runCatching {
            Socket().use { socket ->
                socket.soTimeout = timeoutMs
                socket.connect(InetSocketAddress(host, port), timeoutMs)
                val out: OutputStream = socket.getOutputStream()
                val inp: InputStream = socket.getInputStream()

                // RFC 1928 greeting: VER=5, NMETHODS=1, METHOD=0 (No Auth)
                out.write(byteArrayOf(0x05, 0x01, 0x00))
                out.flush()

                val response = ByteArray(2)
                val read = readFully(inp, response)
                if (read < 2) {
                    return Socks5ProbeResult.Failed("Truncated SOCKS5 greeting response ($read bytes)")
                }
                if (response[0] != 0x05.toByte()) {
                    return Socks5ProbeResult.Failed("Unexpected SOCKS version: 0x${"%02x".format(response[0])}")
                }
                if (response[1] != 0x00.toByte()) {
                    return Socks5ProbeResult.Failed("SOCKS5 auth method rejected: 0x${"%02x".format(response[1])}")
                }
                val elapsedMs = ((System.nanoTime() - startNanos) / 1_000_000L).toInt().coerceAtLeast(1)
                Socks5ProbeResult.Ready(elapsedMs)
            }
        }.getOrElse { err ->
            Socks5ProbeResult.Failed(err.message ?: "Unable to connect to SOCKS5 listener at $host:$port")
        }
    }

    fun probeUdpAssociate(
        host: String,
        port: Int,
        timeoutMs: Int = 2500
    ): UdpAssociateResult {
        val startNanos = System.nanoTime()
        return runCatching {
            Socket().use { socket ->
                socket.soTimeout = timeoutMs
                socket.connect(InetSocketAddress(host, port), timeoutMs)
                val out = socket.getOutputStream()
                val inp = socket.getInputStream()

                // Greeting
                out.write(byteArrayOf(0x05, 0x01, 0x00))
                out.flush()
                val greet = ByteArray(2)
                if (readFully(inp, greet) < 2 || greet[0] != 0x05.toByte() || greet[1] != 0x00.toByte()) {
                    return UdpAssociateResult.Failed("SOCKS5 greeting failed before UDP ASSOCIATE probe")
                }

                // CMD=0x03 (UDP ASSOCIATE), ATYP=0x01 (IPv4 0.0.0.0:0)
                out.write(byteArrayOf(0x05, 0x03, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                out.flush()

                val header = ByteArray(4)
                if (readFully(inp, header) < 4 || header[0] != 0x05.toByte()) {
                    return UdpAssociateResult.Failed("Invalid UDP ASSOCIATE response header")
                }
                val rep = header[1].toInt() and 0xFF
                if (rep != 0x00) {
                    return UdpAssociateResult.Unsupported(
                        replyCode = rep,
                        reason = when (rep) {
                            0x07 -> "Command not supported (no SOCKS5 UDP ASSOCIATE)"
                            0x01 -> "General SOCKS server failure"
                            else -> "SOCKS5 reply code 0x${"%02x".format(rep)}"
                        }
                    )
                }
                val addrLen = when (header[3].toInt() and 0xFF) {
                    0x01 -> 4
                    0x04 -> 16
                    0x03 -> inp.read().coerceAtLeast(0)
                    else -> 0
                }
                if (addrLen > 0) readFully(inp, ByteArray(addrLen))
                val portBytes = ByteArray(2)
                readFully(inp, portBytes)
                val bindPort = ((portBytes[0].toInt() and 0xFF) shl 8) or (portBytes[1].toInt() and 0xFF)
                val elapsedMs = ((System.nanoTime() - startNanos) / 1_000_000L).toInt().coerceAtLeast(1)
                UdpAssociateResult.Supported(bindPort, elapsedMs)
            }
        }.getOrElse { err ->
            UdpAssociateResult.Failed(err.message ?: "UDP ASSOCIATE probe failed")
        }
    }

    /**
     * Tests an ordinary app-UID socket without VpnService.protect().
     * With the VPN active, this connection must traverse Android TUN, HEV,
     * and the local MasterDnsVPN SOCKS5 listener.
     */
    fun probeDirectTcpConnect(
        targetHost: String,
        targetPort: Int,
        timeoutMs: Int = 6000
    ): Socks5ProbeResult {
        val startNanos = System.nanoTime()
        return runCatching {
            Socket().use { socket ->
                socket.soTimeout = timeoutMs
                socket.connect(InetSocketAddress(targetHost, targetPort), timeoutMs)
                val elapsedMs = ((System.nanoTime() - startNanos) / 1_000_000L).toInt().coerceAtLeast(1)
                Socks5ProbeResult.Ready(elapsedMs)
            }
        }.getOrElse { error ->
            Socks5ProbeResult.Failed(error.message ?: "Direct VPN-routed connection to $targetHost:$targetPort failed")
        }
    }

    fun probeTcpConnect(
        proxyHost: String,
        proxyPort: Int,
        targetHost: String,
        targetPort: Int,
        timeoutMs: Int = 5000
    ): Socks5ProbeResult {
        val startNanos = System.nanoTime()
        return runCatching {
            Socket().use { socket ->
                socket.soTimeout = timeoutMs
                socket.connect(InetSocketAddress(proxyHost, proxyPort), timeoutMs)
                val out = socket.getOutputStream()
                val inp = socket.getInputStream()

                out.write(byteArrayOf(0x05, 0x01, 0x00))
                out.flush()
                val greet = ByteArray(2)
                if (readFully(inp, greet) < 2 || greet[0] != 0x05.toByte() || greet[1] != 0x00.toByte()) {
                    return Socks5ProbeResult.Failed("SOCKS5 greeting rejected")
                }

                val hostBytes = targetHost.toByteArray(Charsets.US_ASCII)
                val req = ByteArray(4 + 1 + hostBytes.size + 2)
                req[0] = 0x05 // VER
                req[1] = 0x01 // CONNECT
                req[2] = 0x00 // RSV
                req[3] = 0x03 // DOMAINNAME
                req[4] = hostBytes.size.toByte()
                System.arraycopy(hostBytes, 0, req, 5, hostBytes.size)
                req[5 + hostBytes.size] = ((targetPort shr 8) and 0xFF).toByte()
                req[6 + hostBytes.size] = (targetPort and 0xFF).toByte()
                out.write(req)
                out.flush()

                val reply = ByteArray(4)
                if (readFully(inp, reply) < 4 || reply[1] != 0x00.toByte()) {
                    val code = if (reply.size > 1) reply[1].toInt() and 0xFF else -1
                    return Socks5ProbeResult.Failed("SOCKS5 CONNECT failed with code 0x${"%02x".format(code)}")
                }
                val elapsedMs = ((System.nanoTime() - startNanos) / 1_000_000L).toInt().coerceAtLeast(1)
                Socks5ProbeResult.Ready(elapsedMs)
            }
        }.getOrElse { err ->
            Socks5ProbeResult.Failed(err.message ?: "TCP CONNECT probe failed")
        }
    }

    private fun readFully(inp: InputStream, buffer: ByteArray): Int {
        var offset = 0
        while (offset < buffer.size) {
            val count = inp.read(buffer, offset, buffer.size - offset)
            if (count <= 0) break
            offset += count
        }
        return offset
    }
}
