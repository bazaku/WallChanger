package com.example.wallchanger.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.wallchanger.data.FolderRepository
import com.example.wallchanger.data.WatchedFolder
import com.example.wallchanger.data.daysMaskOf
import java.time.DayOfWeek
import com.example.wallchanger.wallpaper.LastWallpaperStore
import com.example.wallchanger.wallpaper.WallpaperChangeAction
import com.example.wallchanger.wallpaper.WallpaperUpdater
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FolderListViewModel(
    private val repository: FolderRepository,
    private val wallpaperUpdater: WallpaperUpdater,
    private val lastWallpaperStore: LastWallpaperStore,
    private val isLiveWallpaperActive: () -> Boolean,
) : ViewModel() {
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

    fun setSchedule(uri: Uri, activeDays: Set<DayOfWeek>, startMinuteOfDay: Int, endMinuteOfDay: Int) {
        viewModelScope.launch {
            repository.setSchedule(uri, daysMaskOf(activeDays), startMinuteOfDay, endMinuteOfDay)
        }
    }

    fun setWeight(uri: Uri, weight: Int) {
        viewModelScope.launch { repository.setWeight(uri, weight) }
    }

    fun replaceFolderUri(expected: WatchedFolder, picked: Uri, onResult: (Boolean) -> Unit) {
        viewModelScope.launch { onResult(repository.replaceFolderUri(expected, picked)) }
    }

    fun applyWallpaperNow(onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            onResult(
                WallpaperChangeAction(
                    wallpaperUpdater = wallpaperUpdater,
                    lastWallpaperStore = lastWallpaperStore,
                    isLiveWallpaperActive = isLiveWallpaperActive,
                ).change(),
            )
        }
    }
}
