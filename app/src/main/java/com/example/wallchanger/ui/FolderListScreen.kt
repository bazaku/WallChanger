package com.example.wallchanger.ui

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.ActivityNotFoundException
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.foundation.layout.FlowRow
import com.example.wallchanger.data.activeDays
import java.time.DayOfWeek
import java.time.LocalTime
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
import com.example.wallchanger.data.AppDatabase
import com.example.wallchanger.data.WatchedFolder
import com.example.wallchanger.service.WallChangerWallpaperService
import com.example.wallchanger.wallpaper.DocumentFileImageSource
import com.example.wallchanger.wallpaper.LastWallpaperStore
import com.example.wallchanger.wallpaper.isWallChangerLiveWallpaperActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun openFolderInExternalApp(context: android.content.Context, treeUri: Uri) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(treeUri, "vnd.android.document/directory")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "No app to open this folder", Toast.LENGTH_SHORT).show()
    }
}

private fun existingWallpaperUri(context: android.content.Context, store: LastWallpaperStore): Uri? {
    val uri = store.get() ?: return null
    return uri.takeIf { DocumentFile.fromSingleUri(context, it)?.exists() == true }
}

private fun isAutoWallpaperEnabled(context: android.content.Context): Boolean =
    isWallChangerLiveWallpaperActive(context)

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

    androidx.compose.runtime.DisposableEffect(lastWallpaperStore) {
        val listener = lastWallpaperStore.registerUriChangeListener {
            backgroundUri = existingWallpaperUri(context, lastWallpaperStore)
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

    Box(
        modifier = modifier
            .background(MaterialTheme.colorScheme.background),
    ) {
        backgroundUri?.let { uri ->
            AsyncImage(
                model = uri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.5f,
                modifier = Modifier.matchParentSize(),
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
                            val message = if (success) "Wallpaper changed" else "No changed"
                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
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
                        onSetSchedule = { days, startMinute, endMinute ->
                            viewModel.setSchedule(Uri.parse(folder.uri), days, startMinute, endMinute)
                        },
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

@Composable
private fun FolderRow(
    folder: WatchedFolder,
    onToggle: (Boolean) -> Unit,
    onRemove: () -> Unit,
    onSetSchedule: (Set<DayOfWeek>, Int, Int) -> Unit,
) {
    val context = LocalContext.current
    val previewImageUri by produceState<android.net.Uri?>(initialValue = null, folder.uri) {
        value = withContext(Dispatchers.IO) {
            DocumentFileImageSource(context, AppDatabase.getInstance(context).folderImageCacheDao())
                .listImages(Uri.parse(folder.uri)).lastOrNull()
        }
    }
    var showActionsDialog by remember { mutableStateOf(false) }
    var showRemoveDialog by remember { mutableStateOf(false) }
    var showScheduleDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable { openFolderInExternalApp(context, Uri.parse(folder.uri)) },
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
            Column(modifier = Modifier.padding(end = 8.dp)) {
                Text(folder.displayName, color = Color.White)
                scheduleSummary(folder)?.let { summary ->
                    Text(
                        summary,
                        color = Color.White.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            Switch(checked = folder.enabled, onCheckedChange = onToggle)
            IconButton(onClick = { showActionsDialog = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Folder actions", tint = Color.White)
            }
        }
    }

    if (showActionsDialog) {
        AlertDialog(
            onDismissRequest = { showActionsDialog = false },
            title = { Text(folder.displayName) },
            text = {
                Column {
                    TextButton(onClick = {
                        showActionsDialog = false
                        showScheduleDialog = true
                    }) {
                        Text("Schedule")
                    }
                    TextButton(onClick = {
                        showActionsDialog = false
                        showRemoveDialog = true
                    }) {
                        Text("Remove")
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showActionsDialog = false }) {
                    Text("Close")
                }
            },
        )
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
}

@Composable
private fun ScheduleDialog(
    folder: WatchedFolder,
    onDismiss: () -> Unit,
    onSave: (Set<DayOfWeek>, Int, Int) -> Unit,
) {
    var selectedDays by remember { mutableStateOf(folder.activeDays()) }
    var startMinute by remember { mutableStateOf(folder.startMinuteOfDay) }
    var endMinute by remember { mutableStateOf(folder.endMinuteOfDay) }
    var pickingStart by remember { mutableStateOf(false) }
    var pickingEnd by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Schedule") },
        text = {
            Column {
                Text("Active days")
                FlowRow(modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)) {
                    DayOfWeek.values().forEach { day ->
                        FilterChip(
                            modifier = Modifier.padding(end = 4.dp),
                            selected = day in selectedDays,
                            onClick = {
                                selectedDays = if (day in selectedDays) {
                                    selectedDays - day
                                } else {
                                    selectedDays + day
                                }
                            },
                            label = { Text(day.name.take(3)) },
                        )
                    }
                }
                Text("Active time")
                Row(modifier = Modifier.padding(top = 8.dp)) {
                    TextButton(onClick = { pickingStart = true }) {
                        Text(minuteOfDayToLabel(startMinute))
                    }
                    Text("to")
                    TextButton(onClick = { pickingEnd = true }) {
                        Text(minuteOfDayToLabel(endMinute))
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(selectedDays, startMinute, endMinute) }) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onSave(DayOfWeek.values().toSet(), 0, 1440) }) {
                    Text("Reset")
                }
                Button(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        },
    )

    if (pickingStart) {
        TimePickerDialog(
            initialMinuteOfDay = startMinute,
            onDismiss = { pickingStart = false },
            onConfirm = { minute -> startMinute = minute; pickingStart = false },
        )
    }
    if (pickingEnd) {
        TimePickerDialog(
            initialMinuteOfDay = endMinute,
            onDismiss = { pickingEnd = false },
            onConfirm = { minute -> endMinute = minute; pickingEnd = false },
        )
    }
}

private fun minuteOfDayToLabel(minuteOfDay: Int): String =
    LocalTime.of((minuteOfDay / 60) % 24, minuteOfDay % 60).toString()

private fun scheduleSummary(folder: WatchedFolder): String? {
    val allDays = folder.activeDays().size == 7
    val allDay = folder.startMinuteOfDay == 0 && folder.endMinuteOfDay == 1440
    if (allDays && allDay) return null

    val daysLabel = if (allDays) {
        "Every day"
    } else {
        DayOfWeek.values().filter { it in folder.activeDays() }.joinToString(", ") { it.name.take(3) }
    }
    val timeLabel = if (allDay) "all day" else "${minuteOfDayToLabel(folder.startMinuteOfDay)} - ${minuteOfDayToLabel(folder.endMinuteOfDay)}"
    return "$daysLabel · $timeLabel"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimePickerDialog(
    initialMinuteOfDay: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    val state = androidx.compose.material3.rememberTimePickerState(
        initialHour = (initialMinuteOfDay / 60) % 24,
        initialMinute = initialMinuteOfDay % 60,
        is24Hour = true,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { androidx.compose.material3.TimePicker(state = state) },
        confirmButton = {
            Button(onClick = { onConfirm(state.hour * 60 + state.minute) }) {
                Text("OK")
            }
        },
        dismissButton = {
            Button(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
