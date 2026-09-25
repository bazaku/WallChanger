package com.bazaku.wallchanger.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.bazaku.wallchanger.data.WallpaperPosition
import com.bazaku.wallchanger.data.WallpaperPositionStore
import kotlinx.coroutines.launch

@Composable
private fun PhotoCompositionGrid(modifier: Modifier = Modifier) {
    Canvas(
        modifier = modifier.semantics {
            contentDescription = "Photo composition grid"
        },
    ) {
        val strokeWidth = 0.5.dp.toPx()
        val lineColor = Color.White.copy(alpha = 0.8f)
        val shadowColor = Color.Black.copy(alpha = 0.35f)
        val verticalThird = size.width / 3f
        val horizontalThird = size.height / 3f

        // Keep the rule-of-thirds lines visible over both light and dark photos.
        listOf(verticalThird, verticalThird * 2f).forEach { x ->
            drawLine(shadowColor, Offset(x, 0f), Offset(x, size.height), strokeWidth * 2f)
            drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth)
        }
        listOf(horizontalThird, horizontalThird * 2f).forEach { y ->
            drawLine(shadowColor, Offset(0f, y), Offset(size.width, y), strokeWidth * 2f)
            drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth)
        }
    }
}

@Composable
fun FullscreenImageScreen(
    images: List<Uri>,
    initialIndex: Int,
    folderUri: Uri,
    wallpaperPositionStore: WallpaperPositionStore,
    onDismiss: () -> Unit,
    startInEditMode: Boolean = false,
    onEditFinished: (() -> Unit)? = null,
    onEditSaved: (() -> Unit)? = null,
) {
    val pagerState = rememberPagerState(initialPage = initialIndex) { images.size }
    val savedPositions by wallpaperPositionStore.observeForFolder(folderUri)
        .collectAsState(initial = emptyList())
    val positionByUri = remember(savedPositions) {
        savedPositions.associate { position ->
            val clamped = position.clamped()
            clamped.imageUri to clamped
        }
    }
    val scope = rememberCoroutineScope()
    val currentUri = images.getOrNull(pagerState.currentPage)
    val savedPosition = currentUri?.let { positionByUri[it.toString()] } ?: WallpaperPosition.centered()
    var adjusting by remember { mutableStateOf(startInEditMode) }
    var draftPosition by remember(currentUri, savedPosition) { mutableStateOf(savedPosition) }
    val latestDragHandler by androidx.compose.runtime.rememberUpdatedState<(Offset, IntSize) -> Unit>(
        newValue = { dragAmount, viewport ->
            draftPosition = draftPosition.draggedBy(dragAmount, viewport)
        },
    )

    fun finishAdjustment() {
        if (onEditFinished != null) {
            onEditFinished()
        } else {
            adjusting = false
            draftPosition = savedPosition
        }
    }

    BackHandler {
        if (adjusting) {
            finishAdjustment()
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
        if (adjusting) {
            PhotoCompositionGrid(modifier = Modifier.matchParentSize())
        }
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.1f))
                .statusBarsPadding(),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End,
        ) {
            if (adjusting) {
                IconButton(onClick = { draftPosition = WallpaperPosition.centered() }) {
                    Icon(Icons.Filled.RestartAlt, contentDescription = "Reset position", tint = Color.White)
                }
                IconButton(
                    onClick = ::finishAdjustment,
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Cancel", tint = Color.White)
                }
                IconButton(
                    onClick = {
                        val uri = currentUri ?: return@IconButton
                        val position = draftPosition
                        scope.launch {
                            wallpaperPositionStore.save(uri, folderUri, position.focalX, position.focalY)
                            onEditSaved?.invoke()
                            finishAdjustment()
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
                    Icon(Icons.Filled.CenterFocusStrong, contentDescription = "Adjust wallpaper position", tint = Color.White)
                }
            }
        }
    }
}
