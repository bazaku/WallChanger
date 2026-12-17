package com.bazaku.wallchanger.ui

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.bazaku.wallchanger.wallpaper.LastWallpaperStore
import com.bazaku.wallchanger.wallpaper.DocumentsGateway
import com.bazaku.wallchanger.wallpaper.ImageSource
import com.bazaku.wallchanger.wallpaper.WallpaperSettingsStore
import com.bazaku.wallchanger.data.WallpaperPositionStore

enum class AppTab(
    val label: String,
    val icon: ImageVector,
) {
    FOLDERS("Folders", Icons.Filled.FolderOpen),
    PREVIEW("Preview", Icons.Filled.Wallpaper),
    SETTINGS("Settings", Icons.Filled.Settings),
}

@Composable
fun AppNavigation(
    viewModel: FolderListViewModel,
    lastWallpaperStore: LastWallpaperStore,
    wallpaperPositionStore: WallpaperPositionStore,
    imageSource: ImageSource,
    documentsGateway: DocumentsGateway,
    wallpaperSettings: WallpaperSettingsStore,
    modifier: Modifier = Modifier,
    editWallpaperPositionRequested: Boolean = false,
    onEditWallpaperPositionRequestHandled: () -> Unit = {},
) {
    var wallpaperDimOpacity by remember(wallpaperSettings) {
        mutableStateOf(wallpaperSettings.wallpaperDimOpacity)
    }
    var dimOnlyOnLightWallpaper by remember(wallpaperSettings) {
        mutableStateOf(wallpaperSettings.dimOnlyOnLightWallpaper)
    }
    var lightDetectionArea by remember(wallpaperSettings) {
        mutableStateOf(wallpaperSettings.wallpaperLightDetectionArea)
    }
    DisposableEffect(wallpaperSettings) {
        val listener = wallpaperSettings.registerChangeListener {
            wallpaperDimOpacity = wallpaperSettings.wallpaperDimOpacity
            dimOnlyOnLightWallpaper = wallpaperSettings.dimOnlyOnLightWallpaper
            lightDetectionArea = wallpaperSettings.wallpaperLightDetectionArea
        }
        onDispose { wallpaperSettings.unregisterChangeListener(listener) }
    }

    var selectedTabName by rememberSaveable { mutableStateOf(AppTab.FOLDERS.name) }
    var folderListIsTopLevel by rememberSaveable { mutableStateOf(true) }
    var wallpaperDebugIsOpen by rememberSaveable { mutableStateOf(false) }
    var previewEditImage by rememberSaveable { mutableStateOf<ArrayList<Uri>?>(null) }
    val context = LocalContext.current
    LaunchedEffect(editWallpaperPositionRequested) {
        if (editWallpaperPositionRequested) {
            selectedTabName = AppTab.PREVIEW.name
            wallpaperDebugIsOpen = false
            val imageUri = existingWallpaperUri(context, lastWallpaperStore)
            val folderUri = lastWallpaperStore.getFolderUri()?.let(Uri::parse)
            previewEditImage = if (imageUri != null && folderUri != null) arrayListOf(imageUri, folderUri) else null
            onEditWallpaperPositionRequestHandled()
        }
    }
    val selectedTab = AppTab.valueOf(selectedTabName)
    val showBottomNavigation =
        previewEditImage == null &&
            !wallpaperDebugIsOpen &&
            (selectedTab == AppTab.PREVIEW || selectedTab == AppTab.SETTINGS || folderListIsTopLevel)

    WallpaperBackdrop(
        lastWallpaperStore = lastWallpaperStore,
        wallpaperPositionStore = wallpaperPositionStore,
        lightDetectionArea = lightDetectionArea,
        wallpaperAlpha = if (selectedTab == AppTab.PREVIEW) 1f else 0.5f,
        wallpaperDimOpacity = if (selectedTab == AppTab.PREVIEW) wallpaperDimOpacity else 0f,
        dimOnlyOnLightWallpaper = if (selectedTab == AppTab.PREVIEW) {
            dimOnlyOnLightWallpaper
        } else {
            false
        },
        modifier = modifier,
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showBottomNavigation) {
                    AppNavigationBar(
                        selectedTab = selectedTab,
                        onTabSelected = { tab ->
                            selectedTabName = tab.name
                            previewEditImage = null
                            wallpaperDebugIsOpen = false
                            if (tab == AppTab.FOLDERS) {
                                folderListIsTopLevel = true
                            }
                        },
                    )
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                when (selectedTab) {
                    AppTab.FOLDERS -> FolderListScreen(
                        viewModel = viewModel,
                        lastWallpaperStore = lastWallpaperStore,
                        wallpaperPositionStore = wallpaperPositionStore,
                        imageSource = imageSource,
                        documentsGateway = documentsGateway,
                        modifier = Modifier.fillMaxSize(),
                        onTopLevelRouteChanged = { folderListIsTopLevel = it },
                    )

                    AppTab.PREVIEW -> WallpaparPreviewScreen(
                        onChangeWallpaper = { onResult -> viewModel.applyWallpaperNow(onResult) },
                        lastWallpaperStore = lastWallpaperStore,
                        onEditPosition = { imageUri, folderUri ->
                            previewEditImage = arrayListOf(imageUri, folderUri)
                        },
                        modifier = Modifier.fillMaxSize(),
                    )

                    AppTab.SETTINGS -> if (wallpaperDebugIsOpen) {
                        WallpaperDebugScreen(
                            lastWallpaperStore = lastWallpaperStore,
                            wallpaperPositionStore = wallpaperPositionStore,
                            onBack = { wallpaperDebugIsOpen = false },
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        SettingsScreen(
                            settings = wallpaperSettings,
                            onOpenDebug = { wallpaperDebugIsOpen = true },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                if (selectedTab == AppTab.PREVIEW) {
                    previewEditImage?.let { (imageUri, folderUri) ->
                        FullscreenImageScreen(
                            imageSource = imageSource,
                            initialImageUri = imageUri,
                            initialIndex = 0,
                            sortOrder = ImageSortOrder.NEWEST_FIRST,
                            folderUri = folderUri,
                            wallpaperPositionStore = wallpaperPositionStore,
                            startInEditMode = true,
                            singleImage = true,
                            onDismiss = { previewEditImage = null },
                            onEditFinished = { previewEditImage = null },
                            onEditSaved = { lastWallpaperStore.requestWallpaperReload() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AppNavigationBar(
    selectedTab: AppTab,
    onTabSelected: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    NavigationBar(
        modifier = modifier,
        containerColor = Color.Transparent,
    ) {
        AppTab.entries.forEach { tab ->
            NavigationBarItem(
                selected = selectedTab == tab,
                onClick = { onTabSelected(tab) },
                icon = {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                    )
                },
                label = { Text(tab.label) },
            )
        }
    }
}
