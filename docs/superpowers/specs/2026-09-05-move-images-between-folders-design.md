# WallChanger — Move Images Between Watched Folders

Date: 2026-09-05

Adds in-app relocation of image files from one watched folder to another.
Wallpaper picking, live wallpaper, schedules, and folder add/remove stay as
they are.

## Motivation

Users currently have to leave the app (Files or another manager) to refile
photos. The thumbnail grid already lists per-folder images; moving them there
keeps organization next to preview and rotation.

Today folder grants are persistable **read-only**
(`FLAG_GRANT_READ_URI_PERMISSION` only). A move must write both trees.

## Requirements

- Move one or more images from the folder currently open in the thumbnail
  grid into **another folder already watched** in the app.
- Destinations include **disabled** watched folders. The current (source)
  folder is not listed.
- Destinations outside the watched set are out of scope (no extra SAF pick
  for “any folder”).
- Name collision: keep both files; auto-rename the incoming file
  (`photo.jpg` → `photo (1).jpg`, then `(2)`, …). Never overwrite.
- Existing watched folders stay read-only until a move needs write. Then
  prompt the user to **re-pick that folder** and retry — do not force a
  mass re-grant on upgrade.
- New folder picks persist **read and write**.
- After a successful move, both folders’ image-list caches update
  immediately (do not wait for the 12h TTL).
- If a moved URI is the current wallpaper (`LastWallpaperStore`), update
  the stored image URI and folder URI to the destination.
- No undo. Partial batch success is allowed.
- Never delete the source file unless the destination already has the new
  file.

### Out of scope (v1)

- Copy (keep original).
- Move from fullscreen preview.
- Nested subfolders as distinct destinations (watched trees remain
  one-level image lists, as today).
- Destinations that are not already watched.
- System share sheet / `ACTION_SEND`.
- Undo / recycle bin.

## Architecture

### Permission model

`UriPermissionManager.persist` takes

`FLAG_GRANT_READ_URI_PERMISSION or FLAG_GRANT_WRITE_URI_PERMISSION`.

`release` releases both flags.

`FolderRepository.addFolder` is unchanged in sequence (persist, then
insert). New picks therefore get write when the tree grant includes it
(`OpenDocumentTree` typically does).

Existing rows whose persisted grant is read-only keep working for listing
and wallpaper. Move attempts detect missing write via
`SecurityException` / failed `DocumentsContract` calls.

**Re-grant flow** (source and/or destination):

1. Snackbar or dialog: “WallChanger needs write access to {displayName}.
   Re-select that folder.”
2. Launch the same `OpenDocumentTree` contract used to add folders.
3. On result, persist read+write on the picked URI.
4. If the picked tree’s document id matches the watched folder that needed
   write, update the stored folder URI if the string form changed (Room
   primary key: delete old row + insert new with the same
   displayName/enabled/schedule/weight; move the cache row). Then retry
   the move.
5. If the document id does not match, do not mutate the watched set;
   tell the user that was not {displayName}.

Do not silently add a new watched folder from a mismatched re-pick.

### `ImageMover`

New type under `wallpaper/` (or `data/` if it stays a thin Documents
wrapper). Injectable `ContentResolver` / contract facade so JVM tests can
fake provider operations.

```kotlin
class ImageMover(
    private val documents: DocumentsGateway,
    private val imageSource: DocumentFileImageSource,
    private val lastWallpaperStore: LastWallpaperStore,
) {
    suspend fun move(images: List<Uri>, sourceFolder: Uri, destFolder: Uri): MoveBatchResult
}
```

Per image:

1. Resolve display name and MIME from the source document.
2. Choose a dest display name: requested name if free in the dest tree,
   else `base (n).ext` with `n` starting at 1.
3. **Preferred:** if the dest tree has no child with that display name and
   both URIs share an authority, `DocumentsContract.moveDocument` from the
   source parent (the watched tree) to the dest tree. That API does not
   take a new name; do not use it when a rename is required.
4. **Fallback** (different authority, name collision, or `moveDocument`
   returns null / throws a recoverable error): `createDocument` in dest
   with the chosen display name → copy bytes → `deleteDocument` on
   source. If copy or create fails, do not delete source. If create
   succeeded but copy failed, delete the incomplete dest document. If
   delete of source fails after a successful copy, report that image as
   **copied, source leftover** (duplicate), not as a clean move.
5. Collect `MoveItemResult` (moved / failed / leftover-duplicate) with
   human-readable reason.

`moveDocument` is available (minSdk 26). Use it only when both URIs share
an authority (same provider). Different authorities skip straight to
copy-delete.

Batch: sequential, independent. One failure does not abort the rest.
Cancel (leaving the screen) finishes the current file, then stops.

After the batch, `rebuildCache(sourceFolder)` and `rebuildCache(destFolder)`.
For each successful dest URI, if `LastWallpaperStore.get()` equals the old
source URI, `set(newUri, destFolder.toString())`.

### UI

All selection lives in `ImagePreviewScreen` (local Compose state). No new
navigation library.

- **Idle:** tap thumbnail → fullscreen (unchanged).
- **Long-press** thumbnail → enter selection mode with that item selected.
- **Selection mode:** tap toggles membership; long-press also toggles.
  Back / Close clears selection and returns to idle. System back does the
  same (`BackHandler`) and does not pop to the folder list until selection
  is cleared.
- Top bar: `{n} selected`, Close, **Move** (enabled when `n > 0`).
- **Move** opens a destination list: other `WatchedFolder`s from
  `FolderRepository.observeFolders()`, including disabled, excluding the
  current folder. Empty list (only one watched folder): explain that
  another folder must be added first; do not open a tree picker.
- After a destination: confirm “Move {n} images to {displayName}?”
  Destructive-ish confirm (Move / Cancel). No extra “are you sure” after
  that.
- While moving: block the confirm surface with a progress indicator;
  selection mode stays until the batch completes.
- Result: snackbar, e.g. “Moved 3 images”, or “Moved 2 of 3. 1 failed.”
  Failures that need re-grant use an action **Re-select folder**.
- Fullscreen preview: no Move control in v1. Opening fullscreen from idle
  is unchanged; selection mode does not open fullscreen on tap.

Disabled destination folders still receive files; they simply stay out of
rotation until enabled.

### Cache and wallpaper

`DocumentFileImageSource.rebuildCache` is the post-move invalidation
path (already used by the grid refresh button). Do not hand-edit encoded
URI strings in Room except via that rebuild.

Live wallpaper keeps using cached lists; rebuilding both folders is
enough for the next pick. No extra engine signal beyond existing
`LastWallpaperStore` URI update when the current wallpaper file moved.

## Error handling

| Situation | Behavior |
|---|---|
| Only one watched folder | Destination sheet not useful; message to add another folder |
| User cancels confirm or dest sheet | No files changed |
| User cancels re-pick | Batch already processed items stay; remaining items that needed that grant fail |
| Missing write | Stop that file; prompt re-pick; after success, retry remaining failures for that tree |
| Dest folder URI gone / not a tree | Fail those items; source untouched |
| Name collision | Auto-rename; not an error |
| `moveDocument` unsupported | Copy-delete fallback |
| Copy fails | Source kept; dest incomplete document deleted if create succeeded |
| Delete-after-copy fails | Count as leftover-duplicate; tell the user the file is in both folders |
| I/O / provider crash mid-file | That file fails; continue batch |

Never overwrite an existing dest document.

## Testing

JVM unit tests (Robolectric / fakes), matching current `wallpaper/` and
`data/` tests:

- `ImageMover`: same-authority `moveDocument` used; different authority
  skips to copy-delete; collision names `photo (1).jpg`; source not
  deleted when copy fails; leftover-duplicate when delete fails;
  `rebuildCache` called for both folders; `LastWallpaperStore` updated
  only for the matching URI.
- `UriPermissionManager`: persist/release include write flag (fake
  resolver or spy).
- Re-grant URI match / mismatch (pure function on document ids).
- ViewModel or screen-state helper: dest list excludes source, includes
  disabled; Move disabled when selection empty.

Instrumented tests only if a DocumentsContract fake cannot cover
copy-delete; prefer fakes.

## Compatibility

- minSdk 26 unchanged.
- No new dangerous permissions; still SAF tree grants only.
- Read-only wallpaper and listing keep working for folders not re-picked.
- Room schema unchanged except possible URI string replacement on
  successful re-grant (existing `WatchedFolder` columns).
