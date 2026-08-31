package com.example.wallchanger.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.example.wallchanger.data.WatchedFolder

@Composable
fun FolderListScreen(viewModel: FolderListViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val folders by viewModel.folders.collectAsState()

    val pickFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val displayName = DocumentFile.fromTreeUri(context, uri)?.name ?: uri.toString()
        viewModel.addFolder(uri, displayName)
    }

    Column(modifier = modifier.fillMaxSize().padding(16.dp)) {
        Button(onClick = { pickFolderLauncher.launch(null) }) {
            Text("+ Add folder")
        }
        Button(onClick = {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }) {
            Text("Enable auto wallpaper")
        }
        LazyColumn {
            items(folders, key = { it.uri }) { folder ->
                FolderRow(
                    folder = folder,
                    onToggle = { enabled -> viewModel.setEnabled(Uri.parse(folder.uri), enabled) },
                    onRemove = { viewModel.removeFolder(Uri.parse(folder.uri)) },
                )
            }
        }
    }
}

@Composable
private fun FolderRow(
    folder: WatchedFolder,
    onToggle: (Boolean) -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(folder.displayName, modifier = Modifier.padding(end = 8.dp))
        Switch(checked = folder.enabled, onCheckedChange = onToggle)
        IconButton(onClick = onRemove) {
            Icon(Icons.Filled.Delete, contentDescription = "Remove folder")
        }
    }
}
