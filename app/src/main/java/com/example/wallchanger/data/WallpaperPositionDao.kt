package com.example.wallchanger.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WallpaperPositionDao {
    @Query("SELECT * FROM wallpaper_positions WHERE imageUri = :imageUri")
    suspend fun get(imageUri: String): WallpaperPosition?

    @Query("SELECT * FROM wallpaper_positions WHERE imageUri = :imageUri")
    fun observe(imageUri: String): Flow<WallpaperPosition?>

    @Query("SELECT * FROM wallpaper_positions WHERE folderUri = :folderUri")
    fun observeForFolder(folderUri: String): Flow<List<WallpaperPosition>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(position: WallpaperPosition)

    @Query("DELETE FROM wallpaper_positions WHERE imageUri = :imageUri")
    suspend fun delete(imageUri: String)

    @Query("DELETE FROM wallpaper_positions WHERE folderUri = :folderUri")
    suspend fun deleteForFolder(folderUri: String)

    @Query("UPDATE wallpaper_positions SET folderUri = :destinationFolderUri WHERE folderUri = :sourceFolderUri")
    suspend fun moveFolder(sourceFolderUri: String, destinationFolderUri: String)

    @Query(
        "DELETE FROM wallpaper_positions WHERE folderUri = :folderUri " +
            "AND imageUri NOT IN (:imageUris)",
    )
    suspend fun deleteNotIn(folderUri: String, imageUris: List<String>)
}
