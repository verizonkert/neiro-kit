package neiro.kit.repo

import neiro.kit.NeiroKit
import neiro.kit.model.AvailableExtension
import neiro.kit.model.LoadedExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ExtensionUpdateTest {

    private fun installed(pkg: String, version: String, code: Long) = LoadedExtension(
        name = pkg,
        packageName = pkg,
        versionName = version,
        versionCode = code,
        libVersion = 1.6,
        lang = "en",
        isNsfw = false,
        hasAudio = true,
        sources = emptyList(),
    )

    private fun available(
        pkg: String,
        version: String,
        code: Long,
        repo: String = "https://repo.example",
        sha256: String? = null,
        minAppVersion: String? = null,
        maxAppVersion: String? = null,
        extensionLib: Double? = null,
        breakingChangeVersion: Long? = null,
    ) = AvailableExtension(
        name = pkg,
        pkg = pkg,
        apk = "$pkg-v$version.apk",
        lang = "en",
        code = code,
        version = version,
        repoBaseUrl = repo,
        sha256 = sha256,
        minAppVersion = minAppVersion,
        maxAppVersion = maxAppVersion,
        extensionLib = extensionLib,
        breakingChangeVersion = breakingChangeVersion,
    )

    @Test
    fun `checkForExtensionUpdates picks highest compatible version and updates badge count`() {
        val inst = listOf(installed("ext.a", "1.2.0", 10))
        val avail = listOf(
            available("ext.a", "1.3.0", 11, repo = "https://r1", extensionLib = 1.6),
            available("ext.a", "2.0.0", 20, repo = "https://r2", extensionLib = 2.0), // incompatible lib
            available("ext.a", "1.4.0", 12, repo = "https://r3", minAppVersion = "2.0.0"), // incompatible app
        )

        val updates = NeiroKit.checkForExtensionUpdates(
            available = avail,
            installed = inst,
            appVersion = "1.5.0",
            maxExtensionLib = 1.7,
        )

        assertEquals(1, updates.size)
        assertEquals(1, NeiroKit.updateCount.value)
        assertEquals("1.3.0", updates.first().newVersion)
        assertEquals("1.2.0", updates.first().oldVersion)
        assertEquals("https://r1", updates.first().repoUrl)
        assertFalse(updates.first().isBreakingChange)
    }

    @Test
    fun `detects same-version rebuild and breaking change`() {
        val inst = listOf(
            installed("ext.rebuild", "1.0.0", 10),
            installed("ext.major", "1.5.0", 15),
        )
        val avail = listOf(
            available("ext.rebuild", "1.0.0", 10, sha256 = "new_sha"),
            available("ext.major", "2.0.0", 20),
        )

        val updates = NeiroKit.checkForExtensionUpdates(
            available = avail,
            installed = inst,
            installedSha256 = mapOf("ext.rebuild" to "old_sha"),
        )

        assertEquals(2, updates.size)
        val rebuild = updates.first { it.installed.packageName == "ext.rebuild" }
        assertTrue(rebuild.isRebuild)
        assertFalse(rebuild.isBreakingChange)

        val major = updates.first { it.installed.packageName == "ext.major" }
        assertFalse(major.isRebuild)
        assertTrue(major.isBreakingChange)
    }
}
