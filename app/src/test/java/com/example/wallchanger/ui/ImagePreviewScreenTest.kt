package com.example.wallchanger.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ImagePreviewScreenTest {
    @Test
    fun phoneAspectRatioUsesCurrentDisplayDimensions() {
        assertEquals(0.45f, phoneAspectRatio(screenWidthDp = 360, screenHeightDp = 800), 0.001f)
    }
}
