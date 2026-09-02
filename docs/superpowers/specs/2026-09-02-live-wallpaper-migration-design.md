# WallChanger — Migrate to WallpaperService (Live Wallpaper)

Date: 2026-09-02

Supersedes the accessibility-service-based auto-wallpaper design in
`2026-08-31-wallpaper-changer-design.md` (lock-detection section only — folder
picking, Room data model, and add/remove-folder UI are unaffected and carry
over unchanged).

## Motivation

Current implementation uses `WallpaperManager.setBitmap` triggered by an
`AccessibilityService` listening for `ACTION_SCREEN_OFF`. This requires the
user to grant `BIND_ACCESSIBILITY_SERVICE` — a broad, unrelated-looking
permission that's a poor fit for what the app actually does. Switching to a
real `android.service.wallpaper.WallpaperService` (live wallpaper) removes
that permission entirely; enabling a live wallpaper is a standard, narrowly-
scoped system flow.

## Requirements

- Remove `WallpaperChangerAccessibilityService`, `BIND_ACCESSIBILITY_SERVICE`,
  `accessibility_service_config.xml`, and `SET_WALLPAPER` permission.
- New `WallChangerWallpaperService` (live wallpaper) replaces it.
- Rotation trigger: device unlock (`ACTION_USER_PRESENT`), matching current
  screen-off+keyguard-check UX as closely as possible without accessibility
  permission.
- Rendering: static draw per rotation (crop/scale to fill, same as today),
  plus a short crossfade animation (~300–500ms) between old and new image
  during the transition only — no continuous draw loop while idle.
- "Refresh now" button in UI must still be able to force an immediate
  rotation on the running engine.
- Last-set image preview in `FolderListScreen` must keep working unchanged.
- "Enable auto wallpaper" flow must let the user set this live wallpaper
  active in one tap, and the UI must be able to tell whether it's currently
  active.

## Architecture

### `WallChangerWallpaperService`

New class, `app/src/main/java/com/example/wallchanger/service/WallChangerWallpaperService.kt`,
extends `android.service.wallpaper.WallpaperService`. Only responsibility:
`onCreateEngine()` returns a `RotatingEngine`.

Manifest registration:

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

`res/xml/wallpaper.xml` — minimal descriptor, no settings activity:

```xml
<wallpaper xmlns:android="http://schemas.android.com/apk/res/android" />
```

Remove entirely: `WallpaperChangerAccessibilityService.kt`,
`res/xml/accessibility_service_config.xml`, the `<service>` entry for the
accessibility service, `BIND_ACCESSIBILITY_SERVICE` usage, and the
`SET_WALLPAPER` `<uses-permission>`.

### `RotatingEngine` (inner class of `WallChangerWallpaperService`)

- Constructs the same dependency chain the accessibility service used to
  build: `FolderRepository`, `DocumentFileImageSource`, `LastWallpaperStore`,
  and a `WallpaperUpdater`.
- `onCreate(surfaceHolder)`:
  - Register a `BroadcastReceiver` for `Intent.ACTION_USER_PRESENT`
    (`context.registerReceiver`, no permission required); on receipt, call
    `rotate()`.
  - Register a `SharedPreferences.OnSharedPreferenceChangeListener` on the
    same prefs file `LastWallpaperStore` uses, watching a `rotate_request`
    key; on change, call `rotate()`. This is how the UI's "Refresh now"
    button reaches the running engine.
  - If a last-known image exists (`LastWallpaperStore`), decode and draw it
    immediately (covers engine restart without waiting for next unlock).
- `rotate()`:
  1. `val next = wallpaperUpdater.pickNext()` — returns a `Uri?`.
  2. If `null` (no enabled folder / no images), no-op.
  3. Decode+crop/scale the new bitmap to surface size (reuse existing crop
     logic, moved to `BitmapCropUtil`, see below).
  4. Run a short crossfade: draw N interpolated frames (alpha blend old →
     new bitmap) over ~300–500ms via `Handler.postDelayed`, then stop —
     no draw loop while idle.
  5. `lastWallpaperStore.set(next)` so `FolderListScreen`'s preview stays in
     sync (same contract as today).
- `onSurfaceCreated`/`onSurfaceRedrawNeeded`: redraw the last-decoded bitmap
  statelessly (covers screen rotation/resize/resume) — no rotation logic
  runs here, just a redraw of current state.
- `onDestroy`: unregister the broadcast receiver and the prefs listener.

### `BitmapCropUtil` (new, extracted from `WallpaperSetter.kt`)

Move `decodeCroppedBitmap`, `calculateInSampleSize`, `centerFillCropRect` out
of `WallpaperSetter.kt` into this new object, unchanged in behavior. Used by
`RotatingEngine` to prepare each bitmap for the surface's dimensions.

### `WallpaperSetter.kt`

Delete `WallpaperSetter` interface and `SystemWallpaperSetter` entirely —
`WallpaperManager.setBitmap` is no longer used anywhere; the engine draws
directly to its own surface.

### `WallpaperUpdater.kt`

Change public surface from `updateWallpaper(): Boolean` to
`pickNext(): Uri?` — picks a random enabled folder then random image and
returns its `Uri`, without knowing anything about drawing or setting. Same
folder/image-picking internals as today, this is a signature change only.

Two callers:
- `RotatingEngine.rotate()` — draws the returned Uri onto the live surface.
- `FolderListViewModel.applyWallpaperNow()` — writes a timestamp to the
  `rotate_request` SharedPreferences key (nudging a running engine to
  rotate+draw). If the live wallpaper isn't currently active, there's no
  surface to draw to; in that case `applyWallpaperNow` calls
  `wallpaperUpdater.pickNext()` directly and writes the result to
  `LastWallpaperStore` so the preview still updates, with no drawing.

### `LastWallpaperStore.kt`

Unchanged — still the SharedPreferences-backed store of the last-picked
image Uri, read by `FolderListScreen` for the preview thumbnail.

### UI changes

`FolderListScreen.kt`:
- `isAutoWallpaperEnabled()`: replace the accessibility-service-list check
  with `WallpaperManager.getInstance(context).wallpaperInfo?.component ==
  ComponentName(context, WallChangerWallpaperService::class.java)`.
- "Turn on auto wallpaper" dialog: replace
  `Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)` with
  `Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(
  WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, componentName)` — sets
  this live wallpaper active directly, no picker screen.
- "Refresh now" button: unchanged trigger point in the UI, but
  `FolderListViewModel.applyWallpaperNow` now writes the `rotate_request`
  pref (see above) instead of calling a `WallpaperSetter`.

`FolderListViewModel.kt`: `applyWallpaperNow` updated per above; no other
changes.

### Permissions (manifest)

- Remove: `SET_WALLPAPER`, `BIND_ACCESSIBILITY_SERVICE` usage.
- Add: none requested by the app — `BIND_WALLPAPER` is declared on the
  service and enforced by the system, not requested at runtime.

## Testing

- `WallpaperUpdaterTest.kt`: update to assert against `pickNext(): Uri?`
  return value instead of a `FakeWallpaperSetter` side effect. Same
  folder/image-picking cases as today (empty, all-disabled, single image).
- `BitmapCropUtil` inherits any existing crop/scale test coverage unchanged
  (logic unmoved, only relocated).
- Manual verification (documented in PR description): set live wallpaper via
  the in-app button, confirm it activates without any permission prompt,
  unlock the device repeatedly and confirm the wallpaper rotates with a
  visible crossfade, confirm "Refresh now" rotates immediately, confirm the
  in-app preview thumbnail updates each time, reboot the device and confirm
  rotation-on-unlock still works without reopening the app.

## Out of scope

- Live wallpaper preview inside `ACTION_CHANGE_LIVE_WALLPAPER`'s system
  preview screen beyond default behavior.
- Interactive/touch-reactive wallpaper behavior.
- Continuous ambient animation while idle (crossfade only runs during a
  rotation, then stops).
- Changing folder-picking/Room data model — unaffected by this migration.

## File-level plan

New files:
- `service/WallChangerWallpaperService.kt`
- `wallpaper/BitmapCropUtil.kt`
- `res/xml/wallpaper.xml`

Deleted files:
- `service/WallpaperChangerAccessibilityService.kt`
- `res/xml/accessibility_service_config.xml`
- `wallpaper/WallpaperSetter.kt`

Modified files:
- `wallpaper/WallpaperUpdater.kt` — `updateWallpaper(): Boolean` →
  `pickNext(): Uri?`
- `ui/FolderListViewModel.kt` — `applyWallpaperNow` writes `rotate_request`
  pref / falls back to `pickNext()` for preview-only update
- `ui/FolderListScreen.kt` — enabled-check + enable-dialog intent swap
- `AndroidManifest.xml` — remove accessibility service + its permission +
  `SET_WALLPAPER`; add wallpaper service + `BIND_WALLPAPER`
- `app/src/test/java/com/example/wallchanger/wallpaper/WallpaperUpdaterTest.kt`

## Acceptance criteria

1. No `SET_WALLPAPER` or `BIND_ACCESSIBILITY_SERVICE` permission remains in
   the manifest or is requested at runtime.
2. Tapping "Turn on auto wallpaper" activates this app's live wallpaper in
   one step, no accessibility settings screen involved.
3. `isAutoWallpaperEnabled()` correctly reflects whether this live wallpaper
   is the active one.
4. Unlocking the device rotates the wallpaper with a visible crossfade,
   picking only from enabled folders, matching current picking behavior.
5. "Refresh now" rotates immediately while the live wallpaper is active, and
   updates the in-app preview even when it isn't.
6. Surviving reboot: after reboot, unlocking still rotates the wallpaper
   without reopening the app.
7. Unit tests for `WallpaperUpdater.pickNext()` pass.
