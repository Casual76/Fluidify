package dev.lelonio.square.data

import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okio.ForwardingSource
import okio.buffer

/** Images have no auth fallback. Each redirect is an explicit admission on one original permit. */
internal object SpotifyMediaClient {
    fun create(): OkHttpClient = create(mediaRedirects = true)

    /** Jam actions, including GET current_or_new, are single sends. Keep the same permit and body guards. */
    fun forJam(): OkHttpClient = create(mediaRedirects = false).newBuilder()
        .addNetworkInterceptor { chain ->
            val response = chain.proceed(chain.request())
            // OkHttp follows a 503 with Retry-After: 0 even with connection retries disabled.
            if (response.code == 503) response.newBuilder().removeHeader("Retry-After").build() else response
        }.build()

    private fun create(mediaRedirects: Boolean): OkHttpClient = OkHttpClient.Builder()
        .retryOnConnectionFailure(false).followRedirects(false).followSslRedirects(false)
        .addInterceptor(SpotifyNetworkInterceptor())
        .addInterceptor { chain ->
            val permit = checkNotNull(chain.request().tag(SpotifyNetworkPolicy.Permit::class.java))
            var request = chain.request()
            var answer: okhttp3.Response? = null
            for (hop in 0..5) {
                permit.check()
                val response = chain.proceed(request)
                if (!mediaRedirects || response.code !in listOf(301, 302, 303, 307, 308)) { answer = response; break }
                val location = response.header("Location")
                val url = location?.let { request.url.resolve(it) }
                response.close()
                if (url == null || hop == 5 || (request.url.isHttps && !url.isHttps)) throw IOException("Invalid media redirect")
                val next = request.newBuilder().url(url)
                if (request.url.host != url.host || request.url.port != url.port || request.url.scheme != url.scheme) next.removeHeader("Authorization")
                request = next.build()
            }
            val response = checkNotNull(answer)
            val body = response.body
            if (body == null) response else response.newBuilder().body(object : ResponseBody() {
                private val guarded = object : ForwardingSource(body.source()) {
                    override fun read(sink: okio.Buffer, byteCount: Long): Long {
                        permit.check()
                        val count = super.read(sink, byteCount)
                        permit.check()
                        return count
                    }
                }.buffer()
                override fun contentType() = body.contentType()
                override fun contentLength() = body.contentLength()
                override fun source() = guarded
            }).build()
        }
        .addNetworkInterceptor(SpotifyNetworkInterceptor(networkAttempt = true))
        .build()
}
