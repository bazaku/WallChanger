package com.bazaku.wallchanger.ui

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.bazaku.wallchanger.data.WatchedFolder
import com.bazaku.wallchanger.data.WallpaperPositionStore
import com.bazaku.wallchanger.data.moveDestinations
import com.bazaku.wallchanger.data.regrantPrompt
import com.bazaku.wallchanger.service.WallChangerWallpaperService
import com.bazaku.wallchanger.wallpaper.folderReadOrNull
import com.bazaku.wallchanger.wallpaper.LastWallpaperStore
import com.bazaku.wallchanger.wallpaper.DocumentsGateway
import com.bazaku.wallchanger.wallpaper.ImageSource
import com.bazaku.wallchanger.wallpaper.WallpaperChangeResult
import com.bazaku.wallchanger.wallpaper.wallpaperChangeMessage
import com.bazaku.wallchanger.wallpaper.isWallChangerLiveWallpaperActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

internal fun visibleFolders(
    folders: List<WatchedFolder>,
    pendingRemoval: Set<String>,
    emptyFolders: Set<String> = emptySet(),
): List<WatchedFolder> = folders
    .filterNot { it.uri in pendingRemoval }
    .sortedWith(
        compareByDescending<WatchedFolder> { it.isFavorite }
            .thenBy { it.uri in emptyFolders }
            .thenBy { it.displayName },
    )

internal fun isTopLevelFolderRoute(route: String?): Boolean = route == "list"

internal fun folderListSummary(
    folderCount: Int,
    imageCount: Int,
    locale: Locale = Locale.getDefault(),
): String = "${formatImageCount(folderCount, locale)} folders, ${formatImageCount(imageCount, locale)} images"

private fun existingWallpaperFolderUri(context: android.content.Context, store: LastWallpaperStore): String? {
    if (existingWallpaperUri(context, store) == null) return null
    return store.getFolderUri()
}

private fun isAutoWallpaperEnabled(context: android.content.Context): Boolean =
    isWallChangerLiveWallpaperActive(context)

@Composable
fun FolderListScreen(
    viewModel: FolderListViewModel,
    lastWallpaperStore: LastWallpaperStore,
    wallpaperPositionStore: WallpaperPositionStore,
    imageSource: ImageSource,
    documentsGateway: DocumentsGateway,
    modifier: Modifier = Modifier,
    onTopLevelRouteChanged: (Boolean) -> Unit = {},
) {
    val navController = rememberNavController()
    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val folders by viewModel.folders.collectAsState()
    val context = LocalContext.current
    var previewFolderUri by rememberSaveable { mutableStateOf<String?>(null) }
    var fullscreenImageUri by rememberSaveable { mutableStateOf<String?>(null) }
    var fullscreenIndex by rememberSaveable { mutableStateOf(0) }
    var fullscreenSort by rememberSaveable { mutableStateOf(ImageSortOrder.NEWEST_FIRST.name) }
    var moveDestinationUri by remember { mutableStateOf<String?>(null) }
    var selectedImageUris by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val selectedImages = remember(selectedImageUris) { selectedImageUris.mapTo(mutableSetOf(), Uri::parse) }
    var selectingImages by rememberSaveable { mutableStateOf(false) }
    var pendingWriteFolder by remember { mutableStateOf<WatchedFolder?>(null) }
    var writeGrantTick by remember { mutableStateOf(0) }
    var writeGrantRequest by remember { mutableStateOf(0) }

    LaunchedEffect(currentBackStackEntry?.destination?.route) {
        currentBackStackEntry?.destination?.route?.let { route ->
            onTopLevelRouteChanged(isTopLevelFolderRoute(route))
        }
    }

    val regrantLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        val expected = pendingWriteFolder
        pendingWriteFolder = null
        if (uri == null || expected == null) return@rememberLauncherForActivityResult
        viewModel.replaceFolderUri(expected, uri) { matched ->
            if (matched) {
                writeGrantTick++
            } else {
                Toast.makeText(context, "That was not ${expected.displayName}.", Toast.LENGTH_LONG).show()
            }
        }
    }

    LaunchedEffect(writeGrantRequest) {
        if (writeGrantRequest == 0) return@LaunchedEffect
        val folder = pendingWriteFolder ?: return@LaunchedEffect
        Toast.makeText(context, regrantPrompt(folder.displayName), Toast.LENGTH_LONG).show()
        regrantLauncher.launch(null)
    }

    NavHost(
        navController = navController,
        startDestination = "list",
        enterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Left) },
        exitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Left) },
        popEnterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Right) },
        popExitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Right) },
    ) {
        composable("list") {
            FolderListContent(
                viewModel = viewModel,
                lastWallpaperStore = lastWallpaperStore,
                imageSource = imageSource,
                folders = folders,
                accessRetry = writeGrantTick,
                onFolderAccessFailed = { folder ->
                    pendingWriteFolder = folder
                    writeGrantRequest++
                },
                onFolderClick = { folder ->
                    previewFolderUri = folder.uri
                    selectedImageUris = arrayListOf()
                    selectingImages = false
                    moveDestinationUri = null
                    navController.navigate("preview")
                },
                modifier = modifier,
            )
        }
        composable("preview") {
            val folderUri = previewFolderUri
            val folder = folders.find { it.uri == folderUri }
            if (folder != null) {
                ImageListScreen(
                    folder = folder,
                    folders = folders,
                    lastWallpaperStore = lastWallpaperStore,
                    wallpaperPositionStore = wallpaperPositionStore,
                    imageSource = imageSource,
                    documents = documentsGateway,
                    selected = selectedImages,
                    selecting = selectingImages,
                    pendingDest = folders.find { it.uri == moveDestinationUri },
                    onSelectedChange = { selectedImageUris = ArrayList(it.map(Uri::toString)) },
                    onSelectingChange = { selectingImages = it },
                    onPendingDestChange = { moveDestinationUri = it?.uri },
                    onBack = {
                        selectedImageUris = arrayListOf()
                        selectingImages = false
                        moveDestinationUri = null
                        navController.popBackStack()
                    },
                    onImageClick = { imageUri, index, sortOrder ->
                        fullscreenImageUri = imageUri.toString()
                        fullscreenIndex = index
                        fullscreenSort = sortOrder.name
                        navController.navigate("fullscreen")
                    },
                    onPickDestination = { navController.navigate("moveDest") },
                    onSetSchedule = { days, startMinute, endMinute ->
                        viewModel.setSchedule(Uri.parse(folder.uri), days, startMinute, endMinute)
                    },
                    onSetWeight = { weight ->
                        viewModel.setWeight(Uri.parse(folder.uri), weight)
                    },
                    onNeedsWriteGrant = { folder ->
                        pendingWriteFolder = folder
                        writeGrantRequest++
                    },
                    writeGrantTick = writeGrantTick,
                    modifier = modifier,
                )
            }
        }
        composable("moveDest") {
            val folderUri = previewFolderUri
            val folder = folders.find { it.uri == folderUri }
            if (folder != null) {
                MoveDestScreen(
                    dests = moveDestinations(folders, folder.uri),
                    selectedCount = selectedImages.size,
                    lastWallpaperStore = lastWallpaperStore,
                    wallpaperPositionStore = wallpaperPositionStore,
                    imageSource = imageSource,
                    onBack = { navController.popBackStack() },
                    onDestSelected = { dest ->
                        moveDestinationUri = dest.uri
                        navController.popBackStack()
                    },
                    modifier = modifier,
                )
            }
        }
        composable("fullscreen") {
            val fullscreen = fullscreenImageUri
            val folder = folders.find { it.uri == previewFolderUri }
            if (fullscreen != null && folder != null) {
                FullscreenImageScreen(
                    imageSource = imageSource,
                    initialImageUri = Uri.parse(fullscreen),
                    initialIndex = fullscreenIndex,
                    sortOrder = ImageSortOrder.valueOf(fullscreenSort),
                    folderUri = Uri.parse(folder.uri),
                    wallpaperPositionStore = wallpaperPositionStore,
                    onDismiss = { navController.popBackStack() },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FolderListContent(
    viewModel: FolderListViewModel,
    lastWallpaperStore: LastWallpaperStore,
    imageSource: ImageSource,
    folders: List<WatchedFolder>,
    onFolderClick: (WatchedFolder) -> Unit,
    accessRetry: Int,
    onFolderAccessFailed: (WatchedFolder) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var autoWallpaperEnabled by remember { mutableStateOf(isAutoWallpaperEnabled(context)) }
    var showEnableDialog by remember { mutableStateOf(false) }
    var currentFolderUri by remember { mutableStateOf(existingWallpaperFolderUri(context, lastWallpaperStore)) }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    // Folders hidden pending removal; the removal lands only when the undo snackbar expires.
    var pendingRemoval by remember { mutableStateOf(emptySet<String>()) }
    var pendingRemovalConfirmation by remember { mutableStateOf<WatchedFolder?>(null) }

    LaunchedEffect(folders) {
        val folderUris = folders.mapTo(mutableSetOf()) { it.uri }
        pendingRemoval = pendingRemoval.intersect(folderUris)
    }

    val imageCounts by produceState<Map<String, Int?>?>(initialValue = null, folders, accessRetry) {
        val imageCounts = withContext(Dispatchers.IO) {
            folders.associate { folder ->
                folder.uri to folderReadOrNull { imageSource.getCachedImageCount(Uri.parse(folder.uri)) }
            }
        }
        value = imageCounts
    }
    val emptyFolders = imageCounts?.filterValues { it == 0 }?.keys.orEmpty()
    val unavailableFolders = imageCounts?.filterValues { it == null }?.keys.orEmpty()
    val totalImageCount = imageCounts?.values?.filterNotNull()?.sum()

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                autoWallpaperEnabled = isAutoWallpaperEnabled(context)
                currentFolderUri = existingWallpaperFolderUri(context, lastWallpaperStore)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(lastWallpaperStore) {
        val listener = lastWallpaperStore.registerUriChangeListener {
            currentFolderUri = existingWallpaperFolderUri(context, lastWallpaperStore)
        }
        onDispose { lastWallpaperStore.unregisterUriChangeListener(listener) }
    }

    val pickFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val displayName = DocumentFile.fromTreeUri(context, uri)?.name ?: uri.toString()
        viewModel.addFolder(uri, displayName)
    }

    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Wall Changer")
                        totalImageCount?.let { imageCount ->
                            Text(
                                text = folderListSummary(folders.size, imageCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                ),
                actions = {
                    if (autoWallpaperEnabled) {
                        IconButton(onClick = {
                            viewModel.applyWallpaperNow { result ->
                                if (result != WallpaperChangeResult.Rotated) {
                                    Toast.makeText(
                                        context,
                                        result.wallpaperChangeMessage(),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        }) {
                            Icon(Icons.Filled.Shuffle, contentDescription = "Change wallpaper now")
                        }
                    }
                    IconButton(onClick = { pickFolderLauncher.launch(null) }) {
                        Icon(Icons.Filled.CreateNewFolder, contentDescription = "Add folder")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding).padding(16.dp)) {
            if (!autoWallpaperEnabled) {
                Button(onClick = { showEnableDialog = true }) {
                    Text("Turn on auto wallpaper")
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            LazyColumn {
                items(visibleFolders(folders, pendingRemoval, emptyFolders.orEmpty()), key = { it.uri }) { folder ->
                    FolderRow(
                        folder = folder,
                        imageCount = imageCounts?.get(folder.uri) ?: 0,
                        imageSource = imageSource,
                        accessFailed = folder.uri in unavailableFolders,
                        isCurrent = isCurrentWallpaperFolder(folder.uri, currentFolderUri),
                        onToggle = { enabled -> viewModel.setEnabled(Uri.parse(folder.uri), enabled) },
                        onFavoriteChange = { isFavorite ->
                            viewModel.setFavorite(Uri.parse(folder.uri), isFavorite)
                        },
                        onRemove = {
                            if (folder.uri !in pendingRemoval) {
                                pendingRemoval = pendingRemoval + folder.uri
                                pendingRemovalConfirmation = folder
                            }
                        },
                        onClick = {
                            if (folder.uri in unavailableFolders) {
                                onFolderAccessFailed(folder)
                            } else {
                                onFolderClick(folder)
                            }
                        },
                    )
                }
            }
        }
    }

    pendingRemovalConfirmation?.let { folder ->
        AlertDialog(
            onDismissRequest = {
                pendingRemovalConfirmation = null
                pendingRemoval = pendingRemoval - folder.uri
            },
            title = { Text("Remove folder?") },
            text = {
                Text(
                    "Remove \"${folder.displayName}\" from WallChanger? " +
                        "Images in the folder will not be deleted.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRemovalConfirmation = null
                        coroutineScope.launch {
                            val result = snackbarHostState.showSnackbar(
                                message = "Removed \"${folder.displayName}\"",
                                actionLabel = "Undo",
                                duration = SnackbarDuration.Short,
                            )
                            if (result == SnackbarResult.ActionPerformed) {
                                pendingRemoval = pendingRemoval - folder.uri
                            } else {
                                viewModel.removeFolder(Uri.parse(folder.uri))
                            }
                        }
                    },
                ) { Text("Remove") }
            },
            dismissButton = {
                Button(
                    onClick = {
                        pendingRemovalConfirmation = null
                        pendingRemoval = pendingRemoval - folder.uri
                    },
                ) { Text("Cancel") }
            },
        )
    }

    if (showEnableDialog) {
        AlertDialog(
            onDismissRequest = { showEnableDialog = false },
            title = { Text("Turn on auto wallpaper") },
            text = {
                Text("This sets WallChanger as your live wallpaper so it can rotate images automatically.")
            },
            confirmButton = {
                Button(onClick = {
                    showEnableDialog = false
                    val componentName = ComponentName(context, WallChangerWallpaperService::class.java)
                    context.startActivity(
                        Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
                            putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, componentName)
                        },
                    )
                }) {
                    Text("Continue")
                }
            },
            dismissButton = {
                Button(onClick = { showEnableDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}
