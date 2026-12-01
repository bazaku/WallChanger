package com.bazaku.wallchanger.ui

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
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import coil.compose.AsyncImage
import com.bazaku.wallchanger.data.WatchedFolder
import com.bazaku.wallchanger.data.WallpaperPosition
import com.bazaku.wallchanger.data.WallpaperPositionStore
import com.bazaku.wallchanger.data.moveDestinations
import com.bazaku.wallchanger.data.moveResultMessage
import com.bazaku.wallchanger.data.regrantActionLabel
import com.bazaku.wallchanger.wallpaper.folderReadOrNull
import com.bazaku.wallchanger.wallpaper.DocumentsGateway
import com.bazaku.wallchanger.wallpaper.ImageMover
import com.bazaku.wallchanger.wallpaper.ImageEntry
import com.bazaku.wallchanger.wallpaper.ImageSource
import com.bazaku.wallchanger.wallpaper.LastWallpaperStore
import com.bazaku.wallchanger.wallpaper.MoveFailReason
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

enum class ImageSortOrder {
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

private fun LazyGridState.uriAt(position: Offset): Uri? {
    val item = layoutInfo.visibleItemsInfo.firstOrNull { info ->
        position.x >= info.offset.x &&
            position.x < info.offset.x + info.size.width &&
            position.y >= info.offset.y &&
            position.y < info.offset.y + info.size.height
    }
    return item?.key as? Uri
}

private data class PendingMoveRetry(val images: List<Uri>, val dest: WatchedFolder)
private data class PendingDeleteRetry(val images: List<Uri>)

internal fun confirmDeleteTitle(selectedCount: Int): String =
    "Delete $selectedCount ${if (selectedCount == 1) "image" else "images"}?"

internal fun deleteResultMessage(deleted: Int, failed: Int): String = when {
    failed == 0 -> "Deleted $deleted ${if (deleted == 1) "image" else "images"}"
    else -> "Deleted $deleted of ${deleted + failed}. $failed failed."
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ImageListScreen(
    folder: WatchedFolder,
    folders: List<WatchedFolder>,
    lastWallpaperStore: LastWallpaperStore,
    wallpaperPositionStore: WallpaperPositionStore,
    imageSource: ImageSource,
    documents: DocumentsGateway,
    selected: Set<Uri>,
    selecting: Boolean,
    pendingDest: WatchedFolder?,
    onSelectedChange: (Set<Uri>) -> Unit,
    onSelectingChange: (Boolean) -> Unit,
    onPendingDestChange: (WatchedFolder?) -> Unit,
    onBack: () -> Unit,
    onImageClick: (imageUri: Uri, index: Int, sortOrder: ImageSortOrder) -> Unit,
    onPickDestination: () -> Unit,
    onSetSchedule: (Set<DayOfWeek>, Int, Int) -> Unit,
    onSetWeight: (Int) -> Unit,
    onNeedsWriteGrant: (WatchedFolder) -> Unit,
    writeGrantTick: Int = 0,
    modifier: Modifier = Modifier,
) {
    val configuration = LocalConfiguration.current
    val previewAspectRatio = phoneAspectRatio(
        screenWidthDp = configuration.screenWidthDp,
        screenHeightDp = configuration.screenHeightDp,
    )
    val imageMover = remember(imageSource, documents, lastWallpaperStore, wallpaperPositionStore) {
        ImageMover(
            documents,
            imageSource,
            lastWallpaperStore,
            wallpaperPositionStore,
        )
    }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var sortOrder by rememberSaveable(folder.uri) { mutableStateOf(ImageSortOrder.NEWEST_FIRST) }
    var reloading by remember(folder.uri) { mutableStateOf(false) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var showWeightDialog by remember { mutableStateOf(false) }
    var showEmptyDestDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    var pendingRetry by remember { mutableStateOf<PendingMoveRetry?>(null) }
    var pendingDeleteRetry by remember { mutableStateOf<PendingDeleteRetry?>(null) }
    var handledGrantTick by remember { mutableIntStateOf(0) }
    val gridState = rememberLazyGridState()
    val latestSelected by rememberUpdatedState(selected)
    val pagedImages = remember(imageSource, folder.uri, sortOrder) {
        imageSource.observePagedImageEntries(
            folderUri = Uri.parse(folder.uri),
            newestFirst = sortOrder == ImageSortOrder.NEWEST_FIRST,
        )
    }.collectAsLazyPagingItems()
    val savedPositions by wallpaperPositionStore.observeForFolder(Uri.parse(folder.uri))
        .collectAsState(initial = emptyList())
    val positionByUri = remember(savedPositions) {
        savedPositions.associate { position ->
            val clamped = position.clamped()
            clamped.imageUri to clamped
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

    suspend fun runDelete(toDelete: List<Uri>) {
        moving = true
        pendingDeleteRetry = null
        val failedForWrite = mutableListOf<Uri>()
        var deleted = 0
        var failed = 0
        try {
            withContext(Dispatchers.IO) {
                toDelete.forEach { image ->
                    try {
                        if (documents.deleteDocument(image)) {
                            deleted++
                            lastWallpaperStore.clearIfCurrent(image)
                        } else {
                            failed++
                        }
                    } catch (_: SecurityException) {
                        failed++
                        failedForWrite += image
                    }
                }
            }
        } finally {
            moving = false
        }
        val refreshed = withContext(Dispatchers.IO) {
            folderReadOrNull { imageSource.refreshCachedImages(Uri.parse(folder.uri)) } != null
        }
        onSelectedChange(emptySet())
        onSelectingChange(false)
        pendingDeleteRetry = failedForWrite.takeIf { it.isNotEmpty() }?.let(::PendingDeleteRetry)
        val snackbarResult = snackbarHostState.showSnackbar(
            message = deleteResultMessage(deleted, failed) +
                if (refreshed) "" else " Could not refresh the folder.",
            actionLabel = failedForWrite.takeIf { it.isNotEmpty() }?.let { regrantActionLabel(folder.displayName) },
            duration = SnackbarDuration.Long,
        )
        if (snackbarResult == SnackbarResult.ActionPerformed && failedForWrite.isNotEmpty()) {
            onNeedsWriteGrant(folder)
        }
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
            } else {
                pendingDeleteRetry?.let { runDelete(it.images) }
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
                            else folderRowTitle(folder, pagedImages.itemCount),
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
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        }
                    },
                    actions = {
                        if (selecting) {
                            IconButton(
                                onClick = { showDeleteConfirmation = true },
                                enabled = moveActionEnabled(selected.size) && !moving,
                            ) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = "Delete selected images",
                                    tint = androidx.compose.material3.MaterialTheme.colorScheme.error,
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (moveDestinations(folders, folder.uri).isEmpty()) {
                                        showEmptyDestDialog = true
                                    } else {
                                        onPickDestination()
                                    }
                                },
                                enabled = moveActionEnabled(selected.size) && !moving,
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.DriveFileMove,
                                    contentDescription = "Move selected images",
                                )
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
                                                val refreshed = withContext(Dispatchers.IO) {
                                                    folderReadOrNull { imageSource.refreshCachedImages(Uri.parse(folder.uri)) } != null
                                                }
                                                if (!refreshed) {
                                                    val result = snackbarHostState.showSnackbar(
                                                        message = "Folder unavailable.",
                                                        actionLabel = regrantActionLabel(folder.displayName),
                                                    )
                                                    if (result == SnackbarResult.ActionPerformed) onNeedsWriteGrant(folder)
                                                }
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
                                    if (pagedImages.itemCount > 0) {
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
                                Icon(Icons.Filled.EventRepeat, contentDescription = "Schedule")
                            }
                            IconButton(onClick = { showWeightDialog = true }) {
                                Icon(Icons.Filled.Tune, contentDescription = "Weight")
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
                    .pointerInput(folder.uri, selecting) {
                        var currentSelection = latestSelected
                        var select = true
                        val draggedUris = mutableSetOf<Uri>()
                        val onDragStart: (Offset) -> Unit = { position ->
                            val uri = gridState.uriAt(position)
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
                            val uri = gridState.uriAt(change.position)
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
                items(
                    count = pagedImages.itemCount,
                    key = pagedImages.itemKey { it.uri },
                ) { index ->
                    val entry = pagedImages[index]
                    if (entry == null) {
                        Box(
                            modifier = Modifier
                                .padding(2.dp)
                                .aspectRatio(previewAspectRatio)
                                .background(Color.DarkGray),
                        )
                    } else {
                        val uri = entry.uri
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
                                            onImageClick(uri, index, sortOrder)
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

    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmation = false },
            title = { Text(confirmDeleteTitle(selected.size)) },
            text = { Text("This permanently deletes ${selected.size} ${if (selected.size == 1) "image" else "images"} from this folder.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirmation = false
                        scope.launch { runDelete(selected.toList()) }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = androidx.compose.material3.MaterialTheme.colorScheme.error,
                    ),
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmation = false }) { Text("Cancel") }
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
