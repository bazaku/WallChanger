# Faster Image Moves Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Same-authority name collisions use rename-then-move instead of byte copy, and post-move Room caches are patched from the batch result instead of two blocking folder listings.

**Architecture:** Add `DocumentsGateway.renameDocument` and use it in `ImageMover` before `moveDocument` when the chosen dest name differs. Add `ImageSource.applyMovedUris` so `DocumentFileImageSource` rewrites existing cache rows (or `rebuildCache` only when a row is missing). Sequential copy-delete remains the fallback.

**Tech Stack:** Kotlin, SAF/`DocumentsContract`, Room `FolderImageCacheDao`, JUnit + Robolectric.

**Spec:** `docs/superpowers/specs/2026-09-06-faster-image-moves-design.md`

## Global Constraints

- `minSdk 26` — `DocumentsContract.renameDocument` is allowed (API 21).
- Sequential batch; no parallel copies; no copy-buffer change; no small-selection listing heuristic.
- Never overwrite a dest document. Never delete the source unless the dest file already exists.
- Leftover-duplicate and `SecurityException` → `MISSING_WRITE` stay as in the parent spec.
- Gradle in sandbox: `export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"` and `export GRADLE_USER_HOME="$PWD/.gradle/home"` before any `./gradlew`.
- Do **not** git commit unless the user explicitly asks. Skip every “Commit” step.

---

## File map

| File | Role |
|---|---|
| `wallpaper/DocumentsGateway.kt` | Add `renameDocument`; Android impl via `DocumentsContract.renameDocument` |
| `wallpaper/ImageMover.kt` | Rename-then-move; `applyMovedUris` instead of two `rebuildCache` calls |
| `wallpaper/ImageSource.kt` | Add `applyMovedUris`; patch Room rows or rebuild if missing |
| `test/.../ImageMoverTest.kt` | Collision/rename/move and cache-patch call recording |
| `test/.../DocumentFileImageSourceTest.kt` | Patch vs rebuild when cache present/missing |
| `test/.../WallpaperUpdaterTest.kt` | Stub `applyMovedUris` on `FakeImageSource` |

---

### Task 1: Rename then move on same-authority collisions

**Files:**
- Modify: `app/src/main/java/com/example/wallchanger/wallpaper/DocumentsGateway.kt`
- Modify: `app/src/main/java/com/example/wallchanger/wallpaper/ImageMover.kt`
- Modify: `app/src/test/java/com/example/wallchanger/wallpaper/ImageMoverTest.kt`

**Interfaces:**
- Consumes: existing `DocumentsGateway.moveDocument` / `createDocument` / `copyBytes` / `deleteDocument`
- Produces: `fun renameDocument(documentUri: Uri, displayName: String): Uri?`

- [ ] **Step 1: Write the failing tests**

In `FakeDocumentsGateway` add:

```kotlin
var renameResult: Uri? = Uri.parse("content://com.android.externalstorage.documents/document/renamed")
var renameThrows: Exception? = null
val renameCalls = mutableListOf<Pair<Uri, String>>()

override fun renameDocument(documentUri: Uri, displayName: String): Uri? {
    renameThrows?.let { throw it }
    renameCalls += documentUri to displayName
    return renameResult
}
```

Replace `move_nameCollision_usesCopyDeleteWithPhoto1` with tests that match the spec. Add (keep the existing same-authority free-name and different-authority tests):

```kotlin
@Test
fun move_sameAuthorityNameCollision_renamesThenMoves() = runBlocking {
    val source = Uri.parse("content://com.android.externalstorage.documents/tree/src")
    val dest = Uri.parse("content://com.android.externalstorage.documents/tree/dest")
    val image = Uri.parse("content://com.android.externalstorage.documents/document/photo")
    val renamed = Uri.parse("content://com.android.externalstorage.documents/document/renamed")
    val documents = FakeDocumentsGateway().apply {
        destNames.add("photo.jpg")
        renameResult = renamed
        moveResult = Uri.parse("content://com.android.externalstorage.documents/document/moved")
    }
    val (mover, _) = mover(documents)

    val result = mover.move(listOf(image), source, dest)

    assertEquals(listOf(image to "photo (1).jpg"), documents.renameCalls)
    assertEquals(listOf(renamed), documents.moveCalls)
    assertTrue(documents.createNames.isEmpty())
    assertEquals(MoveOutcome.MOVED, result.items.single().outcome)
    assertEquals(documents.moveResult, result.items.single().destUri)
}

@Test
fun move_differentAuthorityNameCollision_doesNotRename_usesCopyDelete() = runBlocking {
    val documents = FakeDocumentsGateway().apply { destNames.add("photo.jpg") }
    val (mover, _) = mover(documents)

    mover.move(listOf(photo), sourceFolder, destFolder)

    assertTrue(documents.renameCalls.isEmpty())
    assertTrue(documents.moveCalls.isEmpty())
    assertEquals(listOf("photo (1).jpg"), documents.createNames)
}

@Test
fun move_renameReturnsNull_copyDeletesOriginal() = runBlocking {
    val source = Uri.parse("content://com.android.externalstorage.documents/tree/src")
    val dest = Uri.parse("content://com.android.externalstorage.documents/tree/dest")
    val image = Uri.parse("content://com.android.externalstorage.documents/document/photo")
    val documents = FakeDocumentsGateway().apply {
        destNames.add("photo.jpg")
        renameResult = null
    }
    val (mover, _) = mover(documents)

    mover.move(listOf(image), source, dest)

    assertEquals(listOf(image to "photo (1).jpg"), documents.renameCalls)
    assertTrue(documents.moveCalls.isEmpty())
    assertEquals(listOf("photo (1).jpg"), documents.createNames)
    assertEquals(listOf(image), documents.deleted.filter { it == image })
}

@Test
fun move_renameOkMoveFails_renamesBackThenCopyDeletesOriginal() = runBlocking {
    val source = Uri.parse("content://com.android.externalstorage.documents/tree/src")
    val dest = Uri.parse("content://com.android.externalstorage.documents/tree/dest")
    val image = Uri.parse("content://com.android.externalstorage.documents/document/photo")
    val renamed = Uri.parse("content://com.android.externalstorage.documents/document/renamed")
    val documents = FakeDocumentsGateway().apply {
        destNames.add("photo.jpg")
        renameResult = renamed
        moveResult = null
    }
    val (mover, _) = mover(documents)

    mover.move(listOf(image), source, dest)

    assertEquals(
        listOf(image to "photo (1).jpg", renamed to "photo.jpg"),
        documents.renameCalls,
    )
    assertEquals(listOf(renamed), documents.moveCalls)
    assertEquals(listOf("photo (1).jpg"), documents.createNames)
    assertTrue(documents.deleted.contains(image))
}
```

For `move_renameReturnsNull_copyDeletesOriginal`, `FakeDocumentsGateway.deleteDocument` currently treats `createdUri` as dest (always returns true) and others as source. `deleted` will contain `createdUri` then `image` if copy-delete succeeds. Assert `documents.deleted.contains(image)` rather than equality if the incomplete-dest cleanup list is noisy.

`FakeDocumentsGateway` must compile `renameDocument` once the interface adds it; until then these overrides fail to compile — add the interface method in Step 3 in the same change set as the tests if the compiler blocks running tests. Prefer: add the interface method throwing `UnsupportedOperationException` in the fake first so tests compile and fail on assertions.

- [ ] **Step 2: Run tests to verify they fail**

Run:

```
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export GRADLE_USER_HOME="$PWD/.gradle/home"
./gradlew test --tests "com.example.wallchanger.wallpaper.ImageMoverTest.move_sameAuthorityNameCollision_renamesThenMoves"
```

Expected: FAIL — collision still copy-deletes (`createNames` not empty / `renameCalls` empty), or compile error until `renameDocument` exists.

- [ ] **Step 3: Implement `renameDocument` and ImageMover branch**

Add to `DocumentsGateway`:

```kotlin
fun renameDocument(documentUri: Uri, displayName: String): Uri?
```

Add to `AndroidDocumentsGateway`:

```kotlin
override fun renameDocument(documentUri: Uri, displayName: String): Uri? {
    return try {
        DocumentsContract.renameDocument(resolver, documentUri, displayName)
    } catch (e: SecurityException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
```

In `ImageMover.moveOneUnchecked`, replace the same-authority block (from `renameRequired` through `return copyDelete(...)`) with:

```kotlin
val renameRequired = chosen != meta.displayName
val sourceAuth = documents.authority(image)
val destAuth = documents.authority(destFolder)
val sameAuthority = sourceAuth != null && sourceAuth == destAuth
var document = image
if (sameAuthority) {
    if (renameRequired) {
        val renamed = documents.renameDocument(image, chosen)
        if (renamed != null) {
            document = renamed
        }
    }
    val canMove = !renameRequired || document != image
    if (canMove) {
        val moved = documents.moveDocument(document, sourceFolder, destFolder)
        if (moved != null) {
            return MoveItemResult(
                sourceUri = image,
                destUri = moved,
                outcome = MoveOutcome.MOVED,
                message = "Moved",
            )
        }
        if (document != image) {
            val restored = documents.renameDocument(document, meta.displayName)
            document = restored ?: document
        }
    }
}
return copyDelete(document, destFolder, meta, chosen)
```

When rename-back returns a URI, `copyDelete` must delete that URI (the live source). If rename-back returns null, delete the renamed URI. `MoveItemResult.sourceUri` stays the original `image` so the grid can drop the user’s selected URI.

For the restore-then-copy-delete test, `FakeDocumentsGateway.renameDocument` always returns `renameResult` (`renamed`). Restore therefore “succeeds” with `renamed`, and `copyDelete(renamed)` would delete `renamed` not `image`. Change the fake so the **second** rename returns `image`:

```kotlin
override fun renameDocument(documentUri: Uri, displayName: String): Uri? {
    renameThrows?.let { throw it }
    renameCalls += documentUri to displayName
    if (renameCalls.size > 1) return restoreResult ?: documentUri
    return renameResult
}
```

Add `var restoreResult: Uri? = null` and in `move_renameOkMoveFails_renamesBackThenCopyDeletesOriginal` set `restoreResult = image`.

- [ ] **Step 4: Run ImageMoverTest**

Run:

```
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export GRADLE_USER_HOME="$PWD/.gradle/home"
./gradlew test --tests "com.example.wallchanger.wallpaper.ImageMoverTest"
```

Expected: PASS (cache tests still expect `rebuildCache` until Task 2).

- [ ] **Step 5: Commit**

Skip unless the user asks.

---

### Task 2: Patch image-list caches from the batch result

**Files:**
- Modify: `app/src/main/java/com/example/wallchanger/wallpaper/ImageSource.kt`
- Modify: `app/src/main/java/com/example/wallchanger/wallpaper/ImageMover.kt`
- Modify: `app/src/test/java/com/example/wallchanger/wallpaper/ImageMoverTest.kt`
- Modify: `app/src/test/java/com/example/wallchanger/wallpaper/DocumentFileImageSourceTest.kt`
- Modify: `app/src/test/java/com/example/wallchanger/wallpaper/WallpaperUpdaterTest.kt`

**Interfaces:**
- Consumes: `FolderImageCacheDao.get` / `put`; existing `rebuildCache`
- Produces: `suspend fun applyMovedUris(sourceFolder: Uri, destFolder: Uri, removedFromSource: List<Uri>, addedToDest: List<Uri>)`

- [ ] **Step 1: Write the failing tests**

Add to `ImageSource` in test fakes first so production still fails the mover test.

`DocumentFileImageSourceTest.kt`:

```kotlin
@Test
fun applyMovedUris_patchesExistingRowsWithoutClearingDest() = runBlocking {
    val sourceFolder = Uri.parse("content://tree/src")
    val destFolder = Uri.parse("content://tree/dest")
    val keep = Uri.parse("content://tree/src/keep")
    val gone = Uri.parse("content://tree/src/gone")
    val destKeep = Uri.parse("content://tree/dest/keep")
    val destNew = Uri.parse("content://tree/dest/new")
    val dao = FakeFolderImageCacheDao()
    dao.put(
        FolderImageCache(
            sourceFolder.toString(),
            listOf(keep, gone).joinToString("\n") { it.toString() },
            cachedAtMs = 1L,
        ),
    )
    dao.put(
        FolderImageCache(
            destFolder.toString(),
            destKeep.toString(),
            cachedAtMs = 1L,
        ),
    )
    val source = DocumentFileImageSource(RuntimeEnvironment.getApplication(), dao)

    source.applyMovedUris(
        sourceFolder = sourceFolder,
        destFolder = destFolder,
        removedFromSource = listOf(gone),
        addedToDest = listOf(destNew),
    )

    assertEquals(
        listOf(keep),
        source.getCachedImages(sourceFolder),
    )
    assertEquals(
        listOf(destKeep, destNew),
        source.getCachedImages(destFolder),
    )
    assertTrue(dao.get(sourceFolder.toString())!!.cachedAtMs > 1L)
    assertTrue(dao.get(destFolder.toString())!!.cachedAtMs > 1L)
}

@Test
fun applyMovedUris_missingDestRow_rebuildsDest() = runBlocking {
    val sourceFolder = Uri.parse("content://tree/src")
    val destFolder = Uri.parse(
        "content://com.android.externalstorage.documents/tree/primary%3ADest",
    )
    val dao = FakeFolderImageCacheDao()
    dao.put(
        FolderImageCache(sourceFolder.toString(), "content://tree/src/a", 1L),
    )
    val source = DocumentFileImageSource(RuntimeEnvironment.getApplication(), dao)

    source.applyMovedUris(
        sourceFolder = sourceFolder,
        destFolder = destFolder,
        removedFromSource = emptyList(),
        addedToDest = listOf(Uri.parse("content://tree/dest/new")),
    )

    // Robolectric has no children; rebuild writes an empty dest row rather than
    // seeding only addedToDest (disk is source of truth).
    assertEquals("", dao.get(destFolder.toString())!!.imageUris)
}
```

Add `import org.junit.Assert.assertTrue`.

In `RecordingImageSource`:

```kotlin
data class MovedUrisPatch(
    val sourceFolder: String,
    val destFolder: String,
    val removedFromSource: List<Uri>,
    val addedToDest: List<Uri>,
)

val patches = mutableListOf<MovedUrisPatch>()

override suspend fun applyMovedUris(
    sourceFolder: Uri,
    destFolder: Uri,
    removedFromSource: List<Uri>,
    addedToDest: List<Uri>,
) {
    patches += MovedUrisPatch(
        sourceFolder.toString(),
        destFolder.toString(),
        removedFromSource,
        addedToDest,
    )
}
```

Replace `move_rebuildsSourceAndDestCaches` with:

```kotlin
@Test
fun move_patchesCachesFromBatchResult() = runBlocking {
    val destUri = Uri.parse("content://com.dest/created")
    val documents = FakeDocumentsGateway().apply { createdUri = destUri }
    val (mover, images) = mover(documents)

    mover.move(listOf(photo), sourceFolder, destFolder)

    assertTrue(images.rebuilt.isEmpty())
    assertEquals(1, images.patches.size)
    assertEquals(sourceFolder.toString(), images.patches.single().sourceFolder)
    assertEquals(destFolder.toString(), images.patches.single().destFolder)
    assertEquals(listOf(photo), images.patches.single().removedFromSource)
    assertEquals(listOf(destUri), images.patches.single().addedToDest)
}

@Test
fun move_leftoverDuplicate_keepsSourceUri_addsDestUri() = runBlocking {
    val destUri = Uri.parse("content://com.dest/created")
    val documents = FakeDocumentsGateway().apply {
        createdUri = destUri
        deleteSourceSucceeds = false
    }
    val (mover, images) = mover(documents)

    mover.move(listOf(photo), sourceFolder, destFolder)

    assertTrue(images.patches.single().removedFromSource.isEmpty())
    assertEquals(listOf(destUri), images.patches.single().addedToDest)
}
```

`FakeImageSource` in `WallpaperUpdaterTest.kt`:

```kotlin
override suspend fun applyMovedUris(
    sourceFolder: Uri,
    destFolder: Uri,
    removedFromSource: List<Uri>,
    addedToDest: List<Uri>,
) = Unit
```

- [ ] **Step 2: Run tests to verify they fail**

Run:

```
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export GRADLE_USER_HOME="$PWD/.gradle/home"
./gradlew test --tests "com.example.wallchanger.wallpaper.ImageMoverTest.move_patchesCachesFromBatchResult" --tests "com.example.wallchanger.wallpaper.DocumentFileImageSourceTest"
```

Expected: FAIL — `applyMovedUris` missing or `rebuilt` still populated.

- [ ] **Step 3: Implement `applyMovedUris` and switch ImageMover**

On `ImageSource`:

```kotlin
suspend fun applyMovedUris(
    sourceFolder: Uri,
    destFolder: Uri,
    removedFromSource: List<Uri>,
    addedToDest: List<Uri>,
)
```

In `DocumentFileImageSource`:

```kotlin
override suspend fun applyMovedUris(
    sourceFolder: Uri,
    destFolder: Uri,
    removedFromSource: List<Uri>,
    addedToDest: List<Uri>,
) {
    patchOrRebuild(sourceFolder, remove = removedFromSource, add = emptyList())
    patchOrRebuild(destFolder, remove = emptyList(), add = addedToDest)
}

private suspend fun patchOrRebuild(folderUri: Uri, remove: List<Uri>, add: List<Uri>) {
    val cached = cacheDao.get(folderUri.toString())
    if (cached == null) {
        rebuildCache(folderUri)
        return
    }
    val next = decode(cached.imageUris).toMutableList()
    val removeSet = remove.map { it.toString() }.toSet()
    next.removeAll { it.toString() in removeSet }
    for (uri in add) {
        if (next.none { it.toString() == uri.toString() }) next += uri
    }
    cacheDao.put(
        FolderImageCache(
            folderUri.toString(),
            encode(next),
            System.currentTimeMillis(),
        ),
    )
}
```

In `ImageMover.move`, replace the two `rebuildCache` lines with:

```kotlin
val removedFromSource = items.mapNotNull { item ->
    item.sourceUri.takeIf { item.outcome == MoveOutcome.MOVED }
}
val addedToDest = items.mapNotNull { item ->
    item.destUri.takeIf {
        item.outcome == MoveOutcome.MOVED || item.outcome == MoveOutcome.LEFTOVER_DUPLICATE
    }
}
imageSource.applyMovedUris(sourceFolder, destFolder, removedFromSource, addedToDest)
```

- [ ] **Step 4: Run wallpaper unit tests**

Run:

```
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export GRADLE_USER_HOME="$PWD/.gradle/home"
./gradlew test --tests "com.example.wallchanger.wallpaper.*"
```

Expected: PASS.

- [ ] **Step 5: Commit**

Skip unless the user asks.

---

## Spec coverage (self-review)

| Spec requirement | Task |
|---|---|
| Rename then `moveDocument` on same-authority collision | Task 1 |
| Rename null → copy-delete original | Task 1 |
| Move null after rename → rename-back then copy-delete | Task 1 |
| Different authority: no rename/move | Task 1 |
| Patch existing cache rows; `cachedAtMs` now | Task 2 |
| Missing row → `rebuildCache` that folder | Task 2 |
| MOVED / LEFTOVER / FAILED cache mapping | Task 2 |
| Sequential / leftover / no parallel / no buffer heuristic | Unchanged; no task |

No placeholders. `renameDocument` / `applyMovedUris` signatures are the same in Task 1, Task 2, and the spec.
