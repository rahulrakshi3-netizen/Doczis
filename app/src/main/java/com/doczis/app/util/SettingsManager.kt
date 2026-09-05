package com.doczis.app.util

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class SettingsManager(context: Context) {

    private val prefs = context.getSharedPreferences("doczis_settings", Context.MODE_PRIVATE)

    private val securePrefs: SharedPreferences = run {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "doczis_secure_settings",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    var isNotificationsEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATIONS, true)
        set(value) = prefs.edit().putBoolean(KEY_NOTIFICATIONS, value).apply()

    var geminiApiKey: String
        get() = securePrefs.getString(KEY_GEMINI_API_KEY, "") ?: ""
        set(value) = securePrefs.edit().putString(KEY_GEMINI_API_KEY, value.trim()).apply()

    companion object {
        private const val KEY_NOTIFICATIONS = "notifications"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
    }
}
