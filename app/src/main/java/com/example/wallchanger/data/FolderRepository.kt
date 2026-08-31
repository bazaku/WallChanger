package com.example.wallchanger.data

import android.net.Uri
import kotlinx.coroutines.flow.Flow

interface FolderProvider {
    fun observeFolders(): Flow<List<WatchedFolder>>
    suspend fun getEnabledFolders(): List<WatchedFolder>
}

class FolderRepository(
    private val dao: FolderDao,
    private val permissionManager: UriPermissionManager,
) : FolderProvider {
    override fun observeFolders(): Flow<List<WatchedFolder>> = dao.observeAll()

    override suspend fun getEnabledFolders(): List<WatchedFolder> = dao.getEnabled()

    suspend fun addFolder(uri: Uri, displayName: String) {
        permissionManager.persist(uri)
        dao.insert(WatchedFolder(uri = uri.toString(), displayName = displayName, enabled = true))
    }

    suspend fun removeFolder(uri: Uri) {
        permissionManager.release(uri)
        dao.delete(uri.toString())
    }

    suspend fun setEnabled(uri: Uri, enabled: Boolean) {
        dao.setEnabled(uri.toString(), enabled)
    }
}
