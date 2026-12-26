package dev.lelonio.square.wear

import com.google.android.gms.wearable.PutDataRequest
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.auth.EngineCredentials
import dev.lelonio.square.auth.SpotifyOAuth
import dev.pampa.fluidify.wear.protocol.AccountState
import dev.pampa.fluidify.wear.protocol.AuthErrors
import dev.pampa.fluidify.wear.protocol.AuthGrant
import dev.pampa.fluidify.wear.protocol.AuthRequest
import dev.pampa.fluidify.wear.protocol.WearCodec
import dev.pampa.fluidify.wear.protocol.WearPaths

/**
 * Lends the watch what it needs to sign its own engine in, and tells it when
 * the phone signs out.
 *
 * What it lends is an access token, never the refresh token behind it: see
 * [AuthRequest] for why sharing that would sign one of the two devices out.
 * The token comes from the same [dev.lelonio.square.auth.TokenStore.validAccessToken]
 * the phone's own engine uses, under the same lock, so a refresh for the watch
 * can never race one for the phone.
 */
class WearAuthGranter(
    private val app: SquareApplication,
    private val link: WearLink,
    /** The watch is from before the account session (2.0.1), or has not said yet what it is. */
    private val mayPredateSessions: () -> Boolean,
) {

    suspend fun onRequest(nodeId: String, request: AuthRequest) {
        val access = app.accountLocalData.captureRequest(request.accountSession)
        val session = access?.let { I11WearRequestSession(app.accountLocalData, it) }
        val tokenGeneration = app.tokenStore.generation
        // A watch without a credential asks again on account publication. If there is
        // nothing to lend, it need not wake the music service on every hello.
        val grant = if (!app.tokenStore.isLoggedIn) null else kotlinx.coroutines.withTimeoutOrNull(16_000) {
            app.wearBridge.withPlaybackUse {
                i11WearAuthGrant(request, session,
                    bootstrap = { app.wearBridge.engineReady(it, checkNotNull(session)::bootstrapCurrent) },
                    token = { app.tokenStore.validAccessToken(checkNotNull(session).networkPermit(), expectedGeneration = tokenGeneration) },
                    tokenCurrent = { app.tokenStore.generation == tokenGeneration },
                    clientId = SpotifyOAuth.CLIENT_ID)
            }
        }
        val reply = if (grant == null || grant.ok && (session?.isOnlineCurrent() != true || app.tokenStore.generation != tokenGeneration)) {
            AuthGrant(request.id, ok = false, error = AuthErrors.UNAVAILABLE,
                accountSession = request.accountSession)
        } else grant
        link.send(nodeId, WearPaths.AUTH_GRANT, WearCodec.encode(AuthGrant.serializer(), reply))
        if (session != null && !session.isCurrent()) app.wearBridge.refreshWatchAccount()
    }

    /** Who the phone is signed in as, for a watch that was away when it changed. */
    private val publication = kotlinx.coroutines.sync.Mutex()
    @Volatile private var lastPublished: Triple<Boolean, String?, String?>? = null
    /** Whether [access] is the account the watch was last told of. */
    fun told(access: dev.lelonio.square.data.AccountLocalDataCoordinator.Access): Boolean = lastPublished?.third == access.requestSession
    suspend fun publishAccount(signedIn: Boolean = app.accountLocalData.capture() != null, force: Boolean = false, leaving: Boolean = false) {
        publication.lock()
        try {
            val access = app.accountLocalData.capture()
            if (!signedIn && access != null) return // a delayed A logout cannot sign out B
            // No account for now, and the engine still has its credential: a token refused, or one login after
            // another. A 2.0.1 told "signed out" deletes its own credential, and this phone cannot give it another.
            if (access == null && !leaving && mayPredateSessions() && EngineCredentials.exist(app)) return
            val account = AccountState(access != null, access?.account?.id, System.currentTimeMillis(),
                localDataSession = access?.requestSession, localDataNamespace = access?.namespace)
            if (!link.hasWatch()) return
            if (app.accountLocalData.capture() !== access) return
            val said = Triple(account.signedIn, account.username, account.localDataSession)
            if (!force && said == lastPublished) return
            val request = PutDataRequest.create(WearPaths.ACCOUNT)
                .setData(WearCodec.encode(AccountState.serializer(), account)).setUrgent()
            if (link.put(request)) lastPublished = said
        } finally { publication.unlock() }
    }

    suspend fun onSignedOut() {
        if (app.accountLocalData.capture() != null) return
        publishAccount(signedIn = false, leaving = true)
        if (app.accountLocalData.capture() == null) link.broadcast(WearPaths.AUTH_LOGOUT, ByteArray(0))
    }

}
