package com.example.wallchanger.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import coil.compose.AsyncImage
import com.example.wallchanger.data.AppDatabase
import com.example.wallchanger.data.WatchedFolder
import com.example.wallchanger.data.WallpaperPosition
import com.example.wallchanger.data.WallpaperPositionStore
import com.example.wallchanger.data.moveDestinations
import com.example.wallchanger.data.moveResultMessage
import com.example.wallchanger.data.regrantActionLabel
import com.example.wallchanger.wallpaper.AndroidDocumentsGateway
import com.example.wallchanger.wallpaper.DocumentFileImageSource
import com.example.wallchanger.wallpaper.ImageMover
import com.example.wallchanger.wallpaper.ImageEntry
import com.example.wallchanger.wallpaper.LastWallpaperStore
import com.example.wallchanger.wallpaper.MoveFailReason
import java.time.DayOfWeek
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun phoneAspectRatio(screenWidthDp: Int, screenHeightDp: Int): Float =
    screenWidthDp.toFloat() / screenHeightDp

internal fun moveActionEnabled(selectedCount: Int): Boolean = selectedCount > 0

internal fun confirmMoveTitle(selectedCount: Int, destDisplayName: String): String =
    "Move $selectedCount images to $destDisplayName?"

internal fun <T> updateDraggedSelection(
    selected: Set<T>,
    uri: T,
    select: Boolean,
): Set<T> = if (select) selected + uri else selected - uri

internal enum class ImageSortOrder {
    NEWEST_FIRST,
    OLDEST_FIRST,
}

internal fun ImageSortOrder.toggled(): ImageSortOrder = when (this) {
    ImageSortOrder.NEWEST_FIRST -> ImageSortOrder.OLDEST_FIRST
    ImageSortOrder.OLDEST_FIRST -> ImageSortOrder.NEWEST_FIRST
}

internal fun sortImageEntries(
    entries: List<ImageEntry>,
    order: ImageSortOrder,
): List<ImageEntry> = entries.sortedWith { left, right ->
    val orderedDateComparison = when {
        left.modifiedAtMs == null && right.modifiedAtMs == null -> 0
        left.modifiedAtMs == null -> 1
        right.modifiedAtMs == null -> -1
        order == ImageSortOrder.NEWEST_FIRST -> right.modifiedAtMs.compareTo(left.modifiedAtMs)
        else -> left.modifiedAtMs.compareTo(right.modifiedAtMs)
    }
    if (orderedDateComparison != 0) {
        orderedDateComparison
    } else {
        left.uri.toString().compareTo(right.uri.toString())
    }
}

private fun LazyGridState.uriAt(position: Offset, images: List<Uri>): Uri? {
    val item = layoutInfo.visibleItemsInfo.firstOrNull { info ->
        position.x >= info.offset.x &&
            position.x < info.offset.x + info.size.width &&
            position.y >= info.offset.y &&
            position.y < info.offset.y + info.size.height
    }
    return item?.index?.let(images::getOrNull)
}

private data class PendingMoveRetry(val images: List<Uri>, val dest: WatchedFolder)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ImagePreviewScreen(
    folder: WatchedFolder,
    folders: List<WatchedFolder>,
    lastWallpaperStore: LastWallpaperStore,
    wallpaperPositionStore: WallpaperPositionStore,
    selected: Set<Uri>,
    selecting: Boolean,
    pendingDest: WatchedFolder?,
    onSelectedChange: (Set<Uri>) -> Unit,
    onSelectingChange: (Boolean) -> Unit,
    onPendingDestChange: (WatchedFolder?) -> Unit,
    onBack: () -> Unit,
    onImageClick: (images: List<Uri>, index: Int) -> Unit,
    onPickDestination: () -> Unit,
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
    val imageSource = remember(context, wallpaperPositionStore) {
        DocumentFileImageSource(
            context,
            AppDatabase.getInstance(context).folderImageCacheDao(),
            wallpaperPositionStore,
        )
    }
    val imageMover = remember(context, lastWallpaperStore, wallpaperPositionStore) {
        ImageMover(
            AndroidDocumentsGateway(context),
            imageSource,
            lastWallpaperStore,
            wallpaperPositionStore,
        )
    }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var imageEntries by remember(folder.uri) { mutableStateOf<List<ImageEntry>>(emptyList()) }
    var sortOrder by remember(folder.uri) { mutableStateOf(ImageSortOrder.NEWEST_FIRST) }
    var reloading by remember(folder.uri) { mutableStateOf(false) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var showWeightDialog by remember { mutableStateOf(false) }
    var showEmptyDestDialog by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    var pendingRetry by remember { mutableStateOf<PendingMoveRetry?>(null) }
    var handledGrantTick by remember { mutableIntStateOf(0) }
    val gridState = rememberLazyGridState()
    val latestSelected by rememberUpdatedState(selected)
    val images = remember(imageEntries, sortOrder) {
        sortImageEntries(imageEntries, sortOrder).map(ImageEntry::uri)
    }
    val savedPositions by wallpaperPositionStore.observeForFolder(Uri.parse(folder.uri))
        .collectAsState(initial = emptyList())
    val positionByUri = remember(savedPositions) {
        savedPositions.associate { position ->
            val clamped = position.clamped()
            clamped.imageUri to clamped
        }
    }

    suspend fun loadImages(forceRebuild: Boolean): List<ImageEntry> {
        return withContext(Dispatchers.IO) {
            val folderUri = Uri.parse(folder.uri)
            if (forceRebuild) imageSource.rebuildCacheEntries(folderUri)
            else imageSource.getCachedImageEntries(folderUri)
        }
    }

    suspend fun runMove(toMove: List<Uri>, dest: WatchedFolder) {
        moving = true
        val result = try {
            withContext(Dispatchers.IO) {
                imageMover.move(toMove, Uri.parse(folder.uri), Uri.parse(dest.uri))
            }
        } finally {
            // Close the blocking overlay before the result snackbar so its action is tappable.
            moving = false
            onPendingDestChange(null)
        }
        imageEntries = loadImages(forceRebuild = false)
        onSelectedChange(emptySet())
        onSelectingChange(false)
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
        imageEntries = loadImages(forceRebuild = false)
    }

    LaunchedEffect(pendingDest?.uri) {
        val dest = pendingDest ?: return@LaunchedEffect
        // Launch on the screen scope so clearing pendingDest (which restarts this
        // effect) does not cancel an in-flight move.
        scope.launch { runMove(selected.toList(), dest) }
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

    BackHandler(enabled = selecting && !moving) {
        onSelectedChange(emptySet())
        onSelectingChange(false)
        onPendingDestChange(null)
    }

    WallpaperBackdrop(
        lastWallpaperStore = lastWallpaperStore,
        wallpaperPositionStore = wallpaperPositionStore,
        modifier = modifier,
    ) {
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
                                    onSelectedChange(emptySet())
                                    onSelectingChange(false)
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
                                onClick = {
                                    if (moveDestinations(folders, folder.uri).isEmpty()) {
                                        showEmptyDestDialog = true
                                    } else {
                                        onPickDestination()
                                    }
                                },
                                enabled = moveActionEnabled(selected.size) && !moving,
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = LocalContentColor.current,
                                ),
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
                                                imageEntries = loadImages(forceRebuild = true)
                                            } finally {
                                                reloading = false
                                            }
                                        }
                                    },
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = "Reload")
                                }
                            }
                            IconButton(
                                onClick = {
                                    sortOrder = sortOrder.toggled()
                                    if (images.isNotEmpty()) {
                                        scope.launch { gridState.scrollToItem(0) }
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = if (sortOrder == ImageSortOrder.NEWEST_FIRST) {
                                        Icons.Filled.KeyboardArrowDown
                                    } else {
                                        Icons.Filled.KeyboardArrowUp
                                    },
                                    contentDescription = if (sortOrder == ImageSortOrder.NEWEST_FIRST) {
                                        "Sort oldest first"
                                    } else {
                                        "Sort newest first"
                                    },
                                )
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
                state = gridState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .pointerInput(images, selecting) {
                        var currentSelection = latestSelected
                        var select = true
                        val draggedUris = mutableSetOf<Uri>()
                        val onDragStart: (Offset) -> Unit = { position ->
                            val uri = gridState.uriAt(position, images)
                            if (uri != null) {
                                currentSelection = latestSelected
                                select = uri !in currentSelection
                                draggedUris.clear()
                                onSelectingChange(true)
                                currentSelection = updateDraggedSelection<Uri>(currentSelection, uri, select)
                                onSelectedChange(currentSelection)
                                draggedUris += uri
                            }
                        }
                        val onDrag: (PointerInputChange, Offset) -> Unit = { change, _ ->
                            change.consume()
                            val uri = gridState.uriAt(change.position, images)
                            if (uri != null && draggedUris.add(uri)) {
                                currentSelection = updateDraggedSelection<Uri>(currentSelection, uri, select)
                                onSelectedChange(currentSelection)
                            }
                        }
                        if (selecting) {
                            detectDragGestures(
                                onDragStart = onDragStart,
                                onDrag = onDrag,
                                onDragEnd = {},
                                onDragCancel = {},
                            )
                        } else {
                            detectDragGesturesAfterLongPress(
                                onDragStart = onDragStart,
                                onDrag = onDrag,
                                onDragEnd = {},
                                onDragCancel = {},
                            )
                        }
                    },
            ) {
                itemsIndexed(images) { index, uri ->
                    val isSelected = uri in selected
                    Box(
                        modifier = Modifier
                            .padding(2.dp)
                            .aspectRatio(previewAspectRatio)
                            .background(Color.DarkGray)
                            .clickable(
                                onClick = {
                                    if (selecting) {
                                        onSelectedChange(
                                            if (isSelected) selected - uri else selected + uri,
                                        )
                                    } else {
                                        onImageClick(images, index)
                                    }
                                },
                            ),
                    ) {
                        AsyncImage(
                            model = uri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alignment = WallpaperPositionAlignment(
                                positionByUri[uri.toString()] ?: WallpaperPosition.centered(),
                            ),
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

    if (showEmptyDestDialog) {
        AlertDialog(
            onDismissRequest = { showEmptyDestDialog = false },
            title = { Text("Move") },
            text = { Text("Add another folder first.") },
            confirmButton = {
                Button(onClick = { showEmptyDestDialog = false }) { Text("OK") }
            },
        )
    }

    if (moving) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Moving…") },
            text = {
                Box(modifier = Modifier.padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            },
            confirmButton = {},
        )
    }
}
