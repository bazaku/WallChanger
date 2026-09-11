package com.example.wallchanger.wallpaper

import android.net.Uri
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`

class WallpaperChangeActionTest {
    @Test
    fun change_whenLiveWallpaperIsActive_requestsRotation() = runTest {
        val updater = mock(WallpaperUpdater::class.java)
        val store = mock(LastWallpaperStore::class.java)
        `when`(store.requestRotateAndAwaitUpdate()).thenReturn(true)

        val result = WallpaperChangeAction(updater, store) { true }.change()

        assertTrue(result)
        verify(store).requestRotateAndAwaitUpdate()
        verifyNoInteractions(updater)
    }

    @Test
    fun change_whenStaticWallpaperHasAnImage_storesThePick() = runTest {
        val updater = mock(WallpaperUpdater::class.java)
        val store = mock(LastWallpaperStore::class.java)
        val imageUri = mock(Uri::class.java)
        val pick = WallpaperPick(imageUri, "content://folder")
        `when`(updater.pickNext()).thenReturn(pick)

        val result = WallpaperChangeAction(updater, store) { false }.change()

        assertTrue(result)
        verify(store).set(imageUri, "content://folder")
    }

    @Test
    fun change_whenStaticWallpaperHasNoImage_returnsFalse() = runTest {
        val updater = mock(WallpaperUpdater::class.java)
        val store = mock(LastWallpaperStore::class.java)
        `when`(updater.pickNext()).thenReturn(null)

        val result = WallpaperChangeAction(updater, store) { false }.change()

        assertFalse(result)
        verifyNoInteractions(store)
    }
}
