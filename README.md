# neiro-kit Maven Repository (`mvn-repo`)

This branch hosts the published Maven artifacts for **`com.github.verizonkert:neiro-kit`** (along with `source-api` and `core-common`) so Android and Kotlin projects can resolve it directly via Gradle or Apache Maven without Maven Central, JitPack, or a GitHub Packages token.

Artifacts are automatically published here by [`.github/workflows/publish.yml`](https://github.com/verizonkert/neiro-kit/blob/main/.github/workflows/publish.yml) with `keep_files: true`, preserving previous versions alongside new releases.

## Usage

### Gradle (Kotlin DSL)

Add the repository to `settings.gradle.kts` (or `build.gradle.kts`):
```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://raw.githubusercontent.com/verizonkert/neiro-kit/mvn-repo/") }
    }
}
```

Add the dependency:
```kotlin
dependencies {
    implementation("com.github.verizonkert:neiro-kit:1.1.0")
}
```

### Apache Maven (`pom.xml`)

```xml
<repositories>
    <repository>
        <id>neiro-kit-mvn-repo</id>
        <url>https://raw.githubusercontent.com/verizonkert/neiro-kit/mvn-repo/</url>
    </repository>
</repositories>

<dependencies>
    <dependency>
        <groupId>com.github.verizonkert</groupId>
        <artifactId>neiro-kit</artifactId>
        <version>1.1.0</version>
    </dependency>
</dependencies>
```

## Contents

- `com/github/verizonkert/neiro-kit/<version>/` — `.aar`, `.pom`, `.module`, sources `.jar`, and checksums (`.md5`, `.sha1`, `.sha256`, `.sha512`)
- `com/github/verizonkert/source-api/<version>/` — `tachiyomix 1.7` Source API artifacts
- `com/github/verizonkert/core-common/<version>/` — Common networking & utility artifacts
- `com/github/verizonkert/*/maven-metadata.xml` — Published version metadata

For source code and full documentation, see the [`main`](https://github.com/verizonkert/neiro-kit/tree/main) branch and [Wiki](https://github.com/verizonkert/neiro-kit/wiki).
