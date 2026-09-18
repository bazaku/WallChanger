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
import com.bazaku.wallchanger.data.AndroidUriPermissionManager
import com.bazaku.wallchanger.data.AppDatabase
import com.bazaku.wallchanger.data.FolderRepository
import com.bazaku.wallchanger.data.WallpaperPositionStore
import com.bazaku.wallchanger.wallpaper.DocumentFileImageSource
import com.bazaku.wallchanger.wallpaper.LastWallpaperStore
import com.bazaku.wallchanger.wallpaper.WallpaperChangeAction
import com.bazaku.wallchanger.wallpaper.WallpaperUpdater
import com.bazaku.wallchanger.wallpaper.isWallChangerLiveWallpaperActive

class ChangeWallpaperWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            Box(
                modifier = GlanceModifier
                    .size(48.dp)
                    .clickable(actionRunCallback<ChangeWallpaperWidgetAction>()),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_refresh),
                    contentDescription = "Change wallpaper now",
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
        val database = AppDatabase.getInstance(context)
        val wallpaperPositionStore = WallpaperPositionStore(database.wallpaperPositionDao())
        val wallpaperUpdater = WallpaperUpdater(
            folderProvider = FolderRepository(
                database.folderDao(),
                AndroidUriPermissionManager(context),
                database.folderImageCacheDao(),
                wallpaperPositionStore,
            ),
            imageSource = DocumentFileImageSource(
                context,
                database.folderImageCacheDao(),
                wallpaperPositionStore,
            ),
        )
        WallpaperChangeAction(
            wallpaperUpdater = wallpaperUpdater,
            lastWallpaperStore = LastWallpaperStore(context),
            isLiveWallpaperActive = { isWallChangerLiveWallpaperActive(context) },
        ).change()
    }
}
