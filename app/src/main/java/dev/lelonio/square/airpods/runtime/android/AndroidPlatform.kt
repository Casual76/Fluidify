// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.android

import android.Manifest
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.bluetooth.*
import android.companion.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import dev.lelonio.square.airpods.runtime.lifecycle.*
import dev.lelonio.square.airpods.runtime.storage.*

class AndroidExitHistoryProvider(private val context: Context) : ExitHistoryProvider {
    override fun query(): ExitHistory {
        if (Build.VERSION.SDK_INT < 30) return ExitHistory.Unavailable
        return try {
            val manager = context.getSystemService(ActivityManager::class.java) ?: return ExitHistory.QueryFailed
            ExitHistory.Available(manager.getHistoricalProcessExitReasons(context.packageName, 0, 0).map {
                val cause = when (it.reason) {
                    ApplicationExitInfo.REASON_USER_REQUESTED -> ExitCause.USER_REQUESTED
                    ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE,
                    ApplicationExitInfo.REASON_ANR, ApplicationExitInfo.REASON_LOW_MEMORY,
                    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> ExitCause.RELIABLE_OTHER
                    else -> ExitCause.UNKNOWN
                }
                OwnProcessExit(ExitKey(it.timestamp, it.pid, it.processName, it.reason), cause)
            })
        } catch (_: Exception) { ExitHistory.QueryFailed }
    }
}

enum class BondFact { BONDED, NONE, BONDING, UNKNOWN }
enum class ProfileConnection { UNRESOLVED, CONNECTED, DISCONNECTED }

/** Fakeable platform facts. A readiness callback belongs only to its subscribing ingress. */
interface BluetoothRuntimeFacts {
    val adapter: BluetoothAdapter?
    fun permitted(): Boolean
    fun device(address: PairAddress): BluetoothDevice? = if (permitted()) adapter?.getRemoteDevice(address.value) else null
    fun bond(address: PairAddress): BondFact
    fun bonded(address: PairAddress) = bond(address) == BondFact.BONDED
    fun connection(address: PairAddress): ProfileConnection
    fun connected(address: PairAddress) = connection(address) == ProfileConnection.CONNECTED
    /** Null means that Android cannot currently report bonds. Keep the last subscription. */
    fun hasBondedAacp(excluded: Set<PairAddress> = emptySet()): Boolean? = false
    /** Null while A2DP is unavailable. */
    fun connectedAudio(): List<ConnectedAudio>? = emptyList()
    fun prepare()
    /** null means request refused/failed; there is no automatic retry. */
    fun whenProfileReady(ready: () -> Unit): AutoCloseable?
    fun audioSettingsIntent(): Intent
}

/** Profile state is queried from Android; broadcast payloads are never admission facts. */
@Suppress("MissingPermission")
class AndroidBluetoothFacts @JvmOverloads constructor(private val context: Context,
    private val releaseProfile: (BluetoothProfile) -> Unit = { proxy ->
        context.getSystemService(BluetoothManager::class.java)?.adapter?.closeProfileProxy(BluetoothProfile.A2DP, proxy)
    },
    private val profileRequest: ((BluetoothProfile.ServiceListener) -> Boolean)? = null,
) : BluetoothRuntimeFacts {
    override val adapter: BluetoothAdapter? get() = context.getSystemService(BluetoothManager::class.java)?.adapter
    @Volatile private var a2dp: BluetoothProfile? = null
    private var requested = false
    private var requestId = 0L
    private val waiting = mutableSetOf<() -> Unit>()
    @Synchronized override fun prepare() { requestProfile() }
    private fun requestProfile(): Boolean {
        if (a2dp != null || requested) return true
        if (!permitted()) return false
        requested = true
        val id = ++requestId
        val accepted = runCatching {
            val listener = object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                    if (profile != BluetoothProfile.A2DP) return
                    val callbacks = synchronized(this@AndroidBluetoothFacts) {
                        if (id != requestId) {
                            runCatching { releaseProfile(proxy) }
                            return
                        }
                        a2dp?.takeUnless { it === proxy }?.let { runCatching { releaseProfile(it) } }
                        a2dp = proxy; requested = false
                        waiting.toList().also { waiting.clear() }
                    }
                    callbacks.forEach { runCatching { it() } }
                }
                override fun onServiceDisconnected(profile: Int) {
                    if (profile != BluetoothProfile.A2DP) return
                    val callbacks = synchronized(this@AndroidBluetoothFacts) {
                        if (id != requestId) return
                        requestId++
                        a2dp?.let { runCatching { releaseProfile(it) } }
                        a2dp = null; requested = false
                        waiting.toList().also { waiting.clear() }
                    }
                    callbacks.forEach { runCatching { it() } } // terminal notification consumes pending ingress; no retry
                }
            }
            profileRequest?.invoke(listener) ?: (adapter?.getProfileProxy(context, listener, BluetoothProfile.A2DP) == true)
        }.getOrDefault(false)
        if (!accepted) { requested = false; waiting.clear() }
        return accepted
    }
    @Synchronized override fun whenProfileReady(ready: () -> Unit): AutoCloseable? {
        if (a2dp != null) { ready(); return AutoCloseable {} }
        waiting.add(ready)
        if (!requestProfile()) { waiting.remove(ready); return null }
        return AutoCloseable { synchronized(this) { waiting.remove(ready) } }
    }
    override fun permitted() = Build.VERSION.SDK_INT < 31 || context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    override fun device(address: PairAddress): BluetoothDevice? = if (permitted()) adapter?.getRemoteDevice(address.value) else null
    /** The manager can still report STATE_ON while the Bluetooth service is gone.
     * Both bond queries then return empty defaults. From API 33 the audio capacity
     * query distinguishes a missing service (-1) from a working adapter. On older
     * releases require a live profile before trusting an empty bond table. */
    private fun BluetoothAdapter.confirmedBonds(): Set<BluetoothDevice>? {
        if (!isEnabled) return null
        val bonds = bondedDevices ?: return null
        if (bonds.isEmpty()) {
            if (Build.VERSION.SDK_INT >= 33) {
                if (maxConnectedAudioDevices < 1) return null
            } else if (a2dp == null) return null
        }
        return bonds.takeIf { isEnabled && permitted() }
    }

    override fun bond(address: PairAddress): BondFact = runCatching {
        val bt = adapter ?: return BondFact.UNKNOWN
        if (!permitted() || !bt.isEnabled) return BondFact.UNKNOWN
        val remote = bt.getRemoteDevice(address.value)
        when (remote.bondState) {
            BluetoothDevice.BOND_BONDED -> BondFact.BONDED
            // getBondState also returns NONE when the Bluetooth service is down.
            // Require a second, successful adapter query before erasing user settings.
            BluetoothDevice.BOND_NONE -> {
                val bonds = bt.confirmedBonds() ?: return BondFact.UNKNOWN
                if (remote !in bonds) BondFact.NONE else BondFact.UNKNOWN
            }
            BluetoothDevice.BOND_BONDING -> BondFact.BONDING
            else -> BondFact.UNKNOWN
        }
    }.getOrDefault(BondFact.UNKNOWN)
    private fun BluetoothDevice.hasAacp() = uuids.orEmpty().any {
        it.toString().equals(dev.lelonio.square.airpods.AirPodsSocket.SERVICE_UUID, ignoreCase = true)
    }
    override fun hasBondedAacp(excluded: Set<PairAddress>): Boolean? = runCatching {
        val bt = adapter ?: return null
        if (!permitted() || !bt.isEnabled) return null
        val bonds = bt.confirmedBonds() ?: return null
        val found = bonds.any { PairAddress(it.address) !in excluded && it.hasAacp() }
        found.takeIf { permitted() && bt.isEnabled }
    }.getOrNull()
    override fun connectedAudio(): List<ConnectedAudio>? {
        if (!permitted()) return emptyList()
        val proxy = a2dp ?: return null
        return runCatching {
            if (adapter?.isEnabled != true) return null
            proxy.connectedDevices.mapNotNull { device ->
                val pair = PairAddress(device.address)
                if (!bonded(pair)) return@mapNotNull null
                ConnectedAudio(pair, device.hasAacp())
            }
        }.getOrNull()
    }
    override fun connection(address: PairAddress): ProfileConnection {
        if (!permitted()) return ProfileConnection.DISCONNECTED
        val proxy = a2dp ?: return ProfileConnection.UNRESOLVED
        return runCatching {
            if (adapter?.isEnabled != true) ProfileConnection.UNRESOLVED
            else if (proxy.connectedDevices.any { it.address.equals(address.value, true) }) ProfileConnection.CONNECTED
            else ProfileConnection.DISCONNECTED
        }.getOrDefault(ProfileConnection.UNRESOLVED)
    }
    /** Public A2DP API has no ordinary connect/disconnect method. Explicit Settings fallback. */
    override fun audioSettingsIntent() = Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)
}

@Suppress("DEPRECATION", "MissingPermission")
class AndroidCompanionRegistry(private val context: Context, private val facts: BluetoothRuntimeFacts) : CompanionRegistryFacade {
    constructor(context: Context, facts: AndroidBluetoothFacts) : this(context, facts as BluetoothRuntimeFacts)
    private val manager get() = context.getSystemService(CompanionDeviceManager::class.java)
    private val requests = mutableMapOf<ObservationRegistration, ObservingDevicePresenceRequest>()
    override fun hasFeature() = context.packageManager.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)
    override fun hasObservePermission() = Build.VERSION.SDK_INT < 31 || context.checkSelfPermission(Manifest.permission.REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE) == PackageManager.PERMISSION_GRANTED
    override fun isBonded(address: PairAddress) = facts.bonded(address)
    override fun ownAssociations(): List<OwnedAssociation> {
        val cdm = manager ?: error("COMPANION_UNAVAILABLE")
        return if (Build.VERSION.SDK_INT >= 33) cdm.myAssociations.mapNotNull { a ->
            a.deviceMacAddress?.toString()?.let { OwnedAssociation(a.id, PairAddress(it), context.packageName) }
        } else cdm.associations.map { OwnedAssociation(null, PairAddress(it), context.packageName) }
    }
    override fun start(registration: ObservationRegistration): Boolean {
        val cdm = manager ?: return false
        if (Build.VERSION.SDK_INT >= 36) {
            val request = ObservingDevicePresenceRequest.Builder().setAssociationId(requireNotNull(registration.association.id)).build()
            requests[registration] = request; cdm.startObservingDevicePresence(request)
        } else if (Build.VERSION.SDK_INT >= 31) cdm.startObservingDevicePresence(registration.association.address.value)
        else return false
        return true
    }
    override fun stop(registration: ObservationRegistration): Boolean {
        // A successful current own-association query can prove system cleanup already occurred.
        val own = ownAssociations()
        if (own.none { it.sameEndpoint(registration.association) }) { requests.remove(registration); return true }
        if (registration.association.packageName != context.packageName) return false
        // Address-based stop must not resolve another ID sharing this address.
        if (registration.kind != ObservationKind.REQUEST_ID_36 &&
            own.count { it.packageName == context.packageName && it.address == registration.association.address } != 1) return false
        val cdm = manager ?: return false
        if (Build.VERSION.SDK_INT >= 36) {
            cdm.stopObservingDevicePresence(requests[registration] ?: ObservingDevicePresenceRequest.Builder().setAssociationId(requireNotNull(registration.association.id)).build()); requests.remove(registration)
        } else if (Build.VERSION.SDK_INT >= 31) cdm.stopObservingDevicePresence(registration.association.address.value)
        return true
    }
    override fun disassociate(association: OwnedAssociation): Boolean {
        if (association.packageName != context.packageName) return false
        val current = ownAssociations()
        if (current.none { it.sameEndpoint(association) }) return current.none {
            it.packageName == association.packageName && (it.id == association.id || it.address == association.address)
        } // mismatch is not confirmed absence; never remove a replacement
        val cdm = manager ?: return false
        if (Build.VERSION.SDK_INT >= 33) cdm.disassociate(requireNotNull(association.id)) else cdm.disassociate(association.address.value)
        return true
    }
    /** UI launches callback's IntentSender; association completion must be re-read, never inferred. */
    fun associate(address: PairAddress, callback: CompanionDeviceManager.Callback, handler: android.os.Handler) {
        require(hasFeature() && facts.bonded(address))
        val filter = BluetoothDeviceFilter.Builder().setAddress(address.value).build()
        requireNotNull(manager).associate(AssociationRequest.Builder().addDeviceFilter(filter).setSingleDevice(true).build(), callback, handler)
    }
}

/** Stable lifetime identity is shared across callback sources, never derived from callback IDs. */
class ConnectionLifetimes {
    private var next = 0L
    private data class Link(val id: String, val ordinal: Long, var admittedFromA2dp: Boolean = false)
    private val active = mutableMapOf<PairAddress, Link>()
    @Synchronized fun observe(address: PairAddress, connected: Boolean): String? {
        if (!connected) { active.remove(address); return null }
        return active.getOrPut(address) { val ordinal = Math.addExact(next, 1L); next = ordinal; Link("link-$ordinal", ordinal) }.id
    }
    // Both receivers can deliver CONNECTED for the same link. Remember an admission
    // through either one past socket failure, until the profile leaves CONNECTED.
    @Synchronized internal fun admittedFromA2dp(address: PairAddress) = active[address]?.admittedFromA2dp == true
    @Synchronized internal fun setAdmittedFromA2dp(address: PairAddress, admitted: Boolean) {
        active[address]?.admittedFromA2dp = admitted
    }
    /** Issued by this process for the currently observed real connection, never by a callback. */
    @Synchronized fun ordinal(address: PairAddress): Long? = active[address]?.ordinal
}
