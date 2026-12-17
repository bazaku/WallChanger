package com.bazaku.wallchanger.widget

import android.content.Context
import android.content.Intent
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.size
import com.bazaku.wallchanger.MainActivity
import com.bazaku.wallchanger.R

class EditWallpaperPositionWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(MainActivity.ACTION_EDIT_WALLPAPER_POSITION)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        provideContent {
            Box(
                modifier = GlanceModifier.size(48.dp).clickable(actionStartActivity(intent)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_center_focus_strong),
                    contentDescription = context.getString(R.string.edit_wallpaper_position),
                    modifier = GlanceModifier.size(24.dp),
                )
            }
        }
    }
}

class EditWallpaperPositionWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = EditWallpaperPositionWidget()
}
