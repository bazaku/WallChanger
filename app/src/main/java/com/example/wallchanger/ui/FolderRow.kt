package com.example.wallchanger.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.wallchanger.data.AppDatabase
import com.example.wallchanger.data.WatchedFolder
import com.example.wallchanger.data.activeDays
import com.example.wallchanger.wallpaper.DocumentFileImageSource
import java.time.DayOfWeek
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

@Composable
fun FolderRow(
    folder: WatchedFolder,
    onToggle: (Boolean) -> Unit,
    onRemove: () -> Unit,
    onSetSchedule: (Set<DayOfWeek>, Int, Int) -> Unit,
) {
    val context = LocalContext.current
    val previewImageUri by produceState<Uri?>(initialValue = null, folder.uri) {
        value = withContext(Dispatchers.IO) {
            DocumentFileImageSource(context, AppDatabase.getInstance(context).folderImageCacheDao())
                .getCachedImages(Uri.parse(folder.uri)).lastOrNull()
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

internal fun scheduleSummary(folder: WatchedFolder): String? {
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
