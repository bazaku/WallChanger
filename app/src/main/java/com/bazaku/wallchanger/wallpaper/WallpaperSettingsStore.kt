package com.bazaku.wallchanger.wallpaper

import android.content.Context
import android.content.SharedPreferences

internal val jpegExportQualityLevels = 80..100 step 5

enum class WallpaperChangeInterval(
    val durationMs: Long,
    val label: String,
) {
    OFF(durationMs = 0L, label = "Off"),
    TEN_MINUTES(durationMs = 10 * 60_000L, label = "10 minutes"),
    FIFTEEN_MINUTES(durationMs = 15 * 60_000L, label = "15 minutes"),
    THIRTY_MINUTES(durationMs = 30 * 60_000L, label = "30 minutes"),
    ONE_HOUR(durationMs = 60 * 60_000L, label = "1 hour"),
    ;

    companion object {
        fun fromDurationMs(durationMs: Long): WallpaperChangeInterval =
            entries.firstOrNull { it.durationMs == durationMs } ?: ONE_HOUR
    }
}

class WallpaperSettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    var changeOnUnlockEnabled: Boolean
        get() = preferences.getBoolean(KEY_CHANGE_ON_UNLOCK, DEFAULT_ENABLED)
        set(enabled) {
            preferences.edit().putBoolean(KEY_CHANGE_ON_UNLOCK, enabled).apply()
        }

    var wallpaperChangeInterval: WallpaperChangeInterval
        get() {
            if (preferences.contains(KEY_CHANGE_INTERVAL)) {
                return WallpaperChangeInterval.fromDurationMs(
                    preferences.getLong(KEY_CHANGE_INTERVAL, DEFAULT_INTERVAL_MS),
                )
            }
            return if (preferences.getBoolean(KEY_HOURLY_CHANGE, DEFAULT_ENABLED)) {
                WallpaperChangeInterval.ONE_HOUR
            } else {
                WallpaperChangeInterval.OFF
            }
        }
        set(interval) {
            preferences.edit().putLong(KEY_CHANGE_INTERVAL, interval.durationMs).apply()
        }

    var wallpaperDimOpacity: Float
        get() = preferences.getFloat(KEY_WALLPAPER_DIM_OPACITY, DEFAULT_WALLPAPER_DIM_OPACITY)
            .coerceIn(0f, 1f)
        set(opacity) {
            preferences.edit()
                .putFloat(KEY_WALLPAPER_DIM_OPACITY, opacity.coerceIn(0f, 1f))
                .apply()
        }

    var dimOnlyOnLightWallpaper: Boolean
        get() = preferences.getBoolean(KEY_DIM_ONLY_ON_LIGHT_WALLPAPER, DEFAULT_DIM_ONLY_ON_LIGHT_WALLPAPER)
        set(enabled) {
            preferences.edit().putBoolean(KEY_DIM_ONLY_ON_LIGHT_WALLPAPER, enabled).apply()
        }

    var wallpaperLightDetectionArea: WallpaperLightDetectionArea
        get() = WallpaperLightDetectionArea.entries.firstOrNull {
            it.name == preferences.getString(KEY_LIGHT_DETECTION_AREA, null)
        } ?: WallpaperLightDetectionArea.ENTIRE_IMAGE
        set(area) {
            preferences.edit().putString(KEY_LIGHT_DETECTION_AREA, area.name).apply()
        }

    var jpegExportQuality: Int
        get() = preferences.getInt(KEY_JPEG_EXPORT_QUALITY, DEFAULT_JPEG_EXPORT_QUALITY)
        set(quality) {
            require(quality in jpegExportQualityLevels)
            preferences.edit().putInt(KEY_JPEG_EXPORT_QUALITY, quality).apply()
        }

    fun registerChangeListener(
        onChanged: () -> Unit,
    ): SharedPreferences.OnSharedPreferenceChangeListener {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_CHANGE_ON_UNLOCK ||
                key == KEY_CHANGE_INTERVAL ||
                key == KEY_WALLPAPER_DIM_OPACITY ||
                key == KEY_DIM_ONLY_ON_LIGHT_WALLPAPER ||
                key == KEY_LIGHT_DETECTION_AREA
            ) {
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
        const val DEFAULT_INTERVAL_MS = 60 * 60_000L
        const val KEY_CHANGE_ON_UNLOCK = "change_on_unlock"
        const val KEY_HOURLY_CHANGE = "hourly_change"
        const val KEY_CHANGE_INTERVAL = "change_interval"
        const val KEY_WALLPAPER_DIM_OPACITY = "wallpaper_dim_opacity"
        const val DEFAULT_WALLPAPER_DIM_OPACITY = 0f
        const val KEY_DIM_ONLY_ON_LIGHT_WALLPAPER = "dim_only_on_light_wallpaper"
        const val DEFAULT_DIM_ONLY_ON_LIGHT_WALLPAPER = false
        const val KEY_LIGHT_DETECTION_AREA = "light_detection_area"
        const val KEY_JPEG_EXPORT_QUALITY = "jpeg_export_quality"
        const val DEFAULT_JPEG_EXPORT_QUALITY = 85
        const val PREFERENCES_NAME = "wallpaper_settings"
    }
}
