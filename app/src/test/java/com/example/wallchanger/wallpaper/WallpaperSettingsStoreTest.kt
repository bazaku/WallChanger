package com.example.wallchanger.wallpaper

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun newStore_defaultsBothSettingsToEnabled() {
        val store = WallpaperSettingsStore(context)

        assertTrue(store.changeOnUnlockEnabled)
        assertTrue(store.hourlyChangeEnabled)
    }

    @Test
    fun settingsPersistAcrossStoreInstances() {
        WallpaperSettingsStore(context).apply {
            changeOnUnlockEnabled = false
            hourlyChangeEnabled = false
        }

        val reloaded = WallpaperSettingsStore(context)

        assertFalse(reloaded.changeOnUnlockEnabled)
        assertFalse(reloaded.hourlyChangeEnabled)
    }

    @Test
    fun settingChangesNotifyRegisteredListener() {
        val store = WallpaperSettingsStore(context)
        var changes = 0
        val listener = store.registerChangeListener { changes++ }

        store.hourlyChangeEnabled = false

        assertEquals(1, changes)
        store.unregisterChangeListener(listener)
    }
}
