package neiro.kit.audio

/**
 * Configuration for chapter and page background music playback.
 *
 * @property enabled Whether BGM playback is enabled.
 * @property volume Target playback volume in `0.0f..1.0f`.
 * @property loop Whether each track loops while its cue pages are active.
 * @property settleDelayMs Debounce delay before starting a new track after a page change.
 * @property fadeInMs Duration of the fade-in ramp when a track starts.
 * @property fadeOutMs Duration of the fade-out ramp when a track stops or crossfades.
 * @property duckOtherAudio Whether to duck other apps' audio (`AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`) instead of pausing them.
 */
data class BgmConfig(
    val enabled: Boolean = true,
    val volume: Float = 1.0f,
    val loop: Boolean = true,
    val settleDelayMs: Long = 80L,
    val fadeInMs: Long = 250L,
    val fadeOutMs: Long = 400L,
    val duckOtherAudio: Boolean = true,
)
