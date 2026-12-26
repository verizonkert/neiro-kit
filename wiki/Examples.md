# Examples

## Quick Start

```kotlin
class MyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NeiroKit.initialize(this)
    }
}
```

## Browse & Search

```kotlin
val extensions = NeiroKit.loadAllInstalledExtensions(context)
val sourceId = extensions.first().sources.first().id

val popular = NeiroKit.getPopularManga(sourceId, page = 1)
val search = NeiroKit.searchManga(sourceId, page = 1, query = "webtoon")
```

## Reader with Chapter BGM

```kotlin
var bgmConfig by remember { mutableStateOf(BgmConfig()) }

NeiroReader(
    sourceId = sourceId,
    pages = pages,
    chapterTitle = chapter.name,
    bgmConfig = bgmConfig,
    onBgmConfigChanged = { bgmConfig = it },
    onClose = { /* navigate back */ },
)
```

## Direct BGM Player & Config

```kotlin
val player = NeiroKit.createBgmPlayer(context, coroutineScope)
player.updateConfig(BgmConfig(volume = 0.8f, fadeInMs = 200L, loop = true))

// Call whenever the current page changes
player.onPageChanged(
    page = currentPage,
    source = NeiroKit.getSource(sourceId) as? HttpSource,
)

// Clean up
player.stop()
```

## Offline Chapter & BGM Download

```kotlin
val dir = File(context.filesDir, "downloads/chapter_1")
NeiroKit.downloadChapter(
    sourceId = sourceId,
    chapter = chapter,
    outputDir = dir,
    saveAsCbz = true,
    manga = manga,
).collect { status ->
    when (status) {
        is DownloadStatus.Downloading -> println("${(status.progress * 100).toInt()}%")
        is DownloadStatus.Completed -> println("Saved to ${status.outputDir}")
        is DownloadStatus.Error -> status.cause.printStackTrace()
        DownloadStatus.Queued -> Unit
    }
}
```

## Extension Preferences

```kotlin
// Host Activity must extend FragmentActivity
ExtensionPreferencesScreen(sourceId = sourceId)
```
