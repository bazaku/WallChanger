package com.example.wallchanger.wallpaper

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile

interface ImageSource {
    fun listImages(folderUri: Uri): List<Uri>
}

class DocumentFileImageSource(private val context: Context) : ImageSource {
    override fun listImages(folderUri: Uri): List<Uri> {
        val folder = DocumentFile.fromTreeUri(context, folderUri) ?: return emptyList()
        return folder.listFiles()
            .filter { it.isFile && (it.type?.startsWith("image/") == true) }
            .map { it.uri }
    }
}
