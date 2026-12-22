package com.example

import com.example.core.config.AbiSelector
import com.example.core.config.HevConfigGenerator
import com.example.core.config.MasterDnsConfigGenerator
import com.example.core.config.ProfileValidator
import com.example.core.model.DefaultProfilesFactory
import com.example.core.model.EncryptionMethod
import com.example.core.model.ProfileConfigFiles
import com.example.core.model.UdpForwardingMode
import com.example.core.security.SecretRedactor
import com.example.vpn.BackoffPolicy
import com.example.vpn.SingleInstanceGuard
import com.example.vpn.Socks5Probe
import com.example.vpn.Socks5ProbeResult
import com.example.vpn.UdpAssociateResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

class MasterDnsCoreUnitTest {

    @Test
    fun `default factory creates exactly three distinct profiles with default 4x on profile 1`() {
        val profiles = DefaultProfilesFactory.createInitialProfiles()
        assertEquals(3, profiles.size)
        assertEquals(listOf(1, 2, 3), profiles.map { it.id })
        assertEquals(4, profiles[0].packetDuplicationCount)
        assertEquals(6, profiles[0].setupPacketDuplicationCount)
        assertTrue(profiles[0].domains != profiles[1].domains)
        assertTrue(profiles[1].domains != profiles[2].domains)
    }

    @Test
    fun `duplication validation accepts 1, 4, 8, 12 and rejects invalid bounds`() {
        for (valid in listOf(1, 4, 8, 12)) {
            val res = ProfileValidator.validateDuplication(normal = valid, setup = valid, serverLimit = 12)
            assertTrue("Expected $valid to be valid", res.isValid)
        }
        assertFalse(ProfileValidator.validateDuplication(0, 4).isValid)
        assertFalse(ProfileValidator.validateDuplication(13, 13).isValid)
        assertFalse(ProfileValidator.validateDuplication(4, 13).isValid)
        assertFalse("Setup < normal must fail", ProfileValidator.validateDuplication(normal = 6, setup = 4).isValid)

        val clamped = ProfileValidator.validateDuplication(normal = 10, setup = 12, serverLimit = 6)
        assertTrue("Warning only when exceeding server limit", clamped.isValid)
        assertTrue(clamped.warnings.isNotEmpty())
    }

    @Test
    fun `effective duplication clamps cleanly to server capability ceiling`() {
        val base = DefaultProfilesFactory.createInitialProfiles()[0].copy(
            packetDuplicationCount = 12,
            setupPacketDuplicationCount = 12,
            serverMaxDuplicationLimit = 6
        )
        assertEquals(6, base.effectiveNormalDuplication)
        assertEquals(6, base.effectiveSetupDuplication)
        val impact = ProfileValidator.calculateDuplicationImpact(base)
        assertTrue(impact.serverClamped)
        assertEquals(12, impact.requestedNormal)
        assertEquals(6, impact.effectiveNormal)
    }

    @Test
    fun `masterdns toml generator escapes strings and redacts secrets when requested`() {
        val profile = DefaultProfilesFactory.createInitialProfiles()[0].copy(
            encryptionMethod = EncryptionMethod.AES_256_GCM,
            encryptionKey = "super-secret-psk-value-1234567890",
            packetDuplicationCount = 8,
            setupPacketDuplicationCount = 10
        )
        val files = ProfileConfigFiles(
            profileDirPath = "/data/user/0/app/files/profiles/profile_1",
            masterDnsConfigPath = "/data/user/0/app/files/profiles/profile_1/client_config.toml",
            resolversFilePath = "/data/user/0/app/files/profiles/profile_1/resolvers.txt",
            hevConfigPath = "/data/user/0/app/files/profiles/profile_1/hev_config.yaml",
            protectSocketPath = "/data/user/0/app/files/profiles/profile_1/protect.sock"
        )
        val redacted = MasterDnsConfigGenerator.generateClientConfigToml(profile, files, redactSecret = true)
        assertFalse(redacted.contains("super-secret-psk-value-1234567890"))
        assertTrue(redacted.contains("[REDACTED:"))
        assertTrue(redacted.contains("PACKET_DUPLICATION_COUNT = 8"))
        assertTrue(redacted.contains("SETUP_PACKET_DUPLICATION_COUNT = 10"))
        assertTrue(redacted.contains("LISTEN_PORT = 18000"))
        assertTrue(redacted.contains("FD_CONTROL_UNIX_SOCKET ="))

        val resolvers = MasterDnsConfigGenerator.generateResolversFile(profile)
        assertTrue(resolvers.contains("1.1.1.1"))
        assertTrue(resolvers.contains("8.8.8.8"))
    }

    @Test
    fun `hev yaml generator configures socks5 upstream without duplication layer`() {
        val profile = DefaultProfilesFactory.createInitialProfiles()[0].copy(
            listenIp = "127.0.0.1",
            listenPort = 18000,
            ipv6Enabled = true,
            udpMode = UdpForwardingMode.UDP_OVER_TCP
        )
        val yaml = HevConfigGenerator.generateHevConfigYaml(profile)
        assertTrue(yaml.contains("address: 127.0.0.1"))
        assertTrue(yaml.contains("port: 18000"))
        assertTrue(yaml.contains("udp: 'tcp'"))
        assertTrue(yaml.contains("ipv6: 'fc00::1'"))
        assertFalse(yaml.lowercase().contains("packet_duplication_count"))
    }

    @Test
    fun `abi selector accepts armeabi v7a only`() {
        assertEquals("armeabi-v7a", AbiSelector.selectBestAbi(listOf("arm64-v8a", "armeabi-v7a")))
        assertEquals("armeabi-v7a", AbiSelector.selectBestAbi(listOf("x86", "armeabi-v7a")))
        assertNull(AbiSelector.selectBestAbi(listOf("arm64-v8a")))
        assertNull(AbiSelector.selectBestAbi(listOf("x86_64", "x86")))
    }

    @Test
    fun `secret redactor strips encryption keys, cli flags, and known secrets`() {
        val raw = "ENCRYPTION_KEY=\"mySecretKey123456\" --token abcdefghijklmnop starting"
        val out = SecretRedactor.redact(raw, knownSecrets = listOf("mySecretKey123456"))
        assertFalse(out.contains("mySecretKey123456"))
        assertFalse(out.contains("abcdefghijklmnop"))
        assertTrue(out.contains("[REDACTED]"))
    }

    @Test
    fun `single instance guard and backoff policy behave deterministically`() {
        val guard = SingleInstanceGuard()
        assertTrue(guard.tryAcquire())
        assertFalse("Second acquire must fail while active", guard.tryAcquire())
        guard.release()
        assertTrue(guard.tryAcquire())
        guard.release()

        val backoff = BackoffPolicy(baseDelayMs = 1000L, maxDelayMs = 8000L, maxAttempts = 4)
        assertEquals(1000L, backoff.delayForAttempt(1))
        assertEquals(2000L, backoff.delayForAttempt(2))
        assertEquals(4000L, backoff.delayForAttempt(3))
        assertEquals(8000L, backoff.delayForAttempt(4))
        assertEquals(8000L, backoff.delayForAttempt(9))
        assertTrue(backoff.shouldRetry(4))
        assertFalse(backoff.shouldRetry(5))
    }

    @Test
    fun `socks5 probe verifies handshake, tcp connect, and udp associate against loopback stub`() {
        ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { server ->
            val port = server.localPort
            val worker = thread(start = true) {
                // 1) Handshake probe
                server.accept().use { s ->
                    val greet = ByteArray(3)
                    s.getInputStream().read(greet)
                    s.getOutputStream().write(byteArrayOf(0x05, 0x00))
                    s.getOutputStream().flush()
                }
                // 2) UDP ASSOCIATE probe (respond unsupported 0x07)
                server.accept().use { s ->
                    val greet = ByteArray(3)
                    s.getInputStream().read(greet)
                    s.getOutputStream().write(byteArrayOf(0x05, 0x00))
                    s.getOutputStream().flush()
                    val req = ByteArray(10)
                    s.getInputStream().read(req)
                    s.getOutputStream().write(byteArrayOf(0x05, 0x07, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                    s.getOutputStream().flush()
                }
                // 3) TCP CONNECT probe (respond OK 0x00)
                server.accept().use { s ->
                    val greet = ByteArray(3)
                    s.getInputStream().read(greet)
                    s.getOutputStream().write(byteArrayOf(0x05, 0x00))
                    s.getOutputStream().flush()
                    val buf = ByteArray(32)
                    s.getInputStream().read(buf)
                    s.getOutputStream().write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                    s.getOutputStream().flush()
                }
            }

            val greetRes = Socks5Probe.probeHandshake("127.0.0.1", port, timeoutMs = 2000)
            assertTrue(greetRes is Socks5ProbeResult.Ready)

            val udpRes = Socks5Probe.probeUdpAssociate("127.0.0.1", port, timeoutMs = 2000)
            assertTrue(udpRes is UdpAssociateResult.Unsupported)

            val tcpRes = Socks5Probe.probeTcpConnect("127.0.0.1", port, "example.com", 443, timeoutMs = 2000)
            assertTrue(tcpRes is Socks5ProbeResult.Ready)

            worker.join(2000)
        }
    }
}
