package com.doczis.app

import android.app.Application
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
        // SettingsManager is the single source of truth for the persisted theme.
        settingsManager.isDarkMode = settingsManager.isDarkMode
        NotificationHelper.createChannel(this)
    }
}
