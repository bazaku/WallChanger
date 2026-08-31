# Wallpaper Changer Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build an app that lets the user add/toggle multiple image folders and automatically sets a random image from an enabled folder as the wallpaper (home + lock screen) every time the device screen locks, surviving reboot with no manual relaunch.

**Architecture:** SAF folder picking + Room-backed folder list with per-folder enable toggle; an `AccessibilityService` (enabled once via Settings, auto-persists across reboot) listens for `ACTION_SCREEN_OFF`, confirms the keyguard is locked, then a `WallpaperUpdater` picks a random enabled folder → random image inside it → sets it via `WallpaperManager`. Compose UI manages the folder list and shows accessibility-service status.

**Tech Stack:** Kotlin, Jetpack Compose, Room, Kotlin Coroutines/Flow, Android `DocumentFile`/SAF, `AccessibilityService`, `WallpaperManager`.

**Spec:** `docs/superpowers/specs/2026-08-31-wallpaper-changer-design.md`

## Global Constraints

- `minSdk 26`, `targetSdk`/`compileSdk 37`, Kotlin 2.2.10, AGP 9.3.2 (existing project floor — do not lower).
- No `READ_EXTERNAL_STORAGE`/`MANAGE_EXTERNAL_STORAGE` permissions — SAF only.
- No foreground service, no persistent notification — `AccessibilityService` only, per approved spec.
- Package root: `com.example.wallchanger`.
- Dependency versions go in `gradle/libs.versions.toml`, referenced via `libs.*` in `app/build.gradle.kts` — never inline coordinates (per project `CLAUDE.md`).
- Folder pick order for wallpaper selection: pick random **enabled folder first**, then random **image inside it** — never a merged pool across folders.

---

## Task 1: Data layer — Room entity, DAO, database

**Files:**
- Create: `app/src/main/java/com/example/wallchanger/data/WatchedFolder.kt`
- Create: `app/src/main/java/com/example/wallchanger/data/FolderDao.kt`
- Create: `app/src/main/java/com/example/wallchanger/data/AppDatabase.kt`
- Test: `app/src/androidTest/java/com/example/wallchanger/data/FolderDaoTest.kt`
- Modify: `gradle/libs.versions.toml`
- Modify: `app/build.gradle.kts`

**Interfaces:**
- Produces: `WatchedFolder(uri: String, displayName: String, enabled: Boolean)`; `FolderDao` with `fun observeAll(): Flow<List<WatchedFolder>>`, `suspend fun getEnabled(): List<WatchedFolder>`, `suspend fun insert(folder: WatchedFolder)`, `suspend fun delete(uri: String)`, `suspend fun setEnabled(uri: String, enabled: Boolean)`; `AppDatabase` (Room `RoomDatabase` with `fun folderDao(): FolderDao`, singleton via `AppDatabase.getInstance(context: Context): AppDatabase`).

- [ ] **Step 1: Add Room + KSP to the version catalog**

Edit `gradle/libs.versions.toml`:

```toml
[versions]
agp = "9.3.2"
coreKtx = "1.10.1"
junit = "4.13.2"
junitVersion = "1.1.5"
espressoCore = "3.5.1"
lifecycleRuntimeKtx = "2.6.1"
activityCompose = "1.8.0"
kotlin = "2.2.10"
composeBom = "2026.02.01"
room = "2.6.1"
ksp = "2.2.10-2.0.2"

[libraries]
androidx-core-ktx = { group = "androidx.core", name = "core-ktx", version.ref = "coreKtx" }
junit = { group = "junit", name = "junit", version.ref = "junit" }
androidx-junit = { group = "androidx.test.ext", name = "junit", version.ref = "junitVersion" }
androidx-espresso-core = { group = "androidx.test.espresso", name = "espresso-core", version.ref = "espressoCore" }
androidx-lifecycle-runtime-ktx = { group = "androidx.lifecycle", name = "lifecycle-runtime-ktx", version.ref = "lifecycleRuntimeKtx" }
androidx-activity-compose = { group = "androidx.activity", name = "activity-compose", version.ref = "activityCompose" }
androidx-compose-bom = { group = "androidx.compose", name = "compose-bom", version.ref = "composeBom" }
androidx-compose-ui = { group = "androidx.compose.ui", name = "ui" }
androidx-compose-ui-graphics = { group = "androidx.compose.ui", name = "ui-graphics" }
androidx-compose-ui-tooling = { group = "androidx.compose.ui", name = "ui-tooling" }
androidx-compose-ui-tooling-preview = { group = "androidx.compose.ui", name = "ui-tooling-preview" }
androidx-compose-ui-test-manifest = { group = "androidx.compose.ui", name = "ui-test-manifest" }
androidx-compose-ui-test-junit4 = { group = "androidx.compose.ui", name = "ui-test-junit4" }
androidx-compose-material3 = { group = "androidx.compose.material3", name = "material3" }
androidx-room-runtime = { group = "androidx.room", name = "room-runtime", version.ref = "room" }
androidx-room-ktx = { group = "androidx.room", name = "room-ktx", version.ref = "room" }
androidx-room-compiler = { group = "androidx.room", name = "room-compiler", version.ref = "room" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }
```

Note: `ksp` version must match the `kotlin` version's compatible KSP release (`<kotlinVersion>-<kspRevision>`). `2.2.10-2.0.2` is the current best-known match for Kotlin 2.2.10 — if Gradle sync reports no matching KSP version, check https://github.com/google/ksp/releases for the exact revision paired with `2.2.10` and update only the `ksp` version string.

- [ ] **Step 2: Wire the KSP plugin and Room dependencies into the app module**

Edit `app/build.gradle.kts`:

```kotlin
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// ... (android { ... } block unchanged) ...

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
```

- [ ] **Step 3: Write the entity**

Create `app/src/main/java/com/example/wallchanger/data/WatchedFolder.kt`:

```kotlin
package com.example.wallchanger.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "watched_folders")
data class WatchedFolder(
    @PrimaryKey val uri: String,
    val displayName: String,
    val enabled: Boolean = true,
)
```

- [ ] **Step 4: Write the DAO**

Create `app/src/main/java/com/example/wallchanger/data/FolderDao.kt`:

```kotlin
package com.example.wallchanger.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FolderDao {
    @Query("SELECT * FROM watched_folders")
    fun observeAll(): Flow<List<WatchedFolder>>

    @Query("SELECT * FROM watched_folders WHERE enabled = 1")
    suspend fun getEnabled(): List<WatchedFolder>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(folder: WatchedFolder)

    @Query("DELETE FROM watched_folders WHERE uri = :uri")
    suspend fun delete(uri: String)

    @Query("UPDATE watched_folders SET enabled = :enabled WHERE uri = :uri")
    suspend fun setEnabled(uri: String, enabled: Boolean)
}
```

- [ ] **Step 5: Write the database holder**

Create `app/src/main/java/com/example/wallchanger/data/AppDatabase.kt`:

```kotlin
package com.example.wallchanger.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [WatchedFolder::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun folderDao(): FolderDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "wallchanger.db",
                ).build().also { instance = it }
            }
    }
}
```

- [ ] **Step 6: Write the instrumented DAO test**

Create `app/src/androidTest/java/com/example/wallchanger/data/FolderDaoTest.kt`:

```kotlin
package com.example.wallchanger.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FolderDaoTest {
    private lateinit var db: AppDatabase
    private lateinit var dao: FolderDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.folderDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun insertAndObserveAll_returnsInsertedFolder() = runBlocking {
        dao.insert(WatchedFolder(uri = "content://a", displayName = "A", enabled = true))

        val all = dao.observeAll().first()

        assertEquals(1, all.size)
        assertEquals("content://a", all[0].uri)
    }

    @Test
    fun getEnabled_excludesDisabledFolders() = runBlocking {
        dao.insert(WatchedFolder(uri = "content://a", displayName = "A", enabled = true))
        dao.insert(WatchedFolder(uri = "content://b", displayName = "B", enabled = false))

        val enabled = dao.getEnabled()

        assertEquals(1, enabled.size)
        assertEquals("content://a", enabled[0].uri)
    }

    @Test
    fun setEnabled_togglesFlag() = runBlocking {
        dao.insert(WatchedFolder(uri = "content://a", displayName = "A", enabled = true))

        dao.setEnabled("content://a", false)

        assertEquals(0, dao.getEnabled().size)
    }

    @Test
    fun delete_removesFolder() = runBlocking {
        dao.insert(WatchedFolder(uri = "content://a", displayName = "A", enabled = true))

        dao.delete("content://a")

        assertEquals(0, dao.observeAll().first().size)
    }
}
```

- [ ] **Step 7: Run the instrumented tests to verify they pass**

Run: `./gradlew connectedAndroidTest --tests "com.example.wallchanger.data.FolderDaoTest"`
Expected: all 4 tests PASS (requires a connected device/emulator).

- [ ] **Step 8: Commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts app/src/main/java/com/example/wallchanger/data/WatchedFolder.kt app/src/main/java/com/example/wallchanger/data/FolderDao.kt app/src/main/java/com/example/wallchanger/data/AppDatabase.kt app/src/androidTest/java/com/example/wallchanger/data/FolderDaoTest.kt
git commit -m "feat: add Room data layer for watched folders"
```

---

## Task 2: Random pick logic (pure functions)

**Files:**
- Create: `app/src/main/java/com/example/wallchanger/wallpaper/RandomPick.kt`
- Test: `app/src/test/java/com/example/wallchanger/wallpaper/RandomPickTest.kt`

**Interfaces:**
- Consumes: `WatchedFolder` from Task 1 (`data/WatchedFolder.kt`).
- Produces: `fun <T> pickRandom(items: List<T>): T?` — used by both folder and image selection (folder list is `List<WatchedFolder>`, image list is `List<android.net.Uri>`, so one generic function covers both without duplicating logic).

- [ ] **Step 1: Write the failing tests**

Create `app/src/test/java/com/example/wallchanger/wallpaper/RandomPickTest.kt`:

```kotlin
package com.example.wallchanger.wallpaper

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RandomPickTest {
    @Test
    fun pickRandom_emptyList_returnsNull() {
        val result = pickRandom(emptyList<String>())

        assertNull(result)
    }

    @Test
    fun pickRandom_singleItem_returnsThatItem() {
        val result = pickRandom(listOf("only"))

        assertTrue(result == "only")
    }

    @Test
    fun pickRandom_multipleItems_returnsMember() {
        val items = listOf("a", "b", "c")

        val result = pickRandom(items)

        assertTrue(result in items)
    }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew test --tests "com.example.wallchanger.wallpaper.RandomPickTest"`
Expected: FAIL — `pickRandom` is unresolved.

- [ ] **Step 3: Write the implementation**

Create `app/src/main/java/com/example/wallchanger/wallpaper/RandomPick.kt`:

```kotlin
package com.example.wallchanger.wallpaper

fun <T> pickRandom(items: List<T>): T? =
    if (items.isEmpty()) null else items.random()
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew test --tests "com.example.wallchanger.wallpaper.RandomPickTest"`
Expected: all 3 tests PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/example/wallchanger/wallpaper/RandomPick.kt app/src/test/java/com/example/wallchanger/wallpaper/RandomPickTest.kt
git commit -m "feat: add pure random-pick helper for folder/image selection"
```

---

## Task 3: Folder repository (SAF permission handling + DAO wrapper)

**Files:**
- Create: `app/src/main/java/com/example/wallchanger/data/UriPermissionManager.kt`
- Create: `app/src/main/java/com/example/wallchanger/data/FolderRepository.kt`
- Test: `app/src/test/java/com/example/wallchanger/data/FolderRepositoryTest.kt`

**Interfaces:**
- Consumes: `FolderDao`, `WatchedFolder` from Task 1.
- Produces: `interface UriPermissionManager { fun persist(uri: Uri); fun release(uri: Uri) }` and `class AndroidUriPermissionManager(context: Context) : UriPermissionManager`; `interface FolderProvider { fun observeFolders(): Flow<List<WatchedFolder>>; suspend fun getEnabledFolders(): List<WatchedFolder> }` and `class FolderRepository(dao: FolderDao, permissionManager: UriPermissionManager) : FolderProvider` with additional `suspend fun addFolder(uri: Uri, displayName: String)`, `suspend fun removeFolder(uri: Uri)`, `suspend fun setEnabled(uri: Uri, enabled: Boolean)`. `FolderProvider` is the type Task 4's `WallpaperUpdater` and Task 6's `FolderListViewModel` depend on.

- [ ] **Step 1: Write the failing repository tests (against fakes, no Room/Android needed)**

Create `app/src/test/java/com/example/wallchanger/data/FolderRepositoryTest.kt`:

```kotlin
package com.example.wallchanger.data

import android.net.Uri
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

private class FakeFolderDao : FolderDao {
    val folders = MutableStateFlow<List<WatchedFolder>>(emptyList())

    override fun observeAll(): Flow<List<WatchedFolder>> = folders

    override suspend fun getEnabled(): List<WatchedFolder> =
        folders.value.filter { it.enabled }

    override suspend fun insert(folder: WatchedFolder) {
        folders.value = folders.value.filterNot { it.uri == folder.uri } + folder
    }

    override suspend fun delete(uri: String) {
        folders.value = folders.value.filterNot { it.uri == uri }
    }

    override suspend fun setEnabled(uri: String, enabled: Boolean) {
        folders.value = folders.value.map {
            if (it.uri == uri) it.copy(enabled = enabled) else it
        }
    }
}

private class FakeUriPermissionManager : UriPermissionManager {
    val persisted = mutableListOf<Uri>()
    val released = mutableListOf<Uri>()

    override fun persist(uri: Uri) {
        persisted += uri
    }

    override fun release(uri: Uri) {
        released += uri
    }
}

class FolderRepositoryTest {
    private fun mockUri(value: String): Uri {
        val uri = mock(Uri::class.java)
        `when`(uri.toString()).thenReturn(value)
        return uri
    }

    @Test
    fun addFolder_persistsPermissionAndInsertsRow() = runBlocking {
        val dao = FakeFolderDao()
        val permissions = FakeUriPermissionManager()
        val repository = FolderRepository(dao, permissions)
        val uri = mockUri("content://a")

        repository.addFolder(uri, "A")

        assertEquals(listOf(uri), permissions.persisted)
        assertEquals(1, dao.getEnabled().size)
        assertEquals("A", dao.getEnabled()[0].displayName)
    }

    @Test
    fun removeFolder_releasesPermissionAndDeletesRow() = runBlocking {
        val dao = FakeFolderDao()
        val permissions = FakeUriPermissionManager()
        val repository = FolderRepository(dao, permissions)
        val uri = mockUri("content://a")
        repository.addFolder(uri, "A")

        repository.removeFolder(uri)

        assertEquals(listOf(uri), permissions.released)
        assertTrue(dao.getEnabled().isEmpty())
    }

    @Test
    fun getEnabledFolders_delegatesToDao() = runBlocking {
        val dao = FakeFolderDao()
        val permissions = FakeUriPermissionManager()
        val repository = FolderRepository(dao, permissions)
        repository.addFolder(mockUri("content://a"), "A")
        repository.setEnabled(mockUri("content://a"), false)

        val enabled = repository.getEnabledFolders()

        assertTrue(enabled.isEmpty())
    }
}
```

- [ ] **Step 2: Add Mockito test dependency and run tests to verify they fail**

Edit `gradle/libs.versions.toml`, add to `[versions]`: `mockitoCore = "5.11.0"`, and to `[libraries]`: `mockito-core = { group = "org.mockito", name = "mockito-core", version.ref = "mockitoCore" }`.

Edit `app/build.gradle.kts`, add under `testImplementation(libs.junit)`:

```kotlin
    testImplementation(libs.mockito.core)
```

Run: `./gradlew test --tests "com.example.wallchanger.data.FolderRepositoryTest"`
Expected: FAIL — `UriPermissionManager` and `FolderRepository` unresolved.

- [ ] **Step 3: Write `UriPermissionManager`**

Create `app/src/main/java/com/example/wallchanger/data/UriPermissionManager.kt`:

```kotlin
package com.example.wallchanger.data

import android.content.Context
import android.content.Intent
import android.net.Uri

interface UriPermissionManager {
    fun persist(uri: Uri)
    fun release(uri: Uri)
}

class AndroidUriPermissionManager(private val context: Context) : UriPermissionManager {
    override fun persist(uri: Uri) {
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
    }

    override fun release(uri: Uri) {
        context.contentResolver.releasePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
    }
}
```

- [ ] **Step 4: Write `FolderRepository`**

Create `app/src/main/java/com/example/wallchanger/data/FolderRepository.kt`:

```kotlin
package com.example.wallchanger.data

import android.net.Uri
import kotlinx.coroutines.flow.Flow

interface FolderProvider {
    fun observeFolders(): Flow<List<WatchedFolder>>
    suspend fun getEnabledFolders(): List<WatchedFolder>
}

class FolderRepository(
    private val dao: FolderDao,
    private val permissionManager: UriPermissionManager,
) : FolderProvider {
    override fun observeFolders(): Flow<List<WatchedFolder>> = dao.observeAll()

    override suspend fun getEnabledFolders(): List<WatchedFolder> = dao.getEnabled()

    suspend fun addFolder(uri: Uri, displayName: String) {
        permissionManager.persist(uri)
        dao.insert(WatchedFolder(uri = uri.toString(), displayName = displayName, enabled = true))
    }

    suspend fun removeFolder(uri: Uri) {
        permissionManager.release(uri)
        dao.delete(uri.toString())
    }

    suspend fun setEnabled(uri: Uri, enabled: Boolean) {
        dao.setEnabled(uri.toString(), enabled)
    }
}
```

- [ ] **Step 5: Run tests to verify they pass**

Run: `./gradlew test --tests "com.example.wallchanger.data.FolderRepositoryTest"`
Expected: all 3 tests PASS.

- [ ] **Step 6: Commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts app/src/main/java/com/example/wallchanger/data/UriPermissionManager.kt app/src/main/java/com/example/wallchanger/data/FolderRepository.kt app/src/test/java/com/example/wallchanger/data/FolderRepositoryTest.kt
git commit -m "feat: add folder repository wrapping SAF permissions and DAO"
```

---

## Task 4: Wallpaper updater (image listing + wallpaper set logic)

**Files:**
- Create: `app/src/main/java/com/example/wallchanger/wallpaper/ImageSource.kt`
- Create: `app/src/main/java/com/example/wallchanger/wallpaper/WallpaperSetter.kt`
- Create: `app/src/main/java/com/example/wallchanger/wallpaper/WallpaperUpdater.kt`
- Test: `app/src/test/java/com/example/wallchanger/wallpaper/WallpaperUpdaterTest.kt`
- Modify: `app/src/main/AndroidManifest.xml`

**Interfaces:**
- Consumes: `FolderProvider`, `WatchedFolder` (Task 3); `pickRandom` (Task 2).
- Produces: `interface ImageSource { fun listImages(folderUri: Uri): List<Uri> }` and `class DocumentFileImageSource(context: Context) : ImageSource`; `interface WallpaperSetter { fun setWallpaper(imageUri: Uri): Boolean }` and `class SystemWallpaperSetter(context: Context) : WallpaperSetter`; `class WallpaperUpdater(folderProvider: FolderProvider, imageSource: ImageSource, wallpaperSetter: WallpaperSetter)` with `suspend fun updateWallpaper(): Boolean` — this is the entry point Task 5's accessibility service calls.

- [ ] **Step 1: Write the failing tests (fakes for all three collaborators)**

Create `app/src/test/java/com/example/wallchanger/wallpaper/WallpaperUpdaterTest.kt`:

```kotlin
package com.example.wallchanger.wallpaper

import android.net.Uri
import com.example.wallchanger.data.FolderProvider
import com.example.wallchanger.data.WatchedFolder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

private class FakeFolderProvider(private val enabled: List<WatchedFolder>) : FolderProvider {
    override fun observeFolders(): Flow<List<WatchedFolder>> = flowOf(enabled)
    override suspend fun getEnabledFolders(): List<WatchedFolder> = enabled
}

private class FakeImageSource(private val imagesByFolder: Map<String, List<Uri>>) : ImageSource {
    override fun listImages(folderUri: Uri): List<Uri> =
        imagesByFolder[folderUri.toString()].orEmpty()
}

private class FakeWallpaperSetter(private val succeeds: Boolean = true) : WallpaperSetter {
    var lastImageUri: Uri? = null

    override fun setWallpaper(imageUri: Uri): Boolean {
        lastImageUri = imageUri
        return succeeds
    }
}

class WallpaperUpdaterTest {
    private fun mockUri(value: String): Uri {
        val uri = mock(Uri::class.java)
        `when`(uri.toString()).thenReturn(value)
        return uri
    }

    @Test
    fun updateWallpaper_noEnabledFolders_returnsFalse() = runBlocking {
        val updater = WallpaperUpdater(
            folderProvider = FakeFolderProvider(emptyList()),
            imageSource = FakeImageSource(emptyMap()),
            wallpaperSetter = FakeWallpaperSetter(),
        )

        val result = updater.updateWallpaper()

        assertFalse(result)
    }

    @Test
    fun updateWallpaper_enabledFolderHasNoImages_returnsFalse() = runBlocking {
        val folderUri = "content://folder-a"
        val updater = WallpaperUpdater(
            folderProvider = FakeFolderProvider(
                listOf(WatchedFolder(uri = folderUri, displayName = "A", enabled = true)),
            ),
            imageSource = FakeImageSource(mapOf(folderUri to emptyList())),
            wallpaperSetter = FakeWallpaperSetter(),
        )

        val result = updater.updateWallpaper()

        assertFalse(result)
    }

    @Test
    fun updateWallpaper_enabledFolderWithImages_setsWallpaperFromThatFolder() = runBlocking {
        val folderUri = "content://folder-a"
        val imageUri = mockUri("content://folder-a/img1.jpg")
        val setter = FakeWallpaperSetter()
        val updater = WallpaperUpdater(
            folderProvider = FakeFolderProvider(
                listOf(WatchedFolder(uri = folderUri, displayName = "A", enabled = true)),
            ),
            imageSource = FakeImageSource(mapOf(folderUri to listOf(imageUri))),
            wallpaperSetter = setter,
        )

        val result = updater.updateWallpaper()

        assertTrue(result)
        assertTrue(setter.lastImageUri === imageUri)
    }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew test --tests "com.example.wallchanger.wallpaper.WallpaperUpdaterTest"`
Expected: FAIL — `ImageSource`, `WallpaperSetter`, `WallpaperUpdater` unresolved.

- [ ] **Step 3: Write `ImageSource`**

Create `app/src/main/java/com/example/wallchanger/wallpaper/ImageSource.kt`:

```kotlin
package com.example.wallchanger.wallpaper

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile

interface ImageSource {
    fun listImages(folderUri: Uri): List<Uri>
}

class DocumentFileImageSource(private val context: Context) : ImageSource {
    override fun listImages(folderUri: Uri): List<Uri> {
        val folder = DocumentFile.fromTreeUri(context, folderUri) ?: return emptyList()
        return folder.listFiles()
            .filter { it.isFile && (it.type?.startsWith("image/") == true) }
            .map { it.uri }
    }
}
```

Note: `DocumentFile.fromTreeUri` requires the `androidx.documentfile:documentfile` artifact. Add it to `gradle/libs.versions.toml` (`[versions]`: `documentfile = "1.0.1"`; `[libraries]`: `androidx-documentfile = { group = "androidx.documentfile", name = "documentfile", version.ref = "documentfile" }`) and to `app/build.gradle.kts` dependencies: `implementation(libs.androidx.documentfile)`.

- [ ] **Step 4: Write `WallpaperSetter`**

Create `app/src/main/java/com/example/wallchanger/wallpaper/WallpaperSetter.kt`:

```kotlin
package com.example.wallchanger.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import java.io.IOException

class SystemWallpaperSetter(private val context: Context) : WallpaperSetter {
    override fun setWallpaper(imageUri: Uri): Boolean {
        return try {
            context.contentResolver.openInputStream(imageUri)?.use { input ->
                val bytes = input.readBytes()
                val sampled = decodeSampled(bytes)
                WallpaperManager.getInstance(context).setStream(
                    sampled,
                    null,
                    true,
                    WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK,
                )
                true
            } ?: false
        } catch (e: IOException) {
            Log.w(TAG, "Failed to set wallpaper from $imageUri", e)
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "Lost permission for $imageUri", e)
            false
        }
    }

    private fun decodeSampled(bytes: ByteArray): java.io.InputStream {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)

        val displayMetrics = context.resources.displayMetrics
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > displayMetrics.widthPixels * 2 ||
            bounds.outHeight / sampleSize > displayMetrics.heightPixels * 2
        ) {
            sampleSize *= 2
        }

        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        val output = java.io.ByteArrayOutputStream()
        bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, output)
        return java.io.ByteArrayInputStream(output.toByteArray())
    }

    private companion object {
        const val TAG = "SystemWallpaperSetter"
    }
}

interface WallpaperSetter {
    fun setWallpaper(imageUri: Uri): Boolean
}
```

- [ ] **Step 5: Write `WallpaperUpdater`**

Create `app/src/main/java/com/example/wallchanger/wallpaper/WallpaperUpdater.kt`:

```kotlin
package com.example.wallchanger.wallpaper

import com.example.wallchanger.data.FolderProvider

class WallpaperUpdater(
    private val folderProvider: FolderProvider,
    private val imageSource: ImageSource,
    private val wallpaperSetter: WallpaperSetter,
) {
    suspend fun updateWallpaper(): Boolean {
        val folder = pickRandom(folderProvider.getEnabledFolders()) ?: return false
        val image = pickRandom(imageSource.listImages(android.net.Uri.parse(folder.uri))) ?: return false
        return wallpaperSetter.setWallpaper(image)
    }
}
```

- [ ] **Step 6: Add `SET_WALLPAPER` permission**

Edit `app/src/main/AndroidManifest.xml`, add before `<application`:

```xml
    <uses-permission android:name="android.permission.SET_WALLPAPER" />
```

- [ ] **Step 7: Run tests to verify they pass**

Run: `./gradlew test --tests "com.example.wallchanger.wallpaper.WallpaperUpdaterTest"`
Expected: all 3 tests PASS.

- [ ] **Step 8: Commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts app/src/main/AndroidManifest.xml app/src/main/java/com/example/wallchanger/wallpaper/ImageSource.kt app/src/main/java/com/example/wallchanger/wallpaper/WallpaperSetter.kt app/src/main/java/com/example/wallchanger/wallpaper/WallpaperUpdater.kt app/src/test/java/com/example/wallchanger/wallpaper/WallpaperUpdaterTest.kt
git commit -m "feat: add wallpaper updater with SET_WALLPAPER permission"
```

---

## Task 5: Accessibility service — screen-lock trigger

**Files:**
- Create: `app/src/main/java/com/example/wallchanger/service/WallpaperChangerAccessibilityService.kt`
- Create: `app/src/main/res/xml/accessibility_service_config.xml`
- Create: `app/src/main/res/values/strings.xml` (modify — add description string)
- Modify: `app/src/main/AndroidManifest.xml`

**Interfaces:**
- Consumes: `WallpaperUpdater` (Task 4), `FolderRepository`/`AndroidUriPermissionManager` (Task 3), `AppDatabase` (Task 1), `DocumentFileImageSource`/`SystemWallpaperSetter` (Task 4).
- Produces: `WallpaperChangerAccessibilityService` (no methods other consumers depend on — it is the leaf that wires everything together and reacts to system events).

There is no automated test for this task: `AccessibilityService` lifecycle and `ACTION_SCREEN_OFF`/keyguard behavior require real device state (screen lock, accessibility settings) that JVM and standard instrumented tests cannot simulate reliably. Verification is manual, listed in the steps below.

- [ ] **Step 1: Write the accessibility service config**

Create `app/src/main/res/xml/accessibility_service_config.xml`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<accessibility-service xmlns:android="http://schemas.android.com/apk/res/android"
    android:accessibilityEventTypes="typeAllMask"
    android:accessibilityFeedbackType="feedbackGeneric"
    android:canRetrieveWindowContent="false"
    android:notificationTimeout="100"
    android:description="@string/accessibility_service_description" />
```

- [ ] **Step 2: Add the description string**

Edit `app/src/main/res/values/strings.xml`, add inside `<resources>`:

```xml
    <string name="accessibility_service_description">Lets WallChanger detect when you lock your screen so it can change your wallpaper. WallChanger does not read screen content.</string>
```

- [ ] **Step 3: Write the service**

Create `app/src/main/java/com/example/wallchanger/service/WallpaperChangerAccessibilityService.kt`:

```kotlin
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
import com.example.wallchanger.wallpaper.SystemWallpaperSetter
import com.example.wallchanger.wallpaper.WallpaperUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class WallpaperChangerAccessibilityService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var wallpaperUpdater: WallpaperUpdater
    private lateinit var keyguardManager: KeyguardManager

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_SCREEN_OFF) return
            if (!keyguardManager.isKeyguardLocked) return
            scope.launch { wallpaperUpdater.updateWallpaper() }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        keyguardManager = getSystemService(KeyguardManager::class.java)
        val repository = FolderRepository(
            AppDatabase.getInstance(this).folderDao(),
            AndroidUriPermissionManager(this),
        )
        wallpaperUpdater = WallpaperUpdater(
            folderProvider = repository,
            imageSource = DocumentFileImageSource(this),
            wallpaperSetter = SystemWallpaperSetter(this),
        )
        ContextCompat.registerReceiver(
            this,
            screenOffReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onDestroy() {
        unregisterReceiver(screenOffReceiver)
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit
}
```

- [ ] **Step 4: Register the service in the manifest**

Edit `app/src/main/AndroidManifest.xml`, add inside `<application>` (after the `<activity>` block):

```xml
        <service
            android:name=".service.WallpaperChangerAccessibilityService"
            android:exported="true"
            android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE">
            <intent-filter>
                <action android:name="android.accessibilityservice.AccessibilityService" />
            </intent-filter>
            <meta-data
                android:name="android.accessibilityservice"
                android:resource="@xml/accessibility_service_config" />
        </service>
```

- [ ] **Step 5: Manual verification**

1. Build and install: `./gradlew installDebug`.
2. Open Settings > Accessibility > find "Wall Changer" (or the app's label) > enable it. Confirm the permission description shown matches the string added in Step 2.
3. Manually add at least one folder with images to the app (Task 7 must be complete first — if verifying Task 5 in isolation before Task 7 exists, insert a row directly via `adb shell content insert` against the Room table, or defer this manual check until after Task 7).
4. Lock the device screen (power button). Unlock. Confirm the wallpaper (home and lock screen) changed to an image from the folder.
5. Reboot the device without reopening the app. Lock/unlock again. Confirm the wallpaper still changes.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/com/example/wallchanger/service/WallpaperChangerAccessibilityService.kt app/src/main/res/xml/accessibility_service_config.xml app/src/main/res/values/strings.xml app/src/main/AndroidManifest.xml
git commit -m "feat: add accessibility service to trigger wallpaper change on screen lock"
```

---

## Task 6: Folder list view model

**Files:**
- Create: `app/src/main/java/com/example/wallchanger/ui/FolderListViewModel.kt`
- Test: `app/src/test/java/com/example/wallchanger/ui/FolderListViewModelTest.kt`
- Modify: `gradle/libs.versions.toml`
- Modify: `app/build.gradle.kts`

**Interfaces:**
- Consumes: `FolderRepository` (Task 3) — concrete type, not just `FolderProvider`, since the view model needs `addFolder`/`removeFolder`/`setEnabled`.
- Produces: `class FolderListViewModel(repository: FolderRepository) : ViewModel()` with `val folders: StateFlow<List<WatchedFolder>>`, `fun addFolder(uri: Uri, displayName: String)`, `fun removeFolder(uri: Uri)`, `fun setEnabled(uri: Uri, enabled: Boolean)` — Task 7's Compose screen collects `folders` and calls these functions.

- [ ] **Step 1: Add ViewModel + coroutines-test dependencies**

Edit `gradle/libs.versions.toml`, add to `[versions]`: `lifecycleViewmodelKtx = "2.6.1"`, `kotlinxCoroutinesTest = "1.8.0"`; add to `[libraries]`:

```toml
androidx-lifecycle-viewmodel-ktx = { group = "androidx.lifecycle", name = "lifecycle-viewmodel-ktx", version.ref = "lifecycleViewmodelKtx" }
androidx-lifecycle-viewmodel-compose = { group = "androidx.lifecycle", name = "lifecycle-viewmodel-compose", version.ref = "lifecycleViewmodelKtx" }
kotlinx-coroutines-test = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-test", version.ref = "kotlinxCoroutinesTest" }
```

Edit `app/build.gradle.kts` dependencies, add:

```kotlin
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    testImplementation(libs.kotlinx.coroutines.test)
```

- [ ] **Step 2: Write the failing test**

Create `app/src/test/java/com/example/wallchanger/ui/FolderListViewModelTest.kt`:

```kotlin
package com.example.wallchanger.ui

import android.net.Uri
import com.example.wallchanger.data.FolderDao
import com.example.wallchanger.data.FolderRepository
import com.example.wallchanger.data.UriPermissionManager
import com.example.wallchanger.data.WatchedFolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

private class FakeFolderDao : FolderDao {
    val folders = MutableStateFlow<List<WatchedFolder>>(emptyList())
    override fun observeAll(): Flow<List<WatchedFolder>> = folders
    override suspend fun getEnabled(): List<WatchedFolder> = folders.value.filter { it.enabled }
    override suspend fun insert(folder: WatchedFolder) {
        folders.value = folders.value.filterNot { it.uri == folder.uri } + folder
    }
    override suspend fun delete(uri: String) {
        folders.value = folders.value.filterNot { it.uri == uri }
    }
    override suspend fun setEnabled(uri: String, enabled: Boolean) {
        folders.value = folders.value.map { if (it.uri == uri) it.copy(enabled = enabled) else it }
    }
}

private class NoOpPermissionManager : UriPermissionManager {
    override fun persist(uri: Uri) = Unit
    override fun release(uri: Uri) = Unit
}

@OptIn(ExperimentalCoroutinesApi::class)
class FolderListViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun mockUri(value: String): Uri {
        val uri = mock(Uri::class.java)
        `when`(uri.toString()).thenReturn(value)
        return uri
    }

    @Test
    fun addFolder_appearsInFoldersState() = runTest {
        val repository = FolderRepository(FakeFolderDao(), NoOpPermissionManager())
        val viewModel = FolderListViewModel(repository)

        viewModel.addFolder(mockUri("content://a"), "A")
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, viewModel.folders.value.size)
        assertEquals("A", viewModel.folders.value[0].displayName)
    }

    @Test
    fun removeFolder_disappearsFromFoldersState() = runTest {
        val repository = FolderRepository(FakeFolderDao(), NoOpPermissionManager())
        val viewModel = FolderListViewModel(repository)
        val uri = mockUri("content://a")
        viewModel.addFolder(uri, "A")
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.removeFolder(uri)
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(viewModel.folders.value.isEmpty())
    }

    @Test
    fun setEnabled_updatesFolderState() = runTest {
        val repository = FolderRepository(FakeFolderDao(), NoOpPermissionManager())
        val viewModel = FolderListViewModel(repository)
        val uri = mockUri("content://a")
        viewModel.addFolder(uri, "A")
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.setEnabled(uri, false)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(false, viewModel.folders.value[0].enabled)
    }
}
```

- [ ] **Step 3: Run tests to verify they fail**

Run: `./gradlew test --tests "com.example.wallchanger.ui.FolderListViewModelTest"`
Expected: FAIL — `FolderListViewModel` unresolved.

- [ ] **Step 4: Write the view model**

Create `app/src/main/java/com/example/wallchanger/ui/FolderListViewModel.kt`:

```kotlin
package com.example.wallchanger.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.wallchanger.data.FolderRepository
import com.example.wallchanger.data.WatchedFolder
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FolderListViewModel(private val repository: FolderRepository) : ViewModel() {
    val folders: StateFlow<List<WatchedFolder>> = repository.observeFolders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun addFolder(uri: Uri, displayName: String) {
        viewModelScope.launch { repository.addFolder(uri, displayName) }
    }

    fun removeFolder(uri: Uri) {
        viewModelScope.launch { repository.removeFolder(uri) }
    }

    fun setEnabled(uri: Uri, enabled: Boolean) {
        viewModelScope.launch { repository.setEnabled(uri, enabled) }
    }
}
```

- [ ] **Step 5: Run tests to verify they pass**

Run: `./gradlew test --tests "com.example.wallchanger.ui.FolderListViewModelTest"`
Expected: all 3 tests PASS.

- [ ] **Step 6: Commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts app/src/main/java/com/example/wallchanger/ui/FolderListViewModel.kt app/src/test/java/com/example/wallchanger/ui/FolderListViewModelTest.kt
git commit -m "feat: add folder list view model"
```

---

## Task 7: Compose UI — folder list screen + accessibility status

**Files:**
- Create: `app/src/main/java/com/example/wallchanger/ui/FolderListScreen.kt`
- Modify: `app/src/main/java/com/example/wallchanger/MainActivity.kt`

**Interfaces:**
- Consumes: `FolderListViewModel` (Task 6), `WatchedFolder` (Task 1), `FolderRepository`/`AndroidUriPermissionManager` (Task 3), `AppDatabase` (Task 1).
- Produces: `@Composable fun FolderListScreen(viewModel: FolderListViewModel, modifier: Modifier = Modifier)` — top-level screen `MainActivity` hosts; no other task depends on this.

No automated test for this task — Compose UI wiring is verified manually per project convention (`CLAUDE.md`: "For UI or frontend changes ... test the golden path ... before reporting the task as complete").

- [ ] **Step 1: Write the Compose screen**

Create `app/src/main/java/com/example/wallchanger/ui/FolderListScreen.kt`:

```kotlin
package com.example.wallchanger.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.example.wallchanger.data.WatchedFolder

@Composable
fun FolderListScreen(viewModel: FolderListViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val folders by viewModel.folders.collectAsState()

    val pickFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val displayName = DocumentFile.fromTreeUri(context, uri)?.name ?: uri.toString()
        viewModel.addFolder(uri, displayName)
    }

    Column(modifier = modifier.fillMaxSize().padding(16.dp)) {
        Button(onClick = { pickFolderLauncher.launch(null) }) {
            Text("+ Add folder")
        }
        Button(onClick = {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }) {
            Text("Enable auto wallpaper")
        }
        LazyColumn {
            items(folders, key = { it.uri }) { folder ->
                FolderRow(
                    folder = folder,
                    onToggle = { enabled -> viewModel.setEnabled(Uri.parse(folder.uri), enabled) },
                    onRemove = { viewModel.removeFolder(Uri.parse(folder.uri)) },
                )
            }
        }
    }
}

@Composable
private fun FolderRow(
    folder: WatchedFolder,
    onToggle: (Boolean) -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(folder.displayName, modifier = Modifier.padding(end = 8.dp))
        Switch(checked = folder.enabled, onCheckedChange = onToggle)
        IconButton(onClick = onRemove) {
            Icon(Icons.Filled.Delete, contentDescription = "Remove folder")
        }
    }
}
```

Note: `Icons.Filled.Delete` requires the `androidx.compose.material:material-icons-extended` or core icons artifact. The core `material-icons-core` (bundled transitively with `androidx.compose.material3:material3`) already includes `Icons.Filled.Delete` — no new dependency needed. If Gradle reports it unresolved, add `androidx-compose-material-icons-core` from the compose BOM to `app/build.gradle.kts`.

- [ ] **Step 2: Wire it into `MainActivity`**

Edit `app/src/main/java/com/example/wallchanger/MainActivity.kt`:

```kotlin
package com.example.wallchanger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import com.example.wallchanger.data.AndroidUriPermissionManager
import com.example.wallchanger.data.AppDatabase
import com.example.wallchanger.data.FolderRepository
import com.example.wallchanger.ui.FolderListScreen
import com.example.wallchanger.ui.FolderListViewModel
import com.example.wallchanger.ui.theme.WallChangerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val repository = FolderRepository(
            AppDatabase.getInstance(this).folderDao(),
            AndroidUriPermissionManager(this),
        )
        val viewModel = FolderListViewModel(repository)

        setContent {
            WallChangerTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    FolderListScreen(
                        viewModel = viewModel,
                        modifier = Modifier.padding(innerPadding),
                    )
                }
            }
        }
    }
}
```

This removes the template's `Greeting`/`GreetingPreview` composables — they are no longer referenced.

- [ ] **Step 3: Manual verification**

1. Run `./gradlew installDebug` and launch the app on a device/emulator.
2. Tap "+ Add folder", pick a folder containing at least 2 images. Confirm it appears in the list, enabled by default.
3. Add a second folder with different images.
4. Toggle the first folder off. Confirm the switch reflects the change and persists after closing/reopening the app.
5. Tap the delete icon on the second folder. Confirm it disappears from the list.
6. Tap "Enable auto wallpaper", confirm it opens the system Accessibility settings screen.
7. Complete Task 5's manual verification steps now that folders exist (lock/unlock, confirm wallpaper changes only from the enabled folder; reboot and re-check).

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/com/example/wallchanger/ui/FolderListScreen.kt app/src/main/java/com/example/wallchanger/MainActivity.kt
git commit -m "feat: add folder list UI and wire it into MainActivity"
```

---

## Post-plan checklist

- [ ] Run the full unit test suite: `./gradlew test` — all pass.
- [ ] Run the full instrumented suite: `./gradlew connectedAndroidTest` — all pass (requires device/emulator).
- [ ] Run lint: `./gradlew lint` — no new warnings introduced by this feature.
- [ ] Complete all manual verification steps from Tasks 5 and 7 on a real device, including the reboot check.
