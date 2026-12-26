# 05. Audio & BGM System

The `neiro.kit.audio` package provides chapter- and page-level background music playback using **AndroidX Media3 ExoPlayer**.

## Components

| Class | Role |
| :--- | :--- |
| `BgmTrack` | Represents an online (`Page.musicKey`) or downloaded (`localUri`) track. |
| `BgmConfig` | Playback configuration: `enabled`, `volume`, `loop`, `settleDelayMs` (80 ms), `fadeInMs` (250 ms), `fadeOutMs` (400 ms), `duckOtherAudio`. |
| `BgmCueMachine` | Debounced cue state machine: waits `settleDelayMs` before loading so fast scrolling doesn't trigger tracks, deduplicates consecutive pages with the same `musicKey`, and handles mute/loop changes. |
| `MusicDataSource` | Media3 `DataSource` that calls `HttpSource.getMusicRequest(page)` right before opening the HTTP stream, keeping signed URLs and custom headers fresh. |
| `BgmCache` | 64 MB LRU Media3 `SimpleCache` keyed by SHA-256 of `Page.musicKey` (never the resolved URL), with `warm()` preloading and 10-minute failure backoff. |
| `ChapterBgmPlayer` | ExoPlayer output with audio focus ducking (`AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`), crossfades between tracks, mute/unmute, and lifecycle pause/resume. |

## How Track Transitions Work

* **Same `musicKey` across consecutive pages**: Music continues seamlessly without restarting.
* **Different `musicKey`**: Outgoing player fades out (`fadeOutMs`) while the new track fades in (`fadeInMs`).
* **`musicKey == null`**: Current track fades out and releases audio focus.
