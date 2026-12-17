package com.bazaku.wallchanger.wallpaper

import android.net.Uri
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LastWallpaperStoreTest {
    @Test
    fun clearIfCurrent_onlyClearsTheMatchingImageAndFolder() {
        val store = LastWallpaperStore(RuntimeEnvironment.getApplication())
        val image = Uri.parse("content://photos/current")
        store.set(image, "folder")

        store.clearIfCurrent(Uri.parse("content://photos/other"))
        assertEquals(image, store.get())

        store.clearIfCurrent(image)
        assertNull(store.get())
        assertNull(store.getFolderUri())
    }

    @Test
    fun rotationAcknowledgesTheSameImage() = runBlocking {
        val store = LastWallpaperStore(RuntimeEnvironment.getApplication())
        val image = Uri.parse("content://photos/one")
        store.set(image, "folder")
        val listener = store.registerRotateRequestListener { id, _ -> store.completeRotation(id) }

        assertTrue(store.requestRotateAndAwaitUpdate())
        assertEquals(image, store.get())
        store.unregisterRotateRequestListener(listener)
    }

    @Test
    fun selectedImageRequestCarriesTheImageAndFolderWithoutChangingCurrentWallpaper() = runBlocking {
        val store = LastWallpaperStore(RuntimeEnvironment.getApplication())
        val current = Uri.parse("content://photos/current")
        val selected = WallpaperPick(Uri.parse("content://photos/selected"), "selected-folder")
        store.set(current, "current-folder")
        val requests = mutableListOf<WallpaperPick?>()
        val listener = store.registerRotateRequestListener { id, pick ->
            requests.add(pick)
            store.completeRotation(id)
        }

        assertTrue(store.requestRotateAndAwaitUpdate(pick = selected))
        assertTrue(store.requestRotateAndAwaitUpdate())
        assertEquals(listOf(selected, null), requests)
        assertEquals(current, store.get())
        store.unregisterRotateRequestListener(listener)
    }

    @Test
    fun uriChangesDoNotAcknowledgeAnUnrenderedRotation() = runBlocking {
        val store = LastWallpaperStore(RuntimeEnvironment.getApplication())
        val listener = store.registerRotateRequestListener { _, _ ->
            store.set(Uri.parse("content://photos/unreadable"), "folder")
        }

        assertFalse(store.requestRotateAndAwaitUpdate(timeoutMs = 100))
        store.unregisterRotateRequestListener(listener)
    }

    @Test
    fun requestRotate_notifiesRegisteredListener() {
        val store = LastWallpaperStore(RuntimeEnvironment.getApplication())
        var notifications = 0
        val listener = store.registerRotateRequestListener { _, _ -> notifications++ }

        store.requestRotate()

        assertEquals(1, notifications)
        store.unregisterRotateRequestListener(listener)
    }

    @Test
    fun requestRotate_afterUnregister_doesNotNotify() {
        val store = LastWallpaperStore(RuntimeEnvironment.getApplication())
        var notifications = 0
        val listener = store.registerRotateRequestListener { _, _ -> notifications++ }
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

    @Test
    fun sampledLuminance_isStoredForMatchingImage() {
        val store = LastWallpaperStore(RuntimeEnvironment.getApplication())
        val image = Uri.parse("content://images/luminance.jpg")
        val luminance = WallpaperLuminanceInfo(0.42, 100, 10, 10, WallpaperLightDetectionArea.TOP_QUARTER)

        store.set(image, "content://folders/vacation")
        store.setSampledLuminance(image, luminance)

        assertEquals(luminance, store.getSampledLuminance(image))
    }

    @Test
    fun set_newImage_clearsPreviousSampledLuminance() {
        val store = LastWallpaperStore(RuntimeEnvironment.getApplication())
        val firstImage = Uri.parse("content://images/first.jpg")
        val secondImage = Uri.parse("content://images/second.jpg")

        store.set(firstImage, "content://folders/vacation")
        store.setSampledLuminance(firstImage, WallpaperLuminanceInfo(0.42, 100, 10, 10))
        store.set(secondImage, "content://folders/vacation")

        assertNull(store.getSampledLuminance(firstImage))
    }
}
