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
 * Every version from 1 through the current version 6 has an explicit upgrade
 * migration. Unsupported upgrades are allowed to fail rather than deleting
 * user folders, image caches, or saved wallpaper positions.
 */
@Database(
    entities = [WatchedFolder::class, FolderImageCache::class, WallpaperPosition::class],
    version = 6,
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

        internal val ALL_MIGRATIONS = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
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
