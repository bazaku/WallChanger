package com.example.wallchanger.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.wallchanger.data.AppDatabase
import com.example.wallchanger.data.WatchedFolder
import com.example.wallchanger.data.moveDestinations
import com.example.wallchanger.data.moveResultMessage
import com.example.wallchanger.data.regrantActionLabel
import com.example.wallchanger.wallpaper.AndroidDocumentsGateway
import com.example.wallchanger.wallpaper.DocumentFileImageSource
import com.example.wallchanger.wallpaper.ImageMover
import com.example.wallchanger.wallpaper.LastWallpaperStore
import com.example.wallchanger.wallpaper.MoveFailReason
import java.time.DayOfWeek
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun phoneAspectRatio(screenWidthDp: Int, screenHeightDp: Int): Float =
    screenWidthDp.toFloat() / screenHeightDp

internal fun moveActionEnabled(selectedCount: Int): Boolean = selectedCount > 0

private data class PendingMoveRetry(val images: List<Uri>, val dest: WatchedFolder)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ImagePreviewScreen(
    folder: WatchedFolder,
    folders: List<WatchedFolder>,
    lastWallpaperStore: LastWallpaperStore,
    onBack: () -> Unit,
    onImageClick: (images: List<Uri>, index: Int) -> Unit,
    onSetSchedule: (Set<DayOfWeek>, Int, Int) -> Unit,
    onSetWeight: (Int) -> Unit,
    onNeedsWriteGrant: (WatchedFolder) -> Unit,
    writeGrantTick: Int = 0,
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
    val imageMover = remember(context, lastWallpaperStore) {
        ImageMover(AndroidDocumentsGateway(context), imageSource, lastWallpaperStore)
    }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var images by remember(folder.uri) { mutableStateOf<List<Uri>>(emptyList()) }
    var reloading by remember(folder.uri) { mutableStateOf(false) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var showWeightDialog by remember { mutableStateOf(false) }
    var selected by remember(folder.uri) { mutableStateOf(emptySet<Uri>()) }
    var selecting by remember(folder.uri) { mutableStateOf(false) }
    var showDestPicker by remember { mutableStateOf(false) }
    var pendingDest by remember { mutableStateOf<WatchedFolder?>(null) }
    var moving by remember { mutableStateOf(false) }
    var pendingRetry by remember { mutableStateOf<PendingMoveRetry?>(null) }
    var handledGrantTick by remember { mutableIntStateOf(0) }

    suspend fun loadImages(forceRebuild: Boolean): List<Uri> {
        val uris = withContext(Dispatchers.IO) {
            val folderUri = Uri.parse(folder.uri)
            if (forceRebuild) imageSource.rebuildCache(folderUri)
            else imageSource.getCachedImages(folderUri)
        }
        return uris.sortedByDescending { it.toString() }
    }

    suspend fun runMove(toMove: List<Uri>, dest: WatchedFolder) {
        moving = true
        val result = try {
            withContext(Dispatchers.IO) {
                imageMover.move(toMove, Uri.parse(folder.uri), Uri.parse(dest.uri))
            }
        } finally {
            // A dialog draws in its own window above the snackbar host, so it must close
            // before the result snackbar shows or its action is unreachable.
            moving = false
            pendingDest = null
            showDestPicker = false
        }
        images = loadImages(forceRebuild = false)
        selected = emptySet()
        selecting = false
        val needsWrite = result.items.filter { it.failReason == MoveFailReason.MISSING_WRITE }
        pendingRetry = if (needsWrite.isEmpty()) {
            null
        } else {
            PendingMoveRetry(needsWrite.map { it.sourceUri }, dest)
        }
        val writeFolder = needsWrite.firstOrNull()?.writeFolder?.let { uri ->
            folders.find { it.uri == uri.toString() } ?: folder.takeIf { it.uri == uri.toString() }
        }
        val message = moveResultMessage(result.movedCount, result.failedCount, result.leftoverCount)
        val snackbarResult = snackbarHostState.showSnackbar(
            message = message,
            actionLabel = writeFolder?.let { regrantActionLabel(it.displayName) },
            duration = SnackbarDuration.Long,
        )
        if (snackbarResult == SnackbarResult.ActionPerformed && writeFolder != null) {
            onNeedsWriteGrant(writeFolder)
        }
    }

    LaunchedEffect(folder.uri) {
        images = loadImages(forceRebuild = false)
    }

    LaunchedEffect(writeGrantTick) {
        if (writeGrantTick != 0 && writeGrantTick != handledGrantTick) {
            handledGrantTick = writeGrantTick
            val retry = pendingRetry
            if (retry != null) {
                runMove(retry.images, retry.dest)
            }
        }
    }

    BackHandler(enabled = selecting) {
        selected = emptySet()
        selecting = false
        showDestPicker = false
        pendingDest = null
    }

    WallpaperBackdrop(lastWallpaperStore = lastWallpaperStore, modifier = modifier) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            if (selecting) "${selected.size} selected"
                            else folderRowTitle(folder, images.size),
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                    ),
                    navigationIcon = {
                        if (selecting) {
                            IconButton(
                                onClick = {
                                    selected = emptySet()
                                    selecting = false
                                },
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Close")
                            }
                        } else {
                            IconButton(onClick = onBack) {
                                Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                            }
                        }
                    },
                    actions = {
                        if (selecting) {
                            TextButton(
                                onClick = { showDestPicker = true },
                                enabled = moveActionEnabled(selected.size) && !moving,
                            ) {
                                Text("Move")
                            }
                        } else {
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
                    val isSelected = uri in selected
                    Box(
                        modifier = Modifier
                            .padding(2.dp)
                            .aspectRatio(previewAspectRatio)
                            .background(Color.DarkGray)
                            .combinedClickable(
                                onClick = {
                                    if (selecting) {
                                        selected = if (isSelected) selected - uri else selected + uri
                                    } else {
                                        onImageClick(images, index)
                                    }
                                },
                                onLongClick = {
                                    if (selecting) {
                                        selected = if (isSelected) selected - uri else selected + uri
                                    } else {
                                        selecting = true
                                        selected = setOf(uri)
                                    }
                                },
                            ),
                    ) {
                        AsyncImage(
                            model = uri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.35f)),
                            )
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "Selected",
                                tint = Color.White,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(24.dp),
                            )
                        }
                    }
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

    if (showDestPicker) {
        val dests = moveDestinations(folders, folder.uri)
        if (dests.isEmpty()) {
            AlertDialog(
                onDismissRequest = { showDestPicker = false },
                title = { Text("Move") },
                text = { Text("Add another folder first.") },
                confirmButton = {
                    Button(onClick = { showDestPicker = false }) { Text("OK") }
                },
            )
        } else {
            AlertDialog(
                onDismissRequest = { showDestPicker = false },
                title = { Text("Move to") },
                text = {
                    Column {
                        dests.forEach { dest ->
                            TextButton(
                                onClick = {
                                    showDestPicker = false
                                    pendingDest = dest
                                },
                            ) {
                                Text(dest.displayName)
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    Button(onClick = { showDestPicker = false }) { Text("Cancel") }
                },
            )
        }
    }

    val dest = pendingDest
    if (dest != null) {
        AlertDialog(
            onDismissRequest = { if (!moving) pendingDest = null },
            title = { Text("Move ${selected.size} images to ${dest.displayName}?") },
            text = {
                if (moving) {
                    Box(modifier = Modifier.padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !moving,
                    onClick = {
                        scope.launch { runMove(selected.toList(), dest) }
                    },
                ) { Text("Move") }
            },
            dismissButton = {
                Button(enabled = !moving, onClick = { pendingDest = null }) { Text("Cancel") }
            },
        )
    }
}
