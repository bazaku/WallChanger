# Coalesce Image Cache Refreshes Implementation Plan

**Goal:** Preserve stale-while-revalidate behavior while ensuring concurrent
 callers do not scan and rewrite the same SAF folder repeatedly.

**Current evidence:** `DocumentFileImageSource` uses a process-wide IO scope and
 launches `refreshCache(folderUri)` whenever a stale row is read. Multiple
 callers—folder counts, row thumbnails, previews, widget actions, and the live
 wallpaper—can observe the same stale folder at once.

## File map

| File | Role |
|---|---|
| `app/src/main/java/com/bazaku/wallchanger/wallpaper/ImageSource.kt` | Add keyed in-flight refresh coordination and lifecycle-safe scope usage |
| `app/src/test/java/com/bazaku/wallchanger/wallpaper/DocumentFileImageSourceTest.kt` | Add concurrency/coalescing coverage |
| `app/src/main/java/com/bazaku/wallchanger/AppContainer.kt` | Supply an application IO scope if dependency centralization lands first |

## Implementation steps

- [x] Define refresh semantics for each case: missing cache, stale cache,
  explicit rebuild, and cache patch after a move.
- [x] Add a per-folder in-flight refresh map or keyed mutex. Stale reads must
  return the cached entries immediately and share one background refresh.
- [x] Make explicit `rebuildCache` await the current refresh or become the
  owner of a single refresh, so callers receive the rebuilt entries.
- [x] Remove the unowned process-wide refresh scope or inject an
  application-scoped `CoroutineScope` with a clear shutdown policy.
- [x] Ensure exceptions remove the in-flight entry and do not permanently block
  later refreshes. Preserve cache data when a refresh fails.
- [x] Add tests for concurrent stale reads, missing-cache reads, refresh
  failure/retry, and explicit rebuild behavior.
- [x] Run `./gradlew test` and `./gradlew lint`.

## Acceptance criteria

- At most one folder scan/write is active per folder URI.
- Stale callers remain fast and receive the previous cache.
- Explicit rebuild callers receive fresh data or a clear failure, never a stale
  result caused by an abandoned in-flight refresh.
- Existing cache TTL and position-pruning behavior remain unchanged.
