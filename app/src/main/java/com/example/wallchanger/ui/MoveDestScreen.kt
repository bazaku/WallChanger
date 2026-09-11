package com.example.wallchanger.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.wallchanger.data.AppDatabase
import com.example.wallchanger.data.WatchedFolder
import com.example.wallchanger.data.WallpaperPositionStore
import com.example.wallchanger.wallpaper.DocumentFileImageSource
import com.example.wallchanger.wallpaper.LastWallpaperStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoveDestScreen(
    dests: List<WatchedFolder>,
    selectedCount: Int,
    lastWallpaperStore: LastWallpaperStore,
    wallpaperPositionStore: WallpaperPositionStore,
    onBack: () -> Unit,
    onDestSelected: (WatchedFolder) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pendingConfirm by remember { mutableStateOf<WatchedFolder?>(null) }
    WallpaperBackdrop(
        lastWallpaperStore = lastWallpaperStore,
        wallpaperPositionStore = wallpaperPositionStore,
        modifier = modifier,
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    title = { Text("Move to") },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                    ),
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                )
            },
        ) { innerPadding ->
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxSize().padding(innerPadding),
            ) {
                items(dests, key = { it.uri }) { dest ->
                    MoveDestFolderCell(
                        folder = dest,
                        onClick = { pendingConfirm = dest },
                    )
                }
            }
        }
    }

    val dest = pendingConfirm
    if (dest != null) {
        AlertDialog(
            onDismissRequest = { pendingConfirm = null },
            title = { Text(confirmMoveTitle(selectedCount, dest.displayName)) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingConfirm = null
                        onDestSelected(dest)
                    },
                ) { Text("Move") }
            },
            dismissButton = {
                Button(onClick = { pendingConfirm = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun MoveDestFolderCell(
    folder: WatchedFolder,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val cachedImages by produceState(initialValue = emptyList<Uri>(), folder.uri) {
        value = withContext(Dispatchers.IO) {
            DocumentFileImageSource(context, AppDatabase.getInstance(context).folderImageCacheDao())
                .getCachedImages(Uri.parse(folder.uri))
        }
    }
    val previewImageUri = cachedImages.lastOrNull()
    Box(
        modifier = Modifier
            .padding(2.dp)
            .aspectRatio(1f)
            .background(Color.DarkGray)
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = previewImageUri,
            contentDescription = folder.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Text(
            text = folder.displayName,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.35f))
                .padding(horizontal = 6.dp, vertical = 4.dp),
        )
    }
}
