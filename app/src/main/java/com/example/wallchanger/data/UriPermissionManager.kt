package com.example.wallchanger.data

import android.content.Context
import android.content.Intent
import android.net.Uri

interface UriPermissionManager {
    fun persist(uri: Uri)
    fun release(uri: Uri)
}

class AndroidUriPermissionManager(private val context: Context) : UriPermissionManager {
    override fun persist(uri: Uri) {
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
    }

    override fun release(uri: Uri) {
        context.contentResolver.releasePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
    }
}
