package com.bazaku.wallchanger.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.test.platform.app.InstrumentationRegistry
import com.bazaku.wallchanger.R
import com.bazaku.wallchanger.widget.EditWallpaperPositionWidgetReceiver
import org.junit.Assert.assertEquals
import org.junit.Test

class EditWallpaperPositionWidgetTest {
    @Test
    fun widgetIsListedWithItsOwnLabel() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val receiver = ComponentName(context, EditWallpaperPositionWidgetReceiver::class.java)
        val provider = AppWidgetManager.getInstance(context).installedProviders.single {
            it.provider == receiver
        }

        assertEquals(context.getString(R.string.edit_wallpaper_position), provider.loadLabel(context.packageManager))
    }
}
