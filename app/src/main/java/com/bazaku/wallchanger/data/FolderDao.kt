package com.bazaku.wallchanger.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FolderDao {
    @Query("SELECT * FROM watched_folders")
    fun observeAll(): Flow<List<WatchedFolder>>

    @Query("SELECT * FROM watched_folders WHERE enabled = 1")
    suspend fun getEnabled(): List<WatchedFolder>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(folder: WatchedFolder)

    @Query("DELETE FROM watched_folders WHERE uri = :uri")
    suspend fun delete(uri: String)

    @Query("UPDATE watched_folders SET enabled = :enabled WHERE uri = :uri")
    suspend fun setEnabled(uri: String, enabled: Boolean)

    @Query(
        "UPDATE watched_folders SET activeDaysMask = :activeDaysMask, " +
            "startMinuteOfDay = :startMinuteOfDay, endMinuteOfDay = :endMinuteOfDay WHERE uri = :uri",
    )
    suspend fun setSchedule(uri: String, activeDaysMask: Int, startMinuteOfDay: Int, endMinuteOfDay: Int)

    @Query("UPDATE watched_folders SET weight = :weight WHERE uri = :uri")
    suspend fun setWeight(uri: String, weight: Int)

    @Query("UPDATE watched_folders SET isFavorite = :isFavorite WHERE uri = :uri")
    suspend fun setFavorite(uri: String, isFavorite: Boolean)
}
