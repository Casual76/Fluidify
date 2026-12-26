package dev.pampa.fluidify.wear.standalone

import android.content.Context
import android.util.Log
import dev.pampa.fluidify.wear.downloads.WatchDownloadAuthority
import dev.pampa.fluidify.wear.link.PhoneAccountSession
import dev.pampa.fluidify.wear.link.PhoneLink
import dev.pampa.fluidify.wear.protocol.AccountState
import dev.pampa.fluidify.wear.protocol.AuthErrors
import dev.pampa.fluidify.wear.protocol.AuthGrant
import dev.pampa.fluidify.wear.protocol.AuthReason
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import java.io.File

/** Where the watch stands with Spotify on its own. */
enum class AuthState {
    /** Its engine has a credential of its own and can sign in without the phone. */
    SIGNED_IN,

    /** Never signed in; the phone will be asked the first time the watch plays on its own. */
    NOT_YET,

    /** The phone is signed out, so the watch is too. */
    SIGNED_OUT,
}

/**
 * The watch's sign-in, which is the phone's sign-in passed on.
 *
 * The watch never holds the phone's refresh token (see
 * [dev.pampa.fluidify.wear.protocol.AuthRequest] for why). What it keeps is the
 * credential Spotify's access point issued to the watch's own engine after one
 * handshake with a token the phone lent it: a file in [credentialsDir], the
 * same reusable blob the phone keeps for itself.
 *
 * Signing out on the phone signs the watch out too, whether the watch hears it
 * at once ([WearPaths.AUTH_LOGOUT]) or the next time it connects
 * ([WearPaths.ACCOUNT]).
 */
class WatchAuth(
    private val context: Context,
    private val link: PhoneLink,
    private val prefs: StandalonePrefs,
) {
    /** Where the engine keeps its credential; handed to it at start. */
    val credentialsDir: File get() = context.filesDir.resolve("librespot")

    private val _state = MutableStateFlow(read())
    val state: StateFlow<AuthState> = _state.asStateFlow()

    /** True when the engine can sign in by itself. Same file the phone checks for its own. */
    val hasCredential: Boolean
        // Read, not only found (C10): a file left empty by a process killed
        // while writing it (an update does that) is no credential, and taking
        // it for one kept the watch "offline" for good with no way to sign in.
        // The full check, the same the download authority makes.
        get() = dev.pampa.fluidify.wear.downloads.WatchDownloadAuthority.readCredential(
            credentialsDir.resolve("reusable").resolve("credentials.json"),
        ) != null

    /**
     * Something for the engine to log in with: an empty token when it already
     * has its own credential, a fresh one from the phone otherwise. Null when
     * the phone could not be asked or said no.
     */
    suspend fun tokenForStart(reason: AuthReason = AuthReason.FIRST_LOGIN): AuthGrant? {
        if (hasCredential && reason == AuthReason.FIRST_LOGIN) {
            return AuthGrant(id = 0, ok = true, accessToken = "", clientId = prefs.clientId)
        }
        val grant = link.requestAuth(reason) ?: return null
        if (!grant.ok) {
            Log.i(TAG, "phone declined: ${grant.error}")
            if (grant.error == AuthErrors.SIGNED_OUT) signOut()
            return grant
        }
        grant.username?.let { prefs.username = it }
        grant.clientId?.let { prefs.clientId = it }
        return grant
    }

    /** Ask before waking the radio or loading the native engine. A refusal changes nothing. */
    internal suspend fun askForFirstLogin(phone: PhoneAccountSession.Scope): AuthGrant? {
        if (phone.session == null || !link.accountSessions.isCurrent(phone) || hasCredential) return null
        val grant = link.requestAuth(AuthReason.FIRST_LOGIN) ?: return null
        return grant.takeIf { matches(phone, it) && link.accountSessions.isCurrent(phone) }
    }

    /** The engine lock and the network may both have taken time. Check again before using the loan. */
    internal fun acceptFirstLogin(grant: AuthGrant): Boolean {
        val phone = link.accountSessions.capture() ?: return false
        if (hasCredential || !matches(phone, grant)) return false
        return link.accountSessions.useIfCurrent(phone) { prefs.clientId = grant.clientId }
    }

    private fun matches(phone: PhoneAccountSession.Scope, grant: AuthGrant): Boolean {
        val owner = grant.username ?: return false
        return grant.ok && grant.expiresAtEpochMs > System.currentTimeMillis() &&
            !grant.accessToken.isNullOrBlank() && !grant.clientId.isNullOrBlank() &&
            phone.session != null && grant.accountSession == phone.session &&
            owner == prefs.username && WatchDownloadAuthority.namespace(owner) == phone.namespace
    }

    /** The engine signed in: from now on it has a credential of its own. */
    fun onEngineSignedIn() {
        _state.value = read()
    }

    /** The phone said who is signed in; a change of account or a sign-out drops the watch's credential. */
    fun onAccount(account: AccountState) {
        val known = prefs.username
        when {
            !account.signedIn -> signOut()
            known != null && account.username != null && account.username != known -> signOut()
            else -> {
                account.username?.let { prefs.username = it }
                _state.value = read()
            }
        }
    }

    /**
     * Whether [account] makes the watch forget what it has: the phone signed out while the watch
     * holds something of an account, or another account signed in. [onAccount] then deletes the
     * credential, which must not happen under a running engine: the caller stops playback first
     * (see ActivePlayback.signedOut) and only then calls [signOut].
     */
    fun forgets(account: AccountState): Boolean {
        val known = prefs.username
        return when {
            !account.signedIn -> hasCredential || known != null || credentialsDir.exists()
            else -> known != null && account.username != null && account.username != known
        }
    }

    /** The account of the watch's own credential, named as the phone names its own. */
    internal fun own(): String? = dev.pampa.fluidify.wear.downloads.WatchDownloadAuthority.readCredential(
        credentialsDir.resolve("reusable").resolve("credentials.json"),
    )?.first?.let(dev.pampa.fluidify.wear.downloads.WatchDownloadAuthority::namespace)

    /**
     * The phone has said that it is of another account than the watch's credential, or of nobody: the credential is
     * about to go, and the phone's music is not for it to play. False when either has nothing to say.
     */
    val phoneIsAnothers: Boolean get() {
        val own = own() ?: return false
        val phone = link.accountSessions.capture() ?: return link.accountSessions.signedOut
        return phone.known && phone.namespace != own
    }

    /**
     * The phone has just refused the account the watch took it for ([refused]), and is about to say whose it is: true
     * when it is the watch's own after all, as after a start of the phone's app, which begins another session.
     */
    suspend fun phoneIsStillOurs(refused: dev.pampa.fluidify.wear.link.PhoneAccountSession.Scope?): Boolean {
        val now = kotlinx.coroutines.withTimeoutOrNull(ACCOUNT_SAID_MS) {
            link.accountSessions.scope.first { it != null && it != refused }
        }
        return now != null && now.known && now.namespace == own()
    }

    /** Forgets the credential. Downloads stay; they play again only for the same account. */
    fun signOut() {
        dev.pampa.fluidify.wear.downloads.WatchDownloadAuthority.forContext(context).revoke()
        credentialsDir.deleteRecursively()
        // C18: what the shared player learnt about this account's refusals.
        dev.lelonio.square.playback.KeyRefusalNotes.forget(context)
        prefs.username = null
        prefs.forgetLastContext()
        _state.value = AuthState.SIGNED_OUT
    }
    fun signOutIfCurrent(phone: dev.pampa.fluidify.wear.link.PhoneAccountSession.Scope?) {
        link.accountSessions.useIfCurrent(phone) { signOut() }
    }

    private fun read(): AuthState = when {
        hasCredential -> AuthState.SIGNED_IN
        prefs.username == null && credentialsDir.exists() -> AuthState.SIGNED_OUT
        else -> AuthState.NOT_YET
    }

    private companion object {
        const val TAG = "WatchAuth"

        /** The phone says whose it is right after refusing: longer than this, and it is not coming. */
        const val ACCOUNT_SAID_MS = 3_000L
    }
}
