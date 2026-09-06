# WallChanger — Faster Image Moves

Date: 2026-09-06

Speeds up in-app moves between watched folders. Selection UI, re-grant, leftover-duplicate rules, and sequential per-file processing stay as they are.

**Parent spec:** `docs/superpowers/specs/2026-09-05-move-images-between-folders-design.md`

## Motivation

Same-authority moves with a free display name already use `DocumentsContract.moveDocument` (usually a metadata rename). Two remaining costs dominate wall time:

1. A dest name collision skips `moveDocument` and streams the whole file through the app.
2. After the batch, `rebuildCache` lists both trees from the provider even though the batch already knows which URIs left and arrived.

## Requirements

- When source and dest share a DocumentsProvider authority **and** the chosen dest display name differs from the source name, **rename the source document to the chosen name, then `moveDocument`**. Do not copy bytes unless that path fails.
- If `renameDocument` returns null, keep the original source URI and fall through to existing copy-delete (create dest with the chosen name → copy bytes → delete source).
- If rename succeeds and `moveDocument` returns null, **rename back** to the original display name when possible, then copy-delete. If rename-back fails, copy-delete the still-renamed URI so the source is not left half-renamed *and* duplicated only if delete-after-copy fails (existing leftover rule).
- Different authorities never call `renameDocument` or `moveDocument`; they keep copy-delete.
- Sequential batch, cancel-after-current-file, leftover-duplicate, and never-delete-source-before-dest-exists are unchanged.
- After the batch, **do not** block on a full provider listing of source and dest when a Room image-list cache row already exists.
- Patch those cache rows from the batch result, then set `cachedAtMs` to now (avoids an immediate stale-while-revalidate listing).
- If a folder has **no** cache row, `rebuildCache` that folder only (disk is source of truth, including files just moved).
- `LastWallpaperStore` behavior is unchanged.
- No parallel copies, no buffer-size change, no per-image vs batch listing heuristic (out of scope).

### Cache patch mapping

| Outcome | Source cache | Dest cache |
|---|---|---|
| `MOVED` | Remove `sourceUri` | Append `destUri` if absent |
| `LEFTOVER_DUPLICATE` | Leave `sourceUri` | Append `destUri` if absent |
| `FAILED` | Unchanged | Unchanged |

Append dest URIs at the end of the encoded list so `ImagePreviewScreen`’s `reversed()` still shows newly arrived files first.

## Architecture

`DocumentsGateway` gains `renameDocument(documentUri, displayName): Uri?`, implemented with `DocumentsContract.renameDocument`. Same exception policy as `moveDocument`: rethrow `SecurityException`, return null on other failures.

`ImageMover.moveOneUnchecked` same-authority path:

1. Resolve unique `chosen` name (existing).
2. If `chosen != displayName`, `renameDocument`; abort this branch on null.
3. `moveDocument` on the current document URI.
4. On move success, return `MOVED` with the provider’s dest URI.
5. On move failure after a rename, restore original display name when possible, then copy-delete.

`ImageSource` gains:

```kotlin
suspend fun applyMovedUris(
    sourceFolder: Uri,
    destFolder: Uri,
    removedFromSource: List<Uri>,
    addedToDest: List<Uri>,
)
```

`DocumentFileImageSource` reads `FolderImageCacheDao.get` (not `getCachedImages`, which can start a background listing). For each folder: if the row exists, rewrite `imageUris` and `cachedAtMs`; if not, `rebuildCache`.

`ImageMover.move` replaces the two `rebuildCache` calls with one `applyMovedUris` built from item outcomes.

Manual grid refresh (existing refresh control) still uses `rebuildCache`.

## Error handling

| Situation | Behavior |
|---|---|
| `renameDocument` throws `SecurityException` | That item `FAILED` / `MISSING_WRITE` (existing catch) |
| `renameDocument` returns null | Copy-delete original URI |
| `moveDocument` null after rename; rename-back works | Copy-delete original URI |
| `moveDocument` null after rename; rename-back fails | Copy-delete renamed URI |
| Cache row missing | Blocking `rebuildCache` for that folder only |
| Patch dest URI already in dest list | Do not duplicate |

## Testing

JVM tests (existing Robolectric fakes):

- Same-authority collision: `renameDocument` then `moveDocument`; no `createDocument`.
- Different-authority collision: no rename; copy-delete with `photo (1).jpg`.
- Rename null → copy-delete original.
- Rename ok, move null, rename-back ok → copy-delete original; restore rename recorded.
- `applyMovedUris` with existing rows: source loses moved URI, dest keeps prior URIs and gains dest URI; `rebuildCache` not required for that case.
- Missing dest row: `rebuildCache` path (listing is source of truth).
- `ImageMover` calls `applyMovedUris` once with removed = `MOVED` sources and added = dest URIs of `MOVED` and `LEFTOVER_DUPLICATE`.

## Compatibility

- minSdk 26 unchanged (`renameDocument` is API 21).
- Room schema unchanged.
- Watched folders with no cache yet still pay one listing after a move.
