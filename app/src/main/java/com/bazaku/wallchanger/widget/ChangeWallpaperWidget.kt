package com.bazaku.wallchanger.widget

import android.content.Context
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.size
import com.bazaku.wallchanger.R
import com.bazaku.wallchanger.wallChangerAppContainer
import com.bazaku.wallchanger.wallpaper.WallpaperChangeAction
import com.bazaku.wallchanger.wallpaper.isWallChangerLiveWallpaperActive

class ChangeWallpaperWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val liveWallpaperActive = isWallChangerLiveWallpaperActive(context)
        provideContent {
            Box(
                modifier = GlanceModifier
                    .size(48.dp)
                    .let { modifier ->
                        if (liveWallpaperActive) {
                            modifier.clickable(actionRunCallback<ChangeWallpaperWidgetAction>())
                        } else {
                            modifier
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_refresh),
                    contentDescription = if (liveWallpaperActive) {
                        "Change wallpaper now"
                    } else {
                        "Enable WallChanger live wallpaper to change wallpaper"
                    },
                    modifier = GlanceModifier.size(24.dp),
                )
            }
        }
    }
}

class ChangeWallpaperWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ChangeWallpaperWidget()
}

class ChangeWallpaperWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        WallpaperChangeAction(
            lastWallpaperStore = context.wallChangerAppContainer().lastWallpaperStore,
            isLiveWallpaperActive = { isWallChangerLiveWallpaperActive(context) },
        ).change()
    }
}
