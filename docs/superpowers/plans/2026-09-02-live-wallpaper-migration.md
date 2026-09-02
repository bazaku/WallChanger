# Live Wallpaper Migration Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the `WallpaperManager` + `AccessibilityService` auto-wallpaper mechanism with a real `WallpaperService` (live wallpaper), removing the `BIND_ACCESSIBILITY_SERVICE` and `SET_WALLPAPER` permissions entirely.

**Architecture:** A new `WallChangerWallpaperService.RotatingEngine` owns rendering directly to its own surface. It rotates on `ACTION_USER_PRESENT` (unlock) or on an in-app "refresh now" request (delivered via a SharedPreferences key), picking the next image through a slimmed-down `WallpaperUpdater.pickNext(): Uri?` and drawing it with a short crossfade. The old `WallpaperManager.setBitmap` seam (`WallpaperSetter`) and the accessibility-service trigger are deleted; the UI switches to `WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER` to activate the live wallpaper and checks `WallpaperManager.wallpaperInfo` to know if it's active.

**Tech Stack:** Kotlin, Jetpack Compose, Coroutines, Room (unaffected), `android.service.wallpaper.WallpaperService`, JUnit + Robolectric + Mockito for unit tests.

**Spec:** `docs/superpowers/specs/2026-09-02-live-wallpaper-migration-design.md`

## Global Constraints

- `minSdk 26`, Kotlin 2.2.10 — no APIs above API 26 without a check (not needed for anything in this plan).
- No new runtime-requested permissions; `BIND_WALLPAPER` is system-enforced on the service declaration only.
- No continuous draw loop while idle — the engine only draws during the ~300–500ms crossfade of a rotation, and once statelessly on `onSurfaceCreated`/`onSurfaceRedrawNeeded`.
- Folder/image picking behavior (random enabled folder, then random image inside it) must not change.

---

### Task 1: Slim down `WallpaperUpdater` to `pickNext()`, extract `BitmapCropUtil`, add rotate-request support to `LastWallpaperStore`

**Files:**
- Modify: `app/src/main/java/com/example/wallchanger/wallpaper/WallpaperUpdater.kt`
- Modify: `app/src/test/java/com/example/wallchanger/wallpaper/WallpaperUpdaterTest.kt`
- Modify: `app/src/main/java/com/example/wallchanger/wallpaper/LastWallpaperStore.kt`
- Create: `app/src/main/java/com/example/wallchanger/wallpaper/BitmapCropUtil.kt`
- Test: `app/src/test/java/com/example/wallchanger/wallpaper/LastWallpaperStoreTest.kt`
- Delete: `app/src/main/java/com/example/wallchanger/wallpaper/WallpaperSetter.kt`

**Interfaces:**
- Consumes: `FolderProvider.getEnabledFolders(): List<WatchedFolder>` (existing, `data/FolderProvider.kt`), `ImageSource.listImages(Uri): List<Uri>` (existing, `wallpaper/ImageSource.kt`), `pickRandom<T>(List<T>): T?` (existing, `wallpaper/RandomPick.kt`).
- Produces:
  - `WallpaperUpdater(folderProvider: FolderProvider, imageSource: ImageSource)` — constructor drops `wallpaperSetter` and `lastWallpaperStore` params.
  - `suspend fun WallpaperUpdater.pickNext(): Uri?` — used by Task 2 (`RotatingEngine.rotate()`) and Task 3 (`FolderListViewModel.applyWallpaperNow`).
  - `object BitmapCropUtil { fun decodeCroppedBitmap(context: Context, imageUri: Uri, reqWidth: Int, reqHeight: Int): Bitmap? }` — used by Task 2.
  - `fun LastWallpaperStore.requestRotate()`, `fun LastWallpaperStore.registerRotateRequestListener(onRotateRequested: () -> Unit): SharedPreferences.OnSharedPreferenceChangeListener`, `fun LastWallpaperStore.unregisterRotateRequestListener(listener: SharedPreferences.OnSharedPreferenceChangeListener)` — used by Task 2 (engine side) and Task 3 (ViewModel side).

- [ ] **Step 1: Write the failing test for `pickNext()`**

Replace the contents of `app/src/test/java/com/example/wallchanger/wallpaper/WallpaperUpdaterTest.kt`:

```kotlin
package com.example.wallchanger.wallpaper

import android.net.Uri
import com.example.wallchanger.data.FolderProvider
import com.example.wallchanger.data.WatchedFolder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner

private class FakeFolderProvider(private val enabled: List<WatchedFolder>) : FolderProvider {
    override fun observeFolders(): Flow<List<WatchedFolder>> = flowOf(enabled)
    override suspend fun getEnabledFolders(): List<WatchedFolder> = enabled
}

private class FakeImageSource(private val imagesByFolder: Map<String, List<Uri>>) : ImageSource {
    override fun listImages(folderUri: Uri): List<Uri> =
        imagesByFolder[folderUri.toString()].orEmpty()
}

@RunWith(RobolectricTestRunner::class)
class WallpaperUpdaterTest {
    private fun mockUri(value: String): Uri {
        val uri = mock(Uri::class.java)
        `when`(uri.toString()).thenReturn(value)
        return uri
    }

    @Test
    fun pickNext_noEnabledFolders_returnsNull() = runBlocking {
        val updater = WallpaperUpdater(
            folderProvider = FakeFolderProvider(emptyList()),
            imageSource = FakeImageSource(emptyMap()),
        )

        assertNull(updater.pickNext())
    }

    @Test
    fun pickNext_enabledFolderHasNoImages_returnsNull() = runBlocking {
        val folderUri = "content://folder-a"
        val updater = WallpaperUpdater(
            folderProvider = FakeFolderProvider(
                listOf(WatchedFolder(uri = folderUri, displayName = "A", enabled = true)),
            ),
            imageSource = FakeImageSource(mapOf(folderUri to emptyList())),
        )

        assertNull(updater.pickNext())
    }

    @Test
    fun pickNext_enabledFolderWithImages_returnsAnImageFromThatFolder() = runBlocking {
        val folderUri = "content://folder-a"
        val imageUri = mockUri("content://folder-a/img1.jpg")
        val updater = WallpaperUpdater(
            folderProvider = FakeFolderProvider(
                listOf(WatchedFolder(uri = folderUri, displayName = "A", enabled = true)),
            ),
            imageSource = FakeImageSource(mapOf(folderUri to listOf(imageUri))),
        )

        val result = updater.pickNext()

        assertTrue(result === imageUri)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew test --tests "com.example.wallchanger.wallpaper.WallpaperUpdaterTest"`
Expected: FAIL to compile — `WallpaperUpdater` still requires `wallpaperSetter`/`lastWallpaperStore` args and has no `pickNext()` method.

- [ ] **Step 3: Implement `pickNext()`**

Replace `app/src/main/java/com/example/wallchanger/wallpaper/WallpaperUpdater.kt`:

```kotlin
package com.example.wallchanger.wallpaper

import android.net.Uri
import com.example.wallchanger.data.FolderProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class WallpaperUpdater(
    private val folderProvider: FolderProvider,
    private val imageSource: ImageSource,
) {
    suspend fun pickNext(): Uri? = withContext(Dispatchers.IO) {
        val folder = pickRandom(folderProvider.getEnabledFolders()) ?: return@withContext null
        pickRandom(imageSource.listImages(Uri.parse(folder.uri)))
    }
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew test --tests "com.example.wallchanger.wallpaper.WallpaperUpdaterTest"`
Expected: PASS (3 tests)

- [ ] **Step 5: Extract crop/scale logic into `BitmapCropUtil`**

Create `app/src/main/java/com/example/wallchanger/wallpaper/BitmapCropUtil.kt`:

```kotlin
package com.example.wallchanger.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.net.Uri
import android.util.Log
import java.io.IOException

object BitmapCropUtil {
    private const val TAG = "BitmapCropUtil"

    fun decodeCroppedBitmap(context: Context, imageUri: Uri, reqWidth: Int, reqHeight: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val opened = context.contentResolver.openInputStream(imageUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
                true
            }
            if (opened != true || bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val cropRect = centerFillCropRect(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight)
            val options = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(cropRect.width(), cropRect.height(), reqWidth, reqHeight)
            }
            val cropped = context.contentResolver.openInputStream(imageUri)?.use { input ->
                val decoder = BitmapRegionDecoder.newInstance(input) ?: return null
                try {
                    decoder.decodeRegion(cropRect, options)
                } finally {
                    decoder.recycle()
                }
            } ?: return null

            if (cropped.width == reqWidth && cropped.height == reqHeight) return cropped
            val scaled = Bitmap.createScaledBitmap(cropped, reqWidth, reqHeight, true)
            cropped.recycle()
            scaled
        } catch (e: IOException) {
            Log.w(TAG, "Failed to decode $imageUri", e)
            null
        } catch (e: SecurityException) {
            Log.w(TAG, "Lost permission for $imageUri", e)
            null
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqWidth: Int, reqHeight: Int): Int {
        var inSampleSize = 1
        while (width / (inSampleSize * 2) >= reqWidth && height / (inSampleSize * 2) >= reqHeight) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun centerFillCropRect(width: Int, height: Int, reqWidth: Int, reqHeight: Int): Rect {
        val targetAspect = reqWidth.toFloat() / reqHeight
        val imageAspect = width.toFloat() / height

        return if (imageAspect > targetAspect) {
            val cropWidth = (height * targetAspect).toInt()
            val left = (width - cropWidth) / 2
            Rect(left, 0, left + cropWidth, height)
        } else {
            val cropHeight = (width / targetAspect).toInt()
            val top = (height - cropHeight) / 2
            Rect(0, top, width, top + cropHeight)
        }
    }
}
```

Delete `app/src/main/java/com/example/wallchanger/wallpaper/WallpaperSetter.kt` entirely (the `WallpaperSetter` interface and `SystemWallpaperSetter` class — no longer used by anything after this task).

- [ ] **Step 6: Write the failing test for rotate-request support in `LastWallpaperStore`**

Create `app/src/test/java/com/example/wallchanger/wallpaper/LastWallpaperStoreTest.kt`:

```kotlin
package com.example.wallchanger.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LastWallpaperStoreTest {
    @Test
    fun requestRotate_notifiesRegisteredListener() {
        val store = LastWallpaperStore(RuntimeEnvironment.getApplication())
        var notifications = 0
        val listener = store.registerRotateRequestListener { notifications++ }

        store.requestRotate()

        assertEquals(1, notifications)
        store.unregisterRotateRequestListener(listener)
    }

    @Test
    fun requestRotate_afterUnregister_doesNotNotify() {
        val store = LastWallpaperStore(RuntimeEnvironment.getApplication())
        var notifications = 0
        val listener = store.registerRotateRequestListener { notifications++ }
        store.unregisterRotateRequestListener(listener)

        store.requestRotate()

        assertEquals(0, notifications)
    }
}
```

- [ ] **Step 7: Run test to verify it fails**

Run: `./gradlew test --tests "com.example.wallchanger.wallpaper.LastWallpaperStoreTest"`
Expected: FAIL to compile — `registerRotateRequestListener`/`unregisterRotateRequestListener`/`requestRotate` don't exist yet.

- [ ] **Step 8: Implement rotate-request support**

Replace `app/src/main/java/com/example/wallchanger/wallpaper/LastWallpaperStore.kt`:

```kotlin
package com.example.wallchanger.wallpaper

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri

class LastWallpaperStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun get(): Uri? = prefs.getString(KEY_URI, null)?.let(Uri::parse)

    fun set(uri: Uri) {
        prefs.edit().putString(KEY_URI, uri.toString()).apply()
    }

    fun requestRotate() {
        prefs.edit().putLong(KEY_ROTATE_REQUEST, System.currentTimeMillis()).apply()
    }

    fun registerRotateRequestListener(
        onRotateRequested: () -> Unit,
    ): SharedPreferences.OnSharedPreferenceChangeListener {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_ROTATE_REQUEST) onRotateRequested()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return listener
    }

    fun unregisterRotateRequestListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    private companion object {
        const val PREFS_NAME = "last_wallpaper"
        const val KEY_URI = "uri"
        const val KEY_ROTATE_REQUEST = "rotate_request"
    }
}
```

- [ ] **Step 9: Run tests to verify they pass**

Run: `./gradlew test --tests "com.example.wallchanger.wallpaper.LastWallpaperStoreTest" --tests "com.example.wallchanger.wallpaper.WallpaperUpdaterTest"`
Expected: PASS (5 tests total)

- [ ] **Step 10: Fix now-broken call sites so the module compiles**

`app/src/main/java/com/example/wallchanger/MainActivity.kt` — remove the `wallpaperSetter`/`lastWallpaperStore` args from the `WallpaperUpdater(...)` construction (keep the standalone `lastWallpaperStore` variable, it's still passed to `FolderListScreen`):

```kotlin
val wallpaperUpdater = WallpaperUpdater(
    folderProvider = repository,
    imageSource = DocumentFileImageSource(this),
)
```

Also remove the now-unused `import com.example.wallchanger.wallpaper.SystemWallpaperSetter` line.

`app/src/main/java/com/example/wallchanger/service/WallpaperChangerAccessibilityService.kt` — update the `WallpaperUpdater(...)` construction to match the new constructor and the trigger call to use `pickNext()` (this class is deleted in Task 3, so this is a minimal compile fix, not final behavior):

```kotlin
wallpaperUpdater = WallpaperUpdater(
    folderProvider = repository,
    imageSource = DocumentFileImageSource(this),
)
```

```kotlin
if (!keyguardManager.isKeyguardLocked) return
scope.launch { wallpaperUpdater.pickNext() }
```

Remove the now-unused `import com.example.wallchanger.wallpaper.SystemWallpaperSetter` and `import com.example.wallchanger.wallpaper.LastWallpaperStore` lines from that file.

`app/src/main/java/com/example/wallchanger/ui/FolderListViewModel.kt` — update `applyWallpaperNow` to match the new return type (minimal fix; Task 3 replaces this with final rotate-request logic):

```kotlin
fun applyWallpaperNow(onResult: (Boolean) -> Unit) {
    viewModelScope.launch { onResult(wallpaperUpdater.pickNext() != null) }
}
```

- [ ] **Step 11: Run full test suite and build to verify everything compiles and passes**

Run: `./gradlew test`
Expected: BUILD SUCCESSFUL, all tests pass

- [ ] **Step 12: Commit**

```bash
git add app/src/main/java/com/example/wallchanger/wallpaper/WallpaperUpdater.kt \
        app/src/main/java/com/example/wallchanger/wallpaper/BitmapCropUtil.kt \
        app/src/main/java/com/example/wallchanger/wallpaper/LastWallpaperStore.kt \
        app/src/test/java/com/example/wallchanger/wallpaper/WallpaperUpdaterTest.kt \
        app/src/test/java/com/example/wallchanger/wallpaper/LastWallpaperStoreTest.kt \
        app/src/main/java/com/example/wallchanger/MainActivity.kt \
        app/src/main/java/com/example/wallchanger/service/WallpaperChangerAccessibilityService.kt \
        app/src/main/java/com/example/wallchanger/ui/FolderListViewModel.kt
git rm app/src/main/java/com/example/wallchanger/wallpaper/WallpaperSetter.kt
git commit -m "refactor: slim WallpaperUpdater to pickNext(), extract BitmapCropUtil, add rotate-request support"
```

---

### Task 2: Create `WallChangerWallpaperService` with `RotatingEngine`

**Files:**
- Create: `app/src/main/java/com/example/wallchanger/service/WallChangerWallpaperService.kt`
- Create: `app/src/main/res/xml/wallpaper.xml`
- Modify: `app/src/main/AndroidManifest.xml`

**Interfaces:**
- Consumes: `WallpaperUpdater.pickNext(): Uri?` (Task 1), `BitmapCropUtil.decodeCroppedBitmap(context, uri, w, h): Bitmap?` (Task 1), `LastWallpaperStore.get()/.set(Uri)/.registerRotateRequestListener(() -> Unit)/.unregisterRotateRequestListener(listener)` (Task 1), `FolderRepository` + `AndroidUriPermissionManager` + `AppDatabase` (existing, `data/`), `DocumentFileImageSource` (existing, `wallpaper/ImageSource.kt`).
- Produces: `WallChangerWallpaperService` — a `ComponentName` referencable by the UI in Task 3 as `ComponentName(context, WallChangerWallpaperService::class.java)`.

This task has no meaningful JVM-testable unit — `WallpaperService.Engine` draws to a real `SurfaceHolder` and requires the Android framework. Verification is build-compile plus a manual check (see Task 3's final manual verification, once the UI can activate this live wallpaper).

- [ ] **Step 1: Create the wallpaper descriptor resource**

Create `app/src/main/res/xml/wallpaper.xml`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<wallpaper xmlns:android="http://schemas.android.com/apk/res/android" />
```

- [ ] **Step 2: Register the service in the manifest**

In `app/src/main/AndroidManifest.xml`, add inside `<application>` (leave the existing accessibility `<service>` block in place for now — it's removed in Task 3):

```xml
<service
    android:name=".service.WallChangerWallpaperService"
    android:exported="true"
    android:permission="android.permission.BIND_WALLPAPER">
    <intent-filter>
        <action android:name="android.service.wallpaper.WallpaperService" />
    </intent-filter>
    <meta-data
        android:name="android.service.wallpaper"
        android:resource="@xml/wallpaper" />
</service>
```

- [ ] **Step 3: Implement `WallChangerWallpaperService` and `RotatingEngine`**

Create `app/src/main/java/com/example/wallchanger/service/WallChangerWallpaperService.kt`:

```kotlin
package com.example.wallchanger.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import androidx.core.content.ContextCompat
import com.example.wallchanger.data.AndroidUriPermissionManager
import com.example.wallchanger.data.AppDatabase
import com.example.wallchanger.data.FolderRepository
import com.example.wallchanger.wallpaper.BitmapCropUtil
import com.example.wallchanger.wallpaper.DocumentFileImageSource
import com.example.wallchanger.wallpaper.LastWallpaperStore
import com.example.wallchanger.wallpaper.WallpaperUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class WallChangerWallpaperService : WallpaperService() {
    override fun onCreateEngine(): Engine = RotatingEngine()

    inner class RotatingEngine : Engine() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        private val mainHandler = Handler(Looper.getMainLooper())

        private val lastWallpaperStore = LastWallpaperStore(this@WallChangerWallpaperService)
        private val wallpaperUpdater = WallpaperUpdater(
            folderProvider = FolderRepository(
                AppDatabase.getInstance(this@WallChangerWallpaperService).folderDao(),
                AndroidUriPermissionManager(this@WallChangerWallpaperService),
            ),
            imageSource = DocumentFileImageSource(this@WallChangerWallpaperService),
        )

        private var currentBitmap: Bitmap? = null
        private var rotateRequestListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
        private var receiverRegistered = false

        private val userPresentReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_USER_PRESENT) rotate()
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)

            ContextCompat.registerReceiver(
                this@WallChangerWallpaperService,
                userPresentReceiver,
                IntentFilter(Intent.ACTION_USER_PRESENT),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            receiverRegistered = true

            rotateRequestListener = lastWallpaperStore.registerRotateRequestListener { rotate() }

            lastWallpaperStore.get()?.let { uri -> drawExisting(uri) }
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            currentBitmap?.let { drawStatic(it) }
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) {
            super.onSurfaceRedrawNeeded(holder)
            currentBitmap?.let { drawStatic(it) }
        }

        override fun onDestroy() {
            if (receiverRegistered) {
                this@WallChangerWallpaperService.unregisterReceiver(userPresentReceiver)
                receiverRegistered = false
            }
            rotateRequestListener?.let { lastWallpaperStore.unregisterRotateRequestListener(it) }
            scope.cancel()
            super.onDestroy()
        }

        private fun drawExisting(uri: Uri) {
            scope.launch {
                val frame = surfaceHolder.surfaceFrame
                if (frame.width() <= 0 || frame.height() <= 0) return@launch
                val bitmap = BitmapCropUtil.decodeCroppedBitmap(
                    this@WallChangerWallpaperService,
                    uri,
                    frame.width(),
                    frame.height(),
                ) ?: return@launch
                currentBitmap = bitmap
                drawStatic(bitmap)
            }
        }

        private fun rotate() {
            scope.launch {
                val next = wallpaperUpdater.pickNext() ?: return@launch
                val frame = surfaceHolder.surfaceFrame
                if (frame.width() <= 0 || frame.height() <= 0) return@launch
                val nextBitmap = BitmapCropUtil.decodeCroppedBitmap(
                    this@WallChangerWallpaperService,
                    next,
                    frame.width(),
                    frame.height(),
                ) ?: return@launch

                crossfade(currentBitmap, nextBitmap)
                currentBitmap = nextBitmap
                lastWallpaperStore.set(next)
            }
        }

        private fun crossfade(from: Bitmap?, to: Bitmap) {
            if (from == null) {
                drawStatic(to)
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
                    } finally {
                        surfaceHolder.unlockCanvasAndPost(canvas)
                    }
                }, frameIndex * frameDurationMs)
            }
        }

        private fun drawStatic(bitmap: Bitmap) {
            val canvas: Canvas = surfaceHolder.lockCanvas() ?: return
            try {
                canvas.drawBitmap(bitmap, 0f, 0f, null)
            } finally {
                surfaceHolder.unlockCanvasAndPost(canvas)
            }
        }
    }
}
```

- [ ] **Step 4: Run build to verify it compiles**

Run: `./gradlew compileDebugKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/example/wallchanger/service/WallChangerWallpaperService.kt \
        app/src/main/res/xml/wallpaper.xml \
        app/src/main/AndroidManifest.xml
git commit -m "feat: add WallChangerWallpaperService live wallpaper engine"
```

---

### Task 3: Remove accessibility-service mechanism, wire UI/ViewModel to the live wallpaper

**Files:**
- Create: `app/src/main/java/com/example/wallchanger/wallpaper/LiveWallpaperStatus.kt`
- Modify: `app/src/main/java/com/example/wallchanger/ui/FolderListViewModel.kt`
- Modify: `app/src/main/java/com/example/wallchanger/ui/FolderListScreen.kt`
- Modify: `app/src/main/java/com/example/wallchanger/MainActivity.kt`
- Modify: `app/src/main/AndroidManifest.xml`
- Delete: `app/src/main/java/com/example/wallchanger/service/WallpaperChangerAccessibilityService.kt`
- Delete: `app/src/main/res/xml/accessibility_service_config.xml`

**Interfaces:**
- Consumes: `WallChangerWallpaperService` (Task 2, for `ComponentName` comparison), `LastWallpaperStore.requestRotate()`/`.set(Uri)` (Task 1), `WallpaperUpdater.pickNext(): Uri?` (Task 1).
- Produces: `fun isWallChangerLiveWallpaperActive(context: Context): Boolean` — used by both `FolderListScreen` and `MainActivity` (passed into the `FolderListViewModel` constructor as a lambda).

- [ ] **Step 1: Create the shared live-wallpaper-active check**

Create `app/src/main/java/com/example/wallchanger/wallpaper/LiveWallpaperStatus.kt`:

```kotlin
package com.example.wallchanger.wallpaper

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import com.example.wallchanger.service.WallChangerWallpaperService

fun isWallChangerLiveWallpaperActive(context: Context): Boolean {
    val activeComponent = WallpaperManager.getInstance(context).wallpaperInfo?.component
    return activeComponent == ComponentName(context, WallChangerWallpaperService::class.java)
}
```

- [ ] **Step 2: Update `FolderListViewModel` to use the live wallpaper for "refresh now"**

Replace `app/src/main/java/com/example/wallchanger/ui/FolderListViewModel.kt`:

```kotlin
package com.example.wallchanger.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.wallchanger.data.FolderRepository
import com.example.wallchanger.data.WatchedFolder
import com.example.wallchanger.wallpaper.LastWallpaperStore
import com.example.wallchanger.wallpaper.WallpaperUpdater
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FolderListViewModel(
    private val repository: FolderRepository,
    private val wallpaperUpdater: WallpaperUpdater,
    private val lastWallpaperStore: LastWallpaperStore,
    private val isLiveWallpaperActive: () -> Boolean,
) : ViewModel() {
    val folders: StateFlow<List<WatchedFolder>> = repository.observeFolders()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun addFolder(uri: Uri, displayName: String) {
        viewModelScope.launch { repository.addFolder(uri, displayName) }
    }

    fun removeFolder(uri: Uri) {
        viewModelScope.launch { repository.removeFolder(uri) }
    }

    fun setEnabled(uri: Uri, enabled: Boolean) {
        viewModelScope.launch { repository.setEnabled(uri, enabled) }
    }

    fun applyWallpaperNow(onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            if (isLiveWallpaperActive()) {
                lastWallpaperStore.requestRotate()
                onResult(true)
            } else {
                val next = wallpaperUpdater.pickNext()
                if (next != null) lastWallpaperStore.set(next)
                onResult(next != null)
            }
        }
    }
}
```

- [ ] **Step 3: Update `FolderListScreen` enabled-check and enable dialog**

In `app/src/main/java/com/example/wallchanger/ui/FolderListScreen.kt`:

Replace the `isAutoWallpaperEnabled` function and its import:

```kotlin
private fun isAutoWallpaperEnabled(context: android.content.Context): Boolean =
    isWallChangerLiveWallpaperActive(context)
```

Replace `import com.example.wallchanger.service.WallpaperChangerAccessibilityService` with:

```kotlin
import android.app.WallpaperManager
import android.content.ComponentName
import com.example.wallchanger.service.WallChangerWallpaperService
import com.example.wallchanger.wallpaper.isWallChangerLiveWallpaperActive
```

Replace the enable dialog's `confirmButton` body (the block launching `Settings.ACTION_ACCESSIBILITY_SETTINGS`):

```kotlin
confirmButton = {
    Button(onClick = {
        showEnableDialog = false
        val componentName = ComponentName(context, WallChangerWallpaperService::class.java)
        context.startActivity(
            Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
                putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, componentName)
            },
        )
    }) {
        Text("Continue")
    }
},
```

Update the dialog's explanatory text:

```kotlin
text = {
    Text("This sets WallChanger as your live wallpaper so it can rotate images automatically.")
},
```

Remove the now-unused `import android.provider.Settings` if `Settings` is no longer referenced elsewhere in the file.

- [ ] **Step 4: Update `MainActivity` to wire the new `FolderListViewModel` dependencies**

Replace `app/src/main/java/com/example/wallchanger/MainActivity.kt`:

```kotlin
package com.example.wallchanger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.example.wallchanger.data.AndroidUriPermissionManager
import com.example.wallchanger.data.AppDatabase
import com.example.wallchanger.data.FolderRepository
import com.example.wallchanger.ui.FolderListScreen
import com.example.wallchanger.ui.FolderListViewModel
import com.example.wallchanger.ui.theme.WallChangerTheme
import com.example.wallchanger.wallpaper.DocumentFileImageSource
import com.example.wallchanger.wallpaper.LastWallpaperStore
import com.example.wallchanger.wallpaper.WallpaperUpdater
import com.example.wallchanger.wallpaper.isWallChangerLiveWallpaperActive

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val repository = FolderRepository(
            AppDatabase.getInstance(this).folderDao(),
            AndroidUriPermissionManager(this),
        )
        val lastWallpaperStore = LastWallpaperStore(this)
        val wallpaperUpdater = WallpaperUpdater(
            folderProvider = repository,
            imageSource = DocumentFileImageSource(this),
        )
        val viewModel = FolderListViewModel(
            repository = repository,
            wallpaperUpdater = wallpaperUpdater,
            lastWallpaperStore = lastWallpaperStore,
            isLiveWallpaperActive = { isWallChangerLiveWallpaperActive(this) },
        )

        setContent {
            WallChangerTheme {
                FolderListScreen(
                    viewModel = viewModel,
                    lastWallpaperStore = lastWallpaperStore,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
```

- [ ] **Step 5: Remove the accessibility-service mechanism**

Delete `app/src/main/java/com/example/wallchanger/service/WallpaperChangerAccessibilityService.kt` and `app/src/main/res/xml/accessibility_service_config.xml`.

In `app/src/main/AndroidManifest.xml`, remove the `<uses-permission android:name="android.permission.SET_WALLPAPER" />` line and the entire `<service android:name=".service.WallpaperChangerAccessibilityService" ...>...</service>` block (keep the `WallChangerWallpaperService` block added in Task 2).

- [ ] **Step 6: Run full build and test suite**

Run: `./gradlew test`
Expected: BUILD SUCCESSFUL, all tests pass

Run: `./gradlew lint`
Expected: no new errors (warnings about the removed `accessibility_service_description` string resource, if any, should be cleaned up — check `app/src/main/res/values/strings.xml` for `accessibility_service_description` and remove it if now unused)

- [ ] **Step 7: Commit**

```bash
git add app/src/main/java/com/example/wallchanger/wallpaper/LiveWallpaperStatus.kt \
        app/src/main/java/com/example/wallchanger/ui/FolderListViewModel.kt \
        app/src/main/java/com/example/wallchanger/ui/FolderListScreen.kt \
        app/src/main/java/com/example/wallchanger/MainActivity.kt \
        app/src/main/AndroidManifest.xml \
        app/src/main/res/values/strings.xml
git rm app/src/main/java/com/example/wallchanger/service/WallpaperChangerAccessibilityService.kt \
       app/src/main/res/xml/accessibility_service_config.xml
git commit -m "feat: switch UI to live wallpaper activation, remove accessibility service"
```

- [ ] **Step 8: Manual verification (device/emulator)**

1. Install the app (`./gradlew installDebug`), open it, tap "Turn on auto wallpaper" → confirm the system live-wallpaper-set flow appears with no accessibility settings screen involved, and no permission prompt.
2. Confirm `isAutoWallpaperEnabled` now shows the button hidden (live wallpaper active).
3. Lock and unlock the device repeatedly — confirm the wallpaper rotates with a visible crossfade, only ever showing images from enabled folders.
4. Tap "Refresh now" — confirm the wallpaper rotates immediately, and the in-app preview thumbnail updates.
5. Disable all folders but one, repeat step 3, confirm only that folder's images appear.
6. Reboot the device without reopening the app, unlock it — confirm rotation-on-unlock still works.

---

## Acceptance Criteria Traceability

1. No `SET_WALLPAPER`/`BIND_ACCESSIBILITY_SERVICE` in manifest → Task 3, Step 5.
2. One-tap live wallpaper activation → Task 3, Step 3.
3. `isAutoWallpaperEnabled` reflects live wallpaper state → Task 3, Steps 1 & 3.
4. Unlock rotates wallpaper with crossfade, enabled-folders-only → Task 2, Step 3 (`RotatingEngine.rotate()`); manual check in Task 3, Step 8.
5. "Refresh now" rotates live / updates preview when inactive → Task 3, Step 2; manual check in Task 3, Step 8.
6. Survives reboot → inherent to `WallpaperService` being system-managed once active; manual check in Task 3, Step 8.
7. `WallpaperUpdater.pickNext()` unit tests pass → Task 1, Step 9.
