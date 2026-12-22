package com.example.data

import com.example.core.model.DefaultProfilesFactory
import com.example.core.model.DiagnosticLogEntry
import com.example.core.model.EncryptionMethod
import com.example.core.model.LogSeverity
import com.example.core.model.ProfileStats
import com.example.core.model.ResolverBalancingStrategy
import com.example.core.model.ResolverEntry
import com.example.core.model.UdpForwardingMode
import com.example.core.model.VpnProfile
import com.example.core.security.SecretRedactor
import com.example.data.db.DiagnosticLogEntity
import com.example.data.db.MasterDnsDatabase
import com.example.data.db.ProfileEntity
import com.example.data.db.ResolverEntity
import com.example.vpn.ProfileFileStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class VpnRepository(
    private val db: MasterDnsDatabase,
    private val fileStore: ProfileFileStore? = null
) {
    private val profileDao = db.profileDao()
    private val resolverDao = db.resolverDao()
    private val logDao = db.diagnosticLogDao()

    val profilesFlow: Flow<List<VpnProfile>> = combine(
        profileDao.observeAll(),
        resolverDao.observeAll()
    ) { profileEntities, resolverEntities ->
        val byProfile = resolverEntities.groupBy { it.profileId }
        profileEntities.map { pe ->
            pe.toDomain(byProfile[pe.id].orEmpty().map { it.toDomain() })
        }
    }

    val logsFlow: Flow<List<DiagnosticLogEntry>> = logDao.observeRecent().map { entities ->
        entities.map {
            DiagnosticLogEntry(
                id = it.id,
                timestampMs = it.timestampMs,
                severity = runCatching { LogSeverity.valueOf(it.severity) }.getOrDefault(LogSeverity.INFO),
                tag = it.tag,
                message = it.message,
                profileId = it.profileId
            )
        }
    }

    suspend fun ensureSeeded() = withContext(Dispatchers.IO) {
        if (profileDao.count() < 3) {
            val defaults = DefaultProfilesFactory.createInitialProfiles()
            for (profile in defaults) {
                if (profileDao.getById(profile.id) == null) {
                    profileDao.upsert(profile.toEntity())
                    if (resolverDao.getForProfile(profile.id).isEmpty()) {
                        resolverDao.insertAll(profile.resolvers.map { it.toEntity() })
                    }
                    fileStore?.writeProfileConfigs(profile)
                }
            }
        }
    }

    suspend fun getProfile(id: Int): VpnProfile? = withContext(Dispatchers.IO) {
        val pe = profileDao.getById(id) ?: return@withContext null
        val resolvers = resolverDao.getForProfile(id).map { it.toDomain() }
        pe.toDomain(resolvers)
    }

    suspend fun getAllProfiles(): List<VpnProfile> = withContext(Dispatchers.IO) {
        profileDao.getAll().map { pe ->
            val resolvers = resolverDao.getForProfile(pe.id).map { it.toDomain() }
            pe.toDomain(resolvers)
        }
    }

    suspend fun saveProfile(profile: VpnProfile) = withContext(Dispatchers.IO) {
        require(profile.id in 1..3) { "Profile ID must be 1, 2, or 3" }
        profileDao.upsert(profile.toEntity())
        // Re-read resolvers to write strictly isolated files for this profile only
        val resolvers = resolverDao.getForProfile(profile.id).map { it.toDomain() }
        val updated = profile.copy(resolvers = resolvers)
        fileStore?.writeProfileConfigs(updated)
    }

    suspend fun addResolver(profileId: Int, address: String, port: Int, label: String): Long =
        withContext(Dispatchers.IO) {
            val id = resolverDao.insert(
                ResolverEntity(
                    profileId = profileId,
                    address = address.trim(),
                    port = port.coerceIn(1, 65535),
                    label = label.trim().ifEmpty { address.trim() },
                    enabled = true,
                    lastLatencyMs = null
                )
            )
            syncFilesForProfile(profileId)
            id
        }

    suspend fun updateResolver(resolver: ResolverEntry) = withContext(Dispatchers.IO) {
        resolverDao.update(resolver.toEntity())
        syncFilesForProfile(resolver.profileId)
    }

    suspend fun deleteResolver(resolver: ResolverEntry) = withContext(Dispatchers.IO) {
        resolverDao.deleteById(resolver.id)
        syncFilesForProfile(resolver.profileId)
    }

    suspend fun resetProfileToDefault(profileId: Int) = withContext(Dispatchers.IO) {
        val defaultProfile = DefaultProfilesFactory.createInitialProfiles()
            .firstOrNull { it.id == profileId } ?: return@withContext
        profileDao.upsert(defaultProfile.toEntity())
        resolverDao.deleteAllForProfile(profileId)
        resolverDao.insertAll(defaultProfile.resolvers.map { it.toEntity() })
        fileStore?.writeProfileConfigs(defaultProfile)
        appendLog(LogSeverity.INFO, "PROFILE", "Reset Profile $profileId (${defaultProfile.name}) to defaults.", profileId)
    }

    suspend fun recordSessionStats(
        profileId: Int,
        bytesUp: Long,
        bytesDown: Long,
        durationSec: Long
    ) = withContext(Dispatchers.IO) {
        profileDao.recordSessionStats(
            profileId = profileId,
            addedUp = bytesUp.coerceAtLeast(0L),
            addedDown = bytesDown.coerceAtLeast(0L),
            durationSec = durationSec.coerceAtLeast(0L),
            connectedEpochMs = System.currentTimeMillis()
        )
    }

    suspend fun appendLog(
        severity: LogSeverity,
        tag: String,
        message: String,
        profileId: Int? = null,
        knownSecrets: Collection<String> = emptyList()
    ) = withContext(Dispatchers.IO) {
        val allSecrets = if (knownSecrets.isEmpty() && profileId != null) {
            listOfNotNull(profileDao.getById(profileId)?.encryptionKey?.takeIf { it.isNotBlank() })
        } else {
            knownSecrets
        }
        val redacted = SecretRedactor.redact(message, allSecrets)
        logDao.insert(
            DiagnosticLogEntity(
                timestampMs = System.currentTimeMillis(),
                severity = severity.name,
                tag = tag,
                message = redacted,
                profileId = profileId
            )
        )
        logDao.trimOld(500)
    }

    suspend fun clearLogs() = withContext(Dispatchers.IO) {
        logDao.clearAll()
    }

    private suspend fun syncFilesForProfile(profileId: Int) {
        val p = getProfile(profileId) ?: return
        fileStore?.writeProfileConfigs(p)
    }

    private fun ProfileEntity.toDomain(resolvers: List<ResolverEntry>): VpnProfile = VpnProfile(
        id = id,
        name = name,
        subtitle = subtitle,
        domains = domainsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
        listenIp = listenIp,
        listenPort = listenPort,
        encryptionMethod = EncryptionMethod.fromCode(encryptionMethodCode),
        encryptionKey = encryptionKey,
        packetDuplicationCount = packetDuplicationCount,
        setupPacketDuplicationCount = setupPacketDuplicationCount,
        serverMaxDuplicationLimit = serverMaxDuplicationLimit,
        resolverBalancing = ResolverBalancingStrategy.fromValue(resolverBalancing),
        fastStartEnabled = fastStartEnabled,
        ipv6Enabled = ipv6Enabled,
        udpMode = UdpForwardingMode.fromValue(udpMode),
        tunIpv4 = tunIpv4,
        tunIpv6 = tunIpv6,
        tunMtu = tunMtu,
        connectTimeoutSec = connectTimeoutSec,
        maxRetries = maxRetries,
        hevLogLevel = hevLogLevel,
        resolvers = resolvers,
        stats = ProfileStats(
            profileId = id,
            totalBytesUp = totalBytesUp,
            totalBytesDown = totalBytesDown,
            totalSessions = totalSessions,
            lastSessionDurationSec = lastSessionDurationSec,
            lastConnectedEpochMs = lastConnectedEpochMs
        )
    )

    private fun VpnProfile.toEntity(): ProfileEntity = ProfileEntity(
        id = id,
        name = name,
        subtitle = subtitle,
        domainsCsv = domains.joinToString(",") { it.trim() },
        listenIp = listenIp.trim(),
        listenPort = listenPort,
        encryptionMethodCode = encryptionMethod.code,
        encryptionKey = encryptionKey,
        packetDuplicationCount = packetDuplicationCount,
        setupPacketDuplicationCount = setupPacketDuplicationCount,
        serverMaxDuplicationLimit = serverMaxDuplicationLimit,
        resolverBalancing = resolverBalancing.configValue,
        fastStartEnabled = fastStartEnabled,
        ipv6Enabled = ipv6Enabled,
        udpMode = udpMode.name,
        tunIpv4 = tunIpv4,
        tunIpv6 = tunIpv6,
        tunMtu = tunMtu,
        connectTimeoutSec = connectTimeoutSec,
        maxRetries = maxRetries,
        hevLogLevel = hevLogLevel,
        totalBytesUp = stats.totalBytesUp,
        totalBytesDown = stats.totalBytesDown,
        totalSessions = stats.totalSessions,
        lastSessionDurationSec = stats.lastSessionDurationSec,
        lastConnectedEpochMs = stats.lastConnectedEpochMs
    )

    private fun ResolverEntity.toDomain(): ResolverEntry = ResolverEntry(
        id = id,
        profileId = profileId,
        address = address,
        port = port,
        label = label,
        enabled = enabled,
        lastLatencyMs = lastLatencyMs
    )

    private fun ResolverEntry.toEntity(): ResolverEntity = ResolverEntity(
        id = id,
        profileId = profileId,
        address = address,
        port = port,
        label = label,
        enabled = enabled,
        lastLatencyMs = lastLatencyMs
    )
}
