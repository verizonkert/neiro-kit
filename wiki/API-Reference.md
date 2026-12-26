# API Reference

## `NeiroKit`

Main entry point (`neiro.kit.NeiroKit`):

* `initialize(context: Context, customOkHttpClient: OkHttpClient? = null)`
* `verifyApkSignature(context: Context, apkFile: File, expectedFingerprint: String? = null): SignatureVerificationResult`
* `suspend fun loadExtensionApk(context: Context, apkFile: File, expectedSigningFingerprint: String? = null): LoadedExtension`
* `suspend fun loadInstalledExtension(context: Context, packageName: String): LoadedExtension`
* `suspend fun loadAllInstalledExtensions(context: Context): List<LoadedExtension>`
* `fun unloadExtension(packageName: String): Boolean`
* `fun checkForExtensionUpdates(available: List<AvailableExtension>): List<ExtensionUpdate>`
* `fun getSource(sourceId: Long): Source?`
* `fun getAllSources(): List<Source>`
* `fun getAllExtensions(): List<LoadedExtension>`
* `fun registerSource(source: Source)`
* `fun getConfigurableSource(sourceId: Long): ConfigurableSource?`
* `fun getSourcePreferences(sourceId: Long): SharedPreferences?`
* `suspend fun getPopularManga(sourceId: Long, page: Int = 1): MangasPage`
* `suspend fun searchManga(sourceId: Long, page: Int = 1, query: String = "", filters: FilterList? = null): MangasPage`
* `suspend fun getMangaUpdate(sourceId: Long, manga: SManga, chapters: List<SChapter>, fetchDetails: Boolean, fetchChapters: Boolean): SMangaUpdate`
* `suspend fun getPageList(sourceId: Long, chapter: SChapter): List<Page>`
* `suspend fun getImageUrl(sourceId: Long, page: Page): String`
* `fun getSourceHeaders(sourceId: Long): Headers?`
* `suspend fun getMusicRequest(sourceId: Long, page: Page): Request?`
* `fun getBgmCache(context: Context): BgmCache`
* `fun createBgmPlayer(context: Context, scope: CoroutineScope, onFocusDenied: () -> Unit = {}): ChapterBgmPlayer`

## `ChapterBgmPlayer` & `BgmConfig`

* `BgmConfig(enabled = true, volume = 1.0f, loop = true, settleDelayMs = 80L, fadeInMs = 250L, fadeOutMs = 400L, duckOtherAudio = true)`
* `ChapterBgmPlayer.updateConfig(newConfig: BgmConfig)`
* `ChapterBgmPlayer.onPageChanged(page: Page?, source: HttpSource?, enabled: Boolean = true, loop: Boolean = true, muted: Boolean = false, localUri: String? = null)`
* `ChapterBgmPlayer.setMuted(muted: Boolean)` / `pauseForLifecycle()` / `resumeFromLifecycle()` / `stop()`
* StateFlows: `loading: StateFlow<Boolean>`, `currentTrackId: StateFlow<String?>`, `isPlaying: StateFlow<Boolean>`

## `ExtensionRepoService`

* `normalizeRepoUrl(rawUrl: String): String`
* `suspend fun fetchRepoDetails(rawUrl: String): ExtensionRepo`
* `suspend fun fetchRepoCatalog(repo: ExtensionRepo): List<AvailableExtension>`
* `suspend fun downloadExtensionApk(extension: AvailableExtension, destinationDir: File): File`

## `ExtensionPackageInstaller`

* `installApk(apkFile: File, mode: InstallMode): Flow<InstallStatus>`
* `uninstallPackage(packageName: String, mode: InstallMode): Flow<UninstallStatus>`

## `ChapterDownloader` & `DownloadQueueManager`

* `ChapterDownloader.downloadChapter(sourceId, chapter, outputDir, pages = null, saveAsCbz = false, manga = null): Flow<DownloadStatus>`
* `DownloadQueueManager.enqueue(sourceId, manga, chapter, outputDir, requiresWifi = false, saveAsCbz = false): UUID`

## `BackupManager` & `LocalSource`

* `BackupManager.exportToFile(backup, targetFile)` / `exportToUri(backup, uri)` / `importFromFile(file)`
* `LocalSource(context, baseDir)` (`ID = 0L`)
