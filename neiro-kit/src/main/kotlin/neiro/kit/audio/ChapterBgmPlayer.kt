package neiro.kit.audio

import android.content.Context
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.content.getSystemService
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MUTED_FADE_OUT_MS = 120L
private const val FADE_STEPS = 16

/**
 * ExoPlayer-backed background music player for chapter/page audio cues.
 * Handles audio focus ducking, crossfades between tracks, muting, and lifecycle pause/resume.
 */
@OptIn(UnstableApi::class)
class ChapterBgmPlayer(
    private val scope: CoroutineScope,
    private val context: Context,
    private val bgmCache: BgmCache,
    private val onFocusDenied: () -> Unit = {},
) : BgmCueMachine.Output<MediaSource> {

    private val audioManager = context.getSystemService<AudioManager>()
    private val cueMachine = BgmCueMachine(scope, this)

    private var player: ExoPlayer? = null
    private var fadeJob: Job? = null
    private var pausedByLifecycle = false
    private var muted = false
    private var config = BgmConfig()

    val loading: StateFlow<Boolean> get() = cueMachine.loading

    private val _currentTrackId = MutableStateFlow<String?>(null)
    val currentTrackId: StateFlow<String?> = _currentTrackId.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val focusRequest: AudioFocusRequest
        get() {
            val gain = if (config.duckOtherAudio) {
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
            } else {
                AudioManager.AUDIOFOCUS_GAIN
            }
            return AudioFocusRequest.Builder(gain)
                .setAudioAttributes(
                    android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setOnAudioFocusChangeListener { change ->
                    when (change) {
                        AudioManager.AUDIOFOCUS_LOSS -> stop()
                        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> player?.pause()
                        AudioManager.AUDIOFOCUS_GAIN -> if (!pausedByLifecycle && !muted) player?.play()
                    }
                }
                .build()
        }

    fun updateConfig(newConfig: BgmConfig) {
        val old = config
        config = newConfig
        cueMachine.settleDelayMs = newConfig.settleDelayMs
        if (old.loop != newConfig.loop) {
            setLooping(newConfig.loop)
        }
        if (old.volume != newConfig.volume && !muted) {
            val target = newConfig.volume.coerceIn(0f, 1f)
            scope.launch(Dispatchers.Main.immediate) {
                player?.volume = target
            }
        }
    }

    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    /** Convenience helper to update BGM state directly from the current [Page]. */
    fun onPageChanged(
        page: Page?,
        source: HttpSource?,
        enabled: Boolean = true,
        loop: Boolean = true,
        muted: Boolean = false,
        localUri: String? = null,
    ) {
        val track = when {
            localUri != null -> BgmTrack.downloaded(localUri)
            page != null -> BgmTrack.online(page)
            else -> null
        }
        cueMachine.onPageChanged(track, source, enabled, loop, muted)
    }

    fun onPageChanged(
        track: BgmTrack?,
        source: HttpSource?,
        enabled: Boolean,
        loop: Boolean,
        muted: Boolean,
    ) = cueMachine.onPageChanged(track, source, enabled, loop, muted)

    override suspend fun load(track: BgmTrack, source: HttpSource?): MediaSource? {
        val local = track.localUri?.let(Uri::parse)
        val mediaItem = MediaItem.Builder().setUri(local ?: bgmCache.streamUri(track)).build()
        val factory = when {
            local != null -> DefaultDataSource.Factory(context)
            source == null || bgmCache.recentlyFailed(track.id) -> return null
            else -> bgmCache.dataSourceFactory(track, source)
        }
        return ProgressiveMediaSource.Factory(factory).createMediaSource(mediaItem)
    }

    override suspend fun start(item: MediaSource, id: String, loop: Boolean): Boolean =
        withContext(Dispatchers.Main.immediate) {
            val focus = audioManager?.requestAudioFocus(focusRequest)
            if (focus != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                android.util.Log.w("NeiroBGM", "AudioFocus denied ($focus) for $id")
                onFocusDenied()
                return@withContext false
            }
            android.util.Log.d("NeiroBGM", "Starting ExoPlayer for $id (loop=$loop, muted=$muted)")

            val outgoing = player
            val exo = ExoPlayer.Builder(context)
                .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ false)
                .setHandleAudioBecomingNoisy(true)
                .build()
                .apply {
                    repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                    volume = 0f
                    setMediaSource(item)
                    prepare()
                    playWhenReady = !pausedByLifecycle && !muted
                }

            player = exo
            _currentTrackId.value = id

            exo.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (player === exo) {
                        _isPlaying.value = isPlaying
                        if (isPlaying) {
                            cueMachine.onAudible(id)
                            val targetVol = config.volume.coerceIn(0f, 1f)
                            if (config.fadeInMs <= 0L) {
                                exo.volume = targetVol
                            } else {
                                rampVolume(exo, exo.volume, targetVol, config.fadeInMs)
                            }
                        }
                    }
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (player === exo && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY) {
                        stop()
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    android.util.Log.e("NeiroBGM", "ExoPlayer error for $id", error)
                    bgmCache.markFailed(id)
                    if (player === exo) {
                        cueMachine.onFailed(id)
                        exo.release()
                        player = null
                        _currentTrackId.value = null
                        _isPlaying.value = false
                    }
                }
            })

            if (outgoing != null) {
                scope.launch(Dispatchers.Main.immediate) {
                    fadeOutAndReleasePlayer(outgoing, config.fadeOutMs)
                }
            }
            true
        }

    override fun setLooping(loop: Boolean) {
        scope.launch(Dispatchers.Main.immediate) {
            player?.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        }
    }

    override fun fadeOutAndRelease() {
        val current = player ?: return
        player = null
        _currentTrackId.value = null
        _isPlaying.value = false
        scope.launch(Dispatchers.Main.immediate) {
            fadeOutAndReleasePlayer(current, config.fadeOutMs)
            audioManager?.abandonAudioFocusRequest(focusRequest)
        }
    }

    override fun setMuted(muted: Boolean) {
        this.muted = muted
        scope.launch(Dispatchers.Main.immediate) {
            val current = player ?: return@launch
            if (muted) {
                rampVolume(current, current.volume, 0f, MUTED_FADE_OUT_MS) {
                    current.pause()
                }
            } else {
                if (!pausedByLifecycle) {
                    current.play()
                    val targetVol = config.volume.coerceIn(0f, 1f)
                    if (config.fadeInMs <= 0L) {
                        current.volume = targetVol
                    } else {
                        rampVolume(current, current.volume, targetVol, config.fadeInMs)
                    }
                }
            }
        }
    }

    fun pauseForLifecycle() {
        pausedByLifecycle = true
        player?.pause()
    }

    fun resumeFromLifecycle() {
        pausedByLifecycle = false
        if (!muted) player?.play()
    }

    fun stop() {
        cueMachine.reset()
        fadeJob?.cancel()
        player?.release()
        player = null
        _currentTrackId.value = null
        _isPlaying.value = false
        audioManager?.abandonAudioFocusRequest(focusRequest)
    }

    private fun rampVolume(
        exo: ExoPlayer,
        from: Float,
        to: Float,
        durationMs: Long,
        onComplete: (() -> Unit)? = null,
    ) {
        fadeJob?.cancel()
        fadeJob = scope.launch(Dispatchers.Main.immediate) {
            val stepDelay = durationMs / FADE_STEPS
            for (step in 1..FADE_STEPS) {
                if (player !== exo) return@launch
                exo.volume = from + (to - from) * (step.toFloat() / FADE_STEPS)
                delay(stepDelay)
            }
            if (player === exo) {
                exo.volume = to
                onComplete?.invoke()
            }
        }
    }

    private suspend fun fadeOutAndReleasePlayer(exo: ExoPlayer, durationMs: Long) {
        val startVol = exo.volume
        val stepDelay = durationMs / FADE_STEPS
        for (step in 1..FADE_STEPS) {
            exo.volume = startVol * (1f - step.toFloat() / FADE_STEPS)
            delay(stepDelay)
        }
        exo.release()
    }
}
