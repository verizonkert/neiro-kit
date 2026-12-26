# 09. Reader & UI Components

## `NeiroReader`

`NeiroReader` is a Jetpack Compose reader supporting:

* **Viewer Modes**: `ViewerMode.Webtoon` (with hands-free auto-scroll), `ViewerMode.PagedRtoL`, `ViewerMode.PagedLtoR`.
* **Dual-Page Spreads**: `DualPageMode.Single`, `DualPageMode.DualPage`, `DualPageMode.AutoLandscapeDual`.
* **Image Processing**: `ReaderColorFilter` (Invert, Grayscale, Contrast) and `BorderCropProcessor`.
* **Built-in BGM**: Automatically detects `Page.musicKey`, pre-warms the next 4 pages on `Dispatchers.IO`, drives `ChapterBgmPlayer`, and displays `♪ BGM On` / `♪ Muted` and `Audio` pills. Tapping **Audio** opens `BgmSettingsBottomSheet` (Enable BGM, Volume, Loop Track, Fade-in Duration, Duck Other Audio).

## Filters & Preferences

* `ExtensionFilterBottomSheet`: Dynamically renders any extension's `FilterList`.
* `ExtensionPreferencesScreen`: Embeds a `ConfigurableSource`'s AndroidX `PreferenceScreen` in Compose (requires a `FragmentActivity` host).
