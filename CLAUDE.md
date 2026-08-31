<!-- agent-rules-bootstrap:start -->
# Claude Code Adapter

Once per session, if it is not already in context, read and follow `AGENTS.md` in this repository. Do not re-read it unless it changed on disk.
<!-- agent-rules-bootstrap:end -->

# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project status

Fresh Android Studio "Empty Activity" (Compose) template, package `com.example.wallchanger`. No custom features implemented yet — `MainActivity.kt` still contains the generated `Greeting` composable.

## Commands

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
- `ui/theme/` holds the Compose Material3 theme (`Color.kt`, `Theme.kt`, `Type.kt`) wired through `WallChangerTheme`.
- Dependency versions are centralized in `gradle/libs.versions.toml` (version catalog) and referenced from `app/build.gradle.kts` via `libs.*` aliases — add/bump dependencies there, not as inline coordinates.
- `minSdk 26`, `targetSdk`/`compileSdk 37`, Kotlin 2.2.10, AGP 9.3.2.
