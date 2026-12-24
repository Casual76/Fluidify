package dev.lelonio.square.playback

import dev.lelonio.square.data.AccountLocalDataCoordinator
import dev.lelonio.square.data.DownloadStore
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * One native player's source identity, independent of renewable credential receipts.
 *
 * Each publication still goes through DownloadStore's current-account check. Revocation
 * publishes null; a renewed receipt for the same account can then publish again without
 * changing the native player owner. The native namespace/root fence remains unchanged,
 * so this identity cannot move an existing player to another account's downloads.
 */
internal class NativeDownloadSourceOwner(private val downloads: DownloadStore) {
    private val id = UUID.randomUUID().toString()

    // Called inside the native lifecycle owner. A Flow emission may have waited for
    // that owner while authentication renewed: re-capture, never reuse its old Access.
    fun binding(): String = downloads.captureAccess()?.let {
        downloads.nativeBindingJson(it, sourceOwner = id)
    } ?: "null"

    /** [bind] whenever what is downloaded changes, or who is in. */
    suspend fun follow(access: Flow<AccountLocalDataCoordinator.Access?>, bind: suspend () -> Unit) {
        downloads.files.combine(access) { _, current -> current }.collect { current ->
            // An account that comes in with no screen open: what 2.0 had downloaded is given to it there.
            if (current != null) downloads.ready()
            bind()
        }
    }
}
