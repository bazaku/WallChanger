# Fix the Lint Blocker Implementation Plan

**Goal:** Make the current lint task pass by fixing the unused `Scaffold`
content-padding parameter in `PreviewScreen`, while preserving the existing
transparent preview-tab layout.

**Current evidence:** `./gradlew lint` fails on
`ui/PreviewScreen.kt:96` with `UnusedMaterial3ScaffoldPaddingParameter`. The
current `Scaffold` has a top app bar and an intentionally empty content slot,
but ignores the padding value.

## File map

| File | Role |
|---|---|
| `app/src/main/java/com/bazaku/wallchanger/ui/PreviewScreen.kt` | Consume the `Scaffold` inner padding or replace the empty scaffold layout |
| `app/src/androidTest/java/com/bazaku/wallchanger/ui/AppNavigationTest.kt` | Preserve Preview-tab/settings UI coverage; add a regression assertion if useful |

## Implementation steps

- [ ] Confirm whether the preview screen’s body is intentionally supplied by
  the outer `AppNavigation`/`WallpaperBackdrop` layer.
- [ ] Replace `{ _ -> }` with a content lambda that consumes
  `innerPadding`. Keep the root transparent and ensure the top app bar remains
  visible above the wallpaper backdrop.
- [ ] If the empty nested `Scaffold` is unnecessary, replace it with a simpler
  Compose layout and preserve the existing top-bar actions and modifier
  contract.
- [ ] Add or update a Compose regression test only if the chosen layout changes
  visible behavior; cover that the Preview tab still exposes manual rotation
  and position-edit actions.
- [ ] Run `./gradlew lint` and `./gradlew test`.

## Acceptance criteria

- `./gradlew lint` completes successfully with no lint errors.
- Existing Preview-tab behavior and transparent wallpaper backdrop are
  unchanged.
- No lint baseline is added to hide the existing error.

