package com.example.wallchanger.wallpaper

/** Executes the same wallpaper-change behavior from every user-facing entry point. */
class WallpaperChangeAction(
    private val wallpaperUpdater: WallpaperUpdater,
    private val lastWallpaperStore: LastWallpaperStore,
    private val isLiveWallpaperActive: () -> Boolean,
) {
    suspend fun change(): Boolean {
        if (isLiveWallpaperActive()) {
            return lastWallpaperStore.requestRotateAndAwaitUpdate()
        }

        val next = wallpaperUpdater.pickNext() ?: return false
        lastWallpaperStore.set(next.imageUri, next.folderUri)
        return true
    }
}
