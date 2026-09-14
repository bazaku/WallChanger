package com.example.wallchanger.wallpaper

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

class LastWallpaperStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun get(): Uri? = prefs.getString(KEY_URI, null)?.let(Uri::parse)

    fun getFolderUri(): String? = prefs.getString(KEY_FOLDER_URI, null)

    fun set(uri: Uri, folderUri: String) {
        prefs.edit()
            .putString(KEY_URI, uri.toString())
            .putString(KEY_FOLDER_URI, folderUri)
            .apply()
    }

    fun requestRotate() {
        prefs.edit().putLong(KEY_ROTATE_REQUEST, System.currentTimeMillis()).apply()
    }

    fun requestWallpaperReload() {
        prefs.edit().putLong(KEY_RELOAD_REQUEST, System.currentTimeMillis()).apply()
    }

    suspend fun requestRotateAndAwaitUpdate(timeoutMs: Long = 3000): Boolean {
        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<Boolean> { cont ->
                lateinit var listener: SharedPreferences.OnSharedPreferenceChangeListener
                listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                    if (key == KEY_URI) {
                        prefs.unregisterOnSharedPreferenceChangeListener(listener)
                        cont.resume(true) {}
                    }
                }
                prefs.registerOnSharedPreferenceChangeListener(listener)
                cont.invokeOnCancellation { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
                requestRotate()
            }
        } ?: false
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

    fun registerWallpaperReloadListener(
        onReloadRequested: () -> Unit,
    ): SharedPreferences.OnSharedPreferenceChangeListener {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_RELOAD_REQUEST) onReloadRequested()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return listener
    }

    fun unregisterWallpaperReloadListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    fun registerUriChangeListener(
        onUriChanged: () -> Unit,
    ): SharedPreferences.OnSharedPreferenceChangeListener {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_URI) onUriChanged()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return listener
    }

    fun unregisterUriChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    private companion object {
        const val PREFS_NAME = "last_wallpaper"
        const val KEY_URI = "uri"
        const val KEY_FOLDER_URI = "folder_uri"
        const val KEY_ROTATE_REQUEST = "rotate_request"
        const val KEY_RELOAD_REQUEST = "reload_request"
    }
}
