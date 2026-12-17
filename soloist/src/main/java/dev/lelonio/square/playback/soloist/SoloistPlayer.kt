// SPDX-License-Identifier: GPL-3.0-or-later
// Follows Square's SoloistPlayer.kt (fa0666d7, 6fb47fa4, d9e9ae8e, 3e64d78e,
// 61e5ffa0) in what it shows and how it commands: Soloist's WebSocket for
// what it says and for quick commands, Connect (through librespot) to start a
// queue. Written again, much smaller: no effects, no dissolves, no DJ or mix
// (S7), no Jam.
package dev.lelonio.square.playback.soloist

import dev.lelonio.square.playback.soloist.SoloistQueuePlan.Result as QueueResult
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
import kotlinx.coroutines.Job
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

    /** Why the last command was not taken (an HTTP status, an exception's name), for the private log. */
    fun refusal(): String? = null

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

/** Main-thread ledger shared by candidates and the service for one account.
 * A native Play can take 30 seconds. Never retain a player or a whole queue. */
class RetiredSoloistPlays {
    private data class Play(val device: String, val uri: String, val expires: Long)
    private val entries = ArrayDeque<Play>()

    private fun prune() {
        val now = SystemClock.elapsedRealtime()
        while (entries.firstOrNull()?.let { it.expires <= now } == true) entries.removeFirst()
    }

    fun add(device: String, uri: String) {
        prune()
        entries.addLast(Play(device, uri, SystemClock.elapsedRealtime() + 30_000L))
    }

    fun matches(device: String?, uri: String?): Boolean {
        prune()
        return entries.any { it.device == device && (uri == null || it.uri == uri) }
    }

    fun clear() = entries.clear()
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
    /** A direct selection of the next manual item must consume its queue occurrence. */
    val consumeManual: Boolean = false,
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
    localDevice: String? = engine.status.value.deviceId,
    private val retiredPlays: RetiredSoloistPlays = RetiredSoloistPlays(),
) : SimpleBasePlayer(looper) {
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queue = SoloistQueue<MediaItem> { it.mediaId }.also { it.manual = ::isManual }
    private val commands = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    @Volatile var localDevice: String? = localDevice
        private set
    @Volatile var playGeneration = 0L
        private set
    private var failed = false
    private var inheritedUsers = emptyList<MediaItem>()

    /** First selection after parking librespot, including queued watch requests. */
    fun inheritManualQueue(source: Player) {
        inheritedUsers = (source.currentMediaItemIndex + 1 until source.mediaItemCount)
            .map(source::getMediaItemAt).filter(::isManual)
    }
    private class Start(
        val request: SoloistPlayRequest,
        val generation: Long,
        /** The chosen occurrence, whatever Soloist says meanwhile. */
        val item: MediaItem?,
        /** The song in front before this Play: its late echoes are not the new one's. */
        val replaced: String?,
    ) {
        val uri = request.uris.getOrNull(request.index)
        @Volatile var watched = false
        /** The Play is on its way. Until then whatever Soloist says is about something else. */
        @Volatile var issued = false
        @Volatile var writes: Long? = null
        @Volatile var confirmed = false
        /** Soloist's stop while the song was still to be heard: noise of the
         * start, unless music turns out to have been there. */
        var stop: SoloistEvent? = null
    }
    @Volatile private var selection: Start? = null
    private val starting get() = selection?.takeUnless { it.confirmed }
    val awaitingPlayback get() = selection != null || resume != null
    @Volatile private var plan: SoloistQueuePlan? = null
    private var managed = false
    /** The device's queue may differ from the list on screen: an internal list
     * before its replacement is confirmed, songs of a former search still to be
     * taken out, an edit under way. It ends with a confirmation or on librespot. */
    private var unsettled = false
    private var refillAt: Int? = null
    /** Where the song is, tied to the music when the word on it came ([SoloistAudio.place]). */
    private var position: MusicPlace? = null
    private var endCheck: Job? = null
    private var playingShown = false
    /** The audio written before the song now expected was confirmed. Anything
     * up to here may be the last samples of the previous one. */
    private var writesBeforePlay: Long? = null
    private var audioWatch: Job? = null
    private var watchedGeneration = -1L
    /** The last song Soloist had in front, whichever list it came from. */
    private var lastUri: String? = null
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
            var running = engine.status.value.running
            engine.status.collect { status ->
                if (status.deviceId != null && engine.accountConfirmed()) this@SoloistPlayer.localDevice = status.deviceId
                if (running && !status.running && playbackRequested && !awaitingFocusResume && queue.shownInApp) {
                    handBack("Soloist stopped")
                }
                running = status.running
                if (reconnecting != status.reconnecting) {
                    reconnecting = status.reconnecting
                    // A Play with no samples must not keep another app silent
                    // through a socket restart. A fresh playing echo reacquires
                    // focus. If audio did start, Pause must remain available.
                    if (reconnecting && (playingShown || resume != null) && writesBeforePlay != null &&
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
                follow(event)
                if (event is SoloistEvent.PlaybackState || event is SoloistEvent.DeviceChanged) tryResume()
            }
        }
        // What Soloist already said, for a player made while it plays.
        send(SoloistCommand.Socket(SoloistMessages.getState()), SoloistCommand.Socket(SoloistMessages.getQueue()))
    }

    private fun follow(event: SoloistEvent) {
        if (!apply(event)) return
        if (event is SoloistEvent.PlaybackState || event is SoloistEvent.PlaybackChanged) awaitingAudibleEcho = false
        followFocus()
        watchEnd()
        invalidateState()
    }

    private val worker = io.launch {
        for (command in commands) runCatching { command() }
    }

    private fun send(vararg some: SoloistCommand) = send(some.toList())

    private fun send(some: List<SoloistCommand>, ticket: Long? = engine.controlTicket()) {
        if (ticket == null) return
        some.forEach { command ->
            if (command !is SoloistCommand.Play) {
                val generation = playGeneration
                commands.trySend {
                    if (ticket == engine.controlTicket() && playGeneration == generation) run(command, ticket)
                }
                return@forEach
            }
            val replaced = lastUri
            val request = command.request.copy(
                linkInternalTrack = sender.linkInternalTrack(),
                repeatMode = requestedRepeat,
                shuffleContext = requestedShuffle,
            )
            if (request.index !in request.uris.indices) return@forEach
            clearSelection()
            val start = Start(request, playGeneration, queue.appItem, replaced)
            selection = start
            engine.forgetLateRows()
            managed = request.singleTrack
            // A single song with nothing to follow it asks nothing of Connect.
            unsettled = managed && (request.index < request.uris.lastIndex || queue.userRows().isNotEmpty())
            val repeatsList = request.singleTrack && (request.orderedRepeat ?: request.repeatMode) == Player.REPEAT_MODE_ALL
            if (request.internalList && (repeatsList || !engine.supportsInternalLists)) {
                handBack(if (repeatsList) "repeat all on an internal list" else "set_queue unsupported by this process", start)
                return@forEach
            }
            if (!request.paused) {
                writesBeforePlay = audio?.audioWriteRevision
                engine.onPlaySent()
            }
            dispatchStart(start, ticket)
        }
    }

    private fun readQueue() = QueueSnapshot.read(sender.queueForEdit(), engine.status.value.deviceId)

    private fun dispatchStart(start: Start, ticket: Long) {
        commands.trySend {
            if (ticket != engine.controlTicket() || starting !== start || start.issued) return@trySend
            val request = start.request
            if (!request.paused && !start.watched) {
                start.watched = true
                main.launch { watchStart(start) }
            }
            // Read before Play too. A renderer may clear the user queue on Play,
            // or rewrite the UIDs and publish the result between two taps.
            val launch = engine.processGeneration
            var before = readQueue()
            val book = (before?.device ?: engine.status.value.deviceId)?.let(engine::queueBook)
            if (before != null && book?.observe(before) == false) {
                // Next right after a choice: Connect shows a set_queue after
                // about a second, and the next list can't be put in order before.
                var left = ANSWER_WAIT_MS
                while (before != null && !book.observe(before)) {
                    if (left <= 0) {
                        main.launch { handBack("a set_queue still unanswered", start) }
                        return@trySend
                    }
                    left -= 250
                    delay(250)
                    if (ticket != engine.controlTicket() || starting !== start) return@trySend
                    before = readQueue()
                }
                if (book.recognized()) {
                    engine.proveQueue(launch)
                    engine.queueNote("queue confirmed before the next choice")
                }
            }
            if (before != null && book != null) {
                val manual = before.after(start.replaced).manual(book).toMutableList()
                if (request.consumeManual) manual.remove(start.uri)
                main.launch {
                    if (starting === start) mergeManual(manual)
                }
            }
            // Known before anything can advance, and with no picture from
            // Connect or an old one: what we sent earlier and never saw leave.
            if (book != null && (book.mayHold() || before?.next?.any(book::owns) == true)) {
                main.launch { if (starting === start) unsettled = true }
            }
            if (ticket != engine.controlTicket() || starting !== start) return@trySend
            start.writes = audio?.audioWriteRevision
            start.issued = true
            val sent = runCatching { sender.play(request) }.getOrDefault(false)
            currentCoroutineContext().ensureActive()
            if (playGeneration != start.generation || ticket != engine.controlTicket()) return@trySend
            if (!sent) {
                // A bare socket play(uri) drops the context, position and options.
                main.launch { handBack("Play refused, ${sender.refusal() ?: "unknown"}", start) }
            } else if (request.orderedRepeat == null && SoloistShuffle.wanted &&
                SoloistContexts.smartShuffleOffered(request.contextUri)
            ) sender.command(SoloistConnectCommands.setShuffleMode(shuffle = true, smart = true))
        }
    }

    private fun handBack(reason: String, start: Start? = null, requestedAt: Long? = null, play: Boolean? = null,
                         item: MediaItem? = null) {
        if (failed || start != null && playGeneration != start.generation) return
        val elsewhere = runCatching { musicElsewhere() }.getOrDefault(true)
        engine.queueNote("leaving Soloist reason=\"$reason\" to=${if (elsewhere) "nobody, another device has the music" else "librespot"}")
        if (elsewhere) {
            pauseLocally(manual = true)
            invalidateState()
            return
        }
        val unheard = start ?: selection?.takeIf { !it.confirmed || writesBeforePlay == audio?.audioWriteRevision }
        val request = unheard?.request
        val at = requestedAt ?: request?.positionMs ?: heardAt()
        val wanted = play ?: request?.let { !it.paused } ?: playbackRequested
        clearSelection()
        failed = true
        // Freeze both the requested place and the edited timeline until the
        // service takes ownership. An idle response can carry an old position,
        // and an echo another song of the list.
        queue.restage(at, request?.orderedRepeat, item ?: unheard?.item)
        lastTransport = wanted
        position = still(at)
        audio?.blockForFocusLoss()
        invalidateState()
        onPlayFailed(this)
    }

    /** The selection owns this deadline, independently of queue edits and
     * option commands. A playing echo alone cannot prove that audio started. */
    private suspend fun watchStart(start: Start) {
        val sound = Sound()
        var heard = false
        var second = 0
        // A song confirmed at the very end still gets the time to be heard.
        while (++second <= AUDIO_WAIT_S || sound.growing) {
            delay(1_000)
            if (selection !== start) return
            if (start.confirmed && queue.status == "paused") {
                // Somebody's pause, from a PC. Playing again opens its own watch.
                selection = null
                return
            }
            if (start.confirmed && sound.heard()) heard = true
            // Music that goes on after a stop belies it. One that ends there
            // makes it true, and nobody would say it again.
            if (heard && (start.stop == null || !sound.growing)) {
                selection = null
                start.stop?.let(::follow)
                return
            }
            if (second == 8 && starting === start && start.request.internalList) {
                handBack("no start in 8 s", start)
                return
            }
            commands.trySend { if (starting === start || start.stop != null) engine.send(SoloistMessages.getState()) }
        }
        handBack(if (start.confirmed) "no audio in $AUDIO_WAIT_S s" else "no start in $AUDIO_WAIT_S s", start)
    }

    /** Asked once a second. The old song's last samples reach the output after
     * the new one is announced, for less than a second: only music that goes
     * on from one check to the next belongs to the new song. */
    private inner class Sound {
        private var last = audio?.audioWriteRevision
        var growing = false
            private set

        fun heard(): Boolean {
            val now = audio?.audioWriteRevision ?: return true
            val grew = now != last
            last = now
            return (grew && growing).also { growing = grew }
        }
    }

    /** A step, a song that follows or a resume: no new Play, and the same end
     * when nothing is heard. Stops as soon as Soloist is no longer playing. */
    private fun watchAudio(at: Long, item: MediaItem? = null) {
        audioWatch?.cancel()
        selection = null // from here on this watch answers for what is in front
        if (audio == null) return
        val generation = playGeneration
        watchedGeneration = generation
        audioWatch = main.launch {
            val sound = Sound()
            repeat(AUDIO_WAIT_S) {
                delay(1_000)
                if (generation != playGeneration || !playbackRequested || sound.heard()) return@launch
            }
            handBack("no audio in $AUDIO_WAIT_S s", requestedAt = at, item = item)
        }
    }

    /** For the crossfade: the music written since [before] is the song in front, not the one it replaced. */
    fun audibleSince(before: Long): Boolean =
        selection?.confirmed != false && (audio?.audioWriteRevision ?: 0L) > maxOf(before, writesBeforePlay ?: before)

    private fun confirmStart(event: SoloistEvent) {
        val start = starting ?: return
        if (!start.issued || event !is SoloistEvent.PlaybackState && event !is SoloistEvent.TrackChanged &&
            event !is SoloistEvent.PlaybackChanged
        ) return
        val now = queue.current?.uri ?: return
        if (queue.status != (if (start.request.paused) "paused" else "playing")) return
        start.confirmed = true
        writesBeforePlay = audio?.audioWriteRevision
        if (start.request.paused) selection = null
        replaceTail(now, if (start.request.consumeManual) listOf(now) else emptyList(), initial = true)
    }

    private fun manualItem(item: MediaItem): MediaItem {
        if (isManual(item)) return item
        val extras = android.os.Bundle(item.mediaMetadata.extras ?: android.os.Bundle.EMPTY)
        extras.putBoolean(PLAY_NEXT, true)
        return item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(extras).build()).build()
    }

    private fun isManual(item: MediaItem) = item.mediaMetadata.extras?.getBoolean(PLAY_NEXT) == true

    private fun mergeManual(uris: List<String>) {
        val local = queue.userRows().toMutableList()
        val users = uris.map { uri ->
            val at = local.indexOfFirst { it.mediaId == uri }
            if (at >= 0) local.removeAt(at) else manualItem(MediaItem.Builder().setMediaId(uri).build())
        } + local
        if (queue.userRows() != users) {
            queue.updateUsers(users)
            invalidateState()
        }
    }

    /** Read-only polls share a single worker. Main owns the deadline, so
     * even a blocked Connect write cannot keep a selection pending forever. */
    private fun replaceTail(now: String, removed: List<String> = emptyList(),
                            added: List<String> = emptyList(), keepWindow: Boolean = false, initial: Boolean = false) {
        val tail = if (managed) queue.remainingUris(QUEUE_WINDOW) else emptyList()
        val wanted = SoloistQueuePlan(now, managed, tail, queue.userRows().map { it.mediaId }, removed, added, keepWindow, initial)
        plan = wanted
        val launch = engine.processGeneration
        main.launch {
            var polling = false
            var replacing = false
            // Nothing was written over a queue already verified: what could not
            // be read or written now waits for the next change. Otherwise this
            // selection, and only this one, goes to librespot.
            fun giveUp(reason: String) {
                plan = null
                if (unsettled || replacing) handBack(reason) else engine.queueNote("queue check postponed reason=\"$reason\"")
            }
            for (second in 0..20) {
                if (second > 0) delay(1_000)
                if (plan !== wanted) return@launch
                if (second == 20) return@launch giveUp(
                    "${if (replacing) "set_queue unanswered" else "no picture from Connect"} in 20 s, ${wanted.problem ?: "no read"}")
                if (polling) continue
                polling = true
                commands.trySend {
                    val result = runCatching {
                        wanted.poll(engine, sender) {
                            plan === wanted && engine.controlTicket() != null &&
                                engine.processGeneration == launch && engine.accountConfirmed() &&
                                !runCatching { musicElsewhere() }.getOrDefault(true)
                        }
                    }
                    main.launch applyResult@{
                        polling = false
                        if (plan !== wanted) return@applyResult
                        val report = result.getOrElse {
                            giveUp("queue read failed")
                            return@applyResult
                        } ?: return@applyResult
                        mergeManual(report.users)
                        when (report.result) {
                            QueueResult.WAIT -> Unit
                            QueueResult.SENT -> replacing = true
                            QueueResult.REJECTED -> {
                                engine.rejectQueue(launch)
                                giveUp("set_queue refused")
                            }
                            QueueResult.UNSENT -> giveUp("set_queue not sent")
                            QueueResult.IGNORED -> {
                                replacing = true
                                engine.rejectQueue(launch, wanted.written)
                                giveUp("set_queue ignored")
                            }
                            QueueResult.TRUNCATED -> giveUp("80 queued songs, maybe more out of sight")
                            QueueResult.CONFLICT -> giveUp("the queue changed during set_queue")
                            QueueResult.CONFIRMED, QueueResult.REWRITTEN -> {
                                if (wanted.proven) engine.proveQueue(launch)
                                val label = if (report.result == QueueResult.REWRITTEN) " rewritten" else ""
                                engine.queueNote("queue confirmed$label ours=${report.generated} manual=${report.users.size}" +
                                    if (wanted.seenBySocket) " by=websocket" else "")
                                plan = null
                                unsettled = false
                                val start = queue.appIndex + report.users.size
                                if (!keepWindow) {
                                    refillAt = if (managed && start + report.generated + 1 < queue.shown().size)
                                        start + maxOf(1, report.generated / 2) else null
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** False when [command] could not be sent. */
    private fun run(command: SoloistCommand, ticket: Long): Boolean = when (command) {
        is SoloistCommand.Socket -> engine.send(command.message, ticket)
        is SoloistCommand.Edit -> readQueue()?.cut == false && ticket == engine.controlTicket() &&
            !musicElsewhere() && sender.edit(command.op, command.uid, command.before)
        is SoloistCommand.Play -> error("Play goes through dispatchStart")
    }

    /** True when [event] changed what is shown. */
    private fun apply(event: SoloistEvent): Boolean {
        if (handoverWaitsForPlay) return false
        if (queue.waitingForPlay) return false
        // A brief playing echo followed by idle is still an unfulfilled
        // Play until the new song is really heard. If it was, see watchStart.
        selection?.takeIf { it.confirmed && audio != null }?.let { start ->
            val stopped = when (event) {
                is SoloistEvent.PlaybackState -> event.item == null
                is SoloistEvent.TrackChanged -> event.item == null
                is SoloistEvent.PlaybackChanged -> event.status == "idle"
                else -> null
            }
            if (stopped != null) start.stop = event.takeIf { stopped }
            if (stopped == true) return false
        }
        val incoming = when (event) {
            is SoloistEvent.PlaybackState -> event.item?.uri
            is SoloistEvent.TrackChanged -> event.item?.uri
            else -> null
        }
        if (incoming != null && incoming != (starting?.uri ?: queue.current?.uri) &&
            retiredPlays.matches(localDevice, incoming) &&
            queue.shown().app?.getOrNull(queue.appIndex + 1)?.mediaId != incoming
        ) {
            // The previous Connect request actually displaced a newer Play.
            // Keep the new selection and resume locally, never follow the echo.
            if (starting == null && queue.shownInApp && playbackRequested) handBack("a withdrawn Play came late")
            return false
        }
        if (incoming != null && unsettled && starting == null && queue.shownInApp &&
            incoming != queue.current?.uri && incoming != queue.nextUri
        ) {
            // The device moved on before its queue was put right. Only the
            // song that follows here is an advance: any other, even one the
            // list holds further on, comes from the queue to be replaced.
            // Before the chosen song was really heard it is no advance at all,
            // and the chosen song is still the one to play.
            val play = playbackRequested
            val heard = selection == null
            audio?.blockForFocusLoss()
            if (!heard) handBack("another song before the chosen one was heard", play = play)
            else if (queue.stageNext()) handBack("a song of the former queue", requestedAt = 0L, play = play)
            else pauseLocally(manual = true)
            invalidateState()
            return false
        }
        // While a manual resume is checking the device, keep the local
        // selection available for an explicit restart on an idle process.
        if (resume?.manual == true && event is SoloistEvent.PlaybackState &&
            (event.item?.uri != resume?.uri || event.status == "idle")
        ) return false // tryResume handles the manual Play on an idle renderer
        starting?.let { start ->
            if (!start.issued) return false
            // Empty envelopes are common before Connect replies and permanent
            // for a rejected Play. Neither may erase the chosen item or intent.
            // A playlist may open on another song when the chosen one can't be
            // played. Soloist also repeats what librespot was doing, and the
            // song before: another song counts only when it is Soloist's own.
            fun expected(uri: String?) = uri != null && (uri == start.uri ||
                !start.request.internalList && !unsettled && uri in start.request.uris && uri != start.replaced &&
                (engine.status.value.active == true || audio?.audioWriteRevision != start.writes))
            val status = when (event) {
                is SoloistEvent.PlaybackState -> if (expected(event.item?.uri)) event.status else return false
                is SoloistEvent.TrackChanged -> if (expected(event.item?.uri)) null else return false
                is SoloistEvent.PlaybackChanged -> event.status
                is SoloistEvent.OptionsChanged, is SoloistEvent.ContextChanged, is SoloistEvent.PositionSync -> return false
                else -> null
            }
            if (status == "idle" || status == "paused" && !start.request.paused) return false
        }
        val chosen = starting
        val before = queue.current?.uri
        val indexBefore = queue.appIndex
        val lossesBefore = queue.losses
        // Where the music was, for a list Soloist turns out to have lost (SoloistQueue.lost).
        val preserveOrder = handoverOrder || managed || starting?.request?.internalList == true
        val changed = queue.onEvent(event, preserveHandoverOrder = preserveOrder,
            positionMs = heardAt())
        if (starting == null && (before != queue.current?.uri || indexBefore != queue.appIndex)) {
            val repairing = plan
            plan = null
            val refill = refillAt?.let { queue.appIndex >= it } == true
            if (repairing != null || refill && managed && queue.shownInApp) queue.current?.uri?.let {
                replaceTail(it, initial = repairing?.initial == true)
            }
            if (before != null && queue.shownInApp && playbackRequested) watchAudio(0L)
        } else if (starting == null && plan == null && event is SoloistEvent.QueueChanged &&
            queue.shownInApp && event.upcoming.any { it.source == "queue" || it.provider == "queue" }
        ) {
            // A PC addition can follow the generated tail. Reconcile its
            // position without refilling a long list on every broadcast.
            queue.current?.uri?.let { replaceTail(it, keepWindow = refillAt != null) }
        }
        confirmStart(event)
        queue.current?.let { lastUri = it.uri }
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
            is SoloistEvent.PlaybackState -> position = event.position?.let(::place)
                ?: position.takeIf { before == queue.current?.uri }
            is SoloistEvent.TrackChanged -> {
                // The place is not in this word, and no other follows by itself:
                // from its start (or the place asked for) until the state answers.
                if (before != queue.current?.uri && chosen?.uri != queue.current?.uri) {
                    position = place(SoloistPosition(0L, System.currentTimeMillis(), if (queue.playing) 1.0 else 0.0))
                        .let { MusicPlace(it.atMs, it.mark, it.moving, known = false) }
                }
                send(SoloistCommand.Socket(SoloistMessages.getState()), SoloistCommand.Socket(SoloistMessages.getQueue()))
            }
            is SoloistEvent.PlaybackChanged -> position = position?.let { held(it, queue.playing) }
            is SoloistEvent.PositionSync -> position = place(event.position)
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
        queue.heldAfterLoss?.let { position = still(it) }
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
                position?.let { kotlin.math.abs(it.atMs - place.at) > SEEK_TOLERANCE_MS } == true
            ) {
                // A seek from a different controller while paused supersedes our stop point.
                blockedAt = null
            } else if (awaitingPause || resume != null || awaitingFocusResume) {
                position = still(place.at)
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
                // A song back from a pause or a loss, by Soloist's own word,
                // has the same end as any other when nothing is heard.
                // A step still awaited keeps its own, which knows the song asked for.
                if (selection == null && queue.shownInApp &&
                    !(audioWatch?.isActive == true && watchedGeneration == playGeneration)
                ) watchAudio(heardAt())
            } else pauseForFocusLoss()
        } else {
            audio?.blockForFocusLoss()
            gate.paused()
        }
    }

    /** Soloist's word on the place, tied to the music heard; to the clock when no audio comes through here. */
    private fun place(at: SoloistPosition): MusicPlace =
        audio?.place(at) ?: MusicPlace(at.positionMs, (at.timestampMs.takeIf { it > 0 } ?: System.currentTimeMillis()).toDouble(), at.speed != 0.0)

    private fun still(atMs: Long) = MusicPlace(atMs, 0.0, moving = false)

    /** A paused song's place stays where the music stopped; a playing one runs on. */
    private fun held(at: MusicPlace, moving: Boolean): MusicPlace = audio?.held(at, moving)
        ?: if (at.moving == moving) at else MusicPlace(positionNow(at), System.currentTimeMillis().toDouble(), moving, at.known)

    private fun positionNow(at: MusicPlace): Long = audio?.positionNow(at)
        ?: if (!at.moving) at.atMs else (at.atMs + System.currentTimeMillis() - at.mark).toLong().coerceAtLeast(0)

    private val length: Long? get() = queue.current?.durationMs?.takeIf { it > 0 }

    /** The place heard now, inside the song: nobody says when a repeated song starts over. */
    private fun heardAt(): Long {
        val at = position?.let(::positionNow) ?: return 0L
        val length = length ?: return at
        return if (at < length) at else if (repeat == "track" && position?.moving == true) at % length else length
    }

    /** Soloist never says the place by itself. Past the end of a song still
     * shown playing (it started over, its end was missed) it is asked for. */
    private fun watchEnd() {
        endCheck?.cancel()
        val at = position?.takeIf { it.moving && queue.playing } ?: return
        val length = length ?: return
        endCheck = main.launch {
            delay((length - positionNow(at)).coerceAtLeast(0) + END_GRACE_MS)
            send(SoloistCommand.Socket(SoloistMessages.getState()))
        }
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
            builder.setCurrentMediaItemIndex(shown.index.coerceAtMost(playlist.lastIndex))
                .setContentPositionMs(::heardAt)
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
        position = still(positionMs)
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
        retireStart()
        awaitingAudibleEcho = false
        val uri = queue.current?.uri ?: currentMediaItem?.mediaId
        if (uri != null && blockedAt == null) {
            position = position?.let { held(it, moving = false) }
            // A place nobody said is good for the bar, not to send Soloist to.
            blockedAt = position?.takeIf { it.known }?.let { Place(uri, it.atMs) }
        }
        blockedAt?.let { position = still(it.at) }
        audio?.blockForFocusLoss()
        resume = null
        lastTransport = false
        playingShown = false
        val pause = queue.setPlayWhenReady(false)
        interrupted?.request?.let {
            queue.restage(it.positionMs, it.orderedRepeat)
            blockedAt = null
            position = still(it.positionMs)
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
                resume = null
                if (manual && queue.handover(at ?: 0L) != null) {
                    lastTransport = true
                    handBack("no answer to a resume")
                } else pauseLocally(manual = true)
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
        if (!same) {
            if (wanted.manual) {
                // A manual Play on an idle/restarted renderer is a new Play.
                // Do not seek on what could be a different song.
                resume = null
                blockedAt = null
                val at = wanted.at ?: 0L
                if (!queue.restage(at)) {
                    // A transfer has no app list. Retain the actual received
                    // window and its occurrence, including the requested seek.
                    val window = queue.shown()
                    val items = window.soloist.mapIndexed { i, entity -> itemData(i, entity).mediaItem }
                    if (window.index !in items.indices) return abandonResume()
                    queue.stageHandover(items, window.index, at, null, requestedRepeat)
                }
                playSelection(ticket)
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
            position = state.position?.let(::place)
            watchEnd()
            playingShown = true
            lastTransport = true
            queue.setPlayWhenReady(true)
            watchAudio(wanted.at ?: state.position?.positionMs ?: 0L)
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
                    engine.playbackOn(ticket)?.state?.item?.uri == wanted.uri &&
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
        if (starting != null) return
        val resumed = !queue.hasPending
        blockedAt = null
        lastTransport = true
        playingShown = true
        if (focus != null) audio?.allowPlayback()
        send(queue.setPlayWhenReady(true), ticket)
        if (resumed) watchAudio(heardAt())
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
        if (failed) {
            if (!playbackRequested) {
                lastTransport = true
                onPlayFailed(this)
            }
            return Futures.immediateVoidFuture()
        }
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
            retireStart()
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
        // A relative skip is safe only after Connect has confirmed the
        // new queue. In particular a Mix must never skip into an old search.
        val nextManual = queue.userRows().isNotEmpty() && target == here + 1
        val forward = target != null && target > here
        val safe = plan == null && starting == null &&
            (!queue.shownInApp || forward && (!managed || nextManual))
        val commands = queue.seek(target, if (positionMs == C.TIME_UNSET) 0L else positionMs, safe)
        send(commands, ticket)
        val at = if (positionMs == C.TIME_UNSET) 0L else positionMs.coerceAtLeast(0)
        // A step inside Soloist's queue. The song asked for is the one to go
        // back with, even if Soloist never says it got there.
        if (target != null && target != here && starting == null && commands.isNotEmpty() && playbackRequested) {
            watchAudio(at, queue.shown().app?.getOrNull(target))
        }
        if (target == null || target == here) {
            position = place(SoloistPosition(at, System.currentTimeMillis(), if (position?.moving == true) 1.0 else 0.0))
            watchEnd()
        } else {
            position = still(at)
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
        position = still(positionMs.coerceAtLeast(0))
        val commands = queue.setItems(mediaItems, index, positionMs, context)
        if (inheritedUsers.isNotEmpty() && queue.userRows().isEmpty()) queue.updateUsers(inheritedUsers)
        inheritedUsers = emptyList()
        send(commands, ticket)
        return Futures.immediateVoidFuture()
    }

    override fun handleAddMediaItems(index: Int, mediaItems: MutableList<MediaItem>): ListenableFuture<*> {
        val ticket = engine.controlTicket() ?: return Futures.immediateVoidFuture()
        engine.forgetLateRows()
        val before = queue.Kept()
        edited(before, queue.add(index, mediaItems.map(::manualItem)), ticket, added = mediaItems.map { it.mediaId })
        return Futures.immediateVoidFuture()
    }

    override fun handleRemoveMediaItems(fromIndex: Int, toIndex: Int): ListenableFuture<*> {
        val ticket = engine.controlTicket() ?: return Futures.immediateVoidFuture()
        val before = queue.Kept()
        val coming = upcoming(fromIndex, toIndex)
        edited(before, queue.remove(fromIndex, toIndex), ticket, changed = coming,
            removed = coming.filter(::isManual).map { it.mediaId })
        return Futures.immediateVoidFuture()
    }

    override fun handleMoveMediaItems(fromIndex: Int, toIndex: Int, newIndex: Int): ListenableFuture<*> {
        val ticket = engine.controlTicket() ?: return Futures.immediateVoidFuture()
        val before = queue.Kept()
        val coming = upcoming(fromIndex, toIndex)
        edited(before, queue.move(fromIndex, toIndex, newIndex), ticket, changed = coming)
        return Futures.immediateVoidFuture()
    }

    /** The songs still to come among these rows of the app's list. */
    private fun upcoming(from: Int, to: Int) =
        queue.shown().app.orEmpty().take(to).drop(maxOf(from, queue.appIndex + 1))

    private fun edited(before: SoloistQueue<MediaItem>.Kept, edits: List<SoloistCommand>, ticket: Long,
                       changed: List<MediaItem> = emptyList(), added: List<String> = emptyList(),
                       removed: List<String> = emptyList()) {
        if (queue.shown().size == 0) {
            clearSelection()
            return
        }
        if (!queue.shownInApp) return send(edits, ticket)
        // Held until play, or on its way: the whole list, or the first check, carries it.
        if (edits.any { it is SoloistCommand.Play }) return send(edits, ticket)
        if (queue.hasPending || starting != null) return
        if (managed || removed.isNotEmpty() || unsettled && added.isNotEmpty()) {
            unsettled = true
            queue.current?.uri?.let {
                replaceTail(it, removed, added, initial = added.isNotEmpty() || plan?.initial == true)
            }
            return
        }
        // A real context keeps its own queue: the songs added go after those
        // already queued with Soloist's own command, which works on the phone,
        // and the others are edited in the queue it published. What can't be
        // sent isn't shown either.
        val rows = if (added.isEmpty()) changed else queue.userRows().takeLast(added.size)
        val generation = playGeneration
        fun undo(unsent: List<MediaItem>) {
            if (playGeneration != generation) return
            engine.queueNote("edit not sent, list restored")
            if (added.isEmpty()) queue.undo(before, unsent) else queue.withdraw(unsent)
            invalidateState()
        }
        if (edits.size < rows.size) return undo(rows)
        commands.trySend {
            if (playGeneration != generation) return@trySend
            val sent = edits.takeWhile { runCatching { run(it, ticket) }.getOrDefault(false) }.size
            if (sent < edits.size) main.launch { undo(rows.drop(sent)) }
        }
    }

    override fun handlePrepare(): ListenableFuture<*> = Futures.immediateVoidFuture()

    private fun retireStart() {
        playGeneration++
        val old = starting
        selection = null
        val device = localDevice
        if (old?.issued == true && handoverFocus == null && device != null) {
            old.uri?.let { retiredPlays.add(device, it) }
        }
    }

    private fun clearSelection() {
        retireStart()
        failed = false
        plan = null
        refillAt = null
        managed = false
        unsettled = false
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
            val generation = playGeneration
            commands.trySend {
                if (ticket == engine.controlTicket() && playGeneration == generation && !sender.command(body) &&
                    playGeneration == generation) {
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
    fun handover(): SoloistQueue.Handover<MediaItem>? = queue.handover(heardAt())

    /** Whether the queue shown is Soloist's own (Smart Shuffle), not the app's list. */
    val showsSoloistQueue: Boolean get() = queue.shown().app == null

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
        val ticket = engine.controlTicket() ?: return Futures.immediateVoidFuture()
        requestedRepeat = repeatMode
        repeat = repeatName(repeatMode)
        if (managed && repeatMode == Player.REPEAT_MODE_ALL && queue.shownInApp) {
            handBack("repeat all on an internal list", starting)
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

        /** How long a song may take to be heard, from the Play or the step that asked for it. */
        private const val AUDIO_WAIT_S = 30

        /** How long a new choice waits for the answer to the last set_queue. */
        private const val ANSWER_WAIT_MS = 2_000
        private const val END_GRACE_MS = 1_500L
        private const val RESUME_MS = 60_000L
        private const val MANUAL_RESUME_MS = 6_000L
        private const val SEEK_TOLERANCE_MS = 1_500L
        private const val SEEK_GRACE_MS = 2_500L
        // Upper bound. The plan reserves room for user additions.
        private const val QUEUE_WINDOW = 80
        private const val PLAY_NEXT = "dev.lelonio.square.PLAY_NEXT"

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
