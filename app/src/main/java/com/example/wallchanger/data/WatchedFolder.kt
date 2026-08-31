package com.example.wallchanger.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "watched_folders")
data class WatchedFolder(
    @PrimaryKey val uri: String,
    val displayName: String,
    val enabled: Boolean = true,
)
