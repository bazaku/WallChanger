package com.bazaku.wallchanger.data

import android.net.Uri
import androidx.paging.PagingSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner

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

    override suspend fun setFavorite(uri: String, isFavorite: Boolean) {
        folders.value = folders.value.map {
            if (it.uri == uri) it.copy(isFavorite = isFavorite) else it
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

private class FakeFolderImageCacheDao : FolderImageCacheDao {
    val store = mutableMapOf<String, FolderImageCache>()

    override suspend fun get(folderUri: String): FolderImageCache? = store[folderUri]

    override suspend fun put(cache: FolderImageCache) {
        store[cache.folderUri] = cache
    }

    override suspend fun getImages(folderUri: String): List<FolderImage> = emptyList()
    override suspend fun getImageIndex(folderUri: String, imageUri: String, newestFirst: Boolean): Int? = null
    override fun pageImages(folderUri: String, newestFirst: Boolean): PagingSource<Int, FolderImage> =
        error("Paging is not used by FolderRepositoryTest")
    override suspend fun countImages(folderUri: String): Int = 0
    override suspend fun getNewestImage(folderUri: String): FolderImage? = null
    override suspend fun hasImages(folderUri: String): Boolean = false
    override suspend fun pickRandomImage(folderUri: String): String? = null
    override suspend fun putImages(images: List<FolderImage>) = Unit
    override suspend fun deleteImages(folderUri: String) = Unit
    override suspend fun deleteImages(folderUri: String, imageUris: List<String>) = Unit
    override suspend fun moveImagesInternal(sourceFolderUri: String, destinationFolderUri: String) = Unit

    override suspend fun delete(folderUri: String) {
        store.remove(folderUri)
    }
}

@RunWith(RobolectricTestRunner::class)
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
        val repository = FolderRepository(dao, permissions, FakeFolderImageCacheDao())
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
        val repository = FolderRepository(dao, permissions, FakeFolderImageCacheDao())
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
        val repository = FolderRepository(dao, permissions, FakeFolderImageCacheDao())
        repository.addFolder(mockUri("content://a"), "A")
        repository.setEnabled(mockUri("content://a"), false)

        val enabled = repository.getEnabledFolders()

        assertTrue(enabled.isEmpty())
    }

    @Test
    fun setWeight_updatesFolderWeight() = runBlocking {
        val dao = FakeFolderDao()
        val repository = FolderRepository(dao, FakeUriPermissionManager(), FakeFolderImageCacheDao())
        val uri = mockUri("content://a")
        repository.addFolder(uri, "A")

        repository.setWeight(uri, 5)

        assertEquals(5, dao.getEnabled()[0].weight)
    }

    @Test
    fun setWeight_clampsBelowOneToOne() = runBlocking {
        val dao = FakeFolderDao()
        val repository = FolderRepository(dao, FakeUriPermissionManager(), FakeFolderImageCacheDao())
        val uri = mockUri("content://a")
        repository.addFolder(uri, "A")

        repository.setWeight(uri, 0)

        assertEquals(1, dao.getEnabled()[0].weight)
    }

    @Test
    fun replaceFolderUri_mismatch_preservesOtherWatchedFoldersGrant() = runBlocking {
        val dao = FakeFolderDao()
        val cache = FakeFolderImageCacheDao()
        val permissions = FakeUriPermissionManager()
        val repository = FolderRepository(dao, permissions, cache)
        val old = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3APics")
        repository.addFolder(old, "Pics")
        val picked = Uri.parse("content://other.provider/tree/primary%3APics")
        repository.addFolder(picked, "Other")

        val matched = repository.replaceFolderUri(
            WatchedFolder(uri = old.toString(), displayName = "Pics", enabled = true),
            picked,
        )

        assertFalse(matched)
        assertEquals(setOf(old.toString(), picked.toString()), dao.folders.value.map { it.uri }.toSet())
        assertEquals(listOf(old, picked), permissions.persisted)
        assertTrue(permissions.released.isEmpty())
    }

    @Test
    fun replaceFolderUri_sameUri_returnsTrueAndKeepsRow() = runBlocking {
        val dao = FakeFolderDao()
        val cache = FakeFolderImageCacheDao()
        val permissions = FakeUriPermissionManager()
        val repository = FolderRepository(dao, permissions, cache)
        val uri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3APics")
        repository.addFolder(uri, "Pics")
        repository.setEnabled(uri, false)
        repository.setWeight(uri, 5)

        val matched = repository.replaceFolderUri(dao.folders.value.single(), uri)

        assertTrue(matched)
        assertEquals(1, dao.folders.value.size)
        assertEquals(false, dao.folders.value[0].enabled)
        assertEquals(5, dao.folders.value[0].weight)
    }
}
