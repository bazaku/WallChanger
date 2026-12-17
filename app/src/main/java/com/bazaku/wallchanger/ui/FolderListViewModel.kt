package com.bazaku.wallchanger.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bazaku.wallchanger.data.FolderRepository
import com.bazaku.wallchanger.data.WatchedFolder
import com.bazaku.wallchanger.data.daysMaskOf
import java.time.DayOfWeek
import com.bazaku.wallchanger.wallpaper.LastWallpaperStore
import com.bazaku.wallchanger.wallpaper.WallpaperChangeAction
import com.bazaku.wallchanger.wallpaper.WallpaperChangeResult
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FolderListViewModel(
    private val repository: FolderRepository,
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

    fun setFavorite(uri: Uri, isFavorite: Boolean) {
        viewModelScope.launch { repository.setFavorite(uri, isFavorite) }
    }

    fun replaceFolderUri(expected: WatchedFolder, picked: Uri, onResult: (Boolean) -> Unit) {
        viewModelScope.launch { onResult(repository.replaceFolderUri(expected, picked)) }
    }

    fun applyWallpaperNow(onResult: (WallpaperChangeResult) -> Unit) {
        viewModelScope.launch {
            onResult(
                WallpaperChangeAction(
                    lastWallpaperStore = lastWallpaperStore,
                    isLiveWallpaperActive = isLiveWallpaperActive,
                ).change(),
            )
        }
    }
}
