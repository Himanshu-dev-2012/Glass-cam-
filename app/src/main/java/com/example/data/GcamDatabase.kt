package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [GcamConfig::class], version = 1, exportSchema = true)
abstract class GcamDatabase : RoomDatabase() {
    abstract fun gcamConfigDao(): GcamConfigDao

    companion object {
        @Volatile
        private var INSTANCE: GcamDatabase? = null

        fun getDatabase(context: Context): GcamDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    GcamDatabase::class.java,
                    "gcam_database"
                )
                // NOTE: no fallbackToDestructiveMigration() — future schema
                // bumps must ship a real Migration so user-imported configs
                // are not silently wiped. Schema v1 is exported to
                // app/schemas via room.schemaLocation in app/build.gradle.kts.
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
