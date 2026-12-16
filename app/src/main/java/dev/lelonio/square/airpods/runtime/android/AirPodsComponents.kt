// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.android

import android.app.*
import android.companion.*
import android.content.*
import android.content.pm.ServiceInfo
import android.os.*
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import dev.lelonio.square.R
import dev.lelonio.square.airpods.*
import dev.lelonio.square.airpods.protocol.PropertyValue
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Not exported. No intent extra grants acquisition; only the process gate reservation does. */
class AirPodsControlService : Service() {
    private var attachedStopAction: String? = null
    private var attachedOwner: AirPodsAndroidController? = null
    override fun onBind(intent: Intent?) = null
    private val workers = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun promote(owner: AirPodsAndroidController?) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.airpods_feature_title), NotificationManager.IMPORTANCE_LOW))
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_airpods_service).setContentTitle(getString(R.string.airpods_feature_title))
            .setContentText(getString(if (owner?.isFunctionalTest == true) R.string.airpods_functional_test_notification else R.string.airpods_feature_stop))
            .setOngoing(true)
        attachedStopAction?.let { action ->
            val stop = PendingIntent.getService(this, 0, Intent(this, AirPodsControlService::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            notification.addAction(Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.airpods_feature_stop), stop).build())
        }
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION, notification.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        else startForeground(NOTIFICATION, notification.build())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val reserved = attachedOwner ?: AirPodsServiceOwnerRegistry.resolve()
        val restore = intent == null && reserved == null
        val owner = reserved ?: if (restore) AirPodsAndroidRuntime.get() else null
        if (reserved != null && attachedOwner == null) {
            attachedOwner = reserved
            attachedStopAction = reserved.serviceStopAction
        }
        // Even a revoked reservation must promptly fulfil startForegroundService's contract.
        // The temporary notification carries no command until a lease has been obtained.
        try { promote(owner) } catch (_: Exception) {
            if (owner != null) owner.admittedTicket()?.let(owner::foregroundDenied)
            finishFromOwner()
            return START_NOT_STICKY
        }
        if (intent?.action?.startsWith(ACTION_STOP) == true) {
            if (owner == null || intent.action != owner.serviceStopAction) {
                if (reserved == null) finishFromOwner()
                return START_NOT_STICKY
            }
            CoroutineScope(Dispatchers.IO).launch { owner.stopControls() }
            finishFromOwner()
            return START_NOT_STICKY
        }
        if (owner == null || (!restore && owner.admittedTicket() == null)) {
            finishFromOwner()
            return START_NOT_STICKY
        }
        workers.launch {
            try {
                if (restore) {
                    // A process death lost the entire reservation. Repeat discovery using
                    // durable consent and current Android facts, with no second service start.
                    owner.discover(fromSystem = true, sticky = true)
                    if (AirPodsServiceOwnerRegistry.resolve() !== owner || owner.admittedTicket() == null) {
                        finishFromOwner()
                        return@launch
                    }
                    attachedOwner = owner
                    attachedStopAction = owner.serviceStopAction
                    promote(owner)
                }
                if (!owner.attach(this@AirPodsControlService)) finishFromOwner()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                owner.admittedTicket()?.let(owner::foregroundDenied)
                finishFromOwner()
            }
        }
        return START_STICKY
    }
    internal fun finishFromOwner() { Handler(Looper.getMainLooper()).post { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() } }
    override fun onDestroy() {
        workers.cancel()
        // Notify only the owner whose lease was attached to this service.
        attachedOwner?.let { owner ->
            AirPodsServiceOwnerRegistry.serviceEnded(owner, attachedStopAction); owner.serviceDestroyed(this)
        }
        super.onDestroy()
    }
    companion object {
        private const val CHANNEL = "airpods_controls"
        private const val NOTIFICATION = 7421
        private const val ACTION_STOP = "dev.lelonio.square.airpods.STOP."
    }
}

/** Framework-only ingress, protected by BIND_COMPANION_DEVICE_SERVICE. The manifest's
 * airpods_companion_service_enabled is false until values-v31 enables this API31 component. */
@RequiresApi(31)
@Suppress("DEPRECATION")
class AirPodsCompanionService : CompanionDeviceService() {
    private fun presence(address: String?, associationId: Int?) {
        AirPodsAndroidRuntime.get()?.presence(address, associationId)
    }
    override fun onDeviceAppeared(address: String) { presence(address, null) }
    override fun onDeviceDisappeared(address: String) { presence(address, null) }
    // These overloads are dispatched by the framework only from their respective API levels.
    @RequiresApi(33)
    override fun onDeviceAppeared(associationInfo: AssociationInfo) { presence(associationInfo.deviceMacAddress?.toString(), associationInfo.id) }
    @RequiresApi(33)
    override fun onDeviceDisappeared(associationInfo: AssociationInfo) { presence(associationInfo.deviceMacAddress?.toString(), associationInfo.id) }
    @RequiresApi(36)
    override fun onDevicePresenceEvent(event: DevicePresenceEvent) { presence(null, event.associationId) }
}

/** Listening is inert. Click only writes on an existing admitted session, never clears suppress. */
@OptIn(ExperimentalCoroutinesApi::class)
class AirPodsQuickSettingsTile : TileService() {
    private val availability = TileAvailabilityObservation(
        resolve = { TileAvailabilitySource(
            AirPodsIngressResolver.selection.flatMapLatest { entry ->
                val owners = listOfNotNull(entry?.owner, AirPodsAndroidRuntime.get()).distinct()
                if (owners.isEmpty()) flowOf(Unit)
                else merge(*owners.flatMap { owner -> listOf(owner.state.map { Unit }, owner.runtime.map { Unit }) }.toTypedArray())
            },
            { AirPodsIngressResolver.resolve()?.let { it.tileUnavailableReason() == null } == true },
        ) },
        present = { available ->
            val tile = qsTile
            tile?.apply {
                state = if (available) Tile.STATE_ACTIVE else Tile.STATE_UNAVAILABLE
                if (Build.VERSION.SDK_INT >= 29) subtitle = getString(if (state == Tile.STATE_ACTIVE) R.string.airpods_tile_cycle else R.string.airpods_tile_unavailable)
                label = if (AirPodsIngressResolver.selection.value?.current?.invoke() == true) "TEST / NV AirPods" else getString(R.string.airpods_feature_title); updateTile()
            }
            tile != null
        },
        presentationIdentity = { AirPodsIngressResolver.selection.value?.takeIf { it.current() } },
    )
    override fun onStartListening() { availability.start() }
    override fun onStopListening() {
        availability.stop()
        super.onStopListening()
    }
    override fun onDestroy() {
        availability.destroy()
        super.onDestroy()
    }
    override fun onClick() {
        val owner = AirPodsIngressResolver.resolve() ?: return
        owner.cycleTile()
        availability.refresh()
    }
}
