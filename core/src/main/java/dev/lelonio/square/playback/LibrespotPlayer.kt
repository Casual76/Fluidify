package dev.lelonio.square.playback

import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import dev.lelonio.square.ui.EXTRA_CONTEXT_LABEL
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.lelonio.square.nativecore.NativeBridge
import dev.lelonio.square.nativecore.NativeEvents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

/**
 * Adapts the native librespot engine to the Media3 [Player] interface.
 *
 * Extending [SimpleBasePlayer] rather than implementing [Player] directly means
 * Media3 owns the listener bookkeeping, command masking and threading rules; we
 * only describe the current state and handle the four operations the engine
 * actually supports. Everything the engine does not support is simply left out
 * of the available-commands set, so the notification and any connected
 * controller grey out the right buttons instead of failing at runtime.
 *
 * All mutation happens on [applicationLooper]; native events are marshalled onto
 * it before touching state.
 */
@UnstableApi
class LibrespotPlayer(
    context: android.content.Context,
    looper: Looper,
    private val queue: PlayQueue,
    /**
     * Applies tempo and pitch to the output. Passed in rather than reached for
     * because the audio device belongs to the service, not to this adapter.
     */
    private val onSpeedAndPitch: (speed: Float, pitch: Float) -> Unit,
    /**
     * Fades the output down, runs the load, and lets it come back up.
     *
     * Track changes go through here so a skip dissolves instead of cutting.
     * Note this is a fade *through silence*, not a true crossfade: librespot
     * decodes one track at a time and the sink carries a single stream, so
     * there is no second source to overlap with. Overlapping would mean running
     * two engines and mixing them.
     */
    private val fadeOutThen: (() -> Unit) -> Unit,
    private val fadeIn: () -> Unit,
    /**
     * Told when playback starts and stops.
     *
     * The output needs this because the reverb sits on the global mix; see
     * AudioOutput.setPlaybackActive.
     */
    private val onPlaybackActive: (Boolean) -> Unit,
    /**
     * Holds the reverb down while the music is ducked.
     *
     * Separate from the volume below because it has to be: the room is an
     * effect on the output mix, and its send is fed before the level this
     * player sets. See AudioOutput.duckReverb.
     */
    private val onDuckReverb: (Float) -> Unit,
    /** Command seam for native-free producer integration fixtures; default is the actual JNI API. */
    private val loadQueueCommand: (List<String>, Int, Boolean, Int, String, Boolean, String?) -> Unit =
        { uris, index, play, position, contextUri, asContext, nonce ->
            if (nonce == null) NativeBridge.loadQueue(uris, index, play, position, contextUri, asContext)
            else NativeBridge.loadOwnedQueue(uris, index, play, position, contextUri, asContext, nonce)
        },
    private val refreshRemoteState: () -> Unit = { dev.lelonio.square.data.RemoteConnect.refresh() },
    private val airPodsPauseCommand: () -> Unit = { NativeBridge.pause() },
    private val airPodsPlayCommand: () -> Unit = { NativeBridge.play() },
    /** Native transport seams; production callers keep using JNI. */
    private val playCommand: () -> Unit = { NativeBridge.play() },
    private val pauseCommand: () -> Unit = { NativeBridge.pause() },
    private val queueIsAdopted: () -> Boolean = { NativeBridge.isAdopted },
    private val nativeQueueSnapshot: () -> String = { NativeBridge.playingHere() },
    /**
     * Another device's volume as the account last published it, raw 0..65535, or
     * null when the account does not list it (R12). Seam for the tests.
     */
    private val remoteDeviceVolume: (String) -> Int? = { id ->
        dev.lelonio.square.data.RemoteConnect.devices.value.firstOrNull { it.id == id }?.volume
    },
    /** Sends another device a volume, raw 0..65535; called off the looper (R12). */
    private val remoteVolumeCommand: (String, Int) -> Unit = { id, raw ->
        dev.lelonio.square.data.RemoteConnect.setVolume(id, raw)
    },
    /** Whether a device is this phone's own (Soloist's while it plays here, S5). */
    private val remoteIsThisPhone: (String) -> Boolean = { id ->
        runCatching { dev.lelonio.square.data.RemoteConnect.isThisPhone(id) }.getOrDefault(false)
    },
    /** C26: whether the account is playing on another device, and taking it back. Seams for the tests. */
    private val elsewhereCommand: () -> Boolean = { NativeBridge.playbackElsewhere },
    private val takeOverCommand: () -> Unit = { NativeBridge.takeOver() },
    private val remoteQueueCommand: (String, String) -> Unit = { id, body -> NativeBridge.remoteCommand(id, body) },
    /** The device the engine says has the account's playback when it is not this one (one reading of the cluster). Seam for the tests. */
    private val elsewhereDevice: () -> String? = { NativeBridge.playbackElsewhereDevice },
    /** Soloist's Connect id while it is this phone's player (S5), null when it is not. Seam for the tests. */
    private val soloistDevice: () -> String? = { dev.lelonio.square.data.RemoteConnect.soloistDevice },
    /** Whether Android has a network that works. Seam for the tests. */
    private val networkPresent: () -> Boolean = { networkWorks(context.applicationContext) },
    /** Whether the engine has no session with Spotify now. Seam for the tests. */
    private val sessionLost: () -> Boolean = { NativeBridge.spircLost },
    /** Asks the account who has the music now, and says whether it has answered. Seam for the tests. */
    private val accountAnew: suspend () -> Boolean = { AccountWord.anew() },
    /** Tells the engine that the listener chose something here (engine::listener_chose). Seam for the tests. */
    private val listenerChose: () -> Unit = { NativeBridge.listenerChose() },
    /** Whether music is coming out of [elsewhereDevice], and not only its name on the account. Seam for the tests. */
    private val elsewherePlays: () -> Boolean = { NativeBridge.playbackElsewherePlays },
    /** One song on, or one back, of the queue the engine has. Seam for the tests. */
    private val stepCommand: (Boolean) -> Unit = { forward -> if (forward) NativeBridge.next() else NativeBridge.previous() },
    /** The account's last song taken here: its list, itself, and the place it was left at. Seam for the tests. */
    private val resumeCommand: (String, String, Int) -> Unit = { list, song, at -> NativeBridge.resumeHere(list, song, at) },
) : SimpleBasePlayer(looper), NativeEvents {

    /** Revokes a deferred load when the queue is replaced, cleared or stopped. */
    private var queueLoadGeneration = 0L
    private var queueLoadPending = false
    private val waitsForQueueLoad: Boolean
        get() = queueLoadPending && (!engineQueueStale || takeOverUntil != 0L)

    /**
     * Hands the current queue to the engine, with the fade around it.
     *
     * The whole list, not the current track: the engine now drives playback
     * through Spotify Connect, where the queue is part of the state published
     * to the account. Loading one track at a time would show every other device
     * a queue with nothing in it, and would take the end-of-track advance away
     * from the side that owns it.
     */
    private fun pushQueue(positionMs: Int = 0, ownedRestore: Boolean = false) {
        val requestedTrack = queue.items.getOrNull(queue.currentIndex) ?: return
        val generation = ++queueLoadGeneration
        queueLoadPending = true
        stepped = false
        forgetFailedLoad()
        // This side has chosen something, so the account's last track has been
        // answered and stops standing in for it; see [standby].
        dropStandby()
        // From here until the engine is on this queue, what it says it is
        // playing is the past; see [ownQueuePending].
        ownQueuePending = true
        handler.removeCallbacks(giveUpOnOwnQueue)
        handler.postDelayed(giveUpOnOwnQueue, OWN_QUEUE_MS)
        // Never as a context, whatever it is.
        //
        // Handing the engine a playlist URI asks Spotify to resolve the list
        // itself, and its copy is not the one on screen: it steps over tracks
        // the account is not offered here, quietly and without a word in the
        // log, so a song sitting plainly in the list is jumped as if it were
        // not there. Liked Songs hit this first and was fixed on its own; the
        // same thing happens to any playlist.
        //
        // What goes over instead is this list, in this order, published under
        // the playlist it came from — see native/src/engine.rs, which files it
        // with the context so the account still records the listen against the
        // playlist and other devices still name it. What is lost is Spotify's
        // own ordering of a list the app has already read, which is nothing,
        // and what is gained is that the queue plays what it shows.
        val asContext = false
        val restoreNonce = if (ownedRestore) listeningOccurrence.ownedRestoreNonceForLoad() else null

        fadeOutThen {
            // Back on the player's looper before anything is read or called.
            // The fade runs on its own thread, and everything here — the queue,
            // playWhenReady, the engine's own idea of what is loaded — belongs
            // to the looper. Reading it from the fade thread is a race, and a
            // race in the middle of a track change is exactly the rare crash
            // that skipping quickly could produce.
            // A load is the one command with no way around the Connect device,
            // so when that is gone the track simply never changes. Build a new
            // one first and load on the other side of it.
            withDevice { afterTakeOver(generation) {
                if (released || generation != queueLoadGeneration) return@afterTakeOver
                // Edits may arrive while fading or waiting for the device. One current snapshot
                // must reach the engine, including FIFO additions, moves, removals and shuffle.
                queueLoadPending = false
                val uris = queue.items.map { it.uri }
                val index = queue.currentIndex
                if (uris.isEmpty() || index !in uris.indices) return@afterTakeOver
                val sameOccurrence = queue.items[index] === requestedTrack
                val contextUri = queue.contextUri.orEmpty()
                // Read the current intention on the looper. Both play and pause
                // can arrive during the fade; neither the previous engine state
                // nor a flag captured when scheduling may overrule the later tap.
                val wanted = wantPlay && !focus.isPlaybackSuppressed
                runCatching {
                    loadQueueCommand(
                        uris,
                        index,
                        wanted,
                        if (sameOccurrence) positionMs else 0,
                        contextUri,
                        asContext,
                        restoreNonce.takeIf { sameOccurrence },
                    )
                }
                    .onFailure {
                        // The engine's own words ("another device has playback") in a test
                        // build only, and never a song.
                        val reason = if (debuggable) it.message.orEmpty().replace(Regex("spotify:\\S+"), "[song]") else ""
                        android.util.Log.e("SquarePlayer", "load failed: ${it.javaClass.simpleName} $reason".trim())
                        // C26: a load the engine refused is a queue it has never
                        // seen, and the next play has to hand it over again. Left
                        // unmarked, that play went to the engine as a bare play,
                        // on whatever it held before: the chosen song never began.
                        engineQueueStale = true
                    }
                    .onSuccess { engineQueueStale = false }
                if (wanted) fadeIn()
            } }
        }
    }

    /**
     * Until when a load waits for this device to be the active one (C26, from
     * Square b4a7d7b9 by Lelonio); 0 when no takeover is in flight.
     *
     * Taking playback back is an activation, and Spirc handles it in its own
     * loop. A queue loaded in the moment before it has, paused, is refused as one
     * for a device that is not playing ("another device has playback", see
     * engine::load_queue): right after "play here", or after a song of Soloist's,
     * the queue chosen on this phone never reached the engine.
     */
    private var takeOverUntil = 0L
    private var returningFromSoloist: String? = null
    // Scoped to this account's player. Even after the return completes a
    // stale cluster may briefly project the dead renderer as a remote.
    private var returnedSoloistDevice: String? = null

    /**
     * The songs queued by hand outlive a new selection and a restart, as on
     * Soloist: once its queue has come back here, and for as long as the saved
     * one carries their mark. Never so for who does not use Soloist.
     */
    var keepsManualQueue = false
        private set
    private val debuggable =
        context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
    private var ignoreRetiredProjectionUntil = 0L

    /**
     * Runs a load once this device is the active one, or once [LibrespotConnect.TAKE_OVER_WAIT_MS]
     * have passed since the takeover. Asked again on the looper every
     * [LibrespotConnect.TAKE_OVER_POLL_MS] rather than slept on, so the player keeps answering
     * meanwhile; a play pressed while waiting goes out with the load, which reads
     * the listener's intention when it is sent.
     */
    private fun afterTakeOver(generation: Long, load: () -> Unit) {
        if (released || generation != queueLoadGeneration) return
        val returning = returningFromSoloist
        val checkAgain = takeOverUntil > android.os.SystemClock.uptimeMillis()
        val waiting = if (returning != null) {
            val owner = connectOwner()
            // Never activate over a PC which intervened during the wait. If
            // the old renderer still owns Connect at the deadline, only a
            // requested playing Load can activate (Rust rejects a paused one).
            if (owner != null && (owner != returning && (!wantPlay || playsThere()) ||
                    !checkAgain && (!wantPlay || focus.isPlaybackSuppressed))) {
                cancelQueueLoad()
                engineQueueStale = true
                leaveTheMusicElsewhere()
                return
            }
            checkAgain && owner != null
        } else checkAgain && runCatching { elsewhereCommand() }.getOrDefault(false)
        if (!waiting) {
            returningFromSoloist = null
            takeOverUntil = 0L
            load()
            return
        }
        handler.postDelayed({ afterTakeOver(generation, load) }, LibrespotConnect.TAKE_OVER_POLL_MS)
    }

    private fun cancelQueueLoad() {
        queueLoadGeneration++
        queueLoadPending = false
        returningFromSoloist = null
        takeOverUntil = 0L
        ignoreRetiredProjectionUntil = 0L
        ownQueuePending = false
        handler.removeCallbacks(giveUpOnOwnQueue)
    }

    /**
     * Built here rather than injected because its callbacks have to reach back
     * into this player, and passing it in would need the two to be constructed
     * in a cycle.
     */
    private val focus = AudioFocusController(
        context,
        onPause = {
            setPlaybackIntent(false)
            engine("pause", pauseCommand)
            onPlaybackActive(false)
            invalidateState()
            onFocusPause?.invoke()
        },
        onResume = {
            // The end of a call takes nothing back from another device: with
            // the engine empty, the resume would be a load that starts playing;
            // see musicElsewhere.
            val account = standby
            if (!released && !isRemotePlayback &&
                (resumeElsewhere?.invoke() == true ||
                    (engineEmpty || account != null) && !waitsForQueueLoad && !awaitingEngine && musicElsewhere())
            ) {
                leaveTheMusicElsewhere()
            } else if (!released && !isRemotePlayback) {
                setPlaybackIntent(true)
                // The account's song was being taken here (E-2): the queue of this phone is another music.
                if (account != null) takeAccountsSong(account)
                // A skip held while paused (C15) goes out here too: otherwise
                // the end of a call played the old track for a moment.
                else if (!waitsForQueueLoad && !awaitingEngine && !playHeldSkip()) {
                    if (engineEmpty) loadIntoEmptyEngine()
                    // Waiting before the call, waiting after it: the account is asked first here too.
                    else if (loadFailed) loadAgain()
                    else if (engineQueueStale) pushQueue(positionMs = positionMs.coerceAtLeast(0).toInt())
                    else engine("play", playCommand)
                }
                onPlaybackActive(true)
                invalidateState()
            }
        },
        onDuck = ::applyDuck,
        isPlaybackIntended = {
            val received = receivedPlaybackIntent.get()
            !released && !isRemotePlayback && wantPlay &&
                (received == null || received.first <= playbackIntentRxFloor || received.second)
        },
    )

    /** The level of the engine's samples, for a notification and for the sleep timer: each lets go of its own. */
    val level = EngineLevel(
        read = { runCatching { NativeBridge.volume }.getOrNull() },
        write = { level -> engine("volume") { NativeBridge.volume = level } },
    )

    /** Mirrors what the engine last told us. Only touched on the app looper. */
    private var playbackState: @Player.State Int = Player.STATE_IDLE
    private var playWhenReady = false
    private var positionMs = 0L
    private var released = false
    private var repeatMode: @Player.RepeatMode Int = Player.REPEAT_MODE_OFF

    /**
     * Shuffle as a *mode*, held here rather than inferred from the queue.
     *
     * The queue loses its shuffled order whenever it is replaced, and every
     * play action replaces it — so reading the flag off the queue turned shuffle
     * off the moment the user picked a track. Shuffle belongs to the player and
     * is re-applied to each new queue by [reapplyShuffle].
     */
    private var shuffleEnabled = false

    private var playbackParameters = androidx.media3.common.PlaybackParameters.DEFAULT

    /** See [playlistSnapshot]; null means "rebuild on next read". */
    private var cachedPlaylist: List<MediaItemData>? = null

    private val handler = android.os.Handler(looper)
    private val mediaPolicy = dev.lelonio.square.data.SpotifyNetworkPolicy.observe { manual ->
        val revision = dev.lelonio.square.data.SpotifyNetworkPolicy.revision
        handler.post {
            if (released) return@post
            if (manual && remoteRevision <= revision) retireRemoteProjection()
            onQueueChanged()
            invalidateState()
        }
    }

    /**
     * The app around the player, asked whether the quality the listener chose
     * lets the watch below have an opinion.
     */
    private val host = context.applicationContext as CoreHost

    /**
     * Follows what the connection can actually carry; see [BandwidthWatch].
     *
     * Only while the setting is automatic. On a fixed choice the listener has
     * said which file they want and a stall is their business, not ours.
     */
    private val bandwidth = BandwidthWatch { kbps ->
        if (host.qualityIsAutomatic) {
            runCatching { dev.lelonio.square.nativecore.NativeBridge.setBitrate(kbps) }
        }
    }

    /**
     * Fires when the music should have reported progress and did not.
     *
     * Position arrives once a second from the decoding loop, so silence there
     * while the player still means to be playing is the buffer having run dry.
     * It is the one measurement of a connection that cannot be argued with.
     */
    private val stallWatch = Runnable {
        // Not while a track is being fetched: the decoding loop reports nothing
        // during a load, so a slow one looks exactly like a buffer that ran dry
        // and was being counted twice — once as a slow load, once as a stall.
        if (loadInFlight) return@Runnable
        if (playWhenReady && playbackState == Player.STATE_READY) bandwidth.stalled()
    }

    /** True between a track being asked for and that same track playing. */
    private var loadInFlight = false

    private fun expectProgress() {
        handler.removeCallbacks(stallWatch)
        if (playWhenReady) handler.postDelayed(stallWatch, STALL_AFTER_MS)
    }

    /**
     * The other device's playback, when the account is playing on one.
     *
     * Mirrored into this player rather than drawn only by the app, because the
     * notification and anything else holding a media controller read this and
     * nothing else: a car head unit and the lock screen do not know the app has
     * a second idea of what is playing. Fed by the service; see
     * PlaybackService.
     */
    private class RemoteTarget(val id: String)

    @Volatile private var remoteTarget: RemoteTarget? = null
    private var remoteValue: dev.lelonio.square.data.RemotePlayback? = null
    private var remote: dev.lelonio.square.data.RemotePlayback?
        get() = remoteValue?.takeIf { dev.lelonio.square.data.SpotifyNetworkPolicy.isCurrent(remoteRevision) }
        set(value) {
            remoteValue = value
            if (value?.deviceId != remoteTarget?.id) {
                remoteTarget = value?.let { RemoteTarget(it.deviceId) }
                remoteVolumeShown = null
            }
        }

    /** Authoritative local occurrence identity for service-owned measurement. */
    val listeningOccurrence = PlaybackOccurrence()

    /** True when this adapter mirrors another Connect device rather than local audio. */
    val isRemotePlayback: Boolean get() = remote != null

    /** Another device's music or the account's last track on screen, not this phone's queue. */
    val isMirroring: Boolean get() = mirrored != null

    /**
     * The latest accepted local play or pause, including a queue still being
     * loaded, and the account's last song taken here: with no other device to
     * play it that one is this phone's music, list or no list (E-2).
     */
    val isLocalPlaybackRequested: Boolean get() = remote == null && wantPlay

    val canHandOverQueue: Boolean
        // An adopted, paused track is READY too. Do not revoke its queued
        // Activate/Play until the engine confirms the first local Play.
        get() = !awaitingEngine && !queueLoadPending && playbackState == Player.STATE_READY &&
            (!wantPlay || playWhenReady)

    /** The old Spirc queue may already have been retired by the trial.
     * A skip must load the selected item even if Connect still says adopted. */
    fun cancelSoloistHandover() {
        engineQueueStale = true
    }

    // Focus can change without any Media3 event, especially when Connect has
    // already switched devices and ignores the outgoing player's Play.
    var onFocusPause: (() -> Unit)? = null
    var resumeElsewhere: (() -> Boolean)? = null
    val awaitingFocusResume: Boolean get() = focus.awaitingResume
    val canSharePlaybackFocus: Boolean get() = isLocalPlaybackRequested && !focus.isPlaybackSuppressed

    private fun requestTakeOver(permit: dev.lelonio.square.data.SpotifyNetworkPolicy.Permit) {
        runCatching { permit.dispatch(takeOverCommand) }
            .onSuccess {
                takeOverUntil = android.os.SystemClock.uptimeMillis() + LibrespotConnect.TAKE_OVER_WAIT_MS
                ignoreRetiredProjectionUntil = takeOverUntil
            }
            .onFailure { android.util.Log.w("SquarePlayer", "could not take over", it) }
    }

    private fun connectOwner(): String? = runCatching {
        dev.lelonio.square.data.SpotifyNetworkPolicy.capture().dispatch { elsewhereDevice() }
    }.getOrNull()?.takeIf { it.isNotBlank() }

    /** Whether music is coming out of the device that has the account's, or it cannot be known: paused, it has none to lose. */
    private fun playsThere() = runCatching { elsewherePlays() }.getOrDefault(true)

    /** The service staged the restored timeline without loading it. Activate
     * only over this phone's Soloist, then let the first Load carry the live
     * play/pause intention and the requested position in one operation. */
    fun handOverFromSoloist(device: String?, resume: Boolean) {
        if (!awaitingEngine) return
        returnedSoloistDevice = device
        if (device != null) keepsManualQueue = true
        val active = connectOwner()
        if (active != null && active != device && (!resume || playsThere())) {
            awaitingEngine = false
            engineQueueStale = true
            leaveTheMusicElsewhere()
            return
        }
        // Keep checking until Load even if Soloist has already left the
        // cluster. No non-empty device id matches an unknown renderer.
        returningFromSoloist = device.orEmpty()
        // Without a network there is nobody to tell, and the copy need not wait for an answer.
        if (active != null && networkPresent()) {
            runCatching { dev.lelonio.square.data.SpotifyNetworkPolicy.capture() }.getOrNull()?.let(::requestTakeOver)
        }
        // The parked player may still display a PC or a standby track.
        // This is a local Load, never a transport command on that projection.
        retireRemoteProjection()
        if (resume && focus.requestFocus()) {
            needsFocusOnEnginePlay = true
            setPlaybackIntent(true)
        }
        handOverToEngine()
    }

    /** A silent Soloist trial may already have activated its Connect device. */
    fun reclaimAfterSoloist() {
        if (isMirroring || !wantPlay) return
        runCatching { dev.lelonio.square.data.SpotifyNetworkPolicy.capture().dispatch(takeOverCommand) }
        // Activate is queued. A plain play can still see the previous device
        // in the cluster and be ignored until Spirc processes that activation.
        if (!playWhenReady && !waitsForQueueLoad && !awaitingEngine) {
            pushQueue(positionMs = positionMs.coerceAtLeast(0).toInt())
        }
    }

    /** Stop the local session without forwarding a pause to a device it was mirroring. */
    fun stopMirroring() {
        if (!isMirroring) return
        retireRemoteProjection()
        invalidateState()
    }

    /** Observation only; does not acquire focus or touch the native engine. */
    fun observeAirPodsFocus(changed: () -> Unit): java.io.Closeable = focus.observeAirPodsFocus(changed)
    val airPodsForeignDuckActive: Boolean get() = level.duck != 1f || focus.foreignAttenuationActive
    val airPodsAutomationLocal: Boolean get() = remote == null && standby == null && !released
    private val airPodsRxSequence = java.util.concurrent.atomic.AtomicLong()
    // Focus can arrive before the handler for a native pause already received.
    // That pause must veto a new resume ticket even before its UI state is applied.
    private val receivedPlaybackIntent = java.util.concurrent.atomic.AtomicReference<Pair<Long, Boolean>?>(null)
    private var airPodsPauseRxFloor = 0L
    private var airPodsOrigin: Long? = null
    private var airPodsPendingPause: Pair<Long, String>? = null
    private var airPodsAppliedPause: Long? = null
    // Own PLAY, same causal shape as the pause receipt: armed only by a dispatched origin,
    // confirmed only by a later engine "playing" of that track with no command in between.
    private var airPodsPlayRxFloor = 0L
    private var airPodsPendingPlay: Pair<Long, String>? = null
    private var airPodsAppliedPlay: Long? = null
    // Main-thread publication only: a native acknowledgement can correct Media3's position
    // at the same time as it confirms our PAUSE/PLAY. This is not authority for later ticks.
    private var airPodsPublishingAcknowledgement: Pair<Long, Boolean>? = null
    private val airPodsCommandObservers = java.util.concurrent.CopyOnWriteArraySet<() -> Unit>()
    val airPodsPauseReceipt: Long? get() = airPodsAppliedPause
    fun ownsAirPodsPause(effect: Long): Boolean =
        airPodsPendingPause?.first == effect || airPodsAppliedPause == effect
    /** Native confirmation of our own PLAY; never inferred from a coincident playing state. */
    val airPodsPlayReceipt: Long? get() = airPodsAppliedPlay
    /** Only the actual origin-bound command or its native confirmation, until override. */
    fun ownsAirPodsPlay(effect: Long): Boolean =
        airPodsPendingPlay?.first == effect || airPodsAppliedPlay == effect
    /** True only inside publication of the matching native ACK, until any intervening command. */
    fun isPublishingAirPodsAcknowledgement(effect: Long, wanted: Boolean): Boolean =
        airPodsPublishingAcknowledgement == (effect to wanted) &&
            (if (wanted) airPodsAppliedPlay == effect else airPodsAppliedPause == effect)
    fun observeAirPodsCommands(changed: () -> Unit): java.io.Closeable {
        airPodsCommandObservers.add(changed)
        return java.io.Closeable { airPodsCommandObservers.remove(changed) }
    }
    /** Application raw-command ingress, including SimpleBasePlayer's same-state no-op calls. */
    fun recordAirPodsApplicationCommand() = airPodsOverride()
    private fun airPodsOverride() {
        airPodsPendingPause = null; airPodsAppliedPause = null
        airPodsPendingPlay = null; airPodsAppliedPlay = null
        airPodsCommandObservers.forEach { runCatching { it() } }
    }
    /** Scoped origin reaches the actual local command branch, never Connect/resumeHere. */
    fun applyAirPodsPlayback(effect: Long, wanted: Boolean): Boolean {
        if (!airPodsAutomationLocal || awaitingEngine || playbackState != Player.STATE_READY) return false
        airPodsOrigin = effect
        try { handleSetPlayWhenReady(wanted) } finally { airPodsOrigin = null }
        return if (wanted) wantPlay && airPodsPendingPlay?.first == effect
            else airPodsPendingPause?.first == effect
    }



    /**
     * The account's last playback, kept after the device doing it let go.
     *
     * Connect goes to standby when the device that was playing disconnects: the
     * account stops naming an active one and keeps the track it was left at.
     * What this side did then was fall back to its own queue, so a phone that
     * had not played since the morning went back to the morning's song while the
     * account was plainly still on the one the tablet had been paused at. The
     * last track belongs to the account, not to each device, and this is where
     * the account's is held.
     *
     * Always paused, whatever it last said: whoever was playing it is gone.
     * Taken here ([resumeAccount]), its button is this side's own, as for the
     * queue of this phone; see [remoteState].
     */
    private var standby: dev.lelonio.square.data.RemotePlayback? = null
        set(value) {
            field = value
            if (value == null) resuming = null
        }

    /**
     * The Play that takes [standby] here, for as long as it is wanted. It leaves
     * from a queue of commands, where one for the device that let go may still
     * be waiting for its answer: a pause goes straight to the engine, and the
     * Play that came after it had the music start on its own (E-3).
     */
    @Volatile private var resuming: Any? = null

    /**
     * The playback being mirrored — another device's, or the account's.
     *
     * Both are drawn the same way and for the same reason; only the far end of
     * the transport buttons differs, and that is [onRemote]'s business.
     */
    private val mirrored: dev.lelonio.square.data.RemotePlayback?
        get() = if (!dev.lelonio.square.data.SpotifyNetworkPolicy.isCurrent(remoteRevision)) null else remote ?: standby

    /**
     * Takes the account's last track off the screen, this queue's own being back.
     *
     * The cached item goes with it: it describes one track from somewhere else,
     * and left in place it would stand in for the whole playlist the local half
     * is about to draw.
     */
    private fun dropStandby() {
        if (standby == null) return
        standby = null
        onQueueChanged()
    }

    /**
     * Called with a track the engine is playing that this queue does not hold.
     *
     * Another client can point this device at anything: a track from a playlist
     * that was never opened here, with no transfer and no cluster update to
     * announce it, since the account does not describe a device to itself. The
     * engine simply starts playing something else, and this side went on
     * showing the track it thought was current. Set by the service, which is
     * the half that can resolve a context.
     */
    var onUnknownTrack: ((String) -> Unit)? = null

    /**
     * Called each time the engine says it is playing, with the song. The
     * service listens while this player is parked behind a file or a video: a
     * song sent from a PC starts here all the same, and one of the two has to
     * stop (R-1).
     */
    var onEnginePlaying: ((String) -> Unit)? = null

    /** Another device of the account asked for this volume here, raw 0..65535. */
    var onConnectVolume: ((Int) -> Unit)? = null

    /**
     * Whether releasing this player also shuts the engine down. True on the phone, where the
     * player and the engine live and die together. The watch sets it false: there the engine is
     * shared by leases (the download queue holds one too) and only the last one out stops it.
     */
    var shutdownEngineOnRelease: Boolean = true

    /**
     * Whether music the engine starts by itself — a Spotify Connect transfer, another device
     * pointing this one at a song — takes audio focus here, as a play pressed on this side does.
     *
     * Off on the phone, where it has its own way of picking up a transfer. On the watch, where a
     * handoff is the usual way music arrives, without it nothing listened for "becoming noisy": the
     * earbuds disconnecting moved the song to the speaker instead of pausing it, and a call did
     * not pause it either.
     */
    var takeFocusOnEnginePlay: Boolean = false

    // Once local playback has used focus, a later Connect resume must acquire
    // it again after a native pause released it, on the phone as on the watch.
    private var needsFocusOnEnginePlay = false

    /** The last one handed over, so a run of events asks for it once. */
    private var unknownAsked: String? = null

    /**
     * The queue around the other device's track, as the account publishes it.
     *
     * Drawn as the playlist behind [remoteState], so the queue panel and every
     * controller see what is coming over there rather than a list of one. Held
     * beside [remote] rather than inside it because the two arrive on
     * different updates and the second must not throw the first away.
     */
    private var remoteQueue = dev.lelonio.square.data.RemoteQueue()

    private var remoteRevision = -1L
    private fun retireRemoteProjection() {
        remote = null
        standby = null
        remoteQueue = dev.lelonio.square.data.RemoteQueue()
        onQueueChanged()
    }

    /** Temporary filter for a device this player is handing off to locally. */
    var ignoreRemoteProjection: ((String) -> Boolean)? = null

    fun showRemote(
        playback: dev.lelonio.square.data.RemotePlayback?,
        queue: dev.lelonio.square.data.RemoteQueue = dev.lelonio.square.data.RemoteQueue(),
    ) {
        if (released || (queueLoadPending && takeOverUntil != 0L)) return
        if (playback != null && (playback.deviceId == returnedSoloistDevice ||
                ignoreRemoteProjection?.invoke(playback.deviceId) == true)) return
        if (playback != null && android.os.SystemClock.uptimeMillis() < ignoreRetiredProjectionUntil &&
            !runCatching { elsewhereCommand() }.getOrDefault(true)
        ) return
        // Another device has the music now: a skip held here while paused
        // (C15) belongs to a queue that is no longer the one playing, and sent
        // later it would pull the engine back to a track left behind. First,
        // whatever else this report leads to.
        if (playback != null) dropDeferredSkip()
        if (dev.lelonio.square.data.SpotifyNetworkPolicy.manual.value) {
            retireRemoteProjection(); invalidateState(); return
        }
        remoteRevision = dev.lelonio.square.data.SpotifyNetworkPolicy.revision
        val was = mirrored
        if (remoteQueue != queue) {
            remoteQueue = queue
            cachedPlaylist = null
        }
        if (playback != null) airPodsOverride()
        remote = playback
        // Remote ownership revokes even an unacknowledged local restore. A later
        // return to local playback cannot revive that old command's checkpoint.
        if (playback != null) {
            listeningOccurrence.nativeEvent("remote", playback.uri, this.queue.currentIndex, remote = true)
        }
        // Nothing is playing anywhere: the device that was has let go and this
        // phone is silent. What it was on is the account's last word, and it is
        // kept rather than thrown away; see [standby].
        //
        // "Silent" has to mean all four of these. The account can stop naming an
        // active device because the listener has just tapped a track here, and
        // the tap arrives before the sound does: with only the reported state to
        // go on, the song they chose was covered up by the one they had left
        // behind in the other room.
        val quiet = !sounding && !playWhenReady && !wantPlay && !ownQueuePending
        // One that is being taken here already is left alone: nobody else has it.
        val account = standby
        if (playback != null) standby = null
        else if (quiet) standby = was?.copy(playing = false)
        // And one somebody has taken before it played here is over with: the engine, empty, has no word for that.
        if (playback != null && account != null) {
            if (awaitedOutside == account.uri) forgetFailedLoad()
            if (wantPlay && !enginePlays) stopWaiting()
        }
        if (was?.uri != mirrored?.uri) cachedPlaylist = null
        invalidateState()
    }

    /**
     * Shows what the account was last on, with no device doing it.
     *
     * The other half of [showRemote]. This side keeps the last live mirror by
     * itself, which covers the device that lets go while the app is watching;
     * it cannot cover an app opened afterwards, because there was never a live
     * one here to keep. That answer is in the cluster — the account keeps the
     * track long after it stops naming an active device — and reading the
     * cluster belongs to the half that already does it, so it arrives here.
     */
    fun showAccountLast(playback: dev.lelonio.square.data.RemotePlayback?) {
        if (released || remote != null || dev.lelonio.square.data.SpotifyNetworkPolicy.manual.value) return
        // The same four as above: a track of the account's never stands in
        // front of one this phone is in the middle of taking on.
        if (sounding || playWhenReady || wantPlay || ownQueuePending) return
        val wanted = playback?.takeIf { it.uri.isNotEmpty() }?.copy(playing = false)
        if (wanted?.uri == standby?.uri) return
        standby = wanted
        remoteRevision = dev.lelonio.square.data.SpotifyNetworkPolicy.revision
        onQueueChanged()
        invalidateState()
    }

    /**
     * What the transport buttons act on: the other device, or this one.
     *
     * A command sent to the wrong end is worse than a command that fails, since
     * it moves music the listener is not hearing.
     */
    private fun onRemote(what: String, command: (String) -> Unit): Boolean {
        if (dev.lelonio.square.data.SpotifyNetworkPolicy.manual.value) retireRemoteProjection()
        if (remote == null) return false
        val target = remoteTarget ?: return false
        offThread {
            if (remoteTarget !== target) return@offThread
            runCatching { command(target.id) }
                .onFailure { android.util.Log.w("SquarePlayer", "$what did not reach it", it) }
        }
        return true
    }

    override fun getState(): State {
        if ((remoteValue != null || standby != null) && !dev.lelonio.square.data.SpotifyNetworkPolicy.isCurrent(remoteRevision)) retireRemoteProjection()
        ensureCover()
        mirrored?.let { return remoteState(it) }

        val items = queue.items

        // Media3 refuses a playing state with nothing to play, and says so by
        // throwing out of this method: "Empty playlist only allowed in
        // STATE_IDLE or STATE_ENDED", on the main thread, taking the app with
        // it. The two can come apart for a moment whenever the engine is
        // playing something this side has not been told about yet, which is
        // what taking playback back from another device does. Idle is the
        // honest answer while the queue is empty, and the next event, once the
        // queue has arrived, corrects it.
        val reportedState = if (items.isEmpty()) Player.STATE_IDLE else playbackState

        val builder = State.Builder()
            .setAvailableCommands(COMMANDS)
            .setPlaybackState(reportedState)
            .setPlayWhenReady(
                playWhenReady || (reportedState == Player.STATE_BUFFERING && wantPlay),
                Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
            )
            .setContentPositionMs(positionMs)
            .setRepeatMode(repeatMode)
            .setShuffleModeEnabled(shuffleEnabled)
            .setPlaybackParameters(playbackParameters)

        if (items.isNotEmpty()) {
            val current = queue.currentIndex.coerceIn(0, items.lastIndex)
            builder.setPlaylist(withStatus(playlistSnapshot(), current)).setCurrentMediaItemIndex(current)
        }
        return builder.build()
    }

    /**
     * What the locked phone says while no music comes, or null: put before the
     * title in the *display* title of the song (A-4, 22/12).
     *
     * The media card of Android 13 and later draws no other line of ours: it
     * takes the display title, or else the title, and the artist, all from the
     * session (SystemUI, MediaDataManager). Title and artist stay as they are
     * for whoever reads them (a car's radio, a scrobbler), and so does the item
     * in the queue: only the metadata of what is playing carries it, while it is
     * not.
     */
    var statusLine: CharSequence? = null
        set(value) {
            if (field == value) return
            field = value
            invalidateState()
        }

    private fun withStatus(items: List<MediaItemData>, current: Int): List<MediaItemData> {
        val line = statusLine ?: return items
        return items.mapIndexed { index, item ->
            if (index != current) return@mapIndexed item
            val song = item.mediaItem.mediaMetadata
            item.buildUpon().setMediaMetadata(song.buildUpon()
                .setDisplayTitle(listOfNotNull(line, song.title).joinToString(" · "))
                // Once there is a display title, whoever draws the short description of the session (a car, the
                // system's controls) takes the line under it from here, and lost the artist (A2-14).
                .setSubtitle(song.subtitle ?: song.artist).build()).build()
        }
    }

    /**
     * The playlist as Media3 items, rebuilt only when the queue actually changes.
     *
     * `getState` runs on every `invalidateState`, which includes each position
     * update while playing. Rebuilding a 50-track playlist twice a second
     * allocates several hundred objects per second describing data that did not
     * change — enough GC churn to make the audio stutter. The cache is dropped
     * by [onQueueChanged] at the few points that mutate the queue.
     */
    /**
     * The same shape of state, describing a device in another room.
     *
     * One item rather than the whole queue: the account publishes what is
     * playing, not the list behind it, and inventing the rest would be inventing
     * a queue this app cannot skip through anyway.
     */
    private fun remoteState(playback: dev.lelonio.square.data.RemotePlayback): State {
        // The window the account publishes, when it holds the track being
        // played; a list of one otherwise. The current item is always built
        // from the playback itself, which carries the duration and whatever
        // the service has looked up about it.
        val window = remoteQueue.takeIf { queue ->
            queue.current?.uri == playback.uri && queue.items.isNotEmpty()
        }
        val playlist = cachedPlaylist ?: buildList {
            if (window == null) {
                add(remoteItem(0, playback.uri, playback.title, playback.artist, playback.album, playback.coverUrl, playback.durationMs))
            } else {
                window.items.forEachIndexed { index, item ->
                    if (index == window.index) {
                        add(remoteItem(index, playback.uri, playback.title, playback.artist, playback.album, playback.coverUrl,
                            playback.durationMs, item.explicit))
                    } else {
                        add(remoteItem(index, item.uri, item.title, item.artist, item.album, item.coverUrl,
                            item.durationMs, item.explicit))
                    }
                }
            }
        }.also { cachedPlaylist = it }
        val current = if (window == null) 0 else window.index.coerceIn(0, playlist.lastIndex)

        // The other device's volume, as Spotify's own app offers it (R12, from
        // Square 6de91320): the session says it is playing remotely, so the
        // phone's volume keys and its volume panel move that device's volume
        // instead of this phone's. Only for a device that is really playing
        // elsewhere: the account's last track with nobody playing it (standby)
        // has no device to turn up, and Soloist's own device is this phone,
        // whose volume is Android's (S3-S5).
        val volume = remoteVolumeSteps(playback)
        // The account's last song has no device: its button says what this phone is asked for, and the time runs with
        // the music (E-2).
        val here = remote == null
        val playing = if (here) playWhenReady || playbackState == Player.STATE_BUFFERING && wantPlay else playback.playing
        val sounds = playing && (!here || playbackState == Player.STATE_READY)
        val builder = State.Builder()
        if (volume != null) {
            builder
                .setDeviceInfo(
                    androidx.media3.common.DeviceInfo.Builder(androidx.media3.common.DeviceInfo.PLAYBACK_TYPE_REMOTE)
                        .setMinVolume(0)
                        .setMaxVolume(LibrespotConnect.REMOTE_VOLUME_STEPS)
                        .build(),
                )
                .setDeviceVolume(volume)
        }
        return builder
            .setAvailableCommands(if (volume != null) REMOTE_COMMANDS else COMMANDS)
            .setPlaybackState(if (playing && !sounds) Player.STATE_BUFFERING else Player.STATE_READY)
            .setPlayWhenReady(playing, if (here) Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
                else Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE)
            // A position that keeps moving on its own, which the local half does
            // not need: there the engine reports where it is once a second and
            // each report rebuilds this state. A cluster update is not a
            // heartbeat — Spotify sends one when something changes and then says
            // nothing for as long as the track simply plays — so a fixed number
            // here left the seek bar, the notification and every media
            // controller stopped dead on a song that was plainly still going.
            .setContentPositionMs(
                if (sounds) {
                    PositionSupplier.getExtrapolating(playback.positionMs, 1f)
                } else {
                    PositionSupplier.getConstant(playback.positionMs)
                },
            )
            .setRepeatMode(
                when {
                    playback.repeatTrack -> Player.REPEAT_MODE_ONE
                    playback.repeatContext -> Player.REPEAT_MODE_ALL
                    else -> Player.REPEAT_MODE_OFF
                },
            )
            .setShuffleModeEnabled(playback.shuffle)
            .setPlaylist(if (here) withStatus(playlist, current) else playlist)
            .setCurrentMediaItemIndex(current)
            .build()
    }

    /** What the other device's volume was just set to, shown until the account says it too (R12). */
    private var remoteVolumeShown: Pair<String, Int>? = null
    private class RemoteVolume(val target: RemoteTarget, val raw: Int)
    private val pendingRemoteVolume = java.util.concurrent.atomic.AtomicReference<RemoteVolume?>()
    private val forgetShownVolume = Runnable {
        if (released) return@Runnable
        remoteVolumeShown = null
        invalidateState()
    }

    /**
     * The other device's volume in [LibrespotConnect.REMOTE_VOLUME_STEPS] steps, or null when the
     * keys stay this phone's: no device playing elsewhere, Soloist's device
     * (this phone), or a device whose volume the account does not publish.
     */
    private fun remoteVolumeSteps(playback: dev.lelonio.square.data.RemotePlayback): Int? {
        val live = remote ?: return null
        if (live.deviceId != playback.deviceId || live.deviceId.isEmpty()) return null
        if (remoteIsThisPhone(live.deviceId)) return null
        val raw = publishedRemoteVolume(live.deviceId) ?: return null
        remoteVolumeShown?.let { (id, steps) -> if (id == live.deviceId) return steps }
        return LibrespotConnect.remoteVolumeToSteps(raw)
    }

    private fun publishedRemoteVolume(id: String): Int? =
        runCatching { remoteDeviceVolume(id) }.getOrNull()?.takeIf { it in 0..65_535 }

    /** Sends the other device a volume in steps; false when the keys are this phone's. */
    private fun setRemoteVolume(steps: Int): Boolean {
        val playback = remote ?: return false
        if (remoteVolumeSteps(playback) == null) return false
        val route = remoteTarget ?: return false
        val target = steps.coerceIn(0, LibrespotConnect.REMOTE_VOLUME_STEPS)
        remoteVolumeShown = playback.deviceId to target
        handler.removeCallbacks(forgetShownVolume)
        handler.postDelayed(forgetShownVolume, LibrespotConnect.REMOTE_VOLUME_HOLD_MS)
        val change = RemoteVolume(route, LibrespotConnect.remoteVolumeToRaw(target))
        pendingRemoteVolume.set(change)
        offThread {
            if (!pendingRemoteVolume.compareAndSet(change, null) ||
                remoteIsThisPhone(route.id) || publishedRemoteVolume(route.id) == null || remoteTarget !== route
            ) return@offThread
            runCatching { remoteVolumeCommand(route.id, change.raw) }
                .onFailure { android.util.Log.w("SquarePlayer", "volume did not reach it", it) }
        }
        invalidateState()
        return true
    }

    override fun handleSetDeviceVolume(deviceVolume: Int, flags: Int): ListenableFuture<*> {
        setRemoteVolume(deviceVolume)
        return Futures.immediateVoidFuture()
    }

    override fun handleIncreaseDeviceVolume(flags: Int): ListenableFuture<*> {
        remote?.let(::remoteVolumeSteps)?.let { setRemoteVolume(it + 1) }
        return Futures.immediateVoidFuture()
    }

    override fun handleDecreaseDeviceVolume(flags: Int): ListenableFuture<*> {
        remote?.let(::remoteVolumeSteps)?.let { setRemoteVolume(it - 1) }
        return Futures.immediateVoidFuture()
    }

    /** One entry of the other device's queue, as Media3 wants it. */
    private fun remoteItem(
        index: Int,
        uri: String,
        title: String,
        artist: String,
        album: String,
        coverUrl: String,
        durationMs: Long,
        explicit: Boolean = false,
    ): MediaItemData =
        MediaItemData.Builder("$index $uri")
            .setMediaItem(
                MediaItem.Builder()
                    .setMediaId(uri)
                    .setUri(uri)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(title)
                            .setArtist(artist)
                            .setAlbumTitle(album)
                            .setArtworkUri(coverUrl.takeIf { it.isNotEmpty() }?.let(android.net.Uri::parse))
                            // The length and the rating a row of the queue shows, when they are known: the cluster
                            // carries neither, and they come with the names that had to be looked up (B-18).
                            .setDurationMs(durationMs.takeIf { it > 0 })
                            .setExtras(if (explicit) android.os.Bundle().apply {
                                putBoolean(dev.lelonio.square.ui.EXTRA_EXPLICIT, true)
                            } else null)
                            .setIsBrowsable(false)
                            .setIsPlayable(true)
                            .build(),
                    )
                    .build(),
            )
            .apply { if (durationMs > 0) setDurationUs(durationMs * 1000) }
            .setIsSeekable(true)
            .build()

    /**
     * Moves the other device to an entry of its queue.
     *
     * Forward is a skip that names the track. Backward has to restart the
     * context at that track, which only works when there is a real context to
     * restart; a bare list falls back to one step back, which is at least the
     * right direction.
     */
    private fun remoteJumpTo(index: Int): Boolean {
        val target = remote ?: return false
        val window = remoteQueue
        val item = window.items.getOrNull(index) ?: return false
        if (index == window.index) return false
        val forward = index > window.index
        val context = target.realContext
        onRemote(if (forward) "skip to" else "play from") { id ->
            when {
                forward -> dev.lelonio.square.data.RemoteConnect.skipToNext(id, item)
                context != null -> dev.lelonio.square.data.RemoteConnect.playFrom(id, context, item)
                else -> dev.lelonio.square.data.RemoteConnect.previous(id)
            }
        }
        return true
    }

    /**
     * Puts a track into the other device's queue.
     *
     * One command per track and nothing read first, which is what makes this
     * the easy one of the three: `add_to_queue` carries the track on its own
     * and the device decides where a queued track goes, so two of them sent
     * together cannot tread on each other.
     */
    private fun remoteQueueAdd(mediaItems: List<MediaItem>): ListenableFuture<*> {
        val uris = mediaItems.map { it.mediaId }.filter { it.startsWith("spotify:") }
        if (uris.isEmpty()) return Futures.immediateVoidFuture()
        onRemote("queue") { id ->
            uris.forEach { dev.lelonio.square.data.RemoteConnect.addToQueue(id, it) }
        }
        return Futures.immediateVoidFuture()
    }

    /** Submits once to the current mirror. Connect's receipt can precede its queue publication. */
    fun enqueueOnRemote(
        uri: String,
        admit: (() -> Unit) -> Unit,
    ): ListenableFuture<Boolean>? {
        if (remote == null) return null
        val target = checkNotNull(remoteTarget)
        val permit = dev.lelonio.square.data.SpotifyNetworkPolicy.capture()
        val admitBy = android.os.SystemClock.elapsedRealtime() + 5_000L
        return Futures.submit(java.util.concurrent.Callable {
            dev.lelonio.square.data.RemoteConnect.addToQueueWithReceipt(target.id, uri, permit, { enter ->
                admit {
                    check(remoteTarget === target) { "Connect destination changed" }
                    check(android.os.SystemClock.elapsedRealtime() < admitBy) { "Connect dispatch expired" }
                    enter()
                }
            }, remoteQueueCommand)
        }, remoteCommands)
    }

    /** Takes a track out of the other device's queue; see [remoteQueueMove]. */
    private fun remoteQueueRemove(fromIndex: Int, toIndex: Int): ListenableFuture<*> {
        val item = remoteQueueRow(fromIndex, toIndex) ?: return Futures.immediateVoidFuture()
        onRemote("queue remove") { id ->
            dev.lelonio.square.data.RemoteConnect.removeFromQueue(id, item)
        }
        return Futures.immediateVoidFuture()
    }

    /**
     * Moves a track within the other device's queue.
     *
     * The row is named to the device by the track it should end up in front of,
     * rather than by a number. A number counts in this phone's copy of a list
     * that belongs somewhere else, and by the time the command lands that copy
     * can be a track out of date — the device having simply moved on — which is
     * exactly the case where a number lands on the wrong row and a neighbour
     * still means what it said. Nothing in front means the end of the queue.
     */
    private fun remoteQueueMove(
        fromIndex: Int,
        toIndex: Int,
        newIndex: Int,
    ): ListenableFuture<*> {
        val item = remoteQueueRow(fromIndex, toIndex) ?: return Futures.immediateVoidFuture()
        // Only into what is still to come. `set_queue` hands the device two
        // lists split at the track it is playing, and the half in front of that
        // track is history over there as much as it is here.
        if (newIndex <= remoteQueue.index) return Futures.immediateVoidFuture()
        // Counted in the list with the row already taken out, which is what
        // `newIndex` means; see [PlayQueue.move].
        val before = remoteQueue.items.toMutableList()
            .apply { removeAt(fromIndex) }
            .getOrNull(newIndex)
        onRemote("queue move") { id ->
            dev.lelonio.square.data.RemoteConnect.moveInQueue(id, item, before)
        }
        return Futures.immediateVoidFuture()
    }

    /**
     * The one row an edit is allowed to name, or null.
     *
     * One row, and it has to be a row that is still coming.
     *
     * One, because `set_queue` rewrites the whole list from the picture the
     * account last published: two of them sent together are both built on that
     * same picture, and the second quietly undoes the first. The panel only
     * ever takes out or moves a single row, so a wider range is refused rather
     * than half-honoured.
     *
     * Coming, because the current track is not in the queue — it is the thing
     * the queue is behind — and what is before it is history.
     */
    private fun remoteQueueRow(
        fromIndex: Int,
        toIndex: Int,
    ): dev.lelonio.square.data.RemoteQueueItem? {
        if (toIndex != fromIndex + 1) {
            android.util.Log.w(
                "SquarePlayer",
                "will not edit $fromIndex..$toIndex of another device's queue at once",
            )
            return null
        }
        if (fromIndex <= remoteQueue.index) return null
        return remoteQueue.items.getOrNull(fromIndex)
    }

    private fun playlistSnapshot(): List<MediaItemData> =
        cachedPlaylist ?: queue.items
            .mapIndexed(::toMediaItemData)
            .also { cachedPlaylist = it }

    /**
     * Puts a saved tempo and pitch back without routing through the output
     * again — the service has already applied them there.
     */
    fun restorePlaybackParameters(speed: Float, pitch: Float) {
        playbackParameters = androidx.media3.common.PlaybackParameters(speed, pitch)
        invalidateState()
    }

    /**
     * Tempo and pitch changes.
     *
     * Note the engine keeps reporting position in *decoded* time, so at a speed
     * other than 1.0 the reported position and the wall clock drift apart. Left
     * as it is deliberately: the alternative is scaling every position the engine
     * sends, which would put the seek bar and the engine's own idea of the track
     * out of step and break seeking.
     */
    override fun handleSetPlaybackParameters(
        playbackParameters: androidx.media3.common.PlaybackParameters,
    ): ListenableFuture<*> {
        this.playbackParameters = playbackParameters
        onSpeedAndPitch(playbackParameters.speed, playbackParameters.pitch)
        AudioEffects.rememberSpeedAndPitch(playbackParameters.speed, playbackParameters.pitch)
        return Futures.immediateVoidFuture()
    }

    /**
     * A command to the engine, whose failure is not the app's death.
     *
     * These run inside Media3's own call stack — a controller pressing play in
     * the notification ends up here — and Media3 does not catch anything. An
     * engine that has lost its Connect channel answers "channel closed", the
     * JNI boundary turns that into an exception, and the exception came out of
     * the main looper with the process behind it. Observed after a skip:
     *
     *     java.lang.IllegalStateException: play failed: Internal error { channel closed }
     *         at NativeBridge.nativePlay(Native Method)
     *         at LibrespotPlayer.handleSetPlayWhenReady
     *
     * A failed transport command should cost the command.
     */
    /**
     * Sends one command to the engine, and says so loudly when it does not land.
     *
     * At error level rather than warning, because there is no such thing as a
     * harmless transport command that failed: the user pressed something and it
     * did not happen. This was a warning, which is how "pause does nothing and
     * the music keeps playing" stayed invisible in the log for so long.
     *
     * The engine itself now falls back to the player when the Connect layer
     * refuses a command, so reaching this line means both paths failed and
     * playback is genuinely beyond the app's reach.
     */
    private inline fun engine(what: String, command: () -> Unit) {
        runCatching(command)
            .onFailure { android.util.Log.e("SquarePlayer", "$what did not reach the engine", it) }
    }

    /** Whether the engine says its Connect device is gone; false if it cannot answer. */
    private val deviceGone: Boolean
        get() = runCatching { sessionLost() }.getOrDefault(false)

    /**
     * Whether the queue is this side's to advance.
     *
     * The Connect device advances at the end of a track it loaded or adopted,
     * and only then. Without a device — the first handshake still being made,
     * a session that died, no network — the engine plays whatever it is given
     * straight from the player, and the track after it is this side's to ask
     * for; see [advanceOffline]. The same is true for the moment between a
     * track loaded that way and the device adopting it. Read at the moment the
     * question arises rather than kept, because the answer changes with every
     * load and every reconnection.
     */
    private val offline: Boolean
        get() = runCatching { !queueIsAdopted() }.getOrDefault(true)

    /**
     * Runs `then` on the looper, nudging the engine to get its Connect device
     * back if it has lost it.
     *
     * The nudge is all it is. The engine builds sessions on its own, in the
     * background, and keeps the player — and the music — across every one of
     * them; a command that arrives without a device goes straight to that
     * player and the device is told what it missed when it is back. Nothing
     * here waits for a handshake any more, which is what used to freeze the
     * screen and the sound together on a weak signal.
     */
    private fun withDevice(then: () -> Unit) {
        if (deviceGone) {
            runCatching { NativeBridge.reconnect(force = false) }
        }
        handler.post { if (!released) then() }
    }

    /**
     * Asks for the Connect device back if it has been lost, with no command to carry.
     *
     * Being in the account's device list is not a consequence of being used: a
     * phone that has lost its Connect device stays missing from every other
     * client's list until somebody presses something *here*, which is exactly
     * backwards — the reason to look at the list is usually that you are not
     * holding the phone. So the repair is asked for on a timer as well; see
     * PlaybackService. Cheap when nothing is wrong, and safe while the music
     * plays: a rebuilt session goes underneath the player, not in place of it.
     */
    fun ensureDevice() {
        if (released || !deviceGone) return
        runCatching { NativeBridge.reconnect(force = false) }
    }

    /**
     * Told what came of a handshake; set by the service, which is the half
     * that shows it. See NativeBridge.SESSION_CONNECTED and friends.
     */
    var onSession: ((Long) -> Unit)? = null

    // ------------------------------------------------- the cover in the shade

    /**
     * Album art for the phone's own media panel, carried as bytes.
     *
     * The metadata has always named the cover with a URL, and the platform
     * session has always shown no picture at all: `dumpsys media_session` gives
     * `description=…, null` for the icon, online and off. Whatever is failing
     * between Media3 and the system's loader, a URL is a request the system has
     * to make on our behalf — and offline it is one it cannot make, and one
     * pointing into this app's private storage is one it is not allowed to make.
     *
     * Bytes sidestep all of it. The picture travels in the metadata, so the
     * notification and the quick settings panel draw it without asking anyone,
     * with no connection and no permission.
     *
     * Only the cover of what is playing is ever loaded, and at most three are
     * kept: the whole playlist's worth would cross the binder on every state
     * change, and a fifty-track queue of embedded JPEGs is how a media session
     * dies of TransactionTooLargeException.
     */
    private val covers = object : LinkedHashMap<String, ByteArray>(0, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, ByteArray>) = size > 3
    }

    private var coverLoading: String? = null
    private val coverOwnerAlive = java.util.concurrent.atomic.AtomicBoolean(true)

    /** Fetches the current track's cover, once, off the looper. */
    private fun ensureCover() {
        val wanted = queue.items
            .getOrNull(queue.currentIndex)
            ?.artworkUri
            ?.toString()
            ?.takeIf { it.isNotEmpty() }
            ?: return
        if (covers.containsKey(wanted) || coverLoading == wanted) return
        // Capture before starting the worker. No fresh permit may be borrowed after ON -> OFF.
        val permit = runCatching { dev.lelonio.square.data.SpotifyNetworkPolicy.capture() }.getOrNull()
        coverLoading = wanted

        Thread({
            if (!coverOwnerAlive.get()) return@Thread
            var remoteBytes = false
            val bytes = runCatching {
                // The copy kept beside a download first — it is the same
                // picture, it is already here, and offline it is the only one.
                dev.lelonio.square.download.DownloadExtras.fileOf(wanted, "art")
                    ?.takeIf { it.length() <= MAX_COVER_BYTES }
                    ?.readBytes()
                    ?: if (wanted.startsWith("file:")) dev.lelonio.square.io.HttpFetch.bytes(wanted, MAX_COVER_BYTES)
                    else permit?.let { remoteBytes = true; dev.lelonio.square.io.HttpFetch.bytes(wanted, MAX_COVER_BYTES, it) { coverOwnerAlive.get() } }
            }.getOrNull()?.takeIf { it.isNotEmpty() }

            handler.post {
                if (released || coverLoading != wanted) return@post
                coverLoading = null
                if (bytes == null) return@post
                // Remote bytes already in flight may drain, but cannot publish under a revoked lease.
                fun publish() {
                    covers[wanted] = bytes
                    onQueueChanged()
                    invalidateState()
                }
                if (remoteBytes) {
                    try { checkNotNull(permit).admit { publish() } }
                    catch (_: dev.lelonio.square.data.SpotifyNetworkPolicy.Offline) { }
                } else publish()
            }
        }, "square-cover").start()
    }

    var queueRevision: Long = 0L
        private set

    /** Call after any queue mutation, before [invalidateState]. */
    private fun onQueueChanged() {
        queueRevision++
        cachedPlaylist = null
    }

    /**
     * Where the engine actually is in the queue; -1 until it says.
     *
     * Kept apart from [PlayQueue.currentIndex], which now moves as soon as the
     * user asks rather than when the engine catches up.
     */
    /**
     * Whether the listener has asked for sound, as opposed to whether there is
     * any yet.
     *
     * Commands and accepted native play/pause events keep this current; focus
     * also changes it synchronously, before its native pause is acknowledged.
     * [playWhenReady] only follows engine events, so it can still say playing
     * after the listener has pressed pause. It cannot authorize a load. A
     * tap on a track sends "load this" and "play" one after the other, the load
     * is deferred by the fade, and the play lands on an engine that has not been
     * given the new queue yet. With only the reported state to go on the load
     * then went out as paused, and the tapped track sat there selected and
     * silent.
     */
    private var wantPlay = false
    private var playbackIntentRxFloor = 0L

    /** Paused, here or elsewhere, since a song last began. Its list may still be being read ([adopt]). */
    private var pausedSince = false

    /** The engine's last word was that it plays, whichever song: it has music, and confirms a pause of it. */
    private var enginePlays = false

    /** Where the engine last said it was, and in which song: null once it is loading another, or holds none (E-10). */
    private var enginePlace: Pair<String, Long>? = null

    private fun setPlaybackIntent(wanted: Boolean) {
        // A native pause revokes a still-unacknowledged recovery. A later explicit play
        // must send the current queue anew rather than play an abandoned native load.
        if (!wanted && ownQueuePending) engineQueueStale = true
        val changed = wantPlay != wanted
        wantPlay = wanted
        if (!wanted) resuming = null
        pausedSince = !wanted
        // The engine confirms a pause of music it has (player.rs, handle_pause), be it the song a new one is about to
        // take the place of. Of a song it is loading, or could not load, or has played to its end, it says nothing:
        // waited for, its word left the button on Pause for good, and each touch of it was one more pause (L-1, 22/12).
        if (!wanted && (playbackState == Player.STATE_BUFFERING || trackEnded) && !enginePlays) playWhenReady = false
        if (changed && loadFailed) onWaitingForSong?.invoke()
        // An event already received before this command describes the past,
        // even if its handler runs after the command on the player's looper.
        playbackIntentRxFloor = airPodsRxSequence.get()
    }

    private var engineIndex = -1

    /**
     * The song the engine says it is loading, while nothing has been heard of
     * any other since. What it then says did not load is the music itself, on
     * whatever row the screen is, and not a song it was fetching ahead of time
     * under the one that sounds (B-1).
     */
    private var engineLoads: String? = null

    /** The song the engine gave up on, and stays on: a bare Play does nothing there (R-3). Null once it says anything else. */
    private var gaveUpOn: String? = null

    /**
     * Whether the track the queue is on has actually started.
     *
     * A load is not a change of track. The engine fetches what is coming while
     * the current song plays, and each of those arrives here as a load: taken
     * as "the engine has moved on", the screen ran forward a song or two and
     * the one just started vanished from under the listener.
     *
     * A load still counts while nothing is sounding, and that case is the one
     * loads were followed for: a run of tracks the account cannot play is
     * loaded one after another with no play in between, and ignoring those
     * left the app behind the speaker.
     */
    private var sounding = false

    /**
     * True when the list the engine was given no longer matches ours.
     *
     * Spirc holds the track list it was loaded with and advances through it by
     * itself; there is no way to hand it an insertion. So a local edit is
     * invisible to it until the whole queue is loaded again, and until then its
     * "next" is not ours — which is why a skip cannot be delegated while this
     * is set.
     */
    private var engineQueueStale = false

    /**
     * True from the engine saying it stopped until it loads, plays or pauses a
     * track again: its player holds nothing, and Spirc no queue.
     *
     * Spotify takes the Connect device off an account left paused for a while
     * (another device, or none, becomes the active one), and Spirc answers by
     * stopping the player and forgetting the context. Play, next and previous
     * are all relative to a track the engine no longer has, and Spirc drops
     * them without a word: the song on screen stayed silent, "next" was a step
     * along an empty queue, and only a jump of two, which reloads, brought the
     * music back. While this is set those commands go out as a load of the
     * queue at the track the listener is on, from where it was left.
     *
     * Nothing is sent when this is set, only when the listener asks: the stop
     * may be another device taking the music, and that is not undone from here.
     *
     * Not [playbackState]: [handlePrepare] turns IDLE into BUFFERING, and Media3
     * prepares before every play. Not [engineQueueStale] either: a stop in the
     * middle of a load would leave that set, and the next one-step skip would
     * reload for nothing.
     */
    private var engineEmpty = false

    /**
     * The track on screen was heard to its end ("end_of_track") and nothing has
     * loaded, played or paused since. The stop that follows is the end of the
     * queue, repeat off: the next play starts that song over, not a second
     * before its end, where it played on for a moment and stopped again.
     */
    private var trackEnded = false

    /**
     * Goes up each time a song starts because the one before it ended: with
     * «repeat one» the song is the same, and nothing else tells one round from
     * the next (A-8).
     */
    var turn = 0
        private set
    private var endedSincePlaying = false

    /**
     * Gives an engine that holds nothing ([engineEmpty]) the queue, at the track
     * on screen and from where it was left. Callers have asked [musicElsewhere]
     * first.
     */
    private fun loadIntoEmptyEngine() {
        android.util.Log.i("SquarePlayer", "the engine holds nothing: loading the queue at ${queue.currentIndex}")
        pushQueue(positionMs = positionMs.coerceAtLeast(0).toInt())
    }

    /**
     * Another device has the account's playback, by the engine's own reckoning
     * (engine::elsewhere_active), and it is not Soloist on this phone.
     *
     * Asked wherever [engineEmpty] would load the queue playing. A load that
     * starts playing goes through with the account elsewhere (engine.rs,
     * load_queue_owned refuses only a paused one), and it takes the music back.
     * Until the service shows the other device here ([showRemote]), and on the
     * watch, where it never does, nothing else stood in the way: a play from a
     * headset, the car, the notification or the end of a call took the music
     * back from the PC. Choosing a track ([handleSetMediaItems]) stays the one
     * place where taking it back is what the listener meant.
     *
     * Soloist holding the account is not "elsewhere": librespot asked to play
     * then is the service bringing it back in Soloist's place. Told apart by
     * the device the engine names, from the same reading of the cluster that
     * says the music is elsewhere, and Soloist's id: not by what the screen
     * last drew (RemoteConnect.soloistActive), which follows the cluster a
     * moment late. In that moment a PC that had just taken the music from
     * Soloist lost it to a play from a headset. Manual offline mode has no
     * account to take anything from.
     */
    private fun musicElsewhere(): Boolean {
        val permit = runCatching { dev.lelonio.square.data.SpotifyNetworkPolicy.capture() }.getOrNull() ?: return false
        return runCatching {
            permit.dispatch {
                // One that was paused there has nothing to lose, and a Play pressed here gets its music (C-5).
                // Not known: it plays, and keeps it.
                dev.lelonio.square.data.RemoteConnect.isAnotherDevice(elsewhereDevice(), soloistDevice()) && playsThere()
            }
        }.getOrDefault(false)
    }

    /**
     * What was asked for goes nowhere, as a play does in the engine itself
     * (engine::play): the engine holds nothing and the music is on another
     * device, which keeps it. The button goes back to play, and the account's
     * state is asked for, so the screen shows that device and its buttons
     * drive it ([onRemote]). A skip held while paused stays held.
     */
    private fun leaveTheMusicElsewhere() {
        android.util.Log.i("SquarePlayer", "the engine holds nothing and another device has the music: leaving it there")
        setPlaybackIntent(false)
        handler.removeCallbacks(settleSkip)
        if (!deferredSkip) {
            skipPending = false
            skipInFlight = false
            handler.removeCallbacks(skipGaveUp)
        }
        onPlaybackActive(false)
        focus.abandonFocus()
        if (playbackState == Player.STATE_BUFFERING) playbackState = Player.STATE_IDLE
        invalidateState()
        refreshRemoteState()
    }

    /**
     * A stop received just before play was pressed, and handled after it: the
     * play went to an engine that was emptying (a bare play, dropped), and the
     * stop, older than the play, may not undo it. Left at that, the first tap
     * after waking the phone was silent, with the button on pause and the
     * focus held, and a call after it could take the music back from the PC.
     *
     * The queue goes over now, as the play would have sent it had the stop come
     * first; unless something already on its way carries the play (a load,
     * whose own events clear engineEmpty, or an engine still to come), or the
     * music is on another device, which keeps it. Nor when the play was not
     * for this queue at all: the account's last track taken here
     * ([resumeAccount], which loads nothing of this queue's) or another device
     * shown, whose buttons the play went to.
     */
    private fun emptiedUnderAPlay() {
        if (isRemotePlayback || standby != null) return
        if (queueLoadPending || ownQueuePending || awaitingEngine) return
        if (musicElsewhere()) {
            playbackState = Player.STATE_IDLE
            playWhenReady = false
            leaveTheMusicElsewhere()
            return
        }
        // A step still to settle lands where this load does: on the track on screen.
        handler.removeCallbacks(settleSkip)
        loadIntoEmptyEngine()
    }

    // ------------------------------------------------- a song that did not load

    /**
     * The engine gave up on the song on screen: it said "unavailable", and it
     * stays on it, loading for ever (R-3, 21/12). A bare play only leaves a mark
     * there, so what follows is a load of the queue at the place the song was
     * at: when play is pressed, when the session is back, and every so often
     * meanwhile. Only while the listener wants the music: a pause ends the
     * waiting, and nothing starts by itself afterwards.
     */
    private var loadFailed = false

    /** How many times the song on screen has failed in a row, and how often it was asked for again on its own. */
    private var failures = 0
    private var retries = 0

    /** A song already given up on since music was last heard: the next that fails is the network's fault (R-16). */
    private var passedOne = false

    /** Songs in a row the account cannot play at all, gone past since music was last heard. */
    private var unplayable = 0

    /** Wanted, and waiting for a network to bring it: the screens may say so. */
    val waitingForSong: Boolean get() = loadFailed && isLocalPlaybackRequested

    /**
     * The song that did not load, when it is none of this queue: Spotify's own
     * choice after the last one, whose list has not been read either. The
     * engine stays on it, and nobody asked for it again (C-6).
     */
    var awaitedOutside: String? = null
        private set

    /** Whether the music has been waited for long enough: it is not to start by itself any more. Set by the service. */
    var waitIsOver: () -> Boolean = { false }

    /** Told when [waitingForSong] may have changed. */
    var onWaitingForSong: (() -> Unit)? = null

    private val retryLoad = Runnable { loadAgain() }

    /** The account was asked, and has not answered in time. When it does, a moment later, that is the answer (A2-8). */
    private var wordAwaited = false
    private val scope = CoroutineScope(SupervisorJob() + handler.asCoroutineDispatcher())
    private var asking: Job? = null

    /** The network is back, or the session: the song that could not load is asked for again, now. */
    fun retryFailedLoad() {
        failures = 0
        retries = 0
        // A question put to the session that is gone may still be waiting for its answer.
        asking?.cancel()
        loadAgain()
    }

    private val waitsForFailedSong: Boolean
        get() = !released && loadFailed && isLocalPlaybackRequested && !focus.isPlaybackSuppressed &&
            !queueLoadPending && !awaitingEngine

    /**
     * Nobody has touched the phone: this is the one load that comes by itself, a
     * while after it was wanted. So the account is asked first who has the music
     * now, and nothing is loaded before it has answered ([AccountWord]). Without
     * a session there is nobody to ask, nor to have the song from, and one left
     * waiting in the engine would start with no question asked: its coming back
     * is told, and leads here again.
     */
    private fun loadAgain(said: Boolean = false) {
        if (!waitsForFailedSong || asking?.isActive == true) return
        wordAwaited = false
        // The phone may have slept through the end of the wait.
        if (waitIsOver()) return stopWaiting()
        asking = scope.launch {
            val answered = said || if (deviceGone) { ensureDevice(); false } else accountAnew()
            if (!waitsForFailedSong) return@launch
            if (!answered) {
                wordAwaited = !deviceGone
                return@launch askLater()
            }
            // A PC may have taken the music meanwhile: it keeps it. Soloist's own device, which the
            // account may go on naming for a while after its song has come back here, is no such thing.
            val owner = connectOwner()
            if (owner != null && owner != returnedSoloistDevice && musicElsewhere()) {
                leaveTheMusicElsewhere()
                return@launch
            }
            android.util.Log.i("SquarePlayer", "asking again for the song that did not load, ${queue.currentIndex}")
            if (awaitedOutside != null) askForOutside() else loadSameSongAgain()
        }
    }

    /** Its list first, as when the engine began it: [adopt] then loads it. Without an answer it is asked for again. */
    private fun askForOutside() {
        val account = standby
        if (account != null) takeAccountsSong(account) else awaitedOutside?.let { onUnknownTrack?.invoke(it) }
        askLater()
    }

    /** The song on screen, from where it was left: the same listen goes on, not another (B-11). */
    private fun loadSameSongAgain() {
        queue.items.getOrNull(queue.currentIndex)?.let { listeningOccurrence.goesOnWithNextLoad(it.uri) }
        pushQueue(positionMs = positionMs.coerceAtLeast(0).toInt(), ownedRestore = true)
    }

    /** Half a minute, a minute, and so on up to five. */
    private fun askLater() {
        handler.removeCallbacks(retryLoad)
        handler.postDelayed(retryLoad, (RETRY_FIRST_MS shl retries.coerceAtMost(4)).coerceAtMost(RETRY_MAX_MS))
        retries++
    }

    private fun forgetFailedLoad() {
        val was = loadFailed
        loadFailed = false
        wordAwaited = false
        awaitedOutside = null
        handler.removeCallbacks(retryLoad)
        if (was) onWaitingForSong?.invoke()
    }

    /**
     * The song on screen did not load, for want of a network or of an answer.
     *
     * Without a network it waits: the queue is not to run past every song of
     * the list in silence. With one, and a session to ask through, the song gets
     * a second try, then the next song its own; if that one fails as well it is
     * no song's fault, and the music stops there and waits (R-16). A song that
     * had begun is never left for the next: it has shown it can be played, and
     * whoever was listening to it wants the rest of it (A-9). Nor is one that
     * is none of this queue ([outside]): what comes after it is not here either.
     */
    private fun onLoadFailed(outside: String? = null) {
        loadFailed = true
        awaitedOutside = outside
        failures++
        handler.removeCallbacks(retryLoad)
        if (!wantPlay) return
        val online = networkPresent()
        val begun = positionMs > 0
        if (outside == null && online && !deviceGone && !begun && failures >= TRIES_PER_SONG && !passedOne &&
            queue.currentIndex < queue.items.lastIndex
        ) {
            passedOne = true
            // Nobody asked for the next one now: a PC that plays keeps its music.
            if (musicElsewhere()) leaveTheMusicElsewhere() else requestSkipTo(queue.currentIndex + 1, 0L)
            return
        }
        if (online && failures < TRIES_PER_SONG) handler.postDelayed(retryLoad, SECOND_TRY_MS) else askLater()
        onWaitingForSong?.invoke()
    }

    /** A song this account cannot play, and no Connect device on this queue to go past it. */
    private fun passUnplayable() {
        val next = queue.currentIndex + 1
        when {
            musicElsewhere() -> leaveTheMusicElsewhere()
            unplayable >= queue.items.size -> nothingPlayable()
            next <= queue.items.lastIndex -> requestSkipTo(next, 0L)
            repeatMode == Player.REPEAT_MODE_ALL -> requestSkipTo(0, 0L)
            else -> nothingPlayable()
        }
    }

    private fun nothingPlayable() {
        endOfQueue()
        sayNothingPlayable()
    }

    private fun sayNothingPlayable() {
        unplayable = 0
        (appContext as? CoreHost)?.let { host -> runCatching { host.onNothingPlayable() } }
    }

    /** A skip the user has made and the engine has not been told about yet. */
    private var skipPending = false

    /** A skip already handed to the engine, still to be confirmed by an event. */
    private var skipInFlight = false

    /**
     * A skip made while paused, held until play is pressed (C15, from Square
     * 24c12e9a).
     *
     * Every load is an audio key, and Spotify meters those per account: a
     * listener paging through the queue with the music paused was spending
     * one on every song they passed, none of which they heard, and the
     * refusals that followed landed on the song they finally pressed play on.
     * The screen moves at once; the engine is told when there is something to
     * hear: on play, or when another device starts this one playing.
     */
    private var deferredSkip = false

    /**
     * The track the engine was paused on when the skip was held: only that one
     * starting to play (from another device, a headset) is the listener going
     * on with the queue on screen. Anything else playing is a choice made
     * elsewhere, and the held skip is dropped rather than sent over it.
     */
    private var deferredHeldUri: String? = null

    /** Forgets a held skip; the screen follows the engine again. */
    private fun dropDeferredSkip() {
        if (!deferredSkip) return
        deferredSkip = false
        deferredHeldUri = null
        skipPending = false
    }

    /**
     * Play pressed with a skip held: the skip goes out now. One load for
     * however many songs were passed, and none at all when the listener came
     * back to the track the engine already holds (then only a seek, and the
     * caller plays as usual).
     *
     * The load is the whole queue ([pushQueue]) rather than a step with next
     * or previous: the engine is paused on a track that may be several away,
     * and the queue may have been edited meanwhile ([pushOrder] holds off while
     * a skip waits), so a single load with the queue as it is now is the one
     * command that lands on the right track whatever happened in between.
     *
     * @return true when the queue was loaded, which starts playing by itself.
     */
    private fun playHeldSkip(): Boolean {
        if (!deferredSkip) return false
        // Held on an engine that holds nothing, with the music on another
        // device: nothing goes out, and the skip stays held (musicElsewhere).
        if (engineEmpty && musicElsewhere()) {
            leaveTheMusicElsewhere()
            return true
        }
        deferredSkip = false
        deferredHeldUri = null
        // A skip to the next item arrives as "its default position",
        // C.TIME_UNSET, which as a number is very negative.
        positionMs = positionMs.coerceAtLeast(0)
        if (!engineQueueStale && !engineEmpty && engineIndex == queue.currentIndex) {
            skipPending = false
            val at = positionMs
            engine("seek") { NativeBridge.seek(at) }
            return false
        }
        playbackState = Player.STATE_BUFFERING
        skipInFlight = true
        invalidateState()
        handler.removeCallbacks(skipGaveUp)
        handler.postDelayed(skipGaveUp, SKIP_CONFIRM_MS)
        if (engineEmpty) loadIntoEmptyEngine() else pushQueue(positionMs = positionMs.toInt())
        return true
    }

    /** Sends a held skip now; see [deferredSkip]. The engine is about to play. */
    private fun sendDeferredSkip() {
        deferredSkip = false
        deferredHeldUri = null
        // See playHeldSkip: a skip's "default position" is very negative.
        positionMs = positionMs.coerceAtLeast(0)
        skipInFlight = true
        handler.removeCallbacks(skipGaveUp)
        handler.postDelayed(skipGaveUp, SKIP_CONFIRM_MS)
        handler.removeCallbacks(settleSkip)
        handler.post(settleSkip)
    }

    /**
     * Moves to a track, without making the user wait for the engine.
     *
     * Every skip used to be a command of its own: ten taps were ten loads, each
     * behind its own fade, and the engine spent seconds working through a queue
     * of decisions the user had already changed their mind about. Worse, the
     * screen only moved when the engine did, so a fast run of skips felt stuck.
     *
     * Now the queue position moves immediately — the screen follows the taps —
     * and the engine is told once the tapping stops. What it is told depends on
     * where it ended up: one step either way is a real skip, which keeps the
     * context playing on the account and on other devices; anything further is
     * a load at the target, which is one request instead of a dozen.
     */
    private fun requestSkipTo(index: Int, positionMs: Long) {
        airPodsOverride()
        // A skip on a device in another room is a skip there; the index this
        // side would step through means nothing to it.
        if (remote != null) {
            val forward = index >= queue.currentIndex
            onRemote(if (forward) "next" else "previous") { id ->
                if (forward) dev.lelonio.square.data.RemoteConnect.next(id) else dev.lelonio.square.data.RemoteConnect.previous(id)
            }
            return
        }

        if (index != queue.currentIndex) endedSincePlaying = false
        queue.currentIndex = index.coerceIn(0, maxOf(0, queue.items.lastIndex))
        trackEnded = false
        forgetFailedLoad()
        failures = 0
        // A skip starts the new track at its beginning. Media3 sends
        // C.TIME_UNSET for "wherever it starts", which as a number is very
        // negative and made the bar draw itself backwards.
        this.positionMs = positionMs.coerceAtLeast(0)

        // Paused on a loaded track: nothing is loaded until play; see
        // deferredSkip. Held as a pending skip so what the engine says about
        // the track it is still on does not pull the screen back to it.
        //
        // Paused on an engine that holds nothing (see engineEmpty) the same:
        // the play that follows loads the queue at the track chosen.
        if (!wantPlay && !playWhenReady && !deviceGone &&
            (engineEmpty || engineIndex >= 0 && (deferredSkip || playbackState == Player.STATE_READY))
        ) {
            // An empty engine is paused on nothing: whatever starts playing is
            // someone else's choice, the old song too (the PC handing it back),
            // and the held skip gives way to it.
            if (!deferredSkip) deferredHeldUri = if (engineEmpty) null else queue.items.getOrNull(engineIndex)?.uri
            deferredSkip = true
            skipPending = true
            handler.removeCallbacks(settleSkip)
            handler.removeCallbacks(skipGaveUp)
            playbackState = Player.STATE_READY
            invalidateState()
            return
        }

        playbackState = Player.STATE_BUFFERING
        skipPending = true
        invalidateState()

        // The first skip of a burst goes out at once; only the ones on top of
        // it wait. Waiting for the first was a fifth of a second between the
        // tap and anything happening at all — the delay this settle exists to
        // avoid, spent on the one skip that never needed it.
        val delay = if (skipInFlight) SKIP_SETTLE_MS else 0L
        skipInFlight = true
        handler.removeCallbacks(settleSkip)
        handler.postDelayed(settleSkip, delay)
        // Held until the engine says it is on the track that was asked for.
        //
        // Cleared as soon as the command went out, the events still coming in
        // about the track being left were taken as the truth, and the screen
        // walked backwards to the song the listener had just skipped. The
        // timeout is the way out of a command that never lands.
        handler.removeCallbacks(skipGaveUp)
        handler.postDelayed(skipGaveUp, SKIP_CONFIRM_MS)
    }

    /** The last skip was a step of the engine's own, and not a queue given to it. */
    private var stepped = false

    /** The engine never confirmed the skip; stop ignoring what it says. */
    private val skipGaveUp = Runnable {
        skipPending = false
        skipInFlight = false
        // An engine that neither plays nor loads has let the step go by, and would let a Play go by as well: the song
        // counts as one that did not load, to be asked for again.
        if (stepped && !enginePlays && engineLoads == null && playbackState == Player.STATE_BUFFERING) {
            onLoadFailed()
            invalidateState()
            return@Runnable
        }
        // Or it went elsewhere: a step is one of the list the engine has, and of a list a PC has just begun here
        // this side may have read nothing yet. What sounds is what is shown.
        val (song, at) = enginePlace?.takeIf { enginePlays } ?: return@Runnable
        val index = queue.nearestIndexOf(song, queue.currentIndex)
        if (index < 0 || index == queue.currentIndex) return@Runnable
        engineIndex = index
        queue.currentIndex = index
        sounding = true
        positionMs = at
        invalidateState()
    }

    /** The two later looks at the cluster; see the `cluster` event. */
    private var clusterRevision = -1L
    private fun refreshClusterLease() {
        if (dev.lelonio.square.data.SpotifyNetworkPolicy.isCurrent(clusterRevision))
            dev.lelonio.square.data.RemoteConnect.refresh()
    }
    private val clusterSoon = Runnable { refreshClusterLease() }
    private val clusterLater = Runnable { refreshClusterLease() }

    /**
     * Where commands to another device, and taking the account's track here, run: off the player's
     * thread, because each is a network round trip, and one at a time, in order. A thread per
     * command let a pause overtake the seek before it, and a volume drag started dozens.
     */
    private val remoteCommands = java.util.concurrent.Executors.newSingleThreadExecutor { task ->
        Thread(task, "square-remote").apply { isDaemon = true }
    }

    /** Runs [block] on [remoteCommands]; dropped once the player has been released. */
    private fun offThread(block: () -> Unit) {
        val permit = runCatching { dev.lelonio.square.data.SpotifyNetworkPolicy.capture() }.getOrNull() ?: return
        runCatching { remoteCommands.execute { runCatching { permit.dispatch(block) } } }
    }

    private val settleSkip = Runnable {
        if (released) return@Runnable
        val target = queue.currentIndex
        val from = engineIndex

        when {
            // The engine holds nothing (see engineEmpty): a step, or a seek,
            // is relative to a track it no longer has and is dropped. The
            // queue goes over at the target itself, so no track is passed.
            // Asked before [offline], which an empty engine usually is as well
            // (the native side lowers SPIRC_KNOWS at the let-go): there a step
            // with the music on another device took it back.
            engineEmpty -> {
                if (musicElsewhere()) leaveTheMusicElsewhere() else loadIntoEmptyEngine()
            }

            // Nothing is listening for a skip: a step command to a device
            // that does not know the track — or is not there — would be
            // accepted and discarded, and the old track would play on. The
            // queue is pushed instead, which reaches the player directly and
            // brings the device up to date afterwards. See engine::local_load.
            offline -> {
                // Even at the same index: a completed native request needs a
                // fresh load for repeat-one and a one-track repeat-all queue.
                pushQueue(positionMs = positionMs.coerceAtLeast(0).toInt())
            }

            from == target -> {
                engine("seek") { NativeBridge.seek(positionMs) }
            }

            // A step either way is a skip, and Spirc has to be the one making
            // it: reloading the queue for a skip would restart the context and
            // show up on other devices as a new session rather than a next.
            !engineQueueStale && from >= 0 && target == from + 1 -> fadeOutThen {
                handler.post {
                    if (released) return@post
                    stepped = true
                    runCatching { stepCommand(true) }
                    if (wantPlay) fadeIn()
                }
            }

            !engineQueueStale && from >= 0 && target == from - 1 -> fadeOutThen {
                handler.post {
                    if (released) return@post
                    stepped = true
                    runCatching { stepCommand(false) }
                    if (wantPlay) fadeIn()
                }
            }

            else -> {
                pushQueue(positionMs = positionMs.coerceAtLeast(0).toInt())
            }
        }
    }

    /**
     * Restores the shuffled order after the queue has been rebuilt.
     *
     * A new queue arrives unshuffled, and the mode has to be stamped back onto
     * it or turning shuffle on would last exactly until the next tap.
     */
    private fun reapplyShuffle() {
        if (shuffleEnabled && !queue.isShuffled) queue.setShuffled(true)
    }

    /**
     * There is nothing to prepare: the engine buffers on load. Reporting the
     * state the caller expects is enough, and without this override
     * [SimpleBasePlayer] throws for the advertised [Player.COMMAND_PREPARE].
     */
    override fun handlePrepare(): ListenableFuture<*> {
        if (playbackState == Player.STATE_IDLE && queue.items.isNotEmpty()) {
            playbackState = Player.STATE_BUFFERING
            invalidateState()
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        airPodsOverride()
        cancelQueueLoad()
        forgetFailedLoad()
        handler.removeCallbacks(settleSkip)
        skipPending = false
        deferredSkip = false
        skipInFlight = false
        engine("stop") { NativeBridge.stop() }
        // Dismissing playback answers the account's last track as well: leaving
        // it up would draw a stopped player around a song that is still offered.
        dropStandby()
        setPlaybackIntent(false)
        focus.abandonFocus()
        playbackState = Player.STATE_IDLE
        playWhenReady = false
        invalidateState()
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (airPodsOrigin == null) airPodsOverride()
        // The buttons follow the music. Everything below drives this phone's
        // own engine, which is silent while another device is playing.
        val wanted = playWhenReady
        if (onRemote(if (wanted) "play" else "pause") { id ->
                if (wanted) dev.lelonio.square.data.RemoteConnect.play(id) else dev.lelonio.square.data.RemoteConnect.pause(id)
            }
        ) {
            return Futures.immediateVoidFuture()
        }
        if (wanted) runCatching(listenerChose)

        // Play on the account's last track, with nothing playing anywhere.
        //
        // Not a local play: the engine's queue is this phone's own and the
        // account was left on something else entirely, so pressing play here
        // would start the wrong song. There is no device to send it to either —
        // the one that was playing is what went away. Taking the track is the
        // only thing "play" can mean; see [resumeAccount]. A pause is nothing at
        // all, since nothing is making a sound, unless it takes that play back:
        // then it is one like any other.
        standby?.let { account ->
            if (wanted) resumeAccount(account)
            if (wanted || !wantPlay) return Futures.immediateVoidFuture()
        }

        if (playWhenReady) {
            // Nothing in the engine and the music on another device not shown
            // here yet: not the listener taking it back; see musicElsewhere.
            // Asked before the focus, which would pause whatever else sounds.
            if (engineEmpty && !awaitingEngine && !waitsForQueueLoad && musicElsewhere()) {
                leaveTheMusicElsewhere()
                return Futures.immediateVoidFuture()
            }
            // Refusing focus means something else owns the output — starting
            // anyway would talk over it.
            if (!focus.requestFocus()) return Futures.immediateVoidFuture()
            needsFocusOnEnginePlay = true
            setPlaybackIntent(true)
            // Pressed before there is an engine to press it on. Remembered
            // rather than sent: the queue goes over the moment the access point
            // answers, and it goes over playing.
            if (awaitingEngine || waitsForQueueLoad) {
                playbackState = Player.STATE_BUFFERING
                onPlaybackActive(true)
                invalidateState()
                return Futures.immediateVoidFuture()
            }
            onPlaybackActive(true)
            // A skip made while paused goes out now; see playHeldSkip.
            if (playHeldSkip()) return Futures.immediateVoidFuture()
            // A player with nothing loaded cannot be played, only given the
            // queue: after a stop, or a queue that never reached it. Anything
            // else is a play, whether or not there is a Connect device at that
            // moment — the engine plays the player directly when there is
            // none, and tells the device afterwards.
            //
            // A stop is read from engineEmpty and not from the state alone:
            // Media3 prepares before it plays, and the prepare has already
            // turned IDLE into BUFFERING by the time this runs.
            if (engineEmpty) {
                loadIntoEmptyEngine()
            } else if (awaitedOutside != null) {
                askForOutside()
            } else if (loadFailed && !trackEnded) {
                loadSameSongAgain()
            } else if (loadFailed || trackEnded || engineQueueStale || playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
                // A song heard to its end starts over (see trackEnded): offline,
                // the end of the queue is ENDED rather than a stop, and paused
                // while the account is asked it is neither (E-9).
                pushQueue(positionMs = if (trackEnded) 0 else positionMs.coerceAtLeast(0).toInt())
            } else {
                val origin = airPodsOrigin
                if (origin == null) engine("play", playCommand)
                else {
                    airPodsPendingPause = null; airPodsAppliedPause = null
                    airPodsPendingPlay = null; airPodsAppliedPlay = null
                    // Events already queued before this dispatch can never confirm it.
                    airPodsPlayRxFloor = airPodsRxSequence.get()
                    runCatching { airPodsPlayCommand() }
                        .onSuccess { airPodsPendingPlay = origin to (currentMediaItem?.mediaId ?: "") }
                        .onFailure { android.util.Log.e("SquarePlayer", "play did not reach the engine", it) }
                }
            }
        } else {
            setPlaybackIntent(false)
            // While a replacement is pending, the load will carry the pause. The old
            // queue can still be sounding locally, so pause it too.
            if (playbackState == Player.STATE_BUFFERING) invalidateState()
            val origin = airPodsOrigin
            if (origin == null) engine("pause", pauseCommand)
            else {
                airPodsPendingPause = null; airPodsAppliedPause = null
                airPodsPendingPlay = null; airPodsAppliedPlay = null
                airPodsPauseRxFloor = airPodsRxSequence.get()
                runCatching { airPodsPauseCommand() }.onSuccess {
                    airPodsPendingPause = origin to (currentMediaItem?.mediaId ?: "")
                }
            }
            onPlaybackActive(false)
            focus.abandonFocus()
        }
        // Do not update local state here: the engine confirms via onEvent, and
        // reporting "playing" before audio actually starts makes the seek bar
        // run ahead of the sound.
        return Futures.immediateVoidFuture()
    }

    /**
     * Starts the account's last track here, from the second it was left at.
     *
     * One call to the engine rather than a queue: the context and the position
     * go over together and the music begins before anything behind it has been
     * read, which for a long playlist is a second or two of a screen that can
     * only honestly say nothing. The queue catches up afterwards, by the same
     * road a handover takes — the engine reports a track this side does not
     * know, and the service resolves the context behind it. See [onUnknownTrack]
     * and [resumeCommand].
     */
    private fun resumeAccount(account: dev.lelonio.square.data.RemotePlayback) {
        // Refusing focus means something else owns the output, exactly as it
        // does for a play on this phone's own queue.
        if (!focus.requestFocus()) return
        // The account's track is what plays now, not a skip held here (C15).
        dropDeferredSkip()
        needsFocusOnEnginePlay = true
        setPlaybackIntent(true)
        takeAccountsSong(account)
    }

    /**
     * The request itself, made again for as long as the song is wanted and does
     * not come. The engine has to have its list from Spotify first, and when it
     * cannot it says nothing at all: with no word of it after
     * [RESUME_ANSWER_MS] the song counts as one that did not load, and is
     * waited for as any other (E-2).
     */
    private fun takeAccountsSong(account: dev.lelonio.square.data.RemotePlayback) {
        // Shown as playing straight away. The load is a request over the
        // network, and a button that goes back to "play" while it is in flight
        // reads as a tap that did nothing.
        playbackState = Player.STATE_BUFFERING
        onPlaybackActive(true)
        invalidateState()

        val asked = Any().also { resuming = it }
        val unanswered = Runnable {
            if (released || resuming !== asked) return@Runnable
            resuming = null
            onLoadFailed(outside = account.uri)
            invalidateState()
        }
        handler.postDelayed(unanswered, RESUME_ANSWER_MS)
        offThread {
            if (resuming !== asked) return@offThread
            runCatching {
                resumeCommand(account.realContext.orEmpty(), account.uri, account.positionMs.toInt())
            }.onFailure {
                android.util.Log.e("SquarePlayer", "could not take the account's track", it)
                handler.post(unanswered)
            }
        }
    }

    /** Lower the volume for a transient interruption instead of pausing; see [EngineLevel]. */
    private fun applyDuck(ducked: Boolean) {
        val factor = if (ducked) DUCK_FACTOR else 1f
        onDuckReverb(factor)
        level.duck = factor
    }

    override fun handleSeek(
        mediaItemIndex: Int,
        newPositionMs: Long,
        seekCommand: @Player.Command Int,
    ): ListenableFuture<*> {
        airPodsOverride()
        // Seeking, skipping and stopping all belong to whichever device is
        // playing; see onRemote.
        if (remote != null) {
            when (seekCommand) {
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                -> onRemote("next", dev.lelonio.square.data.RemoteConnect::next)

                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                -> onRemote("previous", dev.lelonio.square.data.RemoteConnect::previous)

                // A row of the other device's queue: jump there, over there.
                Player.COMMAND_SEEK_TO_MEDIA_ITEM ->
                    if (!remoteJumpTo(mediaItemIndex)) {
                        onRemote("seek") { id -> dev.lelonio.square.data.RemoteConnect.seek(id, newPositionMs) }
                    }

                else -> onRemote("seek") { id -> dev.lelonio.square.data.RemoteConnect.seek(id, newPositionMs) }
            }
            return Futures.immediateVoidFuture()
        }

        // A scrub on the account's last track moves where taking it back will
        // begin. There is nowhere to send it — the device that was playing has
        // gone — and the position travels with the resume itself. Skipping is
        // refused for the same reason it is greyed out: the account publishes
        // what was playing, never the list behind it.
        standby?.let { account ->
            if (seekCommand == Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM ||
                seekCommand == Player.COMMAND_SEEK_TO_MEDIA_ITEM
            ) {
                val moved = account.copy(positionMs = newPositionMs.coerceAtLeast(0))
                standby = moved
                // Taken here already, it is the music that moves, or the request for it.
                if (wantPlay && enginePlace?.first == moved.uri) engine("seek") { NativeBridge.seek(moved.positionMs) }
                else if (wantPlay) takeAccountsSong(moved)
                invalidateState()
            }
            return Futures.immediateVoidFuture()
        }

        queue.items.getOrNull(mediaItemIndex) ?: return Futures.immediateVoidFuture()
        runCatching(listenerChose)
        // A place chosen after the end of the queue is where the next play starts.
        trackEnded = false

        if (mediaItemIndex == queue.currentIndex && !skipPending && loadFailed) {
            // Nothing is loaded to move in: the song is asked for again there.
            positionMs = newPositionMs.coerceAtLeast(0)
            if (wantPlay) pushQueue(positionMs = positionMs.toInt())
            invalidateState()
            return Futures.immediateVoidFuture()
        }

        if (mediaItemIndex == queue.currentIndex && !skipPending) {
            engine("seek") { NativeBridge.seek(newPositionMs) }
            positionMs = newPositionMs
            invalidateState()
            return Futures.immediateVoidFuture()
        }

        // requestSkipTo sets the position, never below 0. Setting it again here
        // put a skip's C.TIME_UNSET back, and settleSkip sent that as 1 ms.
        requestSkipTo(mediaItemIndex, newPositionMs)
        return Futures.immediateVoidFuture()
    }

    override fun handleSetMediaItems(
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<*> {
        airPodsOverride()
        // Choosing a track here is the listener asking for this phone, and it
        // is the only moment in the app where taking the account's playback is
        // what they meant. Everything else that reaches the engine leaves the
        // other device alone; see engine.rs.
        runCatching(listenerChose)
        cancelQueueLoad()
        trackEnded = false
        endedSincePlaying = false
        val takeover = runCatching { dev.lelonio.square.data.SpotifyNetworkPolicy.capture() }.getOrNull()
        if (takeover != null && runCatching { takeover.dispatch { elsewhereCommand() } }.getOrDefault(false)) {
            android.util.Log.i("SquarePlayer", "taking playback back for this device")
            requestTakeOver(takeover)
        }

        android.util.Log.i(
            "SquarePlayer",
            "queue set: ${mediaItems.size} items at $startIndex",
        )
        val pendingUsers = if (keepsManualQueue && !isMirroring)
            queue.items.drop(queue.currentIndex + 1).filter { it.queued } else emptyList()
        val fresh = queue.items.isEmpty()
        queue.replaceFromMediaItems(mediaItems, startIndex)
        // The saved queue, resumed by Media3 before the app put it back.
        if (fresh && queue.items.any { it.queued }) keepsManualQueue = true
        // A new queue: whatever the engine was playing is no longer at any
        // index of this one.
        engineIndex = -1
        deferredSkip = false
        sounding = false
        // Shuffle before picking the track to load: with the mode on, the tapped
        // track moves to the front and the rest are reordered behind it.
        reapplyShuffle()
        if (pendingUsers.isNotEmpty() && queue.items.none { it.queued }) queue.insertNext(pendingUsers)
        queue.items.getOrNull(queue.currentIndex)?.let { listeningOccurrence.select(queue.currentIndex, it.uri, notify = false) }
        onQueueChanged()

        val first = queue.items.getOrNull(queue.currentIndex) ?: run {
            // Every item was rejected for lacking a Spotify URI as its media id.
            android.util.Log.w(
                "SquarePlayer",
                "nothing playable in ${mediaItems.size} items",
            )
            return Futures.immediateVoidFuture()
        }

        retireRemoteProjection()
        // Starts only if playback was already meant to be running. Loading with
        // startPlaying always true would make a restored session play by itself
        // on launch; when the user taps a track, Media3 follows this with
        // play(), which resumes the loaded-but-paused engine.
        // Report the start position immediately. Leaving it at zero makes the
        // seek bar read 0:00 while the engine is already further in, and nothing
        // corrects it until the first position event — which never arrives at
        // all while paused.
        // "Wherever it starts" is a very negative number, and the engine is given a place.
        positionMs = startPositionMs.coerceAtLeast(0)
        failures = 0
        retries = 0
        passedOne = false
        unplayable = 0
        playbackState = Player.STATE_BUFFERING
        // `first` is only read to check there is something playable; the engine
        // is handed the whole list.
        check(first.uri.isNotEmpty())
        pushQueue(positionMs = positionMs.toInt())
        invalidateState()
        listeningOccurrence.notifyListeners()
        return Futures.immediateVoidFuture()
    }

    /**
     * The next three exist because [Player.COMMAND_CHANGE_MEDIA_ITEMS] is
     * advertised. They only reorder the queue — the engine plays one track at a
     * time and is untouched unless the current track itself moved out from under
     * it, which [PlayQueue] handles by index.
     */
    override fun handleAddMediaItems(
        index: Int,
        mediaItems: List<MediaItem>,
    ): ListenableFuture<*> {
        // The queue on screen belongs to the other device; see [remoteState].
        // Editing this phone's own list would change something nobody can see
        // and silently rearrange what it goes back to playing -- so the edit is
        // addressed over there instead, which is the whole of [remoteQueueAdd]
        // and the two below it.
        if (remote != null) return remoteQueueAdd(mediaItems)
        queue.addFromMediaItems(index, mediaItems)
        reapplyShuffle()
        // The engine is told now, not at the end of the song.
        //
        // Left for later, the track a listener queued was not in the engine's
        // list when the current one ended: the engine moved to its own next
        // track and this side had to skip to the queued one after the fact,
        // which is a cut — the change of track the listener hears when they
        // press skip, in the middle of a crossfade they did not. Handed over as
        // an order, the queued track simply *is* what comes next, and the end
        // of the song dissolves into it like any other.
        pushOrder()
        onQueueChanged()
        invalidateState()
        return Futures.immediateVoidFuture()
    }

    override fun handleRemoveMediaItems(fromIndex: Int, toIndex: Int): ListenableFuture<*> {
        if (remote != null) return remoteQueueRemove(fromIndex, toIndex)
        queue.remove(fromIndex, toIndex)
        reapplyShuffle()
        // A track taken out of the queue is gone from the engine's list too, and
        // for the same reason as above: otherwise it plays anyway when the
        // current song ends, and this side skips past it afterwards.
        pushOrder()
        onQueueChanged()
        invalidateState()
        return Futures.immediateVoidFuture()
    }

    override fun handleMoveMediaItems(
        fromIndex: Int,
        toIndex: Int,
        newIndex: Int,
    ): ListenableFuture<*> {
        if (remote != null) return remoteQueueMove(fromIndex, toIndex, newIndex)
        queue.move(fromIndex, toIndex, newIndex)
        reapplyShuffle()
        // The engine is told now, exactly as it is for a track queued or taken
        // out, and for the same reason.
        //
        // Marking the queue stale was the whole answer before there was a way
        // to hand over an order without a reload, and it outlived that way
        // arriving: a row dragged into another place changed the list on screen
        // and nothing else. The device went on playing the order it was given,
        // the account and every other client went on showing it, and what came
        // after the current song was whatever the engine still believed in --
        // corrected, if at all, only by the next skip rebuilding the queue
        // wholesale. See [pushOrder], which is a change to what comes after
        // this song and does not interrupt it.
        pushOrder()
        onQueueChanged()
        invalidateState()
        return Futures.immediateVoidFuture()
    }

    /**
     * Puts a saved session back: queue, order, position and modes at once.
     *
     * Deliberately not expressed as a sequence of ordinary commands. Setting the
     * shuffle flag before the queue exists is a no-op, and setting it after
     * would draw a fresh random order instead of the one that was saved, so the
     * whole thing has to be applied as a unit.
     */
    /**
     * Empties the player so a rebuilt engine can be restored into it.
     *
     * Not a stop: nothing is sent to the engine, which by this point no longer
     * exists. It clears what the app believes about it, so the queue coming
     * back from storage is loaded rather than skipped as "already playing".
     */
    fun clearForRestart() {
        cancelQueueLoad()
        forgetFailedLoad()
        focus.abandonFocus()
        queue.replace(emptyList(), 0)
        dropStandby()
        setPlaybackIntent(false)
        engineIndex = -1
        deferredSkip = false
        sounding = false
        engineQueueStale = false
        engineEmpty = false
        trackEnded = false
        endedSincePlaying = false
        skipPending = false
        skipInFlight = false
        handler.removeCallbacks(settleSkip)
        positionMs = 0
        playWhenReady = false
        playbackState = Player.STATE_IDLE
        onQueueChanged()
        invalidateState()
    }

    /**
     * True while the queue on screen is one the engine has not been given yet.
     *
     * See [restore]: the saved queue is put back before there is an access point
     * to hand it to, so this is the window between the two.
     */
    private var awaitingEngine = false

    /**
     * True between handing the engine a queue and it playing from that queue.
     *
     * A queue takes a moment to land, and in that moment the engine goes on
     * reporting the track it is still on — the one being replaced. That track
     * is not in the new queue, which reads exactly like another device having
     * chosen something this app knows nothing about, and the answer to that is
     * to adopt what the engine is playing. So opening the app on a paused song
     * and tapping a track in a playlist wiped the queue just chosen and put the
     * old one back: the new song played, and the screen showed the old one.
     *
     * Nothing is adopted while this is set. It is only ever the app's own queue
     * arriving, and there is nothing to learn from it.
     */
    private var ownQueuePending = false

    /** A push that never landed must not switch adoption off for good. */
    private val giveUpOnOwnQueue = Runnable { ownQueuePending = false }

    fun restore(
        tracks: List<PlayQueue.Track>,
        shuffleOrder: List<Int>?,
        index: Int,
        positionMs: Long,
        repeatMode: @Player.RepeatMode Int,
        /** The playlist or album the queue came from; see PlayQueue. */
        contextUri: String?,
        contextIsOrdered: Boolean,
        contextLabel: String,
        /**
         * Whether the engine can be handed the queue now.
         *
         * False when the app has only just started. Authenticating takes a
         * handshake and a catalogue call, and none of that is a reason to leave
         * the screen blank in the meantime: what was paused is known from disk,
         * so it is put back straight away and shown as loading, and
         * [handOverToEngine] gives it to the access point once there is one.
         * The alternative, which is what this used to do, was an app that came
         * back looking as though nothing had ever been playing.
         */
        handOverNow: Boolean = true,
        listeningOccurrenceId: String? = null,
        listeningContinuityValid: () -> Boolean = { false },
        cycleAnchorIndex: Int = 0,
        /** Whether songs queued by hand go on under a list chosen later; see [keepsManualQueue]. Never on the watch. */
        manualQueueOutlives: Boolean = true,
    ) {
        if (tracks.isEmpty()) return
        if (manualQueueOutlives && tracks.any { it.queued }) keepsManualQueue = true
        cancelQueueLoad()
        forgetFailedLoad()
        focus.abandonFocus()

        // Put back before the queue is loaded: the load itself hands the
        // context to the engine, and a restored session with no context is one
        // whose listens are filed under nothing and whose player has no source
        // to show.
        queue.restoreContext(contextUri, contextIsOrdered, contextLabel)

        queue.replace(tracks, 0)
        engineIndex = -1
        deferredSkip = false
        sounding = false
        trackEnded = false
        endedSincePlaying = false
        shuffleOrder?.let(queue::applyShuffleOrder)
        queue.currentIndex = index.coerceIn(0, queue.items.lastIndex)
        queue.restoreCycleAnchor(cycleAnchorIndex)

        queue.items.getOrNull(queue.currentIndex)?.let {
            listeningOccurrence.beginOwnedRestore(queue.currentIndex, it.uri, listeningOccurrenceId, listeningContinuityValid)
        }
        shuffleEnabled = queue.isShuffled
        this.repeatMode = repeatMode
        // Told to the engine as well, so what came back from disk is what the
        // account holds. The engine keeps these and puts them back after every
        // load, since a load resets them; see LoadRequestOptions.local_options. Left
        // unsaid, a restored session shuffled on screen and published a device
        // that did not, until the listener happened to touch the button.
        engine("shuffle") { NativeBridge.setShuffle(shuffleEnabled) }
        engine("repeat") {
            NativeBridge.setRepeat(
                repeatContext = repeatMode == Player.REPEAT_MODE_ALL,
                repeatTrack = repeatMode == Player.REPEAT_MODE_ONE,
            )
        }
        this.positionMs = positionMs
        playWhenReady = false
        setPlaybackIntent(false)
        awaitingEngine = !handOverNow
        // Loading, not ready: there is a track and a position to show, and
        // nothing that could answer a tap on play yet. Buffering is what the
        // mini player already draws a spinner for.
        playbackState = if (handOverNow) Player.STATE_READY else Player.STATE_BUFFERING
        onQueueChanged()

        // Paused: an app that starts playing by itself when opened is worse
        // than one that forgets where it was.
        //
        // The load also takes over the Connect device, which is why it is not
        // done here at all when there is nothing to restore — activating on
        // launch would pull playback away from whatever the account is actually
        // playing on.
        if (queue.items.isNotEmpty() && handOverNow) {
            pushQueue(positionMs = positionMs.toInt(), ownedRestore = true)
        }
        invalidateState()
    }

    /**
     * A queue chosen here, to be played, that has not reached the engine: with
     * nothing saved to put back there is no [awaitingEngine], and a song touched
     * before the engine was up was refused and left loading for ever (B-9).
     */
    private val refusedByNoEngine: Boolean
        get() = engineQueueStale && wantPlay && !sounding && !queueLoadPending && !isMirroring && queue.items.isNotEmpty()

    /**
     * There is no engine and none is coming: a play that was waiting for it is
     * given up, with the queue still there for the next. True when there was one.
     */
    fun giveUpWaitingForEngine(): Boolean {
        if (!awaitingEngine && !waitsForQueueLoad && !refusedByNoEngine) return false
        val wanted = wantPlay
        stopWaiting()
        return wanted
    }

    /** What was waited for is not wanted any more: the song stays there, with Play to press. */
    private fun stopWaiting() {
        setPlaybackIntent(false)
        focus.abandonFocus()
        onPlaybackActive(false)
        playWhenReady = false
        playbackState = if (queue.items.isEmpty()) Player.STATE_IDLE else Player.STATE_READY
        invalidateState()
    }

    /**
     * Gives the engine the queue that was put back before it existed.
     *
     * Carries [wantPlay] with it, so a listener who pressed play while the app
     * was still connecting gets the track they asked for rather than a button
     * that did nothing. So does one who chose a song meanwhile.
     */
    fun handOverToEngine() {
        if (!awaitingEngine) {
            if (!refusedByNoEngine) return
            android.util.Log.i("SquarePlayer", "the engine is up: the queue it had refused goes to it")
            playbackState = Player.STATE_BUFFERING
            pushQueue(positionMs = positionMs.coerceAtLeast(0).toInt())
            invalidateState()
            return
        }
        awaitingEngine = false
        android.util.Log.i(
            "SquarePlayer",
            "handing over ${queue.items.size} tracks at ${queue.currentIndex}, play=$wantPlay",
        )
        if (queue.items.isEmpty()) {
            playbackState = Player.STATE_IDLE
            invalidateState()
            return
        }
        playbackState = if (wantPlay) Player.STATE_BUFFERING else Player.STATE_READY
        pushQueue(positionMs = positionMs.toInt(), ownedRestore = true)
        invalidateState()
    }

    /**
     * Takes on a queue the engine is already playing.
     *
     * The other half of Connect, and the one this app was missing. Another
     * client can hand playback to this phone from its own device list: Spotify
     * sends the engine a transfer, the engine starts playing, and nothing here
     * is asked or told. What was left was a track playing with an empty queue,
     * so there was nothing after it and nothing on screen.
     *
     * Unlike [restore] this loads nothing. The engine already has the queue and
     * the position; the point is only that this side stops disagreeing.
     */
    fun adopt(
        tracks: List<PlayQueue.Track>,
        index: Int,
        positionMs: Long,
        contextUri: String?,
        contextLabel: String,
        playing: Boolean,
    ) {
        if (tracks.isEmpty()) return
        // The second line of the same defence as [ownQueuePending]: reading a
        // context takes seconds, and a listener who has chosen something in
        // those seconds has said what they want more recently than the engine
        // has.
        if (ownQueuePending) {
            android.util.Log.i("SquarePlayer", "not adopting: a queue of ours is on its way")
            return
        }
        android.util.Log.i("SquarePlayer", "adopting ${tracks.size} tracks at $index")

        queue.restoreContext(contextUri, contextUri != null, contextLabel)
        queue.replace(tracks, 0)
        queue.currentIndex = index.coerceIn(0, queue.items.lastIndex)
        // Before anybody is told anything: the state is read then, and a row of
        // this queue looked for in the one before closed the app.
        onQueueChanged()
        // The engine is playing this queue; it is this side that has just
        // learned of it.
        engineIndex = queue.currentIndex
        engineQueueStale = false
        trackEnded = false
        endedSincePlaying = false
        val awaited = awaitedOutside
        val wanted = wantPlay
        forgetFailedLoad()
        // Whatever was held while paused belonged to the queue just replaced.
        if (deferredSkip) {
            deferredSkip = false
            skipPending = false
        }

        // Whoever read the list may not know the place, or know the one the song was at when it began to.
        val song = queue.items[queue.currentIndex].uri
        this.positionMs = enginePlace?.takeIf { it.first == song }?.second
            ?: standby?.takeIf { it.uri == song }?.positionMs ?: positionMs
        // The account's song was asked for, and the engine has not taken it yet: its list is no answer to that.
        val unanswered = resuming != null
        // The engine's last word is what is so, not what was asked for when the list began to be read: played since,
        // paused since, and it says that once (L-1), or let go of by whoever took the music back (E-4).
        val plays = enginePlays || (playing || wantPlay) && !pausedSince && !engineEmpty
        playWhenReady = plays
        wantPlay = plays
        // Still loading, paused or not: nothing sounds, and of a Play or a Pause it will say nothing (E-1).
        playbackState = if (plays && !enginePlays || engineLoads == song) Player.STATE_BUFFERING else Player.STATE_READY
        // It is waited for as one chosen here: the headphones taken off, a call, are heard of only by who has the focus.
        if (plays && !enginePlays && (takeFocusOnEnginePlay || needsFocusOnEnginePlay)) focus.requestFocus(takeBack = false)
        // The account's last track has been answered: the queue behind it is
        // here, so this side can draw the whole of it again. Held until now
        // rather than let go at the first event, because between taking the
        // track and reading its context there was nothing else to show — and
        // left standing past this point it kept the player mirroring a single
        // item, with pause and skip going nowhere. See [standby].
        dropStandby()
        // The engine has this song, and gave up on it (C-6): it is asked for, now that it has a row.
        if (awaited == song || gaveUpOn == song || unanswered) {
            playWhenReady = false
            setPlaybackIntent(wanted)
            if (wanted) {
                playbackState = Player.STATE_BUFFERING
                pushQueue(positionMs = this.positionMs.toInt())
            } else loadFailed = true
        }
        invalidateState()
    }

    /**
     * Reorders the queue rather than only recording a flag; see [PlayQueue].
     */
    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> {
        // The button shows the other device's mode while one is playing, so
        // pressing it belongs over there; see [onRemote].
        if (onRemote("shuffle") { id ->
                dev.lelonio.square.data.RemoteConnect.setShuffle(id, shuffleModeEnabled)
            }
        ) {
            return Futures.immediateVoidFuture()
        }
        shuffleEnabled = shuffleModeEnabled
        queue.setShuffled(shuffleModeEnabled)
        onQueueChanged()
        // Told to the account, because shuffle is the account's.
        //
        // This used to send `false` every time, and on purpose: both sides could
        // shuffle, and both doing it is one shuffle too many. The device was
        // handed the list on screen and then reordered it again for itself, so a
        // track put up next landed somewhere else entirely and the engine played
        // a permutation nobody could see. Holding the device's flag off kept the
        // two in step at the price of an account that never knew this phone
        // shuffled — and of a shuffle turned on in the car never arriving here.
        //
        // The device no longer reorders for the flag at all; see the patch note
        // in native/vendor/README.md. So the order stays the one the listener
        // arranged, and the flag goes where it belongs.
        runCatching { NativeBridge.setShuffle(shuffleModeEnabled) }

        // And the engine is given the new order at once.
        //
        // Reordering only this side is what made shuffling break playback: the
        // engine went on playing the list it was handed, the screen followed
        // the tracks the engine announced, and the two orders no longer agreed
        // on what came next. A skip then asked for the track after the one on
        // screen while the engine stepped through its own list, so tracks
        // appeared to be missed — and it survived shuffle being turned off
        // again, because turning it off is another reorder this side only.
        //
        // Handed over as an order rather than as a load. A load would restart
        // the decoder, and a reordering of what comes later has no business
        // interrupting the song that is playing.
        pushOrder()
        invalidateState()
        return Futures.immediateVoidFuture()
    }

    /**
     * Hands the engine the running order, without touching what is playing.
     *
     * A load would restart the decoder; a change to what comes *after* the
     * current track has no business interrupting it. When it cannot be sent the
     * queue is marked stale, and the next skip rebuilds it wholesale — better a
     * load then than a wrong order now.
     */
    private fun pushOrder() {
        if (queue.items.isEmpty()) return
        // A skip held while paused: the engine is still on another track than
        // the screen, and telling it this index is where it is would be a lie.
        // The whole queue goes over with the skip, on play; see deferredSkip.
        if (deferredSkip) {
            engineQueueStale = true
            return
        }
        engineIndex = queue.currentIndex
        runCatching {
            NativeBridge.setQueueOrder(queue.items.map { it.uri }, queue.currentIndex)
        }.onSuccess {
            // The engine is on this list now, so whatever made the queue stale
            // earlier has been answered. Left standing, the flag sent the next
            // skip the long way round -- a reload, and a gap in the song -- for
            // an order the engine had already been handed.
            engineQueueStale = false
        }.onFailure {
            android.util.Log.w("SquarePlayer", "could not reorder: ${it.javaClass.simpleName}")
            engineQueueStale = true
        }
    }

    override fun handleSetRepeatMode(repeatMode: @Player.RepeatMode Int): ListenableFuture<*> {
        if (onRemote("repeat") { id ->
                dev.lelonio.square.data.RemoteConnect.setRepeat(
                    id,
                    context = repeatMode == Player.REPEAT_MODE_ALL,
                    track = repeatMode == Player.REPEAT_MODE_ONE,
                )
            }
        ) {
            return Futures.immediateVoidFuture()
        }
        this.repeatMode = repeatMode
        engine("repeat") {
            NativeBridge.setRepeat(
                repeatContext = repeatMode == Player.REPEAT_MODE_ALL,
                repeatTrack = repeatMode == Player.REPEAT_MODE_ONE,
            )
        }
        invalidateState()
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        released = true
        coverOwnerAlive.set(false)
        mediaPolicy.close()
        handler.removeCallbacks(settleSkip)
        handler.removeCallbacks(retryLoad)
        scope.cancel()
        handler.removeCallbacks(clusterSoon)
        handler.removeCallbacks(clusterLater)
        remoteTarget = null
        pendingRemoteVolume.set(null)
        remoteCommands.shutdown()
        focus.release()
        if (shutdownEngineOnRelease) engine("shutdown") { NativeBridge.shutdown() }
        return Futures.immediateVoidFuture()
    }

    // --- NativeEvents: arrives on a tokio worker thread ---

    override fun onEvent(type: String, uri: String, positionMs: Long) = enqueueEvent(type, uri, positionMs, null)

    override fun onLeasedEvent(type: String, uri: String, positionMs: Long, revision: Long) =
        enqueueEvent(type, uri, positionMs, revision)

    private fun enqueueEvent(type: String, uri: String, positionMs: Long, revision: Long?) {
        if (revision != null && !dev.lelonio.square.data.SpotifyNetworkPolicy.isCurrent(revision)) return
        // Downloads travel on this channel because the engine has one listener
        // and one JVM attachment, not because they have anything to do with
        // what is playing. Taken off here rather than posted to the player's
        // handler, where a progress tick several times a second would queue
        // behind whatever the player is in the middle of.
        if (dev.lelonio.square.download.DownloadEvents.accept(type, uri, positionMs)) return
        if (type == "key_refused") {
            handler.post { if (!released) onKeyRefused(positionMs) }
            return
        }
        // Nor has the phone's volume, moved from another device.
        if (type == "connect_volume") {
            handler.post { if (!released) onConnectVolume?.invoke(positionMs.toInt()) }
            return
        }
        val rxSequence = airPodsRxSequence.incrementAndGet()
        if (type == "playing" || type == "paused" || type == "stopped") {
            receivedPlaybackIntent.updateAndGet { previous ->
                if (previous == null || rxSequence > previous.first) rxSequence to (type == "playing") else previous
            }
        }
        handler.post {
            if (revision == null || dev.lelonio.square.data.SpotifyNetworkPolicy.isCurrent(revision)) {
                applyEvent(type, uri, positionMs, rxSequence)
            }
        }
    }

    /**
     * Jumps to the next track if it is one the engine cannot know about.
     *
     * Called as the current track ends, not when the track was queued: a reload
     * mid-playback restarts what is playing, while here there is a moment of
     * silence to do it in anyway.
     */
    private fun takeOverForQueued(): Boolean {
        val next = queue.currentIndex + 1
        if (!engineQueueStale || next > queue.items.lastIndex) return false
        if (!queue.items[next].queued) return false
        requestSkipTo(next, 0L)
        return true
    }

    /**
     * Moves to the next track with no Connect device to do it.
     *
     * Loading a song makes this phone the device that plays, and takes the
     * account's music with it. Playing from a file while the session was away
     * takes nothing from anybody; the song after it stopped a PC that had begun
     * meanwhile, and nobody had asked for it now (C-4). So with a session
     * there, and another device playing by the account's word, the account is
     * asked again, for that word may be from before. If it is so the music
     * stays there, and the next song waits here for Play.
     */
    private fun advanceOffline() {
        if (deviceGone || !musicElsewhere()) return goOnTo(nextOffline())
        scope.launch {
            val answered = accountAnew()
            // Something was chosen meanwhile, or paused.
            if (released || !wantPlay || !trackEnded) return@launch
            val next = nextOffline()
            if (next == null || !answered || !musicElsewhere()) return@launch goOnTo(next)
            leaveTheMusicElsewhere()
            queue.currentIndex = next
            trackEnded = false
            positionMs = 0
            playWhenReady = false
            playbackState = Player.STATE_READY
            engineQueueStale = true
            invalidateState()
        }
    }

    /** The end of the queue, with nothing to repeat: stopped rather than left buffering on a track that already finished. */
    private fun goOnTo(next: Int?) = if (next != null) requestSkipTo(next, 0L) else endOfQueue()

    /**
     * Repeat is honoured here rather than left to the engine for the same
     * reason the advance is: repeat lives in the Connect state, and offline
     * there is none. What the listener set on the button is what happens.
     */
    private fun nextOffline(): Int? = when {
        repeatMode == Player.REPEAT_MODE_ONE -> queue.currentIndex
        queue.currentIndex < queue.items.lastIndex -> queue.currentIndex + 1
        repeatMode == Player.REPEAT_MODE_ALL && queue.items.isNotEmpty() -> 0
        else -> null
    }

    /** Whether the song on screen, when it ends by itself, gives way to a different one: nothing else can fade in under it. */
    private val anotherSongFollows: Boolean
        get() {
            val items = queue.items
            val next = when {
                repeatMode == Player.REPEAT_MODE_ONE -> return false
                queue.currentIndex < items.lastIndex -> items[queue.currentIndex + 1]
                repeatMode == Player.REPEAT_MODE_ALL -> items.firstOrNull()
                else -> null
            }
            return next != null && next.uri != items.getOrNull(queue.currentIndex)?.uri
        }

    private fun endOfQueue() {
        wantPlay = false
        playWhenReady = false
        focus.abandonFocus()
        onPlaybackActive(false)
        playbackState = Player.STATE_ENDED
        invalidateState()
    }

    /** Whether the listener has been told Spotify is refusing songs. */
    private var refusalShown = false

    /** For [KeyRefusalNotes]: whether Spotify refuses this account every song. */
    private val appContext: android.content.Context = context.applicationContext

    private fun rememberAccountRefused(refused: Boolean) =
        KeyRefusalNotes.setAccountRefused(appContext, refused)

    /**
     * Spotify refusing the key a song needs to play, or giving them again: 0
     * over, 1 refused, 2 refused to this account whatever is tried; see
     * audio_key.rs (C18, from Square a9d42238, e71a746c and 15f53cb6).
     *
     * Said through [CoreHost.onPlaybackRefused], in words for the listener
     * rather than the reason: otherwise the song sits at the start with no time
     * on it, and what that looks like is the app broken. Once for a run of
     * refusals, and once more if the run turns out to be the account's, since
     * the advice is not the same.
     */
    private fun onKeyRefused(what: Long) {
        if (what == 0L) {
            refusalShown = false
            rememberAccountRefused(false)
            return
        }
        // Said only while a song is waiting to start: play wanted, and the
        // track on screen not sounding yet. A refusal that lands while music is
        // coming out of the speaker, or with nothing wanted at all (a download
        // on its own), is not something the listener is waiting on.
        if (!wantPlay || sounding) return
        val account = what == 2L || KeyRefusalNotes.accountRefused(appContext)
        if (what == 2L) {
            rememberAccountRefused(true)
        } else if (refusalShown) {
            return
        }
        refusalShown = true
        runCatching { host.onPlaybackRefused(account) }
            .onFailure { android.util.Log.w("SquarePlayer", "could not say that Spotify refused the song", it) }
    }

    private fun applyEvent(type: String, uri: String, eventPositionMs: Long, rxSequence: Long) {
        if (released) return
        // A song playing is the account being given keys after all.
        if (type == "playing") rememberAccountRefused(false)
        // Something other than the track the engine was paused on is playing:
        // chosen elsewhere (C15). The held skip is dropped, before the index
        // below is read, so the screen follows what is actually playing.
        if (type == "playing" && deferredSkip && uri != deferredHeldUri) dropDeferredSkip()
        // The engine executing our own dispatched PLAY is not an application or remote command:
        // only a later event for the same track, with no intervening command, can be it.
        val ownPlay = airPodsPendingPlay?.takeIf {
            it.second == uri && rxSequence > airPodsPlayRxFloor && airPodsAutomationLocal
        }
        when {
            type == "playing" && ownPlay != null -> { airPodsPendingPlay = null; airPodsAppliedPlay = ownPlay.first }
            // native play() may first adopt/reload the same track through Connect.
            type == "loading" && ownPlay != null -> Unit
            // "cluster" is deliberately absent: every Connect state update this device sends,
            // including the one for our own PAUSE/PLAY, is answered with one (vendored
            // Spirc::set_cluster_listener). A real takeover reaches showRemote/standby instead.
            type in setOf("loading", "stopped", "end_of_track", "unavailable", "volume", "playing") -> airPodsOverride()
        }
        if (type == "paused") {
            val pending = airPodsPendingPause
            airPodsAppliedPause = pending?.first.takeIf {
                pending != null && pending.second == uri && rxSequence > airPodsPauseRxFloor && airPodsAutomationLocal
            }
            airPodsPendingPause = null
            // A pause received after our PLAY ends that resume; an older queued one does not.
            if (rxSequence > airPodsPlayRxFloor) { airPodsPendingPlay = null; airPodsAppliedPlay = null }
        }

        val previousAcknowledgement = airPodsPublishingAcknowledgement
        airPodsPublishingAcknowledgement = when (type) {
            "paused" -> airPodsAppliedPause?.let { it to false }
            "playing" -> airPodsAppliedPlay?.let { it to true }
            else -> null
        }
        try {
            publishEventState(type, uri, eventPositionMs, rxSequence)
        } finally {
            airPodsPublishingAcknowledgement = previousAcknowledgement
        }
    }

    private fun publishEventState(type: String, uri: String, eventPositionMs: Long, rxSequence: Long) {
        // The end of a song said a crossfade early, with no other song to have ready (R-21, B-8): it goes on, and its
        // real end will be said too.
        if (type == "end_of_track" && eventPositionMs == NativeBridge.END_EARLY && !anotherSongFollows) return
        // Nor is it the end of the song on screen when the queue has gone on from it: with a crossfade the early
        // word moves it, and the real end of a song sought to its last moments may cross the next load (B-7).
        if (type == "end_of_track" && uri != queue.items.getOrNull(queue.currentIndex)?.uri &&
            queue.items.any { it.uri == uri }
        ) return
        val hadEnded = trackEnded
        if (type == "end_of_track") endedSincePlaying = true
        if (type == "playing" && endedSincePlaying) {
            endedSincePlaying = false
            turn++
        }
        // What the engine holds is a fact about the engine, not about what the
        // listener wants, so it is read before the filter below: a stop that
        // came in before the last command emptied the player all the same.
        // Events arrive in order, so a later load or play still clears it.
        if (type in setOf("playing", "loading", "paused", "stopped", "end_of_track")) enginePlays = type == "playing"
        when (type) {
            "playing", "paused", "position" -> {
                enginePlace = uri to eventPositionMs
                // The account's song, heard here: this is where it is now, and where the next Play takes it from.
                standby?.let { if (it.uri == uri) standby = it.copy(positionMs = eventPositionMs) }
            }
            "loading", "stopped", "end_of_track" -> enginePlace = null
        }
        when (type) {
            "stopped" -> {
                engineEmpty = true
                // The end of the queue: the song starts over; see trackEnded.
                if (trackEnded) {
                    trackEnded = false
                    positionMs = 0
                }
            }
            "loading", "playing", "paused" -> {
                if (uri.isNotEmpty()) engineEmpty = false
                trackEnded = false
            }
            "end_of_track" -> trackEnded = uri.isEmpty() || uri == queue.items.getOrNull(queue.currentIndex)?.uri
        }
        if (type in setOf("playing", "paused", "stopped") && rxSequence <= playbackIntentRxFloor) {
            // A prior pause still confirms a current pause, including one
            // received just before a focus interruption. Only a newer play or
            // a full stop makes that old confirmation irrelevant.
            if (type == "playing" || wantPlay || playbackState == Player.STATE_IDLE) {
                // Except that a stop empties the engine whatever came after it.
                if (type == "stopped" && wantPlay) emptiedUnderAPlay()
                return
            }
        }
        if (type == "playback_restore_bound") {
            runCatching {
                val binding = Json.parseToJsonElement(uri).jsonObject
                listeningOccurrence.nativeRestoreBound(binding.getValue("nonce").jsonPrimitive.content,
                    binding.getValue("request").jsonPrimitive.content, isRemotePlayback)
            }
            return
        }
        // Request identity uses the existing JNI event channel; it is not a track URI.
        if (type == "playback_request") {
            listeningOccurrence.nativeEvent(type, uri, queue.currentIndex, isRemotePlayback)
            return
        }

        // One line per track change, and nothing for the events that arrive
        // several times a second. What a skip that nobody asked for looks like
        // afterwards is a sequence of these, and without them the only record
        // of it is the engine's own log — which says what the engine did, not
        // what this side made of it.
        if (type != "position" && type != "progress") {
            android.util.Log.i(
                "SquarePlayer",
                "engine $type at ${eventPositionMs}ms " +
                    "(queue ${queue.currentIndex}/${queue.items.size}, engine $engineIndex, " +
                    "sounding=$sounding, skipPending=$skipPending, own=$ownQueuePending, empty=$engineEmpty)",
            )
        }

        // A song fetched ahead of its turn that could not be had: the one that
        // sounds goes on, and that one is loaded when its turn comes. Taken for
        // the song on screen, it skipped the song the listener was in the middle of.
        val onScreen = queue.items.getOrNull(queue.currentIndex)?.uri
        if (type == "unavailable" && uri.isNotEmpty() && uri != engineLoads && (sounding || uri != onScreen)) return
        when (type) {
            "loading" -> { engineLoads = uri; gaveUpOn = null }
            "playing", "paused", "stopped", "position" -> { engineLoads = null; gaveUpOn = null }
            "unavailable" -> if (eventPositionMs != NativeBridge.SONG_UNPLAYABLE) gaveUpOn = uri
        }

        // Nothing is coming out of the speaker any more, so the next load is a
        // real move rather than a head start on what is coming.
        if (type == "stopped" || type == "end_of_track" || type == "unavailable") {
            sounding = false
        }

        // The engine decides what plays next now, so the current index is
        // followed rather than set: an advance, a remote skip from another
        // device and a local one all arrive here the same way.
        if (uri.isNotEmpty()) {
            val authoritative = if (type == "playing" && queue.items.count { it.uri == uri } > 1) {
                runCatching {
                    val snapshot = Json.parseToJsonElement(nativeQueueSnapshot()).jsonObject
                    if (snapshot["trackUri"]?.jsonPrimitive?.content != uri) null
                    else nativeQueueOccurrence(queue.items.map { it.uri },
                        snapshot.getValue("tracks").jsonArray.map { it.jsonPrimitive.content },
                        snapshot.getValue("index").jsonPrimitive.int, uri)
                }.getOrNull()
            } else null
            val index = authoritative ?: queue.nearestIndexOf(uri,
                engineIndex.takeIf { it >= 0 } ?: queue.currentIndex)
            val taken = standby?.takeIf { it.uri == uri }
            if (taken != null) resuming = null
            // The account's last track stops standing in the moment this phone
            // has one of its own again.
            //
            // Except while the engine is on that very track and the queue behind
            // it has not arrived: taking the account's track back is a load with
            // no queue attached, and dropping the mirror at the first event
            // would put the old queue's song on screen for the second or two the
            // service needs to resolve the new one. See [standby].
            if ((type == "playing" || type == "loading") &&
                (index >= 0 || uri != standby?.uri)
            ) {
                dropStandby()
            }
            if (
                index < 0 && !ownQueuePending &&
                (type == "loading" || type == "playing" && unknownAsked != uri)
            ) {
                // Not ours: somebody else chose it. Asked for once per track,
                // and only on a track that is actually starting, so a position
                // report on a queue mid-rebuild does not set this going. One
                // that is loaded again is asked for again: its list may not
                // have been read the first time.
                android.util.Log.i(
                    "SquarePlayer",
                    "engine event $type for an item outside this queue of ${queue.items.size}",
                )
                // The same song, that the engine is still trying to load, may have been paused meanwhile.
                if (unknownAsked != uri) pausedSince = false
                unknownAsked = uri
                onUnknownTrack?.invoke(uri)
            }
            if (index >= 0) {
                unknownAsked = null
                ownQueuePending = false
                handler.removeCallbacks(giveUpOnOwnQueue)
                engineIndex = index
                if (index == queue.currentIndex) {
                    // The engine is where it was asked to be.
                    skipPending = false
                    handler.removeCallbacks(skipGaveUp)
                    skipInFlight = false
                    if (type == "playing") sounding = true
                    // A load is of the place that was asked for, or of the one the
                    // song had stopped at: the engine does not say which, and a
                    // zero here lost it for good when the load then failed (R-3).
                    if (type == "playing" || type == "loading" && hadEnded) positionMs = 0
                    if (type == "loading" && taken != null) positionMs = taken.positionMs
                } else if (!skipPending && type == "playing") {
                    // The engine is the truth about what is coming out of the
                    // speaker. While a skip is on its way its events are about
                    // the track being left, and following them dragged the
                    // screen backwards — but once nothing is outstanding, the
                    // screen was simply wrong to disagree.
                    //
                    // Only what is playing. A load is not a track change:
                    // the engine fetches what is coming next while the current
                    // song plays, and following those walked the screen one or
                    // two songs ahead of the speaker. A run of tracks the
                    // account cannot play still lands here, because each of
                    // those ends in the engine playing something and that is
                    // the event this follows.
                    queue.currentIndex = index
                    skipInFlight = false
                    sounding = type == "playing"
                    positionMs = 0
                } else if (!skipPending && (type == "loading" && (hadEnded || taken != null) || type == "unavailable")) {
                    // Loads that are a track change: the one after the end of a
                    // song, that of the account's song asked for here, which was
                    // on the screen, and the one that has just failed ([engineLoads]).
                    // Left on the song before, the screen went round for ever: the
                    // failure was not its own, and nobody asked for the next one
                    // again (B-1).
                    queue.currentIndex = index
                    skipInFlight = false
                    positionMs = taken?.positionMs ?: 0
                }
            }
        }

        when (type) {
            "loading" -> {
                playbackState = Player.STATE_BUFFERING
                if (awaitedOutside != null || uri == queue.items.getOrNull(queue.currentIndex)?.uri) forgetFailedLoad()
                if (uri.isNotEmpty()) bandwidth.loading(uri)
                loadInFlight = true
                // Paused as the song before ended: no word of that pause will come.
                if (!wantPlay) playWhenReady = false
                handler.removeCallbacks(stallWatch)
            }
            "playing" -> {
                // Music this side did not start (see [takeFocusOnEnginePlay]): asked for now, and
                // refused means something else has the output, so it stops rather than talk over it.
                if (((takeFocusOnEnginePlay || needsFocusOnEnginePlay) && !focus.requestFocus(takeBack = false)) ||
                    focus.isPlaybackSuppressed
                ) {
                    wantPlay = false
                    engine("pause", pauseCommand)
                    return
                }
                playbackState = Player.STATE_READY
                playWhenReady = true
                wantPlay = true
                pausedSince = false
                if (uri.isNotEmpty()) bandwidth.playing(uri)
                loadInFlight = false
                forgetFailedLoad()
                failures = 0
                retries = 0
                passedOne = false
                unplayable = 0
                expectProgress()
                // Started from elsewhere (another device, a headset) with a
                // skip still held: the listener chose the track on screen.
                if (deferredSkip) sendDeferredSkip()
                if (!skipInFlight) positionMs = eventPositionMs
                // Here as well as in handleSetPlayWhenReady: a pause can arrive
                // from the notification, from a headset button or from another
                // Connect device, and only this path sees all of them.
                onPlaybackActive(true)
                onEnginePlaying?.invoke(uri)
            }
            "paused" -> {
                playbackState = Player.STATE_READY
                playWhenReady = false
                wantPlay = false
                pausedSince = true
                // A Connect pause releases focus too. Preserve only the resume
                // ticket for a pause this controller caused for an interruption.
                focus.onPlaybackPaused()
                // A pause is not a stall.
                handler.removeCallbacks(stallWatch)
                // A held skip's position is the screen's, not the old track's.
                if (!skipInFlight && !deferredSkip) positionMs = eventPositionMs
                onPlaybackActive(false)
            }
            "position" -> {
                // Progress arrived, so the stream is keeping up: the watch is
                // wound again rather than left to fire.
                expectProgress()
                // The old track goes on reporting until the new one starts.
                // Taking those would run the bar forward on a song that is no
                // longer the one on screen.
                if (skipPending || skipInFlight) return
                positionMs = eventPositionMs
            }
            "stopped" -> {
                // Nothing loaded any more: a held skip has nothing to step from.
                // The track it chose stays on screen, though, and the next play
                // loads it where the listener left it; see engineEmpty, set above.
                dropDeferredSkip()
                // The engine has gone past all that was left, and has nothing more to try.
                if (unplayable > 0 && wantPlay && !musicElsewhere()) sayNothingPlayable()
                playbackState = Player.STATE_IDLE
                playWhenReady = false
                wantPlay = false
                focus.abandonFocus()
                onPlaybackActive(false)
            }
            // Shuffle as the account holds it, which is not always as this phone
            // left it: another client can set it on this device, and a handover
            // brings the account's own along with the music. The order stays
            // this side's to draw — the device only ever carries the flag now,
            // see native/vendor/README.md — so what arrives is applied to the
            // queue here and handed straight back as an order.
            //
            // Only on a real change. The engine says it again after every load,
            // and reshuffling a queue that is already shuffled would draw a new
            // random order under a song the listener is in the middle of.
            "shuffle" -> {
                val wanted = eventPositionMs != 0L
                if (wanted != shuffleEnabled) {
                    shuffleEnabled = wanted
                    queue.setShuffled(wanted)
                    onQueueChanged()
                    pushOrder()
                }
            }
            // 0 off, 1 the context, 2 the track: see the note beside the event
            // in native/src/engine.rs, where the protocol's two flags become one
            // number because a player with three buttons can draw nothing else.
            "repeat" -> {
                repeatMode = when (eventPositionMs) {
                    2L -> Player.REPEAT_MODE_ONE
                    1L -> Player.REPEAT_MODE_ALL
                    else -> Player.REPEAT_MODE_OFF
                }
            }
            // Both used to advance the queue from here. The engine does it now
            // — it owns the queue — so acting on them as well would skip two
            // tracks for every one that ended.
            //
            // Except for a track put here by "add to queue": the engine's list
            // does not contain it, so left alone it would play the playlist's
            // own next one and the queued track would never be heard. Taking
            // over reloads the queue, which is the only way to tell Spirc about
            // an insertion.
            // Something changed on another of the account's devices. Nothing
            // here plays, so nothing here has to react: the state is read and
            // published, and whoever is showing it redraws.
            "cluster" -> {
                refreshRemoteState()
                if (wordAwaited) loadAgain(said = true)
                // And again shortly after.
                //
                // A handover is two facts arriving separately: the account says
                // which device is active, and the engine works out whether that
                // is this one. They settle a moment apart, and whichever is
                // read first leaves the screen describing the wrong device
                // until something else happens to change it, which can be
                // never.
                //
                // Coalesced: an update arrives after every state update this
                // device sends as well, and each read is four calls into the
                // engine and a queue's worth of JSON on this thread. Two pending
                // looks are enough however many updates asked for them.
                clusterRevision = dev.lelonio.square.data.SpotifyNetworkPolicy.revision
                handler.removeCallbacks(clusterSoon)
                handler.removeCallbacks(clusterLater)
                handler.postDelayed(clusterSoon, 700)
                handler.postDelayed(clusterLater, 2_000)
                return
            }

            "end_of_track" -> {
                listeningOccurrence.nativeEvent(type, uri, queue.currentIndex, isRemotePlayback)
                // With a Connect device on this track it is the device that
                // decides what comes next, and this side only steps in for a
                // track it queued itself. Without one the queue stops dead at
                // the end of every song unless this moves it on.
                if (offline) {
                    advanceOffline()
                    return
                }
                takeOverForQueued()
                return
            }

            // What came of a handshake. The service shows it; nothing about
            // the player changes, because the player was never waiting for it.
            "session" -> {
                if (eventPositionMs == NativeBridge.SESSION_CONNECTED) retryFailedLoad()
                onSession?.invoke(eventPositionMs)
                return
            }

            // A track the engine could not load, after it has already tried
            // again a few times. The row is on it by now, unless a skip is on
            // its way elsewhere; one fetched ahead of its turn has been left
            // above.
            "unavailable" -> {
                engineLoads = null
                val current = queue.items.getOrNull(queue.currentIndex)?.uri
                if (uri.isEmpty() || uri == current) {
                    loadInFlight = false
                    if (eventPositionMs != NativeBridge.SONG_UNPLAYABLE) onLoadFailed()
                    else if (!wantPlay) {
                        // Nothing moves on in a pause, here nor in the engine: the next play goes past it (C-3).
                        playbackState = Player.STATE_READY
                        if (offline) loadFailed = true
                    } else {
                        unplayable++
                        // With a Connect device on this queue the device goes past it.
                        if (!takeOverForQueued() && offline) passUnplayable()
                    }
                } else if (eventPositionMs != NativeBridge.SONG_UNPLAYABLE && queue.items.none { it.uri == uri }) {
                    loadInFlight = false
                    onLoadFailed(outside = uri)
                }
                invalidateState()
                return
            }
            else -> return
        }
        // Whether the music is here or somewhere else can change without any
        // word from the account: taking playback back starts this player, and
        // the cluster may say nothing for a minute afterwards. The screen was
        // deciding with an answer from before the handover, which is how a
        // pause pressed here went out to a laptop.
        if (type == "playing" || type == "paused" || type == "stopped") {
            refreshRemoteState()
        }

        listeningOccurrence.nativeEvent(type, uri, queue.currentIndex, isRemotePlayback, notify = false)
        invalidateState()
        listeningOccurrence.notifyListeners()
    }

    /**
     * @param index part of the uid because Media3 requires uids to be unique
     *   across the playlist, and a playlist may legitimately contain the same
     *   track more than once — using the URI alone crashes with
     *   "Duplicate MediaItemData UID in playlist".
     */
    private fun toMediaItemData(index: Int, track: PlayQueue.Track) =
        MediaItemData.Builder("$index ${track.uri}")
            .setMediaItem(
                MediaItem.Builder()
                    .setMediaId(track.uri)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(track.title)
                            .setArtist(track.artist)
                            .setDurationMs(track.durationMs.takeIf { it > 0 })
                            // Same as MainActivity.toMediaItem: the kept copy
                            // wins, so the notification has a cover offline.
                            .setArtworkUri(track.artworkUri?.let { artwork ->
                                if (dev.lelonio.square.data.SpotifyNetworkPolicy.manual.value && artwork.scheme in listOf("http", "https"))
                                    dev.lelonio.square.download.DownloadExtras.fileOf(artwork.toString(), "art")?.let(android.net.Uri::fromFile)
                                else artwork
                            })
                            // And the picture itself, when it is in hand. See
                            // [covers]: a URI alone has never reached the
                            // phone's media panel.
                            .apply {
                                covers[track.artworkUri?.toString()]?.let {
                                    setArtworkData(
                                        it,
                                        MediaMetadata.PICTURE_TYPE_FRONT_COVER,
                                    )
                                }
                            }
                            // Put back, because this item is rebuilt rather than
                            // passed through: whatever is not restored here is
                            // lost to everything reading the player, which is
                            // how the artist's name stopped being a link the
                            // moment the queue was rebuilt.
                            .setExtras(
                                android.os.Bundle().apply {
                                    queue.contextLabel.takeIf { it.isNotEmpty() }?.let {
                                        putString(EXTRA_CONTEXT_LABEL, it)
                                    }
                                    queue.contextUri?.let {
                                        putString(dev.lelonio.square.ui.EXTRA_CONTEXT_URI, it)
                                    }
                                    // Read when the queue passes to Soloist.
                                    putBoolean(dev.lelonio.square.ui.EXTRA_CONTEXT_ORDERED, queue.contextIsOrdered)
                                    // Whether the listener put this one here by
                                    // hand. The queue has always known; the
                                    // rebuilt item did not carry it back, so
                                    // nothing above the session could tell a
                                    // track somebody queued from one the
                                    // playlist happened to hold.
                                    if (track.queued) {
                                        putBoolean(dev.lelonio.square.ui.EXTRA_PLAY_NEXT, true)
                                    }
                                    if (index == queue.cycleAnchorIndex) {
                                        putBoolean(dev.lelonio.square.ui.EXTRA_QUEUE_CYCLE_ANCHOR, true)
                                    }
                                    track.artistUri?.let {
                                        putString(dev.lelonio.square.ui.EXTRA_ARTIST_URI, it)
                                    }
                                    // L1, L7 (Square 067fe5d5, 8a2cb31b).
                                    track.albumUri?.let {
                                        putString(dev.lelonio.square.ui.EXTRA_ALBUM_URI, it)
                                    }
                                    if (track.explicit) {
                                        putBoolean(dev.lelonio.square.ui.EXTRA_EXPLICIT, true)
                                    }
                                    val credited = track.artists.filter { it.uri != null }
                                    if (track.artist.isNotBlank() || credited.isNotEmpty()) {
                                        putString(dev.lelonio.square.ui.EXTRA_ARTIST_MEDIA_ID, track.uri)
                                    }
                                    if (credited.isNotEmpty()) {
                                        putStringArrayList(
                                            dev.lelonio.square.ui.EXTRA_ARTIST_NAMES,
                                            ArrayList(credited.map { it.name }),
                                        )
                                        putStringArrayList(
                                            dev.lelonio.square.ui.EXTRA_ARTIST_URIS,
                                            ArrayList(credited.map { it.uri!! }),
                                        )
                                    }
                                },
                            )
                            .build(),
                    )
                    .build(),
            )
            .setDurationUs(track.durationMs * 1_000)
            .setIsSeekable(true)
            .setIsDynamic(false)
            .build()

    private companion object {
        /** False only when Android says there is no working network at all. */
        fun networkWorks(context: android.content.Context): Boolean = runCatching {
            val manager = context.getSystemService(android.net.ConnectivityManager::class.java)
            val active = manager.activeNetwork ?: return false
            manager.getNetworkCapabilities(active)
                ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) != false
        }.getOrDefault(true)

        /**
         * How long the music may go without reporting progress before the
         * buffer is taken to have run dry.
         *
         * Progress arrives once a second, so three is a gap and not a jitter.
         */
        const val STALL_AFTER_MS = 3_500L

        /**
         * How large an embedded cover may be.
         *
         * Everything in the player's state crosses a binder to every controller,
         * and a transaction has a megabyte to live in. Spotify's 300px covers
         * are a fraction of this; the limit is here so that a surprising one
         * costs a missing picture rather than a dead session.
         */
        const val MAX_COVER_BYTES = 400_000

        /**
         * How long skips are gathered for before the engine is told.
         *
         * Long enough that a run of taps becomes one decision, short enough
         * that a single skip does not feel delayed.
         */
        const val SKIP_SETTLE_MS = 220L

        /**
         * How long a skip is given to land before its events count again.
         *
         * Long enough for a slow load — the network is the reason this exists —
         * and short enough that a command lost on the way does not leave the
         * screen ignoring the engine for ever.
         */
        const val SKIP_CONFIRM_MS = 8_000L

        /**
         * How long a queue is given to reach the engine; see [ownQueuePending].
         *
         * Measured at about seven hundred milliseconds from the tap to the
         * first event about the new track, on a cold session that was still
         * connecting. This is that with room to spare, and short enough that a
         * queue which never arrived leaves adoption working again.
         */
        const val OWN_QUEUE_MS = 6_000L

        /**
         * A song that did not load, asked for again: at once a second time with
         * a network there, else after half a minute, a minute, and so on up to
         * five. The session coming back does not wait for any of these.
         */
        const val TRIES_PER_SONG = 2
        const val SECOND_TRY_MS = 2_000L
        const val RETRY_FIRST_MS = 30_000L
        const val RETRY_MAX_MS = 5 * 60_000L

        /** How long the engine has to say a first word of the account's song ([takeAccountsSong]). */
        const val RESUME_ANSWER_MS = 15_000L

        /** Ducked volume, as a fraction of the current one. */
        const val DUCK_FACTOR = 0.3f

        /** [COMMANDS], and the other device's volume (R12). */
        val REMOTE_COMMANDS: Player.Commands by lazy {
            COMMANDS.buildUpon().addAll(
                Player.COMMAND_GET_DEVICE_VOLUME,
                Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS,
                Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS,
            ).build()
        }

        /** Everything the engine and this queue can actually carry out. */
        val COMMANDS: Player.Commands = Player.Commands.Builder()
            .addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_PREPARE,
                Player.COMMAND_STOP,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_MEDIA_ITEM,
                Player.COMMAND_SET_MEDIA_ITEM,
                // Required for setMediaItems(list, index, position). Without it
                // SimpleBasePlayer drops the call silently, so the queue is
                // never handed over and the following play() reaches a stopped
                // engine: "Player::play called from invalid state: Stopped".
                Player.COMMAND_CHANGE_MEDIA_ITEMS,
                Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                Player.COMMAND_GET_TIMELINE,
                Player.COMMAND_GET_METADATA,
                Player.COMMAND_SET_SHUFFLE_MODE,
                Player.COMMAND_SET_REPEAT_MODE,
                // Speed and pitch are done by the platform's time stretcher in
                // AudioOutput, not by the engine, so this is genuinely supported.
                Player.COMMAND_SET_SPEED_AND_PITCH,
                Player.COMMAND_RELEASE,
            )
            .build()
    }
}
