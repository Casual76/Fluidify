@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.lelonio.square.playback

import android.content.Context
import android.database.ContentObserver
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import dev.lelonio.square.airpods.runtime.AirPodsMediaGesture
import dev.lelonio.square.airpods.runtime.automation.*
import dev.lelonio.square.airpods.runtime.media.LocalAirPodsMediaBridge
import dev.lelonio.square.airpods.runtime.media.MediaCandidate
import dev.lelonio.square.airpods.runtime.storage.PairAddress
import java.io.Closeable
import java.util.UUID

/** Process-local only. Reading this object never constructs, starts or binds a service. */
object PlaybackAirPodsMediaBridge : LocalAirPodsMediaBridge {
    private var provider: LocalAirPodsMediaBridge? = null
    private var subscription: Closeable? = null
    private var generation = 0L
    private var retainedAutomation: MediaTarget? = null
    private var latestReadTarget: MediaTarget? = null
    /** Set only by the live policy lease, never by a renderer's lingering pause receipt. */
    internal val keepsPlaybackAlive: Boolean get() = provider != null && retainedAutomation != null
    private val observers = linkedSetOf<() -> Unit>()

    internal fun attach(value: LocalAirPodsMediaBridge): Closeable {
        val mine = ++generation
        subscription?.close()
        (provider as? Closeable)?.close()
        retainedAutomation = null
        latestReadTarget = null
        provider = value
        subscription = value.observe { if (generation == mine) changed() }
        changed()
        return Closeable {
            if (generation == mine) {
                ++generation
                subscription?.close(); subscription = null
                provider = null
                retainedAutomation = null
                latestReadTarget = null
                (value as? Closeable)?.close()
                changed()
            }
        }
    }
    internal fun changed() { observers.toList().forEach { runCatching { it() } } }
    override fun retainAutomation(target: MediaTarget?) {
        if (target == null) retainedAutomation = null
        else if (provider != null && target == latestReadTarget) retainedAutomation = target
    }
    override fun read(pair: PairAddress): MediaCandidate? = runCatching { provider?.read(pair) }.getOrNull()
        .also { latestReadTarget = it?.target }
    override fun outputOn() = runCatching { provider?.outputOn() }.getOrNull() == true
    override fun observe(changed: () -> Unit): Closeable {
        observers.add(changed)
        return Closeable { observers.remove(changed) }
    }
    override fun execute(target: MediaTarget, action: MediaAction, value: Int?, effectId: Long?) =
        runCatching { provider?.execute(target, action, value, effectId) ?: false }.getOrDefault(false)
    override fun gesture(target: MediaTarget, action: AirPodsMediaGesture) =
        runCatching { provider?.gesture(target, action) ?: false }.getOrDefault(false)
}

internal data class AirPodsRoutedDevice(val id: Int, val type: Int, val address: String?)
internal data class AirPodsOutputRoute(val generation: Long, val devices: List<AirPodsRoutedDevice>, val active: Boolean)

/**
 * Retention is historical renderer evidence, never substituted for a new current route.
 * sameDeviceAcrossTracks (Exo/Soloist sinks only): the player's own new AudioTrack, e.g. after
 * the flush of a seek, continues the proof while it reports no device or this same device. The
 * id keeps the generation that first proved the device; another device still invalidates.
 */
internal class AirPodsRouteEvidence(private val sameDeviceAcrossTracks: Boolean = false) {
    private var retained: Pair<Long, AirPodsRoutedDevice>? = null
    var historical = false
        private set
    fun invalidate() { retained = null }
    private fun sameRenderer(generation: Long, device: AirPodsRoutedDevice) =
        retained?.takeIf { it.second == device && (it.first == generation || sameDeviceAcrossTracks) }
    fun read(route: AirPodsOutputRoute, pair: PairAddress, playing: Boolean,
             connected: Set<Int>): String? {
        historical = !playing
        val sole = route.devices.singleOrNull()
        if (sole != null && sole.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP &&
            sole.address?.equals(pair.value, ignoreCase = true) == true && sole.id in connected) {
            if (playing && route.active) retained = (sameRenderer(route.generation, sole)?.first ?: route.generation) to sole
            else if (playing || sameRenderer(route.generation, sole) == null) { invalidate(); return null }
            return "audiotrack:${retained!!.first}:${sole.id}"
        }
        if (route.devices.isNotEmpty() || playing) { invalidate(); return null }
        val old = retained ?: return null
        if ((old.first != route.generation && !sameDeviceAcrossTracks) || old.second.id !in connected ||
            old.second.address?.equals(pair.value, ignoreCase = true) != true) {
            invalidate(); return null
        }
        return "audiotrack:${old.first}:${old.second.id}"
    }
}

/** Main-looper provider tied to exactly one raw player. No native engine calls or second duck. */
internal class PlaybackAirPodsProvider(
    context: Context,
    private val raw: Player,
    private val output: AudioOutput?,
    private val accountEpoch: () -> Long,
    private val attenuationActive: () -> Boolean,
    private val routeSnapshot: () -> AirPodsOutputRoute? = { output?.readAirPodsRoute() },
    private val connectedDeviceIds: (() -> Set<Int>)? = null,
    private val remotePlayback: () -> Boolean = { (raw as? LibrespotPlayer)?.airPodsAutomationLocal == false },
    /** A gesture reaches [raw] with no session in between: told to whoever counts what the person asks for. */
    private val onGesture: () -> Unit = {},
) : LocalAirPodsMediaBridge, Closeable {
    private val applicationId = context.packageName
    private val manager = context.getSystemService(AudioManager::class.java)
    private val resolver = context.contentResolver
    private val handler = Handler(Looper.getMainLooper())
    private val sessionId = UUID.randomUUID().toString()
    private val sessionGeneration = nextGeneration++
    private val exoOutput = AirPodsExoOutputs.get(raw)
    // Only the Exo/Soloist sink is routed through exoOutput; librespot keeps the strict rule.
    private val exoRoute = output == null && exoOutput != null
    private val evidence = AirPodsRouteEvidence(sameDeviceAcrossTracks = exoRoute)
    private var pauseEffect: Long? = null
    private var volumeEffect: Long? = null
    // Our dispatched PLAY, with a bounded Exo wait followed by an origin-bound application receipt.
    private var resumeEffect: Long? = null
    private var resumeDeadline = 0L
    private val resumeTimeout = Runnable {
        if (resumeEffect != null) {
            if (!ownResumeConfirmed()) revokeTransport()
            // A native PLAY receipt does not prove that the renderer acquired its route.
            // Re-read at the deadline even if that receipt preceded AudioTrack.start().
            signal()
        }
    }
    // A manual command while our PLAY is still pending takes the transport back, but the same
    // renderer may still be about to start. Exo only: until that PLAY's own deadline, it
    // keeps the route proof (and so the duck) as ownResumePending did; it grants nothing else.
    private var routeHoldDeadline = 0L
    private val routeHoldTimeout = Runnable { signal() }
    private fun routeHeld() = exoRoute && raw.playWhenReady &&
        android.os.SystemClock.elapsedRealtime() < routeHoldDeadline
    private var ownTransport = false
    private var ownVolume = false
    private var pauseAwaiting = false
    private var pauseDeadline = 0L
    private val observers = linkedSetOf<() -> Unit>()
    private var closed = false
    private var pair: PairAddress? = null
    private var transportRevision = 0L
    private var volumeRevision = 0L
    private var lastEpoch = accountEpoch()
    private var lastVolume: MediaVolume? = null
    private var lastRouteId: String? = null
    private var lastRouteGeneration: Long? = null
    private var lastAttenuation = false
    private fun signal(invalidateRoute: Boolean = false) {
        if (closed) return
        if (invalidateRoute) { evidence.invalidate(); revokeTransport(); revokeVolume() }
        observers.toList().forEach { runCatching { it() } }
    }
    private fun postRouteChange() { handler.post {
        // AudioTrack also reports routing while our own pause/resume changes its active
        // state. The callback alone is not a user override. read()/valid() compare the
        // actual renderer generation/devices and revoke on a changed or unavailable route.
        signal()
    } }
    private fun revokeTransport() {
        handler.removeCallbacks(resumeTimeout); resumeDeadline = 0L
        pauseEffect = null; pauseAwaiting = false; pauseDeadline = 0L; resumeEffect = null; exoOutput?.revoke()
        transportRevision++
    }
    /** Receipt for exactly our PLAY, while still requested; a coincident state is not one. */
    private fun ownResumeConfirmed(): Boolean {
        val id = resumeEffect ?: return false
        return raw.playWhenReady && (if (raw is LibrespotPlayer) raw.airPodsPlayReceipt == id
            else exoOutput?.let { it.ownsPlay(id) && it.playApplied == id } == true)
    }
    /** Preserve existing historical route proof only while this exact PLAY reaches its sink. */
    private fun ownResumePending(): Boolean {
        val id = resumeEffect ?: return false
        return raw.playWhenReady && android.os.SystemClock.elapsedRealtime() < resumeDeadline &&
            (if (raw is LibrespotPlayer) raw.ownsAirPodsPlay(id) else exoOutput?.ownsPlay(id) == true)
    }
    /** Native sink stop can precede the matching PAUSED event on the main looper. */
    private fun ownPauseStoppingRenderer(): Boolean {
        val id = pauseEffect ?: return false
        return raw is LibrespotPlayer && pauseAwaiting &&
            android.os.SystemClock.elapsedRealtime() < pauseDeadline && raw.ownsAirPodsPause(id)
    }
    private fun revokeVolume() { volumeEffect = null; volumeRevision++ }
    private fun streamVolume(): MediaVolume? = runCatching {
        val maximum = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val current = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (maximum > 0) MediaVolume(current.coerceIn(0, maximum), maximum) else null
    }.getOrNull()
    private fun observeStreamVolume(): MediaVolume? = streamVolume().also { current ->
        // Revoke immediately on an observed difference, even if a later read returns
        // to our level. A Settings callback alone has no writer or volume identity.
        if (current != lastVolume) revokeVolume()
        lastVolume = current
    }
    // Transport and STREAM_MUSIC have independent intent and receipt lifetimes.
    private fun manualTransport() {
        // Not ownResumePending(): a command through the focused player has already revoked the
        // sink's origin before calling us. Our own PLAY is still in its bounded window here.
        if (exoRoute && resumeEffect != null && raw.playWhenReady &&
            android.os.SystemClock.elapsedRealtime() < resumeDeadline) {
            routeHoldDeadline = resumeDeadline
            handler.removeCallbacks(routeHoldTimeout)
            // Re-read at the deadline: a renderer still silent then loses the proof.
            handler.postDelayed(routeHoldTimeout, resumeDeadline - android.os.SystemClock.elapsedRealtime())
        }
        revokeTransport(); signal()
    }
    /** Only what reaches the player through its session, or a gesture: what the player does by
     * itself, or the app on its behalf, also calls [manualTransport]. */
    private fun personCommand() { personCommands++; manualTransport() }
    val sessionPlayer: Player = object : ForwardingPlayer(raw) {
        override fun play() { personCommand(); super.play() }
        override fun pause() { personCommand(); super.pause() }
        override fun setPlayWhenReady(value: Boolean) { personCommand(); super.setPlayWhenReady(value) }
        override fun stop() { personCommand(); super.stop() }
        override fun setVolume(value: Float) { revokeVolume(); signal(); super.setVolume(value) }
        override fun seekTo(positionMs: Long) { personCommand(); super.seekTo(positionMs) }
        override fun seekTo(index: Int, positionMs: Long) { personCommand(); super.seekTo(index, positionMs) }
        override fun seekBack() { personCommand(); super.seekBack() }
        override fun seekForward() { personCommand(); super.seekForward() }
        override fun seekToDefaultPosition() { personCommand(); super.seekToDefaultPosition() }
        override fun seekToDefaultPosition(index: Int) { personCommand(); super.seekToDefaultPosition(index) }
        override fun seekToNext() { personCommand(); super.seekToNext() }
        override fun seekToPrevious() { personCommand(); super.seekToPrevious() }
        override fun seekToNextMediaItem() { personCommand(); super.seekToNextMediaItem() }
        override fun seekToPreviousMediaItem() { personCommand(); super.seekToPreviousMediaItem() }
    }
    private val listener = object : Player.Listener {
        // Media3 batches onEvents after its synchronous position callbacks. Every position
        // callback in that batch must belong to the exact native ACK; one foreign correction
        // still revokes, even when it shares a batch with our own acknowledgement.
        private var ownedPositionAcknowledgements: Boolean? = null
        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo, reason: Int) {
            val wanted = raw.playWhenReady
            val effect = if (wanted) resumeEffect else pauseEffect
            val owned = raw is LibrespotPlayer && effect != null &&
                reason == Player.DISCONTINUITY_REASON_INTERNAL &&
                oldPosition.mediaItem?.mediaId?.isNotEmpty() == true &&
                oldPosition.mediaItem?.mediaId == newPosition.mediaItem?.mediaId &&
                oldPosition.mediaItemIndex == newPosition.mediaItemIndex &&
                oldPosition.windowUid == newPosition.windowUid &&
                raw.isPublishingAirPodsAcknowledgement(effect, wanted)
            ownedPositionAcknowledgements = ownedPositionAcknowledgements != false && owned
        }
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (reason != Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) signal(true)
        }
        override fun onEvents(player: Player, events: Player.Events) {
            val ownPosition = ownedPositionAcknowledgements == true
            ownedPositionAcknowledgements = null
            if (closed) return
            // Controlled pause/resume may consume only their own matching transitions.
            // Position ticks, metadata and generic callbacks never create receipts.
            if (events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED) || events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
                if (!ownTransport && !(pauseAwaiting && !raw.playWhenReady) &&
                    !ownResumeConfirmed() && !ownResumePending()) revokeTransport()
            }
            if ((events.contains(Player.EVENT_POSITION_DISCONTINUITY) && !ownPosition) || events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) ||
                events.contains(Player.EVENT_TIMELINE_CHANGED)) revokeTransport()
            if (events.contains(Player.EVENT_VOLUME_CHANGED)) revokeVolume()
            signal()
        }
    }
    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = outputsChanged()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = outputsChanged()
    }
    /** Another output came or went. The route must be proven again and a PLAY of ours would no longer
     * be sure of it, but nobody has touched the volume: only a level really read as different is a choice. */
    private fun outputsChanged() {
        if (closed) return
        evidence.invalidate(); revokeTransport()
        observeStreamVolume()
        signal()
    }
    private val volumeObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean, uri: android.net.Uri?) {
            if (!dev.lelonio.square.airpods.runtime.media.mayConcernVolume(uri)) return
            // Notifications also arrive asynchronously after our own setStreamVolume,
            // or for unrelated Settings keys. They never create ownership. Preserve an
            // existing controlled write/readback only while the observed domain matches.
            if (!ownVolume) observeStreamVolume()
            signal()
        }
    }
    private val routeObserver = output?.observeAirPodsRouting(::postRouteChange)
    private val exoRouteObserver = exoOutput?.observeRoute(::postRouteChange)
    private val exoCommandObserver = exoOutput?.observeCommand { manualTransport() }
    private val exoObserver = exoOutput?.observe { handler.post { signal() } }
    private val commandObserver = (raw as? LibrespotPlayer)?.observeAirPodsCommands {
        if (!ownTransport) manualTransport()
    }
    private val focusObserver = (raw as? LibrespotPlayer)?.observeAirPodsFocus {
        transportRevision++; volumeRevision++; signal(true)
    }
    init {
        raw.addListener(listener)
        manager.registerAudioDeviceCallback(deviceCallback, handler)
        resolver.registerContentObserver(Settings.System.CONTENT_URI, true, volumeObserver)
    }
    override fun observe(changed: () -> Unit): Closeable {
        observers.add(changed)
        return Closeable { observers.remove(changed) }
    }
    private fun currentRoute() = routeSnapshot() ?: exoOutput?.read()
    override fun outputOn() = !closed && currentRoute()?.active == true
    override fun read(pair: PairAddress): MediaCandidate? {
        if (closed) return null
        if (this.pair != pair) { evidence.invalidate(); revokeTransport(); revokeVolume(); this.pair = pair }
        val epoch = accountEpoch()
        if (epoch != lastEpoch) {
            lastEpoch = epoch; revokeTransport(); revokeVolume(); evidence.invalidate()
        }
        val remote = remotePlayback()
        val playing = raw.isPlaying
        val route = currentRoute()
        val devices = runCatching { connectedDeviceIds?.invoke() ?: manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.id }.toSet() }
            .getOrDefault(emptySet())
        // Exo may publish PLAYING before its existing AudioTrack resumes. Preserve only the
        // same historical renderer proof during our origin-scoped, bounded pending PLAY.
        val rendererPlaying = playing && !((ownResumePending() || routeHeld() || ownPauseStoppingRenderer()) && route?.active == false)
        val routeId = if (!remote && route != null) evidence.read(route, pair, rendererPlaying, devices) else null
        if (lastRouteId != routeId) { revokeTransport(); revokeVolume(); lastRouteId = routeId }
        // A new AudioTrack of this player on the same device keeps routeId (Exo only, see
        // AirPodsRouteEvidence): it still ends pause/resume authority, but not the duck.
        else if (routeId != null && route?.generation != lastRouteGeneration) revokeTransport()
        lastRouteGeneration = route?.generation
        if (remote) { evidence.invalidate(); revokeTransport(); revokeVolume() }
        val volume = observeStreamVolume()
        val foreignAttenuation = attenuationActive() ||
            (raw as? LibrespotPlayer)?.airPodsForeignDuckActive == true ||
            (exoOutput != null && (exoOutput.focusBlocked || exoOutput.focusMultiplier < raw.volume)) || raw.volume < 1f
        if (foreignAttenuation && !lastAttenuation) { revokeTransport(); revokeVolume() }
        lastAttenuation = foreignAttenuation
        return MediaCandidate(
            MediaTarget(applicationId, sessionId, sessionGeneration, routeId ?: "unavailable", epoch.toString()),
            if (playing) Playback.PLAYING else if (!raw.playWhenReady && raw.mediaItemCount > 0) Playback.PAUSED else Playback.UNKNOWN,
            volume, local = true, permitted = true, routedToPair = routeId != null,
            callActive = manager.mode != AudioManager.MODE_NORMAL,
            foreignDuckActive = foreignAttenuation,
            observedPauseEffect = pauseEffect?.takeIf { id ->
                !raw.playWhenReady && (if (raw is LibrespotPlayer) raw.airPodsPauseReceipt == id
                    else exoOutput?.pauseApplied == id)
            },
            observedVolumeEffect = volumeEffect,
            routeEvidence = if (routeId == null) RouteEvidence.UNAVAILABLE
                else if (evidence.historical) RouteEvidence.LOCAL_HISTORICAL_RENDERER else RouteEvidence.LOCAL_RENDERER,
            transportRevision = transportRevision, volumeRevision = volumeRevision,
            commandRevision = personCommands,
            // A controller's UNKNOWN is otherwise ambiguous. Only this local producer knows
            // that no item exists and no PLAY is pending; remote and buffering stay contenders.
            knownEmptyLocal = !remote && !playing && !raw.playWhenReady && raw.mediaItemCount == 0,
            unavailableReason = when {
                remote -> "REMOTE_PLAYBACK"
                output == null && exoOutput == null -> "RENDERER_ROUTE_UNOBSERVABLE"
                routeId == null -> "LOCAL_RENDERER_ROUTE_UNAVAILABLE"
                attenuationActive() -> "LOCAL_ATTENUATION_ACTIVE"
                else -> null
            },
        )
    }
    private fun valid(target: MediaTarget): Boolean {
        val current = pair?.let(::read) ?: return false
        return current.target == target && current.routedToPair && !current.callActive
    }
    override fun execute(target: MediaTarget, action: MediaAction, value: Int?, effectId: Long?): Boolean {
        if (!valid(target)) return false
        return runCatching {
            when (action) {
                MediaAction.PAUSE -> {
                    if (!raw.isCommandAvailable(Player.COMMAND_PLAY_PAUSE)) return false
                    if (effectId == null) { manualTransport(); raw.pause() }
                    else {
                        if (!raw.isPlaying) return false
                        pauseEffect = effectId; pauseAwaiting = true; resumeEffect = null
                        pauseDeadline = android.os.SystemClock.elapsedRealtime() + 2_000L
                        ownTransport = true
                        exoOutput?.controlledCommand = true
                        try {
                            if (raw is LibrespotPlayer) {
                                if (!raw.applyAirPodsPlayback(effectId, false)) { revokeTransport(); return false }
                            } else {
                                val sink = exoOutput ?: run { revokeTransport(); return false }
                                sink.armPause(effectId)
                                raw.pause()
                            }
                        } finally { ownTransport = false; exoOutput?.controlledCommand = false }
                    }
                }
                MediaAction.PLAY -> {
                    if (!raw.isCommandAvailable(Player.COMMAND_PLAY_PAUSE)) return false
                    if (effectId != null) {
                        if (read(pair ?: return false)?.observedPauseEffect == null) return false
                        resumeEffect = effectId
                        resumeDeadline = android.os.SystemClock.elapsedRealtime() + 2_000L
                        handler.removeCallbacks(resumeTimeout)
                        handler.postDelayed(resumeTimeout, 2_000L)
                        ownTransport = true
                        exoOutput?.controlledCommand = true
                        try {
                            if (raw is LibrespotPlayer) {
                                if (!raw.applyAirPodsPlayback(effectId, true)) { revokeTransport(); return false }
                            } else {
                                val sink = exoOutput ?: run { revokeTransport(); return false }
                                sink.armPlay(effectId)
                                raw.play()
                                if (!raw.playWhenReady) { revokeTransport(); return false }
                            }
                        } catch (failure: Exception) {
                            revokeTransport(); throw failure
                        } finally { ownTransport = false; exoOutput?.controlledCommand = false }
                        pauseEffect = null; pauseAwaiting = false
                    } else { manualTransport(); raw.play() }
                }
                MediaAction.SET_VOLUME -> {
                    val level = value ?: return false
                    val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    if (level !in 0..max || manager.isVolumeFixed) return false
                    if (effectId != null && read(pair ?: return false)?.foreignDuckActive != false) return false
                    if (effectId == null) revokeVolume()
                    volumeEffect = null
                    ownVolume = true
                    try { manager.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0) }
                    finally { ownVolume = false }
                    val applied = streamVolume()
                    lastVolume = applied
                    if (applied?.current == level && applied.maximum == max) volumeEffect = effectId
                    else { revokeVolume(); return false }
                }
            }
            signal(); true
        }.getOrDefault(false)
    }
    override fun gesture(target: MediaTarget, action: AirPodsMediaGesture): Boolean {
        if (!valid(target)) return false
        personCommand()
        onGesture()
        return runCatching {
            when (action) {
                AirPodsMediaGesture.NEXT -> {
                    if (!raw.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT)) return false
                    raw.seekToNext()
                }
                AirPodsMediaGesture.PREVIOUS -> {
                    if (!raw.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS)) return false
                    raw.seekToPrevious()
                }
                AirPodsMediaGesture.PLAY -> return execute(target, MediaAction.PLAY, null, null)
                AirPodsMediaGesture.PAUSE -> return execute(target, MediaAction.PAUSE, null, null)
                AirPodsMediaGesture.TOGGLE_PLAYBACK -> return execute(target,
                    if (raw.playWhenReady) MediaAction.PAUSE else MediaAction.PLAY, null, null)
            }
            true
        }.getOrDefault(false)
    }
    override fun close() {
        if (closed) return
        closed = true
        runCatching { raw.removeListener(listener) }
        runCatching { routeObserver?.close() }
        runCatching { focusObserver?.close() }
        runCatching { commandObserver?.close() }
        runCatching { exoObserver?.close() }
        runCatching { exoRouteObserver?.close() }
        runCatching { exoCommandObserver?.close() }
        exoOutput?.revoke()
        runCatching { manager.unregisterAudioDeviceCallback(deviceCallback) }
        runCatching { resolver.unregisterContentObserver(volumeObserver) }
        handler.removeCallbacksAndMessages(null)
        evidence.invalidate(); observers.clear()
    }
    companion object {
        private var nextGeneration = 1L
        /** Shared by all players: another song can also mean another player. Main thread only. */
        private var personCommands = 0L
    }
}
