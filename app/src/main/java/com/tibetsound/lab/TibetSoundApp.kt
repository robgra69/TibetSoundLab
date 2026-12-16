package com.tibetsound.lab

import android.app.Application
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.tibetsound.lab.data.local.AppDatabase

class TibetSoundApp : Application() {
    lateinit var database: AppDatabase
        private set

    companion object {
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_harmonic_sets` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `setCode` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `createdAtTimestamp` INTEGER NOT NULL,
                        `archetypeLabel` TEXT NOT NULL,
                        `setCharacterName` TEXT NOT NULL,
                        `compatibilityVerdictLabel` TEXT NOT NULL,
                        `overallSetHarmonyScore` INTEGER NOT NULL,
                        `averagePairConsonance` REAL NOT NULL,
                        `tuningPreference` TEXT NOT NULL,
                        `bowlIds` TEXT NOT NULL,
                        `bowlCodes` TEXT NOT NULL,
                        `designResult` TEXT NOT NULL,
                        `customFunctionNotes` TEXT NOT NULL,
                        `sessionDurationMinutes` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        database = Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java,
            "tibetsound_catalog.db"
        )
            .addMigrations(MIGRATION_2_3)
            .fallbackToDestructiveMigration()
            .build()
    }
}
