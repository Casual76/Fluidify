// SPDX-License-Identifier: GPL-3.0-or-later
// The Jam's requests (S7), from Square's Jam.kt (7ae478f6): social-connect,
// asked as the account's own session. Square sent them through librespot's
// spclient (2fa39b1d, NativeBridge.spclient); Fluidify already reaches
// spclient over HTTPS with the session's token (SpotifyCredits), so no change
// to the Rust core is needed.
package dev.lelonio.square.data

import android.util.Log
import dev.lelonio.square.nativecore.NativeBridge
import dev.lelonio.square.playback.soloist.Jam
import dev.lelonio.square.playback.soloist.JamSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * The account's Jam, only with Soloist: Soloist hosts it or joins it as
 * this phone's speaker, and follows the session by itself once it is in it.
 * Nothing here runs unless the Jam section is opened with Soloist playing.
 */
object SpotifyJam {
    private const val TAG = "FluidifyJam"
    private val http by lazy { SpotifyMediaClient.create() }

    private val _session = MutableStateFlow<JamSession?>(null)
    val session: StateFlow<JamSession?> = _session.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _failed = MutableStateFlow(false)

    /** The last request failed (shown as a line under the section, with the request again). */
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    /** Started from this phone in this run: shown from the moment it is made (see [Jam.worthShowing]). */
    @Volatile
    private var startedHere: String? = null

    /** The account's Jam as it is now; quiet: a failure here is not a button that failed. */
    suspend fun refresh() {
        val found = request("GET", Jam.Paths.CURRENT, quiet = true)
        _session.value = Jam.parse(found)?.takeIf { Jam.worthShowing(it, startedHere) }
    }

    /** A Jam with this phone's Soloist ([device]) as the speaker that plays it, or the one already going. */
    suspend fun start(device: String): Boolean = act {
        val found = Jam.parse(request("GET", Jam.Paths.start(device))) ?: return@act false
        startedHere = found.id
        _session.value = found
        true
    }

    /** Into someone else's Jam from its link or QR, listening on this phone's Soloist. */
    suspend fun join(token: String, device: String): Boolean = act {
        val found = Jam.parse(request("POST", Jam.Paths.join(token, device))) ?: return@act false
        _session.value = found
        true
    }

    /** Out of a Jam someone else runs. */
    suspend fun leave(): Boolean = act {
        val now = _session.value ?: return@act true
        request("POST", Jam.Paths.leave(now.id)) ?: return@act false
        _session.value = null
        true
    }

    /** The Jam this phone runs, ended for everyone in it. */
    suspend fun end(): Boolean = act {
        val now = _session.value ?: return@act true
        request("DELETE", Jam.Paths.end(now.id)) ?: return@act false
        startedHere = null
        _session.value = null
        true
    }

    private suspend fun act(block: suspend () -> Boolean): Boolean {
        _busy.value = true
        _failed.value = false
        return try {
            block().also { if (!it) _failed.value = true }
        } finally {
            _busy.value = false
        }
    }

    /** The body as text, or null (a 404 on [Jam.Paths.CURRENT] is «no Jam»). Never logs a token or a body. */
    private suspend fun request(method: String, path: String, quiet: Boolean = false): String? = withContext(Dispatchers.IO) {
        val permit = runCatching { SpotifyNetworkPolicy.capture() }.getOrNull() ?: return@withContext null
        val token = runCatching { permit.dispatch { NativeBridge.accessToken() } }.getOrNull() ?: return@withContext null
        runCatching {
            val body = if (method == "GET") null else ByteArray(0).toRequestBody(null)
            val request = Request.Builder()
                .url(Jam.HOST + path)
                .method(method, body)
                .header("authorization", "Bearer $token")
                .header("accept", "application/json")
                .tag(SpotifyNetworkPolicy.Permit::class.java, permit)
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    if (!quiet || response.code != 404) Log.i(TAG, "$method ${path.substringBefore('?')}: HTTP ${response.code}")
                    return@runCatching null
                }
                response.body?.string().orEmpty()
            }
        }.onFailure { Log.i(TAG, "$method ${path.substringBefore('?')}: ${it.javaClass.simpleName}") }.getOrNull()
    }
}
