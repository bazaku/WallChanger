package com.bazaku.wallchanger.ui

import android.graphics.Point
import android.net.Uri
import android.util.Log
import android.util.Size
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.SaveAs
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.bazaku.wallchanger.wallChangerAppContainer
import com.bazaku.wallchanger.data.WallpaperPosition
import com.bazaku.wallchanger.data.WallpaperPositionStore
import com.bazaku.wallchanger.wallpaper.ImageEntry
import com.bazaku.wallchanger.wallpaper.ImageSource
import com.bazaku.wallchanger.wallpaper.WallpaperChangeAction
import com.bazaku.wallchanger.wallpaper.WallpaperPick
import com.bazaku.wallchanger.wallpaper.exportWallpaperImage
import com.bazaku.wallchanger.wallpaper.isWallChangerLiveWallpaperActive
import com.bazaku.wallchanger.wallpaper.wallpaperChangeMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.flowOf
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
    imageSource: ImageSource,
    initialImageUri: Uri,
    initialIndex: Int,
    sortOrder: ImageSortOrder,
    folderUri: Uri,
    wallpaperPositionStore: WallpaperPositionStore,
    onDismiss: () -> Unit,
    singleImage: Boolean = false,
    startInEditMode: Boolean = false,
    onEditFinished: (() -> Unit)? = null,
    onEditSaved: (() -> Unit)? = null,
) {
    val newestFirst = sortOrder == ImageSortOrder.NEWEST_FIRST
    val resolvedStartIndex by produceState<Int?>(
        initialValue = if (singleImage) 0 else null,
        imageSource,
        folderUri,
        initialImageUri,
        newestFirst,
        initialIndex,
        singleImage,
    ) {
        value = if (singleImage) {
            0
        } else {
            withContext(Dispatchers.IO) {
                imageSource.getCachedImageIndex(folderUri, initialImageUri, newestFirst)
                    ?: initialIndex.coerceAtLeast(0)
            }
        }
    }
    val pageFlow = remember(
        imageSource,
        folderUri,
        initialImageUri,
        initialIndex,
        sortOrder,
        singleImage,
        resolvedStartIndex,
    ) {
        when {
            resolvedStartIndex == null -> flowOf(PagingData.empty<ImageEntry>())
            singleImage -> flowOf(PagingData.from(listOf(ImageEntry(initialImageUri, null))))
            else -> imageSource.observePagedImageEntries(
                folderUri = folderUri,
                newestFirst = newestFirst,
                initialIndex = resolvedStartIndex ?: 0,
            )
        }
    }
    val pagedImages = pageFlow.collectAsLazyPagingItems()
    val startIndex = resolvedStartIndex ?: 0
    val pagerState = rememberPagerState(initialPage = startIndex) {
        pagedImages.itemCount
    }
    var initialPageApplied by remember(initialImageUri, startIndex, sortOrder, folderUri) {
        mutableStateOf(false)
    }
    LaunchedEffect(pagedImages.itemCount, resolvedStartIndex) {
        if (resolvedStartIndex != null && !initialPageApplied && pagedImages.itemCount > startIndex) {
            val uriAtStartIndex = pagedImages[startIndex]?.uri
            val targetIndex = if (uriAtStartIndex == initialImageUri) {
                startIndex
            } else {
                withContext(Dispatchers.IO) {
                    imageSource.getCachedImageIndex(folderUri, initialImageUri, newestFirst)
                        ?: startIndex
                }
            }
            if (targetIndex < pagedImages.itemCount && pagerState.currentPage != targetIndex) {
                pagerState.scrollToPage(targetIndex)
            }
            initialPageApplied = true
        }
    }
    val savedPositions by wallpaperPositionStore.observeForFolder(folderUri)
        .collectAsState(initial = emptyList())
    val positionByUri = remember(savedPositions) {
        savedPositions.associate { position ->
            val clamped = position.clamped()
            clamped.imageUri to clamped
        }
    }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val view = LocalView.current
    var applying by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    val currentPage = pagerState.currentPage.takeIf { it in 0 until pagedImages.itemCount }
    val currentUri = currentPage?.let { pagedImages[it]?.uri }
    val savedPosition = currentUri?.let { positionByUri[it.toString()] } ?: WallpaperPosition.centered()
    var adjusting by remember { mutableStateOf(startInEditMode) }
    var draftPosition by remember(currentUri, savedPosition) { mutableStateOf(savedPosition) }

    fun finishAdjustment() {
        if (onEditFinished != null) {
            onEditFinished()
        } else {
            adjusting = false
            draftPosition = savedPosition
        }
    }

    BackHandler {
        if (exporting) return@BackHandler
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
            key = { index -> pagedImages.peek(index)?.uri?.toString() ?: index },
        ) { page ->
            val imageUri = pagedImages[page]?.uri
            if (imageUri != null) {
                val editingPage = adjusting && page == pagerState.currentPage
                FramedWallpaperImage(
                    imageUri = imageUri,
                    position = if (editingPage) draftPosition
                        else positionByUri[imageUri.toString()] ?: WallpaperPosition.centered(),
                    modifier = Modifier.fillMaxSize().then(
                        if (adjusting) Modifier else Modifier.clickable { onDismiss() },
                    ),
                    onPositionChange = if (editingPage) {
                        { update -> draftPosition = update(draftPosition) }
                    } else {
                        null
                    },
                )
            }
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
                IconButton(
                    enabled = !exporting && currentUri != null,
                    onClick = {
                        val uri = currentUri ?: return@IconButton
                        val position = draftPosition
                        val container = context.wallChangerAppContainer()
                        val size = container.wallpaperSurfaceSize ?: view.display?.let { display ->
                            @Suppress("DEPRECATION")
                            val pixels = Point().also(display::getRealSize)
                            Size(pixels.x, pixels.y)
                        }
                        if (size == null || size.width <= 0 || size.height <= 0) {
                            Toast.makeText(context, "Wallpaper size is unavailable", Toast.LENGTH_SHORT).show()
                            return@IconButton
                        }
                        exporting = true
                        scope.launch {
                            var saved = false
                            val message = try {
                                withContext(Dispatchers.IO + NonCancellable) {
                                    val destination = exportWallpaperImage(
                                        context.applicationContext, container.documentsGateway,
                                        uri, folderUri, position, size, container.wallpaperSettingsStore.jpegExportQuality,
                                    )
                                    saved = true
                                    // An in-flight refresh may have scanned before the new file was written.
                                    if (destination in imageSource.rebuildCache(folderUri) ||
                                        destination in imageSource.rebuildCache(folderUri)
                                    ) {
                                        "Saved new image"
                                    } else {
                                        "Image saved. Refresh the folder to see it."
                                    }
                                }
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                Log.w("FullscreenImageScreen", "Wallpaper export did not complete", error)
                                when {
                                    saved -> "Image saved. Refresh the folder to see it."
                                    error is SecurityException -> "Could not save image. Check folder access."
                                    else -> "Could not save new image"
                                }
                            } finally {
                                exporting = false
                            }
                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                        }
                    },
                ) {
                    Icon(
                        Icons.Filled.SaveAs,
                        contentDescription = if (exporting) "Saving new image" else "Save as new image",
                        tint = Color.White,
                    )
                }
                IconButton(enabled = !exporting, onClick = { draftPosition = WallpaperPosition.centered() }) {
                    Icon(Icons.Filled.RestartAlt, contentDescription = "Reset position", tint = Color.White)
                }
                IconButton(
                    enabled = !exporting,
                    onClick = ::finishAdjustment,
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Cancel", tint = Color.White)
                }
                IconButton(
                    enabled = !exporting && currentUri != null,
                    onClick = {
                        val uri = currentUri ?: return@IconButton
                        val position = draftPosition
                        scope.launch {
                            wallpaperPositionStore.save(
                                uri, folderUri, position.focalX, position.focalY,
                                position.zoom, position.rotationDegrees,
                            )
                            onEditSaved?.invoke()
                            finishAdjustment()
                        }
                    },
                ) {
                    Icon(Icons.Filled.Check, contentDescription = "Save position", tint = Color.White)
                }
            } else {
                if (!singleImage) {
                    IconButton(
                        enabled = !applying && currentUri != null,
                        onClick = {
                            val uri = currentUri ?: return@IconButton
                            applying = true
                            scope.launch {
                                try {
                                    val action = WallpaperChangeAction(
                                        context.wallChangerAppContainer().lastWallpaperStore,
                                    ) { isWallChangerLiveWallpaperActive(context) }
                                    val result = action.change(WallpaperPick(uri, folderUri.toString()))
                                    Toast.makeText(context, result.wallpaperChangeMessage(), Toast.LENGTH_SHORT).show()
                                } finally {
                                    applying = false
                                }
                            }
                        },
                    ) {
                        Icon(Icons.Filled.Wallpaper, contentDescription = "Apply as wallpaper", tint = Color.White)
                    }
                }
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
