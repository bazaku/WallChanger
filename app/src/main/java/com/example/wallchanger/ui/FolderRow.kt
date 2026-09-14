package com.example.wallchanger.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.wallchanger.data.AppDatabase
import com.example.wallchanger.data.WatchedFolder
import com.example.wallchanger.data.activeDays
import com.example.wallchanger.wallpaper.DocumentFileImageSource
import com.example.wallchanger.wallpaper.ImageEntry
import java.text.NumberFormat
import java.time.DayOfWeek
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun FolderRow(
    folder: WatchedFolder,
    isCurrent: Boolean,
    onToggle: (Boolean) -> Unit,
    onRemove: () -> Unit,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val cachedImages by produceState(initialValue = emptyList<ImageEntry>(), folder.uri) {
        value = withContext(Dispatchers.IO) {
            DocumentFileImageSource(context, AppDatabase.getInstance(context).folderImageCacheDao())
                .getCachedImageEntries(Uri.parse(folder.uri))
        }
    }
    val previewImageUri = newestImageEntry(cachedImages)?.uri
    // Not rememberSwipeToDismissBoxState: it saves the dismissed value under the LazyColumn item
    // key, so an undone row would return anchored off-screen with its gestures disabled.
    val positionalThreshold = SwipeToDismissBoxDefaults.positionalThreshold
    val dismissState = remember {
        SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, positionalThreshold)
    }

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        onDismiss = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) onRemove()
        },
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
            .clip(MaterialTheme.shapes.medium),
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        MaterialTheme.colorScheme.errorContainer.copy(
                            alpha = if (previewImageUri == null) 0.1f else 0.5f,
                        ),
                    )
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                // The swipe gesture is unreachable for accessibility services, so expose removal as an action.
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction("Remove folder") {
                            onRemove()
                            true
                        },
                    )
                },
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
                Column(modifier = Modifier.padding(end = 8.dp)) {
                    Text(
                        folderRowTitle(folder, cachedImages.size),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    folderRowSubtitle(folder)?.let { subtitle ->
                        Text(
                            subtitle,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                Switch(checked = folder.enabled, onCheckedChange = onToggle)
            }
        }
    }
}

internal fun folderRowImageAlignment(): BiasAlignment = BiasAlignment(0f, -0.5f)

internal fun newestImageEntry(entries: List<ImageEntry>): ImageEntry? =
    entries.maxWithOrNull(
        compareBy<ImageEntry> { it.modifiedAtMs ?: Long.MIN_VALUE }
            .thenBy { it.uri.toString() },
    )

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
