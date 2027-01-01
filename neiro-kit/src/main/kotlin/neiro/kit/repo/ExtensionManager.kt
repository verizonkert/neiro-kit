package neiro.kit.repo

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import neiro.kit.NeiroKit
import neiro.kit.model.ExtensionBatchResult
import neiro.kit.model.ExtensionUpdate
import neiro.kit.model.LoadedExtension
import neiro.kit.model.RollbackResult
import neiro.kit.security.SignatureVerificationResult
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Manages safe, locked extension installation, updates, eviction, and reversible/multi-version rollback.
 *
 * Active extension bundles are stored under `filesDir/neiro_extensions/active/<packageName>/` and
 * previous working versions are backed up under `filesDir/neiro_extensions/backups/<packageName>/`
 * (preserving user `SharedPreferences` and cookies outside the bundle).
 */
class ExtensionManager(
    private val context: Context,
    private val repoService: ExtensionRepoService = ExtensionRepoService(context),
    private val keepPreviousVersions: Int = 2,
) {
    private val locks = ConcurrentHashMap<String, Mutex>()

    private val rootDir: File
        get() = File(context.filesDir, "neiro_extensions").apply { if (!exists()) mkdirs() }

    private fun lockFor(packageName: String): Mutex = locks.computeIfAbsent(packageName) { Mutex() }

    private fun activeDir(packageName: String): File =
        File(rootDir, "active/$packageName").apply { if (!exists()) mkdirs() }

    private fun backupDir(packageName: String): File =
        File(rootDir, "backups/$packageName").apply { if (!exists()) mkdirs() }

    private fun currentActiveFile(packageName: String): File? =
        activeDir(packageName).listFiles()
            ?.filter { it.isFile && it.extension == "apk" }
            ?.maxByOrNull { it.lastModified() }

    /**
     * Returns true if at least one previous version backup exists on disk for [packageName].
     */
    fun hasPreviousVersion(packageName: String): Boolean = getRollbackVersions(packageName).isNotEmpty()

    /** Alias for [hasPreviousVersion]. */
    fun canRollback(packageName: String): Boolean = hasPreviousVersion(packageName)

    /**
     * Returns available rollback `versionCode`s for [packageName], newest first.
     */
    fun getRollbackVersions(packageName: String): List<Long> {
        return backupDir(packageName).listFiles()
            ?.filter { it.isFile && it.extension == "apk" }
            ?.mapNotNull { it.nameWithoutExtension.toLongOrNull() }
            ?.sortedDescending()
            .orEmpty()
    }

    /**
     * Safely downloads, verifies, and activates an [ExtensionUpdate] under a per-package lock.
     *
     * If download, checksum verification, signature verification, or classloading fails,
     * the previous active version and runtime instance remain untouched (automatic rollback).
     */
    suspend fun update(
        update: ExtensionUpdate,
        expectedSigningFingerprint: String? = null,
        onProgress: ((bytesRead: Long, totalBytes: Long) -> Unit)? = null,
    ): LoadedExtension = lockFor(update.installed.packageName).withLock {
        val pkg = update.installed.packageName
        val stagingFile = repoService.downloadExtensionApk(
            extension = update.available,
            onProgress = onProgress,
        )

        if (!expectedSigningFingerprint.isNullOrBlank()) {
            when (val check = NeiroKit.verifyApkSignature(context, stagingFile, expectedSigningFingerprint)) {
                is SignatureVerificationResult.Mismatch ->
                    throw IllegalStateException("Signature mismatch for $pkg: expected ${check.expectedFingerprint}, got ${check.actualFingerprint}")
                is SignatureVerificationResult.Error ->
                    throw IllegalStateException("Signature verification error for $pkg: ${check.message}")
                is SignatureVerificationResult.Trusted -> Unit
            }
        }

        // Preserve current active bundle as a rollback backup before swapping
        val previousActive = currentActiveFile(pkg)
        val backupTarget = if (previousActive != null) {
            val backupFile = File(backupDir(pkg), "${update.installed.versionCode}.apk")
            backupFile.setWritable(true)
            previousActive.copyTo(backupFile, overwrite = true)
            backupFile.setReadOnly()
            trimBackups(pkg)
            backupFile
        } else {
            null
        }

        val targetActive = File(activeDir(pkg), "${update.available.code}.apk")
        targetActive.setWritable(true)
        stagingFile.copyTo(targetActive, overwrite = true)
        targetActive.setReadOnly()

        // Evict active runtime instance before loading the replacement
        NeiroKit.unloadExtension(pkg)

        return@withLock try {
            val loaded = NeiroKit.loadExtensionApk(context, targetActive, expectedSigningFingerprint)
            if (previousActive != null && previousActive != targetActive) {
                previousActive.setWritable(true)
                previousActive.delete()
            }
            loaded
        } catch (t: Throwable) {
            // Automatic rollback on broken/corrupt bundle
            targetActive.setWritable(true)
            targetActive.delete()
            if (backupTarget != null && backupTarget.exists() && previousActive != null) {
                previousActive.setWritable(true)
                backupTarget.copyTo(previousActive, overwrite = true)
                previousActive.setReadOnly()
                runCatching { NeiroKit.loadExtensionApk(context, previousActive, expectedSigningFingerprint) }
            }
            throw t
        }
    }

    /**
     * Batch-updates [updates] safely, returning per-item [ExtensionBatchResult].
     * By default skips breaking changes unless [includeBreaking] is `true`.
     */
    suspend fun updateAll(
        updates: List<ExtensionUpdate>,
        includeBreaking: Boolean = false,
        expectedSigningFingerprint: String? = null,
        onProgress: ((packageName: String, bytesRead: Long, totalBytes: Long) -> Unit)? = null,
    ): List<ExtensionBatchResult<LoadedExtension>> {
        val filtered = if (includeBreaking) updates else updates.filterNot { it.isBreakingChange }
        return filtered.map { item ->
            val pkg = item.installed.packageName
            runCatching {
                update(
                    update = item,
                    expectedSigningFingerprint = expectedSigningFingerprint,
                    onProgress = onProgress?.let { cb -> { read, total -> cb(pkg, read, total) } },
                )
            }.fold(
                onSuccess = { ExtensionBatchResult.Success(pkg, it) },
                onFailure = { ExtensionBatchResult.Failure(pkg, it) },
            )
        }
    }

    /**
     * Fetches updates across multiple repositories and batch-updates matching loaded extensions.
     */
    suspend fun updateMany(
        repoUrls: List<String>,
        includeBreaking: Boolean = false,
        forceRefresh: Boolean = false,
        appVersion: String? = null,
        maxExtensionLib: Double? = null,
    ): List<ExtensionBatchResult<LoadedExtension>> {
        val catalog = repoService.fetchRepositories(repoUrls, forceRefresh = forceRefresh)
        val updates = NeiroKit.checkForExtensionUpdates(
            available = catalog,
            appVersion = appVersion,
            maxExtensionLib = maxExtensionLib,
        )
        return updateAll(updates, includeBreaking = includeBreaking)
    }

    /**
     * Rolls back [packageName] to [targetVersion] (or the most recent backup if `null`).
     * Reversible: saves the current active bundle to backups before restoring, so calling
     * [rollback] again swaps forward.
     */
    suspend fun rollback(
        packageName: String,
        targetVersion: Long? = null,
    ): RollbackResult = lockFor(packageName).withLock {
        val backups = backupDir(packageName).listFiles()
            ?.filter { it.isFile && it.extension == "apk" }
            .orEmpty()
        val chosen = if (targetVersion != null) {
            backups.firstOrNull { it.nameWithoutExtension.toLongOrNull() == targetVersion }
        } else {
            backups.maxByOrNull { it.nameWithoutExtension.toLongOrNull() ?: it.lastModified() }
        } ?: throw IllegalStateException("No rollback backup available for $packageName")

        val chosenCode = chosen.nameWithoutExtension.toLongOrNull()
        val currentActive = currentActiveFile(packageName)
        val currentInstalled = NeiroKit.getAllExtensions().firstOrNull { it.packageName == packageName }

        // Save current active version so rollback is reversible
        if (currentActive != null && currentActive.exists()) {
            val swapCode = currentInstalled?.versionCode ?: currentActive.nameWithoutExtension.toLongOrNull() ?: System.currentTimeMillis()
            val swapBackup = File(backupDir(packageName), "$swapCode.apk")
            if (swapBackup != chosen) {
                swapBackup.setWritable(true)
                currentActive.copyTo(swapBackup, overwrite = true)
                swapBackup.setReadOnly()
            }
            currentActive.setWritable(true)
            currentActive.delete()
        }

        val restoredActive = File(activeDir(packageName), chosen.name)
        restoredActive.setWritable(true)
        chosen.copyTo(restoredActive, overwrite = true)
        restoredActive.setReadOnly()

        chosen.setWritable(true)
        chosen.delete()
        trimBackups(packageName)

        NeiroKit.unloadExtension(packageName)
        val loaded = runCatching { NeiroKit.loadExtensionApk(context, restoredActive) }.getOrNull()

        RollbackResult(
            packageName = packageName,
            restoredFile = restoredActive,
            restoredVersionCode = chosenCode,
            loadedExtension = loaded,
        )
    }

    /**
     * Unloads [packageName] and deletes its active bundle, cached APKs, and rollback backups.
     * User `SharedPreferences` and cookies remain preserved outside the bundle.
     */
    suspend fun uninstall(packageName: String) = lockFor(packageName).withLock {
        withContext(Dispatchers.IO) {
            NeiroKit.unloadExtension(packageName)
            activeDir(packageName).deleteRecursively()
            backupDir(packageName).deleteRecursively()
            repoService.removeCachedItem(packageName)
        }
    }

    private fun trimBackups(packageName: String) {
        if (keepPreviousVersions <= 0) {
            backupDir(packageName).listFiles()?.forEach {
                it.setWritable(true)
                it.delete()
            }
            return
        }
        val files = backupDir(packageName).listFiles()
            ?.filter { it.isFile && it.extension == "apk" }
            ?.sortedByDescending { it.nameWithoutExtension.toLongOrNull() ?: it.lastModified() }
            .orEmpty()
        files.drop(keepPreviousVersions).forEach {
            it.setWritable(true)
            it.delete()
        }
    }
}
