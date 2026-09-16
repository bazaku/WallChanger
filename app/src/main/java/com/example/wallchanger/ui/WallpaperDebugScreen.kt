package com.example.wallchanger.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.wallchanger.data.WallpaperPosition
import com.example.wallchanger.wallpaper.LastWallpaperStore
import com.example.wallchanger.wallpaper.WallpaperColorInfo
import com.example.wallchanger.wallpaper.WallpaperDebugInfo
import com.example.wallchanger.wallpaper.WallpaperDebugInfoLoader
import com.example.wallchanger.wallpaper.WallpaperFileMetadata
import com.example.wallchanger.data.WallpaperPositionStore
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun WallpaperDebugScreen(
    lastWallpaperStore: LastWallpaperStore,
    wallpaperPositionStore: WallpaperPositionStore,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val loader = remember(context, lastWallpaperStore, wallpaperPositionStore) {
        WallpaperDebugInfoLoader(context, lastWallpaperStore, wallpaperPositionStore)
    }
    var reloadKey by remember { mutableIntStateOf(0) }
    var info by remember { mutableStateOf<WallpaperDebugInfo?>(null) }
    var error by remember { mutableStateOf<Throwable?>(null) }
    var sampledLuminanceLoading by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    LaunchedEffect(loader, reloadKey) {
        error = null
        sampledLuminanceLoading = false
        info = runCatching { loader.loadBase() }
            .onFailure { error = it }
            .getOrNull()
        val loadedInfo = info ?: return@LaunchedEffect
        if (loadedInfo.imageUri != null) {
            sampledLuminanceLoading = true
            info = loadedInfo.copy(
                sampledLuminance = loader.loadSampledLuminance(loadedInfo.imageUri),
            )
            sampledLuminanceLoading = false
        }
    }

    DisposableEffect(lastWallpaperStore) {
        val listener = lastWallpaperStore.registerUriChangeListener { reloadKey++ }
        onDispose { lastWallpaperStore.unregisterUriChangeListener(listener) }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Wallpaper debug",
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                ),
            )
        },
        containerColor = Color.Transparent,
    ) { innerPadding ->
        when {
            info == null && error == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(innerPadding)
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }

            error != null -> {
                Text(
                    text = "Unable to load wallpaper information.",
                    modifier = Modifier.padding(innerPadding).padding(16.dp),
                    color = MaterialTheme.colorScheme.error,
                )
            }

            else -> {
                WallpaperDebugContent(
                    info = info!!,
                    sampledLuminanceLoading = sampledLuminanceLoading,
                    modifier = Modifier
                        .padding(innerPadding)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun WallpaperDebugContent(
    info: WallpaperDebugInfo,
    sampledLuminanceLoading: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DebugSection(title = "Wallpaper colors") {
            if (info.colors.isEmpty()) {
                DebugValueRow("Colors", "Unavailable")
            } else {
                info.colors.forEach { color -> WallpaperColorRow(color) }
            }
        }

        HorizontalDivider()

        DebugSection(title = "Service-sampled pixel luminance") {
            val luminance = info.sampledLuminance
            if (luminance == null) {
                DebugValueRow("Image", if (sampledLuminanceLoading) "Calculating…" else "Unavailable")
            } else {
                DebugValueRow(
                    "Average relative luminance",
                    formatLuminance(luminance.average),
                )
                DebugValueRow(
                    "Decoded sample",
                    "${luminance.sampledWidth} × ${luminance.sampledHeight} " +
                        "(${luminance.sampledPixelCount} pixels)",
                )
            }
        }

        HorizontalDivider()

        DebugSection(title = "Source") {
            DebugValueRow("Image URI", info.imageUri ?: "Unavailable")
            DebugValueRow("Folder URI", info.folderUri ?: "Unavailable")
        }

        HorizontalDivider()

        DebugSection(title = "Custom position") {
            DebugValueRow("Focal point", formatPosition(info.position))
        }

        HorizontalDivider()

        DebugSection(title = "File metadata") {
            FileMetadataContent(info.fileMetadata)
        }
    }
}

@Composable
private fun WallpaperColorRow(color: WallpaperColorInfo) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 64.dp, height = 40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(color.argb))
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outline,
                    shape = RoundedCornerShape(8.dp),
                ),
        )
        Column {
            Text(
                text = color.label,
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = "${formatArgb(color.argb)} · luminance ${"%.3f".format(Locale.US, color.luminance)}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun DebugSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
        )
        content()
    }
}

@Composable
private fun DebugValueRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            modifier = Modifier.weight(0.35f),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            modifier = Modifier.weight(0.65f),
        )
    }
}

@Composable
private fun FileMetadataContent(metadata: WallpaperFileMetadata?) {
    if (metadata == null) {
        DebugValueRow("Metadata", "Unavailable")
        return
    }
    DebugValueRow("Name", metadata.displayName ?: "Unavailable")
    DebugValueRow("MIME type", metadata.mimeType ?: "Unavailable")
    DebugValueRow("Size", metadata.sizeBytes?.let(::formatFileSize) ?: "Unavailable")
    DebugValueRow("Modified", metadata.lastModifiedMs?.let(::formatTimestamp) ?: "Unavailable")
    DebugValueRow(
        "Dimensions",
        if (metadata.width != null && metadata.height != null) {
            "${metadata.width} × ${metadata.height}"
        } else {
            "Unavailable"
        },
    )
}

private fun formatPosition(position: WallpaperPosition?): String = position?.clamped()?.let {
    "X ${"%.1f".format(Locale.US, it.focalX * 100)}%, Y ${"%.1f".format(Locale.US, it.focalY * 100)}%"
} ?: "Default (centered)"

private fun formatArgb(argb: Int): String = "#%08X".format(Locale.US, argb)

private fun formatLuminance(luminance: Double): String =
    "%.3f (0 = black, 1 = white)".format(Locale.US, luminance)

private fun formatFileSize(bytes: Long): String = "$bytes bytes"

private fun formatTimestamp(timestampMs: Long): String =
    DateFormat.getDateTimeInstance().format(Date(timestampMs))
