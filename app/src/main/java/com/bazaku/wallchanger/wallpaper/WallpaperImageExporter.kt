package com.bazaku.wallchanger.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.util.Size
import com.bazaku.wallchanger.data.WallpaperPosition
import com.bazaku.wallchanger.data.uniqueDisplayName
import java.io.IOException

internal fun exportWallpaperImage(
    context: Context,
    documents: DocumentsGateway,
    imageUri: Uri,
    folderUri: Uri,
    position: WallpaperPosition,
    size: Size,
    jpegQuality: Int,
): Uri {
    val bitmap = BitmapCropUtil.decodeCroppedBitmap(context, imageUri, size.width, size.height, position)
        ?: throw IOException("Could not decode image")
    try {
        val base = documents.documentMeta(imageUri)?.displayName?.substringBeforeLast('.') ?: "Wallpaper"
        val name = uniqueDisplayName("$base-crop.jpg", documents.childDisplayNames(folderUri))
        val destination = documents.createDocument(folderUri, "image/jpeg", name)
            ?: throw IOException("Could not create image")
        var written = false
        try {
            written = context.contentResolver.openOutputStream(destination)?.use {
                bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, it)
            } == true
            if (!written) throw IOException("Could not write image")
            return destination
        } finally {
            if (!written && !runCatching { documents.deleteDocument(destination) }.getOrDefault(false)) {
                Log.w("WallpaperImageExporter", "Could not remove incomplete export")
            }
        }
    } finally {
        bitmap.recycle()
    }
}
