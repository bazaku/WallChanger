package com.example.wallchanger.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FolderDaoTest {
    private lateinit var db: AppDatabase
    private lateinit var dao: FolderDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.folderDao()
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
}
