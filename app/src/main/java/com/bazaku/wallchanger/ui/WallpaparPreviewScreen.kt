package com.bazaku.wallchanger.ui

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bazaku.wallchanger.wallpaper.LastWallpaperStore
import com.bazaku.wallchanger.wallpaper.WallpaperChangeResult
import com.bazaku.wallchanger.wallpaper.isWallChangerLiveWallpaperActive
import com.bazaku.wallchanger.wallpaper.wallpaperChangeMessage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WallpaparPreviewScreen(
    onChangeWallpaper: ((WallpaperChangeResult) -> Unit) -> Unit,
    lastWallpaperStore: LastWallpaperStore,
    onEditPosition: (imageUri: Uri, folderUri: Uri) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var liveWallpaperActive by remember { mutableStateOf(isWallChangerLiveWallpaperActive(context)) }
    var currentWallpaperUri by remember {
        mutableStateOf(existingWallpaperUri(context, lastWallpaperStore))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                currentWallpaperUri = existingWallpaperUri(context, lastWallpaperStore)
                liveWallpaperActive = isWallChangerLiveWallpaperActive(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(lastWallpaperStore) {
        val listener = lastWallpaperStore.registerUriChangeListener {
            currentWallpaperUri = existingWallpaperUri(context, lastWallpaperStore)
        }
        onDispose { lastWallpaperStore.unregisterUriChangeListener(listener) }
    }

    val currentFolderUri = lastWallpaperStore.getFolderUri()?.let(Uri::parse)
    val canEditPosition = currentWallpaperUri != null && currentFolderUri != null

    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {},
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.1f),
                ),
                actions = {
                    IconButton(
                        enabled = liveWallpaperActive,
                        onClick = {
                            onChangeWallpaper { result ->
                                if (result != WallpaperChangeResult.Rotated) {
                                    Toast.makeText(
                                        context,
                                        result.wallpaperChangeMessage(),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        },
                    ) {
                        Icon(
                            Icons.Filled.Shuffle,
                            contentDescription = if (liveWallpaperActive) {
                                "Change wallpaper now"
                            } else {
                                "Enable WallChanger live wallpaper to change wallpaper"
                            },
                        )
                    }
                    IconButton(
                        enabled = canEditPosition,
                        onClick = {
                            val imageUri = currentWallpaperUri ?: return@IconButton
                            val folderUri = currentFolderUri ?: return@IconButton
                            onEditPosition(imageUri, folderUri)
                        },
                    ) {
                        Icon(Icons.Filled.CenterFocusStrong, contentDescription = "Adjust wallpaper position")
                    }
                }
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        )
    }
}
