package com.example.wallchanger.wallpaper

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LastWallpaperStoreTest {
    @Test
    fun requestRotate_notifiesRegisteredListener() {
        val store = LastWallpaperStore(RuntimeEnvironment.getApplication())
        var notifications = 0
        val listener = store.registerRotateRequestListener { notifications++ }

        store.requestRotate()

        assertEquals(1, notifications)
        store.unregisterRotateRequestListener(listener)
    }

    @Test
    fun requestRotate_afterUnregister_doesNotNotify() {
        val store = LastWallpaperStore(RuntimeEnvironment.getApplication())
        var notifications = 0
        val listener = store.registerRotateRequestListener { notifications++ }
        store.unregisterRotateRequestListener(listener)

        store.requestRotate()

        assertEquals(0, notifications)
    }

    @Test
    fun requestWallpaperReload_notifiesRegisteredListener() {
        val store = LastWallpaperStore(RuntimeEnvironment.getApplication())
        var notifications = 0
        val listener = store.registerWallpaperReloadListener { notifications++ }

        store.requestWallpaperReload()

        assertEquals(1, notifications)
        store.unregisterWallpaperReloadListener(listener)
    }

    @Test
    fun set_storesImageAndFolderUri() {
        val store = LastWallpaperStore(RuntimeEnvironment.getApplication())
        val image = Uri.parse("content://images/photo.jpg")

        store.set(image, "content://folders/vacation")

        assertEquals(image, store.get())
        assertEquals("content://folders/vacation", store.getFolderUri())
    }

    @Test
    fun getFolderUri_isNullUntilSet() {
        val store = LastWallpaperStore(RuntimeEnvironment.getApplication())

        assertNull(store.get())
        assertNull(store.getFolderUri())
    }
}
