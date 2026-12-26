package neiro.kit.download

import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import neiro.kit.NeiroKit
import neiro.kit.audio.BGM_FILE_PREFIX
import neiro.kit.audio.BGM_INFO_FILE
import neiro.kit.audio.BgmInfo
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale

/**
 * ChapterDownloader handles sequentially or concurrently fetching chapter pages,
 * resolving image URLs, applying source headers, and saving pages to local storage.
 */
object ChapterDownloader {

    /**
     * Downloads an entire chapter to the given destination directory, emitting progress events.
     *
     * @param sourceId ID of the source.
     * @param chapter The chapter to download.
     * @param outputDir Target directory to store chapter page files (or temp directory if saveAsCbz is true).
     * @param pages Optional pre-fetched pages. If null or empty, [NeiroKit.getPageList] will be called.
     * @param saveAsCbz If true, packages all pages into a `.cbz` archive with `ComicInfo.xml` upon completion.
     * @param manga Optional manga metadata used to populate `ComicInfo.xml` when [saveAsCbz] is true.
     * @return Flow of [DownloadStatus] tracking progress and completion.
     */
    fun downloadChapter(
        sourceId: Long,
        chapter: SChapter,
        outputDir: File,
        pages: List<Page>? = null,
        saveAsCbz: Boolean = false,
        manga: eu.kanade.tachiyomi.source.model.SManga? = null,
    ): Flow<DownloadStatus> = flow {
        emit(DownloadStatus.Queued)

        val source = NeiroKit.getSource(sourceId)
            ?: throw IllegalArgumentException("Source $sourceId not found")

        if (!outputDir.exists()) {
            outputDir.mkdirs()
        }

        val pageList = if (!pages.isNullOrEmpty()) {
            pages
        } else {
            source.getPageList(chapter)
        }

        if (pageList.isEmpty()) {
            emit(DownloadStatus.Completed(outputDir, emptyList()))
            return@flow
        }

        val totalPages = pageList.size
        val downloadedFiles = mutableListOf<File>()
        val digitCount = totalPages.toString().length.coerceAtLeast(3)

        for ((index, page) in pageList.withIndex()) {
            val pageNum = index + 1
            val filenamePrefix = String.format(Locale.ENGLISH, "%0${digitCount}d", pageNum)

            // Look for existing downloaded image for this page
            val existingFile = outputDir.listFiles()?.firstOrNull {
                it.isFile &&
                    it.name.startsWith(filenamePrefix) &&
                    !it.name.endsWith(".tmp") &&
                    !it.name.startsWith(BGM_FILE_PREFIX) &&
                    it.name != BGM_INFO_FILE
            }

            if (existingFile != null && existingFile.length() > 0) {
                downloadedFiles.add(existingFile)
                val progress = (index + 1).toFloat() / totalPages
                emit(DownloadStatus.Downloading(progress, index + 1, totalPages))
                continue
            }

            try {
                // Resolve image URL if needed
                if (page.imageUrl.isNullOrBlank() && source is HttpSource) {
                    page.imageUrl = source.getImageUrl(page)
                }

                // Download page bytes via HttpSource or fallback OkHttp call
                val pageFile = downloadPageFile(source, page, outputDir, filenamePrefix)
                downloadedFiles.add(pageFile)

                val progress = (index + 1).toFloat() / totalPages
                emit(DownloadStatus.Downloading(progress, index + 1, totalPages))
            } catch (t: Throwable) {
                emit(DownloadStatus.Error(t))
                return@flow
            }
        }

        // Download chapter background music tracks (if any pages have musicKey)
        if (source is HttpSource && pageList.any { !it.musicKey.isNullOrBlank() }) {
            val audioFiles = downloadChapterAudio(source, pageList, downloadedFiles, outputDir)
            downloadedFiles.addAll(audioFiles)
        }

        if (saveAsCbz) {
            val sanitizedName = chapter.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
            val cbzFile = File(outputDir.parentFile ?: outputDir, "$sanitizedName.cbz")
            val packedFile = CbzPacker.packageToCbz(
                sourceDir = outputDir,
                targetCbzFile = cbzFile,
                manga = manga,
                chapter = chapter,
                deleteSourceAfter = true,
            )
            emit(DownloadStatus.Completed(packedFile.parentFile ?: packedFile, listOf(packedFile)))
        } else {
            emit(DownloadStatus.Completed(outputDir, downloadedFiles))
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Downloads an individual page to a temporary file with retry and resume support,
     * then renames it to its final filename with the detected image format extension.
     *
     * @param source The source instance providing image data.
     * @param page The page metadata containing image URL and index.
     * @param targetDir The directory to save downloaded page images.
     * @param filenamePrefix Zero-padded numeric index filename prefix.
     * @return The completed [File] representing the downloaded image.
     */
    private suspend fun downloadPageFile(
        source: eu.kanade.tachiyomi.source.Source,
        page: Page,
        targetDir: File,
        filenamePrefix: String,
    ): File = withContext(Dispatchers.IO) {
        val tmpFile = File(targetDir, "$filenamePrefix.tmp")
        val response = if (source is HttpSource) {
            source.getImage(page, if (tmpFile.exists()) tmpFile.length() else 0L)
        } else {
            val client = NeiroKit.getOkHttpClient()
            val request = okhttp3.Request.Builder()
                .url(page.imageUrl ?: page.url)
                .build()
            client.newCall(request).execute()
        }

        val extension = resolveImageExtension(response)
        val finalFile = File(targetDir, "$filenamePrefix.$extension")

        response.use { res ->
            if (!res.isSuccessful) {
                throw IllegalStateException("Failed to download image (HTTP ${res.code}): ${page.imageUrl}")
            }
            val body = res.body ?: throw IllegalStateException("Empty response body for page ${page.number}")
            
            // Append if 206 Partial Content, else overwrite
            val append = res.code == 206 && tmpFile.exists()
            FileOutputStream(tmpFile, append).use { outStream ->
                body.byteStream().use { inStream ->
                    inStream.copyTo(outStream)
                }
            }
        }

        if (finalFile.exists()) {
            finalFile.delete()
        }
        tmpFile.renameTo(finalFile)
        finalFile
    }

    /**
     * Resolves the appropriate image file extension (`png`, `jpg`, `webp`, `gif`, `jxl`, `avif`)
     * from HTTP response headers, defaulting to `jpg`.
     */
    private fun resolveImageExtension(response: Response): String {
        val mime = response.header("Content-Type")?.lowercase()
        return when {
            mime?.contains("image/png") == true -> "png"
            mime?.contains("image/jpeg") == true || mime?.contains("image/jpg") == true -> "jpg"
            mime?.contains("image/webp") == true -> "webp"
            mime?.contains("image/gif") == true -> "gif"
            mime?.contains("image/jxl") == true -> "jxl"
            mime?.contains("image/avif") == true -> "avif"
            else -> "jpg"
        }
    }

    private suspend fun downloadChapterAudio(
        source: HttpSource,
        pages: List<Page>,
        pageFiles: List<File>,
        outputDir: File,
    ): List<File> = withContext(Dispatchers.IO) {
        val cues = linkedMapOf<String, String>()
        val firstPageForTrack = linkedMapOf<String, Page>()

        pages.forEachIndexed { index, page ->
            val trackId = page.musicKey?.takeIf { it.isNotBlank() } ?: return@forEachIndexed
            val pageFile = pageFiles.getOrNull(index) ?: return@forEachIndexed
            cues[pageFile.name] = trackId
            firstPageForTrack.putIfAbsent(trackId, page)
        }
        if (cues.isEmpty()) return@withContext emptyList()

        val files = linkedMapOf<String, String>()
        val created = mutableListOf<File>()

        for ((trackId, samplePage) in firstPageForTrack) {
            runCatching {
                val hash = MessageDigest.getInstance("SHA-256")
                    .digest(trackId.toByteArray())
                    .joinToString("") { "%02x".format(it) }
                    .take(16)
                val request = source.getMusicRequest(samplePage)
                source.client.newCall(request).execute().use { res ->
                    if (!res.isSuccessful) return@runCatching
                    val ext = resolveAudioExtension(res)
                    val audioFile = File(outputDir, "$BGM_FILE_PREFIX$hash.$ext")
                    val tmpFile = File(outputDir, "$BGM_FILE_PREFIX$hash.tmp")
                    res.body.byteStream().use { input ->
                        FileOutputStream(tmpFile).use { output -> input.copyTo(output) }
                    }
                    if (audioFile.exists()) audioFile.delete()
                    tmpFile.renameTo(audioFile)
                    files[trackId] = audioFile.name
                    created.add(audioFile)
                }
            }
        }

        if (files.isNotEmpty()) {
            val infoFile = File(outputDir, BGM_INFO_FILE)
            infoFile.writeText(Json.encodeToString(BgmInfo(cues = cues, files = files)))
            created.add(infoFile)
        }
        created
    }

    private fun resolveAudioExtension(response: Response): String {
        val mime = response.header("Content-Type")?.lowercase()
        return when {
            mime?.contains("mpeg") == true || mime?.contains("mp3") == true -> "mp3"
            mime?.contains("mp4") == true || mime?.contains("aac") == true || mime?.contains("m4a") == true -> "m4a"
            mime?.contains("ogg") == true || mime?.contains("opus") == true -> "ogg"
            mime?.contains("wav") == true -> "wav"
            mime?.contains("flac") == true -> "flac"
            else -> "mp3"
        }
    }
}
