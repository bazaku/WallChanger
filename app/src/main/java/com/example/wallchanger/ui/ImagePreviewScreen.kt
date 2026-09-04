package com.example.wallchanger.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.wallchanger.data.AppDatabase
import com.example.wallchanger.data.WatchedFolder
import com.example.wallchanger.wallpaper.DocumentFileImageSource
import java.time.DayOfWeek
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImagePreviewScreen(
    folder: WatchedFolder,
    onBack: () -> Unit,
    onImageClick: (images: List<Uri>, index: Int) -> Unit,
    onSetSchedule: (Set<DayOfWeek>, Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val images by produceState<List<Uri>>(initialValue = emptyList(), folder.uri) {
        value = withContext(Dispatchers.IO) {
            DocumentFileImageSource(context, AppDatabase.getInstance(context).folderImageCacheDao())
                .getCachedImages(Uri.parse(folder.uri))
                .sortedByDescending { it.toString() }
        }
    }

    var showScheduleDialog by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(folder.displayName) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showScheduleDialog = true }) {
                        Icon(Icons.Filled.DateRange, contentDescription = "Schedule")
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
                        .aspectRatio(1f)
                        .background(Color.DarkGray)
                        .clickable { onImageClick(images, index) },
                )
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
}
