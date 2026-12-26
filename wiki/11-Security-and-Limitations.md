# 11. Security & Limitations

## Security

* **Signature Verification**: `NeiroKit.verifyApkSignature(context, apkFile, expectedFingerprint)` validates SHA-256 signing certificates via `ExtensionSecurityValidator`.
* **Android 14+ Dynamic Code Loading**: `NeiroKit.loadExtensionApk` and `ExtensionRepoService.downloadExtensionApk` mark downloaded `.apk` files read-only (`setReadOnly()`) before classloading.
* **ProGuard / R8**: `neiro-kit/consumer-proguard.pro` preserves `neiro.kit.**` and `eu.kanade.tachiyomi.source.**` classes in release builds.

## Limitations

* `ExtensionPreferencesScreen` requires a `FragmentActivity` context because it hosts `PreferenceFragmentCompat`.
* Building the project requires **JDK 21** (`dev.zacsweers.metro:gradle-plugin`).
* Extension APKs targeting incompatible third-party ecosystems (e.g. IReader or LNReader JS plugins) are not supported; only Mihon/Tachiyomi and Neiro `tachiyomi.extension` APKs are supported.
