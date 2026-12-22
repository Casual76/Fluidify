// SPDX-License-Identifier: GPL-3.0-or-later
// The playback service's side of Soloist. Square's PlaybackService (at
// 62633757) gives the ideas: librespot kept and parked behind Soloist, the
// song going on until Soloist is heard (498ad164, d9e9ae8e), HIDE_DEVICE
// (d9e9ae8e), a late pause on leaving (its SoloistPlayer ~1565). Written
// again around Fluidify's service, with the review of S4–S5 applied.
package dev.lelonio.square.playback

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Looper
import android.os.Handler
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dev.lelonio.square.data.RemoteConnect
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.nativecore.NativeBridge
import dev.lelonio.square.playback.soloist.EngineDecision
import dev.lelonio.square.playback.soloist.DownloadNetwork
import dev.lelonio.square.playback.soloist.downloadNetworkOf
import dev.lelonio.square.playback.soloist.Soloist
import dev.lelonio.square.playback.soloist.SoloistDeviceSighting
import dev.lelonio.square.playback.soloist.SoloistFallback
import dev.lelonio.square.playback.soloist.SoloistFocus
import dev.lelonio.square.playback.soloist.SoloistGate
import dev.lelonio.square.playback.soloist.SoloistMessages
import dev.lelonio.square.playback.soloist.SoloistPlayRequest
import dev.lelonio.square.playback.soloist.SoloistPlayer
import dev.lelonio.square.playback.soloist.SoloistPlaysGrace
import dev.lelonio.square.playback.soloist.SoloistQueueSender
import dev.lelonio.square.playback.soloist.SoloistRenewalWorker
import dev.lelonio.square.playback.soloist.SoloistRuntime
import dev.lelonio.square.playback.soloist.SoloistSwitch
import dev.lelonio.square.playback.soloist.SoloistTakeover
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// NativeBridge.remoteCommand uses librespot-core's HttpClientError::StatusCode.
// Other numbers in a transport error (a duration, a port) aren't HTTP responses.
private val responseStatus = Regex("""\bResponse status code:\s*([45]\d\d)\b""")

internal fun soloistCommandFailure(failure: Throwable): String =
    responseStatus.find(failure.message.orEmpty())?.groupValues?.get(1) ?: failure.javaClass.simpleName

/**
 * The playback service's side of Soloist (S4–S5): when it plays, starting and
 * stopping it, the handover from librespot, and this phone as Soloist's
 * Connect device.
 *
 * **Nothing for those who do not use it**: until Soloist is switched on (on a
 * build that carries it) this only watches the switch; no engine, no vault,
 * no files, no network watch ([SoloistGate]).
 *
 * Nothing here blocks the main thread: Soloist's engine starts, stops and
 * reads its key from the vault on [io]; the service reads only [playsNow], a
 * cached answer kept up to date in the background.
 */
/**
 * Soloist's ask for the audio focus, as librespot's (LibrespotPlayer ~2277):
 * the listener's play ([takeBack]) asks Android again for a focus suspended
 * for a while; an echo (Soloist's own word that it plays) does not take it
 * back, and is refused while the focus is suspended, so Soloist pauses again
 * instead of talking over a call, navigation or the Wrapped stories (INT-3).
 */
internal fun soloistFocusRequest(focus: AudioFocusController, takeBack: Boolean): Boolean =
    focus.requestFocus(takeBack = takeBack) && (takeBack || !focus.isPlaybackSuppressed)

@UnstableApi
class SoloistLink(
    private val context: Context,
    private val isDownloaded: (String) -> Boolean,
    private val offline: () -> Boolean,
    private val accountConfirmed: () -> Boolean = { Soloist.get(context).engine.accountConfirmed() },
    /** Whether another device has the account's music, neither librespot here nor Soloist (its id). */
    internal val anotherDevice: (String?) -> Boolean = RemoteConnect::anotherDeviceNow,
    private val elsewherePlays: () -> Boolean = { NativeBridge.playbackElsewherePlays },
) {
    /** The same, and music is coming out of it, or it cannot be known: the only one this phone gives way to (C-5). */
    internal fun anotherDevicePlays(localDevice: String?): Boolean =
        anotherDevice(localDevice) && runCatching { elsewherePlays() }.getOrDefault(true)

    val soloist: Soloist by lazy { Soloist.get(context) }
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _playsNow = MutableStateFlow(false)

    /** Whether Soloist is the player now (chosen, ready, signed in, online): the service's question. */
    val playsNow: StateFlow<Boolean> = _playsNow.asStateFlow()
    internal var onFocusChanged: () -> Unit = {}
    internal var onPlayFailed: (SoloistPlayer) -> Unit = {}
    internal val retiredPlays = dev.lelonio.square.playback.soloist.RetiredSoloistPlays()
    private val warmup = SoloistWarmup()
    internal var onRouteChanged: () -> Unit = {}
    // null only until the first observation. Start a local copy immediately
    // in the meantime, without pinning it for the rest of the track.
    @Volatile private var downloadNetwork: DownloadNetwork? = null

    // Read Android off the playback thread. Query the current default, since
    // onLost can refer to an old network that was already replaced.
    @Synchronized
    private fun updateDownloadNetwork() {
        val next = downloadNetworkOf(context)
        if (next != downloadNetwork) {
            downloadNetwork = next
            onRouteChanged()
        }
    }

    /** Android says a network works. Not asked yet is no reason to think there is none. */
    val networkPresent: Boolean get() = downloadNetwork?.validated != false

    /** The network as last seen: another one, even with no moment without any in between, is a phone on its way out. */
    internal val networkNow: DownloadNetwork? get() = downloadNetwork

    /** Soloist runs at another quality than this network's: the next song waits for it to start again. */
    val qualityWaits: Boolean get() = networkPresent && soloist.engine.qualityWaits

    /**
     * What the player screen reads (S6): Soloist is the session's player, so
     * no effect applies (speed, pitch, reverb, karaoke, crossfade) and their
     * controls are hidden or off, with a word why.
     */
    val front: StateFlow<Boolean> get() = SoloistFront.active

    /** Soloist's work has started in this service (it was switched on). */
    @Volatile
    private var active = false

    /** The account check from the app account's Connect devices (S5, Square's #261). */
    private val sighting = SoloistDeviceSighting(now = System::currentTimeMillis)
    private val grace = SoloistPlaysGrace(now = System::currentTimeMillis)

    private val accounts get() = (context.applicationContext as dev.lelonio.square.SquareApplication).accountLocalData
    private val jobs = mutableListOf<Job>()
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var handover: Job? = null
    private var handoverListener: Pair<Player, Player.Listener>? = null
    @Volatile private var handoverGeneration = 0L
    @Volatile private var playerGeneration = 0L

    val audioWriteRevision: Long get() = soloist.audioBridge.audioWriteRevision

    /**
     * Connect's play and queue edits, through librespot's session and the
     * app's network policy (offline, the account's session), to Soloist's
     * device; false while that device is not known or the network is not
     * allowed.
     */
    val sender = object : SoloistQueueSender {
        override fun linkInternalTrack() = soloist.engine.linkInternalTrack(SoloistQueueProbe.linkTrack)

        override fun play(request: SoloistPlayRequest): Boolean =
            playFailure(request, null) { true } == null

        override fun playFailure(request: SoloistPlayRequest, expectedDevice: String?, current: (Boolean) -> Boolean): String? =
            failureOf(expectedDevice, { current(false) }) { device ->
                val body = soloist.engine.connectPlay(request)
                // Building a long page can take time after network admission.
                check(current(true))
                NativeBridge.remoteCommand(device, body)
            }

        override fun queueForEdit() = NativeBridge.queueForEdit()

        override suspend fun songs(uris: List<String>) =
            dev.lelonio.square.data.Catalog.tracks(uris).map { it.toQueueItem() }

        override fun replaceQueue(device: String, body: String): Boolean =
            command { current ->
                check(device == current)
                NativeBridge.remoteCommand(device, body)
            }

        override fun edit(op: String, uid: String, before: String?): Boolean =
            command { device -> NativeBridge.remoteQueueEdit(device, op, uid, before.orEmpty()) }

        // S7: Smart Shuffle's set_options, and whatever else goes to Soloist's device as is.
        override fun command(body: String): Boolean =
            command { device -> NativeBridge.remoteCommand(device, body) }

        @Volatile private var refusal: String? = null
        override fun refusal() = refusal

        private fun command(block: (String) -> Any?): Boolean {
            val reason = failureOf(block = block)
            refusal = reason
            return reason == null
        }

        private fun failureOf(expectedDevice: String? = null, current: () -> Boolean = { true },
                              block: (String) -> Any?): String? {
            val access = accounts.captureOnline() ?: return "offline"
            val engine = soloist.engine
            val device = engine.status.value.deviceId ?: return "no device"
            if (expectedDevice != null && expectedDevice != device) return "device changed"
            return runCatching {
                SpotifyNetworkPolicy.capture().dispatchWithAdmission({ admit -> accounts.use(access) {
                    check(engine.accountConfirmed() && engine.status.value.deviceId == device && current())
                    admit()
                } }, requireNativeScope = true) { block(device) }
            }.exceptionOrNull()?.let(::soloistCommandFailure)
        }
    }

    fun start() {
        // The flags are the process's: whatever a service before this one left set is undone.
        SoloistProcessFlags.reset()
        // The Lab's switch (the listener's, or the developer's from afar): the work starts when
        // Soloist is switched on, and Soloist starts as soon as it may; the player follows.
        jobs += io.launch {
            SoloistSwitch.state.collect { choice ->
                if (SoloistGate.activates(choice, SoloistRuntime.packaged)) activate()
                if (active) ensureRunningNow()
            }
        }
    }

    private fun activate() {
        if (active) return
        active = true
        jobs += io.launch { soloist.settings.downloads.collect { onRouteChanged() } }
        jobs += io.launch {
            (context.applicationContext as dev.lelonio.square.SquareApplication).downloads.files.collect { onRouteChanged() }
        }
        // The lights that follow the music read Soloist's samples as they go out, never
        // changing them (S6): the same analyser as for librespot and the phone's files.
        soloist.audioBridge.pcm = dev.lelonio.square.playback.soloist.SoloistPcmTap { data, length, rate, channels, float, queuedMs ->
            if (AudioReactive.isEnabled) {
                AudioReactive.capture(
                    java.nio.ByteBuffer.wrap(data, 0, length),
                    length,
                    rate,
                    channels,
                    floatPcm = float,
                    queuedMs = queuedMs,
                    kind = AudioLightSource.MEDIA3,
                )
            }
        }
        // A restart loses Soloist's queue: none the app decides while one is in front.
        soloist.engine.holdRestarts = { SoloistFront.active.value }
        jobs += io.launch {
            soloist.engine.status.collect { status ->
                refresh()
                if (status.loggedIn && status.accountMatch == dev.lelonio.square.playback.soloist.AccountMatch.UNKNOWN) sight()
            }
        }
        // The account observer may have fired before vault reconciliation.
        // Start on completion instead of waiting for the next 30-second tick.
        jobs += io.launch { Soloist.accountReady.collect { if (it) ensureRunningNow() } }
        jobs += io.launch { RemoteConnect.devices.collect { sight() } }
        jobs += io.launch { SpotifyNetworkPolicy.manual.collect { ensureRunningNow() } }
        jobs += io.launch { accounts.access.collect {
            sighting.reset()
            ensureRunningNow()
        } }
        jobs += io.launch {
            SoloistFront.active.collect { front ->
                refresh()
                if (!front) runCatching { soloist.engine.onReleasedFront() }
            }
        }
        // Time, not emissions: a list that never changes still counts, and the account is asked.
        jobs += io.launch {
            while (true) {
                delay(TICK_MS)
                tick()
            }
        }
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = onNetwork()
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = onNetwork()
            // The name servers may come after the network itself.
            override fun onLinkPropertiesChanged(network: Network, properties: android.net.LinkProperties) = onNetwork()
            override fun onLost(network: Network) = onNetwork()
        }.also { callback -> runCatching { connectivity?.registerDefaultNetworkCallback(callback) } }
        updateDownloadNetwork()
        if (SoloistRuntime.isSupported(context) && !SpotifyNetworkPolicy.manual.value) SoloistRenewalWorker.schedule(context)
    }

    fun release() {
        warmup.sample("release")
        networkCallback?.let { callback ->
            runCatching { context.getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(callback) }
        }
        networkCallback = null
        jobs.forEach { it.cancel() }
        jobs.clear()
        stopHandoverWatch()
        io.cancel()
        // Nothing of this service's stays behind it: the flags (librespot reporting listens
        // again, shown again in the account's lists), Soloist's device, and Soloist itself,
        // which would otherwise go on playing with the app gone.
        SoloistProcessFlags.reset()
        RemoteConnect.setSoloistDevice(null)
        _playsNow.value = false
        if (active) {
            soloist.audioBridge.pcm = null
            val engine = soloist.engine
            PROCESS.launch {
                runCatching {
                    engine.stopPairing()
                    engine.stop()
                }
            }
        }
    }

    private fun onNetwork() {
        if (!active) return
        io.launch {
            updateDownloadNetwork()
            // The new network's name servers as well (R-5): Soloist's own file keeps the old ones.
            soloist.engine.checkQuality()
            ensureRunningNow()
        }
    }

    /** The service took the music back from a Soloist gone silent (it did not get over a change of network). */
    fun restartSilent() {
        if (!active) return
        io.launch { soloist.engine.restartSilent() }
    }

    /** Re-evaluate on pause, track changes and loss of the local session too. */
    fun playbackDemand(uri: String?, kind: TrackKind? = trackKind(uri)) {
        val wanted = uri != null && !offline() && kind != TrackKind.LOCAL_FILE &&
            (kind != TrackKind.DOWNLOADED || canStreamDownload())
        if (warmup.requestPlayback(wanted) && wanted) ensureRunning()
    }

    /** Starts Soloist in the background when it should run and does not. Never on the main thread. */
    fun ensureRunning() {
        if (!active) return
        io.launch { ensureRunningNow() }
    }

    private suspend fun ensureRunningNow() {
        val engine = soloist.engine
        engine.reevaluate()
        if (!engine.status.value.running && Soloist.accountReady.value &&
            SoloistGate.activates(SoloistSwitch.current, SoloistRuntime.packaged)
        ) {
            warmup.start(io, engine::canWarmUp, start = {
                if (dev.lelonio.square.BuildConfig.DEBUG) android.util.Log.i("PlaybackService", "R1 Soloist start, warmup=$it")
                engine.start()
            }, stopIdle = {
                val status = engine.status.value
                when {
                    warmup.requested || SoloistFront.active.value -> false
                    !status.running -> true
                    status.playing || status.pairing || RemoteConnect.soloistActive.value -> false
                    else -> {
                        if (dev.lelonio.square.BuildConfig.DEBUG) android.util.Log.i("PlaybackService", "R1 Soloist idle after warmup, stopping")
                        engine.stop()
                        // Demand may have arrived while stop was blocking.
                        if (warmup.requested) ensureRunning()
                        true
                    }
                }
            })
        }
        refresh()
    }

    /** The last decision, worked out in the background (reading it on the main thread would read the vault). */
    @Volatile
    private var decision: EngineDecision? = null

    @Synchronized
    private fun refresh() {
        if (!active) return
        val engine = soloist.engine
        val now = runCatching { engine.decision() }.getOrNull()
        decision = now
        val status = engine.status.value
        val ready = now?.soloist == true && accountConfirmed()
        val transient = SoloistPlaysGrace.transient(now, status.loggedIn)
        // In front with no network, the music it has in memory goes on (R-6): how long is for the
        // service to say, which knows whether any is heard ([SoloistSilence]), not for a clock here. The same in the
        // seconds a Soloist that was signed out with the network takes to sign in again (D-3).
        val holds = _playsNow.value && SoloistFront.active.value && status.running &&
            (!networkPresent || !engine.accountConfirmed() && engine.mayBeHeard()) && !SpotifyNetworkPolicy.manual.value
        val plays = holds || accountConfirmed() && grace.update(ready, transient)
        // A short drop: asked again once the grace has run out.
        // Not while it is held: the network's return asks by itself.
        if (plays && !ready && !holds) io.launch {
            delay(SoloistPlaysGrace.GRACE_MS + 200)
            refresh()
        }
        if (plays != _playsNow.value) {
            if (dev.lelonio.square.BuildConfig.DEBUG) android.util.Log.i("PlaybackService", "R1 Soloist ready=$plays, running=${status.running}")
            if (plays) warmup.sample("ready")
        }
        _playsNow.value = plays
        // The phone shows once in the account's devices: as Soloist while Soloist really plays
        // here (S5's HIDE_DEVICE), and while pairing, so the only phone the Spotify app offers
        // is the one to choose (the lesson of Square's #261). librespot playing (a download,
        // the queue before Soloist) is never hidden.
        SoloistProcessFlags.switches.connectHidden(SoloistFront.active.value || status.pairing)
        // And the app knows that device for this phone's own (S5): the pickers, the output
        // switcher and the watch list it as the phone, a transfer to it is the phone taking
        // the music, and its playing is not "elsewhere".
        RemoteConnect.setSoloistDevice(if (plays) status.deviceId else null)
        sighting.onSoloist(status.deviceId, status.loggedIn)
    }

    private fun sight() {
        val access = accounts.captureOnline() ?: return
        val engine = soloist.engine
        val device = engine.status.value.deviceId ?: return
        val ids = runCatching {
            SpotifyNetworkPolicy.capture().dispatchWithAdmission({ admit -> accounts.use(access) { admit() } },
                requireNativeScope = true) { RemoteConnect.readDeviceIds() }
        }.getOrNull() ?: return
        if (!accounts.isOnlineCurrent(access)) return
        sighting.onDevices(ids)?.let { seen -> engine.onAppDevices(seen, access.account.id, device) }
    }

    private fun tick() {
        updateDownloadNetwork()
        if (soloist.engine.status.value.running) soloist.store.effectiveNow()
        soloist.refreshPolicy()
        soloist.engine.reevaluate()
        if (!soloist.engine.status.value.running) ensureRunning()
        sight()
        if (sighting.overdue()) {
            runCatching { SpotifyNetworkPolicy.capture().dispatch { NativeBridge.refreshCluster() } }
        }
        refresh()
    }

    /**
     * Where "play it on this phone" goes for [uri] (the app's picker, the output
     * switcher, the watch's «move to phone»): Soloist's Connect id when Soloist
     * plays here and would play this song, else null (librespot takes it, as
     * before). S5.
     */
    fun handbackDevice(uri: String?): String? =
        if (!active) null
        else soloist.engine.status.value.deviceId?.takeIf { wantsSoloist(uri) && RemoteConnect.isSoloist(it) }

    internal fun canStreamDownload(): Boolean {
        val network = downloadNetwork ?: return false
        return !offline() && soloist.settings.downloads.value.allows(network)
    }

    internal fun preferDownload(uri: String): Boolean = isDownloaded(uri) && !canStreamDownload()

    internal val downloadChoice get() = if (downloadNetwork != null) soloist.settings.downloads.value else null

    internal fun trackKind(uri: String?): TrackKind? = when {
        uri == null -> null
        dev.lelonio.square.data.LocalLibrary.isLocal(uri) -> TrackKind.LOCAL_FILE
        isDownloaded(uri) -> TrackKind.DOWNLOADED
        else -> TrackKind.STREAM
    }

    /** Chooses playback independently of the stored copy. */
    fun wantsSoloist(uri: String?): Boolean {
        if (!_playsNow.value || uri == null || !accountConfirmed() || !networkPresent || qualityWaits) return false
        val kind = trackKind(uri) ?: return false
        if (offline()) return false
        val now = decision ?: return false
        return SoloistFallback.forTrack(now, kind, kind == TrackKind.DOWNLOADED && canStreamDownload()).soloist
    }

    /**
     * A new session player for Soloist. The AirPods bridge follows Soloist's
     * own AudioTrack through an [AirPodsExoOutput] bound to it, as for the
     * local player; Android's audio focus is the app's own controller, as for
     * librespot and the phone's files (a call pauses it, a headset unplugged
     * pauses it, navigation ducks it).
     */
    fun newPlayer(looper: Looper): SoloistPlayer {
        // Readiness can go away during a call. The cluster may still name
        // this player after refresh() removes it from the device picker.
        playerGeneration++
        val localDevice = soloist.engine.status.value.deviceId ?: RemoteConnect.soloistDevice
        lateinit var player: SoloistPlayer
        val focus = AudioFocusController(
            context,
            onPause = {
                player.pauseForFocusLoss()
                onFocusChanged()
            },
            onResume = {
                player.resumeAfterFocusLoss()
                onFocusChanged()
            },
            onDuck = { ducked -> soloist.audioBridge.duck(ducked) },
            isPlaybackIntended = { player.canResumeAfterFocusLoss },
        )
        val output = AirPodsExoOutput()
        val observation = output.observeFocus(focus)
        player = SoloistPlayer(
            looper, soloist.engine, soloist.audioBridge, sender,
            onStopped = ::pauseIfStillActive,
            onReleased = {
                observation.close()
                soloist.audioBridge.watchTrack(null)
                soloist.audioBridge.duck(false)
            },
            focus = object : SoloistFocus {
                override fun request(takeBack: Boolean): Boolean {
                    val allowed = soloistFocusRequest(focus, takeBack)
                    output.focusBlocked = focus.foreignAttenuationActive || !allowed
                    return allowed
                }
                override val awaitingResume get() = focus.awaitingResume
                override fun paused() = focus.onPlaybackPaused()
                override fun release() = focus.release()
            },
            musicElsewhere = { anotherDevicePlays(player.localDevice) },
            canResumeHere = { playsNow.value },
            onPlayFailed = { onPlayFailed(it) },
            localDevice = localDevice,
            retiredPlays = retiredPlays,
            preferDownload = ::preferDownload,
            networkPresent = { networkPresent || SpotifyNetworkPolicy.manual.value },
        )
        AirPodsExoOutputs.bind(player, output)
        soloist.audioBridge.watchTrack(object : dev.lelonio.square.playback.soloist.SoloistOutput.TrackWatcher {
            override fun created(track: android.media.AudioTrack) = output.trackCreated(track)
            override fun played() = output.played()
            override fun paused() = output.paused()
            override fun reset() = output.reset()
        })
        return player
    }

    fun onSoloistFront() {
        SoloistFront.active.value = true
        SoloistProcessFlags.switches.soloistOwns(true)
    }

    /**
     * An already audible trial can go straight to the fade. A fresh selection
     * only authorizes the fade after real output, and a paused queue starts
     * its deadline with the first play.
     */
    fun onSoloistFront(
        parked: LibrespotPlayer,
        audible: Boolean,
        current: () -> Boolean,
        fadeOutParked: (() -> Unit) -> Unit,
        onTimeout: suspend (SoloistPlayer) -> Unit,
        front: SoloistPlayer,
    ) {
        stopHandoverWatch()
        onSoloistFront()
        val generation = handoverGeneration
        val main = Handler(parked.applicationLooper)
        fun finish() {
            warmup.sample("first PCM")
            handoverListener?.let { (player, listener) -> player.removeListener(listener) }
            handoverListener = null
            if (!parked.isLocalPlaybackRequested) {
                SoloistProcessFlags.switches.keepSounding(false)
                return
            }
            fadeOutParked {
                main.post {
                    if (generation == handoverGeneration && current()) {
                        if (!parked.isRemotePlayback) parked.pause()
                        SoloistProcessFlags.switches.keepSounding(false)
                        if (dev.lelonio.square.BuildConfig.DEBUG) android.util.Log.i("PlaybackService", "R1 Soloist fade complete, librespot PCM muted")
                    }
                }
            }
        }
        if (audible) {
            finish()
            return
        }

        val listener = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady) startWatch()
                else if (parked.isLocalPlaybackRequested && !front.playbackRequested) parked.pause()
            }

            fun startWatch() {
                if (handover?.isActive == true || !current()) return
                val before = audioWriteRevision
                val keepSounding = parked.isLocalPlaybackRequested
                SoloistProcessFlags.switches.keepSounding(keepSounding)
                handover = io.launch(Dispatchers.Main.immediate) {
                    // A fresh Play can sit behind a Connect write, and a
                    // playlist may buffer or skip its first item. The 8 s
                    // limit belongs to the trial on an audible librespot.
                    var revision = front.playGeneration
                    var waiting = 0L
                    var heard = false
                    while (current() && (front.playbackRequested || parked.isLocalPlaybackRequested)) {
                        if (front.audibleSince(before) && soloist.audioBridge.state.value.playing) {
                            heard = true
                            break
                        }
                        if (revision != front.playGeneration || front.awaitingPlayback) {
                            revision = front.playGeneration
                            waiting = 0L
                        }
                        if (waiting >= PCM_TIMEOUT_MS) break
                        delay(50)
                        waiting += 50
                    }
                    if (generation != handoverGeneration || !current()) return@launch
                    if (heard) {
                        finish()
                    } else {
                        SoloistProcessFlags.switches.keepSounding(false)
                        if (revision == front.playGeneration && front.playbackRequested && !front.awaitingFocusResume) {
                            onTimeout(front)
                        }
                    }
                }
            }
        }
        handoverListener = front to listener
        front.addListener(listener)
        if (parked.isLocalPlaybackRequested || front.playWhenReady) listener.startWatch()
    }

    private fun stopHandoverWatch() {
        handoverGeneration++
        handover?.cancel()
        handover = null
        handoverListener?.let { (player, listener) -> player.removeListener(listener) }
        handoverListener = null
    }

    /** librespot (or a local file) is the session's player again. */
    fun onSoloistLeft() {
        SoloistFront.active.value = false
        stopHandoverWatch()
        // Clearing KEEP_SOUNDING while Soloist owns the sink queues a local
        // decoder pause. On return the decoder is about to resume.
        SoloistProcessFlags.switches.soloistOwns(false)
        SoloistProcessFlags.switches.keepSounding(false)
        pauseIfStillActive()
    }

    /** Enqueue a socket pause after the released player's command worker has stopped. */
    fun pauseAbandonedTrial(delayMs: Long = 0) {
        if (!active || SoloistFront.active.value) return
        val engine = soloist.engine
        val device = engine.status.value.deviceId ?: return
        val generation = playerGeneration
        val launch = engine.processGeneration
        io.launch {
            if (delayMs > 0) delay(delayMs)
            runCatching {
                engine.sendCleanupPause(launch, device) {
                    active && playerGeneration == generation && !SoloistFront.active.value &&
                        RemoteConnect.soloistActive.value && !anotherDevice(device)
                }
            }
        }
    }

    private fun pauseIfStillActive() = pauseAbandonedTrial(LEAVE_PAUSE_MS)

    companion object {
        /**
         * A queue already playing on librespot when Soloist becomes ready moves
         * to Soloist at once, the same queue with the song playing (Alessio,
         * 4/12: «viene ricaricata la stessa coda, ma il punto non importa»).
         * [SoloistTakeover.NEXT_QUEUE] would leave it there until the next one.
         */
        val TAKEOVER = SoloistTakeover.AT_ONCE

        /** How long librespot goes on at most while Soloist starts. */
        const val HANDOVER_MS = 8_000L
        private const val PCM_TIMEOUT_MS = 30_000L
        const val CLEANUP_MS = 2_500L
        const val FADE_MS = 400L
        const val LEAVE_PAUSE_MS = 3_000L
        const val TICK_MS = 30_000L

        /** Work that outlives a service: stopping Soloist when the service ends. */
        private val PROCESS = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}

/** A single speculative launch per service. Expiry disables periodic relaunch
 * until playback is requested, even if the user keeps browsing. */
internal class SoloistWarmup {
    @Volatile var requested = false
        private set
    @Volatile private var demandRevision = 0L
    @Volatile private var attempted = false
    private var expiry: Job? = null

    // Called on Main. Never wait here for engine.start/stop on the IO thread.
    fun requestPlayback(wanted: Boolean = true): Boolean {
        if (requested == wanted) return false
        requested = wanted
        demandRevision++
        sample(if (wanted) "play" else "idle")
        return true
    }

    /** Cumulative app UID counters, including any concurrent traffic. Compare
     * the two samples with the same idle session on the phone without warmup. */
    fun sample(event: String) {
        if (!dev.lelonio.square.BuildConfig.DEBUG || !attempted) return
        val uid = android.os.Process.myUid()
        android.util.Log.i("PlaybackService", "R1 Soloist $event elapsedMs=${android.os.SystemClock.elapsedRealtime()} " +
            "uid=$uid rxBytes=${android.net.TrafficStats.getUidRxBytes(uid)} txBytes=${android.net.TrafficStats.getUidTxBytes(uid)}")
    }

    @Synchronized
    fun start(scope: CoroutineScope, eligible: () -> Boolean, start: (Boolean) -> Unit, stopIdle: () -> Boolean) {
        val speculative = !requested
        if (speculative && (attempted || !eligible())) return
        attempted = true
        expiry?.cancel()
        sample(if (speculative) "warmup" else "demand")
        start(speculative)
        expiry = scope.launch {
            var idleMs = 0L
            while (true) {
                val before = demandRevision
                val wasRequested = requested
                delay(10_000)
                idleMs = if (wasRequested || requested || before != demandRevision) 0L else idleMs + 10_000
                if (idleMs < 60_000 || requested) continue
                // Pairing or active Connect playback can outlive the deadline.
                // Keep checking until we really stop or a new start replaces us.
                if (stopIdle()) {
                    sample("stopped")
                    return@launch
                }
            }
        }
    }
}
