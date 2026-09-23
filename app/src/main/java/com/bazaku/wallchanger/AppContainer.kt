package com.bazaku.wallchanger

import android.app.Application
import android.content.Context
import com.bazaku.wallchanger.data.AndroidUriPermissionManager
import com.bazaku.wallchanger.data.AppDatabase
import com.bazaku.wallchanger.data.FolderRepository
import com.bazaku.wallchanger.data.WallpaperPositionStore
import com.bazaku.wallchanger.wallpaper.AndroidDocumentsGateway
import com.bazaku.wallchanger.wallpaper.DocumentFileImageSource
import com.bazaku.wallchanger.wallpaper.DocumentsGateway
import com.bazaku.wallchanger.wallpaper.ImageSource
import com.bazaku.wallchanger.wallpaper.LastWallpaperStore
import com.bazaku.wallchanger.wallpaper.WallpaperSettingsStore
import com.bazaku.wallchanger.wallpaper.WallpaperUpdater

/** Application-scoped construction for the Android-backed runtime graph. */
class AppContainer(context: Context) {
    private val applicationContext = context.applicationContext

    val database: AppDatabase by lazy { AppDatabase.getInstance(applicationContext) }

    val lastWallpaperStore: LastWallpaperStore by lazy {
        LastWallpaperStore(applicationContext)
    }

    val wallpaperPositionStore: WallpaperPositionStore by lazy {
        WallpaperPositionStore(database.wallpaperPositionDao())
    }

    val folderRepository: FolderRepository by lazy {
        FolderRepository(
            dao = database.folderDao(),
            permissionManager = AndroidUriPermissionManager(applicationContext),
            cacheDao = database.folderImageCacheDao(),
            wallpaperPositionStore = wallpaperPositionStore,
        )
    }

    val imageSource: ImageSource by lazy {
        DocumentFileImageSource(
            context = applicationContext,
            cacheDao = database.folderImageCacheDao(),
            wallpaperPositionStore = wallpaperPositionStore,
        )
    }

    val documentsGateway: DocumentsGateway by lazy {
        AndroidDocumentsGateway(applicationContext)
    }

    val wallpaperUpdater: WallpaperUpdater by lazy {
        WallpaperUpdater(
            folderProvider = folderRepository,
            imageSource = imageSource,
        )
    }

    val wallpaperSettingsStore: WallpaperSettingsStore by lazy {
        WallpaperSettingsStore(applicationContext)
    }
}

class WallChangerApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

fun Context.wallChangerAppContainer(): AppContainer =
    (applicationContext as WallChangerApplication).container
