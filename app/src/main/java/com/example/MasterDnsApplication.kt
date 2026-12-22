package com.example

import android.app.Application
import com.example.data.PrefsStore
import com.example.data.VpnRepository
import com.example.data.db.MasterDnsDatabase
import com.example.vpn.ProfileFileStore

class MasterDnsApplication : Application() {
    lateinit var database: MasterDnsDatabase
        private set
    lateinit var fileStore: ProfileFileStore
        private set
    lateinit var prefsStore: PrefsStore
        private set
    lateinit var repository: VpnRepository
        private set

    override fun onCreate() {
        super.onCreate()
        database = MasterDnsDatabase.getInstance(this)
        fileStore = ProfileFileStore(this)
        prefsStore = PrefsStore(this)
        repository = VpnRepository(database, fileStore)
    }
}
