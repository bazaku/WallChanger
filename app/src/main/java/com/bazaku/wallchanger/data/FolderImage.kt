package com.bazaku.wallchanger.data

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "folder_images",
    primaryKeys = ["folderUri", "imageUri"],
    indices = [
        Index(value = ["folderUri"]),
        Index(value = ["imageUri"]),
    ],
)
data class FolderImage(
    val folderUri: String,
    val imageUri: String,
    val modifiedAtMs: Long?,
)
