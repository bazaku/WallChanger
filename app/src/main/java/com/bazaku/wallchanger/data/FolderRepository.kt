package com.bazaku.wallchanger.data

import android.net.Uri
import java.time.LocalDateTime
import kotlinx.coroutines.flow.Flow

interface FolderProvider {
    fun observeFolders(): Flow<List<WatchedFolder>>
    suspend fun getEnabledFolders(): List<WatchedFolder>
    suspend fun getEligibleFolders(): List<WatchedFolder>
}

class FolderRepository(
    private val dao: FolderDao,
    private val permissionManager: UriPermissionManager,
    private val cacheDao: FolderImageCacheDao,
    private val wallpaperPositionStore: WallpaperPositionStore? = null,
) : FolderProvider {
    override fun observeFolders(): Flow<List<WatchedFolder>> = dao.observeAll()

    override suspend fun getEnabledFolders(): List<WatchedFolder> = dao.getEnabled()

    override suspend fun getEligibleFolders(): List<WatchedFolder> {
        val now = LocalDateTime.now()
        val today = now.dayOfWeek
        val minuteOfDay = now.toLocalTime().toSecondOfDay() / 60
        return dao.getEnabled().filter { it.isDayActive(today) && it.isTimeActive(minuteOfDay) }
    }

    suspend fun addFolder(uri: Uri, displayName: String) {
        permissionManager.persist(uri)
        dao.insert(WatchedFolder(uri = uri.toString(), displayName = displayName, enabled = true))
    }

    suspend fun removeFolder(uri: Uri) {
        permissionManager.release(uri)
        dao.delete(uri.toString())
        cacheDao.deleteImages(uri.toString())
        cacheDao.delete(uri.toString())
        wallpaperPositionStore?.deleteFolder(uri)
    }

    suspend fun setEnabled(uri: Uri, enabled: Boolean) {
        dao.setEnabled(uri.toString(), enabled)
    }

    suspend fun setSchedule(uri: Uri, activeDaysMask: Int, startMinuteOfDay: Int, endMinuteOfDay: Int) {
        dao.setSchedule(uri.toString(), activeDaysMask, startMinuteOfDay, endMinuteOfDay)
    }

    suspend fun setWeight(uri: Uri, weight: Int) {
        dao.setWeight(uri.toString(), clampFolderWeight(weight))
    }

    suspend fun setFavorite(uri: Uri, isFavorite: Boolean) {
        dao.setFavorite(uri.toString(), isFavorite)
    }

    suspend fun replaceFolderUri(expected: WatchedFolder, picked: Uri): Boolean {
        if (!treeDocumentIdsMatch(Uri.parse(expected.uri), picked)) return false
        permissionManager.persist(picked)
        if (picked.toString() == expected.uri) return true
        dao.insert(expected.copy(uri = picked.toString()))
        dao.delete(expected.uri)
        wallpaperPositionStore?.moveFolder(Uri.parse(expected.uri), picked)
        cacheDao.moveImages(expected.uri, picked.toString())
        val cached = cacheDao.get(expected.uri)
        if (cached != null) {
            cacheDao.put(cached.copy(folderUri = picked.toString()))
            cacheDao.delete(expected.uri)
        }
        permissionManager.release(Uri.parse(expected.uri))
        return true
    }
}
