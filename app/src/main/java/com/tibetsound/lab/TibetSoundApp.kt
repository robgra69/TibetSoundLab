package com.tibetsound.lab

import android.app.Application
import androidx.room.Room
import com.tibetsound.lab.data.local.AppDatabase
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TibetSoundApp : Application() {
    lateinit var database: AppDatabase
        private set

    override fun onCreate() {
        super.onCreate()
        backupDatabaseFileOncePerDay()
        database = Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java,
            DB_NAME
        )
            .addMigrations(*AppDatabase.MIGRATIONS)
            // Solo il vecchio schema v1 (pre-release) può essere ricreato: dalla v2 in poi servono migrazioni vere.
            .fallbackToDestructiveMigrationFrom(1)
            .build()
    }

    /**
     * Copia di sicurezza del file del database (una al giorno, ultime 3 copie) prima di aprirlo:
     * protegge l'archivio da errori di migrazione dopo un aggiornamento dell'app.
     */
    private fun backupDatabaseFileOncePerDay() {
        try {
            val dbFile = getDatabasePath(DB_NAME)
            if (!dbFile.exists() || dbFile.length() == 0L) return
            val backupDir = File(filesDir, "db_backup").apply { mkdirs() }
            val day = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
            val target = File(backupDir, "$DB_NAME.$day.bak")
            if (!target.exists()) {
                dbFile.copyTo(target, overwrite = true)
                // Il journal WAL può contenere dati non ancora consolidati nel file principale.
                val wal = File(dbFile.path + "-wal")
                if (wal.exists() && wal.length() > 0L) {
                    wal.copyTo(File(backupDir, "$DB_NAME.$day.bak-wal"), overwrite = true)
                }
            }
            backupDir.listFiles { f -> f.name.endsWith(".bak") }
                ?.sortedByDescending { it.name }
                ?.drop(3)
                ?.forEach {
                    it.delete()
                    File(it.path + "-wal").delete()
                }
        } catch (_: Exception) {
            // il backup è best-effort: non deve mai impedire l'avvio
        }
    }

    private companion object {
        const val DB_NAME = "tibetsound_catalog.db"
    }
}
