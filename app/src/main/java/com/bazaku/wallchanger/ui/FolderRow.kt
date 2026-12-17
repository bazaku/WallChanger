package com.bazaku.wallchanger.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.bazaku.wallchanger.data.WatchedFolder
import com.bazaku.wallchanger.data.activeDays
import com.bazaku.wallchanger.wallpaper.folderReadOrNull
import com.bazaku.wallchanger.wallpaper.ImageSource
import java.text.NumberFormat
import java.time.DayOfWeek
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun FolderRow(
    folder: WatchedFolder,
    imageCount: Int,
    imageSource: ImageSource,
    isCurrent: Boolean,
    onToggle: (Boolean) -> Unit,
    onFavoriteChange: (Boolean) -> Unit,
    onRemove: () -> Unit,
    onClick: () -> Unit,
    accessFailed: Boolean = false,
) {
    var showActions by remember { mutableStateOf(false) }
    val previewImageUri by produceState<Uri?>(null, folder.uri, imageSource) {
        value = withContext(Dispatchers.IO) {
            folderReadOrNull { imageSource.getCachedCoverImageEntry(Uri.parse(folder.uri))?.uri }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .then(
                if (isCurrent) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium)
                } else {
                    Modifier
                },
            )
            .clip(MaterialTheme.shapes.medium)
            .combinedClickable(
                onClick = onClick,
                onLongClick = { showActions = true },
                onLongClickLabel = "Folder options",
            ),
    ) {
        AsyncImage(
            model = previewImageUri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = folderRowImageAlignment(),
            modifier = Modifier.matchParentSize(),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.2f))
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    if (accessFailed) folder.displayName else folderRowTitle(folder, imageCount),
                )
                (if (accessFailed) "Folder unavailable. Tap to restore access." else folderRowSubtitle(folder))?.let { subtitle ->
                    Text(
                        subtitle,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            if (folder.isFavorite) {
                Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = "Favorite ${folder.displayName}",
                    )
                }
            }
            Switch(checked = folder.enabled, onCheckedChange = onToggle)
        }
        DropdownMenu(expanded = showActions, onDismissRequest = { showActions = false }) {
            DropdownMenuItem(
                text = { Text(if (folder.isFavorite) "Remove favorite" else "Add to favorites") },
                onClick = {
                    showActions = false
                    onFavoriteChange(!folder.isFavorite)
                },
            )
            DropdownMenuItem(
                text = { Text("Delete folder") },
                onClick = {
                    showActions = false
                    onRemove()
                },
            )
        }
    }
}

internal fun folderRowImageAlignment(): BiasAlignment = BiasAlignment(0f, -0.5f)

internal fun isCurrentWallpaperFolder(folderUri: String, currentFolderUri: String?): Boolean =
    currentFolderUri != null && folderUri == currentFolderUri

internal fun formatImageCount(imageCount: Int, locale: Locale = Locale.getDefault()): String =
    NumberFormat.getIntegerInstance(locale).format(imageCount)

internal fun folderRowTitle(folder: WatchedFolder, imageCount: Int): String =
    "${folder.displayName} (${formatImageCount(imageCount)})"

internal fun folderWeightLabel(folder: WatchedFolder): String? =
    folder.weight.takeIf { it > 1 }?.let { "Weight $it" }

internal fun folderRowSubtitle(folder: WatchedFolder): String? =
    listOfNotNull(scheduleSummary(folder), folderWeightLabel(folder))
        .joinToString(" · ")
        .ifEmpty { null }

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
