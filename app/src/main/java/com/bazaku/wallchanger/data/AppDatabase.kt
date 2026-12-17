package com.bazaku.wallchanger.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Schema version 1 was the first released on-device database format.
 *
 * Every version from 1 through the current version 9 has an explicit upgrade
 * migration. Unsupported upgrades are allowed to fail rather than deleting
 * user folders, image caches, or saved wallpaper positions.
 */
@Database(
    entities = [WatchedFolder::class, FolderImageCache::class, FolderImage::class, WallpaperPosition::class],
    version = 9,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun folderDao(): FolderDao
    abstract fun folderImageCacheDao(): FolderImageCacheDao
    abstract fun wallpaperPositionDao(): WallpaperPositionDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `watched_folders` ADD COLUMN `activeDaysMask` INTEGER NOT NULL DEFAULT 127",
                )
                db.execSQL(
                    "ALTER TABLE `watched_folders` ADD COLUMN `startMinuteOfDay` INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "ALTER TABLE `watched_folders` ADD COLUMN `endMinuteOfDay` INTEGER NOT NULL DEFAULT 1440",
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `folder_image_cache` (" +
                        "`folderUri` TEXT NOT NULL, `imageUris` TEXT NOT NULL, " +
                        "`cachedAtMs` INTEGER NOT NULL, PRIMARY KEY(`folderUri`))",
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `watched_folders` ADD COLUMN `weight` INTEGER NOT NULL DEFAULT 1",
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `folder_image_cache` ADD COLUMN `imageModifiedAtMs` TEXT NOT NULL DEFAULT ''",
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `wallpaper_positions` (" +
                        "`imageUri` TEXT NOT NULL, `folderUri` TEXT NOT NULL, " +
                        "`focalX` REAL NOT NULL, `focalY` REAL NOT NULL, " +
                        "PRIMARY KEY(`imageUri`))",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_wallpaper_positions_folderUri` " +
                        "ON `wallpaper_positions` (`folderUri`)",
                )
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `folder_images` (" +
                        "`folderUri` TEXT NOT NULL, `imageUri` TEXT NOT NULL, " +
                        "`modifiedAtMs` INTEGER, PRIMARY KEY(`folderUri`, `imageUri`))",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_folder_images_folderUri` " +
                        "ON `folder_images` (`folderUri`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_folder_images_imageUri` " +
                        "ON `folder_images` (`imageUri`)",
                )

                db.query(
                    "SELECT folderUri, imageUris, cachedAtMs, imageModifiedAtMs " +
                        "FROM folder_image_cache",
                ).use { cursor ->
                    val folderIndex = cursor.getColumnIndexOrThrow("folderUri")
                    val imagesIndex = cursor.getColumnIndexOrThrow("imageUris")
                    val modifiedIndex = cursor.getColumnIndexOrThrow("imageModifiedAtMs")
                    while (cursor.moveToNext()) {
                        val folderUri = cursor.getString(folderIndex)
                        val imageUris = cursor.getString(imagesIndex)
                        val modifiedAt = cursor.getString(modifiedIndex)
                        val uris = if (imageUris.isEmpty()) emptyList() else imageUris.split("\n")
                        val modifiedValues = if (modifiedAt.isEmpty()) {
                            emptyList()
                        } else {
                            modifiedAt.split("\n")
                        }
                        uris.forEachIndexed { index, imageUri ->
                            val modified = modifiedValues.getOrNull(index)?.toLongOrNull()
                                ?.takeUnless { it == -1L }
                            db.execSQL(
                                "INSERT OR REPLACE INTO folder_images " +
                                    "(folderUri, imageUri, modifiedAtMs) VALUES (?, ?, ?)",
                                arrayOf<Any?>(folderUri, imageUri, modified),
                            )
                        }
                    }
                }

                db.execSQL(
                    "CREATE TABLE `folder_image_cache_new` (" +
                        "`folderUri` TEXT NOT NULL, `cachedAtMs` INTEGER NOT NULL, " +
                        "`imageMetadataComplete` INTEGER NOT NULL, PRIMARY KEY(`folderUri`))",
                )
                db.execSQL(
                    "INSERT INTO folder_image_cache_new " +
                        "(folderUri, cachedAtMs, imageMetadataComplete) " +
                        "SELECT folderUri, cachedAtMs, " +
                        "CASE WHEN imageUris = '' OR imageModifiedAtMs <> '' THEN 1 ELSE 0 END " +
                        "FROM folder_image_cache",
                )
                db.execSQL("DROP TABLE folder_image_cache")
                db.execSQL("ALTER TABLE folder_image_cache_new RENAME TO folder_image_cache")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE watched_folders ADD COLUMN isFavorite INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE wallpaper_positions ADD COLUMN zoom REAL NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE wallpaper_positions ADD COLUMN rotationDegrees REAL NOT NULL DEFAULT 0")
            }
        }

        internal val ALL_MIGRATIONS = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
        )

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "wallchanger.db",
                ).addMigrations(*ALL_MIGRATIONS)
                    .build().also { instance = it }
            }
    }
}
