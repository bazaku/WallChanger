package com.bazaku.wallchanger.wallpaper

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import java.util.UUID
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

class LastWallpaperStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun get(): Uri? = prefs.getString(KEY_URI, null)?.let(Uri::parse)

    fun getFolderUri(): String? = prefs.getString(KEY_FOLDER_URI, null)

    @Synchronized
    fun set(uri: Uri, folderUri: String) {
        val editor = prefs.edit()
            .putString(KEY_URI, uri.toString())
            .putString(KEY_FOLDER_URI, folderUri)
        if (get() != uri) {
            editor.remove(KEY_LUMINANCE_URI)
                .remove(KEY_LUMINANCE_AVERAGE_BITS)
                .remove(KEY_LUMINANCE_PIXEL_COUNT)
                .remove(KEY_LUMINANCE_WIDTH)
                .remove(KEY_LUMINANCE_HEIGHT)
                .remove(KEY_LUMINANCE_AREA)
        }
        editor.apply()
    }

    @Synchronized
    fun replaceIfCurrent(expected: Uri, replacement: Uri, folderUri: String) {
        if (get() == expected) set(replacement, folderUri)
    }

    @Synchronized
    fun clearIfCurrent(uri: Uri) {
        if (get() != uri) return
        prefs.edit()
            .remove(KEY_URI)
            .remove(KEY_FOLDER_URI)
            .remove(KEY_LUMINANCE_URI)
            .remove(KEY_LUMINANCE_AVERAGE_BITS)
            .remove(KEY_LUMINANCE_PIXEL_COUNT)
            .remove(KEY_LUMINANCE_WIDTH)
            .remove(KEY_LUMINANCE_HEIGHT)
            .remove(KEY_LUMINANCE_AREA)
            .apply()
    }

    fun getSampledLuminance(uri: Uri): WallpaperLuminanceInfo? {
        if (prefs.getString(KEY_LUMINANCE_URI, null) != uri.toString()) return null
        if (!prefs.contains(KEY_LUMINANCE_AVERAGE_BITS)) return null
        return WallpaperLuminanceInfo(
            average = Double.fromBits(prefs.getLong(KEY_LUMINANCE_AVERAGE_BITS, 0L)),
            sampledPixelCount = prefs.getInt(KEY_LUMINANCE_PIXEL_COUNT, 0),
            sampledWidth = prefs.getInt(KEY_LUMINANCE_WIDTH, 0),
            sampledHeight = prefs.getInt(KEY_LUMINANCE_HEIGHT, 0),
            area = WallpaperLightDetectionArea.entries.firstOrNull {
                it.name == prefs.getString(KEY_LUMINANCE_AREA, null)
            } ?: WallpaperLightDetectionArea.ENTIRE_IMAGE,
        )
    }

    fun setSampledLuminance(uri: Uri, luminance: WallpaperLuminanceInfo) {
        prefs.edit()
            .putString(KEY_LUMINANCE_URI, uri.toString())
            .putLong(KEY_LUMINANCE_AVERAGE_BITS, luminance.average.toBits())
            .putInt(KEY_LUMINANCE_PIXEL_COUNT, luminance.sampledPixelCount)
            .putInt(KEY_LUMINANCE_WIDTH, luminance.sampledWidth)
            .putInt(KEY_LUMINANCE_HEIGHT, luminance.sampledHeight)
            .putString(KEY_LUMINANCE_AREA, luminance.area.name)
            .apply()
    }

    fun requestRotate() = requestRotate(UUID.randomUUID().toString())

    private fun requestRotate(id: String, pick: WallpaperPick? = null) {
        prefs.edit()
            .putString(KEY_ROTATE_REQUEST, id)
            .putString(KEY_REQUEST_IMAGE, pick?.imageUri?.toString())
            .putString(KEY_REQUEST_FOLDER, pick?.folderUri)
            .apply()
    }

    fun completeRotation(id: String) {
        prefs.edit().putString(KEY_ROTATE_COMPLETE, id).apply()
    }

    fun requestWallpaperReload() {
        prefs.edit().putLong(KEY_RELOAD_REQUEST, System.currentTimeMillis()).apply()
    }

    suspend fun requestRotateAndAwaitUpdate(
        timeoutMs: Long = 3000,
        pick: WallpaperPick? = null,
    ): Boolean {
        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<Boolean> { cont ->
                val id = UUID.randomUUID().toString()
                lateinit var listener: SharedPreferences.OnSharedPreferenceChangeListener
                listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                    if (key == KEY_ROTATE_COMPLETE && prefs.getString(key, null) == id) {
                        prefs.unregisterOnSharedPreferenceChangeListener(listener)
                        cont.resume(true) {}
                    }
                }
                prefs.registerOnSharedPreferenceChangeListener(listener)
                cont.invokeOnCancellation { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
                requestRotate(id, pick)
            }
        } ?: false
    }

    fun registerRotateRequestListener(
        onRotateRequested: (String, WallpaperPick?) -> Unit,
    ): SharedPreferences.OnSharedPreferenceChangeListener {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_ROTATE_REQUEST) {
                val request = prefs.all
                val id = request[KEY_ROTATE_REQUEST] as? String
                val image = request[KEY_REQUEST_IMAGE] as? String
                val folder = request[KEY_REQUEST_FOLDER] as? String
                val pick = if (image != null && folder != null) WallpaperPick(Uri.parse(image), folder) else null
                if (id != null) onRotateRequested(id, pick)
            }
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

    fun registerSampledLuminanceChangeListener(
        onLuminanceChanged: () -> Unit,
    ): SharedPreferences.OnSharedPreferenceChangeListener {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_LUMINANCE_AVERAGE_BITS || key == KEY_LUMINANCE_AREA) onLuminanceChanged()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return listener
    }

    fun unregisterSampledLuminanceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener,
    ) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    private companion object {
        const val PREFS_NAME = "last_wallpaper"
        const val KEY_URI = "uri"
        const val KEY_FOLDER_URI = "folder_uri"
        const val KEY_LUMINANCE_URI = "luminance_uri"
        const val KEY_LUMINANCE_AVERAGE_BITS = "luminance_average_bits"
        const val KEY_LUMINANCE_PIXEL_COUNT = "luminance_pixel_count"
        const val KEY_LUMINANCE_WIDTH = "luminance_width"
        const val KEY_LUMINANCE_AREA = "luminance_area"
        const val KEY_LUMINANCE_HEIGHT = "luminance_height"
        const val KEY_ROTATE_REQUEST = "rotate_request"
        const val KEY_REQUEST_IMAGE = "rotate_request_image"
        const val KEY_REQUEST_FOLDER = "rotate_request_folder"
        const val KEY_ROTATE_COMPLETE = "rotate_complete"
        const val KEY_RELOAD_REQUEST = "reload_request"
    }
}
