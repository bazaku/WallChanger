package com.example.wallchanger.wallpaper

import org.junit.Assert.assertEquals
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
}
