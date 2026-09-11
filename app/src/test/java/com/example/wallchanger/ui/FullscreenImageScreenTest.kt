package com.example.wallchanger.ui

import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FullscreenImageScreenTest {
    @Test
    fun viewImageIntent_opensUriAsImageWithReadGrant() {
        val uri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3Apic.jpg")
        val intent = viewImageIntent(uri)
        assertEquals(Intent.ACTION_EDIT, intent.action)
        assertEquals(uri, intent.data)
        assertEquals("image/*", intent.type)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertTrue(intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0)
    }
}
