package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey val id: Int,
    val name: String,
    val subtitle: String,
    val domainsCsv: String,
    val listenIp: String,
    val listenPort: Int,
    val encryptionMethodCode: Int,
    val encryptionKey: String,
    val packetDuplicationCount: Int,
    val setupPacketDuplicationCount: Int,
    val serverMaxDuplicationLimit: Int,
    val resolverBalancing: String,
    val fastStartEnabled: Boolean,
    val ipv6Enabled: Boolean,
    val udpMode: String,
    val tunIpv4: String,
    val tunIpv6: String,
    val tunMtu: Int,
    val connectTimeoutSec: Int,
    val maxRetries: Int,
    val hevLogLevel: String,
    val totalBytesUp: Long,
    val totalBytesDown: Long,
    val totalSessions: Int,
    val lastSessionDurationSec: Long,
    val lastConnectedEpochMs: Long?
)

@Entity(
    tableName = "resolvers",
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("profileId")]
)
data class ResolverEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val profileId: Int,
    val address: String,
    val port: Int,
    val label: String,
    val enabled: Boolean,
    val lastLatencyMs: Int?
)

@Entity(
    tableName = "diagnostic_logs",
    indices = [Index("timestampMs"), Index("profileId")]
)
data class DiagnosticLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestampMs: Long,
    val severity: String,
    val tag: String,
    val message: String,
    val profileId: Int?
)
