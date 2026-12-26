package neiro.kit.audio

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

private const val CACHE_DIRECTORY = "neiro_bgm_cache"
private const val STREAM_SCHEME = "neiro-bgm"
private const val CACHE_SIZE = 64L * 1024 * 1024
private const val WARM_BYTES = 1024L * 1024
private val FAILURE_BACKOFF = 10.minutes

/**
 * Bounded LRU Media3 cache for source-provided chapter background music tracks.
 * Entries are keyed by SHA-256 of [BgmTrack.id] (`Page.musicKey`), never the resolved URL.
 */
@OptIn(UnstableApi::class)
class BgmCache(
    private val context: Context,
) {
    private val cache by lazy {
        SimpleCache(
            File(context.cacheDir, CACHE_DIRECTORY),
            LeastRecentlyUsedCacheEvictor(CACHE_SIZE),
            StandaloneDatabaseProvider(context),
        )
    }

    private val lock = Mutex()
    private val failedAt = ConcurrentHashMap<String, TimeSource.Monotonic.ValueTimeMark>()
    private val streaming = ConcurrentHashMap<String, Int>()

    fun keyOf(trackId: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(trackId.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun recentlyFailed(trackId: String): Boolean {
        val mark = failedAt[trackId] ?: return false
        if (mark.elapsedNow() < FAILURE_BACKOFF) return true
        failedAt.remove(trackId, mark)
        return false
    }

    fun markFailed(trackId: String) {
        failedAt[trackId] = TimeSource.Monotonic.markNow()
    }

    fun streamUri(track: BgmTrack): Uri = Uri.Builder()
        .scheme(STREAM_SCHEME)
        .authority("track")
        .appendPath(keyOf(track.id))
        .build()

    fun dataSourceFactory(track: BgmTrack, source: HttpSource): DataSource.Factory {
        val page = requireNotNull(track.page) { "Online BgmTrack requires a Page" }
        val key = keyOf(track.id)
        val upstream = upstreamFactory(source, page)
        val tracked = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstream)
            .setCacheKeyFactory { key }
        return DataSource.Factory {
            val delegate = tracked.createDataSource()
            object : DataSource by delegate {
                private var counted = false
                override fun open(dataSpec: DataSpec): Long {
                    streaming.compute(key) { _, n -> (n ?: 0) + 1 }
                    counted = true
                    return try {
                        delegate.open(dataSpec)
                    } catch (t: Throwable) {
                        streaming.compute(key) { _, n -> if (n == null || n <= 1) null else n - 1 }
                        counted = false
                        throw t
                    }
                }

                override fun close() {
                    try {
                        delegate.close()
                    } finally {
                        if (counted) {
                            counted = false
                            streaming.compute(key) { _, n -> if (n == null || n <= 1) null else n - 1 }
                        }
                    }
                }
            }
        }
    }

    /**
     * Pre-fetches the beginning of [track] so playback starts immediately when its page is reached.
     * Never throws.
     */
    suspend fun warm(track: BgmTrack, source: HttpSource) {
        val page = track.page ?: return
        if (recentlyFailed(track.id)) return
        val key = keyOf(track.id)
        if ((streaming[key] ?: 0) > 0) return

        val knownLength = ContentMetadata.getContentLength(cache.getContentMetadata(key))
        val target = if (knownLength != C.LENGTH_UNSET.toLong()) minOf(WARM_BYTES, knownLength) else WARM_BYTES
        if (cache.getCachedBytes(key, 0, target) >= target) return

        withContext(Dispatchers.IO) {
            lock.withLock {
                ensureActive()
                if ((streaming[key] ?: 0) > 0) return@withLock
                val dataSource = CacheDataSource.Factory()
                    .setCache(cache)
                    .setUpstreamDataSourceFactory(upstreamFactory(source, page))
                    .setCacheKeyFactory { key }
                    .createDataSource()
                val spec = DataSpec.Builder()
                    .setUri(streamUri(track))
                    .setKey(key)
                    .setLength(WARM_BYTES)
                    .build()
                try {
                    runInterruptible {
                        CacheWriter(dataSource, spec, null, null).cache()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    markFailed(track.id)
                }
            }
        }
    }

    private fun upstreamFactory(source: HttpSource, page: Page): DataSource.Factory {
        val http = OkHttpDataSource.Factory(source.client)
        return DataSource.Factory { MusicDataSource(http.createDataSource()) { source.getMusicRequest(page) } }
    }
}
