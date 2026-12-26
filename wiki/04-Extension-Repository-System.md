# 04. Extension Repository System

`ExtensionRepoService` manages third-party extension repositories and downloads extension APKs.

## Supported Catalog Formats

1. **Mihon / Keiyoushi (`index.min.json`)**: JSON array of `AvailableExtension` entries.
2. **Neiro (`index.json`)**: JSON object containing `extensionList.extensions` (used by `https://raw.githubusercontent.com/hazptr/neiro-extensions/repo/index.min.json`, where `index.min.json` is `[]` and `index.json` holds the catalog).

`fetchRepoCatalog(repo)` automatically skips an empty `[]` in `index.min.json` and falls back to `index.json`.

## Usage

```kotlin
val repoService = NeiroKit.getExtensionRepoService(context)
val baseUrl = repoService.normalizeRepoUrl(
    "https://raw.githubusercontent.com/hazptr/neiro-extensions/repo/index.min.json"
)
val repo = ExtensionRepo(baseUrl = baseUrl, name = "Neiro Extensions")
val available = repoService.fetchRepoCatalog(repo)

// Download an APK and load it directly in-app
val apkFile = repoService.downloadExtensionApk(available.first())
val loaded = NeiroKit.loadExtensionApk(context, apkFile)
```
