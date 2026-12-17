package com.bazaku.wallchanger.data

import android.database.Cursor
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppDatabaseMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun migrate1To2_preservesFolderAndAddsScheduleDefaults() {
        val databaseName = "migration-1-2"
        createDatabase(databaseName, 1) { db ->
            db.execSQL(
                "INSERT INTO watched_folders (uri, displayName, enabled) VALUES (?, ?, ?)",
                arrayOf<Any?>("content://folder", "Pictures", 1),
            )
        }

        val db = helper.runMigrationsAndValidate(
            databaseName,
            2,
            true,
            AppDatabase.ALL_MIGRATIONS[0],
        )

        db.query("SELECT * FROM watched_folders").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("content://folder", cursor.string("uri"))
            assertEquals("Pictures", cursor.string("displayName"))
            assertEquals(1, cursor.int("enabled"))
            assertEquals(ALL_DAYS_MASK, cursor.int("activeDaysMask"))
            assertEquals(0, cursor.int("startMinuteOfDay"))
            assertEquals(1440, cursor.int("endMinuteOfDay"))
        }
        db.close()
    }

    @Test
    fun migrate2To3_preservesFolderAndCreatesImageCache() {
        val databaseName = "migration-2-3"
        createDatabase(databaseName, 2) { db ->
            insertFolderV2(db)
        }

        val db = helper.runMigrationsAndValidate(
            databaseName,
            3,
            true,
            AppDatabase.ALL_MIGRATIONS[1],
        )

        assertFolderV2(db)
        db.execSQL(
            "INSERT INTO folder_image_cache " +
                "(folderUri, imageUris, cachedAtMs) VALUES (?, ?, ?)",
            arrayOf<Any?>("content://folder", "content://folder/image", 1234L),
        )
        db.query("SELECT * FROM folder_image_cache").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("content://folder", cursor.string("folderUri"))
            assertEquals("content://folder/image", cursor.string("imageUris"))
            assertEquals(1234L, cursor.long("cachedAtMs"))
        }
        db.close()
    }

    @Test
    fun migrate3To4_preservesFolderAndCacheAndAddsDefaultWeight() {
        val databaseName = "migration-3-4"
        createDatabase(databaseName, 3) { db ->
            insertFolderV2(db)
            db.execSQL(
                "INSERT INTO folder_image_cache " +
                    "(folderUri, imageUris, cachedAtMs) VALUES (?, ?, ?)",
                arrayOf<Any?>("content://folder", "content://folder/image", 1234L),
            )
        }

        val db = helper.runMigrationsAndValidate(
            databaseName,
            4,
            true,
            AppDatabase.ALL_MIGRATIONS[2],
        )

        assertFolderV2(db)
        db.query("SELECT weight FROM watched_folders").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1, cursor.int("weight"))
        }
        assertCache(db, imageModifiedAtMs = null)
        db.close()
    }

    @Test
    fun migrate4To5_preservesWeightAndCacheAndAddsModifiedTimestamp() {
        val databaseName = "migration-4-5"
        createDatabase(databaseName, 4) { db ->
            db.execSQL(
                "INSERT INTO watched_folders " +
                    "(uri, displayName, enabled, activeDaysMask, startMinuteOfDay, " +
                    "endMinuteOfDay, weight) VALUES (?, ?, ?, ?, ?, ?, ?)",
                arrayOf<Any?>("content://folder", "Pictures", 1, 42, 60, 120, 7),
            )
            db.execSQL(
                "INSERT INTO folder_image_cache " +
                    "(folderUri, imageUris, cachedAtMs) VALUES (?, ?, ?)",
                arrayOf<Any?>("content://folder", "content://folder/image", 1234L),
            )
        }

        val db = helper.runMigrationsAndValidate(
            databaseName,
            5,
            true,
            AppDatabase.ALL_MIGRATIONS[3],
        )

        assertEquals(7, db.query("SELECT weight FROM watched_folders").use { it.moveToFirst(); it.int("weight") })
        assertCache(db, imageModifiedAtMs = "")
        db.close()
    }

    @Test
    fun migrate5To6_preservesFolderAndCacheAndCreatesPositionIndex() {
        val databaseName = "migration-5-6"
        createDatabase(databaseName, 5) { db ->
            db.execSQL(
                "INSERT INTO watched_folders " +
                    "(uri, displayName, enabled, activeDaysMask, startMinuteOfDay, " +
                    "endMinuteOfDay, weight) VALUES (?, ?, ?, ?, ?, ?, ?)",
                arrayOf<Any?>("content://folder", "Pictures", 1, 42, 60, 120, 7),
            )
            db.execSQL(
                "INSERT INTO folder_image_cache " +
                    "(folderUri, imageUris, cachedAtMs, imageModifiedAtMs) " +
                    "VALUES (?, ?, ?, ?)",
                arrayOf<Any?>("content://folder", "content://folder/image", 1234L, "4567"),
            )
        }

        val db = helper.runMigrationsAndValidate(
            databaseName,
            6,
            true,
            AppDatabase.ALL_MIGRATIONS[4],
        )

        assertEquals(7, db.query("SELECT weight FROM watched_folders").use { it.moveToFirst(); it.int("weight") })
        assertCache(db, imageModifiedAtMs = "4567")
        db.execSQL(
            "INSERT INTO wallpaper_positions (imageUri, folderUri, focalX, focalY) " +
                "VALUES (?, ?, ?, ?)",
            arrayOf<Any?>("content://folder/image", "content://folder", 0.25f, 0.75f),
        )
        db.query("SELECT focalX, focalY FROM wallpaper_positions").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0.25f, cursor.float("focalX"))
            assertEquals(0.75f, cursor.float("focalY"))
        }
        db.query(
            "SELECT name FROM sqlite_master WHERE type = 'index' " +
                "AND name = 'index_wallpaper_positions_folderUri'",
        ).use { cursor -> assertTrue(cursor.moveToFirst()) }
        db.close()
    }

    @Test
    fun migrate6To7_normalizesImagesAndPreservesCacheMetadata() {
        val databaseName = "migration-6-7"
        createDatabase(databaseName, 6) { db ->
            db.execSQL(
                "INSERT INTO watched_folders " +
                    "(uri, displayName, enabled, activeDaysMask, startMinuteOfDay, " +
                    "endMinuteOfDay, weight) VALUES (?, ?, ?, ?, ?, ?, ?)",
                arrayOf<Any?>("content://folder", "Pictures", 1, 127, 0, 1440, 1),
            )
            db.execSQL(
                "INSERT INTO folder_image_cache " +
                    "(folderUri, imageUris, cachedAtMs, imageModifiedAtMs) VALUES (?, ?, ?, ?)",
                arrayOf<Any?>(
                    "content://folder",
                    "content://folder/first\ncontent://folder/second",
                    9876L,
                    "100\n-1",
                ),
            )
            db.execSQL(
                "INSERT INTO folder_image_cache " +
                    "(folderUri, imageUris, cachedAtMs, imageModifiedAtMs) VALUES (?, ?, ?, ?)",
                arrayOf<Any?>("content://empty", "", 1234L, ""),
            )
        }

        val db = helper.runMigrationsAndValidate(
            databaseName,
            7,
            true,
            AppDatabase.ALL_MIGRATIONS[5],
        )

        db.query(
            "SELECT folderUri, cachedAtMs, imageMetadataComplete " +
                "FROM folder_image_cache ORDER BY folderUri",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("content://empty", cursor.string("folderUri"))
            assertEquals(1234L, cursor.long("cachedAtMs"))
            assertEquals(1, cursor.int("imageMetadataComplete"))
            assertTrue(cursor.moveToNext())
            assertEquals("content://folder", cursor.string("folderUri"))
            assertEquals(9876L, cursor.long("cachedAtMs"))
            assertEquals(1, cursor.int("imageMetadataComplete"))
        }
        db.query(
            "SELECT imageUri, modifiedAtMs FROM folder_images " +
                "WHERE folderUri = ? ORDER BY rowid",
            arrayOf("content://folder"),
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("content://folder/first", cursor.string("imageUri"))
            assertEquals(100L, cursor.long("modifiedAtMs"))
            assertTrue(cursor.moveToNext())
            assertEquals("content://folder/second", cursor.string("imageUri"))
            assertTrue(cursor.isNull(cursor.getColumnIndexOrThrow("modifiedAtMs")))
        }
        db.query("PRAGMA table_info(folder_image_cache)").use { cursor ->
            val names = buildList {
                while (cursor.moveToNext()) add(cursor.string("name"))
            }
            assertTrue("imageUris" !in names)
            assertTrue("imageModifiedAtMs" !in names)
        }
        db.close()
    }

    @Test
    fun migrate7To8_preservesFoldersAndDefaultsFavoriteToFalse() {
        val databaseName = "migration-7-8"
        createDatabase(databaseName, 7) { db ->
            db.execSQL(
                "INSERT INTO watched_folders " +
                    "(uri, displayName, enabled, activeDaysMask, startMinuteOfDay, " +
                    "endMinuteOfDay, weight) VALUES (?, ?, ?, ?, ?, ?, ?)",
                arrayOf<Any?>("content://folder", "Pictures", 1, 127, 0, 1440, 3),
            )
        }

        val db = helper.runMigrationsAndValidate(databaseName, 8, true, AppDatabase.ALL_MIGRATIONS[6])
        db.query("SELECT displayName, weight, isFavorite FROM watched_folders").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Pictures", cursor.string("displayName"))
            assertEquals(3, cursor.int("weight"))
            assertEquals(0, cursor.int("isFavorite"))
        }
        db.close()
    }

    @Test
    fun migrate8To9_preservesFocalPointAndDefaultsToUntransformed() {
        val databaseName = "migration-8-9"
        createDatabase(databaseName, 8) { db ->
            db.execSQL(
                "INSERT INTO wallpaper_positions (imageUri, folderUri, focalX, focalY) VALUES (?, ?, ?, ?)",
                arrayOf<Any?>("content://folder/image", "content://folder", 0.25f, 0.75f),
            )
        }

        val db = helper.runMigrationsAndValidate(databaseName, 9, true, AppDatabase.ALL_MIGRATIONS.last())
        db.query("SELECT focalX, focalY, zoom, rotationDegrees FROM wallpaper_positions").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0.25f, cursor.float("focalX"))
            assertEquals(0.75f, cursor.float("focalY"))
            assertEquals(1f, cursor.float("zoom"))
            assertEquals(0f, cursor.float("rotationDegrees"))
        }
        db.close()
    }

    private fun createDatabase(
        name: String,
        version: Int,
        seed: (SupportSQLiteDatabase) -> Unit,
    ) {
        helper.createDatabase(name, version).also { db ->
            seed(db)
            db.close()
        }
    }

    private fun insertFolderV2(db: SupportSQLiteDatabase) {
        db.execSQL(
            "INSERT INTO watched_folders " +
                "(uri, displayName, enabled, activeDaysMask, startMinuteOfDay, " +
                "endMinuteOfDay) VALUES (?, ?, ?, ?, ?, ?)",
            arrayOf<Any?>("content://folder", "Pictures", 1, 42, 60, 120),
        )
    }

    private fun assertFolderV2(db: SupportSQLiteDatabase) {
        db.query("SELECT * FROM watched_folders").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("content://folder", cursor.string("uri"))
            assertEquals("Pictures", cursor.string("displayName"))
            assertEquals(42, cursor.int("activeDaysMask"))
            assertEquals(60, cursor.int("startMinuteOfDay"))
            assertEquals(120, cursor.int("endMinuteOfDay"))
        }
    }

    private fun assertCache(db: SupportSQLiteDatabase, imageModifiedAtMs: String?) {
        db.query("SELECT * FROM folder_image_cache").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("content://folder", cursor.string("folderUri"))
            assertEquals("content://folder/image", cursor.string("imageUris"))
            assertEquals(1234L, cursor.long("cachedAtMs"))
            if (imageModifiedAtMs != null) {
                assertEquals(imageModifiedAtMs, cursor.string("imageModifiedAtMs"))
            }
        }
    }

    private fun Cursor.string(column: String): String = getString(getColumnIndexOrThrow(column))

    private fun Cursor.int(column: String): Int = getInt(getColumnIndexOrThrow(column))

    private fun Cursor.long(column: String): Long = getLong(getColumnIndexOrThrow(column))

    private fun Cursor.float(column: String): Float = getFloat(getColumnIndexOrThrow(column))
}
