# Neiro-kit

An Android Kotlin SDK (based on [mihon-kit](https://github.com/verizonkert/mihon-kit) and [Neiro](https://github.com/hazptr/neiro)) for dynamically loading and running **Mihon / Neiro extension APKs** on Android, with built-in support for **chapter and page background music (BGM)**.

## Features

- **Neiro & Mihon Extension Compatibility**: Updated `source-api` (`tachiyomix 1.7`) with `SChapter.hasMusic`, `Page.musicKey`, and `HttpSource.getMusicRequest(page)`, while remaining compatible with standard Mihon extensions.
- **Audio Extension Detection**: `LoadedExtension.hasAudio` detects `neiro.extension.audio` manifest metadata.
- **Repository & Resilient APK Downloads**:
  - `ExtensionRepoService` parses Mihon `index.min.json` and Neiro `index.json` catalogs, supports `forceRefresh` (`CacheControl.FORCE_NETWORK`), HTTP conditional caching (`ETag` / `If-None-Match` / `Last-Modified` / `304`), multi-repo `fetchRepositories`, and pre-download HTTP `HEAD` metadata (`405`/`501` fallback).
  - Atomic `.part` → final APK downloads with HTTP `Range`/`206` resume (`If-Range`), `416` recovery, optional SHA-256 verification, retries, size bounds, progress callbacks, and path-traversal guards.
- **Update Detection, Safe Replacement & Rollback**:
  - `NeiroKit.checkForExtensionUpdates` supports caller-provided `installed` lists, multi-repo checks, `minAppVersion`/`maxAppVersion`/`extensionLib` compatibility filtering, same-version SHA-256 rebuild detection, breaking-change flags, and reactive `NeiroKit.updateCount: StateFlow<Int>`.
  - `ExtensionManager` (`NeiroKit.getExtensionManager(context)`) provides per-package `Mutex` locks, automatic rollback on corrupt bundles, manual & reversible multi-version `rollback`, `updateAll`/`updateMany` with `includeBreaking`, and backup cleanup on `uninstall`.
- **Chapter & Page BGM Playback**:
  - `ChapterBgmPlayer` (Media3 ExoPlayer) with `BgmConfig` customization, audio focus ducking, crossfades between tracks, mute/unmute, and lifecycle pause/resume.
  - `BgmCueMachine` with configurable settle debounce (default `80ms`) so fast scrolling doesn't trigger unwanted tracks.
  - `MusicDataSource` + `BgmCache` (64 MB LRU Media3 cache) that calls `HttpSource.getMusicRequest(page)` on demand so short-lived signed URLs and custom headers stay fresh.
- **Offline Downloads & Compose Reader**:
  - `ChapterDownloader` downloads chapter images and `Page.musicKey` audio sidecars (`bgm.json` + `bgm_<hash>`) and packs `.cbz` archives with `ComicInfo.xml`.
  - `NeiroReader` automatically tracks the visible page's `musicKey`, pre-warms upcoming tracks, plays BGM on chapters, and provides `♪ BGM On`/`♪ Muted` and `Audio` settings pills.

## Quick Start

```kotlin
class MyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NeiroKit.initialize(this)
    }
}
```

### Checking for Updates & Safe Rollback

```kotlin
val updates = NeiroKit.checkForExtensionUpdates(
    context = context,
    repoUrls = listOf("https://raw.githubusercontent.com/hazptr/neiro-extensions/repo/index.min.json"),
    forceRefresh = true,
)

val manager = NeiroKit.getExtensionManager(context)
val results = manager.updateAll(updates, includeBreaking = false)

// Roll back if needed
if (manager.canRollback("eu.kanade.tachiyomi.extension.all.webtoonsaudio")) {
    manager.rollback("eu.kanade.tachiyomi.extension.all.webtoonsaudio")
}
```

### Playing Chapter Music

When using `NeiroReader`, background music plays automatically for any chapter whose `Page.musicKey` is populated:

```kotlin
NeiroReader(
    sourceId = source.id,
    pages = pages,
    chapterTitle = chapter.name,
    bgmConfig = BgmConfig(volume = 0.85f, loop = true),
)
```

Or drive `ChapterBgmPlayer` directly from your own reader UI:

```kotlin
val bgmPlayer = NeiroKit.createBgmPlayer(context, coroutineScope)
val httpSource = NeiroKit.getSource(sourceId) as? HttpSource

// Call whenever the visible page changes:
bgmPlayer.onPageChanged(
    page = currentPage,
    source = httpSource,
    enabled = true,
    loop = true,
    muted = false,
)

// Clean up when leaving the reader:
bgmPlayer.stop()
```

## Building & Testing

Requires JDK 21 and the Android SDK:

```powershell
./gradlew.bat :source-api:compileDebugKotlin :neiro-kit:testDebugUnitTest --no-daemon
```
