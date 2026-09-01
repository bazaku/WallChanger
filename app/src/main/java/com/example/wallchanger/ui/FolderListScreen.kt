package com.example.wallchanger.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil.compose.AsyncImage
import com.example.wallchanger.data.WatchedFolder
import com.example.wallchanger.service.WallpaperChangerAccessibilityService
import com.example.wallchanger.wallpaper.DocumentFileImageSource
import com.example.wallchanger.wallpaper.LastWallpaperStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun existingWallpaperUri(context: android.content.Context, store: LastWallpaperStore): Uri? {
    val uri = store.get() ?: return null
    return uri.takeIf { DocumentFile.fromSingleUri(context, it)?.exists() == true }
}

private fun isAutoWallpaperEnabled(context: android.content.Context): Boolean {
    val enabledServices = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
    ) ?: return false
    val serviceName = "${context.packageName}/${WallpaperChangerAccessibilityService::class.java.name}"
    return enabledServices.split(':').any { it.equals(serviceName, ignoreCase = true) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderListScreen(
    viewModel: FolderListViewModel,
    lastWallpaperStore: LastWallpaperStore,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val folders by viewModel.folders.collectAsState()
    var autoWallpaperEnabled by remember { mutableStateOf(isAutoWallpaperEnabled(context)) }
    var showEnableDialog by remember { mutableStateOf(false) }
    var backgroundUri by remember { mutableStateOf(existingWallpaperUri(context, lastWallpaperStore)) }

    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                autoWallpaperEnabled = isAutoWallpaperEnabled(context)
                backgroundUri = existingWallpaperUri(context, lastWallpaperStore)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val pickFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val displayName = DocumentFile.fromTreeUri(context, uri)?.name ?: uri.toString()
        viewModel.addFolder(uri, displayName)
    }

    Box(modifier = modifier) {
        backgroundUri?.let { uri ->
            AsyncImage(
                model = uri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.5f)),
            )
        }
        Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("Wall Changer") },
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                ),
                actions = {
                    IconButton(onClick = {
                        viewModel.applyWallpaperNow { success ->
                            val message = if (success) "Wallpaper changed" else "No image available"
                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                            if (success) backgroundUri = existingWallpaperUri(context, lastWallpaperStore)
                        }
                    }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Change wallpaper now")
                    }
                    IconButton(onClick = { pickFolderLauncher.launch(null) }) {
                        Icon(Icons.Filled.Add, contentDescription = "Add folder")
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
                items(folders.sortedBy { it.displayName }, key = { it.uri }) { folder ->
                    FolderRow(
                        folder = folder,
                        onToggle = { enabled -> viewModel.setEnabled(Uri.parse(folder.uri), enabled) },
                        onRemove = { viewModel.removeFolder(Uri.parse(folder.uri)) },
                    )
                }
            }
        }
    }
    }

    if (showEnableDialog) {
        AlertDialog(
            onDismissRequest = { showEnableDialog = false },
            title = { Text("Turn on auto wallpaper") },
            text = {
                Text(
                    "You'll be taken to Accessibility settings. There, tap \"WallChanger\", " +
                        "then turn on the toggle and confirm.",
                )
            },
            confirmButton = {
                Button(onClick = {
                    showEnableDialog = false
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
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

@Composable
private fun FolderRow(
    folder: WatchedFolder,
    onToggle: (Boolean) -> Unit,
    onRemove: () -> Unit,
) {
    val context = LocalContext.current
    val previewImageUri by produceState<android.net.Uri?>(initialValue = null, folder.uri) {
        value = withContext(Dispatchers.IO) {
            DocumentFileImageSource(context).listImages(Uri.parse(folder.uri)).lastOrNull()
        }
    }
    var showRemoveDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(MaterialTheme.shapes.medium),
    ) {
        AsyncImage(
            model = previewImageUri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.35f))
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                folder.displayName,
                color = Color.White,
                modifier = Modifier.padding(end = 8.dp),
            )
            Spacer(modifier = Modifier.weight(1f))
            Switch(checked = folder.enabled, onCheckedChange = onToggle)
            IconButton(onClick = { showRemoveDialog = true }) {
                Icon(Icons.Filled.Delete, contentDescription = "Remove folder", tint = Color.White)
            }
        }
    }

    if (showRemoveDialog) {
        AlertDialog(
            onDismissRequest = { showRemoveDialog = false },
            title = { Text("Remove folder") },
            text = { Text("Remove \"${folder.displayName}\" from watched folders?") },
            confirmButton = {
                Button(onClick = {
                    showRemoveDialog = false
                    onRemove()
                }) {
                    Text("Remove")
                }
            },
            dismissButton = {
                Button(onClick = { showRemoveDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}
