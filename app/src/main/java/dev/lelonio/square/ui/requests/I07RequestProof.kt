package dev.lelonio.square.ui.requests

import dev.lelonio.square.data.AccountLocalDataCoordinator
import dev.lelonio.square.data.SpotifyNetworkPolicy
import kotlinx.coroutines.CancellationException

/** One captured account capability AND network revision, never just a matching account name. */
internal class I07RequestProof(
    val owner: Any,
    private val check: () -> Unit,
    private val commit: (() -> Unit) -> Unit,
    /** The same account is still in, even with no network to ask it over: what it has on screen is still its own. */
    val ownerStays: () -> Boolean = { false },
) {
    fun ensureCurrent() = check()
    fun publish(block: () -> Unit) = commit { check(); block() }

    /** One sign-in ([lineage]) of one [account]: out and in again is another. */
    internal data class Owner(val lineage: String, val account: String)

    companion object {
        fun online(
            accounts: AccountLocalDataCoordinator,
            access: AccountLocalDataCoordinator.Access,
            network: SpotifyNetworkPolicy.Permit,
            selectionCurrent: () -> Boolean = { true },
        ) = I07RequestProof(ownerOf(access), check = {
            accounts.requireOnline(access)
            network.check()
            if (!selectionCurrent()) throw CancellationException("Listening selection changed")
        }, commit = { block -> accounts.use(access) { network.admit(block) } },
            ownerStays = { accounts.capture()?.let(::ownerOf) == ownerOf(access) })

        /** The account, and not one capability of it: losing the network for a moment makes another capability. */
        fun ownerOf(access: AccountLocalDataCoordinator.Access): Any = Owner(access.binding.lineage, access.namespace)
    }
}
