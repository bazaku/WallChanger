package com.bazaku.wallchanger.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface FolderImageCacheDao : FolderImageDao {
    @Query("SELECT * FROM folder_image_cache WHERE folderUri = :folderUri")
    suspend fun get(folderUri: String): FolderImageCache?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(cache: FolderImageCache)

    @Query("DELETE FROM folder_image_cache WHERE folderUri = :folderUri")
    suspend fun delete(folderUri: String)
}
