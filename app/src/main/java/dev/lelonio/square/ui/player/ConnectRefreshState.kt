package dev.lelonio.square.ui.player

import dev.lelonio.square.data.RemoteDevice
import dev.lelonio.square.ui.MainViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

/** A fallback failure says nothing new about devices already received from Connect. */
internal fun runConnectRefreshFailure(state: MainViewModel.DevicesState, message: String) =
    state.copy(loading = false, error = message)

/** The devices as the engine's session sees them; an empty picture says nothing, and what was there stays. */
internal fun MainViewModel.DevicesState.withCluster(cluster: List<RemoteDevice>) =
    if (cluster.isEmpty()) this else copy(loading = false, error = null, devices = cluster.map { device ->
        MainViewModel.SpotifyDevice(
            id = device.id,
            name = device.name,
            type = device.type,
            isActive = device.active,
            volume = device.volume,
            isThisPhone = device.isThisPhone,
        )
    })

/**
 * Refreshes from the engine alone, which is all there is without the listener's own key, and all it takes:
 * the list used to say «your Spotify application is needed» over devices that were there (CA-7).
 *
 * [ask] is true when the engine could be asked. The answer comes as a new [cluster], or not at all when
 * nothing changed, so the wait is only for the first one. When it could not, [failure] is said over the list
 * there was: the button seemed to have done its work (D-8).
 */
internal suspend fun refreshFromEngine(
    state: MutableStateFlow<MainViewModel.DevicesState>,
    cluster: StateFlow<List<RemoteDevice>>,
    failure: String,
    waitMs: Long = 3_000,
    ask: suspend () -> Boolean,
) {
    state.update { it.copy(loading = true, error = null) }
    if (!ask()) return state.update { runConnectRefreshFailure(it.withCluster(cluster.value), failure) }
    withTimeoutOrNull(waitMs) { cluster.first { it.isNotEmpty() } }
    state.update { it.withCluster(cluster.value).copy(loading = false) }
}
