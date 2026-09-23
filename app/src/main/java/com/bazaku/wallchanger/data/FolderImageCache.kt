package com.bazaku.wallchanger.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "folder_image_cache")
data class FolderImageCache(
    @PrimaryKey val folderUri: String,
    val cachedAtMs: Long,
    val imageMetadataComplete: Boolean = true,
)
