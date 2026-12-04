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
 * Nothing here runs unless the Jam section is shown.
 *
 * **Bound to the account** (S7 review, point 7): every request is made under
 * the account's lease (the one Connect commands use), its answer is dropped if
 * the account changed meanwhile, and a session held for another account is
 * forgotten ([reset], also when the app's account changes).
 *
 * **The log** has a fixed label per request and the HTTP code: never the
 * path (the invitation's token, the session's id) nor a body.
 */
object SpotifyJam {
    private const val TAG = "FluidifyJam"
    private val http by lazy { SpotifyMediaClient.create() }

    private val _session = MutableStateFlow<JamSession?>(null)
    val session: StateFlow<JamSession?> = _session.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _failed = MutableStateFlow(false)

    /** The last request failed (shown as a line under the section). */
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    /** Started from this phone in this run: shown from the moment it is made (see [Jam.worthShowing]). */
    @Volatile
    private var startedHere: String? = null

    /** The account the session in [session] belongs to. */
    @Volatile
    private var owner: AccountLocalDataCoordinator.Access? = null

    /** Forgets the Jam (another account, signed out). */
    fun reset() {
        _session.value = null
        startedHere = null
        owner = null
        _failed.value = false
    }

    /** The account's Jam as it is now; quiet: a failure here is not a button that failed. */
    suspend fun refresh(accounts: AccountLocalDataCoordinator) {
        val access = current(accounts) ?: return
        val found = request(accounts, access, "current", "GET", Jam.Paths.CURRENT, quiet = true) ?: return
        if (!accounts.isCurrent(access)) return
        owner = access
        _session.value = Jam.parse(found.body)?.takeIf { Jam.worthShowing(it, startedHere) }
    }

    /** A Jam with this phone's Soloist ([device]) as the speaker that plays it, or the one already going. */
    suspend fun start(accounts: AccountLocalDataCoordinator, device: String): Boolean = act(accounts) { access ->
        val found = Jam.parse(request(accounts, access, "start", "GET", Jam.Paths.start(device))?.body) ?: return@act false
        if (!accounts.isCurrent(access)) return@act false
        startedHere = found.id
        owner = access
        _session.value = found
        true
    }

    /** Into someone else's Jam from its QR, listening on this phone's Soloist. */
    suspend fun join(accounts: AccountLocalDataCoordinator, token: String, device: String): Boolean = act(accounts) { access ->
        val found = Jam.parse(request(accounts, access, "join", "POST", Jam.Paths.join(token, device))?.body) ?: return@act false
        if (!accounts.isCurrent(access)) return@act false
        owner = access
        _session.value = found
        true
    }

    /** Out of a Jam someone else runs. */
    suspend fun leave(accounts: AccountLocalDataCoordinator): Boolean = act(accounts) { access ->
        val now = _session.value ?: return@act true
        request(accounts, access, "leave", "POST", Jam.Paths.leave(now.id)) ?: return@act false
        _session.value = null
        true
    }

    /** The Jam this phone runs, ended for everyone in it. */
    suspend fun end(accounts: AccountLocalDataCoordinator): Boolean = act(accounts) { access ->
        val now = _session.value ?: return@act true
        request(accounts, access, "end", "DELETE", Jam.Paths.end(now.id)) ?: return@act false
        startedHere = null
        _session.value = null
        true
    }

    /** The account now, online; a session kept for another one is forgotten. */
    private fun current(accounts: AccountLocalDataCoordinator): AccountLocalDataCoordinator.Access? {
        val access = accounts.captureOnline()
        val held = owner
        if (held != null && !accounts.isCurrent(held)) reset()
        return access
    }

    private suspend fun act(
        accounts: AccountLocalDataCoordinator,
        block: suspend (AccountLocalDataCoordinator.Access) -> Boolean,
    ): Boolean {
        _busy.value = true
        _failed.value = false
        return try {
            val access = current(accounts)
            (access != null && block(access)).also { if (!it) _failed.value = true }
        } finally {
            _busy.value = false
        }
    }

    private class Answer(val body: String)

    /** One request to social-connect: the body, "" for «no Jam», null when it failed. Replaced in tests. */
    internal fun interface Transport {
        suspend fun request(
            accounts: AccountLocalDataCoordinator,
            access: AccountLocalDataCoordinator.Access,
            label: String,
            method: String,
            path: String,
            quiet: Boolean,
        ): String?
    }

    @Volatile
    internal var transport: Transport = Transport(::http)

    private suspend fun request(
        accounts: AccountLocalDataCoordinator,
        access: AccountLocalDataCoordinator.Access,
        label: String,
        method: String,
        path: String,
        quiet: Boolean = false,
    ): Answer? = transport.request(accounts, access, label, method, path, quiet)?.let(::Answer)

    /**
     * The body, or null. A 404 on «current» is «no Jam», an answer (an empty
     * body, which [Jam.parse] reads as none). Under the account's lease: the
     * token is asked only while [access] is the account.
     */
    private suspend fun http(
        accounts: AccountLocalDataCoordinator,
        access: AccountLocalDataCoordinator.Access,
        label: String,
        method: String,
        path: String,
        quiet: Boolean,
    ): String? = withContext(Dispatchers.IO) {
        val permit = runCatching { SpotifyNetworkPolicy.capture() }.getOrNull() ?: return@withContext null
        val token = runCatching { accounts.use(access) { permit.dispatch { NativeBridge.accessToken() } } }.getOrNull()
            ?: return@withContext null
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
                when {
                    response.isSuccessful -> response.body?.string().orEmpty()
                    quiet && response.code == 404 -> ""
                    else -> {
                        Log.i(TAG, Jam.logLine(label, response.code))
                        null
                    }
                }
            }
        }.onFailure { Log.i(TAG, Jam.logLine(label, null, it.javaClass.simpleName)) }.getOrNull()
    }
}
