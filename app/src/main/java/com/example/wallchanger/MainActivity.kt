package com.example.wallchanger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.example.wallchanger.data.AndroidUriPermissionManager
import com.example.wallchanger.data.AppDatabase
import com.example.wallchanger.data.FolderRepository
import com.example.wallchanger.ui.FolderListScreen
import com.example.wallchanger.ui.FolderListViewModel
import com.example.wallchanger.ui.theme.WallChangerTheme
import com.example.wallchanger.wallpaper.DocumentFileImageSource
import com.example.wallchanger.wallpaper.LastWallpaperStore
import com.example.wallchanger.wallpaper.WallpaperUpdater
import com.example.wallchanger.wallpaper.isWallChangerLiveWallpaperActive

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val repository = FolderRepository(
            AppDatabase.getInstance(this).folderDao(),
            AndroidUriPermissionManager(this),
            AppDatabase.getInstance(this).folderImageCacheDao(),
        )
        val lastWallpaperStore = LastWallpaperStore(this)
        val wallpaperUpdater = WallpaperUpdater(
            folderProvider = repository,
            imageSource = DocumentFileImageSource(this, AppDatabase.getInstance(this).folderImageCacheDao()),
        )
        val viewModel = FolderListViewModel(
            repository = repository,
            wallpaperUpdater = wallpaperUpdater,
            lastWallpaperStore = lastWallpaperStore,
            isLiveWallpaperActive = { isWallChangerLiveWallpaperActive(this) },
        )

        setContent {
            WallChangerTheme {
                FolderListScreen(
                    viewModel = viewModel,
                    lastWallpaperStore = lastWallpaperStore,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
