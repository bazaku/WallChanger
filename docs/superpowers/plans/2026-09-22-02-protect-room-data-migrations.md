# Protect Room Data During Migrations Implementation Plan

**Goal:** Prevent a missed Room migration from silently deleting watched
folders, image caches, and saved wallpaper positions.

**Current evidence:** `AppDatabase` is schema version 6 and calls
`fallbackToDestructiveMigration()` after registering migrations 2→3, 3→4,
4→5, and 5→6. The database contains user-owned configuration and cached
state, so destructive fallback is unsafe for production upgrades.

## File map

| File | Role |
|---|---|
| `app/src/main/java/com/bazaku/wallchanger/data/AppDatabase.kt` | Remove destructive upgrade fallback and maintain the migration chain |
| `app/build.gradle.kts` | Configure Room schema export/testing if needed |
| `gradle/libs.versions.toml` | Add `room-testing` only if migration tests require it |
| `app/src/androidTest/java/com/bazaku/wallchanger/data/AppDatabaseMigrationTest.kt` | Verify schema migrations preserve data |
| `app/schemas/` | Store exported Room schemas if schema export is enabled |

## Implementation steps

- [ ] Audit the earliest released schema and determine whether a 1→2
  migration is missing. Document the minimum supported on-device version.
- [ ] Export Room schemas and add migration tests for every supported upgrade,
  including the `folder_image_cache` columns and `wallpaper_positions` table.
- [ ] Seed migration-test databases with representative watched folders,
  cache rows, weights, schedules, modified timestamps, and focal positions.
- [ ] Assert that each migration preserves existing values and creates the
  expected indexes/columns.
- [ ] Remove `fallbackToDestructiveMigration()` for upgrade paths. If a
  downgrade policy is still required, keep it explicit and separate from
  upgrade handling.
- [ ] Decide how unsupported legacy versions should fail: provide a complete
  migration, show a recoverable user-facing error, or require an explicit
  export/reset flow. Do not silently erase data.
- [ ] Run the migration instrumentation tests, `./gradlew test`, and
  `./gradlew lint`.

## Acceptance criteria

- A supported app upgrade never drops watched folders or saved positions.
- Every schema version transition supported by the app has a test.
- Unsupported upgrades fail visibly or have an intentional recovery path;
  they do not silently invoke destructive migration.

