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
import okhttp3.Call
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
    internal val http by lazy { SpotifyMediaClient.forJam() }

    private val _session = MutableStateFlow<JamSession?>(null)
    val session: StateFlow<JamSession?> = _session.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _failed = MutableStateFlow(false)

    /** The last request failed (shown as a line under the section). */
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    private val lock = Any()
    private val requests = mutableSetOf<Call>()
    private var generation = 0L
    private var startedHere: String? = null
    private var owner: AccountLocalDataCoordinator.Access? = null

    @Volatile
    internal var confirmedDevice: (String?) -> Boolean = { device ->
        dev.lelonio.square.playback.soloist.Soloist.existing()?.engine?.let {
            it.accountConfirmed() && (device == null || it.status.value.deviceId == device)
        } == true
    }

    /** Stops HTTP and invalidates every pending publication, including QR results. */
    fun reset() = synchronized(lock) {
        generation++
        requests.forEach(Call::cancel)
        requests.clear()
        _session.value = null
        startedHere = null
        owner = null
        _busy.value = false
        _failed.value = false
    }

    private data class Ticket(
        val access: AccountLocalDataCoordinator.Access,
        val generation: Long,
        val device: String?,
        val permit: SpotifyNetworkPolicy.Permit,
    )

    private fun ticket(accounts: AccountLocalDataCoordinator, expected: AccountLocalDataCoordinator.Access?, device: String?): Ticket? {
        val permit = runCatching { SpotifyNetworkPolicy.capture() }.getOrNull() ?: return null
        val access = accounts.captureOnline() ?: return null
        if (expected != null && access !== expected) return null
        return runCatching {
            accounts.use(access) {
                synchronized(lock) {
                    // Reconnecting replaces Access, even though the same login still owns the Jam.
                    // Existing requests keep their original tickets and cannot publish through this one.
                    owner?.let { previous ->
                        if (previous.binding == access.binding) owner = access else reset()
                    }
                    Ticket(access, generation, device, permit).takeIf(::hasDeviceOrSession)
                }
            }
        }.getOrNull()
    }

    /** A formed Jam may be closed after playback moved away, on the same account access. */
    private fun hasDeviceOrSession(ticket: Ticket): Boolean =
        confirmedDevice(ticket.device) || ticket.device == null && owner === ticket.access && _session.value != null

    private fun <T> publish(accounts: AccountLocalDataCoordinator, ticket: Ticket, block: () -> T): T? =
        runCatching {
            accounts.use(ticket.access) {
                accounts.requireOnline(ticket.access)
                ticket.permit.check()
                synchronized(lock) {
                    if (ticket.generation == generation && hasDeviceOrSession(ticket)) block() else null
                }
            }
        }.getOrNull()

    suspend fun refresh(accounts: AccountLocalDataCoordinator) {
        val ticket = ticket(accounts, null, null) ?: return
        val found = request(accounts, ticket, "current", "GET", Jam.Paths.CURRENT, quiet = true) ?: return
        // Only the explicit no-session answer can take away the last way to leave or end a Jam.
        val session = if (found.body.isEmpty()) null else {
            Jam.parse(found.body, requireDetails = true) ?: return
        }
        publish(accounts, ticket) {
            owner = ticket.access
            _session.value = session?.takeIf { Jam.worthShowing(it, startedHere) }
        }
    }

    suspend fun start(accounts: AccountLocalDataCoordinator, device: String): Boolean =
        act(accounts, device = device) { ticket ->
            val found = Jam.parse(request(accounts, ticket, "start", "GET", Jam.Paths.start(device))?.body) ?: return@act false
            publish(accounts, ticket) {
                startedHere = found.id
                owner = ticket.access
                _session.value = found
                true
            } == true
        }

    suspend fun join(
        accounts: AccountLocalDataCoordinator,
        token: String,
        device: String,
        scannedFor: AccountLocalDataCoordinator.Access? = null,
    ): Boolean = act(accounts, expected = scannedFor, device = device) { ticket ->
        val found = Jam.parse(request(accounts, ticket, "join", "POST", Jam.Paths.join(token, device))?.body) ?: return@act false
        publish(accounts, ticket) {
            owner = ticket.access
            _session.value = found
            true
        } == true
    }

    suspend fun leave(accounts: AccountLocalDataCoordinator): Boolean = close(accounts, end = false)

    suspend fun end(accounts: AccountLocalDataCoordinator): Boolean = close(accounts, end = true)

    private suspend fun close(accounts: AccountLocalDataCoordinator, end: Boolean): Boolean = act(accounts) { ticket ->
        val session = publish(accounts, ticket) { _session.value?.takeIf { owner === ticket.access } } ?: return@act false
        val answer = if (end) request(accounts, ticket, "end", "DELETE", Jam.Paths.end(session.id))
        else request(accounts, ticket, "leave", "POST", Jam.Paths.leave(session.id))
        if (answer == null) return@act false
        publish(accounts, ticket) {
            if (_session.value?.id == session.id) {
                startedHere = null
                _session.value = null
            }
            true
        } == true
    }

    private suspend fun act(
        accounts: AccountLocalDataCoordinator,
        expected: AccountLocalDataCoordinator.Access? = null,
        device: String? = null,
        block: suspend (Ticket) -> Boolean,
    ): Boolean {
        val ticket = ticket(accounts, expected, device) ?: return false
        val admitted = publish(accounts, ticket) {
            if (_busy.value) false else {
                _busy.value = true
                _failed.value = false
                true
            }
        }
        if (admitted != true) return false
        try {
            val result = block(ticket)
            if (!result) publish(accounts, ticket) { _failed.value = true }
            return result
        } finally {
            synchronized(lock) {
                if (ticket.generation == generation) _busy.value = false
            }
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
    internal var transport: Transport? = null

    private suspend fun request(
        accounts: AccountLocalDataCoordinator,
        ticket: Ticket,
        label: String,
        method: String,
        path: String,
        quiet: Boolean = false,
    ): Answer? {
        if (publish(accounts, ticket) { true } != true) return null
        val fake = transport
        val body = if (fake == null) http(accounts, ticket, label, method, path, quiet)
        else fake.request(accounts, ticket.access, label, method, path, quiet)
        return body?.let(::Answer)?.takeIf { publish(accounts, ticket) { true } == true }
    }

    /**
     * The body, or null. A 404 on «current» is «no Jam», an answer (an empty
     * body, which [Jam.parse] reads as none). Under the account's lease: the
     * token is asked only while [access] is the account.
     */
    private suspend fun http(
        accounts: AccountLocalDataCoordinator,
        ticket: Ticket,
        label: String,
        method: String,
        path: String,
        quiet: Boolean,
    ): String? = withContext(Dispatchers.IO) {
        val permit = ticket.permit
        val access = ticket.access
        val token = runCatching {
            permit.dispatchWithAdmission({ admit -> accounts.use(access) {
                accounts.requireOnline(access)
                admit()
            } }, requireNativeScope = true) { NativeBridge.accessToken() }
        }.getOrNull() ?: return@withContext null
        runCatching {
            val body = if (method == "GET") null else ByteArray(0).toRequestBody(null)
            val request = Request.Builder()
                .url(Jam.HOST + path)
                .method(method, body)
                .header("authorization", "Bearer $token")
                .header("accept", "application/json")
                .tag(SpotifyNetworkPolicy.Permit::class.java, permit)
                .build()
            val call = http.newCall(request)
            if (publish(accounts, ticket) { requests.add(call) } != true) return@withContext null
            try {
                call.execute().use { response ->
                    when {
                        response.isSuccessful -> response.body?.string().orEmpty().takeUnless { quiet && it.isEmpty() }
                        quiet && response.code == 404 -> ""
                        else -> {
                            Log.i(TAG, Jam.logLine(label, response.code))
                            null
                        }
                    }
                }
            } finally {
                synchronized(lock) { requests.remove(call) }
            }
        }.onFailure { Log.i(TAG, Jam.logLine(label, null, it.javaClass.simpleName)) }.getOrNull()
    }
}
