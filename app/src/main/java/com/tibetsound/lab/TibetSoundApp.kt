package com.tibetsound.lab

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.tibetsound.lab.data.local.AppDatabase
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TibetSoundApp : Application() {
    lateinit var database: AppDatabase
        private set

    companion object {
        const val DB_NAME = "tibetsound_catalog.db"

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

        /**
         * Tutte le migrazioni dello schema. Quando si aumenta `version` in AppDatabase NON affidarsi alla
         * distruzione dei dati: aggiungere qui una Migration(vecchia, nuova) con gli ALTER TABLE necessari
         * (gli schemi esportati da Room sono in app/schemas/ e vanno tenuti nel repository).
         */
        val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_2_3)

        /**
         * Copia di sicurezza del file del database (+ journal WAL) in files/db_backup.
         * Si conservano le ultime [keep] copie per ciascuna etichetta (es. "daily", "pre_import").
         * Best effort: non solleva mai eccezioni.
         */
        fun backupDatabaseFile(context: Context, tag: String, keep: Int = 3, oncePerDay: Boolean = false) {
            try {
                val dbFile = context.getDatabasePath(DB_NAME)
                if (!dbFile.exists() || dbFile.length() == 0L) return
                val backupDir = File(context.filesDir, "db_backup").apply { mkdirs() }
                val dayFmt = if (oncePerDay) "yyyyMMdd" else "yyyyMMdd_HHmmss"
                val stamp = SimpleDateFormat(dayFmt, Locale.US).format(Date())
                val target = File(backupDir, "$DB_NAME.$tag.$stamp.bak")
                if (oncePerDay && target.exists()) return
                dbFile.copyTo(target, overwrite = true)
                // Il journal WAL può contenere dati non ancora consolidati nel file principale.
                val wal = File(dbFile.path + "-wal")
                if (wal.exists() && wal.length() > 0L) {
                    wal.copyTo(File(target.path + "-wal"), overwrite = true)
                }
                backupDir.listFiles { f -> f.name.startsWith("$DB_NAME.$tag.") && f.name.endsWith(".bak") }
                    ?.sortedByDescending { it.name }
                    ?.drop(keep)
                    ?.forEach {
                        it.delete()
                        File(it.path + "-wal").delete()
                    }
            } catch (_: Exception) {
                // il backup è best-effort: non deve mai impedire l'avvio o l'operazione in corso
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        backupDatabaseFile(this, tag = "daily", keep = 3, oncePerDay = true)
        database = Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java,
            DB_NAME
        )
            .addMigrations(*ALL_MIGRATIONS)
            // Solo il vecchio schema v1 (pre-release) può essere ricreato da zero. Dalla v2 in poi
            // un aggiornamento dello schema senza migrazione deve fallire, NON cancellare l'archivio.
            .fallbackToDestructiveMigrationFrom(1)
            .build()
    }
}
