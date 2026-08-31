package com.example.wallchanger.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.wallchanger.data.FolderRepository
import com.example.wallchanger.data.WatchedFolder
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FolderListViewModel(private val repository: FolderRepository) : ViewModel() {
    val folders: StateFlow<List<WatchedFolder>> = repository.observeFolders()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun addFolder(uri: Uri, displayName: String) {
        viewModelScope.launch { repository.addFolder(uri, displayName) }
    }

    fun removeFolder(uri: Uri) {
        viewModelScope.launch { repository.removeFolder(uri) }
    }

    fun setEnabled(uri: Uri, enabled: Boolean) {
        viewModelScope.launch { repository.setEnabled(uri, enabled) }
    }
}
