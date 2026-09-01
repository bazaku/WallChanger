package com.example.wallchanger.wallpaper

import android.content.Context
import android.net.Uri

class LastWallpaperStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun get(): Uri? = prefs.getString(KEY_URI, null)?.let(Uri::parse)

    fun set(uri: Uri) {
        prefs.edit().putString(KEY_URI, uri.toString()).apply()
    }

    private companion object {
        const val PREFS_NAME = "last_wallpaper"
        const val KEY_URI = "uri"
    }
}
