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
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import androidx.core.content.ContextCompat
import com.bazaku.wallchanger.wallChangerAppContainer
import com.bazaku.wallchanger.wallpaper.BitmapCropUtil
import com.bazaku.wallchanger.wallpaper.HourlyRotationScheduler
import com.bazaku.wallchanger.wallpaper.WallpaperChangeInterval
import com.bazaku.wallchanger.wallpaper.calculateSampledBitmapLuminance
import com.bazaku.wallchanger.wallpaper.shouldApplyWallpaperDim
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
        private val mainHandler = Handler(Looper.getMainLooper())

        private val appContainer = applicationContext.wallChangerAppContainer()
        private val lastWallpaperStore = appContainer.lastWallpaperStore
        private val wallpaperPositionStore = appContainer.wallpaperPositionStore
        private val wallpaperSettings = appContainer.wallpaperSettingsStore
        private val wallpaperUpdater = appContainer.wallpaperUpdater

        private var surfaceInitialization: Job? = null
        private var currentBitmap: Bitmap? = null
        private var currentColors: WallpaperColors? = null
        private var currentOverallLuminance: Float? = null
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

            rotateRequestListener = lastWallpaperStore.registerRotateRequestListener { id -> rotate(requestId = id) }
            wallpaperReloadListener = lastWallpaperStore.registerWallpaperReloadListener {
                lastWallpaperStore.get()?.let { uri -> drawExisting(uri) }
            }
            settingsChangeListener = wallpaperSettings.registerChangeListener {
                hourlyScheduler.sync(wallpaperSettings.wallpaperChangeInterval.durationMs)
                currentBitmap?.let { drawStatic(it) }
            }

            hourlyScheduler.sync(wallpaperSettings.wallpaperChangeInterval.durationMs)
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            if (width <= 0 || height <= 0) return
            val bitmap = currentBitmap
            if (bitmap != null) {
                drawStatic(bitmap)
            } else if (surfaceInitialization?.isActive != true) {
                surfaceInitialization = lastWallpaperStore.get()?.let(::drawExisting)
                    ?: rotate(animate = false)
            }
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) {
            super.onSurfaceRedrawNeeded(holder)
            currentBitmap?.let { drawStatic(it) }
        }

        override fun onDestroy() {
            if (receiverRegistered) {
                this@WallChangerWallpaperService.unregisterReceiver(userPresentReceiver)
                this@WallChangerWallpaperService.unregisterReceiver(rotateDueReceiver)
                receiverRegistered = false
            }
            rotateRequestListener?.let { lastWallpaperStore.unregisterRotateRequestListener(it) }
            wallpaperReloadListener?.let { lastWallpaperStore.unregisterWallpaperReloadListener(it) }
            settingsChangeListener?.let { wallpaperSettings.unregisterChangeListener(it) }
            if (!isPreview) hourlyScheduler.cancel()
            mainHandler.removeCallbacksAndMessages(null)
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

        private fun drawExisting(uri: Uri): Job = scope.launch {
            val frame = surfaceHolder.surfaceFrame
            if (frame.width() <= 0 || frame.height() <= 0) return@launch
            val position = withContext(Dispatchers.IO) {
                wallpaperPositionStore.get(uri)
            }
            val bitmap = withContext(Dispatchers.IO) {
                BitmapCropUtil.decodeCroppedBitmap(
                    this@WallChangerWallpaperService,
                    uri,
                    frame.width(),
                    frame.height(),
                    position,
                )
            } ?: return@launch
            currentBitmap = bitmap
            val luminance = withContext(Dispatchers.Default) {
                calculateSampledBitmapLuminance(bitmap)
            }
            currentOverallLuminance = luminance?.average?.toFloat()
            if (!isPreview && luminance != null) {
                lastWallpaperStore.setSampledLuminance(uri, luminance)
            }
            updateColors(bitmap)
            drawStatic(bitmap)
        }

        private fun rotate(animate: Boolean = true, requestId: String? = null): Job = scope.launch {
            try {
                val next = wallpaperUpdater.pickNext() ?: return@launch
                val frame = surfaceHolder.surfaceFrame
                if (frame.width() <= 0 || frame.height() <= 0) return@launch
                val position = withContext(Dispatchers.IO) {
                    wallpaperPositionStore.get(next.imageUri)
                }
                val nextBitmap = withContext(Dispatchers.IO) {
                    BitmapCropUtil.decodeCroppedBitmap(
                        this@WallChangerWallpaperService,
                        next.imageUri,
                        frame.width(),
                        frame.height(),
                        position,
                    )
                } ?: return@launch
                val luminance = withContext(Dispatchers.Default) {
                    calculateSampledBitmapLuminance(nextBitmap)
                }
                currentOverallLuminance = luminance?.average?.toFloat()
                val onRendered = {
                    currentBitmap = nextBitmap
                    if (!isPreview) {
                        lastWallpaperStore.set(next.imageUri, next.folderUri)
                        if (luminance != null) lastWallpaperStore.setSampledLuminance(next.imageUri, luminance)
                        if (requestId != null) lastWallpaperStore.completeRotation(requestId)
                    }
                    updateColors(nextBitmap)
                }
                if (animate) {
                    crossfade(currentBitmap, nextBitmap, onRendered)
                } else if (drawStatic(nextBitmap)) {
                    onRendered()
                }
            } finally {
                if (!isPreview) hourlyScheduler.sync(wallpaperSettings.wallpaperChangeInterval.durationMs)
            }
        }

        private fun crossfade(from: Bitmap?, to: Bitmap, onRendered: () -> Unit) {
            if (from == null) {
                if (drawStatic(to)) onRendered()
                return
            }
            val frameCount = 12
            val frameDurationMs = 30L
            val paint = Paint()

            for (frameIndex in 0..frameCount) {
                mainHandler.postDelayed({
                    val alpha = frameIndex.toFloat() / frameCount
                    val canvas = surfaceHolder.lockCanvas() ?: return@postDelayed
                    try {
                        paint.alpha = 255
                        canvas.drawBitmap(from, 0f, 0f, paint)
                        paint.alpha = (alpha * 255).toInt()
                        canvas.drawBitmap(to, 0f, 0f, paint)
                        drawDimOverlay(canvas)
                    } finally {
                        surfaceHolder.unlockCanvasAndPost(canvas)
                    }
                    if (frameIndex == frameCount) onRendered()
                }, frameIndex * frameDurationMs)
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
                    currentOverallLuminance,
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
