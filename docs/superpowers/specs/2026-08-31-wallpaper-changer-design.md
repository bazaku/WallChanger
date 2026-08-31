# WallChanger — Design & Implementation Plan

Date: 2026-08-31

## Summary

Android app that changes the device wallpaper (home + lock screen) to a random
image whenever the screen locks. Users can add multiple image folders, each
individually toggleable on/off. Works automatically after device reboot with
no manual relaunch of the app.

## Requirements (from discovery)

- Add multiple folders via system folder picker (SAF), each with independent
  enable/disable toggle in-app.
- On screen lock: pick a random *enabled* folder, then a random image inside
  it (folder chosen first, then image — not a merged pool), set as wallpaper
  for both home and lock screen.
- Must survive reboot without the user manually opening the app or
  re-granting anything beyond the one-time setup.
- No permanent notification icon requirement — ruled out foreground service.

## Architecture

### Folder access — Storage Access Framework (SAF)

- `Intent.ACTION_OPEN_DOCUMENT_TREE` to let user pick a folder.
- `ContentResolver.takePersistableUriPermission(uri, FLAG_GRANT_READ)` so
  access survives reboot without re-prompting.
- Enumerate images via `DocumentFile.fromTreeUri(...).listFiles()`, filtered
  to image MIME types.
- No `READ_EXTERNAL_STORAGE`/`MANAGE_EXTERNAL_STORAGE` needed.

### Lock detection — Accessibility Service

- `WallpaperChangerAccessibilityService : AccessibilityService`.
- User enables it once via Settings > Accessibility (app provides a button
  that opens the accessibility settings screen with an explanation).
- Android automatically keeps an enabled accessibility service running and
  re-binds it after reboot — no `BOOT_COMPLETED` receiver or foreground
  service needed, and no persistent notification.
- In `onServiceConnected()`, dynamically register a `BroadcastReceiver` for
  `Intent.ACTION_SCREEN_OFF`; unregister in `onDestroy()`/`onUnbind()`.
- On receiving `ACTION_SCREEN_OFF`, confirm via
  `KeyguardManager.isKeyguardLocked()` before changing wallpaper (screen-off
  can happen without a lock in rare configs — skip if not actually locked).
- `accessibility_service_config.xml`: minimal config — no event types beyond
  default, `canRetrieveWindowContent="false"`; service only needs to exist
  and run, not inspect UI.

### Data model — Room

Single table, no DAO complexity needed beyond CRUD:

```kotlin
@Entity(tableName = "watched_folders")
data class WatchedFolder(
    @PrimaryKey val uri: String,   // persisted tree URI, string form
    val displayName: String,       // derived from DocumentFile.name
    val enabled: Boolean = true,
)
```

`FolderDao`: `getAll(): Flow<List<WatchedFolder>>`, `insert`, `delete`,
`setEnabled(uri, enabled)`.

### Wallpaper selection logic (plain, testable, no Android framework types)

```kotlin
fun pickFolder(folders: List<WatchedFolder>): WatchedFolder? // random among enabled
fun pickImage(images: List<Uri>): Uri?                       // random
```

Called from a small `WallpaperUpdater` class that:
1. Reads enabled folders from `FolderDao` (one-shot query).
2. If none enabled → no-op.
3. Picks random enabled folder → lists its images via `DocumentFile`.
4. If folder has no images → no-op (does not fall back to another folder;
   keeps behavior simple and predictable).
5. Picks random image → opens `InputStream` via `ContentResolver` → decodes
   downsampled to display size (`BitmapFactory.Options.inSampleSize`) to
   avoid OOM on large photos.
6. `WallpaperManager.getInstance(context).setStream(stream, null, true,
   WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)`.
7. Catches `IOException`/`SecurityException` (e.g. folder deleted, revoked
   permission) — logs and no-ops; does not crash the service.

### UI (MainActivity, Jetpack Compose)

- List of added folders (`LazyColumn`): each row shows display name, a
  `Switch` for enabled/disabled, and a remove (trash) icon.
- "+ Add folder" button → SAF picker → persist permission → insert row
  (default enabled = true).
- Remove: calls `releasePersistableUriPermission` then deletes DB row.
- "Enable auto wallpaper" button/status row: shows whether the accessibility
  service is currently enabled (checked via
  `AccessibilityManager.getEnabledAccessibilityServiceList` or settings
  string lookup) and, if not, opens
  `Settings.ACTION_ACCESSIBILITY_SETTINGS` with a short explanation of why
  the permission is needed.
- ViewModel backed by `FolderDao` `Flow`, exposed as `StateFlow` to Compose.

### Permissions (manifest)

- `SET_WALLPAPER` (normal permission).
- `BIND_ACCESSIBILITY_SERVICE` is declared on the service, not requested at
  runtime — granted by the system when the user enables it in Settings.
- No storage permissions.

### Error handling

- Folder removed from disk or permission revoked externally → wallpaper
  update no-ops for that lock event; no crash, no user-facing error (best
  effort, silent skip is acceptable per one-time-setup nature of the app).
- Empty image list in the picked folder → no-op, try next lock event.
- Decode failure on a single corrupt image → catch, no-op for this cycle
  (does not retry with another image in the same cycle, to keep logic
  simple).

## Testing

- Unit tests (JVM, `app/src/test`) for `pickFolder`/`pickImage` pure
  functions: empty list, single item, all-disabled folders, randomness
  distribution sanity (not statistical rigor, just "returns a valid member
  given valid input, null given empty input").
- Unit tests for `FolderDao` using Room's in-memory test database (insert,
  delete, setEnabled, enabled-only query).
- Manual verification (documented in PR description, not automated): add two
  folders, disable one, lock screen repeatedly, confirm wallpaper only comes
  from the enabled folder on both home and lock screen; reboot device,
  confirm auto-wallpaper still works without reopening the app.

## Out of scope

- Scheduling wallpaper change on a timer (only lock-triggered, per request).
- Cropping/zoom controls, image editing.
- Backup/restore of folder list across app reinstall.
- Android versions below `minSdk 26` (already project floor).

## File-level plan

New files:
- `data/WatchedFolder.kt` — Room entity
- `data/FolderDao.kt` — Room DAO
- `data/AppDatabase.kt` — Room database holder
- `data/FolderRepository.kt` — wraps DAO + SAF permission take/release
- `wallpaper/WallpaperUpdater.kt` — pick + set wallpaper logic
- `wallpaper/RandomPick.kt` — pure `pickFolder`/`pickImage` functions
- `service/WallpaperChangerAccessibilityService.kt`
- `ui/FolderListViewModel.kt`
- `ui/FolderListScreen.kt` — Compose UI (replaces default `Greeting` in
  `MainActivity.kt`)
- `res/xml/accessibility_service_config.xml`

Modified files:
- `MainActivity.kt` — host `FolderListScreen` instead of `Greeting`
- `AndroidManifest.xml` — register service + permissions
- `app/build.gradle.kts` — add Room dependencies (runtime, ktx, compiler via
  ksp/kapt — check version catalog for existing ksp/kapt plugin setup first)
- `gradle/libs.versions.toml` — add Room version entries

## Acceptance criteria

1. User can add ≥2 folders and see them listed with independent toggles.
2. Disabling a folder excludes it from selection (verified by removing all
   images from other folders temporarily, or via unit test + manual check).
3. Removing a folder revokes its URI permission and removes it from the list.
4. After enabling accessibility service once, locking the screen changes
   wallpaper on both home and lock screen without the app being open.
5. After a device reboot (no app relaunch), locking the screen still changes
   the wallpaper.
6. Unit tests for pick logic and DAO pass.
