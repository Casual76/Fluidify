// SPDX-License-Identifier: GPL-3.0-or-later
// Follows Square's SoloistPlayer.kt (fa0666d7, 6fb47fa4, d9e9ae8e, 3e64d78e,
// 61e5ffa0) in what it shows and how it commands: Soloist's WebSocket for
// what it says and for quick commands, Connect (through librespot) to start a
// queue. Written again, much smaller: no effects, no dissolves, no DJ or mix
// (S7), no Jam.
package dev.lelonio.square.playback.soloist

import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * Starts a queue on Soloist: Spotify Connect's `play`, sent through the app's
 * own Spotify session (librespot) to Soloist's device, since Soloist's
 * WebSocket plays one URI and no list. Blocking (network): called off the main
 * thread. False when it could not be sent.
 */
fun interface SoloistQueueSender {
    fun play(request: SoloistPlayRequest): Boolean

    /** Captured once, before the Play is queued on the command worker. */
    fun linkInternalTrack(): Boolean = true

    /** Full Connect rows and revision, read together for an idempotent replacement. */
    fun queueForEdit(): String? = null
    fun replaceQueue(device: String, body: String): Boolean = false

    /**
     * Takes [uid] out of Soloist's queue (`remove`) or moves it in front of
     * [before] (`move`, null: last): Connect's `set_queue`, built from the
     * queue Soloist published to the account. Blocking; false when not sent.
     */
    fun edit(op: String, uid: String, before: String?): Boolean = false

    /** Any other Connect command for Soloist's device ([SoloistConnectCommands]); false if not sent. */
    fun command(body: String): Boolean = false
}

/**
 * Android's audio focus for Soloist (the app's AudioFocusController, as for
 * librespot and the phone's files): taken before playing, given back on a
 * pause or a stop. Losing it pauses, "becoming noisy" (a headset unplugged)
 * pauses, and "may duck" lowers Soloist's own track ([SoloistAudio.duck]).
 */
interface SoloistFocus {
    /**
     * Before playing; false when the system refuses (a call): nothing plays.
     * [takeBack] true for a play the listener asked for (a button, the
     * notification, a headset, the watch): a focus suspended for a while (a
     * call, a navigation prompt, the Wrapped stories) is asked for again.
     * False for Soloist's own word that it plays (an echo): a suspended focus
     * is not taken back, and the answer is no while it is suspended.
     */
    fun request(takeBack: Boolean = true): Boolean

    /** Paused or stopped: given back, unless the pause was the focus's own (it may resume). */
    fun paused()

    val awaitingResume: Boolean get() = false

    fun release()

    /**
     * Soloist lost what it played (SoloistQueue.lost): given back, the resume
     * a call left behind included. Nothing plays here any more, and the end of
     * the call would otherwise send the list again over the device that took
     * the music. The app's controller releases by abandoning, so by default
     * the same thing.
     */
    fun abandon() = release()
}

data class SoloistPlayRequest(
    val uris: List<String>,
    val index: Int,
    val positionMs: Long,
    val paused: Boolean,
    /** The Spotify context the list comes from (a playlist, an album), if it is one. */
    val contextUri: String? = null,
    /** Set for a handover whose app-provided list is already in playback order. */
    val orderedRepeat: Int? = null,
    val linkInternalTrack: Boolean = true,
    /** Explicit intent, independent of the options left on the previous context. */
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val shuffleContext: Boolean = false,
) {
    val internalList get() = SoloistContexts.spotifyContext(contextUri) == null
    val singleTrack get() = internalList && linkInternalTrack
}

/**
 * Soloist as the session's player (Media3), for the playback service.
 *
 * What it shows comes from Soloist's WebSocket ([SoloistEngine.events]) and
 * from the list the app asked for ([SoloistQueue]: the app's list is the
 * queue, Soloist says where in it the music is); the position from Soloist's
 * word on it, carried on by the music actually heard
 * ([SoloistAudio.positionNow]), so the lyrics stay on the music.
 *
 * Every command goes to Soloist **in order**, through one channel: a list's
 * Connect play, then its play or pause, never the other way round.
 *
 * **No effects.** It offers no speed or pitch command, and the audio never
 * passes through Fluidify's effects chain (Alessio, D2): Soloist plays
 * untouched. [EFFECTS_OFF] is what the player screen reads (S6) to hide them.
 */
@UnstableApi
class SoloistPlayer(
    looper: Looper,
    private val engine: SoloistEngine,
    private val audio: SoloistAudio?,
    private val sender: SoloistQueueSender,
    private val io: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    /** Stopped: what to do with Soloist now that nobody here wants it (SoloistLink: a late, careful pause). */
    private val onStopped: () -> Unit = {},
    /** Released: the hooks on Soloist's audio come off. */
    private val onReleased: () -> Unit = {},
    private val focus: SoloistFocus? = null,
    /**
     * Whether another device has the account's music right now, read live
     * (SoloistLink: the engine's one reading of the cluster, against Soloist's
     * own id). Asked before a list Soloist has lost goes again: see
     * [handleSetPlayWhenReady].
     */
    private val musicElsewhere: () -> Boolean = { false },
    private val canResumeHere: () -> Boolean = { true },
    private val onPlayFailed: (SoloistPlayer) -> Unit = {},
    private val commandRevision: () -> Long = { 0L },
) : SimpleBasePlayer(looper) {
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queue = SoloistQueue<MediaItem> { it.mediaId }
    private val commands = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    private class Start(val request: SoloistPlayRequest, val revision: Long) {
        val uri = request.uris.getOrNull(request.index)
        @Volatile var issued = false
    }
    @Volatile private var starting: Start? = null
    @Volatile private var plan: SoloistQueuePlan? = null
    private var managed = false
    private var refillAt: Int? = null
    /** The internal Play starts its own timeout when it reaches the worker. */
    val awaitingInternalStart get() = starting?.request?.internalList == true
    private var position: SoloistPosition? = null
    private var playingShown = false
    private var writesBeforePlay: Long? = null
    private var awaitingAudibleEcho = false
    private var shuffle = false
    private var handoverOrder = false
    private var handoverWaitsForPlay = false
    private var handoverFocus: (() -> Boolean)? = null
    private var awaitingPause = false
    private data class Place(val uri: String, val at: Long)
    private var blockedAt: Place? = null
    private class Resume(val uri: String, val at: Long?, val deadline: Long, val manual: Boolean) {
        var channel: Long? = null
        var after: Long? = null
        var sending = false
        var sentOn: Long? = null
        var sentAt: Long? = null
        var offTargetSince: Long? = null
    }
    @Volatile private var resume: Resume? = null
    val awaitingFocusResume: Boolean get() = focus?.awaitingResume == true
    private val resumePending: Boolean get() = resume?.let { SystemClock.elapsedRealtime() < it.deadline } == true
    val resumeOnHandback: Boolean get() = resumePending && !runCatching { musicElsewhere() }.getOrDefault(true)
    private var lastTransport: Boolean? = null
    val playbackRequested: Boolean get() = lastTransport ?: queue.playWhenReady

    /** Who asks for the audio focus, and how (the listener's play, or Soloist's echo). */
    private val gate = SoloistFocusGate(focus)

    /** Smart Shuffle (S7), as Soloist says it is; [SoloistShuffle] for the screens. */
    private var smart = false
    private var repeat = "off"
    private var requestedRepeat = Player.REPEAT_MODE_OFF
    private var requestedShuffle = false

    init {
        main.launch {
            var reconnecting = false
            engine.status.collect { status ->
                if (reconnecting != status.reconnecting) {
                    reconnecting = status.reconnecting
                    // A Play with no samples must not keep another app silent
                    // through a socket restart. A fresh playing echo reacquires
                    // focus. If audio did start, Pause must remain available.
                    if (reconnecting && playingShown && writesBeforePlay != null &&
                        writesBeforePlay == audio?.audioWriteRevision
                    ) {
                        audio?.blockForFocusLoss()
                        playingShown = false
                        awaitingAudibleEcho = true
                        gate.paused()
                    }
                    if (!reconnecting) {
                        // A socket dropped before the worker got to this
                        // Play. Its previous ticket is no longer usable.
                        starting?.takeIf { !it.issued }?.let { start ->
                            engine.controlTicket()?.let { dispatchStart(start, it) }
                        }
                    }
                    invalidateState()
                }
                if (!reconnecting) tryResume()
            }
        }
        main.launch {
            engine.events.collect { event ->
                if (apply(event)) {
                    if (event is SoloistEvent.PlaybackState || event is SoloistEvent.PlaybackChanged) {
                        awaitingAudibleEcho = false
                    }
                    followFocus()
                    invalidateState()
                }
                if (event is SoloistEvent.PlaybackState || event is SoloistEvent.DeviceChanged) tryResume()
            }
        }
        // What Soloist already said, for a player made while it plays.
        send(SoloistCommand.Socket(SoloistMessages.getState()), SoloistCommand.Socket(SoloistMessages.getQueue()))
    }

    private val worker = io.launch {
        for (command in commands) runCatching { command() }
    }

    private fun send(vararg some: SoloistCommand) = send(some.toList())

    private fun send(some: List<SoloistCommand>, ticket: Long? = engine.controlTicket()) {
        if (ticket == null) return
        some.forEach { command ->
            if (command !is SoloistCommand.Play) {
                commands.trySend { if (ticket == engine.controlTicket()) run(command, ticket) }
                return@forEach
            }
            val request = command.request.copy(
                linkInternalTrack = sender.linkInternalTrack(),
                repeatMode = requestedRepeat,
                shuffleContext = requestedShuffle,
            )
            val start = Start(request, commandRevision())
            if (start.uri == null) return@forEach
            starting = start
            plan = null
            managed = request.singleTrack
            if (request.singleTrack && (request.orderedRepeat ?: request.repeatMode) == Player.REPEAT_MODE_ALL) {
                // A track context cannot implement repeat-all of the local list.
                returnInternalList(start)
                return@forEach
            }
            if (!request.paused) {
                writesBeforePlay = audio?.audioWriteRevision
                engine.onPlaySent()
            }
            dispatchStart(start, ticket)
        }
    }

    private fun dispatchStart(start: Start, ticket: Long) {
        commands.trySend {
            if (ticket != engine.controlTicket() || starting !== start || start.issued) return@trySend
            start.issued = true
            val request = start.request
            if (request.internalList && !request.paused) main.launch { watchStart(start) }
            run(SoloistCommand.Play(request), ticket)
        }
    }

    private fun returnInternalList(start: Start) {
        if (starting !== start) return
        starting = null
        if (start.revision == commandRevision() && handoverFocus == null &&
            !runCatching { musicElsewhere() }.getOrDefault(true)
        ) {
            // An active, idle Soloist can report the *previous* track's
            // position, including in an intermediate buffering state. Freeze
            // the requested place through the asynchronous session swap.
            val request = start.request
            queue.restage(request.positionMs, request.orderedRepeat)
            lastTransport = !request.paused
            position = SoloistPosition(request.positionMs, System.currentTimeMillis(), 0.0)
            invalidateState()
            onPlayFailed(this)
        }
    }

    /** Only an unstarted internal Play can fail this deadline. Queue
     * verification is independent, and cannot interrupt a playing track. */
    private suspend fun watchStart(start: Start) {
        repeat(8) {
            delay(1_000)
            if (starting !== start) return
            commands.trySend { if (starting === start) engine.send(SoloistMessages.getState()) }
        }
        if (starting !== start) return
        engine.queueResult("no start", start.request.uris.size, 0)
        returnInternalList(start)
    }

    private fun confirmStart(event: SoloistEvent) {
        val start = starting ?: return
        if (!start.issued || event !is SoloistEvent.PlaybackState && event !is SoloistEvent.TrackChanged &&
            event !is SoloistEvent.PlaybackChanged
        ) return
        val now = queue.current?.uri ?: return
        if (start.request.internalList && now != start.uri) return
        if (queue.status != (if (start.request.paused) "paused" else "playing")) return
        starting = null
        // Also clean up our rows when the next Play is OFF or a real context.
        replaceTail(now)
    }

    /** The serial worker reads the latest Connect revision before every write.
     * Socket updates refresh the UI, never the acknowledgement. Repeated reads
     * allow for delivery latency, and retries replace the same UIDs. */
    private fun replaceTail(now: String) {
        val tail = if (managed) queue.remainingUris(QUEUE_WINDOW) else emptyList()
        refillAt = if (managed && queue.appIndex + tail.size + 1 < queue.shown().size) {
            queue.appIndex + tail.size / 2
        } else null
        val wanted = SoloistQueuePlan(now, managed, tail)
        plan = wanted
        main.launch {
            var pending = false
            val received = java.util.concurrent.atomic.AtomicInteger()
            // Only the serial worker touches the retry schedule.
            var nextAttempt = 0
            var retryDelay = 1
            repeat(20) { second ->
                if (second > 0) delay(1_000)
                if (plan !== wanted) return@launch
                if (pending) return@repeat
                pending = true
                commands.trySend {
                    try {
                        val device = engine.status.value.deviceId
                        if (plan !== wanted || engine.controlTicket() == null || !engine.accountConfirmed() ||
                            runCatching { musicElsewhere() }.getOrDefault(true)
                        ) return@trySend
                        val edit = wanted.inspect(sender.queueForEdit(), device)
                        if (plan !== wanted) return@trySend
                        if (edit != null) {
                            received.set(edit.received)
                            if (edit.body == null) {
                                engine.queueResult("queue confirmed", tail.size, edit.received)
                                main.launch { if (plan === wanted) plan = null }
                                return@trySend
                            }
                            if (second >= nextAttempt) {
                                val sent = sender.replaceQueue(edit.device, edit.body)
                                // A rejected edit may retry on the next read.
                                // Accepted edits get time to reach the cluster.
                                nextAttempt = second + if (sent) maxOf(3, retryDelay) else retryDelay
                                retryDelay = (retryDelay * 2).coerceAtMost(8)
                                engine.queueResult(if (sent) "set_queue" else "set_queue rejected", tail.size, edit.received)
                            }
                        }
                        if (plan === wanted) engine.send(SoloistMessages.getQueue())
                    } finally {
                        main.launch { pending = false }
                    }
                }
            }
            delay(1_000)
            if (plan === wanted) {
                engine.queueResult("queue unconfirmed", tail.size, received.get())
                plan = null
            }
        }
    }

    /** One command, on the channel's single reader: in the order they were asked. */
    private suspend fun run(command: SoloistCommand, ticket: Long) {
        when (command) {
            is SoloistCommand.Socket -> engine.send(command.message, ticket)
            is SoloistCommand.Edit -> sender.edit(command.op, command.uid, command.before)
            is SoloistCommand.Play -> {
                val request = command.request
                val sent = sender.play(request)
                // The native send can outlive release. A cancelled worker must
                // leave any subsequent socket commands and options alone.
                currentCoroutineContext().ensureActive()
                if (ticket != engine.controlTicket()) return
                if (sent) {
                    // A play turns Smart Shuffle off on Soloist: kept from one playlist to the next (Square 6de91320).
                    if (request.orderedRepeat == null && SoloistShuffle.wanted &&
                        SoloistContexts.smartShuffleOffered(request.contextUri)
                    ) {
                        sender.command(SoloistConnectCommands.setShuffleMode(shuffle = true, smart = true))
                    }
                } else {
                    // No Connect path (Soloist's device not known yet): its song alone, from the WebSocket.
                    if (request.orderedRepeat != null) return // A single track would lose this queue.
                    val uri = request.uris.getOrNull(request.index) ?: return
                    engine.send(SoloistMessages.play(uri), ticket)
                    if (request.positionMs > 0) engine.send(SoloistMessages.seek(request.positionMs), ticket)
                    if (request.paused) engine.send(SoloistMessages.pause(), ticket)
                }
            }
        }
    }

    /** True when [event] changed what is shown. */
    private fun apply(event: SoloistEvent): Boolean {
        if (handoverWaitsForPlay) return false
        if (queue.waitingForPlay) return false
        // While a manual resume is checking the device, keep the local
        // selection available for an explicit restart on an idle process.
        if (resume?.manual == true && event is SoloistEvent.PlaybackState &&
            (event.item?.uri != resume?.uri || event.status == "idle")
        ) return false // tryResume handles the manual Play on an idle renderer
        starting?.takeIf { it.request.internalList }?.let { start ->
            if (!start.issued) return false
            // Empty envelopes are common before Connect replies and permanent
            // for a rejected Play. Neither may erase the chosen item or intent.
            val status = when (event) {
                is SoloistEvent.PlaybackState -> if (event.item?.uri == start.uri) event.status else return false
                is SoloistEvent.TrackChanged -> if (event.item?.uri == start.uri) null else return false
                is SoloistEvent.PlaybackChanged -> event.status
                is SoloistEvent.OptionsChanged, is SoloistEvent.ContextChanged, is SoloistEvent.PositionSync -> return false
                else -> null
            }
            if (status == "idle" || status == "paused" && !start.request.paused) return false
        }
        val before = queue.current?.uri
        val indexBefore = queue.appIndex
        val lossesBefore = queue.losses
        // Where the music was, for a list Soloist turns out to have lost (SoloistQueue.lost).
        val preserveOrder = handoverOrder || managed || starting?.request?.internalList == true
        val changed = queue.onEvent(event, preserveHandoverOrder = preserveOrder,
            positionMs = position?.let(::positionNow) ?: 0L)
        if (starting == null && (before != queue.current?.uri || indexBefore != queue.appIndex)) {
            val repairing = plan != null
            plan = null
            val refill = refillAt?.let { queue.appIndex >= it } == true
            if ((repairing || refill) && managed && queue.shownInApp) queue.current?.uri?.let(::replaceTail)
        }
        confirmStart(event)
        if (event is SoloistEvent.PlaybackState || event is SoloistEvent.PlaybackChanged) {
            if (resume != null || awaitingPause && (queue.status == "playing" || queue.status == "buffering")) {
                // Only a confirmed seek and Play may reopen the output.
                queue.setPlayWhenReady(resume?.manual == true)
            } else {
                if (awaitingPause) gate.paused()
                awaitingPause = false
                lastTransport = null
            }
        }
        when (event) {
            is SoloistEvent.PlaybackState -> position = event.position ?: position.takeIf { before == queue.current?.uri }
            is SoloistEvent.TrackChanged -> {
                if (before != queue.current?.uri) position = null
                send(SoloistCommand.Socket(SoloistMessages.getQueue()))
            }
            is SoloistEvent.PlaybackChanged -> position = position?.let { held(it, event.status) }
            is SoloistEvent.PositionSync -> position = event.position
            is SoloistEvent.OptionsChanged -> {
                if (!preserveOrder) {
                    shuffle = event.options.shuffle ?: shuffle
                    smart = event.options.smartShuffle ?: smart
                }
                repeat = event.options.repeat ?: repeat
                SoloistShuffle.smart.value = smart
            }
            else -> Unit
        }
        if (event is SoloistEvent.PlaybackState) {
            event.options?.let { options ->
                if (!preserveOrder) {
                    shuffle = options.shuffle ?: shuffle
                    smart = options.smartShuffle ?: smart
                }
                repeat = options.repeat ?: repeat
                SoloistShuffle.smart.value = smart
            }
        }
        // Soloist lost the list: the place shown stays where the music stopped, paused,
        // which is where the next play sends it from. On every word while the list is
        // held, not only the first: a restart says "no song" and then a state at 0:00.
        queue.heldAfterLoss?.let { position = SoloistPosition(it, System.currentTimeMillis(), 0.0) }
        // And the focus goes back, with the resume of a call: see SoloistFocus.abandon.
        // Shown as not playing, so a song Soloist plays afterwards asks for it again
        // (followFocus); left "playing", Soloist played on with no focus at all.
        if (queue.losses != lossesBefore) {
            clearSelection()
            resume = null
            blockedAt = null
            audio?.blockForFocusLoss()
            awaitingPause = false
            focus?.abandon()
            playingShown = false
        }
        blockedAt?.let { place ->
            if (queue.current != null && queue.current?.uri != place.uri) {
                blockedAt = null
                if (resume != null) abandonResume()
            } else if (resume == null && queue.status == "paused" &&
                (event is SoloistEvent.PlaybackState && event.position != null || event is SoloistEvent.PositionSync) &&
                position?.let { kotlin.math.abs(it.positionMs - place.at) > SEEK_TOLERANCE_MS } == true
            ) {
                // A seek from a different controller while paused supersedes our stop point.
                blockedAt = null
            } else if (awaitingPause || resume != null || awaitingFocusResume) {
                position = SoloistPosition(place.at, System.currentTimeMillis(), 0.0)
            }
        }
        return changed || queue.current?.uri != before || event is SoloistEvent.PositionSync || event is SoloistEvent.OptionsChanged
    }

    /**
     * Soloist started or stopped by its own word (a PC pressed play on the
     * phone, the queue ended): the focus follows, and a refusal pauses it.
     */
    private fun followFocus() {
        if (resume != null || engine.status.value.reconnecting || awaitingAudibleEcho) return
        val playing = queue.playWhenReady
        if (playing == playingShown) return
        playingShown = playing
        if (playing) {
            // An echo, as librespot's (LibrespotPlayer, takeBack = false): with the focus
            // suspended Soloist is paused again, and plays when the focus comes back.
            if (handoverFocus?.invoke() ?: gate.echoPlays()) {
                blockedAt = null
                if (focus != null) audio?.allowPlayback()
            } else pauseForFocusLoss()
        } else {
            audio?.blockForFocusLoss()
            gate.paused()
        }
    }

    /** A paused song's place stays where the music stopped; a playing one runs on. */
    private fun held(at: SoloistPosition, status: String): SoloistPosition {
        val now = System.currentTimeMillis()
        val placed = positionNow(at)
        return SoloistPosition(placed, now, if (status == "playing" || status == "buffering") 1.0 else 0.0)
    }

    private fun positionNow(at: SoloistPosition): Long {
        audio?.let { return it.positionNow(at) }
        if (at.speed == 0.0) return at.positionMs
        return at.positionMs + ((System.currentTimeMillis() - at.timestampMs) * at.speed).toLong().coerceAtLeast(0)
    }

    override fun getState(): State {
        val shown = queue.shown()
        val playlist = shown.app?.mapIndexed { i, item -> appItemData(i, item) }
            ?: shown.soloist.mapIndexed { i, entity -> itemData(i, entity) }
        val builder = State.Builder()
            .setAvailableCommands(when {
                !engine.status.value.reconnecting -> COMMANDS
                playbackRequested || awaitingFocusResume || resume != null -> PAUSE_COMMANDS
                else -> READ_COMMANDS
            })
            .setPlayWhenReady(queue.playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(
                when {
                    playlist.isEmpty() || shown.index < 0 -> Player.STATE_IDLE
                    queue.status == "buffering" -> Player.STATE_BUFFERING
                    else -> Player.STATE_READY
                },
            )
            .setShuffleModeEnabled(shuffle)
            .setRepeatMode(
                when (repeat) {
                    "track" -> Player.REPEAT_MODE_ONE
                    "context" -> Player.REPEAT_MODE_ALL
                    else -> Player.REPEAT_MODE_OFF
                },
            )
            .setPlaylist(playlist)
        if (shown.index >= 0 && playlist.isNotEmpty()) {
            val at = position
            builder.setCurrentMediaItemIndex(shown.index.coerceAtMost(playlist.lastIndex))
                .setContentPositionMs { at?.let(::positionNow) ?: 0L }
        }
        return builder.build()
    }

    /** The app's own item, as it asked for it: its context and artists go with it (the queue saved, the screens). */
    private fun appItemData(index: Int, item: MediaItem): MediaItemData =
        MediaItemData.Builder("$index ${item.mediaId}")
            .setMediaItem(item)
            .setDurationUs(item.mediaMetadata.durationMs?.let { it * 1000 } ?: C.TIME_UNSET)
            .build()

    private fun itemData(index: Int, entity: SoloistEntity): MediaItemData {
        val metadata = MediaMetadata.Builder()
            .setTitle(entity.name)
            .setArtist(entity.artists.joinToString(", ").ifEmpty { null })
            .setAlbumTitle(entity.album)
            .setArtworkUri(entity.coverUrl?.let(Uri::parse))
            .apply {
                // Smart Shuffle's recommendations, marked for the queue (S7).
                if (queue.isRecommended(entity.uri)) setExtras(android.os.Bundle().apply { putBoolean(RECOMMENDED_EXTRA, true) })
            }
            .build()
        val item = MediaItem.Builder().setMediaId(entity.uri).setMediaMetadata(metadata).build()
        return MediaItemData.Builder("$index ${entity.uri}")
            .setMediaItem(item)
            .setDurationUs(entity.durationMs?.let { it * 1000 } ?: C.TIME_UNSET)
            .build()
    }

    /** Stage a known local queue without sending play or changing options on the account. */
    fun stageHandover(items: List<MediaItem>, index: Int, positionMs: Long,
        contextUri: String?, shuffled: Boolean, repeatMode: Int) {
        clearSelection()
        handoverWaitsForPlay = true
        handoverOrder = true
        lastTransport = false
        shuffle = shuffled
        requestedShuffle = false // the handover already supplied playback order
        requestedRepeat = repeatMode
        smart = false
        repeat = repeatName(repeatMode)
        position = SoloistPosition(positionMs, System.currentTimeMillis(), 0.0)
        queue.stageHandover(items, index, positionMs, contextUri, repeatMode)
        invalidateState()
    }

    fun adoptExternalPlayback() {
        if (!handoverWaitsForPlay) return
        handoverWaitsForPlay = false
        handoverOrder = false
        lastTransport = null
        queue.setItems(emptyList(), 0, 0, null)
        send(SoloistCommand.Socket(SoloistMessages.getState()), SoloistCommand.Socket(SoloistMessages.getQueue()))
    }

    suspend fun awaitCommandsStopped() = worker.join()

    /** A trial shares interruptions, but until it succeeds the session still belongs to librespot. */
    val canResumeAfterFocusLoss: Boolean get() = handoverFocus == null && (playbackRequested || resumePending)

    /** A manual pause and a focus loss both close PCM before returning to Android. */
    private fun pauseLocally(manual: Boolean) {
        val interrupted = starting
        starting = null
        awaitingAudibleEcho = false
        val uri = queue.current?.uri ?: currentMediaItem?.mediaId
        if (uri != null && blockedAt == null) {
            blockedAt = position?.let { Place(uri, positionNow(it)) }
        }
        blockedAt?.let { position = SoloistPosition(it.at, System.currentTimeMillis(), 0.0) }
        audio?.blockForFocusLoss()
        resume = null
        lastTransport = false
        playingShown = false
        val pause = queue.setPlayWhenReady(false)
        interrupted?.request?.let {
            queue.restage(it.positionMs, it.orderedRepeat)
            blockedAt = null
            position = SoloistPosition(it.positionMs, System.currentTimeMillis(), 0.0)
        }
        if (pause.isNotEmpty() && !awaitingPause) {
            awaitingPause = true
            engine.requestFocusPause()
            commands.trySend { engine.flushFocusPause() }
        }
        if (manual) focus?.abandon()
    }

    fun pauseForFocusLoss() {
        pauseLocally(manual = false)
        invalidateState()
    }

    fun resumeAfterFocusLoss() {
        val uri = queue.current?.uri ?: currentMediaItem?.mediaId ?: run { focus?.abandon(); return }
        beginResume(uri, blockedAt?.takeIf { it.uri == uri }?.at, manual = false)
        invalidateState()
    }

    /** The socket write only queues bytes. Keep the grant silent through
     * reconnects until Soloist confirms the track, playback and seek. */
    private fun beginResume(uri: String, at: Long?, manual: Boolean) {
        val timeout = if (manual) MANUAL_RESUME_MS else RESUME_MS
        val wanted = Resume(uri, at, SystemClock.elapsedRealtime() + timeout, manual)
        writesBeforePlay = audio?.audioWriteRevision
        resume = wanted
        awaitingPause = false
        engine.cancelPendingPause()
        if (manual) queue.setPlayWhenReady(true)
        main.launch {
            while (resume === wanted && resumePending) {
                tryResume()
                delay(500)
                if (resume === wanted && resumePending) {
                    wanted.channel?.let { ticket ->
                        commands.trySend { if (resume === wanted) engine.requestState(ticket) }
                    }
                }
            }
            if (resume === wanted) {
                pauseLocally(manual = true)
                invalidateState()
            }
        }
    }

    private fun abandonResume() {
        resume = null
        blockedAt = null
        lastTransport = false
        queue.setPlayWhenReady(false)
        focus?.abandon()
    }

    private fun tryResume() {
        val wanted = resume ?: return
        if (!canResumeHere() || !engine.accountConfirmed() || !resumePending) return
        val ticket = engine.controlTicket() ?: return
        if (wanted.channel != ticket) {
            wanted.channel = ticket
            wanted.after = null
            wanted.sending = false
        }
        if (wanted.sending) return
        if (queue.hasPending && !wanted.manual) {
            // Interrupted before the Connect Play was confirmed. A bare
            // socket Play would resume the previous selection (or nothing).
            if (runCatching { musicElsewhere() }.getOrDefault(true) || !gate.echoPlays()) {
                abandonResume()
            } else {
                resume = null
                playSelection(ticket)
            }
            invalidateState()
            return
        }
        val floor = wanted.after
        if (floor == null) {
            dispatchResume(wanted, ticket, null)
            return
        }
        val snapshot = engine.playbackOn(ticket)?.takeIf { it.revision > floor } ?: return
        val state = snapshot.state
        val same = state.item?.uri == wanted.uri && state.status in listOf("playing", "buffering", "paused")
        if (runCatching { musicElsewhere() }.getOrDefault(true) || !gate.echoPlays()) {
            abandonResume()
            invalidateState()
            return
        }
        if (!same || engine.status.value.active != true) {
            if (wanted.manual) {
                // A manual Play on an idle/restarted renderer is a new Play.
                // Do not seek on what could be a different song.
                resume = null
                blockedAt = null
                if (queue.restage(wanted.at ?: 0L)) playSelection(ticket)
                else {
                    playingShown = true
                    lastTransport = true
                    queue.setPlayWhenReady(true)
                    if (focus != null) audio?.allowPlayback()
                    send(listOf(SoloistCommand.Socket(SoloistMessages.play(wanted.uri))), ticket)
                }
            } else abandonResume()
            invalidateState()
            return
        }
        val now = SystemClock.elapsedRealtime()
        val sent = wanted.sentAt
        val atTarget = wanted.at == null || state.position?.positionMs?.let {
            val elapsed = sent?.let { time -> now - time } ?: 0L
            it - wanted.at in -SEEK_TOLERANCE_MS..(elapsed + SEEK_TOLERANCE_MS)
        } == true
        // Don't expose the previous samples while the seek is in flight.
        // If the device keeps playing this very track without applying the
        // seek, follow its actual position after a short grace period.
        if (sent != null && state.status == "playing") {
            val since = wanted.offTargetSince ?: now.also { wanted.offTargetSince = it }
            if (!atTarget && now - since < SEEK_GRACE_MS) return
            if (ticket != engine.controlTicket() || !engine.accountConfirmed()) return
            resume = null
            blockedAt = null
            position = state.position
            playingShown = true
            lastTransport = true
            queue.setPlayWhenReady(true)
            if (focus != null) audio?.allowPlayback()
            invalidateState()
            return
        }
        wanted.offTargetSince = null
        if (wanted.sentOn != ticket) dispatchResume(wanted, ticket, snapshot)
    }

    /** A queued task has no delivery authority. Every exit (including a
     * track_changed between the two threads) releases the in-flight flag.
     * With no fresh floor the next tick requests a new one on this socket. */
    private fun dispatchResume(wanted: Resume, ticket: Long, snapshot: SoloistEngine.Snapshot?) {
        wanted.sending = true
        commands.trySend {
            var sent: Long? = null
            var before: Long? = null
            try {
                fun current() = resume === wanted && resumePending && canResumeHere() &&
                    ticket == engine.controlTicket() && engine.accountConfirmed() &&
                    engine.status.value.active == true && engine.playbackOn(ticket)?.state?.item?.uri == wanted.uri &&
                    !runCatching { musicElsewhere() }.getOrDefault(true)
                if (resume !== wanted) return@trySend
                if (snapshot != null) {
                    if (!current()) return@trySend
                    if (wanted.at != null && !engine.send(SoloistMessages.seek(wanted.at), ticket)) return@trySend
                    if (!current() || !engine.send(SoloistMessages.play(), ticket)) return@trySend
                    sent = SystemClock.elapsedRealtime()
                }
                before = engine.requestState(ticket)
            } finally {
                main.launch {
                    if (resume === wanted && wanted.channel == ticket) {
                        wanted.sending = false
                        wanted.after = before
                        sent?.let {
                            wanted.sentOn = ticket
                            wanted.sentAt = it
                        }
                        if (before != null) tryResume()
                    }
                }
            }
        }
    }

    private fun playSelection(ticket: Long) {
        blockedAt = null
        lastTransport = true
        playingShown = true
        if (focus != null) audio?.allowPlayback()
        send(queue.setPlayWhenReady(true), ticket)
    }

    /** Join the outgoing player's grant so a call or unplug also stops the warming renderer. */
    fun startHandover(hasSourceFocus: () -> Boolean) {
        handoverFocus = { hasSourceFocus() && gate.echoPlays() }
        play()
    }

    fun takeHandoverFocus(): Boolean {
        handoverFocus = null
        return gate.echoPlays()
    }

    fun reportsPlaying(uri: String): Boolean =
        queue.current?.uri == uri && queue.status == "playing"

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (!playWhenReady) {
            pauseLocally(manual = true)
            return Futures.immediateVoidFuture()
        }
        val ticket = engine.controlTicket() ?: return Futures.immediateVoidFuture()
        // A list Soloist has lost goes again with this play, as a Connect play: with another
        // device on the account it would take the music from it. That is the second and a
        // half before the service puts librespot back in front (PlaybackService,
        // SOLOIST_ELSEWHERE_MS), and a play from a headset, the car or the notification then
        // is not the listener choosing this phone. Nothing goes, and no focus is taken.
        if (queue.heldAfterLoss != null && runCatching { musicElsewhere() }.getOrDefault(false)) {
            return Futures.immediateVoidFuture()
        }
        // Focus first: a call in progress keeps the music off. The listener's own play takes a
        // suspended focus back.
        if (!(handoverFocus?.invoke() ?: gate.listenerPlays())) {
            return Futures.immediateVoidFuture()
        }
        resume = null
        awaitingPause = false
        engine.cancelPendingPause()
        lastTransport = true
        awaitingAudibleEcho = false
        writesBeforePlay = audio?.audioWriteRevision
        handoverWaitsForPlay = false
        starting?.takeIf { it.request.paused }?.let {
            starting = null
            queue.restage(it.request.positionMs, it.request.orderedRepeat)
        }
        val seek = blockedAt?.takeIf { it.uri == queue.current?.uri && !queue.hasPending }
        if (seek != null) {
            beginResume(seek.uri, seek.at, manual = true)
            return Futures.immediateVoidFuture()
        }
        playSelection(ticket)
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val ticket = engine.controlTicket() ?: return Futures.immediateVoidFuture()
        if (resume != null) abandonResume()
        blockedAt = null
        val here = queue.shown().index
        val target = if (mediaItemIndex == C.INDEX_UNSET) null else mediaItemIndex
        send(queue.seek(target, if (positionMs == C.TIME_UNSET) 0L else positionMs), ticket)
        val at = if (positionMs == C.TIME_UNSET) 0L else positionMs.coerceAtLeast(0)
        if (target == null || target == here) {
            position = SoloistPosition(at, System.currentTimeMillis(), position?.speed ?: 0.0)
        } else {
            position = SoloistPosition(at, System.currentTimeMillis(), 0.0)
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        val ticket = engine.controlTicket() ?: return Futures.immediateVoidFuture()
        if (resume != null) abandonResume()
        blockedAt = null
        handoverWaitsForPlay = false
        handoverOrder = false
        clearSelection()
        val index = if (startIndex == C.INDEX_UNSET) 0 else startIndex
        val positionMs = if (startPositionMs == C.TIME_UNSET) 0L else startPositionMs
        val first = mediaItems.firstOrNull()
        // The app's list played as Spotify's own context only when every item comes from it in
        // its own order (Square 705e9176; S7 review, point 3): Mix, Smart Shuffle.
        val context = first?.requestMetadata?.extras?.getString(CONTEXT_EXTRA)
            ?: SoloistContexts.contextFor(
                mediaItems.map { item ->
                    val extras = item.mediaMetadata.extras
                    extras?.getString(APP_CONTEXT_EXTRA) to (extras?.getBoolean(APP_CONTEXT_ORDERED_EXTRA) == true)
                },
            )
        position = SoloistPosition(positionMs.coerceAtLeast(0), System.currentTimeMillis(), 0.0)
        send(queue.setItems(mediaItems, index, positionMs, context), ticket)
        return Futures.immediateVoidFuture()
    }

    override fun handleAddMediaItems(index: Int, mediaItems: MutableList<MediaItem>): ListenableFuture<*> {
        val ticket = engine.controlTicket() ?: return Futures.immediateVoidFuture()
        edited(queue.add(index, mediaItems), ticket)
        return Futures.immediateVoidFuture()
    }

    override fun handleRemoveMediaItems(fromIndex: Int, toIndex: Int): ListenableFuture<*> {
        val ticket = engine.controlTicket() ?: return Futures.immediateVoidFuture()
        edited(queue.remove(fromIndex, toIndex), ticket)
        return Futures.immediateVoidFuture()
    }

    override fun handleMoveMediaItems(fromIndex: Int, toIndex: Int, newIndex: Int): ListenableFuture<*> {
        val ticket = engine.controlTicket() ?: return Futures.immediateVoidFuture()
        edited(queue.move(fromIndex, toIndex, newIndex), ticket)
        return Futures.immediateVoidFuture()
    }

    private fun edited(commands: List<SoloistCommand>, ticket: Long) {
        plan = null
        if (queue.shown().size == 0) {
            clearSelection()
            return
        }
        if (managed && queue.shownInApp) {
            // The new tail is derived from the edited list on confirmation
            // (or immediately if this Play has already started).
            if (starting == null) queue.current?.uri?.let(::replaceTail)
        } else send(commands, ticket)
    }

    override fun handlePrepare(): ListenableFuture<*> = Futures.immediateVoidFuture()

    private fun clearSelection() {
        starting = null
        plan = null
        refillAt = null
        managed = false
    }

    override fun handleStop(): ListenableFuture<*> {
        clearSelection()
        resume = null
        blockedAt = null
        audio?.blockForFocusLoss()
        queue.stop()
        lastTransport = false
        playingShown = false
        focus?.abandon()
        onStopped()
        return Futures.immediateVoidFuture()
    }

    /**
     * Shuffle through Media3 (the watch, Android Auto, Bluetooth, the
     * notification): done to the letter (S7 review, point 4). Smart Shuffle
     * comes only from the app's own button ([cycleShuffle]), and any change
     * from here ends it.
     */
    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> {
        val (nextShuffle, nextSmart) = SoloistContexts.literal(shuffleModeEnabled, smart)
        applyShuffle(nextShuffle, nextSmart)
        return Futures.immediateVoidFuture()
    }

    /**
     * The app's shuffle button (session command `soloist.smart_shuffle`): off
     * -> shuffle -> Smart Shuffle -> off on a playlist Soloist plays, plain on
     * and off elsewhere (the DJ, an album, the app's lists). Main thread.
     */
    fun cycleShuffle() {
        val offered = SoloistContexts.smartShuffleOffered(queue.shuffleContext)
        val (nextShuffle, nextSmart) = SoloistContexts.cycle(shuffle, smart, offered)
        applyShuffle(nextShuffle, nextSmart)
        invalidateState()
    }

    private fun applyShuffle(nextShuffle: Boolean, nextSmart: Boolean) {
        val ticket = engine.controlTicket() ?: return
        val wasSmart = smart
        requestedShuffle = nextShuffle
        handoverOrder = false
        shuffle = nextShuffle
        smart = nextSmart
        SoloistShuffle.wanted = nextSmart
        SoloistShuffle.smart.value = nextSmart
        if (nextSmart || wasSmart) {
            // Smart Shuffle has no word on Soloist's WebSocket: Connect's set_options (S7).
            val body = SoloistConnectCommands.setShuffleMode(nextShuffle, nextSmart)
            io.launch {
                if (ticket == engine.controlTicket() && !sender.command(body)) {
                    engine.send(SoloistMessages.setShuffle(nextShuffle), ticket)
                }
            }
        } else {
            send(listOf(SoloistCommand.Socket(SoloistMessages.setShuffle(nextShuffle))), ticket)
        }
    }

    /**
     * What librespot takes back if Soloist lets go now: the app's list with its
     * context, on the song and at the place heard (S7 review, point 5), even
     * while Smart Shuffle shows Soloist's own queue. Main thread.
     */
    fun handover(): SoloistQueue.Handover<MediaItem>? = queue.handover(position?.let(::positionNow) ?: 0L)

    /** Whether the queue shown is Soloist's own (Smart Shuffle), not the app's list. */
    val showsSoloistQueue: Boolean get() = queue.shown().app == null

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
        val ticket = engine.controlTicket() ?: return Futures.immediateVoidFuture()
        requestedRepeat = repeatMode
        repeat = repeatName(repeatMode)
        if (managed && repeatMode == Player.REPEAT_MODE_ALL && queue.shownInApp) {
            clearSelection()
            if (handoverFocus == null && !musicElsewhere()) onPlayFailed(this)
        } else if (!queue.updateStagedRepeat(repeatMode)) {
            send(SoloistMessages.setRepeat(repeat).map { SoloistCommand.Socket(it) }, ticket)
        }
        return Futures.immediateVoidFuture()
    }

    private fun repeatName(repeatMode: Int): String = when (repeatMode) {
        Player.REPEAT_MODE_ONE -> "track"
        Player.REPEAT_MODE_ALL -> "context"
        else -> "off"
    }

    override fun handleRelease(): ListenableFuture<*> {
        clearSelection()
        resume = null
        audio?.blockForFocusLoss()
        main.cancel()
        commands.cancel()
        worker.cancel()
        focus?.release()
        onReleased()
        return Futures.immediateVoidFuture()
    }

    companion object {
        /** A media item's request extra naming the Spotify context the queue comes from. */
        const val CONTEXT_EXTRA = "soloist.context"

        /** The app's context in its items' metadata (`EXTRA_CONTEXT_URI` of :core, same value). */
        const val APP_CONTEXT_EXTRA = "dev.lelonio.square.CONTEXT_URI"

        /** The list is that context in its own order (`EXTRA_CONTEXT_ORDERED` of :core, same value). */
        const val APP_CONTEXT_ORDERED_EXTRA = "dev.lelonio.square.CONTEXT_ORDERED"

        /** In a queue item's metadata: Smart Shuffle recommended it (S7). */
        const val RECOMMENDED_EXTRA = SoloistContexts.RECOMMENDED_EXTRA

        /** Soloist plays untouched: no speed, pitch, reverb, karaoke or crossfade of Fluidify's. */
        const val EFFECTS_OFF = true

        private const val RESUME_MS = 60_000L
        private const val MANUAL_RESUME_MS = 6_000L
        private const val SEEK_TOLERANCE_MS = 1_500L
        private const val SEEK_GRACE_MS = 2_500L
        // Same window as the local Connect device, replenished halfway.
        private const val QUEUE_WINDOW = 80

        // SimpleBasePlayer ignores release() unless the command is advertised.
        // Old players must stop collecting events even when the socket is down.
        private val READ_COMMANDS = Player.Commands.Builder()
            .add(Player.COMMAND_RELEASE)
            .addAll(Player.COMMAND_GET_CURRENT_MEDIA_ITEM, Player.COMMAND_GET_TIMELINE, Player.COMMAND_GET_METADATA)
            .build()

        private val PAUSE_COMMANDS = READ_COMMANDS.buildUpon().add(Player.COMMAND_PLAY_PAUSE).build()

        private val COMMANDS = READ_COMMANDS.buildUpon()
            .addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_PREPARE,
                Player.COMMAND_STOP,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
                Player.COMMAND_SET_SHUFFLE_MODE,
                Player.COMMAND_SET_REPEAT_MODE,
                Player.COMMAND_SET_MEDIA_ITEM,
                // Set, add, remove and move: all four handled (SoloistQueue).
                Player.COMMAND_CHANGE_MEDIA_ITEMS,
            )
            .build()
    }
}
