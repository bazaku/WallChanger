package com.example.wallchanger.service

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import com.example.wallchanger.data.AndroidUriPermissionManager
import com.example.wallchanger.data.AppDatabase
import com.example.wallchanger.data.FolderRepository
import com.example.wallchanger.wallpaper.DocumentFileImageSource
import com.example.wallchanger.wallpaper.LastWallpaperStore
import com.example.wallchanger.wallpaper.SystemWallpaperSetter
import com.example.wallchanger.wallpaper.WallpaperUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class WallpaperChangerAccessibilityService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var wallpaperUpdater: WallpaperUpdater
    private lateinit var keyguardManager: KeyguardManager
    private var isReceiverRegistered = false

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_SCREEN_OFF) return
            if (!keyguardManager.isKeyguardLocked) return
            scope.launch { wallpaperUpdater.updateWallpaper() }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (isReceiverRegistered) return
        keyguardManager = getSystemService(KeyguardManager::class.java)
        val repository = FolderRepository(
            AppDatabase.getInstance(this).folderDao(),
            AndroidUriPermissionManager(this),
        )
        wallpaperUpdater = WallpaperUpdater(
            folderProvider = repository,
            imageSource = DocumentFileImageSource(this),
            wallpaperSetter = SystemWallpaperSetter(this),
            lastWallpaperStore = LastWallpaperStore(this),
        )
        ContextCompat.registerReceiver(
            this,
            screenOffReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        isReceiverRegistered = true
    }

    override fun onDestroy() {
        if (isReceiverRegistered) unregisterReceiver(screenOffReceiver)
        isReceiverRegistered = false
        scope.cancel()
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit
}
