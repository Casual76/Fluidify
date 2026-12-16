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
)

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
) : SimpleBasePlayer(looper) {
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queue = SoloistQueue<MediaItem> { it.mediaId }
    private val commands = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    private class Start(val request: SoloistPlayRequest) {
        val uri = request.uris[request.index]
        val tail = if (SoloistContexts.spotifyContext(request.contextUri) == null)
            request.uris.drop(request.index + 1) else emptyList()
        @Volatile var issued = false
        var started = false
        var received = 0
    }
    @Volatile private var starting: Start? = null
    private var position: SoloistPosition? = null
    private var playingShown = false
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
        var dispatched = false
        @Volatile var sentAt: Long? = null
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

    init {
        main.launch {
            var reconnecting = false
            engine.status.collect { status ->
                if (reconnecting != status.reconnecting) {
                    reconnecting = status.reconnecting
                    // Connect can already be audible before its first echo.
                    // Keep the requested transport visible and Pause available.
                    invalidateState()
                }
                if (!reconnecting) tryResume()
            }
        }
        main.launch {
            engine.events.collect { event ->
                if (apply(event)) {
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
            // Cancel older pauses at intent time. The worker may run after a newer pause.
            val start = if (command is SoloistCommand.Play) {
                if (!command.request.paused) engine.onPlaySent()
                watchStart(command.request)
            } else null
            commands.trySend {
                if (ticket == engine.controlTicket() && (start == null || starting === start)) {
                    start?.issued = true
                    run(command, ticket)
                }
            }
        }
    }

    /** Connect delivery is not acceptance. Keep the requested timeline through
     * an idle/empty reply and let the service return it to librespot on timeout. */
    private fun watchStart(request: SoloistPlayRequest): Start {
        val start = Start(request)
        starting = start
        main.launch {
            repeat(8) {
                delay(1_000)
                if (starting !== start) return@launch
                val query = if (start.started) SoloistMessages.getQueue() else SoloistMessages.getState()
                commands.trySend { if (starting === start) engine.send(query) }
            }
            if (starting !== start) return@launch
            starting = null
            engine.queueResult(if (start.started) "queue mismatch" else "no start", start.tail.size, start.received)
            if (handoverFocus == null && !runCatching { musicElsewhere() }.getOrDefault(true)) {
                onPlayFailed(this@SoloistPlayer)
            }
        }
        return start
    }

    private fun confirmStart(event: SoloistEvent) {
        val start = starting ?: return
        if (!start.issued) return
        if (!start.started) {
            if (queue.current?.uri != start.uri ||
                queue.status != (if (start.request.paused) "paused" else "playing") ||
                event !is SoloistEvent.PlaybackState && event !is SoloistEvent.TrackChanged &&
                event !is SoloistEvent.PlaybackChanged
            ) return
            start.started = true
            if (start.tail.isEmpty()) {
                starting = null
                return
            }
            val ticket = engine.controlTicket() ?: return
            // Only tracks are legal add_to_queue arguments. A mixed list goes
            // back to librespot as a whole instead of silently dropping items.
            if (start.tail.any { !it.startsWith("spotify:track:") }) return
            commands.trySend {
                var sent = 0
                for (uri in start.tail) {
                    if (starting !== start || !engine.send(SoloistMessages.addToQueue(uri), ticket)) break
                    sent++
                }
                engine.queueResult("add_to_queue", start.tail.size, sent)
                if (starting === start) engine.send(SoloistMessages.getQueue(), ticket)
            }
        } else if (event is SoloistEvent.QueueChanged) {
            val actual = event.upcoming.map { it.item?.uri }
            start.received = actual.size
            // Broadcasts contain at most ten entries. Only a complete match
            // counts, and retries query the queue without adding a second copy.
            if (actual.take(start.tail.size) == start.tail &&
                event.upcoming.drop(start.tail.size).all { it.source == "autoplay" }
            ) {
                starting = null
                engine.queueResult("queue confirmed", start.tail.size, actual.size)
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
        starting?.takeUnless { it.started }?.let { start ->
            // Empty envelopes are common before Connect replies and permanent
            // for a rejected Play. Neither may erase the chosen item or intent.
            val status = when (event) {
                is SoloistEvent.PlaybackState -> if (event.item?.uri == start.uri) event.status else return false
                is SoloistEvent.TrackChanged -> if (event.item?.uri == start.uri) null else return false
                is SoloistEvent.PlaybackChanged -> event.status
                else -> null
            }
            if (status == "idle" || status == "paused" && !start.request.paused) return false
        }
        val before = queue.current?.uri
        val lossesBefore = queue.losses
        // Where the music was, for a list Soloist turns out to have lost (SoloistQueue.lost).
        val changed = queue.onEvent(event, preserveHandoverOrder = handoverOrder,
            positionMs = position?.let(::positionNow) ?: 0L)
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
                if (!handoverOrder) {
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
                if (!handoverOrder) {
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
            starting = null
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
                position?.positionMs != place.at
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
        if (resume != null) return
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
        handoverWaitsForPlay = true
        handoverOrder = true
        lastTransport = false
        shuffle = shuffled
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
        if (starting?.started == false) starting = null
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
        val wanted = Resume(uri, at, SystemClock.elapsedRealtime() + RESUME_MS, manual)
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
            wanted.dispatched = false
            commands.trySend {
                if (resume !== wanted) return@trySend
                val before = engine.requestState(ticket) ?: return@trySend
                main.launch {
                    if (resume === wanted && wanted.channel == ticket) {
                        wanted.after = before
                        tryResume()
                    }
                }
            }
            return
        }
        val floor = wanted.after ?: return
        val snapshot = engine.playbackOn(ticket)?.takeIf { it.revision > floor } ?: return
        val state = snapshot.state
        if (engine.status.value.active != true || state.item?.uri != wanted.uri ||
            state.status !in listOf("playing", "buffering", "paused") ||
            runCatching { musicElsewhere() }.getOrDefault(true) || !gate.echoPlays()
        ) {
            abandonResume()
            invalidateState()
            return
        }
        val sentAt = wanted.sentAt
        val atTarget = wanted.at == null || state.position?.positionMs?.let {
            val elapsed = sentAt?.let { sent -> SystemClock.elapsedRealtime() - sent } ?: 0L
            it - wanted.at in -SEEK_TOLERANCE_MS..(elapsed + SEEK_TOLERANCE_MS)
        } == true
        // A new connection can confirm a Play dispatched on its predecessor.
        if (sentAt != null && state.status == "playing" && atTarget) {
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
        if (wanted.dispatched) return
        wanted.dispatched = true
        wanted.after = null
        commands.trySend {
            fun current() = resume === wanted && resumePending && canResumeHere() && engine.status.value.active == true &&
                engine.playbackOn(ticket)?.state?.item?.uri == wanted.uri &&
                !runCatching { musicElsewhere() }.getOrDefault(true)
            if (!current()) return@trySend
            if (wanted.at != null && !engine.send(SoloistMessages.seek(wanted.at), ticket)) return@trySend
            if (!current() || !engine.send(SoloistMessages.play(), ticket)) return@trySend
            wanted.sentAt = SystemClock.elapsedRealtime()
            val before = engine.requestState(ticket) ?: return@trySend
            main.launch {
                if (resume === wanted && wanted.channel == ticket) {
                    wanted.after = before
                    tryResume()
                }
            }
        }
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
        handoverWaitsForPlay = false
        val seek = blockedAt?.takeIf { it.uri == queue.current?.uri && !queue.hasPending }
        if (seek != null) {
            beginResume(seek.uri, seek.at, manual = true)
            return Futures.immediateVoidFuture()
        }
        blockedAt = null
        if (focus != null) audio?.allowPlayback()
        playingShown = true
        send(queue.setPlayWhenReady(true), ticket)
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
        starting = null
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
        send(queue.add(index, mediaItems), ticket)
        return Futures.immediateVoidFuture()
    }

    override fun handleRemoveMediaItems(fromIndex: Int, toIndex: Int): ListenableFuture<*> {
        val ticket = engine.controlTicket() ?: return Futures.immediateVoidFuture()
        send(queue.remove(fromIndex, toIndex), ticket)
        return Futures.immediateVoidFuture()
    }

    override fun handleMoveMediaItems(fromIndex: Int, toIndex: Int, newIndex: Int): ListenableFuture<*> {
        val ticket = engine.controlTicket() ?: return Futures.immediateVoidFuture()
        send(queue.move(fromIndex, toIndex, newIndex), ticket)
        return Futures.immediateVoidFuture()
    }

    override fun handlePrepare(): ListenableFuture<*> = Futures.immediateVoidFuture()

    override fun handleStop(): ListenableFuture<*> {
        starting = null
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
        repeat = repeatName(repeatMode)
        if (!queue.updateStagedRepeat(repeatMode)) {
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
        starting = null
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
        private const val SEEK_TOLERANCE_MS = 1_500L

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
