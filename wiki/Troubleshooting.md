# Troubleshooting

### `Writable dex file '...apk' is not allowed` on Android 14+
Android 14+ blocks dynamic code loading from writable `.apk`/`.dex` files. `NeiroKit.loadExtensionApk` and `ExtensionRepoService.downloadExtensionApk` automatically call `setReadOnly()`, so make sure you pass files from `downloadExtensionApk` or call `apkFile.setReadOnly()` before loading custom APK files.

### Neiro Repo shows `0` extensions
`hazptr/neiro-extensions` has an empty `[]` in `index.min.json` and stores its extension catalog in `index.json`. `ExtensionRepoService.fetchRepoCatalog` handles this automatically by falling back to `index.json` when `index.min.json` is empty.

### Gradle fails with `Dependency requires at least JVM runtime version 21`
`dev.zacsweers.metro:gradle-plugin:1.5.0` requires **JDK 21**. Point `JAVA_HOME` to a JDK 21 installation (such as Android Studio's `jbr`).

### `ExtensionPreferencesScreen` shows "requires a FragmentActivity context"
`ExtensionPreferencesScreen` embeds AndroidX `PreferenceFragmentCompat`, so the host `Activity` must extend `androidx.fragment.app.FragmentActivity` (or `AppCompatActivity`).

### `ClassNotFoundException` or missing methods in release builds
Ensure `neiro-kit/consumer-proguard.pro` is active (it keeps `neiro.kit.**` and `eu.kanade.tachiyomi.source.**`).
