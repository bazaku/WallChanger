package com.example.wallchanger.data

import android.net.Uri
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

private class FakeFolderDao : FolderDao {
    val folders = MutableStateFlow<List<WatchedFolder>>(emptyList())

    override fun observeAll(): Flow<List<WatchedFolder>> = folders

    override suspend fun getEnabled(): List<WatchedFolder> =
        folders.value.filter { it.enabled }

    override suspend fun insert(folder: WatchedFolder) {
        folders.value = folders.value.filterNot { it.uri == folder.uri } + folder
    }

    override suspend fun delete(uri: String) {
        folders.value = folders.value.filterNot { it.uri == uri }
    }

    override suspend fun setEnabled(uri: String, enabled: Boolean) {
        folders.value = folders.value.map {
            if (it.uri == uri) it.copy(enabled = enabled) else it
        }
    }

    override suspend fun setSchedule(uri: String, activeDaysMask: Int, startMinuteOfDay: Int, endMinuteOfDay: Int) {
        folders.value = folders.value.map {
            if (it.uri == uri) {
                it.copy(activeDaysMask = activeDaysMask, startMinuteOfDay = startMinuteOfDay, endMinuteOfDay = endMinuteOfDay)
            } else {
                it
            }
        }
    }

    override suspend fun setWeight(uri: String, weight: Int) {
        folders.value = folders.value.map {
            if (it.uri == uri) it.copy(weight = weight) else it
        }
    }
}

private class FakeUriPermissionManager : UriPermissionManager {
    val persisted = mutableListOf<Uri>()
    val released = mutableListOf<Uri>()

    override fun persist(uri: Uri) {
        persisted += uri
    }

    override fun release(uri: Uri) {
        released += uri
    }
}

class FolderRepositoryTest {
    private fun mockUri(value: String): Uri {
        val uri = mock(Uri::class.java)
        `when`(uri.toString()).thenReturn(value)
        return uri
    }

    @Test
    fun addFolder_persistsPermissionAndInsertsRow() = runBlocking {
        val dao = FakeFolderDao()
        val permissions = FakeUriPermissionManager()
        val repository = FolderRepository(dao, permissions)
        val uri = mockUri("content://a")

        repository.addFolder(uri, "A")

        assertEquals(listOf(uri), permissions.persisted)
        assertEquals(1, dao.getEnabled().size)
        assertEquals("A", dao.getEnabled()[0].displayName)
    }

    @Test
    fun removeFolder_releasesPermissionAndDeletesRow() = runBlocking {
        val dao = FakeFolderDao()
        val permissions = FakeUriPermissionManager()
        val repository = FolderRepository(dao, permissions)
        val uri = mockUri("content://a")
        repository.addFolder(uri, "A")

        repository.removeFolder(uri)

        assertEquals(listOf(uri), permissions.released)
        assertTrue(dao.getEnabled().isEmpty())
    }

    @Test
    fun getEnabledFolders_delegatesToDao() = runBlocking {
        val dao = FakeFolderDao()
        val permissions = FakeUriPermissionManager()
        val repository = FolderRepository(dao, permissions)
        repository.addFolder(mockUri("content://a"), "A")
        repository.setEnabled(mockUri("content://a"), false)

        val enabled = repository.getEnabledFolders()

        assertTrue(enabled.isEmpty())
    }

    @Test
    fun setWeight_updatesFolderWeight() = runBlocking {
        val dao = FakeFolderDao()
        val repository = FolderRepository(dao, FakeUriPermissionManager())
        val uri = mockUri("content://a")
        repository.addFolder(uri, "A")

        repository.setWeight(uri, 5)

        assertEquals(5, dao.getEnabled()[0].weight)
    }

    @Test
    fun setWeight_clampsBelowOneToOne() = runBlocking {
        val dao = FakeFolderDao()
        val repository = FolderRepository(dao, FakeUriPermissionManager())
        val uri = mockUri("content://a")
        repository.addFolder(uri, "A")

        repository.setWeight(uri, 0)

        assertEquals(1, dao.getEnabled()[0].weight)
    }
}
