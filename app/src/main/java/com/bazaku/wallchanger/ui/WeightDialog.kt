package com.bazaku.wallchanger.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bazaku.wallchanger.data.MAX_FOLDER_WEIGHT
import com.bazaku.wallchanger.data.MIN_FOLDER_WEIGHT
import com.bazaku.wallchanger.data.WatchedFolder
import com.bazaku.wallchanger.data.clampFolderWeight

@Composable
fun WeightDialog(
    folder: WatchedFolder,
    onDismiss: () -> Unit,
    onWeightChange: (Int) -> Unit,
) {
    val weight = clampFolderWeight(folder.weight)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Folder weight") },
        text = {
            Column {
                Text(
                    "Higher weight means this folder is more likely to be chosen when picking a random wallpaper. Default is 1.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { onWeightChange(clampFolderWeight(weight - 1)) },
                        enabled = weight > MIN_FOLDER_WEIGHT,
                        modifier = Modifier.semantics { contentDescription = "Decrease weight" },
                    ) {
                        Icon(Icons.Filled.Remove, contentDescription = null)
                    }
                    Text(
                        weight.toString(),
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                    IconButton(
                        onClick = { onWeightChange(clampFolderWeight(weight + 1)) },
                        enabled = weight < MAX_FOLDER_WEIGHT,
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Increase weight")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        },
        dismissButton = {
            TextButton(
                onClick = { onWeightChange(MIN_FOLDER_WEIGHT) },
                enabled = weight != MIN_FOLDER_WEIGHT,
            ) {
                Text("Reset")
            }
        },
    )
}
