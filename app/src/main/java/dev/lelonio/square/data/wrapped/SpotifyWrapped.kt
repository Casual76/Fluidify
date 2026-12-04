package dev.lelonio.square.data.wrapped

import dev.lelonio.square.data.Gateway
import dev.lelonio.square.data.HomeShelf
import dev.lelonio.square.data.SpotifyMediaClient
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.nativecore.NativeBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * The year's Wrapped for the account signed in: asked once a run, inside the season only.
 *
 * Square by Lelonio asks the same feed the same way (`SpotifyWrapped.load`, `e5aff719`,
 * GPL-3.0-or-later). Fluidify's changes: the request goes through the app's network policy (manual
 * offline mode stops it, like every other request to Spotify), the answer is kept only in memory
 * and only for the account that asked (a sign-out or another account forgets it), nothing of it
 * is logged, and out of season ([WrappedSeason]) nothing is asked at all.
 */
object SpotifyWrapped {

    sealed interface Status {
        /** Not asked yet, or asked and failed in a way worth asking again (no token, no network). */
        data object Unasked : Status

        data object Asking : Status

        /** The account's Wrapped for [year]. */
        data class Ready(
            val year: Int,
            val stories: List<WrappedFeed.Story>,
            /** The account's own Wrapped playlists the answer points to. */
            val playlists: List<String>,
        ) : Status

        /** Spotify has no Wrapped for this account for [year] (or no longer serves it). */
        data class Absent(val year: Int) : Status
    }

    private val _status = MutableStateFlow<Status>(Status.Unasked)
    val status: StateFlow<Status> = _status.asStateFlow()

    private val _hub = MutableStateFlow<List<HomeShelf>?>(null)

    /** Spotify's browse page for the year, as shelves; null until asked for. */
    val hub: StateFlow<List<HomeShelf>?> = _hub.asStateFlow()

    private val _hubLoading = MutableStateFlow(false)
    val hubLoading: StateFlow<Boolean> = _hubLoading.asStateFlow()

    /** Whose Wrapped [status] holds: the native session's account name, never shown or kept. */
    @Volatile private var account: String? = null

    private val lock = Mutex()
    private val http by lazy { SpotifyMediaClient.create() }

    /**
     * Reads [year]'s Wrapped if it has not been read for this account in this run.
     *
     * The native session's token comes a moment after the home does on a cold start, so a
     * missing token is waited for (up to a minute) rather than taken as an answer. [language] is
     * the app's own language: the stories are written in the one asked for.
     */
    suspend fun load(year: Int, language: String) {
        repeat(TOKEN_TRIES) { attempt ->
            when (loadOnce(year, language)) {
                Outcome.DONE, Outcome.FAILED -> return
                Outcome.NO_TOKEN -> if (attempt < TOKEN_TRIES - 1) delay(TOKEN_WAIT_MS)
            }
        }
    }

    private enum class Outcome { DONE, NO_TOKEN, FAILED }

    private suspend fun loadOnce(year: Int, language: String): Outcome = lock.withLock {
        val permit = runCatching { SpotifyNetworkPolicy.capture() }.getOrNull() ?: return Outcome.FAILED
        val session = withContext(Dispatchers.IO) {
            runCatching {
                permit.dispatch {
                    val before = NativeBridge.username()
                    val token = NativeBridge.accessToken()
                    // A sign-in to another account between the two would hand one account's
                    // token to the other's cache.
                    if (token == null || before.isBlank() || NativeBridge.username() != before) null else before to token
                }
            }.getOrNull()
        } ?: return Outcome.NO_TOKEN
        val (who, token) = session
        if (who != account) {
            account = who
            _status.value = Status.Unasked
            _hub.value = null
        }
        when (val now = _status.value) {
            is Status.Ready -> if (now.year == year) return Outcome.DONE
            is Status.Absent -> if (now.year == year) return Outcome.DONE
            else -> Unit
        }
        _status.value = Status.Asking
        val answer = withContext(Dispatchers.IO) { fetch(permit, token, language) }
        // The account may have changed while the answer travelled.
        if (account != who) return Outcome.FAILED
        _status.value = when (answer) {
            is Answer.Bytes -> {
                val stories = runCatching { WrappedFeed.parse(answer.bytes) }.getOrDefault(emptyList())
                if (stories.isEmpty()) {
                    Status.Absent(year)
                } else {
                    Status.Ready(year, stories, runCatching { WrappedFeed.playlists(answer.bytes) }.getOrDefault(emptyList()))
                }
            }
            Answer.Refused -> Status.Absent(year)
            Answer.Failed -> Status.Unasked
        }
        Outcome.DONE
    }

    private sealed interface Answer {
        class Bytes(val bytes: ByteArray) : Answer
        /** Spotify said no: no Wrapped for this account, or the feed is closed. */
        data object Refused : Answer
        /** The network or the server failed: worth asking again on the next visit. */
        data object Failed : Answer
    }

    private fun fetch(permit: SpotifyNetworkPolicy.Permit, token: String, language: String): Answer = try {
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
                    val body = response.body ?: return@use Answer.Refused
                    if (body.contentLength() > MAX_ANSWER) return@use Answer.Refused
                    val bytes = body.byteStream().use { stream -> stream.readNBytesCompat(MAX_ANSWER + 1) }
                    if (bytes.size > MAX_ANSWER) Answer.Refused else Answer.Bytes(bytes)
                }
                response.code in 400..499 && response.code != 401 && response.code != 429 -> {
                    android.util.Log.i(TAG, "no Wrapped: HTTP ${response.code}")
                    Answer.Refused
                }
                else -> {
                    android.util.Log.i(TAG, "Wrapped not read: HTTP ${response.code}")
                    Answer.Failed
                }
            }
        }
    } catch (failure: CancellationException) {
        throw failure
    } catch (failure: Exception) {
        android.util.Log.i(TAG, "Wrapped not read: ${failure.javaClass.simpleName}")
        Answer.Failed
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

    /** A sign-out: nothing of this account's year stays in the app. */
    fun forget() {
        account = null
        _status.value = Status.Unasked
        _hub.value = null
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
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

    private const val TOKEN_TRIES = 30
    private const val TOKEN_WAIT_MS = 2_000L
    private const val TAG = "FluidifyWrapped"
}
