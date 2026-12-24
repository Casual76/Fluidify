// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/** What Android says of the network. [UNVERIFIED]: there is one, and Android could not try it (a hotel's, a VPN). */
internal enum class NetworkPresence { NONE, UNVERIFIED, WORKS }

/**
 * Whether the phone has a network that works, by Android's word: the same question the playback service asks
 * (`PlaybackService.watchForNetwork`), for the pages that must tell «no network» from «Spotify does not answer» and
 * that can be open with no service at all, signed out.
 *
 * It decides words; and with none at all nothing is asked of anybody. When Android will not say, there is one.
 */
internal fun networkPresence(context: Context): Flow<NetworkPresence> = callbackFlow {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    fun of(capabilities: NetworkCapabilities?) =
        if (capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true) NetworkPresence.WORKS
        else NetworkPresence.UNVERIFIED
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) { trySend(of(capabilities)) }
        override fun onLost(network: Network) { trySend(NetworkPresence.NONE) }
    }
    // Read once: Android tells of a network that comes or goes, not of one that was never there.
    val asked = manager != null && runCatching {
        trySend(manager.activeNetwork?.let { of(manager.getNetworkCapabilities(it)) } ?: NetworkPresence.NONE)
        manager.registerDefaultNetworkCallback(callback)
    }.isSuccess
    if (!asked) trySend(NetworkPresence.WORKS)
    awaitClose { if (asked) runCatching { manager!!.unregisterNetworkCallback(callback) } }
}.distinctUntilChanged()
