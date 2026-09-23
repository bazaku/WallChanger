# Scale the Image Cache for Large Folders Implementation Plan

**Goal:** Stop requiring the wallpaper picker and cache layer to serialize and
load an entire folder image list when folders become large, while keeping the
existing preview and cache semantics.

**Current evidence:** `FolderImageCache.imageUris` and
`imageModifiedAtMs` are newline-delimited text fields. `getCachedImages()`
decodes the full list, and `WallpaperUpdater` selects from that full list.

This plan is only needed if large SAF folders are a product requirement. For
small folders, the migration and query complexity may not be worthwhile.

## Proposed data model

Add a normalized `FolderImage` Room entity keyed by folder URI plus image URI,
with `modifiedAtMs`, and retain folder-level cache metadata such as
`cachedAtMs`. Add indexes for folder lookup and image URI lookup.

## File map

| File | Role |
|---|---|
| `data/FolderImage.kt` | New normalized image entity |
| `data/FolderImageDao.kt` | Count, page/list, upsert, delete, and random-selection queries |
| `data/AppDatabase.kt` | Room schema version increment and migration from text cache |
| `data/FolderImageCache.kt` / DAO | Retain or simplify folder-level freshness metadata |
| `wallpaper/ImageSource.kt` | Read/write normalized rows and preserve stale refresh behavior |
| `wallpaper/WallpaperUpdater.kt` | Use a count/offset or DAO random-pick query for wallpaper selection |
| Existing cache/mover tests | Verify migration, patching, rebuilds, and selection |

## Implementation steps

- [ ] Measure realistic folder sizes and establish a threshold that justifies
  the migration.
- [x] Design the v7 schema, including composite keys and indexes, before
  changing the current text representation.
- [x] Write a migration that reads existing newline-delimited rows and inserts
  equivalent normalized image rows, including modified timestamps.
- [x] Preserve empty folders, unknown modified timestamps, cache timestamps,
  and wallpaper-position pruning behavior.
- [x] Add DAO operations for random image selection
  without loading every URI for the picker.
- [x] Keep UI preview APIs compatible initially; migrate the grid to paging or
  lazy database-backed loading in a follow-up if needed.
- [x] Update cache patch/rebuild paths and test move/delete cache
  consistency across the new schema.
- [x] Run migration-test compilation, `./gradlew test`, and `./gradlew lint`.
  Instrumented execution still requires a connected Android device.

## Acceptance criteria

- Existing v6 users migrate without losing image entries or metadata.
- Wallpaper selection does not allocate a full URI list for large folders.
- Preview, move, delete, TTL refresh, and position pruning remain correct.
