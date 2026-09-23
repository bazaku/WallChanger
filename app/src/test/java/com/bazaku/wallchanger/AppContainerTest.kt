package com.bazaku.wallchanger

import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class AppContainerTest {
    @Test
    fun containerLazilyCreatesSharedStoreInstances() {
        val context = RuntimeEnvironment.getApplication()
        val container = AppContainer(context)

        assertSame(container.lastWallpaperStore, container.lastWallpaperStore)
        assertSame(container.wallpaperPositionStore, container.wallpaperPositionStore)
        assertSame(container.imageSource, container.imageSource)
        assertSame(container.folderRepository, container.folderRepository)
        assertSame(container.wallpaperUpdater, container.wallpaperUpdater)
        assertSame(container.wallpaperSettingsStore, container.wallpaperSettingsStore)
    }
}
