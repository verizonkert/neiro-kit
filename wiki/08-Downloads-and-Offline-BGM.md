# 08. Downloads & Offline BGM

## `ChapterDownloader`

`NeiroKit.downloadChapter(sourceId, chapter, outputDir, pages, saveAsCbz, manga)` returns a `Flow<DownloadStatus>`:

* Downloads page images sequentially with HTTP `206 Partial Content` resume support.
* If any page has `musicKey != null` and the source is an `HttpSource`, downloads each unique track via `source.getMusicRequest(page)` into `bgm_<hash>.<ext>` and writes `bgm.json` (`BgmInfo`) alongside the pages.
* If `saveAsCbz = true`, `CbzPacker` packages the pages, `ComicInfo.xml`, `bgm.json`, and `bgm_<hash>` files into a `.cbz` archive.

## Persistent Queue & Automation

* `DownloadQueueManager` (`NeiroKit.getDownloadQueueManager(context)`): WorkManager-backed sequential download queue with Wi-Fi-only constraints and progress notifications.
* `DownloadAutomationManager` (`NeiroKit.getDownloadAutomationManager(context)`): Auto-downloads the next $N$ unread chapters ahead of reading and supports `AutoDeleteMode` (`Never`, `Immediately`, `After24Hours`, `After7Days`).
