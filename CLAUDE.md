# Machine-Level Shared Agent Rules Bootstrap

Follow higher-priority system, platform, security, privacy, safety, and explicit
user instructions first.

## Main chat model approval gate

Before taking action on a user request, inspect the main chat model from the
available runtime or session metadata. Proceed without asking when the model
ID belongs to the `gpt-5.6-luna` family, meaning it starts with
`gpt-5.6-luna` (for example, `gpt-5.6-luna`, `gpt-5.6-luna-max`, or
`gpt-5.6-luna-fast`). If the model differs or cannot be verified, stop before
editing files, running commands, delegating, or making external changes, and
ask the user for explicit approval. Do not treat the `/luna` custom subagent's
model as the main chat model. This is an advisory instruction; project rules
cannot enforce Cursor's model selection.

Once per session, if it is not already in context, read and follow:

- `/Users/sanmahapong/.agent-rules/GLOBAL_RULES.md`

Do not re-read that file unless it changed on disk.

For non-trivial work, if they are not already in context:

1. Read `/Users/sanmahapong/.agent-rules/PLAYBOOKS.md`.
2. Load only the playbooks relevant to the request from:
   `/Users/sanmahapong/.agent-rules/playbooks/`.
3. Follow more-specific repository, directory, component, and task-level
   instructions when present.

Non-trivial work: no writes until spec and plan are approved.

When asked which rules are active, report only files actually read in the
current session.

## Project status

Wallpaper-changer app, package `com.example.wallchanger`. Watches user-picked folders (SAF), caches image lists in Room (12h TTL, stale-while-revalidate), and sets wallpaper (static or live) from a random pick on a schedule.

## Commands

Sandboxed agent shells: always export these before any `./gradlew` invocation,
otherwise the wrapper re-downloads Gradle every run (sandbox can only write
inside the workspace; `.gradle` is gitignored):
```
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export GRADLE_USER_HOME="$PWD/.gradle/home"
```

Build:
```
./gradlew build
```

Install debug build to a connected device/emulator:
```
./gradlew installDebug
```

Run unit tests (JVM, `app/src/test`):
```
./gradlew test
```

Run a single unit test class:
```
./gradlew test --tests "com.example.wallchanger.ExampleUnitTest"
```

Run instrumented tests (`app/src/androidTest`, requires device/emulator):
```
./gradlew connectedAndroidTest
```

Lint:
```
./gradlew lint
```

## Architecture

- Single-module app (`:app`); no other Gradle modules.
- UI is 100% Jetpack Compose — no XML layouts, no Fragments/Views. `MainActivity` is the sole `ComponentActivity` and hosts all composables via `setContent`.
- `data/` — Room persistence: `AppDatabase`, `WatchedFolder`/`FolderDao` (watched folders + schedule), `FolderImageCache`/`FolderImageCacheDao` (cached per-folder image URI lists with TTL), `FolderRepository` (combines DAO + `UriPermissionManager` for SAF grants), `UriPermissionManager`/`AndroidUriPermissionManager`.
- `wallpaper/` — `ImageSource`/`DocumentFileImageSource` (lists images under a SAF tree, stream/cache-aware), `RandomPick` (streaming random selection, no full-list materialization), `WallpaperUpdater` (picks an image and applies it), `BitmapCropUtil` (crop/scale to screen), `LastWallpaperStore` (remembers last-applied wallpaper), `LiveWallpaperStatus` (`isWallChangerLiveWallpaperActive`).
- `service/WallChangerWallpaperService.kt` — `WallpaperService` implementation for the live-wallpaper mode, declared in the manifest with `BIND_WALLPAPER` permission.
- `ui/` — `FolderListScreen` (top-level screen) composed of `FolderRow` (per-folder item) and `ScheduleDialog` (schedule picker); `FolderListViewModel` wires `FolderRepository` + `WallpaperUpdater` + `LastWallpaperStore` to the screen. No Navigation Compose — `FolderListScreen` holds a local `FolderListRoute` sealed-class state (List/Preview/Fullscreen) with `BackHandler` for in-app back nav. Tapping a `FolderRow` opens `ImagePreviewScreen` (thumbnail grid via `getCachedImages`); tapping a thumbnail opens `FullscreenImageScreen` (`HorizontalPager`, tap-to-dismiss).
- `ui/theme/` holds the Compose Material3 theme (`Color.kt`, `Theme.kt`, `Type.kt`) wired through `WallChangerTheme`.
- Dependency versions are centralized in `gradle/libs.versions.toml` (version catalog) and referenced from `app/build.gradle.kts` via `libs.*` aliases — add/bump dependencies there, not as inline coordinates.
- `minSdk 26`, `targetSdk`/`compileSdk 37`, Kotlin 2.2.10, AGP 9.3.2.
