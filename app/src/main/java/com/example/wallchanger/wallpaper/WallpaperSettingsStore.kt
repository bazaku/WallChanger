package com.example.wallchanger.wallpaper

import android.content.Context
import android.content.SharedPreferences

class WallpaperSettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    var changeOnUnlockEnabled: Boolean
        get() = preferences.getBoolean(KEY_CHANGE_ON_UNLOCK, DEFAULT_ENABLED)
        set(enabled) {
            preferences.edit().putBoolean(KEY_CHANGE_ON_UNLOCK, enabled).apply()
        }

    var hourlyChangeEnabled: Boolean
        get() = preferences.getBoolean(KEY_HOURLY_CHANGE, DEFAULT_ENABLED)
        set(enabled) {
            preferences.edit().putBoolean(KEY_HOURLY_CHANGE, enabled).apply()
        }

    fun registerChangeListener(
        onChanged: () -> Unit,
    ): SharedPreferences.OnSharedPreferenceChangeListener {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_CHANGE_ON_UNLOCK || key == KEY_HOURLY_CHANGE) {
                onChanged()
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        return listener
    }

    fun unregisterChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        preferences.unregisterOnSharedPreferenceChangeListener(listener)
    }

    private companion object {
        const val DEFAULT_ENABLED = true
        const val KEY_CHANGE_ON_UNLOCK = "change_on_unlock"
        const val KEY_HOURLY_CHANGE = "hourly_change"
        const val PREFERENCES_NAME = "wallpaper_settings"
    }
}
