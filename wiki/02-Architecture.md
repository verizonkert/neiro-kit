# 02. Architecture

NeiroKit is organized as a multi-module Gradle project:

| Module | Purpose |
| :--- | :--- |
| `:neiro-kit` | Main Android SDK (`NeiroKit`, `neiro.kit.audio`, `download`, `repo`, `installer`, `security`, `backup`, `local`, `updates`, `ui`). |
| `:source-api` | `tachiyomix 1.7` interfaces (`Source`, `CatalogueSource`, `HttpSource`, `Page`, `SChapter`, `SManga`, `Filter`). |
| `:core:common` | `NetworkHelper` (OkHttp, DoH, Cloudflare/RateLimit/UserAgent/WebView interceptors), `JavaScriptEngine` (QuickJS), preferences. |
| `:core:archive` | `ArchiveReader`, `EpubReader`, `ZipWriter` for CBZ/ZIP/EPUB handling. |
| `:core:metro` | Dependency injection helpers. |
| `:i18n` & `:icons:*` | Shared localization strings and icon packs. |
| `:sample-app` | Reference Jetpack Compose app demonstrating `DemoAudioSource`, Neiro Repo loading, and `NeiroReader`. |
