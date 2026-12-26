package dev.lelonio.square.auth

import android.content.Context
import android.content.SharedPreferences
import dev.lelonio.square.data.SpotifyNetworkPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Optional Web API authority. A browser grant is never a playback account switch. */
class WebApiAccount internal constructor(
    private val prefs: SharedPreferences,
    private val authority: LocalSpotifyAuthority,
    private val whoseIs: suspend (String, SpotifyNetworkPolicy.Permit) -> String = { token, permit ->
        SpotifyOAuth.candidateAccountId(token, permit)
    },
    tokenFactory: (() -> String, () -> (() -> Unit)) -> TokenStore,
) {
    constructor(context: Context) : this(
        context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE),
        LocalSpotifyAuthority.forContext(context),
        tokenFactory = { client, guard -> TokenStore(context, FILE_NAME_TOKENS, client, guard) },
    )

    enum class IdentityProblem { VERIFY_AGAIN, DIFFERENT_ACCOUNT, NATIVE_ACCOUNT_REQUIRED }
    class IdentityMismatch : IllegalStateException("Web API belongs to a different Spotify account")
    class NativeAccountRequired : IllegalStateException("Sign in to playback before connecting Web API")

    private val _clientId = MutableStateFlow(prefs.getString(KEY_CLIENT_ID, null))
    val clientId: StateFlow<String?> = _clientId.asStateFlow()
    val tokens = tokenFactory({ _clientId.value ?: SpotifyOAuth.CLIENT_ID }, ::captureIdentityGuard)

    /** Legacy/unverified tokens stay gated; no account, download or Bluetooth data is migrated. */
    val identityProblem: IdentityProblem? get() {
        if (!tokens.isLoggedIn) return null
        val native = authority.binding() ?: return IdentityProblem.NATIVE_ACCOUNT_REQUIRED
        val owner = prefs.getString(KEY_ACCOUNT, null) ?: return IdentityProblem.VERIFY_AGAIN
        return if (owner == native.canonical) null else IdentityProblem.DIFFERENT_ACCOUNT
    }
    val isReady: Boolean get() = _clientId.value != null && tokens.isLoggedIn && identityProblem == null

    /** The key was in a file that could not be read any more: as one that has expired, it is connected again. */
    internal val keyLost: Boolean get() = _clientId.value != null && !tokens.isLoggedIn && FILE_NAME_TOKENS in TokenFile.begunAnew

    private fun captureIdentityGuard(): () -> Unit {
        val native = authority.binding() ?: throw NativeAccountRequired()
        val owner = prefs.getString(KEY_ACCOUNT, null)
        if (owner != native.canonical) throw IdentityMismatch()
        return {
            if (authority.binding() != native || prefs.getString(KEY_ACCOUNT, null) != owner) {
                throw CancellationException("Web API native account changed")
            }
        }
    }

    /** Which authorization is the latest: an older one, or one given up on, never gets to write. */
    private val attempt = java.util.concurrent.atomic.AtomicLong()

    fun setClientId(value: String) {
        val trimmed = value.trim().ifEmpty { null }
        if (trimmed == _clientId.value) return
        attempt.incrementAndGet()
        tokens.invalidate {
            check(prefs.edit().putString(KEY_CLIENT_ID, trimmed).putString(KEY_ACCOUNT, null).commit())
            _clientId.value = trimmed
        }
    }

    fun disconnect() {
        attempt.incrementAndGet()
        check(tokens.invalidate { check(prefs.edit().putString(KEY_ACCOUNT, null).commit()) }) {
            "Could not discard the previous Web API grant"
        }
    }

    /**
     * The key of 2.0 has no owner written beside it, so it is not used ([identityProblem]). Spotify is asked whose it
     * is, instead of the listener, and the answer is written: the account's that is in, it goes on being used; another
     * one's, it is as one connected with the wrong account. Null when there was nothing to ask, or something changed
     * meanwhile. Until the answer is written nothing else can read with it.
     */
    internal suspend fun verifyKept(permit: SpotifyNetworkPolicy.Permit): Boolean? {
        val native = authority.binding() ?: return null
        if (_clientId.value == null || identityProblem != IdentityProblem.VERIFY_AGAIN) return null
        val mine = attempt.get()
        val generation = tokens.generation
        val owner = whoseIs(tokens.validAccessToken(permit, generation, unverified = true), permit)
        currentCoroutineContext().ensureActive()
        return authority.locked {
            if (owner.isBlank() || authority.binding() != native || attempt.get() != mine || tokens.generation != generation) null
            else {
                check(prefs.edit().putString(KEY_ACCOUNT, owner).commit())
                owner == native.canonical
            }
        }
    }

    /** True the first time only: that nobody could say whose the key of 2.0 is, is said once. */
    internal fun firstRefusal(): Boolean = !prefs.getBoolean(KEY_REFUSED, false).also {
        prefs.edit().putBoolean(KEY_REFUSED, true).apply()
    }

    /** Candidate /me is read before saving any credential or publishing connected/personal data.
     * Native lineage, client and attempt are rechecked after both asynchronous answers.
     *
     * A grant already verified for this account and this client stays in use until the new one takes its
     * place: giving up in the browser used to cost the key that was working (F-13). Anything else that is
     * stored (another account's, one never verified) goes first, so a failure cannot present it as connected.
     */
    internal suspend fun authorizeIfCurrent(
        identify: suspend (String) -> String,
        authorize: suspend () -> SpotifyOAuth.Tokens,
    ): Boolean {
        val native = authority.binding() ?: throw NativeAccountRequired()
        val client = _clientId.value ?: error("Web API client missing")
        if (!isReady) disconnect()
        val mine = attempt.incrementAndGet()
        // Not the tokens' generation: the old grant is still in use, and its refresh being refused meanwhile
        // (the very reason to ask for a new one) must not throw the new one away.
        fun current() = authority.binding() == native && _clientId.value == client && attempt.get() == mine
        val answer = authorize()
        currentCoroutineContext().ensureActive()
        if (!current()) return false
        val candidate = identify(answer.accessToken)
        currentCoroutineContext().ensureActive()
        return authority.locked {
            if (!current()) return@locked false
            if (candidate.isBlank() || candidate != native.canonical) throw IdentityMismatch()
            tokens.saveIfCurrent(tokens.generation, answer) {
                check(prefs.edit().putString(KEY_ACCOUNT, candidate).commit())
            }
        }
    }

    private companion object {
        const val FILE_NAME = "spot_webapi"
        const val FILE_NAME_TOKENS = "spot_webapi_tokens"
        const val KEY_CLIENT_ID = "client_id"
        const val KEY_ACCOUNT = "verified_spotify_account"
        const val KEY_REFUSED = "kept_key_refused"
    }
}
