package com.bazaku.wallchanger.wallpaper

/** Executes the same wallpaper-change behavior from every user-facing entry point. */
class WallpaperChangeAction(
    private val lastWallpaperStore: LastWallpaperStore,
    private val isLiveWallpaperActive: () -> Boolean,
) {
    suspend fun change(pick: WallpaperPick? = null): WallpaperChangeResult {
        if (!isLiveWallpaperActive()) return WallpaperChangeResult.LiveWallpaperNotActive

        return if (lastWallpaperStore.requestRotateAndAwaitUpdate(pick = pick)) {
            WallpaperChangeResult.Rotated
        } else {
            WallpaperChangeResult.RotationTimedOut
        }
    }
}

/** The result describes whether the system wallpaper actually changed. */
enum class WallpaperChangeResult {
    Rotated,
    LiveWallpaperNotActive,
    RotationTimedOut,
}

fun WallpaperChangeResult.wallpaperChangeMessage(): String = when (this) {
    WallpaperChangeResult.LiveWallpaperNotActive ->
        "Enable WallChanger as your live wallpaper to change wallpaper."
    WallpaperChangeResult.RotationTimedOut -> "Wallpaper change timed out."
    WallpaperChangeResult.Rotated -> "Wallpaper changed."
}
