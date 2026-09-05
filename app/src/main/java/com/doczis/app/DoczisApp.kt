package com.doczis.app

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.doczis.app.data.db.AppDatabase
import com.doczis.app.data.repository.FileRepository
import com.doczis.app.util.NotificationHelper
import com.doczis.app.util.SettingsManager
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class DoczisApp : Application() {

    lateinit var settingsManager: SettingsManager
        private set

    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val fileRepository: FileRepository by lazy { FileRepository(database.fileDao()) }

    override fun onCreate() {
        super.onCreate()
        settingsManager = SettingsManager(this)
        // Doczis is a dark-only app: force dark mode before any activity is created
        // so AppCompat and Material components never resolve to a light theme.
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
        NotificationHelper.createChannel(this)
    }
}
