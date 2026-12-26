# 01. Introduction

**NeiroKit** enables any Android Kotlin app to act as a host for **Mihon / Tachiyomi** and **Neiro** extensions without bundling scrapers into the host app or requiring the Mihon/Neiro app to be installed.

## Why NeiroKit?

Standard Mihon extension SDKs only handle images and text metadata. Neiro extensions (such as those in `hazptr/neiro-extensions`) extend the `tachiyomix 1.7` Source API with:

* `neiro.extension.audio` manifest metadata (`LoadedExtension.hasAudio`)
* `SChapter.hasMusic` to badge chapters that include soundtracks
* `Page.musicKey` to cue tracks on specific panels/pages
* `HttpSource.getMusicRequest(page)` to resolve short-lived or authenticated audio URLs right before playback

NeiroKit implements both the host-side extension runtime and a Media3 ExoPlayer audio engine that reacts to page changes in real time.
