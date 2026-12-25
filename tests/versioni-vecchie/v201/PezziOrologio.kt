package vecchia.v201

import kotlinx.coroutines.flow.StateFlow

// ESTRATTI, non copie intere: PhoneLink.kt e WatchAuth.kt della 2.0.1 vogliono Play Services e tutta l'app
// dell'orologio. Le righe qui sotto sono le loro; quello che manca (rete, file) lo mette chi chiama.

/** Da `link/PhoneLink.kt`. */
class RpcFailure(val reason: String) : Exception(reason)

/** Da `link/PhoneLink.kt`. */
interface CommandChannel {
    val status: StateFlow<LinkStatus>
    suspend fun send(command: Command): CommandAck?
    suspend fun send(command: Command, timeoutMs: Long): CommandAck? = send(command)
}

/** Da `link/PhoneLink.kt`. */
enum class LinkStatus { UNKNOWN, CONNECTED, UNREACHABLE, NOT_FOUND, NO_ANSWER, SIGNATURE_MISMATCH, PHONE_OUTDATED, WATCH_OUTDATED }

/** `PhoneLink.request`, da quando la risposta e' arrivata. */
fun <T> rispostaLetta(response: RpcResponse?, serializer: kotlinx.serialization.KSerializer<T>): Result<T> {
    if (response == null) return Result.failure(RpcFailure("timeout"))
    if (!response.ok) return Result.failure(RpcFailure(response.error ?: "error"))
    val payload = response.payload ?: return Result.failure(RpcFailure("empty"))
    return runCatching { WearCodec.json.decodeFromJsonElement(serializer, payload) }
}

/** `PhoneLink.onHello`: che cosa dice lo stato del collegamento. */
fun statoDopoIlSaluto(own: Hello, hello: Hello): LinkStatus? {
    if (hello.role != Role.PHONE) return null
    return when (compatibility(own, hello)) {
        Compatibility.OK -> LinkStatus.CONNECTED
        Compatibility.PEER_OUTDATED -> LinkStatus.PHONE_OUTDATED
        Compatibility.SELF_OUTDATED -> LinkStatus.WATCH_OUTDATED
        Compatibility.SIGNATURE_MISMATCH -> LinkStatus.SIGNATURE_MISMATCH
    }
}

/** `standalone/WatchAuth.kt`: [username] sta per `prefs.username`, [hasCredential] per il file della credenziale. */
class AccessoOrologio(var username: String?, var hasCredential: Boolean) {
    /** Di `WatchListenerService.onAccount`: se [forgets], l'app ferma la musica e poi fa [signOut]. */
    fun arriva(account: AccountState) { if (forgets(account)) signOut() else onAccount(account) }

    fun onAccount(account: AccountState) {
        val known = username
        when {
            !account.signedIn -> signOut()
            known != null && account.username != null && account.username != known -> signOut()
            else -> account.username?.let { username = it }
        }
    }

    fun forgets(account: AccountState): Boolean {
        val known = username
        return when {
            !account.signedIn -> hasCredential || known != null
            else -> known != null && account.username != null && account.username != known
        }
    }

    fun signOut() { hasCredential = false; username = null }
}
