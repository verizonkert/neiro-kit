# Neiro-kit

An Android Kotlin SDK (based on [mihon-kit](https://github.com/verizonkert/mihon-kit) and [Neiro](https://github.com/hazptr/neiro)) for dynamically loading and running **Mihon / Neiro extension APKs** on Android, with built-in support for **chapter and page background music (BGM)**.

## Features

- **Neiro & Mihon Extension Compatibility**: Updated `source-api` (`tachiyomix 1.7`) with `SChapter.hasMusic`, `Page.musicKey`, and `HttpSource.getMusicRequest(page)`, while remaining compatible with standard Mihon extensions.
- **Audio Extension Detection**: `LoadedExtension.hasAudio` detects `neiro.extension.audio` manifest metadata.
- **Repository & APK Loading**: Fetch extension indexes (such as `https://raw.githubusercontent.com/hazptr/neiro-extensions/repo/index.min.json`), verify APK signatures, and load installed or standalone extension APKs.
- **Chapter & Page BGM Playback**:
  - `ChapterBgmPlayer` (Media3 ExoPlayer) with audio focus ducking, crossfades between tracks, mute/unmute, and lifecycle pause/resume.
  - `BgmCueMachine` with 250ms settle debounce so fast scrolling doesn't trigger unwanted tracks.
  - `MusicDataSource` + `BgmCache` (64 MB LRU Media3 cache) that calls `HttpSource.getMusicRequest(page)` on demand so short-lived signed URLs and custom headers stay fresh.
- **Compose Reader Integration**: `NeiroReader` automatically tracks the visible page's `musicKey`, preloads upcoming tracks, plays BGM on chapters, and provides a BGM mute/unmute toggle.

## Quick Start

```kotlin
class MyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NeiroKit.initialize(this)
    }
}
```

### Playing Chapter Music

When using `NeiroReader`, background music plays automatically for any chapter whose `Page.musicKey` is populated:

```kotlin
NeiroReader(
    sourceId = source.id,
    pages = pages,
    chapterTitle = chapter.name,
    enableBgm = true,
    bgmLoop = true,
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
