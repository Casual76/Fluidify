package dev.lelonio.square.ui.library

import dev.lelonio.square.data.AccountLocalDataCoordinator
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.data.onlyFor

/** Original account and original network revision for one explicit collection write. */
internal class CollectionWriteLease private constructor(
    private val accounts: AccountLocalDataCoordinator,
    private val access: AccountLocalDataCoordinator.Access,
    private val network: SpotifyNetworkPolicy.Permit,
) {
    fun accountCurrent() = accounts.isOnlineCurrent(access)

    /** Whose it is, as what this phone keeps of an account names it. */
    val owner: String get() = access.namespace

    /** Still the account the write was for, with or without a connection. */
    fun sameAccount() = accounts.capture()?.binding == access.binding

    /** With the engine's session of whoever asked, taken while the account cannot change ([onlyFor]), and with no other. */
    fun dispatch(write: () -> Unit) = network.dispatchWithAdmission(accounts.onlyFor(access), requireNativeScope = true) {
        write()
        accounts.requireOnline(access)
    }

    /**
     * [write]'s own answer, kept even when the account or the network goes away right after it: what was written is
     * written, and asked for again it would be there twice. Throws [NotSent] when it was not even begun.
     */
    fun <T> receipt(write: () -> T): T {
        var answer: Result<T>? = null
        try { dispatch { answer = runCatching(write) } }
        catch (gone: Exception) { if (answer == null) throw NotSent(gone) }
        return checkNotNull(answer).getOrThrow()
    }

    /** Nothing left the phone, in the words [dev.lelonio.square.nativecore.WriteFailure] reads. */
    class NotSent(cause: Throwable) : IllegalStateException("unsent: ${cause.message}", cause)

    fun confirm(commit: () -> Unit) = accounts.use(access) { network.admit(commit) }

    companion object {
        fun capture(accounts: AccountLocalDataCoordinator): CollectionWriteLease? {
            val access = accounts.captureOnline() ?: return null
            val network = try { SpotifyNetworkPolicy.capture() } catch (_: SpotifyNetworkPolicy.Offline) { return null }
            return CollectionWriteLease(accounts, access, network)
        }
    }
}
