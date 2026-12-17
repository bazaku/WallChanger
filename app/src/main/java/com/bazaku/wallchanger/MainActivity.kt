package com.bazaku.wallchanger

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bazaku.wallchanger.ui.AppNavigation
import com.bazaku.wallchanger.ui.FolderListViewModel
import com.bazaku.wallchanger.ui.theme.WallChangerTheme
import com.bazaku.wallchanger.wallpaper.isWallChangerLiveWallpaperActive

class MainActivity : ComponentActivity() {
    companion object {
        const val ACTION_EDIT_WALLPAPER_POSITION =
            "com.bazaku.wallchanger.action.EDIT_WALLPAPER_POSITION"
    }

    private val editWallpaperPositionRequested = mutableStateOf(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_EDIT_WALLPAPER_POSITION) {
            editWallpaperPositionRequested.value = true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        editWallpaperPositionRequested.value =
            savedInstanceState == null && intent.action == ACTION_EDIT_WALLPAPER_POSITION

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
                    editWallpaperPositionRequested = editWallpaperPositionRequested.value,
                    onEditWallpaperPositionRequestHandled = { editWallpaperPositionRequested.value = false },
                )
            }
        }
    }
}
