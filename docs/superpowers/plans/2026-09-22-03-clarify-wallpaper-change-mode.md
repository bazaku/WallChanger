# Clarify Static and Live Wallpaper Change Behavior Implementation Plan

**Goal:** Make the non-live behavior of manual wallpaper changes explicit and
ensure the UI, widget, and action result match the product’s actual wallpaper
mode.

**Current evidence:** `WallpaperChangeAction.change()` signals the live
wallpaper service when it is active. When it is inactive, it picks an image and
updates `LastWallpaperStore`, but it does not call Android’s
`WallpaperManager.setBitmap`/`setStream`. The Folders and Preview screens still
present this as “Change wallpaper now.”

## Decision gate

- [ ] Confirm whether WallChanger is intentionally live-wallpaper-only.
- [ ] If live-only, choose the live-only path below. If static wallpaper
  support is a product requirement, implement the static path instead.

## Live-only path (default recommendation)

### File map

| File | Role |
|---|---|
| `wallpaper/WallpaperChangeAction.kt` | Return a distinct inactive/unavailable result |
| `wallpaper/LiveWallpaperStatus.kt` | Centralize active-mode detection |
| `ui/FolderListScreen.kt` | Avoid presenting a misleading manual action when inactive |
| `ui/PreviewScreen.kt` | Disable or relabel manual rotation when inactive |
| `widget/ChangeWallpaperWidget.kt` | Reflect unavailable live-wallpaper state safely |
| Related unit/UI tests | Lock down the chosen user-facing behavior |

### Steps

- [ ] Replace the ambiguous Boolean result with a small result type, or define
  a documented inactive-mode result.
- [ ] Make inactive-mode messaging tell the user to enable WallChanger as the
  live wallpaper.
- [ ] Ensure the widget action does not report success when no system wallpaper
  changed.
- [ ] Add tests for active, inactive, no eligible folder, and rotation timeout
  paths.

## Static-support path

- [ ] Introduce a `WallpaperApplier` abstraction with an Android implementation
  backed by `WallpaperManager`.
- [ ] Decode/crop the chosen image with the same saved focal position rules as
  the live service, apply it only after a successful system update, and then
  update `LastWallpaperStore`.
- [ ] Define behavior for display-size changes, decode failures, missing SAF
  grants, and system wallpaper update errors.
- [ ] Use a fake applier in unit tests and add an Android integration test for
  the actual wallpaper update path where the test environment permits it.

## Acceptance criteria

- Manual change, Preview, Folders, and widget behavior agree about whether a
  wallpaper change actually occurred.
- The app never reports success when it only changed its internal backdrop.
- Live rotation behavior and `LastWallpaperStore.requestRotateAndAwaitUpdate`
  remain intact.

