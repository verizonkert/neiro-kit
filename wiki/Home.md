# NeiroKit Wiki

**NeiroKit** is an Android Kotlin SDK (combining [mihon-kit](https://github.com/verizonkert/mihon-kit) and [Neiro](https://github.com/hazptr/neiro)) for dynamically loading and running **Mihon / Neiro extension APKs** inside any Android application — with full support for **chapter and page background music (BGM)**.

## What NeiroKit Provides

* **Extension Loading & Isolation**: Load installed extensions or standalone `.apk` files via `DelegateLastClassLoader` (with Android 14+ read-only DEX compliance).
* **Neiro Audio / BGM Playback**: Media3 ExoPlayer-backed `ChapterBgmPlayer`, `BgmCueMachine` (80 ms settle debounce), `BgmCache` (64 MB LRU cache + 4-page pre-warming), and `MusicDataSource` (on-demand `HttpSource.getMusicRequest`).
* **Repository & Installer**: Parse both Mihon `index.min.json` and Neiro `index.json` catalogs, verify SHA-256 APK signatures, and install/uninstall via `PackageInstaller` Session API, Legacy Intent, or Shizuku.
* **Downloads & Offline Audio**: Sequential `ChapterDownloader` with HTTP 206 resume, `.cbz` + `ComicInfo.xml` packing, WorkManager queue, and `bgm.json` + `bgm_<hash>` audio sidecar downloads.
* **Compose UI**: `NeiroReader` (Webtoon, RTL, LTR, dual-page spreads, color filters, BGM settings bottom sheet), `ExtensionFilterBottomSheet`, and `ExtensionPreferencesScreen`.
* **Library Utilities**: `LocalSource` (`.cbz`/`.zip`/`.epub`/folders), `.tachibk` `BackupManager`, and `FetchInterval` smart update engine.

## Quick Links

* [01. Introduction](01-Introduction)
* [03. Installation & Setup](03-Installation-and-Setup)
* [05. Audio & BGM System](05-Audio-and-BGM-System)
* [API Reference](API-Reference)
* [Examples](Examples)
* [Troubleshooting](Troubleshooting)
