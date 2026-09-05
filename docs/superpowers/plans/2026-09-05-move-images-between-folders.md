# Move Images Between Folders Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let the user multi-select thumbnails in a watched folder and move those image files into another watched folder, including write re-grant when SAF persist is read-only.

**Architecture:** Persist new tree grants as read+write. A `DocumentsGateway` wraps `DocumentsContract` so `ImageMover` can be JVM-tested: same-authority `moveDocument` when the original name is free, otherwise copy-create-delete with auto-rename. After each batch, rebuild both folders’ image caches and update `LastWallpaperStore` if the current wallpaper URI moved. Selection UI stays on `ImagePreviewScreen`; re-pick uses the existing `OpenDocumentTree` launcher.

**Tech Stack:** Kotlin, Jetpack Compose, SAF/`DocumentsContract`, Room (existing tables), JUnit + Mockito + Robolectric.

**Spec:** `docs/superpowers/specs/2026-09-05-move-images-between-folders-design.md`

## Global Constraints

- `minSdk 26` — `DocumentsContract.moveDocument` is allowed; no APIs above 26 without a check.
- No new dangerous permissions; SAF tree grants only.
- Never overwrite a dest document. Never delete the source unless the dest file already exists.
- Destinations: other watched folders only, including disabled; exclude the current folder. No extra picker for “any folder”.
- No Move control on `FullscreenImageScreen`. No undo.
- Gradle in sandbox: `export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"` and `export GRADLE_USER_HOME="$PWD/.gradle/home"` before `./gradlew`.
- Do **not** git commit unless the user explicitly asks. Skip every “Commit” step.

---

## File map

| File | Role |
|---|---|
| `data/UriPermissionManager.kt` | Persist/release `READ or WRITE` |
| `data/MoveHelpers.kt` (new) | `uniqueDisplayName`, `moveDestinations`, `treeDocumentIdsMatch` |
| `data/FolderImageCacheDao.kt` | Add `delete(folderUri)` |
| `data/FolderRepository.kt` | `replaceFolderUri` on successful matching re-grant |
| `wallpaper/DocumentsGateway.kt` (new) | Provider facade |
| `wallpaper/ImageMover.kt` (new) | Batch move + cache + wallpaper URI |
| `wallpaper/ImageSource.kt` | Add `rebuildCache` to the interface |
| `ui/ImagePreviewScreen.kt` | Selection, dest sheet, confirm, progress, result |
| `ui/FolderListScreen.kt` | Pass folders; re-grant `OpenDocumentTree` |
| `ui/FolderListViewModel.kt` | `replaceFolderUri` |
| `MainActivity.kt` / `WallChangerWallpaperService.kt` | Unchanged constructors except repository cache-dao if needed |

---

### Task 1: Persist read+write on tree grants

**Files:**
- Modify: `app/src/main/java/com/example/wallchanger/data/UriPermissionManager.kt`
- Test: `app/src/test/java/com/example/wallchanger/data/UriPermissionManagerTest.kt`

**Interfaces:**
- Consumes: existing `UriPermissionManager.persist` / `release`
- Produces: persist and release use `Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION`

- [ ] **Step 1: Write the failing test**

Create `app/src/test/java/com/example/wallchanger/data/UriPermissionManagerTest.kt`:

```kotlin
package com.example.wallchanger.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class UriPermissionManagerTest {
    @Test
    fun persist_and_release_useReadAndWriteFlags() {
        val recorded = mutableListOf<Pair<String, Int>>()
        val manager = AndroidUriPermissionManager(
            context = RuntimeEnvironment.getApplication(),
            takePersistable = { uri, flags -> recorded += "take" to flags },
            releasePersistable = { uri, flags -> recorded += "release" to flags },
        )
        val uri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3APics")
        val expected = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        manager.persist(uri)
        manager.release(uri)

        assertEquals(listOf("take" to expected, "release" to expected), recorded)
        assertTrue(expected and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0)
        assertTrue(expected and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run:

```
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export GRADLE_USER_HOME="$PWD/.gradle/home"
./gradlew test --tests "com.example.wallchanger.data.UriPermissionManagerTest"
```

Expected: FAIL — `AndroidUriPermissionManager` has no extra constructor parameters.

- [ ] **Step 3: Write minimal implementation**

Replace `AndroidUriPermissionManager` in `UriPermissionManager.kt` with:

```kotlin
class AndroidUriPermissionManager(
    private val context: Context,
    private val takePersistable: (Uri, Int) -> Unit = { uri, flags ->
        context.contentResolver.takePersistableUriPermission(uri, flags)
    },
    private val releasePersistable: (Uri, Int) -> Unit = { uri, flags ->
        context.contentResolver.releasePersistableUriPermission(uri, flags)
    },
) : UriPermissionManager {
    override fun persist(uri: Uri) {
        takePersistable(uri, PERSISTED_URI_FLAGS)
    }

    override fun release(uri: Uri) {
        releasePersistable(uri, PERSISTED_URI_FLAGS)
    }
}

internal const val PERSISTED_URI_FLAGS =
    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
```

Keep `interface UriPermissionManager` unchanged. Default lambdas keep `AndroidUriPermissionManager(this)` call sites working.

- [ ] **Step 4: Run test to verify it passes**

Same `./gradlew test --tests` as Step 2. Expected: PASS.

- [ ] **Step 5: Commit**

Skip unless the user asks.

---

### Task 2: Pure helpers — dest list, unique names, tree id match

**Files:**
- Create: `app/src/main/java/com/example/wallchanger/data/MoveHelpers.kt`
- Test: `app/src/test/java/com/example/wallchanger/data/MoveHelpersTest.kt`

**Interfaces:**
- Consumes: `WatchedFolder`, `DocumentsContract.getTreeDocumentId`
- Produces:
  - `fun uniqueDisplayName(requested: String, existing: Set<String>): String`
  - `fun moveDestinations(folders: List<WatchedFolder>, sourceFolderUri: String): List<WatchedFolder>`
  - `fun treeDocumentIdsMatch(expectedTree: Uri, pickedTree: Uri): Boolean`
  - `fun moveResultMessage(moved: Int, failed: Int, leftover: Int): String`

- [ ] **Step 1: Write the failing tests**

Create `MoveHelpersTest.kt`:

```kotlin
package com.example.wallchanger.data

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MoveHelpersTest {
    @Test
    fun uniqueDisplayName_returnsRequestedWhenFree() {
        assertEquals("photo.jpg", uniqueDisplayName("photo.jpg", setOf("other.png")))
    }

    @Test
    fun uniqueDisplayName_appendsIncrementOnCollision() {
        assertEquals(
            "photo (1).jpg",
            uniqueDisplayName("photo.jpg", setOf("photo.jpg")),
        )
        assertEquals(
            "photo (2).jpg",
            uniqueDisplayName("photo.jpg", setOf("photo.jpg", "photo (1).jpg")),
        )
    }

    @Test
    fun moveDestinations_excludesSource_includesDisabled_sortedByName() {
        val source = WatchedFolder("content://src", "Src", enabled = true)
        val disabled = WatchedFolder("content://z", "Zed", enabled = false)
        val other = WatchedFolder("content://a", "Alpha", enabled = true)
        val dest = moveDestinations(listOf(source, disabled, other), source.uri)
        assertEquals(listOf("Alpha", "Zed"), dest.map { it.displayName })
        assertFalse(dest.any { it.uri == source.uri })
        assertTrue(dest.any { !it.enabled })
    }

    @Test
    fun treeDocumentIdsMatch_sameDocumentId_true() {
        val a = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3APics")
        val b = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3APics")
        assertTrue(treeDocumentIdsMatch(a, b))
    }

    @Test
    fun treeDocumentIdsMatch_differentDocumentId_false() {
        val a = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3APics")
        val b = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AOther")
        assertFalse(treeDocumentIdsMatch(a, b))
    }

    @Test
    fun moveResultMessage_formatsCounts() {
        assertEquals("Moved 3 images", moveResultMessage(moved = 3, failed = 0, leftover = 0))
        assertEquals("Moved 2 of 3. 1 failed.", moveResultMessage(moved = 2, failed = 1, leftover = 0))
        assertEquals(
            "Moved 1 of 2. 1 is in both folders.",
            moveResultMessage(moved = 1, failed = 0, leftover = 1),
        )
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

```
./gradlew test --tests "com.example.wallchanger.data.MoveHelpersTest"
```

Expected: FAIL — unresolved references.

- [ ] **Step 3: Write minimal implementation**

Create `MoveHelpers.kt`:

```kotlin
package com.example.wallchanger.data

import android.net.Uri
import android.provider.DocumentsContract

fun uniqueDisplayName(requested: String, existing: Set<String>): String {
    if (requested !in existing) return requested
    val dot = requested.lastIndexOf('.')
    val base = if (dot > 0) requested.substring(0, dot) else requested
    val ext = if (dot > 0) requested.substring(dot) else ""
    var n = 1
    while (true) {
        val candidate = "$base ($n)$ext"
        if (candidate !in existing) return candidate
        n++
    }
}

fun moveDestinations(folders: List<WatchedFolder>, sourceFolderUri: String): List<WatchedFolder> =
    folders.filter { it.uri != sourceFolderUri }.sortedBy { it.displayName }

fun treeDocumentIdsMatch(expectedTree: Uri, pickedTree: Uri): Boolean =
    try {
        DocumentsContract.getTreeDocumentId(expectedTree) ==
            DocumentsContract.getTreeDocumentId(pickedTree)
    } catch (_: Exception) {
        false
    }

fun moveResultMessage(moved: Int, failed: Int, leftover: Int): String {
    val total = moved + failed + leftover
    return when {
        failed == 0 && leftover == 0 -> "Moved $moved images"
        leftover > 0 && failed == 0 ->
            "Moved $moved of $total. $leftover is in both folders."
        leftover > 0 ->
            "Moved $moved of $total. $failed failed. $leftover is in both folders."
        else -> "Moved $moved of $total. $failed failed."
    }
}
```

Use singular “is” for leftover in the `$leftover == 1` case only if tests require it; the test above uses leftover = 1. If leftover != 1, still pass the test strings exactly as written for leftover = 1.

- [ ] **Step 4: Run test to verify it passes**

Same command. Expected: PASS.

- [ ] **Step 5: Commit** — skip unless asked.

---

### Task 3: `DocumentsGateway` + `ImageMover` happy paths

**Files:**
- Modify: `app/src/main/java/com/example/wallchanger/wallpaper/ImageSource.kt` — add `suspend fun rebuildCache(folderUri: Uri): List<Uri>` to `ImageSource` (existing method on `DocumentFileImageSource`)
- Create: `app/src/main/java/com/example/wallchanger/wallpaper/DocumentsGateway.kt`
- Create: `app/src/main/java/com/example/wallchanger/wallpaper/ImageMover.kt`
- Test: `app/src/test/java/com/example/wallchanger/wallpaper/ImageMoverTest.kt`
- Modify fakes that implement `ImageSource` (`WallpaperUpdaterTest.kt`) to add `rebuildCache` (return `listImages`)

**Interfaces:**
- Consumes: `uniqueDisplayName`, `LastWallpaperStore.get` / `set`, `ImageSource.rebuildCache`
- Produces:

```kotlin
data class DocumentMeta(val displayName: String, val mimeType: String)

interface DocumentsGateway {
    fun authority(uri: Uri): String?
    fun childDisplayNames(treeUri: Uri): Set<String>
    fun documentMeta(documentUri: Uri): DocumentMeta?
    fun moveDocument(sourceDocument: Uri, sourceParent: Uri, destParent: Uri): Uri?
    fun createDocument(parentTree: Uri, mimeType: String, displayName: String): Uri?
    fun copyBytes(source: Uri, dest: Uri): Boolean
    fun deleteDocument(documentUri: Uri): Boolean
}

enum class MoveOutcome { MOVED, FAILED, LEFTOVER_DUPLICATE }

enum class MoveFailReason {
    MISSING_WRITE,
    DEST_UNAVAILABLE,
    IO,
}

data class MoveItemResult(
    val sourceUri: Uri,
    val destUri: Uri?,
    val outcome: MoveOutcome,
    val message: String,
    val failReason: MoveFailReason? = null,
)

data class MoveBatchResult(val items: List<MoveItemResult>)

class ImageMover(
    private val documents: DocumentsGateway,
    private val imageSource: ImageSource,
    private val lastWallpaperStore: LastWallpaperStore,
) {
    suspend fun move(
        images: List<Uri>,
        sourceFolder: Uri,
        destFolder: Uri,
    ): MoveBatchResult
}
```

Per image (must match spec):

1. `documentMeta(source)`; if null → FAILED / IO, source kept.
2. `chosen = uniqueDisplayName(meta.displayName, childDisplayNames(dest))`.
3. If `chosen == meta.displayName` and `authority(source) == authority(dest)` (both non-null), call `moveDocument`. Success → MOVED.
4. Else or if `moveDocument` returns null / throws: `createDocument` → `copyBytes` → `deleteDocument(source)`.
   - create/copy fail: do not delete source; if dest was created, `deleteDocument(dest)`.
   - copy ok, delete source fails → LEFTOVER_DUPLICATE.
5. After the whole list: `rebuildCache(sourceFolder)` and `rebuildCache(destFolder)`.
6. For each MOVED or LEFTOVER with a dest URI, if `lastWallpaperStore.get()` equals the old source URI, `set(destUri, destFolder.toString())`.
7. Between items, if `coroutineContext.isActive` is false, stop (current file already finished).

- [ ] **Step 1: Write the failing tests** (happy paths first)

Create `ImageMoverTest.kt` with an in-memory `FakeDocumentsGateway` that records calls (`moveDocumentCalls`, `createCalls`, `copyCalls`, `deleteCalls`) and a `FakeImageSource` that records `rebuildCache` URIs. Use Robolectric + Mockito `LastWallpaperStore` or a tiny fake:

```kotlin
private class RecordingLastWallpaperStore : LastWallpaperStore(RuntimeEnvironment.getApplication())
```

Prefer wrapping via a test double if `LastWallpaperStore` is hard to fake — it is a concrete class. Use real `LastWallpaperStore(RuntimeEnvironment.getApplication())`.

Tests:

1. `move_sameAuthorityAndFreeName_usesMoveDocument` — dest children empty, same authority → `moveDocument` called once, `createDocument` never, both rebuilds, outcome MOVED.
2. `move_differentAuthority_skipsMoveDocument_usesCopyDelete` — authorities differ → no `moveDocument`, create+copy+delete source.
3. `move_nameCollision_usesCopyDeleteWithPhoto1` — dest already has `photo.jpg` → create with `photo (1).jpg`, no `moveDocument`.

Skeleton for FakeDocumentsGateway (put in the test file):

```kotlin
private class FakeDocumentsGateway : DocumentsGateway {
    var sourceAuthority = "a"
    var destAuthority = "a"
    var destNames = mutableSetOf<String>()
    var meta: DocumentMeta? = DocumentMeta("photo.jpg", "image/jpeg")
    var moveResult: Uri? = Uri.parse("content://dest/moved")
    var moveThrows: Exception? = null
    var createdUri: Uri = Uri.parse("content://dest/created")
    var copySucceeds = true
    var deleteSourceSucceeds = true
    val moveCalls = mutableListOf<Uri>()
    val createNames = mutableListOf<String>()
    val deleted = mutableListOf<Uri>()

    override fun authority(uri: Uri): String? =
        if (uri.toString().contains("dest")) destAuthority else sourceAuthority

    override fun childDisplayNames(treeUri: Uri): Set<String> = destNames.toSet()
    override fun documentMeta(documentUri: Uri): DocumentMeta? = meta
    override fun moveDocument(sourceDocument: Uri, sourceParent: Uri, destParent: Uri): Uri? {
        moveThrows?.let { throw it }
        moveCalls += sourceDocument
        return moveResult
    }
    override fun createDocument(parentTree: Uri, mimeType: String, displayName: String): Uri? {
        createNames += displayName
        destNames += displayName
        return createdUri
    }
    override fun copyBytes(source: Uri, dest: Uri): Boolean = copySucceeds
    override fun deleteDocument(documentUri: Uri): Boolean {
        deleted += documentUri
        return if (documentUri == createdUri) true else deleteSourceSucceeds
    }
}
```

Tune `authority()` so source image URIs and dest tree URIs are distinguishable in tests (use `content://src/...` vs `content://dest/...`).

Fake ImageSource:

```kotlin
private class RecordingImageSource : ImageSource {
    val rebuilt = mutableListOf<String>()
    override fun listImages(folderUri: Uri) = emptyList<Uri>()
    override suspend fun getCachedImages(folderUri: Uri) = emptyList<Uri>()
    override suspend fun pickRandomImage(folderUri: Uri) = null
    override suspend fun rebuildCache(folderUri: Uri): List<Uri> {
        rebuilt += folderUri.toString()
        return emptyList()
    }
}
```

- [ ] **Step 2: Run tests to verify they fail**

```
./gradlew test --tests "com.example.wallchanger.wallpaper.ImageMoverTest"
```

Expected: FAIL — `ImageMover` / `DocumentsGateway` missing. Also `WallpaperUpdaterTest` FakeImageSource compile errors once `rebuildCache` is on the interface — add that method when implementing.

- [ ] **Step 3: Minimal implementation**

Add to `ImageSource`:

```kotlin
suspend fun rebuildCache(folderUri: Uri): List<Uri>
```

`DocumentFileImageSource` already has this method; it will satisfy the interface.

`AndroidDocumentsGateway(context)` implementation (same file or `AndroidDocumentsGateway.kt`):

- `authority` = `uri.authority`
- `childDisplayNames`: query children like `DocumentFileImageSource.forEachImage` but collect `COLUMN_DISPLAY_NAME` for all children (not only images) so collision checks see any same-named file.
- `documentMeta`: query `COLUMN_DISPLAY_NAME`, `COLUMN_MIME_TYPE` on the document URI.
- `moveDocument`: wrap `DocumentsContract.moveDocument`; catch and return null on recoverable errors.
- `createDocument`: `DocumentsContract.createDocument` on dest parent document URI (`buildDocumentUriUsingTree(tree, getTreeDocumentId(tree))`).
- `copyBytes`: `openInputStream`/`openOutputStream`, copy, return false on exception.
- `deleteDocument`: `DocumentsContract.deleteDocument`.

`ImageMover.move` as specified. Treat `SecurityException` as `MISSING_WRITE`.

- [ ] **Step 4: Run tests to verify they pass**

```
./gradlew test --tests "com.example.wallchanger.wallpaper.ImageMoverTest"
./gradlew test --tests "com.example.wallchanger.wallpaper.WallpaperUpdaterTest"
```

Expected: PASS.

- [ ] **Step 5: Commit** — skip unless asked.

---

### Task 4: `ImageMover` failure paths (source kept, leftover, wallpaper, caches)

**Files:**
- Modify: `app/src/test/java/com/example/wallchanger/wallpaper/ImageMoverTest.kt`
- Modify: `app/src/main/java/com/example/wallchanger/wallpaper/ImageMover.kt` only if tests fail

**Interfaces:** same as Task 3.

- [ ] **Step 1: Write failing tests**

Add:

1. `move_copyFails_doesNotDeleteSource_deletesIncompleteDest` — `copySucceeds = false` → source not in `deleted` (or only dest created URI is deleted), outcome FAILED.
2. `move_deleteSourceFailsAfterCopy_isLeftoverDuplicate` — `deleteSourceSucceeds = false` after successful copy → LEFTOVER_DUPLICATE.
3. `move_rebuildsSourceAndDestCaches` — assert `rebuilt` contains both folder URI strings (any order).
4. `move_updatesLastWallpaperOnlyForMatchingUri` — store set to image A; move A and B; only A’s dest is stored; folder URI is dest folder string.
5. `move_oneFailureDoesNotAbortBatch` — two images, first meta null, second succeeds → two results, second MOVED.

- [ ] **Step 2: Run to verify fail** (if behavior missing)

```
./gradlew test --tests "com.example.wallchanger.wallpaper.ImageMoverTest"
```

- [ ] **Step 3: Implement remaining branches in `ImageMover`**

- [ ] **Step 4: Tests pass**

- [ ] **Step 5: Commit** — skip unless asked.

---

### Task 5: Re-grant URI replace on `FolderRepository`

**Files:**
- Modify: `app/src/main/java/com/example/wallchanger/data/FolderImageCacheDao.kt` — `suspend fun delete(folderUri: String)`
- Modify: `app/src/test/java/com/example/wallchanger/wallpaper/DocumentFileImageSourceTest.kt` FakeFolderImageCacheDao — implement `delete`
- Modify: `app/src/main/java/com/example/wallchanger/data/FolderRepository.kt`
- Modify: `app/src/main/java/com/example/wallchanger/MainActivity.kt` and `WallChangerWallpaperService.kt` if constructor gains `cacheDao`
- Modify: `app/src/test/java/com/example/wallchanger/data/FolderRepositoryTest.kt`
- Modify: `app/src/test/java/com/example/wallchanger/ui/FolderListViewModelTest.kt` if repository constructor changes
- Modify: `app/src/main/java/com/example/wallchanger/ui/FolderListViewModel.kt` — `fun replaceFolderUri(expected: WatchedFolder, picked: Uri): Boolean` wrapping repository (Boolean for match)

**Interfaces:**
- Produces: `suspend fun FolderRepository.replaceFolderUri(expected: WatchedFolder, picked: Uri): Boolean`

Behavior:

1. Persist `picked` (read+write via existing `persist`).
2. If `!treeDocumentIdsMatch(Uri.parse(expected.uri), picked)` return `false` (do not insert a new watched folder; do not delete the old row). Still persisted pick is unused — **release `picked`** so a mismatch does not leak a grant. Do not mutate the watched set.
3. If URI strings are equal, return `true` (grant already updated).
4. Else: `insert(expected.copy(uri = picked.toString()))`, `delete(expected.uri)`, move cache: `cacheDao.get(old)` then `put` with new folderUri and `delete(old)`, `permissionManager.release(Uri.parse(expected.uri))`. Return `true`.

- [ ] **Step 1: Write failing tests in `FolderRepositoryTest`**

```kotlin
@Test
fun replaceFolderUri_mismatch_doesNotChangeWatchedSet() = runBlocking {
    val dao = FakeFolderDao()
    val cache = FakeFolderImageCacheDao()
    val permissions = FakeUriPermissionManager()
    val repository = FolderRepository(dao, permissions, cache)
    val old = mockUri("content://com.android.externalstorage.documents/tree/primary%3APics")
    repository.addFolder(old, "Pics")
    val picked = mockUri("content://com.android.externalstorage.documents/tree/primary%3AOther")

    val matched = repository.replaceFolderUri(
        WatchedFolder(uri = old.toString(), displayName = "Pics", enabled = true),
        picked,
    )

    assertFalse(matched)
    assertEquals(1, dao.folders.value.size)
    assertEquals(old.toString(), dao.folders.value[0].uri)
}

@Test
fun replaceFolderUri_match_copiesScheduleWeightAndMovesCache() = runBlocking {
    val dao = FakeFolderDao()
    val cache = FakeFolderImageCacheDao()
    val permissions = FakeUriPermissionManager()
    val repository = FolderRepository(dao, permissions, cache)
    val oldStr = "content://com.android.externalstorage.documents/tree/primary%3APics"
    val newStr = "content://com.android.externalstorage.documents/tree/primary%3APics"
    // Use two string-equal URIs for persist-only, plus a second test with same tree id
    // if mock Uris cannot implement getTreeDocumentId: use Robolectric Uri.parse instead of mockUri for this test.
}
```

Use **Robolectric `Uri.parse`** (not Mockito) for tree-id tests so `DocumentsContract.getTreeDocumentId` works.

Same document id, different string: if Android tree URIs with identical document ids always stringify equal, test persist-on-same-string returns true and copies nothing. Add a test that **same document id** with `Uri.parse` of the same tree returns true.

For cache move, if string cannot change with same document id, still implement move-cache for the `old.uri != picked.toString()` branch and unit-test it by constructing `WatchedFolder(uri = oldString)` and a picked Uri whose `toString()` differs but tree ids match — only if such URIs exist. If they cannot, test the branch with a testable `idsMatch` already covered in Task 2 and a repository test that: when `picked.toString() != expected.uri` **and** you inject matching by using two parses that Robolectric treats as same id.

Practical approach: `replaceFolderUri` uses `treeDocumentIdsMatch`. Test mismatch with Pics vs Other. Test match with identical URI: persist called, row unchanged, returns true. Test string-change by calling internal copy if needed — **if identical parse always means identical string, skip string-change test** and still implement delete+insert when strings differ (defensive).

Also add FakeFolderImageCacheDao to `FolderRepositoryTest` matching DocumentFileImageSourceTest plus `delete`.

- [ ] **Step 2: Run — expect FAIL** (constructor / method missing)

- [ ] **Step 3: Implement DAO delete + repository method + ViewModel wrapper**

`FolderImageCacheDao`:

```kotlin
@Query("DELETE FROM folder_image_cache WHERE folderUri = :folderUri")
suspend fun delete(folderUri: String)
```

`FolderRepository(..., private val cacheDao: FolderImageCacheDao)` — pass `AppDatabase.getInstance(...).folderImageCacheDao()` from MainActivity and wallpaper service.

ViewModel:

```kotlin
fun replaceFolderUri(expected: WatchedFolder, picked: Uri, onResult: (Boolean) -> Unit) {
    viewModelScope.launch { onResult(repository.replaceFolderUri(expected, picked)) }
}
```

- [ ] **Step 4: Tests pass** including existing `FolderRepositoryTest` and `FolderListViewModelTest`

- [ ] **Step 5: Commit** — skip unless asked.

---

### Task 6: Preview selection UI, dest sheet, confirm, progress

**Files:**
- Modify: `app/src/main/java/com/example/wallchanger/ui/ImagePreviewScreen.kt`
- Modify: `app/src/main/java/com/example/wallchanger/ui/FolderListScreen.kt`
- Modify: `app/src/test/java/com/example/wallchanger/ui/ImagePreviewScreenTest.kt` — dest helper already in MoveHelpersTest; add `moveActionEnabled` if extracted:

```kotlin
internal fun moveActionEnabled(selectedCount: Int): Boolean = selectedCount > 0
```

**Interfaces:**
- Consumes: `moveDestinations`, `moveResultMessage`, `ImageMover.move`, `folders: List<WatchedFolder>`
- Produces: selection mode on the grid; Move flow; callbacks `onNeedsWriteGrant(WatchedFolder)`, `onReloadImages`

Behavior (spec):

- Idle tap → existing `onImageClick` (fullscreen).
- Long-press → selection mode, that URI selected. Use `Modifier.combinedClickable` (`ExperimentalFoundationApi`).
- Selection: tap/long-press toggles; no fullscreen.
- `BackHandler(enabled = selected.isNotEmpty())` clears selection; does not pop.
- Top bar when selecting: title `"{n} selected"`, Close (clears), Move enabled iff `n > 0`. Hide schedule/weight/reload or keep reload — **hide schedule/weight/reload in selection mode** so the bar matches spec.
- Move: if `moveDestinations(folders, folder.uri)` empty → `AlertDialog` “Add another folder first.” else `ModalBottomSheet` or `AlertDialog` list of dest `displayName`s.
- After dest: confirm “Move {n} images to {displayName}?” buttons Move / Cancel.
- While moving: progress on the confirm dialog (`CircularProgressIndicator`); do not clear selection until batch completes.
- Cancel dest/confirm: no files changed.
- Result: `SnackbarHost` with `moveResultMessage`. If any item `failReason == MISSING_WRITE`, snackbar action “Re-select folder” calling `onNeedsWriteGrant` for the source folder (if write failed on dest, pass dest folder — infer from item messages or add `writeFolderUri` on `MoveItemResult`).

Add `writeFolder: Uri?` on `MoveItemResult` when `MISSING_WRITE` so the snackbar knows which folder to re-pick.

Pass into `ImagePreviewScreen`:

```kotlin
folders: List<WatchedFolder>,
imageMover: ImageMover,
onNeedsWriteGrant: (WatchedFolder) -> Unit,
```

Construct `ImageMover` in `FolderListScreen` with `AndroidDocumentsGateway(context)`, `DocumentFileImageSource`, `lastWallpaperStore` (same pattern as preview’s image source). After a successful batch, reload grid via existing `loadImages(forceRebuild = false)` — mover already rebuilt caches.

Single-folder empty dest: do not launch tree picker.

- [ ] **Step 1: Write failing unit test** for `moveActionEnabled` in `ImagePreviewScreenTest.kt`

```kotlin
@Test
fun moveActionEnabled_falseWhenEmpty() {
    assertEquals(false, moveActionEnabled(0))
}

@Test
fun moveActionEnabled_trueWhenSelectionNonEmpty() {
    assertEquals(true, moveActionEnabled(2))
}
```

- [ ] **Step 2: Run — FAIL** unresolved `moveActionEnabled`

- [ ] **Step 3: Implement helper + UI**

Also wire `FolderListScreen` preview route: `folders = folders`, create `ImageMover` with `remember(context)`.

Re-grant launcher lives in Task 7; for this task `onNeedsWriteGrant` can be a no-op lambda if launcher is not ready, then Task 7 fills it in — **prefer implementing the callback parameter now** and hook it in Task 7.

- [ ] **Step 4: `./gradlew test --tests "com.example.wallchanger.ui.ImagePreviewScreenTest"` PASS**

- [ ] **Step 5: Commit** — skip unless asked.

---

### Task 7: Re-grant `OpenDocumentTree` and retry remaining failures

**Files:**
- Modify: `app/src/main/java/com/example/wallchanger/ui/FolderListScreen.kt`
- Modify: `app/src/main/java/com/example/wallchanger/ui/ImagePreviewScreen.kt` if retry state must be lifted

**Interfaces:**
- Consumes: `viewModel.replaceFolderUri`, `treeDocumentIdsMatch` (inside repository)
- Produces: pending `WatchedFolder` for write; on pick, replace URI; snackbar “That was not {displayName}.” on mismatch; on match, `ImagePreviewScreen` retries leftover FAILED URIs with `MISSING_WRITE` (keep dest + remaining image list in remembered pending retry).

Lift pending retry into `ImagePreviewScreen`:

```kotlin
var pendingRetry by remember { mutableStateOf<PendingMoveRetry?>(null) }
data class PendingMoveRetry(val images: List<Uri>, val dest: WatchedFolder)
```

When grant succeeds (parent sets a `grantGeneration` or callback `onWriteGrantSettled: Boolean`), retry `imageMover.move(pending.images, source, dest)`.

Simplest wiring: hold `var pendingWriteFolder by remember { mutableStateOf<WatchedFolder?>(null) }` in `FolderListScreen`, launcher `OpenDocumentTree` (second launcher or reuse with a mode flag `add` vs `regrant`). On result:

- add mode: existing `addFolder`
- regrant mode: `viewModel.replaceFolderUri(expected, uri) { matched -> ... }`

Mismatch: Toast/snackbar “That was not {displayName}.”

User cancels picker: pending retry remains; remaining items stay failed (already processed). Do not undo successful moves.

Copy for write prompt: “WallChanger needs write access to {displayName}. Re-select that folder.”

- [ ] **Step 1:** No new JVM test required beyond Task 5 match/mismatch. If a small helper `regrantPrompt(displayName: String)` is extracted, test the string.

```kotlin
internal fun regrantPrompt(displayName: String) =
    "WallChanger needs write access to $displayName. Re-select that folder."
```

Add test in `MoveHelpersTest` or `ImagePreviewScreenTest`.

- [ ] **Step 2: Run test FAIL then implement string + UI**

- [ ] **Step 3: Wire launchers**

- [ ] **Step 4: Compile via unit tests**

```
./gradlew test --tests "com.example.wallchanger.ui.*"
```

- [ ] **Step 5: Commit** — skip unless asked.

---

### Task 8: Full JVM test + lint

**Files:** none expected.

- [ ] **Step 1: Run**

```
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export GRADLE_USER_HOME="$PWD/.gradle/home"
./gradlew test
./gradlew lint
```

Expected: all unit tests PASS; lint completes without new errors in changed files.

- [ ] **Step 2: Commit** — skip unless asked.

Do not run `connectedAndroidTest` unless DocumentsContract fakes prove insufficient.

---

## Self-review (spec coverage)

| Spec item | Task |
|---|---|
| Persist READ\|WRITE on new picks | 1 |
| Dest = other watched including disabled | 2, 6 |
| Name `photo (1).jpg`, never overwrite | 2, 3 |
| moveDocument vs copy-delete | 3 |
| Source not deleted if copy fails; leftover-duplicate | 4 |
| rebuildCache both folders; LastWallpaperStore | 4 |
| Partial batch; sequential | 3–4 |
| Re-grant OpenDocumentTree; match document id; no silent add | 5, 7 |
| Selection long-press; no fullscreen Move | 6 |
| Empty dest list message; confirm; progress; snackbar | 6 |
| Cancel picker: keep already moved | 7 |
| JVM tests listed in spec | 1–5, 6 helper |
| minSdk 26, no new dangerous permission | global |

Placeholder scan: no TBD. `ImageSource.rebuildCache` name is consistent across tasks. `replaceFolderUri` name is consistent. `MoveFailReason.MISSING_WRITE` is consistent.
