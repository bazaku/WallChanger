package com.bazaku.wallchanger.ui

import android.net.Uri
import androidx.paging.PagingSource
import com.bazaku.wallchanger.data.FolderDao
import com.bazaku.wallchanger.data.FolderImageCache
import com.bazaku.wallchanger.data.FolderImageCacheDao
import com.bazaku.wallchanger.data.FolderImage
import com.bazaku.wallchanger.data.FolderRepository
import com.bazaku.wallchanger.data.UriPermissionManager
import com.bazaku.wallchanger.data.WatchedFolder
import com.bazaku.wallchanger.wallpaper.LastWallpaperStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

private class FakeFolderDao : FolderDao {
    val folders = MutableStateFlow<List<WatchedFolder>>(emptyList())
    override fun observeAll(): Flow<List<WatchedFolder>> = folders
    override suspend fun getEnabled(): List<WatchedFolder> = folders.value.filter { it.enabled }
    override suspend fun insert(folder: WatchedFolder) {
        folders.value = folders.value.filterNot { it.uri == folder.uri } + folder
    }
    override suspend fun delete(uri: String) {
        folders.value = folders.value.filterNot { it.uri == uri }
    }
    override suspend fun setEnabled(uri: String, enabled: Boolean) {
        folders.value = folders.value.map { if (it.uri == uri) it.copy(enabled = enabled) else it }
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

private class NoOpPermissionManager : UriPermissionManager {
    override fun persist(uri: Uri) = Unit
    override fun release(uri: Uri) = Unit
}

private class NoOpCacheDao : FolderImageCacheDao {
    override suspend fun get(folderUri: String) = null
    override suspend fun put(cache: FolderImageCache) = Unit
    override suspend fun getImages(folderUri: String): List<FolderImage> = emptyList()
    override suspend fun getImageIndex(folderUri: String, imageUri: String, newestFirst: Boolean): Int? = null
    override fun pageImages(folderUri: String, newestFirst: Boolean): PagingSource<Int, FolderImage> =
        error("Paging is not used by FolderListViewModelTest")
    override suspend fun countImages(folderUri: String): Int = 0
    override suspend fun getNewestImage(folderUri: String): FolderImage? = null
    override suspend fun hasImages(folderUri: String): Boolean = false
    override suspend fun pickRandomImage(folderUri: String): String? = null
    override suspend fun putImages(images: List<FolderImage>) = Unit
    override suspend fun deleteImages(folderUri: String) = Unit
    override suspend fun deleteImages(folderUri: String, imageUris: List<String>) = Unit
    override suspend fun moveImagesInternal(sourceFolderUri: String, destinationFolderUri: String) = Unit
    override suspend fun delete(folderUri: String) = Unit
}

@OptIn(ExperimentalCoroutinesApi::class)
class FolderListViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun mockUri(value: String): Uri {
        val uri = mock(Uri::class.java)
        `when`(uri.toString()).thenReturn(value)
        return uri
    }

    @Test
    fun addFolder_appearsInFoldersState() = runTest {
        val repository = FolderRepository(FakeFolderDao(), NoOpPermissionManager(), NoOpCacheDao())
        val lastWallpaperStore = mock(LastWallpaperStore::class.java)
        val viewModel = FolderListViewModel(repository, lastWallpaperStore) { false }

        viewModel.addFolder(mockUri("content://a"), "A")
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, viewModel.folders.value.size)
        assertEquals("A", viewModel.folders.value[0].displayName)
    }

    @Test
    fun removeFolder_disappearsFromFoldersState() = runTest {
        val repository = FolderRepository(FakeFolderDao(), NoOpPermissionManager(), NoOpCacheDao())
        val lastWallpaperStore = mock(LastWallpaperStore::class.java)
        val viewModel = FolderListViewModel(repository, lastWallpaperStore) { false }
        val uri = mockUri("content://a")
        viewModel.addFolder(uri, "A")
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.removeFolder(uri)
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(viewModel.folders.value.isEmpty())
    }

    @Test
    fun setEnabled_updatesFolderState() = runTest {
        val repository = FolderRepository(FakeFolderDao(), NoOpPermissionManager(), NoOpCacheDao())
        val lastWallpaperStore = mock(LastWallpaperStore::class.java)
        val viewModel = FolderListViewModel(repository, lastWallpaperStore) { false }
        val uri = mockUri("content://a")
        viewModel.addFolder(uri, "A")
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.setEnabled(uri, false)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(false, viewModel.folders.value[0].enabled)
    }

    @Test
    fun setWeight_updatesFolderState() = runTest {
        val repository = FolderRepository(FakeFolderDao(), NoOpPermissionManager(), NoOpCacheDao())
        val lastWallpaperStore = mock(LastWallpaperStore::class.java)
        val viewModel = FolderListViewModel(repository, lastWallpaperStore) { false }
        val uri = mockUri("content://a")
        viewModel.addFolder(uri, "A")
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.setWeight(uri, 4)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(4, viewModel.folders.value[0].weight)
    }
}
