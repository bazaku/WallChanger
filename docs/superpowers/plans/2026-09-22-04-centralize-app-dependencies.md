# Centralize Application Dependencies Implementation Plan

**Goal:** Remove repeated construction of the database-backed runtime graph and
make the same repository, stores, image source, and updater wiring available to
the activity, live-wallpaper service, widget, and Compose screens.

**Current evidence:** `MainActivity`, `WallChangerWallpaperService`, and the
Glance widget each construct `FolderRepository`, `WallpaperPositionStore`,
`DocumentFileImageSource`, and `WallpaperUpdater`. Several composables also
construct image sources and obtain the Room singleton directly.

## Architecture

Add a small application-scoped container/factory without introducing a DI
framework. It should own or lazily expose:

- `AppDatabase`
- `LastWallpaperStore`
- `WallpaperPositionStore`
- `FolderRepository`
- `DocumentFileImageSource`
- `WallpaperUpdater`
- `WallpaperSettingsStore`

Keep Android-specific construction in one place and continue passing interfaces
or fakes into unit-testable classes.

## File map

| File | Role |
|---|---|
| `app/src/main/java/com/bazaku/wallchanger/AppContainer.kt` | New application-scoped dependency graph |
| `MainActivity.kt` | Consume the container instead of rebuilding dependencies |
| `service/WallChangerWallpaperService.kt` | Consume the same graph from the service context |
| `widget/ChangeWallpaperWidget.kt` | Consume the same graph for widget actions |
| `ui/FolderListScreen.kt`, `ui/FolderRow.kt`, `ui/MoveDestScreen.kt`, `ui/ImagePreviewScreen.kt` | Receive shared services or use injected screen dependencies |
| Existing unit tests | Verify fakes remain injectable |

## Implementation steps

- [x] Define ownership and lifecycle: use `applicationContext`, lazy
  initialization, and no Activity references in the container.
- [x] Move repeated construction into the container while preserving the
  existing `AppDatabase.getInstance()` singleton semantics.
- [x] Pass the shared `ImageSource`/`WallpaperPositionStore` into screens that
  currently instantiate their own versions.
- [x] Keep `AndroidDocumentsGateway` and other UI operations injectable rather
  than hiding all dependencies behind globals.
- [x] Add tests for container wiring where useful; retain existing focused
  tests for repository/updater behavior.
- [x] Run `./gradlew test` and `./gradlew lint`.
- [ ] Run the relevant instrumentation tests when an Android device or emulator
  is available.

## Acceptance criteria

- Activity, service, widget, and UI use consistent production dependencies.
- No domain object is recreated on every recomposition.
- Unit tests can still substitute fake repositories, image sources, stores, and
  appliers without requiring an Android process.
