package com.example.wallchanger.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.wallchanger.data.AppDatabase
import com.example.wallchanger.data.WatchedFolder
import com.example.wallchanger.wallpaper.DocumentFileImageSource
import com.example.wallchanger.wallpaper.LastWallpaperStore
import java.time.DayOfWeek
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun phoneAspectRatio(screenWidthDp: Int, screenHeightDp: Int): Float =
    screenWidthDp.toFloat() / screenHeightDp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImagePreviewScreen(
    folder: WatchedFolder,
    lastWallpaperStore: LastWallpaperStore,
    onBack: () -> Unit,
    onImageClick: (images: List<Uri>, index: Int) -> Unit,
    onSetSchedule: (Set<DayOfWeek>, Int, Int) -> Unit,
    onSetWeight: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val previewAspectRatio = phoneAspectRatio(
        screenWidthDp = configuration.screenWidthDp,
        screenHeightDp = configuration.screenHeightDp,
    )
    val imageSource = remember(context) {
        DocumentFileImageSource(context, AppDatabase.getInstance(context).folderImageCacheDao())
    }
    val scope = rememberCoroutineScope()
    var images by remember(folder.uri) { mutableStateOf<List<Uri>>(emptyList()) }
    var reloading by remember(folder.uri) { mutableStateOf(false) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var showWeightDialog by remember { mutableStateOf(false) }

    suspend fun loadImages(forceRebuild: Boolean): List<Uri> {
        val uris = withContext(Dispatchers.IO) {
            val folderUri = Uri.parse(folder.uri)
            if (forceRebuild) imageSource.rebuildCache(folderUri)
            else imageSource.getCachedImages(folderUri)
        }
        return uris.sortedByDescending { it.toString() }
    }

    LaunchedEffect(folder.uri) {
        images = loadImages(forceRebuild = false)
    }

    WallpaperBackdrop(lastWallpaperStore = lastWallpaperStore, modifier = modifier) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    title = { Text(folderRowTitle(folder, images.size)) },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                    ),
                    navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (reloading) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .size(24.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        IconButton(
                            onClick = {
                                scope.launch {
                                    reloading = true
                                    try {
                                        images = loadImages(forceRebuild = true)
                                    } finally {
                                        reloading = false
                                    }
                                }
                            },
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Reload")
                        }
                    }
                    IconButton(onClick = { showScheduleDialog = true }) {
                        Icon(Icons.Filled.DateRange, contentDescription = "Schedule")
                    }
                    IconButton(onClick = { showWeightDialog = true }) {
                        Icon(Icons.Filled.Star, contentDescription = "Weight")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxSize().padding(innerPadding),
        ) {
            itemsIndexed(images) { index, uri ->
                AsyncImage(
                    model = uri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .padding(2.dp)
                        .aspectRatio(previewAspectRatio)
                        .background(Color.DarkGray)
                        .clickable { onImageClick(images, index) },
                )
            }
        }
    }
    }

    if (showScheduleDialog) {
        ScheduleDialog(
            folder = folder,
            onDismiss = { showScheduleDialog = false },
            onSave = { days, startMinute, endMinute ->
                showScheduleDialog = false
                onSetSchedule(days, startMinute, endMinute)
            },
        )
    }

    if (showWeightDialog) {
        WeightDialog(
            folder = folder,
            onDismiss = { showWeightDialog = false },
            onWeightChange = onSetWeight,
        )
    }
}
