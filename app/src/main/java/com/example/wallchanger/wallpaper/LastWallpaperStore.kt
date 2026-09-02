package com.example.wallchanger.wallpaper

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri

class LastWallpaperStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun get(): Uri? = prefs.getString(KEY_URI, null)?.let(Uri::parse)

    fun set(uri: Uri) {
        prefs.edit().putString(KEY_URI, uri.toString()).apply()
    }

    fun requestRotate() {
        prefs.edit().putLong(KEY_ROTATE_REQUEST, System.currentTimeMillis()).apply()
    }

    fun registerRotateRequestListener(
        onRotateRequested: () -> Unit,
    ): SharedPreferences.OnSharedPreferenceChangeListener {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_ROTATE_REQUEST) onRotateRequested()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return listener
    }

    fun unregisterRotateRequestListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    private companion object {
        const val PREFS_NAME = "last_wallpaper"
        const val KEY_URI = "uri"
        const val KEY_ROTATE_REQUEST = "rotate_request"
    }
}
