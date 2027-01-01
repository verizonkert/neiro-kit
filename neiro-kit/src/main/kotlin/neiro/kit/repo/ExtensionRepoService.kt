package neiro.kit.repo

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import neiro.kit.NeiroKit
import neiro.kit.model.AvailableExtension
import neiro.kit.model.AvailableExtensionSource
import neiro.kit.model.ExtensionBatchResult
import neiro.kit.model.ExtensionRepo
import neiro.kit.model.ExtensionRepoDto
import neiro.kit.model.RemoteBundleMetadata
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

private const val DEFAULT_MAX_DOWNLOAD_BYTES = 150L * 1024 * 1024 // 150 MiB

/**
 * Service to manage and fetch online extension catalogs and extension APKs,
 * with HTTP conditional caching, multi-repo aggregation, HEAD metadata, and resilient downloads.
 */
class ExtensionRepoService(
    private val context: Context,
    private val client: OkHttpClient = NeiroKit.getOkHttpClient(),
    private val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    },
) {

    private val prefs = context.getSharedPreferences("mihon_extension_repos", Context.MODE_PRIVATE)
    private val cacheMetaPrefs = context.getSharedPreferences("neiro_repo_http_cache", Context.MODE_PRIVATE)
    private val reposKey = "saved_repos"

    private val repoCacheDir: File
        get() = File(context.cacheDir, "repo_cache").apply { if (!exists()) mkdirs() }

    val defaultDownloadDir: File
        get() = File(context.cacheDir, "extension_apks").apply { if (!exists()) mkdirs() }

    /**
     * Resolves and normalizes repository URL to its root base URL.
     */
    fun normalizeRepoUrl(rawUrl: String): String {
        var url = rawUrl.trim()
        if (url.endsWith("/")) {
            url = url.dropLast(1)
        }
        val suffixesToRemove = listOf(
            "/index.min.json",
            "/index.json",
            "/index.pb",
            "/repo.json",
            "/meta/repo.json",
        )
        for (suffix in suffixesToRemove) {
            if (url.endsWith(suffix, ignoreCase = true)) {
                url = url.substring(0, url.length - suffix.length)
                break
            }
        }
        return url
    }

    /**
     * Fetches repository metadata (`repo.json`) from a repository URL.
     */
    suspend fun fetchRepoDetails(rawUrl: String): ExtensionRepo = withContext(Dispatchers.IO) {
        val baseUrl = normalizeRepoUrl(rawUrl)
        val repoJsonUrl = "$baseUrl/repo.json"

        val req = Request.Builder().url(repoJsonUrl).build()
        val responseBody = client.newCall(req).execute().use { response ->
            if (!response.isSuccessful) {
                if (response.code == 404) {
                    return@withContext ExtensionRepo(
                        baseUrl = baseUrl,
                        name = baseUrl.substringAfterLast("/").ifBlank { "Custom Repo" },
                    )
                }
                throw IllegalStateException("Failed to fetch repo.json from $repoJsonUrl (HTTP ${response.code})")
            }
            response.body.string()
        }

        val dto = try {
            json.decodeFromString<ExtensionRepoDto>(responseBody)
        } catch (e: Exception) {
            throw IllegalStateException("Invalid repo.json format from $repoJsonUrl", e)
        }

        val meta = dto.meta
        ExtensionRepo(
            baseUrl = baseUrl,
            name = meta?.name ?: baseUrl.substringAfterLast("/"),
            shortName = meta?.shortName,
            website = meta?.website,
            signingKeyFingerprint = meta?.signingKeyFingerprint,
        )
    }

    fun getSavedRepos(): List<ExtensionRepo> {
        val jsonSet = prefs.getStringSet(reposKey, emptySet()) ?: emptySet()
        return jsonSet.mapNotNull { str ->
            runCatching { json.decodeFromString<ExtensionRepo>(str) }.getOrNull()
        }.sortedBy { it.name.lowercase() }
    }

    suspend fun addRepo(rawUrl: String): ExtensionRepo {
        val repo = fetchRepoDetails(rawUrl)
        val current = getSavedRepos().filterNot { it.baseUrl.equals(repo.baseUrl, ignoreCase = true) }
        saveRepos(current + repo)
        return repo
    }

    fun removeRepo(baseUrl: String) {
        val normalized = normalizeRepoUrl(baseUrl)
        val current = getSavedRepos().filterNot { it.baseUrl.equals(normalized, ignoreCase = true) }
        saveRepos(current)
    }

    private fun saveRepos(repos: List<ExtensionRepo>) {
        val serializedSet = repos.map { json.encodeToString(ExtensionRepo.serializer(), it) }.toSet()
        prefs.edit().putStringSet(reposKey, serializedSet).apply()
    }

    /**
     * Fetches all available extensions from a repository (`index.min.json` or `index.json`),
     * supporting HTTP conditional caching (`ETag` / `Last-Modified` / `304`) and [forceRefresh].
     */
    suspend fun fetchRepoCatalog(
        repo: ExtensionRepo,
        forceRefresh: Boolean = false,
    ): List<AvailableExtension> = withContext(Dispatchers.IO) {
        val baseUrl = repo.baseUrl.trimEnd('/')
        val indexUrls = listOf(
            "$baseUrl/index.min.json",
            "$baseUrl/index.json",
        )

        var lastError: Exception? = null

        for (indexUrl in indexUrls) {
            try {
                val urlKey = sha256Hex(indexUrl)
                val cachedFile = File(repoCacheDir, "$urlKey.json")
                val cachedEtag = if (!forceRefresh) cacheMetaPrefs.getString("${urlKey}_etag", null) else null
                val cachedLastMod = if (!forceRefresh) cacheMetaPrefs.getString("${urlKey}_lm", null) else null

                val reqBuilder = Request.Builder().url(indexUrl)
                if (forceRefresh) {
                    reqBuilder.cacheControl(CacheControl.FORCE_NETWORK)
                } else {
                    cachedEtag?.let { reqBuilder.header("If-None-Match", it) }
                    cachedLastMod?.let { reqBuilder.header("If-Modified-Since", it) }
                }

                client.newCall(reqBuilder.build()).execute().use { response ->
                    val body: String = when {
                        response.code == 304 && cachedFile.exists() -> cachedFile.readText()
                        response.isSuccessful -> {
                            val text = response.body.string()
                            val parsed = parseCatalogBody(text, baseUrl)
                            if (parsed.isNotEmpty()) {
                                cachedFile.writeText(text)
                                cacheMetaPrefs.edit()
                                    .putString("${urlKey}_etag", response.header("ETag"))
                                    .putString("${urlKey}_lm", response.header("Last-Modified"))
                                    .apply()
                            }
                            text
                        }
                        else -> return@use
                    }

                    val parsed = parseCatalogBody(body, baseUrl)
                    if (parsed.isNotEmpty()) {
                        return@withContext parsed
                    }
                }
            } catch (e: Exception) {
                lastError = e
            }
        }

        throw lastError ?: IllegalStateException("Failed to fetch catalog from $baseUrl")
    }

    /**
     * Fetches and merges catalogs from multiple repository URLs, deduplicating by `pkg`
     * (favoring highest `code`). Individual repository failures do not abort other repositories.
     */
    suspend fun fetchRepositories(
        repoUrls: List<String>,
        forceRefresh: Boolean = false,
    ): List<AvailableExtension> = withContext(Dispatchers.IO) {
        val allAvailable = mutableListOf<AvailableExtension>()
        for (rawUrl in repoUrls) {
            val baseUrl = normalizeRepoUrl(rawUrl)
            runCatching {
                fetchRepoCatalog(ExtensionRepo(baseUrl = baseUrl, name = baseUrl), forceRefresh = forceRefresh)
            }.onSuccess { items ->
                allAvailable.addAll(items)
            }
        }
        allAvailable
            .groupBy { it.pkg }
            .values
            .mapNotNull { group -> group.maxByOrNull { it.code } }
    }

    /**
     * Fetches available extensions from ALL saved repositories, deduplicating by package name.
     */
    suspend fun fetchAllAvailableExtensions(forceRefresh: Boolean = false): List<AvailableExtension> {
        return fetchRepositories(getSavedRepos().map { it.baseUrl }, forceRefresh = forceRefresh)
    }

    /**
     * Clears cached repository index responses and conditional HTTP headers (`ETag` / `Last-Modified`).
     */
    fun clearRepositoryCache() {
        repoCacheDir.listFiles()?.forEach { it.delete() }
        cacheMetaPrefs.edit().clear().apply()
    }

    /**
     * Fetches pre-download HTTP `HEAD` metadata (content length, `Last-Modified`, `ETag`).
     * Gracefully falls back with `headSupported = false` if the server returns HTTP `405` or `501`.
     */
    suspend fun fetchRemoteMetadata(extension: AvailableExtension): RemoteBundleMetadata = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(extension.apkUrl).head().build()
        client.newCall(req).execute().use { response ->
            if (response.code == 405 || response.code == 501) {
                return@withContext RemoteBundleMetadata(headSupported = false)
            }
            if (!response.isSuccessful) {
                throw IllegalStateException("HEAD request failed for ${extension.apkUrl} (HTTP ${response.code})")
            }
            RemoteBundleMetadata(
                contentLength = response.header("Content-Length")?.toLongOrNull(),
                lastModified = response.header("Last-Modified"),
                etag = response.header("ETag"),
                headSupported = true,
            )
        }
    }

    /**
     * Downloads an available extension APK atomically (`.part` -> final), with:
     * - HTTP `Range` / `206` resume (`If-Range`) and `416` recovery
     * - Optional SHA-256 verification ([expectedSha256])
     * - Automatic retries on transient [IOException]
     * - Bounded [maxBytes] download limit and [onProgress] callback
     */
    suspend fun downloadExtensionApk(
        extension: AvailableExtension,
        destinationDir: File = defaultDownloadDir,
        expectedSha256: String? = extension.sha256,
        maxRetries: Int = 2,
        retryDelayMs: Long = 500L,
        maxBytes: Long = DEFAULT_MAX_DOWNLOAD_BYTES,
        onProgress: ((bytesRead: Long, totalBytes: Long) -> Unit)? = null,
    ): File = withContext(Dispatchers.IO) {
        if (!destinationDir.exists()) {
            destinationDir.mkdirs()
        }

        val fileName = sanitizeBundleFileName(extension.apk, extension.pkg)
        val destinationFile = resolveSafeChild(destinationDir, fileName)
        val partFile = resolveSafeChild(destinationDir, "$fileName.part")
        val metaFile = resolveSafeChild(destinationDir, "$fileName.part.meta")

        if (destinationFile.exists()) {
            if (!expectedSha256.isNullOrBlank() && sha256File(destinationFile).equals(expectedSha256, ignoreCase = true)) {
                val len = destinationFile.length()
                onProgress?.invoke(len, len)
                return@withContext destinationFile
            }
            destinationFile.setWritable(true)
        }

        val downloadUrl = extension.apkUrl
        var attempt = 0
        var lastException: Exception? = null

        while (attempt <= maxRetries) {
            try {
                val existingBytes = if (partFile.exists()) partFile.length() else 0L
                val ifRange = if (existingBytes > 0 && metaFile.exists()) metaFile.readText().trim().takeIf { it.isNotEmpty() } else null

                val reqBuilder = Request.Builder().url(downloadUrl)
                if (existingBytes > 0) {
                    reqBuilder.header("Range", "bytes=$existingBytes-")
                    if (ifRange != null) {
                        reqBuilder.header("If-Range", ifRange)
                    }
                }

                client.newCall(reqBuilder.build()).execute().use { response ->
                    if (response.code == 416) {
                        partFile.delete()
                        metaFile.delete()
                        throw RangeResetException()
                    }
                    if (!response.isSuccessful) {
                        throw IllegalStateException("Failed to download APK from $downloadUrl (HTTP ${response.code})")
                    }

                    val isPartial = response.code == 206 && existingBytes > 0
                    if (!isPartial && existingBytes > 0) {
                        partFile.delete()
                        metaFile.delete()
                    }

                    val contentLength = response.header("Content-Length")?.toLongOrNull() ?: -1L
                    val totalBytes = if (isPartial && contentLength > 0) existingBytes + contentLength else contentLength
                    if (totalBytes > maxBytes) {
                        partFile.delete()
                        metaFile.delete()
                        throw IllegalStateException("APK size $totalBytes exceeds max allowed $maxBytes bytes")
                    }

                    val rangeValidator = response.header("ETag") ?: response.header("Last-Modified")
                    if (!rangeValidator.isNullOrBlank()) {
                        metaFile.writeText(rangeValidator)
                    }

                    var downloaded = if (isPartial) existingBytes else 0L
                    val buffer = ByteArray(8 * 1024)
                    response.body.byteStream().use { input ->
                        FileOutputStream(partFile, isPartial).use { output ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                downloaded += read
                                if (downloaded > maxBytes) {
                                    partFile.delete()
                                    metaFile.delete()
                                    throw IllegalStateException("Download exceeded max allowed $maxBytes bytes")
                                }
                                output.write(buffer, 0, read)
                                onProgress?.invoke(downloaded, totalBytes)
                            }
                            output.flush()
                        }
                    }
                }

                if (!expectedSha256.isNullOrBlank()) {
                    val actualSha = sha256File(partFile)
                    if (!actualSha.equals(expectedSha256.trim(), ignoreCase = true)) {
                        partFile.delete()
                        metaFile.delete()
                        throw IllegalStateException("SHA-256 checksum mismatch: expected $expectedSha256, got $actualSha")
                    }
                }

                if (destinationFile.exists()) {
                    destinationFile.setWritable(true)
                    destinationFile.delete()
                }
                if (!partFile.renameTo(destinationFile)) {
                    partFile.copyTo(destinationFile, overwrite = true)
                    partFile.delete()
                }
                metaFile.delete()
                destinationFile.setReadOnly()
                return@withContext destinationFile
            } catch (_: RangeResetException) {
                attempt++
                continue
            } catch (e: IOException) {
                lastException = e
                attempt++
                if (attempt > maxRetries) break
                delay(retryDelayMs)
            }
        }

        throw lastException ?: IllegalStateException("Failed to download APK from $downloadUrl")
    }

    /**
     * Downloads multiple extensions safely, returning per-item [ExtensionBatchResult].
     */
    suspend fun downloadExtensionsBatch(
        extensions: List<AvailableExtension>,
        destinationDir: File = defaultDownloadDir,
    ): List<ExtensionBatchResult<File>> = extensions.map { ext ->
        runCatching { downloadExtensionApk(ext, destinationDir = destinationDir) }.fold(
            onSuccess = { ExtensionBatchResult.Success(ext.pkg, it) },
            onFailure = { ExtensionBatchResult.Failure(ext.pkg, it) },
        )
    }

    /**
     * Clears all cached extension APKs and `.part` files from [destinationDir].
     */
    fun clearDownloadCache(destinationDir: File = defaultDownloadDir) {
        destinationDir.listFiles()?.forEach {
            it.setWritable(true)
            it.deleteRecursively()
        }
    }

    /**
     * Removes cached APK files for [packageName], optionally keeping files matching [keepVersion].
     */
    fun removeCachedItem(
        packageName: String,
        keepVersion: String? = null,
        destinationDir: File = defaultDownloadDir,
    ) {
        destinationDir.listFiles()?.forEach { file ->
            val matchesPkg = file.name.contains(packageName, ignoreCase = true)
            val keep = keepVersion != null && file.name.contains(keepVersion)
            if (matchesPkg && !keep) {
                file.setWritable(true)
                file.delete()
            }
        }
    }

    private fun parseCatalogBody(body: String, baseUrl: String): List<AvailableExtension> {
        val jsonElement = json.parseToJsonElement(body)

        if (jsonElement is JsonArray) {
            if (jsonElement.isEmpty()) return emptyList()
            return jsonElement.mapNotNull { element ->
                runCatching {
                    val item = json.decodeFromJsonElement<AvailableExtension>(element)
                    item.copy(repoBaseUrl = baseUrl)
                }.getOrNull()
            }
        }

        if (jsonElement is JsonObject) {
            val extensions = jsonElement["extensionList"]?.jsonObject?.get("extensions")?.jsonArray
                ?: jsonElement["extensions"]?.jsonArray
            if (!extensions.isNullOrEmpty()) {
                return extensions.mapNotNull { element ->
                    runCatching {
                        val obj = element.jsonObject
                        val pkg = obj["packageName"]?.jsonPrimitive?.content ?: return@runCatching null
                        val name = obj["name"]?.jsonPrimitive?.content ?: pkg
                        val apkUrl = obj["resources"]?.jsonObject?.get("apkUrl")?.jsonPrimitive?.content ?: return@runCatching null
                        val version = obj["versionName"]?.jsonPrimitive?.content ?: "1.0"
                        val code = obj["versionCode"]?.jsonPrimitive?.content?.toLongOrNull() ?: 1L
                        val extLib = obj["extensionLib"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                        val sha = obj["sha256"]?.jsonPrimitive?.contentOrNull
                        val minApp = obj["minAppVersion"]?.jsonPrimitive?.contentOrNull
                        val maxApp = obj["maxAppVersion"]?.jsonPrimitive?.contentOrNull
                        val breakingCode = obj["breakingChangeVersion"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                        val sourcesJson = obj["sources"]?.jsonArray.orEmpty()
                        val sources = sourcesJson.mapNotNull { s ->
                            val sObj = s.jsonObject
                            AvailableExtensionSource(
                                id = sObj["id"]?.jsonPrimitive?.contentOrNull,
                                name = sObj["name"]?.jsonPrimitive?.contentOrNull ?: name,
                                lang = sObj["language"]?.jsonPrimitive?.contentOrNull,
                                baseUrl = sObj["homeUrl"]?.jsonPrimitive?.contentOrNull,
                            )
                        }
                        val lang = when {
                            sources.size > 1 -> "all"
                            sources.size == 1 -> sources.first().lang ?: "all"
                            else -> "all"
                        }
                        val warning = obj["contentWarning"]?.jsonPrimitive?.contentOrNull
                        val nsfw = if (warning != null && warning != "CONTENT_WARNING_SAFE") 1 else 0
                        AvailableExtension(
                            name = name,
                            pkg = pkg,
                            apk = apkUrl,
                            lang = lang,
                            code = code,
                            version = version,
                            nsfw = nsfw,
                            sources = sources,
                            repoBaseUrl = baseUrl,
                            sha256 = sha,
                            minAppVersion = minApp,
                            maxAppVersion = maxApp,
                            extensionLib = extLib,
                            breakingChangeVersion = breakingCode,
                        )
                    }.getOrNull()
                }
            }
        }
        return emptyList()
    }

    private fun sanitizeBundleFileName(apk: String, pkg: String): String {
        val raw = apk.substringAfterLast('/').substringBefore('?').ifBlank { "$pkg.apk" }
        require(!raw.contains("..") && !raw.contains('/') && !raw.contains('\\')) {
            "Unsafe bundle filename: $raw"
        }
        return raw
    }

    private fun resolveSafeChild(dir: File, childName: String): File {
        val canonicalDir = dir.canonicalFile
        val candidate = File(canonicalDir, childName).canonicalFile
        require(candidate.parentFile == canonicalDir) { "Path traversal detected for $childName" }
        return candidate
    }

    private fun sha256Hex(text: String): String {
        return MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    private fun sha256File(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n == -1) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private class RangeResetException : Exception()
}
