# 10. Local Source, Backup & Updates

## `LocalSource` (`ID = 0L`)

`NeiroKit.getLocalSource()` provides a built-in `CatalogueSource` for reading `.cbz`, `.zip`, `.epub` archives and image directories from `filesDir/local_manga` (including `cover.jpg` and `ComicInfo.xml` parsing).

## `BackupManager`

`NeiroKit.getBackupManager(context)` exports and restores GZIP-compressed Protobuf `.tachibk` backups via `File`, `InputStream`/`OutputStream`, or Android SAF `Uri`.

## Smart Updates (`FetchInterval` & `LibraryUpdateFilterParser`)

* `NeiroKit.calculateFetchInterval(...)`: Estimates expected release intervals (1–120 days) from chapter upload timestamps with backoff for missed releases.
* `NeiroKit.matchesUpdateFilters(...)`: Evaluates library update filters.
