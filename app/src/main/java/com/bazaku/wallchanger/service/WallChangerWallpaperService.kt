package com.bazaku.wallchanger.service

import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.PendingIntent
import android.app.WallpaperColors
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Size
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import androidx.core.content.ContextCompat
import com.bazaku.wallchanger.wallChangerAppContainer
import com.bazaku.wallchanger.wallpaper.WallpaperPick
import com.bazaku.wallchanger.wallpaper.BitmapCropUtil
import com.bazaku.wallchanger.wallpaper.HourlyRotationScheduler
import com.bazaku.wallchanger.wallpaper.WallpaperChangeInterval
import com.bazaku.wallchanger.wallpaper.WallpaperLuminanceInfo
import com.bazaku.wallchanger.wallpaper.calculateSampledBitmapLuminance
import com.bazaku.wallchanger.wallpaper.shouldApplyWallpaperDim
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class WallChangerWallpaperService : WallpaperService() {
    override fun onCreateEngine(): Engine = RotatingEngine()

    private companion object {
        const val ACTION_ROTATE_DUE = "com.bazaku.wallchanger.action.ROTATE_DUE"
        const val REQUEST_CODE_ROTATE = 1
    }

    inner class RotatingEngine : Engine() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        private val renderLock = Mutex()

        private val appContainer = applicationContext.wallChangerAppContainer()
        private val lastWallpaperStore = appContainer.lastWallpaperStore
        private val wallpaperPositionStore = appContainer.wallpaperPositionStore
        private val wallpaperSettings = appContainer.wallpaperSettingsStore
        private val wallpaperUpdater = appContainer.wallpaperUpdater

        private var publishedSurfaceSize: Size? = null
        private var surfaceInitialization: Job? = null
        private var currentBitmap: Bitmap? = null
        private var currentColors: WallpaperColors? = null
        private var currentLuminance: WallpaperLuminanceInfo? = null
        private var currentUri: Uri? = null
        private var rotateRequestListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
        private var wallpaperReloadListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
        private var settingsChangeListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
        private var receiverRegistered = false
        private val alarmManager: AlarmManager = getSystemService(AlarmManager::class.java)
        private val keyguardManager: KeyguardManager = getSystemService(KeyguardManager::class.java)

        private val rotateAlarmIntent: PendingIntent = PendingIntent.getBroadcast(
            this@WallChangerWallpaperService,
            REQUEST_CODE_ROTATE,
            Intent(ACTION_ROTATE_DUE).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private val hourlyScheduler = HourlyRotationScheduler(
            setAlarm = { triggerAtElapsedMs ->
                // Doze freezes uptimeMillis and never wakes the CPU to deliver a Handler
                // message, so rotation has to ride an allow-while-idle wakeup alarm.
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAtElapsedMs,
                    rotateAlarmIntent,
                )
            },
            cancelAlarm = { alarmManager.cancel(rotateAlarmIntent) },
            elapsedRealtimeMs = SystemClock::elapsedRealtime,
        )

        private val userPresentReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action != Intent.ACTION_USER_PRESENT) return
                if (hourlyScheduler.consumeUnlockSkip()) return
                if (wallpaperSettings.changeOnUnlockEnabled) {
                    rotate()
                }
            }
        }

        private val rotateDueReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == ACTION_ROTATE_DUE &&
                    wallpaperSettings.wallpaperChangeInterval != WallpaperChangeInterval.OFF
                ) {
                    hourlyScheduler.recordTimerRotation(keyguardManager.isKeyguardLocked)
                    rotate(animate = false)
                }
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            if (isPreview) return
            if (!receiverRegistered) {
                registerReceiver(
                    userPresentReceiver,
                    IntentFilter(Intent.ACTION_USER_PRESENT)
                )
                ContextCompat.registerReceiver(
                    this@WallChangerWallpaperService,
                    rotateDueReceiver,
                    IntentFilter(ACTION_ROTATE_DUE),
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                receiverRegistered = true
            }

            rotateRequestListener = lastWallpaperStore.registerRotateRequestListener { id, pick ->
                rotate(requestId = id, pick = pick)
            }
            wallpaperReloadListener = lastWallpaperStore.registerWallpaperReloadListener {
                scope.launch { renderLock.withLock { lastWallpaperStore.get()?.let { restore(it) } } }
            }
            settingsChangeListener = wallpaperSettings.registerChangeListener {
                hourlyScheduler.sync(wallpaperSettings.wallpaperChangeInterval.durationMs)
                scope.launch {
                    renderLock.withLock {
                        val bitmap = currentBitmap ?: return@withLock
                        if (currentLuminance?.area != wallpaperSettings.wallpaperLightDetectionArea) {
                            currentLuminance = sampleLuminance(bitmap)
                            val uri = currentUri
                            val sample = currentLuminance
                            if (!isPreview && uri != null && uri == lastWallpaperStore.get() && sample != null) {
                                lastWallpaperStore.setSampledLuminance(uri, sample)
                            }
                        }
                        drawStatic(bitmap)
                    }
                }
            }

            hourlyScheduler.sync(wallpaperSettings.wallpaperChangeInterval.durationMs)
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            if (width <= 0 || height <= 0) return
            if (!isPreview) {
                val size = Size(width, height)
                publishedSurfaceSize = size
                appContainer.wallpaperSurfaceSize = size
            }
            val bitmap = currentBitmap
            if (bitmap != null) {
                drawStatic(bitmap)
            } else if (surfaceInitialization?.isActive != true) {
                surfaceInitialization = scope.launch {
                    renderLock.withLock {
                        if (currentBitmap != null) return@withLock
                        val saved = lastWallpaperStore.get()
                        if (saved == null || !restore(saved)) renderNext(animate = false)
                    }
                }
            }
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) {
            super.onSurfaceRedrawNeeded(holder)
            currentBitmap?.let { drawStatic(it) }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            clearSurfaceSize()
            super.onSurfaceDestroyed(holder)
        }

        private fun clearSurfaceSize() {
            if (appContainer.wallpaperSurfaceSize === publishedSurfaceSize) {
                appContainer.wallpaperSurfaceSize = null
            }
            publishedSurfaceSize = null
        }

        override fun onDestroy() {
            clearSurfaceSize()
            if (receiverRegistered) {
                this@WallChangerWallpaperService.unregisterReceiver(userPresentReceiver)
                this@WallChangerWallpaperService.unregisterReceiver(rotateDueReceiver)
                receiverRegistered = false
            }
            rotateRequestListener?.let { lastWallpaperStore.unregisterRotateRequestListener(it) }
            wallpaperReloadListener?.let { lastWallpaperStore.unregisterWallpaperReloadListener(it) }
            settingsChangeListener?.let { wallpaperSettings.unregisterChangeListener(it) }
            if (!isPreview) hourlyScheduler.cancel()
            scope.cancel()
            super.onDestroy()
        }

        override fun onComputeColors(): WallpaperColors? {
            return currentColors ?: super.onComputeColors()
        }

        private fun updateColors(bitmap: Bitmap) {
            // WallpaperColors arrived in API 27; below that the system just gets no color hint.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return
            currentColors = WallpaperColors.fromBitmap(bitmap)
            notifyColorsChanged()
        }

        private suspend fun decode(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
            val frame = surfaceHolder.surfaceFrame
            val width = frame.width()
            val height = frame.height()
            if (width <= 0 || height <= 0) return@withContext null
            val position = wallpaperPositionStore.get(uri)
            BitmapCropUtil.decodeCroppedBitmap(
                this@WallChangerWallpaperService, uri, width, height, position,
            )
        }

        private suspend fun sampleLuminance(bitmap: Bitmap): WallpaperLuminanceInfo? {
            val area = wallpaperSettings.wallpaperLightDetectionArea
            return withContext(Dispatchers.Default) {
                calculateSampledBitmapLuminance(bitmap, area = area)
            }
        }

        private suspend fun restore(uri: Uri): Boolean {
            val bitmap = decode(uri) ?: return false
            val luminance = sampleLuminance(bitmap)
            val previousLuminance = currentLuminance
            currentLuminance = luminance
            if (!drawStatic(bitmap)) {
                currentLuminance = previousLuminance
                return false
            }
            currentBitmap = bitmap
            currentUri = uri
            if (!isPreview && luminance != null) {
                lastWallpaperStore.setSampledLuminance(uri, luminance)
            }
            updateColors(bitmap)
            return true
        }

        private fun rotate(
            animate: Boolean = true,
            requestId: String? = null,
            pick: WallpaperPick? = null,
        ) {
            scope.launch { renderLock.withLock { renderNext(animate, requestId, pick) } }
        }

        private suspend fun renderNext(
            animate: Boolean,
            requestId: String? = null,
            pick: WallpaperPick? = null,
        ) {
            try {
                val (next, bitmap) = if (pick == null) {
                    wallpaperUpdater.pickNext { candidate ->
                        decode(candidate.imageUri)?.let { candidate to it }
                    } ?: return
                } else {
                    pick to (decode(pick.imageUri) ?: return)
                }
                val luminance = sampleLuminance(bitmap)
                val previousLuminance = currentLuminance
                currentLuminance = luminance
                if (animate) currentBitmap?.let { crossfade(it, bitmap) }
                if (!drawStatic(bitmap)) {
                    currentLuminance = previousLuminance
                    return
                }
                currentBitmap = bitmap
                currentUri = next.imageUri
                if (!isPreview) {
                    lastWallpaperStore.set(next.imageUri, next.folderUri)
                    if (luminance != null) lastWallpaperStore.setSampledLuminance(next.imageUri, luminance)
                    if (requestId != null) lastWallpaperStore.completeRotation(requestId)
                }
                updateColors(bitmap)
            } finally {
                if (!isPreview && currentCoroutineContext().isActive) {
                    hourlyScheduler.sync(wallpaperSettings.wallpaperChangeInterval.durationMs)
                }
            }
        }

        private suspend fun crossfade(from: Bitmap, to: Bitmap) {
            val frameCount = 12
            val paint = Paint()
            for (frameIndex in 1 until frameCount) {
                delay(30L)
                val canvas = surfaceHolder.lockCanvas() ?: return
                try {
                    paint.alpha = 255
                    canvas.drawBitmap(from, 0f, 0f, paint)
                    paint.alpha = 255 * frameIndex / frameCount
                    canvas.drawBitmap(to, 0f, 0f, paint)
                    drawDimOverlay(canvas)
                } finally {
                    surfaceHolder.unlockCanvasAndPost(canvas)
                }
            }
        }

        private fun drawStatic(bitmap: Bitmap): Boolean {
            val canvas: Canvas = surfaceHolder.lockCanvas() ?: return false
            try {
                canvas.drawBitmap(bitmap, 0f, 0f, null)
                drawDimOverlay(canvas)
            } finally {
                surfaceHolder.unlockCanvasAndPost(canvas)
            }
            return true
        }

        private fun drawDimOverlay(canvas: Canvas) {
            val alpha = (wallpaperSettings.wallpaperDimOpacity * 255).toInt()
            if (alpha == 0 ||
                !shouldApplyWallpaperDim(
                    wallpaperSettings.dimOnlyOnLightWallpaper,
                    currentLuminance?.average?.toFloat(),
                )
            ) return
            val paint = Paint().apply {
                color = Color.BLACK
                this.alpha = alpha
            }
            canvas.drawRect(
                0f,
                0f,
                canvas.width.toFloat(),
                canvas.height.toFloat(),
                paint,
            )
        }
    }
}
