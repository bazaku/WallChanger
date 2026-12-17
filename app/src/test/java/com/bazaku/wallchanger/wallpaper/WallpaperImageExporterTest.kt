package com.bazaku.wallchanger.wallpaper

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Size
import com.bazaku.wallchanger.data.WallpaperPosition
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WallpaperImageExporterTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun exportsDraftCropToDistinctJpeg() {
        val original = temp.newFile("photo.png")
        val source = Bitmap.createBitmap(64, 32, Bitmap.Config.ARGB_8888)
        original.outputStream().use { source.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val bytes = original.readBytes()
        val copy = temp.newFile("photo-crop (1).jpg")
        val sourceUri = Uri.fromFile(original)
        val folderUri = Uri.fromFile(temp.root)
        val copyUri = Uri.fromFile(copy)
        val documents = mock(DocumentsGateway::class.java)
        `when`(documents.documentMeta(sourceUri)).thenReturn(DocumentMeta("photo.png", "image/png"))
        `when`(documents.childDisplayNames(folderUri)).thenReturn(setOf("photo.png", "photo-crop.jpg"))
        `when`(documents.createDocument(folderUri, "image/jpeg", copy.name)).thenReturn(copyUri)
        val context = RuntimeEnvironment.getApplication()
        val draft = WallpaperPosition.centered().copy(focalX = 1f)

        assertEquals(copyUri, exportWallpaperImage(context, documents, sourceUri, folderUri, draft, Size(24, 32), jpegQuality = 85))
        assertArrayEquals(bytes, original.readBytes())

        assertArrayEquals(byteArrayOf(0xff.toByte(), 0xd8.toByte()), copy.readBytes().copyOf(2))
        val exported = requireNotNull(BitmapFactory.decodeFile(copy.path))
        assertEquals(24, exported.width)
        assertEquals(32, exported.height)
    }
}
