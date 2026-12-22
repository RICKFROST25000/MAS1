package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profiles ORDER BY id ASC")
    fun observeAll(): Flow<List<ProfileEntity>>

    @Query("SELECT * FROM profiles ORDER BY id ASC")
    suspend fun getAll(): List<ProfileEntity>

    @Query("SELECT * FROM profiles WHERE id = :id LIMIT 1")
    suspend fun getById(id: Int): ProfileEntity?

    @Query("SELECT COUNT(*) FROM profiles")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: ProfileEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(profiles: List<ProfileEntity>)

    @Update
    suspend fun update(profile: ProfileEntity)

    @Query(
        """
        UPDATE profiles
        SET totalBytesUp = totalBytesUp + :addedUp,
            totalBytesDown = totalBytesDown + :addedDown,
            totalSessions = totalSessions + 1,
            lastSessionDurationSec = :durationSec,
            lastConnectedEpochMs = :connectedEpochMs
        WHERE id = :profileId
        """
    )
    suspend fun recordSessionStats(
        profileId: Int,
        addedUp: Long,
        addedDown: Long,
        durationSec: Long,
        connectedEpochMs: Long
    )
}

@Dao
interface ResolverDao {
    @Query("SELECT * FROM resolvers ORDER BY profileId ASC, id ASC")
    fun observeAll(): Flow<List<ResolverEntity>>

    @Query("SELECT * FROM resolvers WHERE profileId = :profileId ORDER BY id ASC")
    suspend fun getForProfile(profileId: Int): List<ResolverEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(resolver: ResolverEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(resolvers: List<ResolverEntity>)

    @Update
    suspend fun update(resolver: ResolverEntity)

    @Query("DELETE FROM resolvers WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM resolvers WHERE profileId = :profileId")
    suspend fun deleteAllForProfile(profileId: Int)
}

@Dao
interface DiagnosticLogDao {
    @Query("SELECT * FROM diagnostic_logs ORDER BY id DESC LIMIT 400")
    fun observeRecent(): Flow<List<DiagnosticLogEntity>>

    @Insert
    suspend fun insert(log: DiagnosticLogEntity)

    @Query("DELETE FROM diagnostic_logs")
    suspend fun clearAll()

    @Query(
        """
        DELETE FROM diagnostic_logs
        WHERE id NOT IN (SELECT id FROM diagnostic_logs ORDER BY id DESC LIMIT :keepCount)
        """
    )
    suspend fun trimOld(keepCount: Int = 500)
}
