package com.example.wallchanger.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import com.example.wallchanger.data.WallpaperPosition
import com.example.wallchanger.data.WallpaperPositionStore
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil.compose.AsyncImage
import com.example.wallchanger.wallpaper.LastWallpaperStore
import com.example.wallchanger.wallpaper.shouldApplyWallpaperDim

internal fun existingWallpaperUri(context: android.content.Context, store: LastWallpaperStore): Uri? {
    val uri = store.get() ?: return null
    return uri.takeIf { DocumentFile.fromSingleUri(context, it)?.exists() == true }
}

@Composable
internal fun WallpaperBackdrop(
    lastWallpaperStore: LastWallpaperStore,
    wallpaperPositionStore: WallpaperPositionStore,
    wallpaperAlpha: Float = 0.5f,
    wallpaperDimOpacity: Float = 0f,
    dimOnlyOnLightWallpaper: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var backgroundUri by remember { mutableStateOf(existingWallpaperUri(context, lastWallpaperStore)) }
    var backgroundPosition by remember { mutableStateOf<WallpaperPosition?>(null) }
    var wallpaperOverallLuminance by remember {
        mutableStateOf(
            backgroundUri?.let { lastWallpaperStore.getSampledLuminance(it)?.average?.toFloat() },
        )
    }

    LaunchedEffect(backgroundUri, wallpaperPositionStore) {
        backgroundPosition = null
        wallpaperOverallLuminance = backgroundUri?.let {
            lastWallpaperStore.getSampledLuminance(it)?.average?.toFloat()
        }
        backgroundUri?.let { uri ->
            wallpaperPositionStore.observe(uri).collect { position ->
                backgroundPosition = position?.clamped()
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val uri = existingWallpaperUri(context, lastWallpaperStore)
                backgroundUri = uri
                wallpaperOverallLuminance = uri?.let {
                    lastWallpaperStore.getSampledLuminance(it)?.average?.toFloat()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(lastWallpaperStore) {
        val listener = lastWallpaperStore.registerUriChangeListener {
            backgroundUri = existingWallpaperUri(context, lastWallpaperStore)
        }
        onDispose { lastWallpaperStore.unregisterUriChangeListener(listener) }
    }

    DisposableEffect(lastWallpaperStore, backgroundUri) {
        val listener = lastWallpaperStore.registerSampledLuminanceChangeListener {
            wallpaperOverallLuminance = backgroundUri?.let {
                lastWallpaperStore.getSampledLuminance(it)?.average?.toFloat()
            }
        }
        onDispose { lastWallpaperStore.unregisterSampledLuminanceChangeListener(listener) }
    }

    Box(modifier = modifier.background(MaterialTheme.colorScheme.background)) {
        backgroundUri?.let { uri ->
            AsyncImage(
                model = uri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = WallpaperPositionAlignment(
                    backgroundPosition ?: WallpaperPosition.centered(),
                ),
                alpha = wallpaperAlpha,
                modifier = Modifier.matchParentSize(),
            )
        }
        if (wallpaperDimOpacity > 0f &&
            shouldApplyWallpaperDim(dimOnlyOnLightWallpaper, wallpaperOverallLuminance)
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(Color.Black.copy(alpha = wallpaperDimOpacity.coerceIn(0f, 1f))),
            )
        }
        content()
    }
}
