package com.example.wallchanger.wallpaper

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import com.example.wallchanger.service.WallChangerWallpaperService

fun isWallChangerLiveWallpaperActive(context: Context): Boolean {
    val activeComponent = WallpaperManager.getInstance(context).wallpaperInfo?.component
    return activeComponent == ComponentName(context, WallChangerWallpaperService::class.java)
}
