package neiro.kit.audio

import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val DEFAULT_SETTLE_MS = 80L

/**
 * Cue decision state machine for source-provided background music:
 * settle debounce, supersede, enable/disable, loop changes, and mute/unmute.
 */
class BgmCueMachine<T : Any>(
    private val scope: CoroutineScope,
    private val output: Output<T>,
    @Volatile var settleDelayMs: Long = DEFAULT_SETTLE_MS,
) {
    interface Output<T : Any> {
        suspend fun load(track: BgmTrack, source: HttpSource?): T?
        suspend fun start(item: T, id: String, loop: Boolean): Boolean
        fun setLooping(loop: Boolean)
        fun fadeOutAndRelease()
        fun setMuted(muted: Boolean)
    }

    private var desiredId: String? = null
    private var activeId: String? = null
    private var settleJob: Job? = null
    private var loadingId: String? = null
    private var settledId: String? = null

    private val mutableLoading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = mutableLoading.asStateFlow()

    private var loop = true
    private var muted = false
    private var deferred = false

    fun onPageChanged(
        track: BgmTrack?,
        source: HttpSource?,
        enabled: Boolean,
        loop: Boolean,
        muted: Boolean = false,
    ) {
        if (loop != this.loop) {
            this.loop = loop
            output.setLooping(loop)
        }
        val unmuting = this.muted && !muted
        if (muted != this.muted) {
            this.muted = muted
            if (muted) setLoading(null) else if (loadingId != null) setLoading(loadingId)
            output.setMuted(muted)
        }

        if (!enabled || track == null) {
            desiredId = null
            activeId = null
            deferred = false
            settleJob?.cancel()
            setLoading(null)
            output.fadeOutAndRelease()
            return
        }

        val trackId = track.id
        if (trackId == desiredId && !(unmuting && deferred)) return

        desiredId = trackId
        deferred = false
        settleJob?.cancel()

        settleJob = scope.launch {
            val waitMs = settleDelayMs.coerceAtLeast(0L)
            if (waitMs > 0L) delay(waitMs)
            if (desiredId != trackId) return@launch
            if (trackId == activeId && !(unmuting && deferred)) return@launch

            activeId = trackId
            settledId = null
            setLoading(if (!this@BgmCueMachine.muted) trackId else null)

            val item = output.load(track, source)
            if (desiredId != trackId) {
                if (loadingId == trackId) setLoading(null)
                return@launch
            }
            if (item == null) {
                activeId = null
                setLoading(null)
                return@launch
            }
            if (this@BgmCueMachine.muted) {
                deferred = true
                return@launch
            }
            val started = output.start(item, trackId, this@BgmCueMachine.loop)
            if (!started && desiredId == trackId) {
                activeId = null
                setLoading(null)
            }
        }
    }

    fun onAudible(id: String) {
        if (id == activeId) {
            settledId = id
            setLoading(null)
        }
    }

    fun onFailed(id: String) {
        if (id == activeId) {
            activeId = null
            setLoading(null)
        }
    }

    fun reset() {
        desiredId = null
        activeId = null
        settledId = null
        deferred = false
        settleJob?.cancel()
        setLoading(null)
    }

    private fun setLoading(id: String?) {
        loadingId = id
        mutableLoading.value = id != null && id != settledId
    }
}
