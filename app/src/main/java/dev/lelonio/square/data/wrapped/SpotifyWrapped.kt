package dev.lelonio.square.data.wrapped

import dev.lelonio.square.data.Gateway
import dev.lelonio.square.data.HomeShelf
import dev.lelonio.square.data.SpotifyMediaClient
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.nativecore.NativeBridge
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * The year's Wrapped for the account signed in: the network and the native session behind
 * [WrappedLoader], whose rules say when to ask.
 *
 * Square by Lelonio asks the same feed the same way (`SpotifyWrapped.load`, `e5aff719`,
 * GPL-3.0-or-later). Fluidify's changes: the request goes through the app's network policy (manual
 * offline mode stops it, like every other request to Spotify), the token goes to spclient only,
 * the answer is kept only in memory and only for the account that asked ([forget] at sign-out,
 * from `MainViewModel.logOut`), nothing of it is logged, out of season ([WrappedSeason]) nothing is
 * asked at all, and "nothing" or a failure is asked again later.
 */
object SpotifyWrapped {

    /** One client for the feed, the browse page and the stories' music. */
    internal val http: OkHttpClient by lazy { SpotifyMediaClient.create() }

    private val _hub = MutableStateFlow<List<HomeShelf>?>(null)

    /** Spotify's browse page for the year, as shelves; null until asked for. */
    val hub: StateFlow<List<HomeShelf>?> = _hub.asStateFlow()

    private val _hubLoading = MutableStateFlow(false)
    val hubLoading: StateFlow<Boolean> = _hubLoading.asStateFlow()

    private val loader = WrappedLoader(
        offline = { SpotifyNetworkPolicy.manual.value },
        session = ::nativeSession,
        fetch = { session, language -> withContext(Dispatchers.IO) { fetch(session.token, language) } },
        onAccountChanged = { _hub.value = null },
    )

    val status: StateFlow<WrappedStatus> get() = loader.status

    /** Reads [season]'s Wrapped if the rules of [WrappedLoader] say so. */
    suspend fun load(season: Int, today: LocalDate, language: String) = loader.load(season, today, language)

    /** When to ask again by itself; see [WrappedLoader.nextAttemptIn]. */
    fun nextAttemptIn(now: Long = System.currentTimeMillis()): Long? = loader.nextAttemptIn(now)

    /** A sign-out: nothing of this account's year stays in the app. */
    fun forget() {
        loader.forget()
        _hub.value = null
    }

    /** The account the native session holds now, or null when there is none. */
    suspend fun currentAccount(): String? = withContext(Dispatchers.IO) {
        runCatching { NativeBridge.username() }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private suspend fun nativeSession(): WrappedLoader.Session? {
        val permit = runCatching { SpotifyNetworkPolicy.capture() }.getOrNull() ?: return null
        return withContext(Dispatchers.IO) {
            runCatching {
                permit.dispatch {
                    val before = NativeBridge.username()
                    val token = NativeBridge.accessToken()
                    // A sign-in to another account between the two would hand one account's
                    // token to the other's answer.
                    if (token == null || before.isBlank() || NativeBridge.username() != before) {
                        null
                    } else {
                        WrappedLoader.Session(before, token)
                    }
                }
            }.getOrNull()
        }
    }

    private fun fetch(token: String, language: String): WrappedLoader.Answer = try {
        val permit = SpotifyNetworkPolicy.capture()
        val request = Request.Builder()
            .url(HOST + WrappedFeed.PATH)
            .post(WrappedFeed.request().toRequestBody(PROTOBUF))
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/protobuf")
            .header("Accept-Language", language)
            .tag(SpotifyNetworkPolicy.Permit::class.java, permit)
            .build()
        http.newCall(request).execute().use { response ->
            when {
                response.isSuccessful -> {
                    val body = response.body ?: return@use WrappedLoader.Answer.Refused
                    if (body.contentLength() > MAX_ANSWER) return@use WrappedLoader.Answer.Refused
                    val bytes = body.byteStream().use { stream -> stream.readAtMost(MAX_ANSWER + 1) }
                    if (bytes.size > MAX_ANSWER) WrappedLoader.Answer.Refused else WrappedLoader.Answer.Bytes(bytes)
                }
                response.code in 400..499 && response.code != 401 && response.code != 408 && response.code != 429 -> {
                    android.util.Log.i(TAG, "no Wrapped: HTTP ${response.code}")
                    WrappedLoader.Answer.Refused
                }
                else -> {
                    android.util.Log.i(TAG, "Wrapped not read: HTTP ${response.code}")
                    WrappedLoader.Answer.Failed
                }
            }
        }
    } catch (failure: CancellationException) {
        throw failure
    } catch (failure: Exception) {
        android.util.Log.i(TAG, "Wrapped not read: ${failure.javaClass.simpleName}")
        WrappedLoader.Answer.Failed
    }

    /** Spotify's hub for the year, once a run, when the chip is first chosen. */
    suspend fun loadHub(gateway: Gateway) {
        if (_hub.value != null || _hubLoading.value) return
        _hubLoading.value = true
        try {
            val json = gateway.browsePage(WrappedHub.PAGE)
            val shelves = json?.let { withContext(Dispatchers.Default) { WrappedHub.parse(it) } }
            // Unanswered stays unasked, so the next visit to the chip tries again.
            if (json != null) _hub.value = shelves.orEmpty()
        } finally {
            _hubLoading.value = false
        }
    }

    private fun java.io.InputStream.readAtMost(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (total < limit) {
            val read = read(buffer, 0, minOf(buffer.size, limit - total))
            if (read < 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    private const val HOST = "https://spclient.wg.spotify.com"
    private val PROTOBUF = "application/protobuf".toMediaType()

    /** Far above a year's stories (tens of kilobytes); a larger answer is not one. */
    private const val MAX_ANSWER = 4 * 1024 * 1024

    private const val TAG = "FluidifyWrapped"
}
