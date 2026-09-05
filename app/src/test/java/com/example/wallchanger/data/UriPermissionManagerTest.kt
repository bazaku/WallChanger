package com.example.wallchanger.data

import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class UriPermissionManagerTest {
    @Test
    fun persist_and_release_useReadAndWriteFlags() {
        val recorded = mutableListOf<Pair<String, Int>>()
        val manager = AndroidUriPermissionManager(
            context = RuntimeEnvironment.getApplication(),
            takePersistable = { _, flags -> recorded += "take" to flags },
            releasePersistable = { _, flags -> recorded += "release" to flags },
        )
        val uri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3APics")
        val expected = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        manager.persist(uri)
        manager.release(uri)

        assertEquals(listOf("take" to expected, "release" to expected), recorded)
        assertTrue(expected and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0)
        assertTrue(expected and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }
}
