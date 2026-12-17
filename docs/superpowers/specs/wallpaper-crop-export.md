# Wallpaper crop export

The position editor offers **Save position** and **Save as new image** from both Folders and Preview. **Save position** stores the source image's focal point, zoom, and rotation. Drag to pan, pinch to zoom, and twist two fingers to rotate. The editor keeps the wallpaper frame filled. **Save as new image** saves the crop from the current draft as a separate file and leaves the editor open. The original file and its saved position are preserved.

The exported crop uses the live wallpaper surface dimensions when available and the device display dimensions otherwise. The composition grid and dimming are excluded. The copy gets a unique name in the source image's watched folder. WallChanger refreshes that folder's image cache so the copy can be picked for future rotations when the folder is eligible.

New exports use JPEG (`.jpg`) to reduce file size. **JPEG export quality** in Settings offers 80, 85, 90, 95, and 100, with 85 selected by default. The selected quality applies to future exports.
