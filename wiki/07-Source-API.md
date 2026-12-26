# 07. Source API (`tachiyomix 1.7`)

`:source-api` implements the `tachiyomix 1.7` extension contract under `eu.kanade.tachiyomi.source.*`, maintaining binary compatibility with both standard **Mihon** extensions and **Neiro** audio extensions.

## Audio Additions

* **`SChapter.hasMusic: Boolean`**: Indicates whether the chapter has background music (used for `♪ BGM` badges in chapter lists).
* **`Page.musicKey: String?`**: Key of the music track cued when this page is shown. Consecutive pages with the same key share one track; `null` stops playback.
* **`HttpSource.getMusicRequest(page: Page): Request`**: Public suspend wrapper around `protected open suspend fun musicRequest(page: Page): Request`. Defaults to `GET(page.musicKey!!, headers)` and can be overridden by sources that need signed URLs or extra requests.
