# WallChanger

## Functionality changes

Whenever the user asks to add or modify app functionality, automatically load
and apply the `$grill-with-docs` skill before implementing the change. Check
the code and existing documentation first. For design questions that still
need the user's input, ask one at a time, include your recommendation, and
wait for the answer before continuing the design discussion.

## Project status

WallChanger is a single-module Android wallpaper app with package
`com.bazaku.wallchanger`. Users select folders through the Storage Access
Framework (SAF); the app persists the grants, caches their direct child image
URIs, chooses an eligible weighted random image, and displays it through the
WallChanger live-wallpaper service.

The app also has a manual change action in the Folders and Preview tabs and in
the Glance app widget. When the live wallpaper is active, those entry points
signal the live-wallpaper service to rotate. Otherwise they choose and record
the next image in `LastWallpaperStore` for the app UI/backdrop.

## Repository and build

- The repository contains one Gradle module: `:app`.
- `MainActivity` is the only activity and manually wires the database,
  repository, image source, updater, and stores before calling `setContent`.
  There is no dependency-injection framework.
- Dependency versions belong in `gradle/libs.versions.toml`; use the catalog
  aliases from `app/build.gradle.kts` instead of inline coordinates.
- Current toolchain/configuration: AGP `9.3.2`, Kotlin `2.2.10`, KSP
  `2.2.10-2.0.2`, compile/target SDK `37`, and min SDK `26`.
- Release builds use the debug signing configuration and have optimization
  disabled in `app/build.gradle.kts`; `release.sh` assembles the release and
  opens its output directory on macOS.

Useful commands:

```sh
./gradlew test                 # JVM unit tests
./gradlew lint                 # Android lint
./gradlew connectedAndroidTest # instrumentation/Compose tests; needs a device
./gradlew assembleDebug
./gradlew assembleRelease
```

Run focused JVM tests with `./gradlew test --tests "fully.qualified.TestName"`.
Do not assume `connectedAndroidTest` is available unless an emulator or device
is connected.

## Architecture

### Data

- `data/AppDatabase.kt` defines the Room database, currently schema version 6,
  with explicit migrations and destructive fallback for unsupported versions.
- `WatchedFolder` and `FolderDao` store SAF tree URIs, display names, enabled
  state, day/time schedules, and folder weights from 1 through 99.
- `FolderImageCache` and `FolderImageCacheDao` store per-folder image URIs,
  cache time, and each image's last-modified metadata.
- `FolderRepository` combines DAO operations with
  `UriPermissionManager`. It persists read/write SAF grants, releases them on
  removal, filters enabled folders by the current schedule, and migrates cache
  and wallpaper-position data when a tree URI is re-granted.
- `WallpaperPosition` and `WallpaperPositionStore` persist per-image focal
  points and provide migration/pruning when images or folders move.

`DocumentFileImageSource` is implemented in `wallpaper/ImageSource.kt`. It
lists direct image children through `DocumentsContract`, uses a 12-hour cache
TTL, returns stale cached entries while refreshing in the background, and
prunes positions that no longer exist. Preserve this stale-while-revalidate
behavior unless the feature explicitly requires otherwise.

### Wallpaper and file operations

- `WallpaperUpdater` selects a currently eligible folder with weighted random
  selection, then selects a random image from that folder's cache.
- `RandomPick.kt` contains the random/weighted selection helpers; do not
  materialize a larger image source than the current interfaces require.
- `WallpaperChangeAction` is the shared entry point for manual changes from the
  UI and widget. `LastWallpaperStore` communicates rotate/reload requests and
  remembers the current image, folder, and sampled luminance.
- `WallChangerWallpaperService` is the live-wallpaper `WallpaperService`.
  Its engine decodes and crops bitmaps, applies saved focal positions, draws
  dim overlays, publishes wallpaper colors, and crossfades manual rotations.
- `HourlyRotationScheduler` uses an `AlarmManager` allow-while-idle wakeup
  alarm, not a handler-only timer, so scheduled rotation can work through Doze.
  Unlock rotation and timer rotation coordinate through the scheduler to avoid
  an unintended duplicate change.
- `WallpaperSettingsStore` stores the unlock setting, rotation interval (off,
  10/15/30 minutes, or 1 hour), dim opacity, and light-wallpaper-only dimming
  in `SharedPreferences`.
- `DocumentsGateway` and `ImageMover` implement image deletion and moving
  between SAF folders, including collision-safe names, move versus copy/delete
  fallback, partial failures, cache rebuilds, last-wallpaper migration, and
  focal-position migration.
- `BitmapCropUtil`, `WallpaperLuminance`, and `WallpaperDim` contain the image
  rendering and luminance/dimming rules. Keep crop and focal-position behavior
  consistent between the UI preview and the live-wallpaper service.

### UI and Android components

- The UI is Jetpack Compose-only: do not add XML layouts, Fragments, or
  view-based screens. XML resources remain for manifest-linked metadata,
  themes, the live-wallpaper declaration, widget metadata, and drawables.
- `MainActivity` applies `WallChangerTheme` and hosts `AppNavigation`.
- `AppNavigation` provides the Folders, Preview, and Settings bottom tabs and
  renders `WallpaperBackdrop` behind the content.
- `FolderListScreen` uses Navigation Compose routes `list`, `preview`,
  `moveDest`, and `fullscreen`. It owns the selected folder/images and route
  state; do not describe this as a local sealed-class navigation model.
- The Folders flow is composed of `FolderRow`, `ImageListScreen`,
  `MoveDestScreen`, `ScheduleDialog`, and `WeightDialog`. It supports SAF tree
  selection/re-granting, enable/disable, schedule and weight editing, image
  sorting/selection, image deletion, and cross-folder moves.
- `FullscreenImageScreen` uses `HorizontalPager` and also edits a photo's
  focal point with a composition grid. `WallpaparPreviewScreen` shows the current
  wallpaper and offers manual rotation and position editing.
- `SettingsScreen` exposes rotation/unlock/dimming options;
  `WallpaperDebugScreen` reports current wallpaper metadata and colors.
- `service/WallChangerWallpaperService.kt` is declared in the manifest with
  `BIND_WALLPAPER`. `widget/ChangeWallpaperWidget.kt` declares the Glance
  app-widget receiver and invokes `WallpaperChangeAction`.
- `ui/theme/` contains the Material 3 theme (`Color.kt`, `Theme.kt`, and
  `Type.kt`).

## Important invariants

- SAF tree grants need both read and write access because moving/deleting images
  mutates provider documents. A re-grant must be checked against the expected
  tree document ID; release a mismatched or obsolete grant.
- When moving or deleting images, keep the source/destination image caches,
  `LastWallpaperStore`, and `WallpaperPositionStore` consistent. Prefer the
  existing `ImageMover`/`DocumentsGateway` and image-source cache APIs.
- Room schema changes require a version increment, a migration, and matching
  database tests.
- New dependencies must be added to the version catalog first.
- Preserve the package name, manifest declarations, live-wallpaper behavior,
  and the direct-child image semantics unless the requested feature explicitly
  changes them.

## Tests

JVM tests are in `app/src/test` and use JUnit, Mockito, Robolectric, and the
coroutines test library. Instrumented tests are in `app/src/androidTest` and
include Room and Compose UI coverage. Update or add tests alongside behavior
changes, especially for SAF permissions, cache refresh/migration, weighted
selection, move/delete partial failures, wallpaper scheduling, and navigation.
