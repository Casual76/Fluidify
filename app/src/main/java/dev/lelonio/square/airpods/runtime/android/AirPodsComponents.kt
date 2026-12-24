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
import dev.lelonio.square.airpods.protocol.propertyEffective
import dev.lelonio.square.airpods.runtime.lifecycle.ConnectionAdmission
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** A delayed worker, notification or onDestroy belongs to exactly one reservation. */
internal class ControlServiceBinding(
    val owner: AirPodsAndroidController,
    val ticket: ConnectionAdmission,
    val lease: AirPodsTransportOwnership.Lease,
) {
    // A generation alone could be reused by the next process.
    private val id = java.util.UUID.randomUUID().toString()
    val startAction = "dev.lelonio.square.airpods.START.$id"
    val stopAction = "dev.lelonio.square.airpods.STOP.$id"
}

/**
 * The one line of the notification: what the page says of the same session (`connectionSummary`), as
 * far as a running service can be in it. Before the channel has been tried it is on its way.
 */
internal fun notificationLine(stage: AacpStage, recovery: ControlChannelRecovery, audioMoved: Boolean = false): Int = when {
    recovery == ControlChannelRecovery.WAITING -> R.string.airpods_ui_aacp_error
    recovery == ControlChannelRecovery.RECONNECTING -> R.string.airpods_feature_connecting
    stage == AacpStage.ERROR -> R.string.airpods_ui_aacp_error
    // Why the music stopped by itself, for whoever is not on the page.
    stage == AacpStage.SUBSCRIBED && audioMoved -> R.string.airpods_audio_moved_other_device
    stage == AacpStage.SUBSCRIBED -> R.string.airpods_feature_connected
    else -> R.string.airpods_feature_connecting
}

/** Not exported. No intent extra grants acquisition; only the process gate reservation does. */
class AirPodsControlService : Service() {
    @Volatile private var binding: ControlServiceBinding? = null
    @Volatile private var latestStart = 0
    private var destroyed = false
    override fun onBind(intent: Intent?) = null
    private val workers = CoroutineScope(SupervisorJob() + Dispatchers.IO + dev.lelonio.square.loggedFailures("AirPodsControl"))

    /**
     * Keeps the line of the notification true to the session: it is put up before the controls channel
     * opens, and the channel can be lost and taken back while the service stays.
     */
    private fun follow(owner: AirPodsAndroidController, session: ControlServiceBinding) {
        synchronized(this) { if (destroyed || followed === session) return; followed = session; following?.cancel() }
        following = workers.launch {
            combine(owner.state, owner.runtime) { state, runtime ->
                notificationLine(state.stage, runtime.controlRecovery, state.audioMovedElsewhere != null)
            }
                .distinctUntilChanged().collect { line ->
                    withContext(Dispatchers.Main.immediate) {
                        // On main, where the service is also taken down: put up again after that, it would stay for good.
                        if (line != shownLine && !destroyed && binding === session && owner.ownsService(this@AirPodsControlService, session)) {
                            runCatching { promote(owner, line) }
                        }
                    }
                }
        }
    }
    private var followed: ControlServiceBinding? = null
    @Volatile private var following: Job? = null
    private var shownLine = 0

    private fun promote(owner: AirPodsAndroidController?, line: Int = owner.let {
        if (it == null) R.string.airpods_feature_connecting else it.state.value.let { state ->
            notificationLine(state.stage, it.runtime.value.controlRecovery, state.audioMovedElsewhere != null)
        }
    }) {
        shownLine = line
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.airpods_feature_title), NotificationManager.IMPORTANCE_LOW))
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_airpods_service).setContentTitle(getString(R.string.airpods_feature_title))
            // The state, never the button's words: closed, the notification shows only this line, and
            // «Stop the controls» written on it is tapped in vain. A tap on the body opens the page.
            .setContentText(getString(if (owner?.isFunctionalTest == true) R.string.airpods_functional_test_notification else line))
            .setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(this, NOTIFICATION,
                Intent(this, dev.lelonio.square.ui.MainActivity::class.java).setAction(ACTION_OPEN_PAGE),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setOngoing(true)
        binding?.stopAction?.let { action ->
            val stop = PendingIntent.getService(this, 0, Intent(this, AirPodsControlService::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            notification.addAction(Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.airpods_feature_stop), stop).build())
        }
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION, notification.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        else startForeground(NOTIFICATION, notification.build())
    }

    @Synchronized internal fun bind(owner: AirPodsAndroidController, action: String? = null): ControlServiceBinding? {
        if (destroyed) return null
        return owner.bindService(this, action)?.also { binding = it }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStart = startId
        val reserved = AirPodsServiceOwnerRegistry.resolve()
        val restore = intent == null && reserved == null && binding == null
        val owner = reserved ?: if (restore) AirPodsAndroidRuntime.get() else null
        // Publish the service under the controller lock BEFORE posting any IO. No
        // store, profile or Bluetooth calls on main. A stale Intent grants nothing.
        val command = intent?.action
        val bound = reserved?.let { bind(it, command) }
        val stop = command?.startsWith(ACTION_STOP) == true
        // The session may be closing, or already gone with its service. The tap still counts.
        val stopped = stop && (binding?.owner ?: reserved ?: AirPodsAndroidRuntime.get())?.stopFromNotification(command) == true
        try { promote(owner) } catch (_: Exception) {
            if (!stop && bound != null) bound.owner.foregroundDenied(bound.ticket)
            finishFromOwner(startId)
            return START_NOT_STICKY
        }
        if (stopped && bound != null) return START_NOT_STICKY // retiring its owner finishes it
        if (owner == null || (!restore && bound == null)) {
            // A stale notification must not stop an already running replacement.
            if (binding != null && reserved?.ownsService(this, binding) == true) return START_STICKY
            finishFromOwner(startId)
            return START_NOT_STICKY
        }
        if (bound != null) follow(owner, bound)
        workers.launch {
            var current = bound
            try {
                if (restore) {
                    owner.discover(fromSystem = true, sticky = this@AirPodsControlService)
                    current = binding
                    current?.let { promote(owner); follow(owner, it) }
                }
                val session = current
                if (session == null || !owner.attach(this@AirPodsControlService, session)) {
                    session?.let { owner.foregroundDenied(it.ticket) }
                    finishFromOwner(startId)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current?.let { owner.foregroundDenied(it.ticket) }
                finishFromOwner(startId)
            }
        }
        return START_STICKY
    }

    /** The notification tells the wait: the channel failed, the music goes on, an attempt is due. */
    internal fun showWaiting(owner: AirPodsAndroidController) {
        Handler(Looper.getMainLooper()).post { if (!destroyed) runCatching { promote(owner) } }
    }

    /** The owner has reserved a new session on this same service, which never left the foreground. */
    internal fun attachAgain(owner: AirPodsAndroidController) {
        val session = synchronized(this) { binding } ?: return
        val startId = latestStart
        workers.launch {
            try {
                promote(owner); follow(owner, session)
                if (!owner.attach(this@AirPodsControlService, session)) {
                    owner.foregroundDenied(session.ticket)
                    finishFromOwner(startId)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                owner.foregroundDenied(session.ticket)
                finishFromOwner(startId)
            }
        }
    }

    internal fun finishFromOwner(startId: Int = latestStart) {
        Handler(Looper.getMainLooper()).post {
            if (startId == latestStart && stopSelfResult(startId)) stopForeground(STOP_FOREGROUND_REMOVE)
        }
    }

    override fun onDestroy() {
        val ended = synchronized(this) { destroyed = true; binding.also { binding = null } }
        workers.cancel()
        ended?.let {
            AirPodsServiceOwnerRegistry.serviceEnded(it.owner, it.lease)
            it.owner.serviceDestroyed(this, it)
        }
        super.onDestroy()
    }
    companion object {
        /** The body of the notification: MainActivity opens the AirPods page on it. */
        internal const val ACTION_OPEN_PAGE = "dev.pampa.fluidify.AIRPODS_PAGE"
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

/** The tile says the mode in use: it goes round all of them, and «ANC / Transparency» named two (F-26). */
internal fun tileModeLabel(mode: ListeningMode?): Int = when (mode) {
    ListeningMode.OFF -> R.string.airpods_feature_mode_off
    ListeningMode.ANC -> R.string.airpods_feature_mode_anc
    ListeningMode.TRANSPARENCY -> R.string.airpods_feature_mode_transparency
    ListeningMode.ADAPTIVE -> R.string.airpods_feature_mode_adaptive
    null -> R.string.airpods_tile_cycle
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
                if (Build.VERSION.SDK_INT >= 29) subtitle = getString(if (state == Tile.STATE_ACTIVE) tileModeLabel(shownMode()) else R.string.airpods_tile_unavailable)
                label = if (AirPodsIngressResolver.selection.value?.current?.invoke() == true) "TEST / NV AirPods" else getString(R.string.airpods_feature_title); updateTile()
            }
            tile != null
        },
        // The mode too: it is what the tile says, and a tap changes it.
        presentationIdentity = { AirPodsIngressResolver.selection.value?.takeIf { it.current() } ?: shownMode() },
        reads = Dispatchers.IO,
    )
    /** What the AirPods are doing now, as last reported. */
    private fun shownMode(): ListeningMode? =
        (AirPodsIngressResolver.resolve()?.state?.value?.propertyEffective(CommandProperty.MODE)?.value as? PropertyValue.Number)
            ?.let { mode -> ListeningMode.entries.firstOrNull { it.wire == mode.value } }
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
        owner.cycleTileFromMain(availability::refresh)
    }
}
