# 03. Installation & Setup

## 1. Gradle Dependencies

Include `:neiro-kit` in your `settings.gradle.kts` and add it to your app module's `build.gradle.kts`:

```kotlin
dependencies {
    implementation(projects.neiroKit)
}
```

> **JDK Requirement**: Building NeiroKit requires **JDK 21** (e.g., Android Studio's bundled JBR) because `dev.zacsweers.metro:gradle-plugin` targets JVM 21.

## 2. AndroidManifest Permissions

Declare Internet, package visibility, and the `tachiyomi.extension` `<queries>` block in your app's `AndroidManifest.xml`:

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
    <uses-permission android:name="android.permission.QUERY_ALL_PACKAGES" />

    <queries>
        <intent>
            <action android:name="tachiyomi.extension" />
        </intent>
    </queries>
</manifest>
```

## 3. Initialize in `Application`

```kotlin
class MyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NeiroKit.initialize(this)
    }
}
```
