package com.bazaku.wallchanger.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.paging.PagingSource

@Dao
interface FolderImageDao {
    @Query("SELECT * FROM folder_images WHERE folderUri = :folderUri ORDER BY rowid")
    suspend fun getImages(folderUri: String): List<FolderImage>

    @Query(
        "SELECT * FROM folder_images WHERE folderUri = :folderUri ORDER BY " +
            "CASE WHEN modifiedAtMs IS NULL THEN 1 ELSE 0 END ASC, " +
            "CASE WHEN :newestFirst = 1 THEN modifiedAtMs END DESC, " +
            "CASE WHEN :newestFirst = 0 THEN modifiedAtMs END ASC, imageUri ASC",
    )
    fun pageImages(folderUri: String, newestFirst: Boolean): PagingSource<Int, FolderImage>

    @Query(
        "SELECT (SELECT COUNT(*) FROM folder_images AS candidate " +
            "WHERE candidate.folderUri = :folderUri AND (" +
            "(candidate.modifiedAtMs IS NOT NULL AND target.modifiedAtMs IS NULL) OR " +
            "(candidate.modifiedAtMs IS NULL AND target.modifiedAtMs IS NULL " +
            "AND candidate.imageUri < target.imageUri) OR " +
            "(candidate.modifiedAtMs IS NOT NULL AND target.modifiedAtMs IS NOT NULL AND (" +
            "(:newestFirst = 1 AND (candidate.modifiedAtMs > target.modifiedAtMs OR " +
            "(candidate.modifiedAtMs = target.modifiedAtMs AND candidate.imageUri < target.imageUri))) OR " +
            "(:newestFirst = 0 AND (candidate.modifiedAtMs < target.modifiedAtMs OR " +
            "(candidate.modifiedAtMs = target.modifiedAtMs AND candidate.imageUri < target.imageUri)))" +
            ")))) FROM folder_images AS target " +
            "WHERE target.folderUri = :folderUri AND target.imageUri = :imageUri",
    )
    suspend fun getImageIndex(folderUri: String, imageUri: String, newestFirst: Boolean): Int?

    @Query("SELECT COUNT(*) FROM folder_images WHERE folderUri = :folderUri")
    suspend fun countImages(folderUri: String): Int

    @Query(
        "SELECT * FROM folder_images WHERE folderUri = :folderUri " +
            "ORDER BY COALESCE(modifiedAtMs, -9223372036854775808) DESC, imageUri DESC LIMIT 1",
    )
    suspend fun getNewestImage(folderUri: String): FolderImage?

    @Query("SELECT EXISTS(SELECT 1 FROM folder_images WHERE folderUri = :folderUri)")
    suspend fun hasImages(folderUri: String): Boolean

    @Query("SELECT imageUri FROM folder_images WHERE folderUri = :folderUri ORDER BY RANDOM() LIMIT 1")
    suspend fun pickRandomImage(folderUri: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putImages(images: List<FolderImage>)

    @Query("DELETE FROM folder_images WHERE folderUri = :folderUri")
    suspend fun deleteImages(folderUri: String)

    @Query("DELETE FROM folder_images WHERE folderUri = :folderUri AND imageUri IN (:imageUris)")
    suspend fun deleteImages(folderUri: String, imageUris: List<String>)

    @Transaction
    suspend fun replaceImages(folderUri: String, images: List<FolderImage>) {
        deleteImages(folderUri)
        if (images.isNotEmpty()) putImages(images)
    }

    @Transaction
    suspend fun moveImages(sourceFolderUri: String, destinationFolderUri: String) {
        deleteImages(destinationFolderUri)
        moveImagesInternal(sourceFolderUri, destinationFolderUri)
    }

    @Query("UPDATE folder_images SET folderUri = :destinationFolderUri WHERE folderUri = :sourceFolderUri")
    suspend fun moveImagesInternal(sourceFolderUri: String, destinationFolderUri: String)
}
