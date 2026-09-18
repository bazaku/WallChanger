package com.bazaku.wallchanger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.bazaku.wallchanger.data.AndroidUriPermissionManager
import com.bazaku.wallchanger.data.AppDatabase
import com.bazaku.wallchanger.data.FolderRepository
import com.bazaku.wallchanger.data.WallpaperPositionStore
import com.bazaku.wallchanger.ui.AppNavigation
import com.bazaku.wallchanger.ui.FolderListViewModel
import com.bazaku.wallchanger.ui.theme.WallChangerTheme
import com.bazaku.wallchanger.wallpaper.DocumentFileImageSource
import com.bazaku.wallchanger.wallpaper.LastWallpaperStore
import com.bazaku.wallchanger.wallpaper.WallpaperUpdater
import com.bazaku.wallchanger.wallpaper.isWallChangerLiveWallpaperActive

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val lastWallpaperStore = LastWallpaperStore(this)
        val wallpaperPositionStore = WallpaperPositionStore(
            AppDatabase.getInstance(this).wallpaperPositionDao(),
        )
        val repository = FolderRepository(
            AppDatabase.getInstance(this).folderDao(),
            AndroidUriPermissionManager(this),
            AppDatabase.getInstance(this).folderImageCacheDao(),
            wallpaperPositionStore,
        )
        val wallpaperUpdater = WallpaperUpdater(
            folderProvider = repository,
            imageSource = DocumentFileImageSource(
                this,
                AppDatabase.getInstance(this).folderImageCacheDao(),
                wallpaperPositionStore,
            ),
        )
        val viewModel = FolderListViewModel(
            repository = repository,
            wallpaperUpdater = wallpaperUpdater,
            lastWallpaperStore = lastWallpaperStore,
            isLiveWallpaperActive = { isWallChangerLiveWallpaperActive(this) },
        )

        setContent {
            WallChangerTheme {
                AppNavigation(
                    viewModel = viewModel,
                    lastWallpaperStore = lastWallpaperStore,
                    wallpaperPositionStore = wallpaperPositionStore,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
