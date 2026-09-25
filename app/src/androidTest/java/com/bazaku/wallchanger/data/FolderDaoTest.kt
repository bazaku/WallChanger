package com.bazaku.wallchanger.data

import android.net.Uri
import androidx.paging.PagingSource
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FolderDaoTest {
    private lateinit var db: AppDatabase
    private lateinit var dao: FolderDao
    private lateinit var imageDao: FolderImageCacheDao
    private lateinit var positionStore: WallpaperPositionStore

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.folderDao()
        imageDao = db.folderImageCacheDao()
        positionStore = WallpaperPositionStore(db.wallpaperPositionDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun insertAndObserveAll_returnsInsertedFolder() = runBlocking {
        dao.insert(WatchedFolder(uri = "content://a", displayName = "A", enabled = true))

        val all = dao.observeAll().first()

        assertEquals(1, all.size)
        assertEquals("content://a", all[0].uri)
    }

    @Test
    fun getEnabled_excludesDisabledFolders() = runBlocking {
        dao.insert(WatchedFolder(uri = "content://a", displayName = "A", enabled = true))
        dao.insert(WatchedFolder(uri = "content://b", displayName = "B", enabled = false))

        val enabled = dao.getEnabled()

        assertEquals(1, enabled.size)
        assertEquals("content://a", enabled[0].uri)
    }

    @Test
    fun setEnabled_togglesFlag() = runBlocking {
        dao.insert(WatchedFolder(uri = "content://a", displayName = "A", enabled = true))

        dao.setEnabled("content://a", false)

        assertEquals(0, dao.getEnabled().size)
    }

    @Test
    fun delete_removesFolder() = runBlocking {
        dao.insert(WatchedFolder(uri = "content://a", displayName = "A", enabled = true))

        dao.delete("content://a")

        assertEquals(0, dao.observeAll().first().size)
    }

    @Test
    fun insert_defaultsWeightToOne() = runBlocking {
        dao.insert(WatchedFolder(uri = "content://a", displayName = "A", enabled = true))

        assertEquals(1, dao.observeAll().first()[0].weight)
    }

    @Test
    fun setWeight_updatesWeight() = runBlocking {
        dao.insert(WatchedFolder(uri = "content://a", displayName = "A", enabled = true))

        dao.setWeight("content://a", 3)

        assertEquals(3, dao.observeAll().first()[0].weight)
    }

    @Test
    fun imageCountAndNewestImage_queriesReturnCountAndNewestEntry() = runBlocking {
        val populatedFolder = "content://folder/populated"
        val emptyFolder = "content://folder/empty"
        val older = FolderImage(populatedFolder, "content://images/older", 100L)
        val newest = FolderImage(populatedFolder, "content://images/newest", 300L)
        imageDao.putImages(
            listOf(
                older,
                FolderImage(populatedFolder, "content://images/unknown", null),
                newest,
            ),
        )

        assertEquals(3, imageDao.countImages(populatedFolder))
        assertEquals(newest, imageDao.getNewestImage(populatedFolder))
        assertEquals(0, imageDao.countImages("content://folder/without-rows"))
        assertNull(imageDao.getNewestImage("content://folder/without-rows"))
        assertEquals(0, imageDao.countImages(emptyFolder))
        assertNull(imageDao.getNewestImage(emptyFolder))
    }

    @Test
    fun pageImages_keepsSortOrderAcrossPageBoundaries() = runBlocking {
        val folder = "content://folder/paged"
        imageDao.putImages(
            listOf(
                FolderImage(folder, "content://images/old", 100L),
                FolderImage(folder, "content://images/tie-z", 300L),
                FolderImage(folder, "content://images/unknown-z", null),
                FolderImage(folder, "content://images/newest", 400L),
                FolderImage(folder, "content://images/tie-a", 300L),
                FolderImage(folder, "content://images/unknown-a", null),
                FolderImage(folder, "content://images/middle", 200L),
            ),
        )

        assertEquals(
            listOf(
                "content://images/newest",
                "content://images/tie-a",
                "content://images/tie-z",
                "content://images/middle",
                "content://images/old",
                "content://images/unknown-a",
                "content://images/unknown-z",
            ),
            readPagedUris(folder, newestFirst = true, pageSize = 2),
        )
        assertEquals(
            listOf(
                "content://images/old",
                "content://images/middle",
                "content://images/tie-a",
                "content://images/tie-z",
                "content://images/newest",
                "content://images/unknown-a",
                "content://images/unknown-z",
            ),
            readPagedUris(folder, newestFirst = false, pageSize = 3),
        )
    }

    @Test
    fun pageImages_canStartFromFullscreenItemOnLaterPage() = runBlocking {
        val folder = "content://folder/later-page"
        val rows = (0..179).map { index ->
            FolderImage(folder, "content://images/$index", index.toLong())
        }
        imageDao.putImages(rows)
        val source = imageDao.pageImages(folder, newestFirst = true)
        assertEquals(120, imageDao.getImageIndex(folder, "content://images/59", newestFirst = true))
        assertNull(imageDao.getImageIndex(folder, "content://images/missing", newestFirst = true))

        val page = source.load(
            PagingSource.LoadParams.Refresh<Int>(
                key = 120,
                loadSize = 30,
                placeholdersEnabled = true,
            ),
        ) as PagingSource.LoadResult.Page<Int, FolderImage>

        assertEquals(120, page.itemsBefore)
        assertEquals("content://images/59", page.data.first().imageUri)
        assertEquals("content://images/30", page.data.last().imageUri)
    }

    private suspend fun readPagedUris(
        folderUri: String,
        newestFirst: Boolean,
        pageSize: Int,
    ): List<String> {
        val source = imageDao.pageImages(folderUri, newestFirst)
        var page = source.load(
            PagingSource.LoadParams.Refresh<Int>(
                key = null,
                loadSize = pageSize,
                placeholdersEnabled = true,
            ),
        ) as PagingSource.LoadResult.Page<Int, FolderImage>
        val images = page.data.map(FolderImage::imageUri).toMutableList()
        while (page.nextKey != null) {
            page = source.load(
                PagingSource.LoadParams.Append(
                    key = page.nextKey!!,
                    loadSize = pageSize,
                    placeholdersEnabled = true,
                ),
            ) as PagingSource.LoadResult.Page<Int, FolderImage>
            images += page.data.map(FolderImage::imageUri)
        }
        return images
    }

    @Test
    fun newestImage_nullModificationTimesUseUriTieBreaker() = runBlocking {
        val folder = "content://folder/null-modified"
        val expected = FolderImage(folder, "content://images/z", null)
        imageDao.putImages(
            listOf(
                FolderImage(folder, "content://images/a", Long.MIN_VALUE),
                expected,
            ),
        )

        assertEquals(expected, imageDao.getNewestImage(folder))
    }

    @Test
    fun wallpaperPosition_saveClampsAndCanMigrate() = runBlocking {
        val source = android.net.Uri.parse("content://source/image")
        val destination = android.net.Uri.parse("content://destination/image")
        val destinationFolder = android.net.Uri.parse("content://destination")

        positionStore.save(source, android.net.Uri.parse("content://source"), 2f, -1f)
        positionStore.migrate(source, destination, destinationFolder)

        assertEquals(1f, positionStore.get(destination)!!.focalX)
        assertEquals(0f, positionStore.get(destination)!!.focalY)
        assertEquals(null, positionStore.get(source))
    }

    @Test
    fun wallpaperPosition_pruneRemovesOnlyMissingImagesInFolder() = runBlocking {
        val folder = Uri.parse("content://folder")
        val otherFolder = Uri.parse("content://other")
        val keep = Uri.parse("content://folder/keep")
        val remove = Uri.parse("content://folder/remove")
        val other = Uri.parse("content://other/image")
        positionStore.save(keep, folder, 0.2f, 0.3f)
        positionStore.save(remove, folder, 0.4f, 0.5f)
        positionStore.save(other, otherFolder, 0.6f, 0.7f)
        imageDao.replaceImages(
            folder.toString(),
            listOf(FolderImage(folder.toString(), keep.toString(), modifiedAtMs = null)),
        )

        positionStore.prune(folder)

        assertEquals(null, positionStore.get(remove))
        assertEquals(0.2f, positionStore.get(keep)!!.focalX)
        assertEquals(0.6f, positionStore.get(other)!!.focalX)
    }

    @Test
    fun wallpaperPosition_pruneEmptyCacheRemovesOnlyThatFoldersPositions() = runBlocking {
        val folder = Uri.parse("content://folder")
        val otherFolder = Uri.parse("content://other")
        val removed = Uri.parse("content://folder/image")
        val retained = Uri.parse("content://other/image")
        positionStore.save(removed, folder, 0.2f, 0.3f)
        positionStore.save(retained, otherFolder, 0.6f, 0.7f)

        positionStore.prune(folder)

        assertEquals(null, positionStore.get(removed))
        assertEquals(0.6f, positionStore.get(retained)!!.focalX)
    }

    @Test
    fun wallpaperPosition_pruneHandlesMoreImagesThanSqliteBindLimit() = runBlocking {
        val folder = Uri.parse("content://folder")
        val otherFolder = Uri.parse("content://other")
        val retained = Uri.parse("content://folder/image/999")
        val stale = Uri.parse("content://folder/stale")
        val other = Uri.parse("content://other/image")
        val cachedImages = (0..999).map { index ->
            FolderImage(
                folderUri = folder.toString(),
                imageUri = "content://folder/image/$index",
                modifiedAtMs = null,
            )
        }

        positionStore.save(retained, folder, 0.2f, 0.3f)
        positionStore.save(stale, folder, 0.4f, 0.5f)
        positionStore.save(other, otherFolder, 0.6f, 0.7f)
        imageDao.replaceImages(folder.toString(), cachedImages)

        positionStore.prune(folder)

        assertEquals(null, positionStore.get(stale))
        assertEquals(0.2f, positionStore.get(retained)!!.focalX)
        assertEquals(0.6f, positionStore.get(other)!!.focalX)
    }
}
