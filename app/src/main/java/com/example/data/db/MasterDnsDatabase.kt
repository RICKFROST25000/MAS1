package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ProfileEntity::class,
        ResolverEntity::class,
        DiagnosticLogEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class MasterDnsDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun resolverDao(): ResolverDao
    abstract fun diagnosticLogDao(): DiagnosticLogDao

    companion object {
        @Volatile
        private var instance: MasterDnsDatabase? = null

        fun getInstance(context: Context): MasterDnsDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MasterDnsDatabase::class.java,
                    "masterdns_vpn.db"
                ).build().also { instance = it }
            }
        }
    }
}
