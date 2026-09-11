package com.example.wallchanger.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "folder_image_cache")
data class FolderImageCache(
    @PrimaryKey val folderUri: String,
    val imageUris: String,
    val cachedAtMs: Long,
    val imageModifiedAtMs: String = "",
)
