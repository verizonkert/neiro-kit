# 06. Extension Loading & Management

## Loading Extensions

* `NeiroKit.loadExtensionApk(context, apkFile, expectedSigningFingerprint)`: Loads an uninstalled `.apk` file via `DelegateLastClassLoader` (marks `apkFile.setReadOnly()` for Android 14+ compliance).
* `NeiroKit.loadInstalledExtension(context, packageName)`: Loads a specific extension APK installed on the device.
* `NeiroKit.loadAllInstalledExtensions(context)`: Scans `PackageManager` for all installed `tachiyomi.extension` packages and loads them.

Each `LoadedExtension` exposes `hasAudio: Boolean` (from `neiro.extension.audio` manifest metadata).

## Unloading & Updating

* `NeiroKit.unloadExtension(packageName)`: Removes the extension from `extensionRegistry` and all its sources from `sourceRegistry`.
* `NeiroKit.checkForExtensionUpdates(available)`: Compares loaded `LoadedExtension.versionCode` against `AvailableExtension.code` and returns `List<ExtensionUpdate>`.

## System Installation (`ExtensionPackageInstaller`)

`NeiroKit.getPackageInstaller(context)` supports installing and uninstalling extension APKs via:
1. Android `PackageInstaller` Session API
2. Legacy `Intent.ACTION_VIEW` + `FileProvider`
3. **Shizuku** unattended background install/uninstall
