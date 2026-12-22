package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.LogSeverity
import com.example.data.VpnRepository
import com.example.data.db.MasterDnsDatabase
import com.example.vpn.EngineAssetInspector
import com.example.vpn.ProfileFileStore
import com.example.vpn.TunnelStateHolder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MasterDnsPersistenceRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: MasterDnsDatabase
    private lateinit var fileStore: ProfileFileStore
    private lateinit var repository: VpnRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, MasterDnsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        fileStore = ProfileFileStore(context)
        repository = VpnRepository(db, fileStore)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `three profiles persist independently without overwriting each other`() = runTest {
        repository.ensureSeeded()
        val all = repository.getAllProfiles()
        assertEquals(3, all.size)

        val p1 = repository.getProfile(1)!!
        val p2Before = repository.getProfile(2)!!
        val p3Before = repository.getProfile(3)!!

        // Modify profile 1 only
        val updatedP1 = p1.copy(
            name = "Custom P1",
            packetDuplicationCount = 12,
            setupPacketDuplicationCount = 12,
            encryptionKey = "secret-only-p1"
        )
        repository.saveProfile(updatedP1)
        repository.addResolver(1, "77.88.8.8", 53, "Yandex DNS")

        val p1After = repository.getProfile(1)!!
        val p2After = repository.getProfile(2)!!
        val p3After = repository.getProfile(3)!!

        assertEquals("Custom P1", p1After.name)
        assertEquals(12, p1After.packetDuplicationCount)
        assertTrue(p1After.resolvers.any { it.address == "77.88.8.8" })

        // Verify profiles 2 and 3 untouched
        assertEquals(p2Before.name, p2After.name)
        assertEquals(p2Before.packetDuplicationCount, p2After.packetDuplicationCount)
        assertEquals(p2Before.resolvers.size, p2After.resolvers.size)
        assertEquals(p3Before.name, p3After.name)
        assertEquals(p3Before.resolvers.size, p3After.resolvers.size)

        // Verify strictly isolated files on disk
        val f1 = fileStore.filesForProfile(1)
        val f2 = fileStore.filesForProfile(2)
        assertNotEquals(f1.masterDnsConfigPath, f2.masterDnsConfigPath)
        assertNotEquals(f1.protectSocketPath, f2.protectSocketPath)
        assertTrue(File(f1.masterDnsConfigPath).exists())
        assertTrue(File(f1.hevConfigPath).exists())
        assertTrue(File(f1.resolversFilePath).readText().contains("77.88.8.8"))
        assertFalse(File(f2.resolversFilePath).readText().contains("77.88.8.8"))
    }

    @Test
    fun `diagnostic logs automatically redact stored profile encryption keys`() = runTest {
        repository.ensureSeeded()
        val p1 = repository.getProfile(1)!!
        repository.saveProfile(p1.copy(encryptionKey = "ultra-private-token-9876"))
        repository.appendLog(
            severity = LogSeverity.ERROR,
            tag = "TEST",
            message = "Failed handshake with key ultra-private-token-9876",
            profileId = 1
        )
        val logs = db.diagnosticLogDao().observeRecent().first().map { it.message }
        assertTrue(logs.isNotEmpty())
        assertTrue(logs.none { it.contains("ultra-private-token-9876") })
    }

    @Test
    fun `engine inspector reports honest unavailable state when native binaries absent`() {
        val availability = EngineAssetInspector(context).inspect()
        assertFalse("Must not pretend MasterDnsVPN is bundled in unit test env", availability.masterDnsAvailable)
        assertFalse("Must not pretend HEV is bundled in unit test env", availability.hevAvailable)
        assertFalse(availability.allEnginesReady)
        assertEquals(10, TunnelStateHolder.stages.value.size)
    }
}
