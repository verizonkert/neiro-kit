package neiro.kit.model

import kotlinx.serialization.Serializable

/**
 * Metadata for a third-party extension repository (e.g., Keiyoushi).
 * Matches the Mihon `repo.json` specification.
 *
 * @property baseUrl The root HTTPS URL hosting the repository (e.g. `https://raw.githubusercontent.com/keiyoushi/extensions/repo`).
 * @property name Human-readable repository title.
 * @property shortName Optional abbreviated identifier for compact UI display.
 * @property website Optional website or project homepage URL.
 * @property signingKeyFingerprint Optional SHA-256 fingerprint used to verify repository authenticity.
 */
@Serializable
data class ExtensionRepo(
    val baseUrl: String,
    val name: String,
    val shortName: String? = null,
    val website: String? = null,
    val signingKeyFingerprint: String? = null,
)

/**
 * Raw JSON metadata structure of `repo.json` as served by extension repositories.
 *
 * @property meta Repository descriptor metadata containing name, website, and fingerprint.
 * @property index_v2 Optional path or URL pointing to the index JSON file.
 */
@Serializable
data class ExtensionRepoDto(
    val meta: ExtensionRepoMetaDto? = null,
    val index_v2: String? = null,
)

/**
 * Nested metadata block contained within [ExtensionRepoDto].
 *
 * @property name Display name of the extension repository.
 * @property shortName Optional abbreviated identifier.
 * @property website Optional homepage URL.
 * @property signingKeyFingerprint Optional signing key fingerprint string.
 */
@Serializable
data class ExtensionRepoMetaDto(
    val name: String,
    val shortName: String? = null,
    val website: String? = null,
    val signingKeyFingerprint: String? = null,
)

/**
 * An available extension entry in an online repository catalog (from `index.min.json`).
 *
 * @property name Display name of the extension.
 * @property pkg Android application package name of the extension APK.
 * @property apk Relative filename or absolute URL to download the APK.
 * @property lang Two-letter ISO language code or special code ("all").
 * @property code Numeric versionCode integer for update tracking.
 * @property version Version display string (e.g. "1.4.12").
 * @property nsfw Integer flag where `1` indicates NSFW / 18+ content and `0` indicates SFW.
 * @property sources List of sources bundled within this extension.
 * @property repoBaseUrl Base repository URL associated with this catalog entry.
 */
@Serializable
data class AvailableExtension(
    val name: String,
    val pkg: String,
    val apk: String,
    val lang: String,
    val code: Long,
    val version: String,
    val nsfw: Int = 0,
    val sources: List<AvailableExtensionSource> = emptyList(),
    val repoBaseUrl: String = "",
    val sha256: String? = null,
    val minAppVersion: String? = null,
    val maxAppVersion: String? = null,
    val extensionLib: Double? = null,
    val breakingChangeVersion: Long? = null,
) {
    /** True if this extension contains NSFW / 18+ content. */
    val isNsfw: Boolean get() = nsfw == 1

    /**
     * Resolves the full URL to download the extension APK.
     */
    val apkUrl: String
        get() = if (apk.startsWith("http://") || apk.startsWith("https://")) {
            apk
        } else {
            val base = repoBaseUrl.trimEnd('/')
            "$base/apk/$apk"
        }

    /**
     * Resolves the full URL for the extension's icon (following standard Mihon repo conventions).
     */
    val iconUrl: String
        get() {
            val base = repoBaseUrl.trimEnd('/')
            return "$base/icon/$pkg.png"
        }
}

/**
 * Source information declared in an available extension index entry.
 *
 * @property id Unique source ID string (optional in repository catalog).
 * @property name Human-readable name of the source.
 * @property lang Primary language code supported by the source.
 * @property baseUrl Base HTTP URL of the source's website.
 */
@Serializable
data class AvailableExtensionSource(
    val id: String? = null,
    val name: String,
    val lang: String? = null,
    val baseUrl: String? = null,
)

/**
 * Represents an available update for an already-loaded extension.
 *
 * @property installed Currently loaded extension metadata.
 * @property available Newer version entry from an extension repository.
 * @property repoUrl Base URL of the repository providing [available].
 * @property oldVersion Version string of the installed extension.
 * @property newVersion Version string of the available update.
 * @property isRebuild True if `versionCode` matches but SHA-256 hash differs.
 * @property isBreakingChange True if [AvailableExtension.breakingChangeVersion] is crossed or major semver increased.
 */
data class ExtensionUpdate(
    val installed: LoadedExtension,
    val available: AvailableExtension,
    val repoUrl: String = available.repoBaseUrl,
    val oldVersion: String = installed.versionName,
    val newVersion: String = available.version,
    val isRebuild: Boolean = false,
    val isBreakingChange: Boolean = isBreakingUpdate(installed, available),
)

/**
 * Pre-download HTTP `HEAD` metadata for an extension bundle.
 */
data class RemoteBundleMetadata(
    val contentLength: Long? = null,
    val lastModified: String? = null,
    val etag: String? = null,
    val headSupported: Boolean = true,
)

/**
 * Partial-failure-safe result for batch extension downloads or updates.
 */
sealed interface ExtensionBatchResult<out T> {
    val packageName: String

    data class Success<T>(
        override val packageName: String,
        val value: T,
    ) : ExtensionBatchResult<T>

    data class Failure(
        override val packageName: String,
        val error: Throwable,
    ) : ExtensionBatchResult<Nothing>
}

/**
 * Result of a manual or reversible rollback operation.
 */
data class RollbackResult(
    val packageName: String,
    val restoredFile: java.io.File,
    val restoredVersionCode: Long?,
    val loadedExtension: LoadedExtension?,
)

internal fun isBreakingUpdate(installed: LoadedExtension, available: AvailableExtension): Boolean {
    val breakingCode = available.breakingChangeVersion
    if (breakingCode != null && available.code >= breakingCode && installed.versionCode < breakingCode) {
        return true
    }
    val oldMajor = installed.versionName.substringBefore('.').toIntOrNull() ?: return false
    val newMajor = available.version.substringBefore('.').toIntOrNull() ?: return false
    return newMajor > oldMajor
}

internal fun compareSemver(a: String, b: String): Int {
    val partsA = a.trim().removePrefix("v").split('.', '-', '+').map { it.toIntOrNull() ?: 0 }
    val partsB = b.trim().removePrefix("v").split('.', '-', '+').map { it.toIntOrNull() ?: 0 }
    val max = maxOf(partsA.size, partsB.size)
    for (i in 0 until max) {
        val va = partsA.getOrElse(i) { 0 }
        val vb = partsB.getOrElse(i) { 0 }
        if (va != vb) return va.compareTo(vb)
    }
    return 0
}
