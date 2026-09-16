package com.example.wallchanger.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import com.example.wallchanger.data.WallpaperPosition
import com.example.wallchanger.data.WallpaperPositionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.pow

data class WallpaperColorInfo(
    val label: String,
    val argb: Int,
    val luminance: Double,
)

data class WallpaperFileMetadata(
    val displayName: String?,
    val mimeType: String?,
    val sizeBytes: Long?,
    val lastModifiedMs: Long?,
    val width: Int?,
    val height: Int?,
)

data class WallpaperDebugInfo(
    val colors: List<WallpaperColorInfo>,
    val imageUri: String?,
    val folderUri: String?,
    val position: WallpaperPosition?,
    val fileMetadata: WallpaperFileMetadata?,
)

class WallpaperDebugInfoLoader(
    private val context: Context,
    private val lastWallpaperStore: LastWallpaperStore,
    private val wallpaperPositionStore: WallpaperPositionStore,
) {
    suspend fun load(): WallpaperDebugInfo = withContext(Dispatchers.IO) {
        val imageUri = lastWallpaperStore.get()
        val folderUri = lastWallpaperStore.getFolderUri()
        WallpaperDebugInfo(
            colors = loadColors(),
            imageUri = imageUri?.toString(),
            folderUri = folderUri,
            position = imageUri?.let { runCatching { wallpaperPositionStore.get(it) }.getOrNull() },
            fileMetadata = imageUri?.let { queryFileMetadata(it) },
        )
    }

    private fun loadColors(): List<WallpaperColorInfo> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return emptyList()

        val wallpaperManager = context.getSystemService(WallpaperManager::class.java)
            ?: return emptyList()
        val wallpaperColors = runCatching {
            wallpaperManager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
        }.getOrNull() ?: return emptyList()

        return buildList {
            add(wallpaperColors.primaryColor.toInfo("Primary"))
            wallpaperColors.secondaryColor?.let { add(it.toInfo("Secondary")) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                wallpaperColors.tertiaryColor?.let { add(it.toInfo("Tertiary")) }
            }
        }
    }

    private fun queryFileMetadata(uri: Uri): WallpaperFileMetadata? {
        var metadata: WallpaperFileMetadata? = null
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    metadata = WallpaperFileMetadata(
                        displayName = cursor.stringOrNull(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                        mimeType = cursor.stringOrNull(DocumentsContract.Document.COLUMN_MIME_TYPE),
                        sizeBytes = cursor.longOrNull(DocumentsContract.Document.COLUMN_SIZE),
                        lastModifiedMs = cursor.longOrNull(DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                        width = null,
                        height = null,
                    )
                }
            }
        }

        val dimensions = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.Options().also { options ->
                    options.inJustDecodeBounds = true
                    BitmapFactory.decodeStream(input, null, options)
                }
            }?.let { options ->
                options.outWidth.takeIf { it > 0 } to options.outHeight.takeIf { it > 0 }
            }
        }.getOrNull()

        if (metadata == null && dimensions == null) return null
        return (metadata ?: WallpaperFileMetadata(null, null, null, null, null, null)).copy(
            width = dimensions?.first,
            height = dimensions?.second,
        )
    }
}

private fun android.graphics.Color.toInfo(label: String): WallpaperColorInfo {
    val argb = toArgb()
    return WallpaperColorInfo(
        label = label,
        argb = argb,
        luminance = calculateRelativeLuminance(argb),
    )
}

internal fun calculateRelativeLuminance(argb: Int): Double {
    fun linearize(component: Int): Double {
        val srgb = component / 255.0
        return if (srgb <= 0.04045) {
            srgb / 12.92
        } else {
            ((srgb + 0.055) / 1.055).pow(2.4)
        }
    }

    return 0.2126 * linearize((argb shr 16) and 0xFF) +
        0.7152 * linearize((argb shr 8) and 0xFF) +
        0.0722 * linearize(argb and 0xFF)
}

private fun android.database.Cursor.stringOrNull(columnName: String): String? {
    val index = getColumnIndex(columnName)
    return index.takeIf { it >= 0 && !isNull(it) }?.let(::getString)
}

private fun android.database.Cursor.longOrNull(columnName: String): Long? {
    val index = getColumnIndex(columnName)
    return index.takeIf { it >= 0 && !isNull(it) }?.let(::getLong)
}
