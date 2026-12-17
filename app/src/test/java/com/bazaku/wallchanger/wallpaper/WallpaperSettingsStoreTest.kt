package com.bazaku.wallchanger.wallpaper

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class WallpaperSettingsStoreTest {
    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    @Before
    fun clearSettings() {
        context.getSharedPreferences("wallpaper_settings", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun newStore_defaultsToOneHourRotation() {
        val store = WallpaperSettingsStore(context)

        assertSame(WallpaperChangeInterval.ONE_HOUR, store.wallpaperChangeInterval)
        assertEquals(0f, store.wallpaperDimOpacity, 0f)
        assertFalse(store.dimOnlyOnLightWallpaper)
        assertSame(WallpaperLightDetectionArea.ENTIRE_IMAGE, store.wallpaperLightDetectionArea)
    }

    @Test
    fun settingsPersistAcrossStoreInstances() {
        WallpaperSettingsStore(context).apply {
            changeOnUnlockEnabled = false
            wallpaperChangeInterval = WallpaperChangeInterval.FIFTEEN_MINUTES
            wallpaperDimOpacity = 0.35f
            dimOnlyOnLightWallpaper = true
            wallpaperLightDetectionArea = WallpaperLightDetectionArea.TOP_QUARTER
        }

        val reloaded = WallpaperSettingsStore(context)

        assertFalse(reloaded.changeOnUnlockEnabled)
        assertSame(WallpaperChangeInterval.FIFTEEN_MINUTES, reloaded.wallpaperChangeInterval)
        assertEquals(0.35f, reloaded.wallpaperDimOpacity, 0f)
        assertTrue(reloaded.dimOnlyOnLightWallpaper)
        assertSame(WallpaperLightDetectionArea.TOP_QUARTER, reloaded.wallpaperLightDetectionArea)
    }

    @Test
    fun jpegExportQualityDefaultsTo85AndPersistsEachSliderValue() {
        val store = WallpaperSettingsStore(context)
        assertEquals(85, store.jpegExportQuality)

        for (quality in listOf(80, 85, 90, 95, 100)) {
            store.jpegExportQuality = quality
            assertEquals(quality, WallpaperSettingsStore(context).jpegExportQuality)
        }
    }

    @Test
    fun settingChangesNotifyRegisteredListener() {
        val store = WallpaperSettingsStore(context)
        var changes = 0
        val listener = store.registerChangeListener { changes++ }

        store.wallpaperChangeInterval = WallpaperChangeInterval.OFF

        assertEquals(1, changes)
        store.wallpaperDimOpacity = 0.25f

        assertEquals(2, changes)
        store.dimOnlyOnLightWallpaper = true

        assertEquals(3, changes)
        store.wallpaperLightDetectionArea = WallpaperLightDetectionArea.TOP_QUARTER

        assertEquals(4, changes)
        store.unregisterChangeListener(listener)
    }

    @Test
    fun dimOpacity_isClampedToValidRange() {
        val store = WallpaperSettingsStore(context)

        store.wallpaperDimOpacity = 2f
        assertEquals(1f, store.wallpaperDimOpacity, 0f)

        store.wallpaperDimOpacity = -1f
        assertEquals(0f, store.wallpaperDimOpacity, 0f)
    }

    @Test
    fun legacyHourlySettingMigratesToEquivalentInterval() {
        context.getSharedPreferences("wallpaper_settings", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("hourly_change", false)
            .commit()

        assertSame(
            WallpaperChangeInterval.OFF,
            WallpaperSettingsStore(context).wallpaperChangeInterval,
        )

        context.getSharedPreferences("wallpaper_settings", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .putBoolean("hourly_change", true)
            .commit()

        assertSame(
            WallpaperChangeInterval.ONE_HOUR,
            WallpaperSettingsStore(context).wallpaperChangeInterval,
        )
    }
}
