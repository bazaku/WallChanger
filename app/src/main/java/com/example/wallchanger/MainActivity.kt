package com.example.wallchanger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import com.example.wallchanger.data.AndroidUriPermissionManager
import com.example.wallchanger.data.AppDatabase
import com.example.wallchanger.data.FolderRepository
import com.example.wallchanger.ui.FolderListScreen
import com.example.wallchanger.ui.FolderListViewModel
import com.example.wallchanger.ui.theme.WallChangerTheme
import com.example.wallchanger.wallpaper.DocumentFileImageSource
import com.example.wallchanger.wallpaper.SystemWallpaperSetter
import com.example.wallchanger.wallpaper.WallpaperUpdater

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val repository = FolderRepository(
            AppDatabase.getInstance(this).folderDao(),
            AndroidUriPermissionManager(this),
        )
        val wallpaperUpdater = WallpaperUpdater(
            folderProvider = repository,
            imageSource = DocumentFileImageSource(this),
            wallpaperSetter = SystemWallpaperSetter(this),
        )
        val viewModel = FolderListViewModel(repository, wallpaperUpdater)

        setContent {
            WallChangerTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    FolderListScreen(
                        viewModel = viewModel,
                        modifier = Modifier.padding(innerPadding),
                    )
                }
            }
        }
    }
}
