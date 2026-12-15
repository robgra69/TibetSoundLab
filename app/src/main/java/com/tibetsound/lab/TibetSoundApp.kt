package com.tibetsound.lab

import android.app.Application
import androidx.room.Room
import com.tibetsound.lab.data.local.AppDatabase

class TibetSoundApp : Application() {
    lateinit var database: AppDatabase
        private set

    override fun onCreate() {
        super.onCreate()
        database = Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java,
            "tibetsound_catalog.db"
        )
            .fallbackToDestructiveMigration()
            .build()
    }
}
