// SPDX-License-Identifier: GPL-3.0-or-later
// From Square's ZeroConf.kt (1e8b5716): the service and its attributes. Not
// taken: the announcement at every start. Here it is made only while the
// listener is pairing (risk R6 of the plan) and withdrawn after.
package dev.lelonio.square.playback.soloist

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo

/** Announces Soloist's Connect sign-in server on the network. */
interface SoloistAnnouncer {
    fun announce(name: String, port: Int, path: String)
    fun withdraw()
}

/**
 * Soloist answers Connect's sign-in on a local HTTP port (ZeroConf) and would
 * announce it over mDNS itself, but in the app sandbox it finds no address to
 * announce. Android's NsdManager announces the same service for it, so the
 * Spotify app on the same Wi-Fi lists it and signs Soloist in when it is
 * picked; after that Soloist keeps its credentials and needs no announcement.
 *
 * Announced, anyone on the same Wi-Fi sees the phone as a speaker and could
 * pick it: so only for the pairing, never at every start as in Square.
 */
class NsdAnnouncer(context: Context) : SoloistAnnouncer {
    private val nsd = context.applicationContext.getSystemService(NsdManager::class.java)
    private var listener: NsdManager.RegistrationListener? = null

    @Synchronized
    override fun announce(name: String, port: Int, path: String) {
        val manager = nsd ?: return
        withdraw()
        val info = NsdServiceInfo().apply {
            serviceName = name
            serviceType = TYPE
            setPort(port)
            setAttribute("CPath", path)
            setAttribute("VERSION", "1.0")
            setAttribute("Stack", "SP")
        }
        val registration = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, code: Int) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, code: Int) = Unit
        }
        runCatching { manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, registration) }
            .onSuccess { listener = registration }
    }

    @Synchronized
    override fun withdraw() {
        val registration = listener ?: return
        listener = null
        runCatching { nsd?.unregisterService(registration) }
    }

    private companion object {
        const val TYPE = "_spotify-connect._tcp"
    }
}
