package com.bazaku.wallchanger.wallpaper

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`

class WallpaperChangeActionTest {
    @Test
    fun change_whenLiveWallpaperIsActive_requestsRotation() = runTest {
        val store = mock(LastWallpaperStore::class.java)
        `when`(store.requestRotateAndAwaitUpdate()).thenReturn(true)

        val result = WallpaperChangeAction(store) { true }.change()

        assertEquals(WallpaperChangeResult.Rotated, result)
        verify(store).requestRotateAndAwaitUpdate()
    }

    @Test
    fun change_whenLiveWallpaperIsInactive_returnsUnavailable() = runTest {
        val store = mock(LastWallpaperStore::class.java)

        val result = WallpaperChangeAction(store) { false }.change()

        assertEquals(WallpaperChangeResult.LiveWallpaperNotActive, result)
        verifyNoInteractions(store)
    }

    @Test
    fun change_whenRotationIsNotConfirmed_returnsTimeout() = runTest {
        val store = mock(LastWallpaperStore::class.java)
        `when`(store.requestRotateAndAwaitUpdate()).thenReturn(false)

        val result = WallpaperChangeAction(store) { true }.change()

        assertEquals(WallpaperChangeResult.RotationTimedOut, result)
        verify(store).requestRotateAndAwaitUpdate()
    }
}
