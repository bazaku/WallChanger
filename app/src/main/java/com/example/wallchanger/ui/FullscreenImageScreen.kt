package com.example.wallchanger.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import coil.compose.AsyncImage
import com.example.wallchanger.data.WallpaperPosition
import com.example.wallchanger.data.WallpaperPositionStore
import kotlinx.coroutines.launch

internal fun viewImageIntent(uri: Uri): Intent =
    Intent(Intent.ACTION_EDIT)
        .setDataAndType(uri, "image/*")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)

@Composable
fun FullscreenImageScreen(
    images: List<Uri>,
    initialIndex: Int,
    folderUri: Uri,
    wallpaperPositionStore: WallpaperPositionStore,
    onDismiss: () -> Unit,
) {
    val pagerState = rememberPagerState(initialPage = initialIndex) { images.size }
    val context = LocalContext.current
    val savedPositions by wallpaperPositionStore.observeForFolder(folderUri)
        .collectAsState(initial = emptyList())
    val positionByUri = remember(savedPositions) {
        savedPositions.associate { position ->
            val clamped = position.clamped()
            clamped.imageUri to clamped
        }
    }
    val scope = rememberCoroutineScope()
    var adjusting by remember { mutableStateOf(false) }
    var draftPosition by remember { mutableStateOf(WallpaperPosition.centered()) }
    val latestDragHandler by androidx.compose.runtime.rememberUpdatedState<(Offset, IntSize) -> Unit>(
        newValue = { dragAmount, viewport ->
            draftPosition = draftPosition.draggedBy(dragAmount, viewport)
        },
    )
    val currentUri = images.getOrNull(pagerState.currentPage)
    val savedPosition = currentUri?.let { positionByUri[it.toString()] } ?: WallpaperPosition.centered()

    androidx.compose.runtime.LaunchedEffect(currentUri, adjusting, savedPosition) {
        if (!adjusting) draftPosition = savedPosition
    }

    BackHandler {
        if (adjusting) {
            adjusting = false
            draftPosition = savedPosition
        } else {
            onDismiss()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = !adjusting,
        ) { page ->
            AsyncImage(
                model = images[page],
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = WallpaperPositionAlignment(
                    if (page == pagerState.currentPage && adjusting) {
                        draftPosition
                    } else {
                        positionByUri[images[page].toString()] ?: WallpaperPosition.centered()
                    },
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (adjusting && page == pagerState.currentPage) {
                            Modifier.pointerInput(images[page]) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    latestDragHandler(dragAmount, size)
                                }
                            }
                        } else {
                            Modifier
                        },
                    )
                    .then(
                        if (adjusting) {
                            Modifier
                        } else {
                            Modifier.clickable { onDismiss() }
                        },
                    ),
            )
        }
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding(),
        ) {
            if (adjusting) {
                IconButton(onClick = { draftPosition = WallpaperPosition.centered() }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Reset position", tint = Color.White)
                }
                IconButton(
                    onClick = {
                        adjusting = false
                        draftPosition = savedPosition
                    },
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Cancel", tint = Color.White)
                }
                IconButton(
                    onClick = {
                        val uri = currentUri ?: return@IconButton
                        val position = draftPosition
                        scope.launch {
                            wallpaperPositionStore.save(uri, folderUri, position.focalX, position.focalY)
                            adjusting = false
                        }
                    },
                ) {
                    Icon(Icons.Filled.Check, contentDescription = "Save position", tint = Color.White)
                }
            } else {
                IconButton(
                    onClick = {
                        draftPosition = savedPosition
                        adjusting = true
                    },
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = "Adjust wallpaper position", tint = Color.White)
                }
                IconButton(
                    onClick = {
                        val uri = currentUri ?: return@IconButton
                        try {
                            context.startActivity(
                                Intent.createChooser(viewImageIntent(uri), "Open with"),
                            )
                        } catch (_: ActivityNotFoundException) {
                        }
                    },
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                        contentDescription = "Open in another app",
                        tint = Color.White,
                    )
                }
            }
        }
    }
}
