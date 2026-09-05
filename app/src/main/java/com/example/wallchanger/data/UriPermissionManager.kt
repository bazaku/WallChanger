package com.example.wallchanger.data

import android.content.Context
import android.content.Intent
import android.net.Uri

interface UriPermissionManager {
    fun persist(uri: Uri)
    fun release(uri: Uri)
}

internal const val PERSISTED_URI_FLAGS =
    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

class AndroidUriPermissionManager(
    private val context: Context,
    private val takePersistable: (Uri, Int) -> Unit = { uri, flags ->
        context.contentResolver.takePersistableUriPermission(uri, flags)
    },
    private val releasePersistable: (Uri, Int) -> Unit = { uri, flags ->
        context.contentResolver.releasePersistableUriPermission(uri, flags)
    },
) : UriPermissionManager {
    override fun persist(uri: Uri) {
        takePersistable(uri, PERSISTED_URI_FLAGS)
    }

    override fun release(uri: Uri) {
        releasePersistable(uri, PERSISTED_URI_FLAGS)
    }
}
