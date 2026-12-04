// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import dev.lelonio.square.data.RemoteConnect
import dev.lelonio.square.nativecore.NativeBridge
import dev.lelonio.square.playback.soloist.Soloist
import dev.lelonio.square.playback.soloist.SoloistFallback
import dev.lelonio.square.playback.soloist.SoloistPlayer
import dev.lelonio.square.playback.soloist.SoloistQueueSender
import dev.lelonio.square.playback.soloist.SoloistRenewalWorker
import dev.lelonio.square.playback.soloist.SoloistDeviceSighting
import dev.lelonio.square.playback.soloist.SoloistMessages
import dev.lelonio.square.playback.soloist.SoloistTakeover
import dev.lelonio.square.playback.soloist.SoloistSwitch
import dev.lelonio.square.playback.soloist.TrackKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The playback service's side of Soloist (S4): when it plays, starting and
 * stopping it, and the handover from librespot.
 *
 * Nothing here blocks the main thread: Soloist's engine starts, stops and
 * reads its key from the vault on [io]; the service reads only [playsNow], a
 * cached answer kept up to date in the background.
 */
@UnstableApi
class SoloistLink(
    private val context: Context,
    private val isDownloaded: (String) -> Boolean,
    private val offline: () -> Boolean,
) {
    val soloist = Soloist.get(context)
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _playsNow = MutableStateFlow(false)

    /** Whether Soloist is the player now (chosen, ready, signed in, online): the service's question. */
    val playsNow: StateFlow<Boolean> = _playsNow.asStateFlow()

    /**
     * What the player screen reads (S6): Soloist is the session's player, so
     * no effect applies (speed, pitch, reverb, karaoke, crossfade) and their
     * controls are hidden or off, with a word why.
     */
    val front: StateFlow<Boolean> get() = SoloistFront.active

    /** The account check from the app account's Connect devices (S5, Square's #261). */
    private val sighting = SoloistDeviceSighting(now = System::currentTimeMillis)
    private var devicesWatch: Job? = null

    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var watch: Job? = null
    private var switchWatch: Job? = null
    private var handover: Job? = null

    /** Connect's play, through librespot's session, to Soloist's device; false while that device is not known. */
    val sender = SoloistQueueSender { request ->
        val device = soloist.engine.status.value.deviceId ?: return@SoloistQueueSender false
        runCatching { NativeBridge.remoteCommand(device, SoloistMessages.connectPlay(request)) }.isSuccess
    }

    fun start(manifestUrl: String) {
        // The app's loudness normalisation is librespot's, always on (native
        // engine.rs): Soloist follows it (Alessio, 4/12). It costs the
        // bit-perfect path; see S4-S5.md.
        soloist.settings.normalize = true
        soloist.settings.manifestUrl = manifestUrl
        soloist.appUsername = { runCatching { NativeBridge.username() }.getOrNull()?.takeIf { it.isNotBlank() } }
        watch = io.launch {
            soloist.engine.status.collect { refresh() }
        }
        // Soloist signed in to the app's account is one of its devices: seen there, the
        // same account; not seen for a while, another one (then librespot plays).
        devicesWatch = io.launch {
            RemoteConnect.devices.collect { devices ->
                sighting.onDevices(devices.map { it.id })?.let { seen -> soloist.engine.onAppDevices(seen) }
            }
        }
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = onNetwork()
            override fun onLost(network: Network) = onNetwork()
        }.also { callback -> runCatching { connectivity?.registerDefaultNetworkCallback(callback) } }
        io.launch {
            if (SoloistSwitch.current.wanted && !SoloistSwitch.current.remoteOff) SoloistRenewalWorker.schedule(context)
            ensureRunning()
        }
        // The Lab's switch (the listener's, or the developer's from afar):
        // Soloist starts as soon as it is wanted, and the player follows.
        switchWatch = io.launch {
            SoloistSwitch.state.drop(1).collect { ensureRunning() }
        }
    }

    fun release() {
        networkCallback?.let { callback ->
            runCatching { context.getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(callback) }
        }
        networkCallback = null
        watch?.cancel()
        switchWatch?.cancel()
        devicesWatch?.cancel()
        RemoteConnect.setSoloistDevice(null)
        handover?.cancel()
        io.cancel()
    }

    private fun onNetwork() {
        io.launch {
            soloist.engine.checkQuality()
            refresh()
        }
    }

    /** Starts Soloist in the background when it should run and does not. Never on the main thread. */
    fun ensureRunning() {
        io.launch {
            val engine = soloist.engine
            if (!engine.status.value.running && SoloistFallback.shouldRun(engine.facts(), engine.status.value.pairing)) engine.start()
            refresh()
        }
    }

    /** The last decision, worked out in the background (reading it on the main thread would read the vault). */
    @Volatile
    private var decision: dev.lelonio.square.playback.soloist.EngineDecision? = null

    private fun refresh() {
        val engine = soloist.engine
        val now = runCatching { engine.decision() }.getOrNull()
        decision = now
        val status = engine.status.value
        val plays = now?.soloist == true && status.loggedIn
        _playsNow.value = plays
        // The phone shows once in the account's devices: as Soloist (S5's HIDE_DEVICE), and
        // while pairing too, so the only phone the Spotify app offers is the one to choose
        // (the lesson of Square's #261).
        NativeBridge.setConnectHidden(plays || status.pairing)
        // And the app knows that device for this phone's own (S5): the pickers, the output
        // switcher and the watch list it as the phone, a transfer to it is the phone taking
        // the music, and its playing is not "elsewhere".
        RemoteConnect.setSoloistDevice(if (plays) status.deviceId else null)
        sighting.onSoloist(status.deviceId, status.loggedIn)
    }

    /**
     * Where "play it on this phone" goes for [uri] (the app's picker, the output
     * switcher, the watch's «move to phone»): Soloist's Connect id when Soloist
     * plays here and would play this song, else null (librespot takes it, as
     * before). S5.
     */
    fun handbackDevice(uri: String?): String? =
        soloist.engine.status.value.deviceId?.takeIf { wantsSoloist(uri) && RemoteConnect.isSoloist(it) }

    /** Which player a queue starting at [uri] goes to: Soloist, unless the song is a download, a local file, or the phone is offline. */
    fun wantsSoloist(uri: String?): Boolean {
        if (!_playsNow.value || uri == null) return false
        val kind = when {
            dev.lelonio.square.data.LocalLibrary.isLocal(uri) -> TrackKind.LOCAL_FILE
            isDownloaded(uri) -> TrackKind.DOWNLOADED
            else -> TrackKind.STREAM
        }
        if (offline()) return false
        val now = decision ?: return false
        return SoloistFallback.forTrack(now, kind).soloist
    }

    /**
     * A new session player for Soloist. The AirPods bridge follows Soloist's
     * own AudioTrack through an [AirPodsExoOutput] bound to it, as for the
     * local player: its route and its pauses (taking an earbud out) are the
     * output that really plays.
     */
    fun newPlayer(looper: Looper): SoloistPlayer {
        val player = SoloistPlayer(looper, soloist.engine, soloist.audioBridge, sender)
        val output = AirPodsExoOutput()
        AirPodsExoOutputs.bind(player, output)
        soloist.audioBridge.watchTrack(object : dev.lelonio.square.playback.soloist.SoloistOutput.TrackWatcher {
            override fun created(track: android.media.AudioTrack) = output.trackCreated(track)
            override fun played() = output.played()
            override fun paused() = output.paused()
            override fun reset() = output.reset()
        })
        return player
    }

    /**
     * Soloist is now the session's player, librespot parked behind it.
     * librespot reports no listen from now on (Soloist reports its own), and
     * the song it plays goes on until Soloist is heard (keep sounding), then
     * fades out and pauses: no silence between the two.
     */
    fun onSoloistFront(parked: LibrespotPlayer?, fadeOutParked: (() -> Unit) -> Unit) {
        SoloistFront.active.value = true
        NativeBridge.setSoloistOwns(true)
        handover?.cancel()
        if (parked == null) return
        NativeBridge.setKeepSounding(true)
        handover = io.launch {
            withTimeoutOrNull(HANDOVER_MS) { soloist.audioBridge.state.first { it.playing } }
            launch(Dispatchers.Main) {
                fadeOutParked {
                    runCatching { parked.playWhenReady = false }
                    NativeBridge.setKeepSounding(false)
                }
            }
            // Never left set: with it, every song's end is swallowed.
            delay(FADE_MS + 1_000)
            NativeBridge.setKeepSounding(false)
        }
    }

    /** librespot (or a local file) is the session's player again. */
    fun onSoloistLeft() {
        SoloistFront.active.value = false
        handover?.cancel()
        NativeBridge.setKeepSounding(false)
        NativeBridge.setSoloistOwns(false)
        io.launch { runCatching { soloist.engine.send(SoloistMessages.pause()) } }
    }

    companion object {
        /**
         * A queue already playing on librespot when Soloist becomes ready: it
         * waits for the next queue (Square's way) until Alessio chooses; set
         * [SoloistTakeover.AT_ONCE] to move it where it is. See S4-S5.md.
         */
        val TAKEOVER = SoloistTakeover.NEXT_QUEUE

        /** How long librespot goes on at most while Soloist starts. */
        const val HANDOVER_MS = 8_000L
        const val FADE_MS = 400L
    }
}
