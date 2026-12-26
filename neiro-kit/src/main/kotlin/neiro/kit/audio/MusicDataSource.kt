package neiro.kit.audio

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import okio.Buffer
import java.io.IOException

/**
 * Media3 [DataSource] that resolves a source's music [Request] (`HttpSource.getMusicRequest`)
 * on demand right before opening the upstream HTTP connection, keeping short-lived signed URLs
 * and custom headers fresh without storing them in the cache key.
 */
@OptIn(UnstableApi::class)
class MusicDataSource(
    private val http: DataSource,
    private val request: suspend () -> Request,
) : DataSource by http {

    override fun open(dataSpec: DataSpec): Long {
        val resolved = try {
            runBlocking { request() }
        } catch (e: IOException) {
            android.util.Log.e("NeiroBGM", "MusicDataSource request failed", e)
            throw e
        } catch (e: Exception) {
            android.util.Log.e("NeiroBGM", "MusicDataSource build failed", e)
            throw IOException("Couldn't build the music request", e)
        }
        val fetch = MusicFetch.of(resolved)
        android.util.Log.d("NeiroBGM", "MusicDataSource opening ${fetch.method} ${fetch.url}")
        return http.open(
            dataSpec.buildUpon()
                .setUri(fetch.url)
                .setHttpMethod(fetch.method)
                .setHttpBody(fetch.body)
                .setHttpRequestHeaders(fetch.headers + dataSpec.httpRequestHeaders)
                .build(),
        )
    }
}

@OptIn(UnstableApi::class)
internal class MusicFetch(
    val url: String,
    val method: Int,
    val body: ByteArray?,
    val headers: Map<String, String>,
) {
    companion object {
        fun of(request: Request): MusicFetch {
            val method = when (request.method) {
                "GET" -> DataSpec.HTTP_METHOD_GET
                "POST" -> DataSpec.HTTP_METHOD_POST
                "HEAD" -> DataSpec.HTTP_METHOD_HEAD
                else -> throw IOException("Unsupported music request method ${request.method}")
            }
            val body = request.body
            val headers = buildMap {
                body?.contentType()?.let { put("Content-Type", it.toString()) }
                putAll(request.headers.toMap())
            }
            return MusicFetch(
                url = request.url.toString(),
                method = method,
                body = body?.let { Buffer().also(it::writeTo).readByteArray() },
                headers = headers,
            )
        }

        private fun okhttp3.Headers.toMap(): Map<String, String> = names().associateWith { name ->
            values(name).joinToString(if (name.equals("Cookie", ignoreCase = true)) "; " else ", ")
        }
    }
}
