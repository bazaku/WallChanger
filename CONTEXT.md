# WallChanger

WallChanger rotates wallpaper images from folders selected by the user. Its position editor lets the user decide which part of a photo appears as wallpaper.

## Language

**Saved position**
The focal point, zoom, and rotation associated with a source image. WallChanger uses it when framing that image as wallpaper.

**Draft position**
The focal point, zoom, and rotation currently being adjusted in the position editor. It becomes the **saved position** when the user chooses **Save position**.

**Wallpaper crop**
The portion of a source image framed for the wallpaper using a **draft position** or **saved position**.

**Exported crop**
A separate image in the source image's watched folder that contains the **wallpaper crop** from the **draft position**. It can participate in wallpaper rotation.

**Light detection area**
The part of the visible wallpaper frame checked for brightness when **Dim only on light wallpaper** is enabled. It can be the entire frame or the top quarter of the frame. The brightness result determines whether to dim the whole wallpaper.

## Example

**Developer** — If I drag the photo and choose **Save as new image**, which position does the copy use?
**Wallpaper user** — The copy uses my **draft position**. I can keep editing, and the original keeps its **saved position** until I choose **Save position**.
