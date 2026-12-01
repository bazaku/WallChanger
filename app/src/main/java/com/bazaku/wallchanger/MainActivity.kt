package com.bazaku.wallchanger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bazaku.wallchanger.ui.AppNavigation
import com.bazaku.wallchanger.ui.FolderListViewModel
import com.bazaku.wallchanger.ui.theme.WallChangerTheme
import com.bazaku.wallchanger.wallpaper.isWallChangerLiveWallpaperActive

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContainer = wallChangerAppContainer()
        val appContext = applicationContext
        val factory = viewModelFactory {
            initializer {
                FolderListViewModel(
                    repository = appContainer.folderRepository,
                    lastWallpaperStore = appContainer.lastWallpaperStore,
                    isLiveWallpaperActive = { isWallChangerLiveWallpaperActive(appContext) },
                )
            }
        }
        val viewModel = ViewModelProvider(this, factory)[FolderListViewModel::class.java]

        setContent {
            WallChangerTheme {
                AppNavigation(
                    viewModel = viewModel,
                    lastWallpaperStore = appContainer.lastWallpaperStore,
                    wallpaperPositionStore = appContainer.wallpaperPositionStore,
                    imageSource = appContainer.imageSource,
                    documentsGateway = appContainer.documentsGateway,
                    wallpaperSettings = appContainer.wallpaperSettingsStore,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
