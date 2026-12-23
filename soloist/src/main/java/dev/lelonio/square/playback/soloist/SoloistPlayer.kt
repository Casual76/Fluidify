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
import com.google.common.util.concurrent.SettableFuture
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

    /** Null on success. A concurrent queue edit must not supply a Play's HTTP status. */
    fun playFailure(request: SoloistPlayRequest, expectedDevice: String?, current: (writing: Boolean) -> Boolean): String? =
        if (!current(true)) "superseded" else if (play(request)) null else refusal() ?: "unknown"

    /** Captured once, before the Play is queued on the command worker. */
    fun linkInternalTrack(): Boolean = true

    /** Full Connect rows and revision, read together for an idempotent replacement. */
    fun queueForEdit(): String? = null
    fun replaceQueue(device: String, body: String): Boolean = false

    /** The catalogue's own items for songs only Soloist has named: cover, length, artists and record. */
    suspend fun songs(uris: List<String>): List<MediaItem> = emptyList()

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

    /** The device repeats a list of the app's only when it is this song: the others follow in its queue. */
    val loops get() = singleTrack && uris.size == 1 && (orderedRepeat ?: repeatMode) == Player.REPEAT_MODE_ALL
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
    /** A local copy is required by the current network and download preference. */
    private val preferDownload: (String) -> Boolean = { false },
    /** Whether Android has a working network now: without one, Soloist stops only because it has no more music. */
    private val networkPresent: () -> Boolean = { true },
) : SimpleBasePlayer(looper) {
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queue = SoloistQueue<MediaItem> { it.mediaId }.also { queue ->
        queue.manual = ::isManual
        queue.waiting = { marks[it]?.state != ManualRow.State.SEEN }
    }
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
            .map(source::getMediaItemAt).filter(::isManual).map(::occurrence)
    }
    private class Start(
        @Volatile var request: SoloistPlayRequest,
        val generation: Long,
        /** The channel it was asked on; [NO_CHANNEL] until there is one (a song chosen while Soloist reconnects). */
        @Volatile var initialTicket: Long,
        /** The chosen occurrence, whatever Soloist says meanwhile. */
        val item: MediaItem?,
        /** The song in front before this Play: its late echoes are not the new one's. */
        val replaced: String?,
        /** The songs steps had asked for just before: late as well. */
        val stepped: Set<String>,
    ) {
        val uri = request.uris.getOrNull(request.index)
        @Volatile var watched = false
        /** The Play is on its way. Until then whatever Soloist says is about something else. */
        @Volatile var issued = false
        /** A rejected command has its own bounded retry. Reconnect must not replay it as new. */
        @Volatile var rejected = false
        /** When it left (wall clock, as Soloist's own). */
        @Volatile var issuedAt = 0L
        @Volatile var writes: Long? = null
        @Volatile var confirmed = false
        /** The originally rejected page must never replace a newly edited queue. */
        @Volatile var queueChanged = false
        @Volatile var removed = false
        // A reconnect can repeat an unsent Play with attempt == 0. Its
        // original page is no more current than a rejected HTTP request.
        fun obsolete(ticket: Long, attempt: Int) =
            removed || (queueChanged && (attempt != 0 || ticket != initialTicket))
        /** Another song is sounding meanwhile: not a note of it is heard. */
        var silent = false
        /** That song, and since when: see [startedAnother]. */
        var other: String? = null
        var otherAt = 0L
        /** It was in front already, and was announced anew, or is back at its beginning. */
        var announced = false
        var again = false
        /** Soloist's stop while the song was still to be heard: noise of the
         * start, unless music turns out to have been there. */
        var stop: SoloistEvent? = null
        /** For how long there had been no music then: the stop is told again later ([watchStart]). */
        var stopQuietMs = 0L
    }
    @Volatile private var selection: Start? = null
    private val starting get() = selection?.takeUnless { it.confirmed }
    val awaitingPlayback get() = selection != null || resume != null
    @Volatile private var plan: SoloistQueuePlan? = null

    /** A list of the app's: the device has the song in front, and the others queued after it. */
    private var managed = false

    /** The Spotify context Soloist was given to play, when it was. */
    private var playedContext: String? = null

    /** The list of a context goes without it, row by row: the context lacks the song asked. See [given]. */
    private var rowsAlone = false

    /** What Soloist calls what it was given to play, once it has said so. See [isTheirs]. */
    private var saidContext: String? = null

    /** The last context Soloist named, and the one before this Play. */
    private var heardContext: String? = null
    private var formerContext: String? = null

    /** A song nobody here asked for, silent until Soloist's state says whose it is. */
    private var doubt: SoloistEvent? = null

    /** A song taken out here that began all the same, and when: see [stepsOver]. */
    private var steppedOver: Place? = null

    /** The device's queue may differ from the list on screen: a list of the
     * app's before its songs are there, songs of a former search still to be
     * taken out, an edit under way. It ends with a check or on librespot. */
    private var unsettled = false

    /** The last check found the device's queue and the list the same, and
     * nothing has changed here since: what comes next there is what comes next here. */
    private var verified = false

    /** The order shown is the context's as the device has it, seen there. Another
     * one later is somebody's edit. Not after a change of shuffle or repeat. */
    private var ordered = false

    /** Since then something was changed here, and the device is to follow. */
    private var changed = false

    // The songs queued by hand, each with its row on the device, and what was
    // done to them here that the device may not know yet. All of it outlives
    // a choice, as the device's queue does.
    private val marks = java.util.IdentityHashMap<MediaItem, ManualRow>()
    private val gone = mutableListOf<GoneRow>()
    private var reordered = false

    /** The rows after which Soloist was asked for all of its queue. */
    private var askedWhole: List<String?>? = null

    /** Its own word on the songs queued by hand; null until it has said all of its queue. */
    @Volatile private var itsWord: Said? = null

    /** The songs given to Soloist, by the UID they have here: see [SoloistQueuePlan]. */
    private val handed: MutableMap<String, Handed> = java.util.concurrent.ConcurrentHashMap()

    /** Counts the lists asked of Soloist: an edit is of one of them. A pause leaves it the same. */
    @Volatile private var listGeneration = 0

    /** The items made here from a bare URI, with the extras they were given. They
     * are completed as more is known of their songs; the app's own never change. */
    private val made = java.util.IdentityHashMap<MediaItem, android.os.Bundle?>()

    /** The next Play is the second one for the same touch: without the context, which started another song. */
    private var rowByRow = false

    /** The one song a list of the app's was given to the device as. */
    private var linked: String? = null

    /** Soloist's repeat context, on only for a list of one song: see [syncLoop]. */
    private var deviceLoops = false

    /** Repeat all was ours to do on a list let go, and the device is still to be told: see [loopAgain]. */
    private var loopsAfter = false

    /** A place asked for with the bar while the song was still to be heard. */
    private var askedAt: Long? = null
    /** The songs steps asked the device for, one for each step not answered yet, and when the last one left. */
    private val steps = ArrayDeque<String>()
    private var steppedAt = 0L
    /** Those of them a new choice has left unanswered. */
    private var stepped = emptySet<String>()
    private fun askedFor(uri: String) = uri in steps && SystemClock.elapsedRealtime() - steppedAt < STEP_MS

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
    private var settledNote = ""

    /** What was asked of the list while the channel was down, to be done once it is back. */
    private val whenBack = mutableListOf<() -> Unit>()

    /** The same for what only the last word counts of: a place in the song, the shuffle, the repeat (A-14). */
    private var seekWhenBack: (() -> Unit)? = null
    private var shuffleWhenBack: Pair<Boolean, Boolean>? = null
    private var repeatWhenBack: Int? = null

    private fun channelIsBack() {
        if (engine.controlTicket() == null) return
        whenBack.toList().also { whenBack.clear() }.forEach { it() }
        repeatWhenBack?.let { repeatWhenBack = null; handleSetRepeatMode(it) }
        shuffleWhenBack?.let { (on, smart) -> shuffleWhenBack = null; applyShuffle(on, smart) }
        seekWhenBack?.let { seekWhenBack = null; it() }
    }

    /**
     * Soloist has stopped by itself, with no network: its music in memory has
     * ended. It is no pause of the listener's, nor of another device's, which
     * would have needed the network to say so: the wish for music stays, and
     * the service decides what plays it ([resumeStarved], or librespot).
     */
    var starved = false
        private set

    /** A stop nobody asked for from here, said with a network there: see [stopInDoubt]. */
    private class Stop(val event: SoloistEvent, val at: Long)
    private var stop: Stop? = null

    /** That one, once it is known to be somebody's: taken as Soloist said it. */
    private var believed: SoloistEvent? = null

    /**
     * When Soloist stopped by itself after a silence, with a network there: the
     * end of what it had, on a Wi-Fi that brings nothing any more, or a pause
     * pressed on a PC while a song was loading. The account's answer tells: an
     * account that answers at once is reached, and so is Soloist ([believeStop]);
     * with no answer it is the gap ([stopWasTheGap]). Null when it is settled.
     */
    val stopInDoubt: Long? get() = stop?.at

    /** That stop was somebody's, on another device (A2-6). */
    fun believeStop() {
        val event = stop?.event ?: return
        engine.queueNote("the stop was somebody's: the account answers")
        stop = null
        believed = event
        follow(event)
    }

    /** It was the end of the music: [starved] stands. */
    fun stopWasTheGap() {
        stop = null
    }

    /** What a wait for the network was moved away from ([goToAwaitedSong]), for a Soloist that goes on by itself after all. */
    private class Left(
        val uri: String?,
        /** By a step it had not answered: whatever it says of [uri] is old. */
        val stepped: Boolean,
        val ours: Boolean,
        val managed: Boolean,
        val playedContext: String?,
        val saidContext: String?,
        val handoverOrder: Boolean,
    )
    private var left: Left? = null

    /** The wait for the network was on when a call or an alarm came: it goes on after it (A2-7). */
    private var waitedBefore = false

    /**
     * Soloist has started over with a list of the app's, and has not said yet that it has a song: it will say that it
     * has none, and nobody took it. What is wanted of it meanwhile is not lost with the song: the end of a call, or a
     * Play pressed before the new run is in. It is had as the music of a gap: the account is asked, and the list sent.
     */
    private var startedOver = false

    /** The last step asked of Soloist's own queue, until Soloist says it is there: its row, and the song. */
    private class Step(val row: Int, val uri: String)
    private var lastStep: Step? = null

    /** The song a step has asked for, while Soloist is silent and still names the one before (A2-13). Not when music
     * has gone on well after the step: then Soloist has not taken it, and what is missing is the song in front. */
    private val stepAwaited: Step?
        get() = lastStep?.takeIf {
            playbackRequested && it.uri != queue.current?.uri && !queue.hasPending && starting == null && resume == null &&
                audio != null && SystemClock.elapsedRealtime() - audio.quietMs < steppedAt + STEP_HEARD_MS
        }

    /** The output's own level, 1 but for the end of a sleep timer (R-20). */
    var outputGain = 1f
        set(value) {
            field = value
            audio?.gain(value)
        }

    /** The song in front came by itself, not by a choice or a step of this app's (R-14). */
    var changedByItself = false
        private set

    /** Nothing is heard and the service is waiting for the network: shown as a song still loading. */
    var waitingForNetwork = false
        set(value) {
            if (field == value) return
            field = value
            invalidateState()
        }
    val playbackRequested: Boolean get() = lastTransport ?: queue.playWhenReady

    /** Who asks for the audio focus, and how (the listener's play, or Soloist's echo). */
    private val gate = SoloistFocusGate(focus)

    /** Smart Shuffle (S7), as Soloist says it is; [SoloistShuffle] for the screens. */
    private var smart = false
    private var repeat = "off"
        set(value) {
            field = value
            queue.cycles = value == "context"
        }
    private var requestedRepeat = Player.REPEAT_MODE_OFF
    /** What a Play from here asks for: what the button says, but for the order librespot handed over, which is made already. */
    private val requestedShuffle get() = shuffle && !handoverOrder

    /** The device's own shuffle since the last Play, while the list is one of the app's. Null until it says. */
    private var deviceShuffle: Boolean? = null
    private val shuffleWord = DeviceShuffle()

    init {
        main.launch {
            var reconnecting = false
            var running = engine.status.value.running
            engine.status.collect { status ->
                if (status.deviceId != null && engine.accountConfirmed()) this@SoloistPlayer.localDevice = status.deviceId
                if (running && !status.running && playbackRequested && !awaitingFocusResume && queue.shownInApp) {
                    handBack("Soloist stopped")
                }
                if (running && !status.running) {
                    if (queue.shownInApp) startedOver = true
                    else if (queue.current != null && (queue.theirs || queue.holdsItems().isEmpty())) holdTheirs()
                    if (!queue.theirs) queueIsGone()
                    // The list held is not in the order Soloist's was: a row touched is one of those on the screen.
                    invalidateState()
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
                        starting?.takeIf { !it.issued && !it.rejected }?.let { start ->
                            engine.controlTicket()?.let {
                                if (start.initialTicket == NO_CHANNEL) start.initialTicket = it
                                dispatchStart(start, it)
                            }
                        }
                        channelIsBack()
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
        if (event is SoloistEvent.Error) return refused(event)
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

    /** [ticket] is null while the channel is down: a song chosen then is kept, and goes once it is back (R-7). */
    private fun send(some: List<SoloistCommand>, ticket: Long? = engine.controlTicket()) {
        some.forEach { command ->
            if (command !is SoloistCommand.Play) {
                if (ticket == null) return@forEach
                val generation = playGeneration
                commands.trySend {
                    if (ticket == engine.controlTicket() && playGeneration == generation) run(command, ticket)
                }
                return@forEach
            }
            val replaced = lastUri
            if (steps.isNotEmpty() || SystemClock.elapsedRealtime() - steppedAt > STEP_MS) stepped = steps.toSet()
            val late = stepped
            // A song Soloist's own version of the playlist doesn't have: the list goes row by row.
            // Just found out, it does whatever is remembered: never a second Play of the same context.
            val again = rowByRow
            val absent = again || command.request.let { (it.contextUri.orEmpty() to it.uris.getOrNull(it.index)) in engine.missing }
            rowByRow = false
            val own = absent || command.request.internalList
            var asked = command.request
            if (requestedShuffle && asked.orderedRepeat == null && queue.appItem?.mediaId == asked.uris.getOrNull(asked.index)) {
                // Only a context is shuffled by the device. This list is to be shuffled here, and only once.
                if (own && (queue.fresh || again && !queue.shuffledHere)) {
                    queue.shuffle(true)
                    asked = queue.requestNow(asked)
                } else if (!own) queue.rememberOrder()
            }
            queue.fresh = false
            val request = asked.copy(
                contextUri = asked.contextUri.takeUnless { absent },
                linkInternalTrack = sender.linkInternalTrack(),
                repeatMode = requestedRepeat,
                shuffleContext = requestedShuffle,
            )
            if (request.index !in request.uris.indices) return@forEach
            if (preferDownload(request.uris[request.index])) {
                returnToDownload(request.positionMs, !request.paused)
                return
            }
            clearSelection()
            val start = Start(request, playGeneration, ticket ?: NO_CHANNEL, queue.appItem, replaced, late)
            selection = start
            stepped = emptySet()
            managed = request.singleTrack
            playedContext = SoloistContexts.spotifyContext(request.contextUri)
            shuffleWord.ask(!request.internalList && request.orderedRepeat == null && request.shuffleContext)
            rowsAlone = absent && asked.contextUri != null
            formerContext = heardContext
            val repeatMode = request.orderedRepeat ?: request.repeatMode
            repeat = repeatName(repeatMode)
            deviceLoops = request.loops
            linked = start.uri
            changed = true
            // Not known yet, or known to be there: songs of a former search may come up.
            unsettled = if (managed) request.uris.size > 1 || queue.userRows().isNotEmpty() || engine.holdsOurs != false
                else engine.holdsOurs != false
            if (request.consumeManual) start.item?.let(::forget)
            if (!request.paused) {
                writesBeforePlay = audio?.audioWriteRevision
                engine.onPlaySent()
            }
            if (ticket != null) dispatchStart(start, ticket) else awaitChannel(start)
        }
    }

    /** Librespot plays the song chosen if Soloist cannot be reached in time. */
    private fun awaitChannel(start: Start) {
        if (start.request.paused) return
        main.launch {
            delay(CHANNEL_WAIT_MS)
            if (starting === start && !start.issued && !start.watched) handBack("no channel for the song chosen", start)
        }
    }

    private fun dispatchStart(start: Start, ticket: Long, attempt: Int = 0, retryDevice: String? = null) {
        commands.trySend {
            if (starting !== start) return@trySend
            if (attempt == 0 && (start.issued || start.rejected || ticket != engine.controlTicket())) return@trySend
            val request = start.request
            val device = localDevice
            if (attempt > 0 && (device == null || retryDevice != device || device != engine.status.value.deviceId ||
                    ticket != engine.controlTicket() || !engine.inRegistrationWindow() ||
                    !engine.accountConfirmed() || !canResumeHere() || runCatching { musicElsewhere() }.getOrDefault(true))) {
                main.launch { if (starting === start) handBack("Play retry no longer available", start) }
                return@trySend
            }
            // Repeat and seek may have changed the request during registration.
            // A structural edit needs the live queue, which handBack preserves.
            if (start.uri?.let(preferDownload) == true) {
                main.launch { if (starting === start) handBack("using download", start) }
                return@trySend
            }
            if (start.obsolete(ticket, attempt)) {
                main.launch { if (starting === start) handBack("Queue changed before Play", start) }
                return@trySend
            }
            if (attempt > 0) engine.queueNote("Play 404 during registration, retry $attempt")
            if (!request.paused && !start.watched) {
                start.watched = true
                main.launch { watchStart(start) }
            }
            val refusal = runCatching {
                sender.playFailure(request, device) { writing ->
                    val valid = (attempt == 0 || canResumeHere() && engine.inRegistrationWindow() &&
                        device == localDevice && device == engine.status.value.deviceId &&
                        start.request === request) && !start.obsolete(ticket, attempt) &&
                        ticket == engine.controlTicket() && playGeneration == start.generation && starting === start &&
                        start.uri?.let(preferDownload) != true
                    // Acceptance by the network policy is not a write. Until
                    // this point even a playing echo of this URI is an old one.
                    if (valid && writing) {
                        start.writes = audio?.audioWriteRevision
                        start.issuedAt = System.currentTimeMillis()
                        start.issued = true
                    }
                    valid
                }
            }.getOrElse { "unknown" }
            currentCoroutineContext().ensureActive()
            if (playGeneration != start.generation) return@trySend
            if (refusal == "404") {
                start.rejected = true
                start.issued = false
            }
            if (ticket != engine.controlTicket()) {
                // If the reconnect completed inside admission its two status
                // edges may have been conflated. Recover only a known non-write.
                if (!start.issued) main.launch {
                    if (starting !== start || start.issued) return@launch
                    if (start.rejected) handBack("Connection changed after refused Play", start)
                    else engine.controlTicket()?.let { dispatchStart(start, it) }
                }
                return@trySend
            }
            if (refusal != null) {
                // A bare socket play(uri) drops the context, position and options.
                main.launch {
                    if (starting !== start) return@launch
                    if (refusal == "404" && !request.paused && device != null && attempt < 2 &&
                        engine.inRegistrationWindow()) {
                        // Keep the worker free for Pause, a newer selection or a remote takeover.
                        // Only an explicit rejection is safe to repeat. A timeout may already have played.
                        delay(if (attempt == 0) 400L else 900L)
                        if (starting !== start) return@launch
                        dispatchStart(start, ticket, attempt + 1, device)
                        return@launch
                    }
                    handBack("Play refused, $refusal", start)
                }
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
        val at = askedAt ?: requestedAt ?: request?.positionMs ?: heardAt()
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

    /** Soloist can't play what it was asked for, and nothing else will come: librespot has it now, not after
     * the wait. After a withdrawn Play the refusal may be that one's: a moment for this one to be heard. */
    private fun refused(event: SoloistEvent.Error) {
        if (PLAY_ERRORS.none { it in event.message }) return
        val start = selection?.takeIf { it.issued && !it.request.paused } ?: return
        val written = audio?.audioWriteRevision
        if (!start.confirmed && !retiredPlays.matches(localDevice, null)) return handBack("Soloist cannot play it", start)
        main.launch {
            delay(REFUSAL_MS)
            if (selection === start && audio?.audioWriteRevision == written) handBack("Soloist cannot play it", start)
        }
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
                askedAt = null
                start.stop?.let { stop ->
                    // It came with the music still sounding: somebody's, or the end, and no silence's.
                    if (start.stopQuietMs < QUIET_MS && networkPresent()) believed = stop
                    follow(stop)
                }
                return
            }
            // Without a network the time does not count: there is nothing to
            // hear, on Soloist or on librespot. The service has the song's copy
            // played, if there is one, and waits otherwise.
            if (!networkPresent()) {
                second--
                continue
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
        askedAt = null
        selection = null // from here on this watch answers for what is in front
        if (audio == null) return
        val generation = playGeneration
        watchedGeneration = generation
        audioWatch = main.launch {
            val sound = Sound()
            var second = 0
            while (second < AUDIO_WAIT_S) {
                delay(1_000)
                if (generation != playGeneration || !playbackRequested || sound.heard()) {
                    askedAt = null
                    return@launch
                }
                if (networkPresent()) second++ // as in watchStart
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
        if (queue.current == null) return
        if (queue.status != (if (start.request.paused) "paused" else "playing")) return
        start.confirmed = true
        writesBeforePlay = audio?.audioWriteRevision
        if (start.request.paused) selection = null
        check()
    }

    private fun manualItem(item: MediaItem): MediaItem {
        if (isManual(item)) return item
        val extras = android.os.Bundle(item.mediaMetadata.extras ?: android.os.Bundle.EMPTY)
        extras.putBoolean(PLAY_NEXT, true)
        return item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(extras).build()).build()
    }

    private fun listItem(item: MediaItem): MediaItem {
        val extras = android.os.Bundle(item.mediaMetadata.extras ?: android.os.Bundle.EMPTY)
        extras.remove(PLAY_NEXT)
        return item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(extras).build()).build()
    }

    private fun isManual(item: MediaItem) = item.mediaMetadata.extras?.getBoolean(PLAY_NEXT) == true

    /** The same song, told apart from any other copy of it. */
    private fun occurrence(item: MediaItem): MediaItem = item.buildUpon().build()

    private fun newUid() = "fluidify-user-${java.util.UUID.randomUUID()}"
    private fun mark(item: MediaItem) = marks.getOrPut(item) { ManualRow(newUid(), item.mediaId) }

    /** The songs queued by hand went with Soloist's queue, or go on elsewhere: it is to be given those it does not have. */
    private fun queueIsGone() {
        itsWord = null
        marks.keys.toList().forEach { item -> marks[item] = ManualRow(newUid(), item.mediaId) }
    }

    private fun isNew(item: MediaItem) {
        marks[item] = mark(item).copy(state = ManualRow.State.NEW)
    }

    /** [item] is not to come any more: its row on the device goes at the next check. */
    private fun forget(item: MediaItem) {
        val row = marks.remove(item) ?: return
        gone += GoneRow(row.uid.takeUnless { row.state == ManualRow.State.KEPT }, row.uri)
    }

    /**
     * [item] is to come, new or put back.
     *
     * A song given to Soloist and let go before it had shown it is there all the same, or on its way. Its removal,
     * still to be done, took away the one put back meanwhile, which was never heard; or was thought done, and the song
     * was there twice (C-3). It is not to be done any more, and that row is this one's again. The same for one that
     * may be there from before.
     */
    private fun comesBack(item: MediaItem) {
        val was = gone.lastOrNull { it.uri == item.mediaId && !it.done && (it.uid == null || handed[it.uid]?.onItsWay == true) } ?: return isNew(item)
        gone.remove(was)
        marks[item] = was.uid?.let { ManualRow(it, item.mediaId, ManualRow.State.NEW) } ?: ManualRow(newUid(), item.mediaId)
    }

    /** That row of Soloist's was taken out here, and Soloist still has it. */
    private fun isGone(song: String, uid: String?) = gone.any { row ->
        if (row.done) return@any false
        val was = row.uid?.let(handed::get)
        row.uri == song && (row.uid == null || was?.onItsWay == true || uid == (was?.uid ?: row.uid))
    }

    /** A song known only by its URI, with what the catalogue and Soloist say of it. */
    private fun described(uri: String, extras: android.os.Bundle? = null): MediaItem {
        return withExtras(itemData(0, known(uri)).mediaItem, extras).also { made[it] = extras }
    }

    private fun known(uri: String) = engine.named(uri) ?: SoloistEntity(uri, "track", null, null, null, emptyList(), null)

    private fun withExtras(item: MediaItem, extras: android.os.Bundle?): MediaItem {
        if (extras == null) return item
        val all = android.os.Bundle(item.mediaMetadata.extras ?: android.os.Bundle.EMPTY).apply { putAll(extras) }
        return item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(all).build()).build()
    }

    /** Names and lengths come after the rows: an item made from a bare URI is completed when they do. */
    private fun completeNames() {
        val missing = mutableListOf<String>()
        queue.replaceItems { item ->
            if (!made.containsKey(item)) return@replaceItems null
            if (item.mediaId !in songs) missing += item.mediaId
            val extras = made[item]
            val now = withExtras(itemData(0, known(item.mediaId)).mediaItem, extras)
                .let { if (isManual(item)) manualItem(it) else it }
            // Media3 doesn't compare the extras.
            if (now == item && now.mediaMetadata.extras?.size() == item.mediaMetadata.extras?.size()) return@replaceItems null
            made.remove(item)
            made[now] = extras
            marks.remove(item)?.let { marks[now] = it }
            now
        }
        if (made.isNotEmpty()) queue.holdsItems().let { held -> made.keys.retainAll { item -> held.any { it === item } } }
        if (!queue.shownInApp) queue.window().forEach { (song, _) ->
            if (song.uri !in songs && (song.name == null || song.uri == queue.current?.uri)) missing += song.uri
        }
        lookUp(missing)
    }

    /** What the catalogue says of the songs Soloist names by their URI, or by little more. */
    private val songs = object : LinkedHashMap<String, MediaItem>() {
        override fun removeEldestEntry(eldest: Map.Entry<String, MediaItem>) = size > SONGS
    }
    private val asked = mutableSetOf<String>()

    private fun lookUp(uris: List<String>) {
        val wanted = uris.filter { it.startsWith("spotify:track:") && asked.add(it) }.ifEmpty { return }
        main.launch {
            val found = runCatching { sender.songs(wanted) }.getOrDefault(emptyList())
            currentCoroutineContext().ensureActive()
            found.forEach { songs[it.mediaId] = it }
            // No answer (offline): asked again with the next list.
            if (found.isEmpty()) return@launch
            completeNames()
            invalidateState()
        }
    }

    /** The queue by hand becomes the device's. */
    private fun place(users: List<SoloistQueuePlan.User>) {
        val local = queue.userRows()
        val rows = users.map { user ->
            val uid = user.was ?: user.row.uid
            (local.firstOrNull { marks[it]?.uid == uid && it.mediaId == user.row.uri } ?: described(user.row.uri).let { song ->
                manualItem(song).also { made[it] = made.remove(song) }
            }).also { marks[it] = user.row }
        }
        marks.keys.retainAll { item -> rows.any { it === item } }
        if (rows.size != local.size || rows.zip(local).any { (a, b) -> a !== b }) {
            queue.updateUsers(rows)
            completeNames()
            invalidateState()
        }
    }

    /** Soloist said it plays the context it was given, also when this song of it is not in the list. */
    private val plays: Boolean get() = !queue.smartShuffle &&
        (queue.shownInApp || playedContext != null && saidContext != null && queue.current != null)

    /** Whose the device's queue is, or what may be left there of ours, is still to be seen. */
    private val checks: Boolean get() = plays || queue.theirs && (engine.holdsOurs != false || gone.isNotEmpty()) ||
        managed && !queue.shownInApp && queue.current?.uri?.let(queue::chosenBySpotify) == false

    /**
     * Whether Soloist plays somebody else's choice (a PC picked a playlist).
     * Its state names the context. Not theirs: what it was given, whatever
     * name it goes by; what it played before, in a word that comes late; the
     * songs Spotify goes on with after the end of the list.
     */
    private fun isTheirs(event: SoloistEvent.PlaybackState): Boolean {
        val song = event.item?.uri ?: return false
        val said = event.context?.uri?.takeIf { it.isNotEmpty() } ?: return false
        heardContext = said
        val given = playedContext ?: linked.takeIf { managed }
        if (given == null || queue.theirs || smart) return false
        if (sameContext(said, given) || said == engine.knownAs[given]) {
            saidContext = said
            return false
        }
        starting?.let { start ->
            if (!start.issued) formerContext = said
            // The song asked for always starts: only well past its time is another one somebody's choice.
            if (!managed || !start.issued || song == start.uri || said == formerContext ||
                System.currentTimeMillis() - start.issuedAt < THEIRS_MS
            ) return false
            return true
        }
        if (saidContext == null) {
            // Nothing heard yet of what it was given: the old one's name says nothing,
            // a new one on the song asked for is its own name for it.
            if (said == formerContext) return false
            if (song == linked) {
                saidContext = said
                engine.knownAs[given] = said
                return false
            }
        }
        return queue.holds(song) || !queue.chosenBySpotify(song)
    }

    /** "spotify:user:…:playlist:X" is "spotify:playlist:X", and so is the station Spotify goes on with after it. */
    private fun sameContext(a: String, b: String) =
        a == b || a.substringBefore('?').substringAfterLast(':') == b.substringBefore('?').substringAfterLast(':')

    /**
     * The list here is no longer what plays: nothing more of it goes to the
     * device, and the queue shown is Soloist's. Its songs still waiting there
     * are taken out by the checks that follow; nobody else's are.
     */
    private fun letGo() {
        engine.queueNote("somebody else's choice plays, the list here is let go")
        // Repeat all was ours to do: without the list it is the device's again.
        loopsAfter = managed && repeat == "context" && !deviceLoops
        audioWatch?.cancel()
        selection = null
        plan = null
        managed = false
        playedContext = null
        saidContext = null
        unsettled = false
        verified = false
        // The songs queued by hand are in its order now, and it is all of them that are shown.
        reordered = false
        send(SoloistCommand.Socket(SoloistMessages.getQueue()))
        askedAt = null
        steps.clear()
        lastStep = null
        stop = null
        left = null
        waitedBefore = false
        resume = null
        blockedAt = null
        awaitingPause = false
        lastTransport = null
        if (doubt != null) reopen()
        queue.letGo()
        if (!checks) loopAgain()
    }

    /**
     * Soloist has ended, and somebody else's list with it: the rows it had told are held for the next Play, from the
     * song in front, as a list of the app's. Play had nothing to start, or started the list there was before (D-4).
     */
    private fun holdTheirs() {
        val (items, row) = windowFrom(queue.shown().index)
        val at = heardAt()
        clearSelection()
        queue.updateUsers(emptyList())
        // Shuffled there, it goes on in the order it had.
        handoverOrder = shuffle || smart
        queue.stageHandover(items, row, at, contextOf(items).takeUnless { handoverOrder }, requestedRepeat)
        position = still(at)
    }

    /** Once our songs are out: before, Connect's window could end among them and cut the other list. */
    private fun loopAgain() {
        if (!loopsAfter) return
        loopsAfter = false
        deviceLoops = true
        send(SoloistMessages.setRepeat("context").map { SoloistCommand.Socket(it) })
    }

    /**
     * [song] was queued by hand and has just been taken out here, and it began before Soloist had heard of that: it is
     * stepped over, with nothing of it heard. True until the next song is there, for a moment (D-5).
     */
    private fun stepsOver(song: String): Boolean {
        if (managed || !unsettled || starting != null || !queue.shownInApp || !playbackRequested || queue.nextUri == null ||
            song == queue.current?.uri || song == queue.nextUri || gone.none { it.uri == song && !it.done }
        ) return false
        val now = SystemClock.elapsedRealtime()
        steppedOver?.takeIf { it.uri == song }?.let { return now - it.at < DOUBT_MS }
        if (!ended) return false
        steppedOver = Place(song, now)
        audio?.blockForFocusLoss()
        playingShown = false
        send(SoloistCommand.Socket(SoloistMessages.skipNext()))
        return true
    }

    /** After a [doubt]: what plays may be heard, by Soloist's next word ([followFocus]). */
    private fun reopen() {
        doubt = null
        playingShown = false
    }

    /**
     * The device's queue against the list shown, until they agree: the songs
     * queued by hand, the songs of a list of the app's, the order of a context.
     * Reads are local and share the command worker. Main owns the deadline, so
     * even a blocked Connect write cannot keep a selection pending forever.
     */
    private fun check(window: List<String>? = null) {
        val now = queue.current?.uri ?: return
        syncLoop()
        val tail = if (managed) queue.remainingUris(QUEUE_WINDOW) else emptyList()
        val wanted = SoloistQueuePlan(now, managed, tail, queue.userRows().map(::mark), gone.toList(), reordered, changed,
            linked, handed, { itsWord }, look = managed && !queue.shownInApp)
        wanted.window = window
        plan = wanted
        main.launch {
            var polling = false
            var last: List<String>? = null
            var times = 0
            // The device has just changed it: Connect shows it within a second.
            if (window != null) delay(1_000)
            var second = 0
            var first = true
            while (true) {
                if (!first) delay(1_000)
                first = false
                if (plan !== wanted) return@launch
                // Without a network nothing can be put right there, and the music in memory goes on meanwhile (R-6).
                if (!networkPresent()) continue
                if (second++ == CHECK_S) return@launch giveUp("queue not settled in $CHECK_S s, ${wanted.problem ?: "no read"}")
                if (polling) continue
                polling = true
                commands.trySend {
                    val result = runCatching {
                        wanted.poll(engine, sender) {
                            plan === wanted && engine.controlTicket() != null && engine.accountConfirmed() &&
                                !runCatching { musicElsewhere() }.getOrDefault(true)
                        }
                    }
                    main.launch applyResult@{
                        polling = false
                        if (plan !== wanted) return@applyResult
                        if (result.isFailure) return@applyResult giveUp("queue read failed")
                        val report = result.getOrNull() ?: return@applyResult
                        if (report.theirs) {
                            letGo()
                            check()
                            return@applyResult invalidateState()
                        }
                        if (wanted.look) {
                            plan = null
                            return@applyResult
                        }
                        place(report.users)
                        if (report.generated > 0) engine.holdsOurs = true
                        report.failure?.let { return@applyResult giveUp(it) }
                        if (report.settled && !managed) unsettled = false
                        val order = report.order.takeIf { managed || plays }
                        val apart = order?.let { queue.difference(it, report.whole) }
                        if (order != null && apart != null) {
                            if (!queue.shownInApp && !report.inContext) return@applyResult settle(report)
                            // A picture still on its way to the device's present is not an order.
                            times = if (order == last) times + 1 else 1
                            last = order
                            val unnamed = order.any { uri -> apart.unknown > 0 && engine.named(uri) == null && !queue.holds(uri) }
                            if (unnamed && times == 1) engine.send(SoloistMessages.getQueue())
                            if (times < (if (order.isEmpty()) 2 * STABLE else if (unnamed) STABLE + 2 else STABLE)) return@applyResult
                            adopt(order, report.whole, apart)
                            if (managed) return@applyResult check()
                        }
                        if (report.settled) settle(report)
                    }
                }
            }
        }
    }

    private fun window(event: SoloistEvent.QueueChanged) = event.upcoming.take(BROADCAST).mapNotNull { it.item?.uri }

    private fun settle(report: SoloistQueuePlan.Report) {
        plan = null
        unsettled = false
        verified = true
        ordered = true
        changed = false
        reordered = false
        gone.clear()
        handed.keys.retainAll(marks.values.mapTo(HashSet()) { it.uid })
        engine.holdsOurs = report.generated > 0
        val line = "queue confirmed ours=${report.generated} manual=${report.users.size}"
        if (line != settledNote) engine.queueNote(line)
        settledNote = line
        if (queue.theirs) loopAgain()
        invalidateState()
    }

    /** A list of the app's goes on with librespot, and so does a playlist that
     * songs of ours may interrupt. In any other case what could not be read or
     * written waits for the next change, and an edit that did not go through
     * is not shown either. */
    private fun giveUp(reason: String) {
        plan = null
        if (unsettled && !queue.theirs && (managed || engine.holdsOurs == true)) return handBack(reason)
        engine.queueNote("queue check postponed reason=\"$reason\"")
        if (queue.theirs) loopAgain()
        if (gone.isEmpty() && !reordered) return
        gone.clear()
        reordered = false
        unsettled = false
        engine.writtenOver = null
        check()
    }

    /** The list shown takes the device's order: what is on screen is what plays. */
    private fun adopt(order: List<String>, whole: Boolean, apart: SoloistQueue.Difference) {
        engine.queueNote("the device's list differs rows=${apart.apart}/${apart.rows} unknown=${apart.unknown}")
        val edit = managed || ordered && (!shuffle || tookOut(order))
        // Made from bare URIs, the songs keep where they come from: the saved queue and librespot ask for it.
        val from = queue.listItem?.mediaMetadata?.extras
        val extras = android.os.Bundle().apply {
            from?.getString(APP_CONTEXT_EXTRA)?.let { putString(APP_CONTEXT_EXTRA, it) }
            from?.getBoolean(APP_CONTEXT_ORDERED_EXTRA)?.let { putBoolean(APP_CONTEXT_ORDERED_EXTRA, it) }
            from?.getString(APP_CONTEXT_LABEL_EXTRA)?.let { putString(APP_CONTEXT_LABEL_EXTRA, it) }
        }
        queue.adopt(order, whole) { described(it, extras) }
        // The context, played again, would bring back what was taken out.
        if (edit) queue.leaveContext()
        completeNames()
        changed = managed
        invalidateState()
    }

    /** The songs shown, less some: not another shuffled order. */
    private fun tookOut(order: List<String>): Boolean {
        val here = queue.remainingUris(order.size + QUEUE_WINDOW)
        val left = here.filter(order.toSet()::contains)
        return left.isNotEmpty() && left == order.filter(here.toSet()::contains) &&
            here.take(here.lastIndexOf(left.last())).any { it !in order }
    }

    /** Repeat all on a list of the app's is ours: its songs follow each other
     * in the queue, over and over. The device's own repeat would go round the
     * one song it was given, which is right only when the list is that song. */
    private fun syncLoop() {
        queue.roundAlone = managed && !givenAlone
        if (!managed || repeat == "track") return
        val loop = queue.cycles && givenAlone
        if (loop == deviceLoops) return
        deviceLoops = loop
        send(SoloistMessages.setRepeat(if (loop) "context" else "off").map { SoloistCommand.Socket(it) })
    }

    /** The list is the one song the device was given: repeating it is the device's own repeat. */
    private val givenAlone get() = queue.lone && queue.listItem?.mediaId == linked

    /** False when [command] could not be sent. */
    private fun run(command: SoloistCommand, ticket: Long): Boolean = when (command) {
        is SoloistCommand.Socket -> engine.send(command.message, ticket)
        is SoloistCommand.Edit -> QueueSnapshot.read(sender.queueForEdit(), engine.status.value.deviceId).let { there ->
            there?.cut == false && ticket == engine.controlTicket() && !musicElsewhere() &&
                sender.edit(command.op, command.uid, there.anchor(command.uid, command.before))
        }
        is SoloistCommand.Play -> error("Play goes through dispatchStart")
    }

    /** True when [event] changed what is shown. */
    private fun apply(event: SoloistEvent): Boolean {
        val said = when (event) {
            is SoloistEvent.OptionsChanged -> event.options
            is SoloistEvent.PlaybackState -> event.options
            else -> null
        }
        // A whole state with no song is a process that has just started, or lost its list: its options are nobody's
        // choice. A change told by itself is one, song or not.
        val blank = event is SoloistEvent.PlaybackState && event.item == null &&
            (queue.current == null || (event.status ?: queue.status).let { it != "playing" && it != "buffering" })
        val loading = starting?.let { start ->
            event !is SoloistEvent.PlaybackState || !start.issued || event.item?.uri != start.uri ||
                (event.status ?: queue.status) != (if (start.request.paused) "paused" else "playing")
        } == true
        // Read whatever comes of the event: the state of a song left behind, too, says how the device is.
        val current = said?.shuffle?.let { shuffleWord.counts(it, loading, sent = starting?.issued != false) } != false
        // The options somebody wants, here or elsewhere.
        val wanted = said.takeIf { current && !blank }
        if (handoverWaitsForPlay) return false
        if (queue.waitingForPlay && !goesOnByItself(event)) return false
        if (ranOut(event)) return true
        val letGoNow = event is SoloistEvent.PlaybackState && isTheirs(event)
        if (letGoNow) letGo()
        // A brief playing echo followed by idle is still an unfulfilled
        // Play until the new song is really heard. If it was, see watchStart.
        val stopped = when (event) {
            is SoloistEvent.PlaybackState -> event.item == null
            is SoloistEvent.TrackChanged -> event.item == null
            is SoloistEvent.PlaybackChanged -> event.status == "idle"
            else -> null
        }
        selection?.takeIf { it.confirmed && audio != null }?.let { start ->
            if (stopped == true && start.stop == null) start.stopQuietMs = audio?.quietMs ?: 0L
            if (stopped != null) start.stop = event.takeIf { stopped }
            if (stopped == true) return false
        }
        // The song is over and the next one is not there yet: it starts by itself.
        if (stopped == true && unsettled && ended && playNext()) return false
        val incoming = when (event) {
            is SoloistEvent.PlaybackState -> event.item?.uri
            is SoloistEvent.TrackChanged -> event.item?.uri
            else -> null
        }
        if (incoming != null && !queue.theirs && incoming != (starting?.uri ?: queue.current?.uri) &&
            retiredPlays.matches(localDevice, incoming) &&
            // The next song of the list comes by itself only at the end of this one, or when asked for.
            !(askedFor(incoming) || incoming == queue.nextUri && (length == null || ended))
        ) {
            // The previous Connect request actually displaced a newer Play.
            // Keep the new selection and resume locally, never follow the echo.
            if (starting == null && queue.shownInApp && playbackRequested) handBack("a withdrawn Play came late")
            // While a Play is on its way it may also be its own start of the wrong song: see startedAnother.
            if (starting == null) return false
        }
        if (incoming != null) {
            if (stepsOver(incoming)) return false
            steppedOver = null
        }
        if (incoming != null && unsettled && starting == null && queue.shownInApp &&
            incoming != queue.current?.uri && incoming != queue.nextUri
        ) {
            // The device moved on before its queue was put right. Only the
            // song that follows here is an advance: any other, even one the
            // list holds further on, comes from the queue to be replaced.
            // Before the chosen song was really heard it is no advance at all,
            // and the chosen song is still the one to play.
            if (event is SoloistEvent.TrackChanged && doubt !== event) {
                // Or somebody has just chosen something else: the state tells.
                audio?.blockForFocusLoss()
                doubt = event
                send(SoloistCommand.Socket(SoloistMessages.getState()))
                main.launch {
                    delay(DOUBT_MS)
                    if (doubt === event) follow(event)
                }
                return false
            }
            doubt = null
            val play = playbackRequested
            val heard = selection == null
            if (heard && ended && playNext()) return false
            audio?.blockForFocusLoss()
            if (!heard) handBack("another song before the chosen one was heard", play = play)
            else if (queue.stageNext()) handBack("a song of the former queue", requestedAt = 0L, play = play)
            else pauseLocally(manual = true)
            invalidateState()
            return false
        }
        if (doubt != null && incoming != null) reopen()
        // While a manual resume is checking the device, keep the local
        // selection available for an explicit restart on an idle process.
        if (resume?.manual == true && event is SoloistEvent.PlaybackState &&
            (event.item?.uri != resume?.uri || event.status == "idle")
        ) return false // tryResume handles the manual Play on an idle renderer
        starting?.let { start ->
            if (!start.issued) return false
            if (startedAnother(start, event)) {
                playRowByRow(start, incoming)
                return false
            }
            // Empty envelopes are common before Connect replies and permanent
            // for a rejected Play. Neither may erase the chosen item or intent.
            // Soloist also repeats what librespot was doing, and the song before.
            fun expected(uri: String?) = uri != null && uri == start.uri
            val status = when (event) {
                is SoloistEvent.PlaybackState -> if (expected(event.item?.uri)) event.status else return false
                is SoloistEvent.TrackChanged -> if (expected(event.item?.uri)) null else return false
                is SoloistEvent.PlaybackChanged -> event.status
                is SoloistEvent.OptionsChanged -> {
                    // Once the song plays it may not be said again.
                    if (!start.request.internalList) wanted?.shuffle?.let { on ->
                        if (on) handoverOrder = false
                        if (!handoverOrder && shuffledElsewhere(on)) invalidateState()
                    }
                    return false
                }
                is SoloistEvent.ContextChanged, is SoloistEvent.PositionSync -> return false
                else -> null
            }
            if (status == "idle" || status == "paused" && !start.request.paused) return false
        }
        val chosen = starting
        val next = queue.nextUri
        val before = queue.current?.uri
        val indexBefore = queue.appIndex
        val lossesBefore = queue.losses
        val theirsBefore = queue.theirs
        val askedBefore = playbackRequested
        // A playlist librespot handed over in its order is the device's own, and our Play turned the shuffle off:
        // a device that says it is on, be it in its first word of the song, was told so by somebody. From there
        // on the order is the device's. Settled here, so the queue and the button go by the same rule.
        if (wanted?.shuffle == true && !managed && starting?.request?.internalList != true) handoverOrder = false
        val preserveOrder = handoverOrder || managed || starting?.request?.internalList == true
        if (event is SoloistEvent.PlaybackState && event.item != null) startedOver = false
        // Where the music was, for a list Soloist turns out to have lost (SoloistQueue.lost).
        val changed = queue.onEvent(event, preserveHandoverOrder = preserveOrder || wanted == null,
            positionMs = heardAt())
        if (starting == null && (before != queue.current?.uri || indexBefore != queue.appIndex)) {
            plan = null
            changedByItself = before != null && queue.current?.uri !in steps
            if (queue.current?.uri == lastStep?.uri) lastStep = null
            if (queue.current?.uri != next) verified = false
            // Those on the way to it are past. One nobody asked for starts the count anew.
            steps.indexOf(queue.current?.uri).let { at -> if (at < 0) steps.clear() else repeat(at + 1) { steps.removeFirst() } }
            if (checks) check()
            if (before != null && queue.shownInApp && playbackRequested) watchAudio(0L)
        } else if (letGoNow) {
            if (checks) check()
        } else if (starting == null && plan == null && event is SoloistEvent.QueueChanged && checks) {
            // Added, taken out or moved from a PC, another order altogether, or another list.
            send(SoloistCommand.Socket(SoloistMessages.getState()))
            check(window(event))
        } else if (event is SoloistEvent.QueueChanged) plan?.window = window(event)
        // Soloist tells ten rows of its queue, and is asked for the others: they are on the screen, in somebody else's
        // list, and moved by the names they have there, in one of ours (D-2). Once: the same ten in answer are all there is.
        if (event is SoloistEvent.QueueChanged) {
            val ten = event.upcoming.map { it.uid ?: it.item?.uri }.takeIf { it.size == BROADCAST }
            if (ten != null && ten != askedWhole) send(SoloistCommand.Socket(SoloistMessages.getQueue()))
            else event.upcoming.filter { it.source == "queue" && it.item != null && it.uid?.startsWith("fluidify-s2-") != true }.let { rows ->
                itsWord = Said(SystemClock.elapsedRealtime(), rows.map { it.item!!.uri }, rows.map { it.uid })
            }
            askedWhole = ten
        }
        // Seen there under the UID they were given, songs queued by hand that go afterwards have been played.
        if (event is SoloistEvent.QueueChanged) {
            val there = event.upcoming.mapNotNullTo(HashSet()) { it.uid }
            marks.values.forEach { if (it.state <= ManualRow.State.NEW && it.uid in there) handed[it.uid] = Handed(0L, it.uid) }
        }
        if (event is SoloistEvent.QueueChanged || event is SoloistEvent.PlaybackState || event is SoloistEvent.TrackChanged) completeNames()
        confirmStart(event)
        queue.current?.let {
            lastUri = it.uri
            // The context plays it after all.
            if (starting == null && !managed && queue.shownInApp && queue.appItem?.let(::isManual) == false)
                playedContext?.let { context -> engine.missing -= context to it.uri }
        }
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
            else -> Unit
        }
        wanted?.let { options ->
            // From a PC, on a list of the app's: the device has nothing to shuffle, the list does. Every Play
            // of ours turns it off there, so only what changes since is somebody's wish. Turned on while it is
            // on here, there is nothing to do: the list would be shuffled a second time.
            if (managed && starting == null && options.shuffle != null) {
                val changed = deviceShuffle != null && deviceShuffle != options.shuffle
                deviceShuffle = options.shuffle
                if (changed && options.shuffle != shuffle) shuffleHere(options.shuffle)
            }
            if (!preserveOrder) {
                smart = options.smartShuffle ?: smart
                options.shuffle?.let(::shuffledElsewhere)
            }
            SoloistShuffle.smart.value = smart
        }
        said?.repeat?.let(::repeated)
        // Soloist lost the list: the place shown stays where the music stopped, paused,
        // which is where the next play sends it from. On every word while the list is
        // held, not only the first: a restart says "no song" and then a state at 0:00.
        queue.heldAfterLoss?.let { position = still(it) }
        // And the focus goes back, with the resume of a call: see SoloistFocus.abandon.
        // Shown as not playing, so a song Soloist plays afterwards asks for it again
        // (followFocus); left "playing", Soloist played on with no focus at all.
        if (queue.losses != lossesBefore) {
            val dueAfterTheCall = startedOver && awaitingFocusResume
            val wantedNow = startedOver && (askedBefore || starved || resume != null)
            clearSelection() // the wait of a gap, and what it left, included
            // Not those of a list let go: Soloist had them, and may have played them since.
            if (!theirsBefore) queueIsGone()
            // Smart Shuffle was of the queue that is gone (SoloistQueue.lost), whatever the word that says so.
            smart = false
            SoloistShuffle.smart.value = false
            starved = false
            resume = null
            blockedAt = null
            audio?.blockForFocusLoss()
            awaitingPause = false
            // Until it has a song again: one a PC starts there meanwhile, and pauses, is that one's affair (E-6).
            if (dueAfterTheCall) startedOver = true
            else if (wantedNow) waitInstead(null)
            else focus?.abandon()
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

    /** See [starved]. Until the service has decided, whatever else Soloist says of its stop is the same stop. */
    private fun ranOut(event: SoloistEvent): Boolean {
        val stopped = when (event) {
            is SoloistEvent.PlaybackState -> event.item == null || event.status in STOPPED
            is SoloistEvent.PlaybackChanged -> event.status in STOPPED
            is SoloistEvent.TrackChanged -> event.item == null
            else -> return false
        }
        if (!stopped) {
            starved = false
            stop = null
            return false
        }
        if (event === believed) {
            believed = null
            starved = false
            return false
        }
        // Android goes on believing for a while in a Wi-Fi left behind, which brings nothing any more (A-3, 22/12).
        // Whoever pauses from another device pauses music: a «paused» that comes after a silence, and that nobody
        // here asked for, is the silence's, and so is an «idle» in the middle of a song (A2-4). What the account says
        // decides from there ([stopInDoubt]): with no answer it is a gap.
        val quiet = audio?.quietMs ?: 0L
        val unasked = quiet >= QUIET_MS && (event as? SoloistEvent.PlaybackState)?.let { it.item != null } != false &&
            when (statusOf(event)) {
                "paused" -> true
                // Not of a song just asked for, which has a watch of its own ([watchStart]), nor at the end of one of a
                // list of ours whose next song the device did not have yet ([playNext]).
                "idle" -> selection == null && !(ended && unsettled && managed)
                else -> false
            }
        if (!starved && networkPresent() && !unasked) return false
        if (!playbackRequested || resume != null || awaitingPause || starting != null || queue.current == null) return false
        // The last song of the list has ended: there is nothing to wait for.
        if (heardOut && nextUri == null && !goesRound) return false
        if (!starved) engine.queueNote("no more music, status kept: said=${statusOf(event)} network=${networkPresent()} quiet_ms=$quiet")
        // Nobody waits so long to pause a song that is loading: it is the gap (D-1).
        if (!networkPresent() || quiet >= SILENT_FOR_LONG_MS) stop = null
        else if (!starved && unasked) stop = Stop(event, SystemClock.elapsedRealtime())
        starved = true
        position = position?.let { held(it, moving = false) }
        return true
    }

    /**
     * Whether Soloist has gone on by itself while the app was waiting to have
     * the next song played ([goToAwaitedSong]): then it is followed, as for a
     * list it had lost. Its words of a stop are still not heard. Left waiting,
     * the screen stayed on a song that was not the one that sounded, and at the
     * first pause that song started over (A2-2, 22/12).
     */
    private fun goesOnByItself(event: SoloistEvent): Boolean {
        val before = left ?: return false
        // Paused here meanwhile: once Soloist has heard it, a song it starts is somebody's Play from another device.
        if (awaitingPause) {
            if (statusOf(event) in STOPPED) awaitingPause = false
            return false
        }
        if (event is SoloistEvent.TrackChanged || statusOf(event) == "playing" && event !is SoloistEvent.PlaybackState) {
            // Which song, and whether it plays, the whole state tells.
            send(SoloistCommand.Socket(SoloistMessages.getState()))
            return false
        }
        val item = (event as? SoloistEvent.PlaybackState)?.takeIf { it.status == "playing" }?.item ?: return false
        if (item.uri == before.uri) {
            // The end of the song that is over, said again.
            val length = item.durationMs ?: engine.named(item.uri)?.durationMs
            val at = event.position?.positionMs
            if (before.stepped || at == null || length == null || at >= length - endMargin(length)) return false
        }
        engine.queueNote("it goes on by itself: followed")
        left = null
        starved = false
        queue.standDown(before.ours)
        managed = before.managed
        playedContext = before.playedContext
        saidContext = before.saidContext
        handoverOrder = before.handoverOrder
        return true
    }

    private fun statusOf(event: SoloistEvent): String? = when (event) {
        is SoloistEvent.PlaybackState -> event.status
        is SoloistEvent.PlaybackChanged -> event.status
        else -> null
    }

    /** Soloist has stopped by itself for want of a network, and the music is still wanted: [resumeStarved] is due. */
    val waitsToResume: Boolean get() = starved && playbackRequested

    /** The network is back: the song goes on from where the music ended. False when there is nothing to resume. */
    fun resumeStarved(): Boolean {
        if (!starved || !playbackRequested) return false
        goToAwaitedSong()
        if (queue.hasPending) {
            // The next song, moved to in the gap, or one chosen just before a call: Soloist has never played it.
            starved = false
            left = null
            engine.controlTicket()?.let { playAgain(it, queue.heldAt ?: 0L) } ?: playSelection(null)
            invalidateState()
            return true
        }
        val uri = queue.current?.uri ?: return false
        starved = false
        beginResume(uri, heardAt(), manual = true)
        invalidateState()
        return true
    }

    /**
     * The song whose music is missing when none is heard: the one in front, or
     * the one after it when that has been heard to its end (A-1, 22/12). On a
     * good Wi-Fi a whole song is soon in memory, and most gaps end it: with the
     * next one on the phone, the copy was looked for under the song just over.
     * Or the one a step has asked for, that Soloist has not got to.
     */
    val awaitedSong: String?
        get() = stepAwaited?.uri ?: if (endedInTheGap && !goesRound) nextUri else queue.shown().let { it.uri(it.index) { item -> item.mediaId } }

    /** The same song starts over at its end. */
    private val goesRound: Boolean get() = repeat == "track" || deviceLoops

    private val nextUri: String?
        get() = if (queue.shownInApp) queue.nextUri else queue.shown().let { it.uri(it.index + 1) { item -> item.mediaId } }

    /**
     * Heard to its end, for whoever goes on to the next with no word of
     * Soloist's: closer than [ended], or its last five seconds were lost, and
     * never by the shortness of the song (A2-10).
     */
    private val heardOut: Boolean get() = length?.let { heardAt() >= it - endMargin(it) } == true
    private fun endMargin(length: Long) = minOf(GAP_END_MS, length / 4)

    private val endedInTheGap: Boolean
        get() = heardOut && playbackRequested && !queue.hasPending && starting == null && resume == null &&
            (goesRound || nextUri != null)

    /**
     * Moves to [awaitedSong], from its start: from there on what goes for any
     * song goes for it, the copy, the wait and the resume. Nothing is asked of
     * Soloist, which has no way to answer. False when the song has not ended.
     */
    fun goToAwaitedSong(): Boolean {
        val step = stepAwaited
        if (step == null && !endedInTheGap) return false
        val again = step == null && goesRound
        val from = Left(queue.current?.uri, step != null, queue.shownInApp, managed, playedContext, saidContext, handoverOrder)
        if (!again) {
            if (queue.shownInApp) {
                if (!queue.stage(step?.row ?: queue.nextIndex)) return false
            } else {
                // Somebody else's list: from here on the rows Soloist told are the list, in the order they were in. The
                // context goes with them only when that order is its own (A2-9).
                val (items, next) = windowFrom(step?.row ?: (queue.shown().index + 1))
                if (next !in items.indices) return false
                queue.updateUsers(emptyList())
                queue.stageHandover(items, next, 0L, contextOf(items).takeUnless { shuffle || smart }, requestedRepeat)
                handoverOrder = shuffle || smart
            }
            clearSelection()
            left = from
        }
        engine.queueNote(when {
            step != null -> "no music of the song asked for: it is awaited"
            again -> "the song ended with no music after it, from its start again"
            else -> "the song ended with no music after it, the next one is awaited"
        })
        queue.wish(true)
        lastTransport = true
        starved = true
        changedByItself = true
        position = still(0L)
        invalidateState()
        return true
    }

    /** Shuffled on another device, or not any more: the button follows, and so does the next Play from here. */
    private fun shuffledElsewhere(on: Boolean): Boolean {
        if (on == shuffle) return false
        if (on) queue.rememberOrder() else queue.forgetOrder()
        shuffle = on
        checkSoon()
        return true
    }

    /** The device's repeat, for a list whose going round is ours: see [syncLoop]. */
    private fun repeated(said: String) {
        if (loopsAfter && said == "off") return
        when {
            !managed || givenAlone || said == "track" -> {
                val other = repeat != said
                repeat = said
                if (starting == null && queue.current != null) requestedRepeat = repeatMode(said)
                if (other && starting == null) checkSoon()
            }
            // Turned on from another device: taken as meant for the list.
            said == "context" -> if (repeat != "context") {
                requestedRepeat = Player.REPEAT_MODE_ALL
                deviceLoops = true
                cycle("context")
            }
            repeat == "track" -> repeat = "off"
        }
    }

    /** Another end for a list of the app's: its songs go round, or stop at the last. */
    private fun cycle(to: String) {
        val was = queue.cycles
        repeat = to
        if (!managed) return checkSoon()
        syncLoop()
        if (queue.cycles != was && starting == null && queue.shownInApp) {
            changed = true
            check()
        }
    }

    /** Past its end, or about to be, as far as the music heard tells. */
    private val ended: Boolean get() = length?.let { heardAt() >= it - END_NEAR_MS } == true

    /** The list's next song as a choice of its own: the device ended this one before it had the others. */
    private fun playNext(): Boolean {
        if (!managed || selection != null || !playbackRequested || !queue.shownInApp || queue.nextUri == null) return false
        val ticket = engine.controlTicket() ?: return false
        if (runCatching { musicElsewhere() }.getOrDefault(true) || !queue.stageNext()) return false
        engine.queueNote("the song ended before its queue was there, playing the next one")
        playAgain(ticket, 0L)
        return true
    }

    /**
     * Soloist resolves a context by itself, and its list may not be the one on
     * screen (a Mix is made anew at each request): a song it doesn't have
     * starts the first one instead. Only Soloist's own music counts, not the
     * state of librespot.
     *
     * Another song may also be old news: the one before, or a step's, on its
     * way while this Play was. It is silenced at once, and is the context's
     * doing when nothing was playing before, when Soloist's state names the
     * context just given, or when it is still there after a while.
     */
    private fun startedAnother(start: Start, event: SoloistEvent): Boolean {
        if (playedContext == null) return false
        val state = event as? SoloistEvent.PlaybackState
        val uri = when (event) {
            is SoloistEvent.PlaybackState -> event.item?.uri.takeIf { event.status == "playing" || event.status == "buffering" ||
                start.request.paused && event.status == "paused" }
            is SoloistEvent.TrackChanged -> event.item?.uri
            else -> null
        } ?: return false
        if (uri == start.uri) return false
        if (engine.status.value.active != true && audio?.audioWriteRevision == start.writes) return false
        // The song of a Play withdrawn for this one may be its echo, or the first of their list.
        val withdrawn = retiredPlays.matches(localDevice, uri)
        if (uri != start.replaced && start.replaced == null && !withdrawn) return true
        val old = uri == start.replaced || uri in start.stepped || withdrawn
        val now = SystemClock.elapsedRealtime()
        val first = start.other != uri
        if (first) {
            start.other = uri
            start.otherAt = now
        }
        val said = state?.context?.uri?.takeIf { it.isNotEmpty() }
        val named = said != null && saidContext == said && said != formerContext
        if (state == null) {
            if (uri == start.replaced && uri !in start.stepped) start.announced = true
            if (first) askAgain(start)
        } else if (old && !named) {
            // The song that was playing may be the first of theirs: it is another
            // start of it when its place is no further than the time since the Play.
            // Said before the Play left, it is about what was there: within the clock's grain.
            state.position?.takeIf { it.timestampMs + CLOCK_MS >= start.issuedAt }?.let { at ->
                val room = 0..(at.timestampMs - start.issuedAt + RESTART_MS)
                if (at.positionMs in room || at.positionMs - start.request.positionMs in room) start.again = true
            }
            if (!start.again) return false
        }
        if (!start.silent) {
            start.silent = true
            playingShown = false
            audio?.blockForFocusLoss()
        }
        if (state == null) return false
        if (named || start.announced || now - start.otherAt >= (if (old) OLD_MS else OTHER_MS)) return true
        if (first) askAgain(start)
        return false
    }

    /** Soloist's state now, and once more when what it says cannot be old news any more. */
    private fun askAgain(start: Start) {
        send(SoloistCommand.Socket(SoloistMessages.getState()))
        val generation = start.generation
        main.launch {
            for (wait in listOf(OTHER_MS, OLD_MS - OTHER_MS)) {
                delay(wait)
                if (playGeneration != generation || starting !== start) return@launch
                send(SoloistCommand.Socket(SoloistMessages.getState()))
            }
        }
    }

    /** The song touched is the one that starts: without the context, which doesn't have it. */
    private fun playRowByRow(start: Start, started: String?) {
        engine.queueNote("another song than the one asked started, the list goes row by row")
        engine.missing += start.request.contextUri.orEmpty() to start.uri
        rowByRow = true
        audio?.blockForFocusLoss()
        lastUri = started
        // Not withdrawn: the same song is asked for again.
        selection = null
        val paused = start.request.paused
        queue.restage(start.request.positionMs, start.request.orderedRepeat, start.item)
        val ticket = engine.controlTicket()
        if (paused || ticket == null) {
            rowByRow = false
            clearSelection()
            position = still(start.request.positionMs)
        } else playAgain(ticket, start.request.positionMs)
    }

    /** The list held goes now. The sound opens again with the song itself, at Soloist's word ([followFocus]). */
    private fun playAgain(ticket: Long, at: Long) {
        clearSelection()
        audio?.blockForFocusLoss()
        playingShown = false
        position = still(at)
        send(queue.setPlayWhenReady(true), ticket)
        starting?.silent = true
        invalidateState()
    }

    /**
     * Soloist started or stopped by its own word (a PC pressed play on the
     * phone, the queue ended): the focus follows, and a refusal pauses it.
     */
    private fun followFocus() {
        if (resume != null || engine.status.value.reconnecting || awaitingAudibleEcho || starting?.silent == true) return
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

    private val length: Long? get() = (queue.current?.durationMs
        ?: queue.appItem?.takeIf { it.mediaId == queue.current?.uri }?.mediaMetadata?.durationMs)?.takeIf { it > 0 }

    /** The place heard now, inside the song: nobody says when a repeated song starts over. */
    private fun heardAt(): Long {
        val at = position?.let(::positionNow) ?: return 0L
        val length = length ?: return at
        return if (at < length) at else if ((repeat == "track" || deviceLoops) && position?.moving == true) at % length else length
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

    /** An item as it leaves here. In an edited list it doesn't say it is its context in order, or the queue
     * saved and librespot would play that context again, with what was taken out. The list keeps its own.
     * Nor in a list going row by row: that context lacks the song, and would start another one again. */
    private fun given(item: MediaItem): MediaItem {
        if (!queue.edited && !rowsAlone || item.mediaMetadata.extras?.getBoolean(APP_CONTEXT_ORDERED_EXTRA) != true) return item
        return given.getOrPut(item) {
            withExtras(item, android.os.Bundle().apply { putBoolean(APP_CONTEXT_ORDERED_EXTRA, false) })
        }
    }
    private val given = java.util.IdentityHashMap<MediaItem, MediaItem>()

    override fun getState(): State {
        val shown = queue.shown()
        if (!queue.edited && !rowsAlone) given.clear()
        val playlist = shown.app?.mapIndexed { i, item -> appItemData(i, given(item)) }
            ?: shown.soloist.mapIndexed { i, entity -> itemData(i, entity) }
        val builder = State.Builder()
            .setAvailableCommands(when {
                !engine.status.value.reconnecting -> COMMANDS
                else -> CHOICE_COMMANDS
            })
            .setPlayWhenReady(queue.playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(
                when {
                    playlist.isEmpty() || shown.index < 0 -> Player.STATE_IDLE
                    queue.status == "buffering" || queue.playWhenReady &&
                        (starting?.request?.paused == false || failed || starved || waitingForNetwork) -> Player.STATE_BUFFERING
                    else -> Player.STATE_READY
                },
            )
            .setShuffleModeEnabled(shuffleWhenBack?.first ?: shuffle)
            .setRepeatMode(
                repeatWhenBack ?: when (repeat) {
                    "track" -> Player.REPEAT_MODE_ONE
                    "context" -> Player.REPEAT_MODE_ALL
                    else -> Player.REPEAT_MODE_OFF
                },
            )
            .setPlaylist(withStatus(playlist, shown.index))
        if (shown.index >= 0 && playlist.isNotEmpty()) {
            builder.setCurrentMediaItemIndex(shown.index.coerceAtMost(playlist.lastIndex))
                .setContentPositionMs(::heardAt)
        }
        return builder.build()
    }

    /** What the locked phone says while no music comes, before the title: as LibrespotPlayer.statusLine, which says why there. */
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
                // Whoever draws the short description of the session (a car, the system's controls) takes the line under
                // the title from here once there is a display title, and lost the artist (A2-14).
                .setSubtitle(song.subtitle ?: song.artist).build()).build()
        }
    }

    /** The app's own item, as it asked for it: its context and artists go with it (the queue saved, the screens). */
    private fun appItemData(index: Int, item: MediaItem): MediaItemData =
        MediaItemData.Builder("$index ${item.mediaId}")
            .setMediaItem(item)
            .setDurationUs((item.mediaMetadata.durationMs ?: engine.named(item.mediaId)?.durationMs)?.let { it * 1000 } ?: C.TIME_UNSET)
            .build()

    private fun itemData(index: Int, entity: SoloistEntity): MediaItemData {
        val known = songs[entity.uri]
        val length = entity.durationMs ?: known?.mediaMetadata?.durationMs ?: engine.named(entity.uri)?.durationMs
        val metadata = (known?.mediaMetadata?.buildUpon() ?: MediaMetadata.Builder()
            .setTitle(entity.name)
            .setArtist(entity.artists.joinToString(", ").ifEmpty { null })
            .setAlbumTitle(entity.album)
            .setArtworkUri(entity.coverUrl?.let(Uri::parse))
            .setExtras(links(entity)))
            .setDurationMs(length?.takeIf { it > 0 })
            .apply {
                // Smart Shuffle's recommendations, marked for the queue (S7).
                if (queue.isRecommended(entity.uri)) setExtras(
                    android.os.Bundle(known?.mediaMetadata?.extras ?: links(entity) ?: android.os.Bundle.EMPTY)
                        .apply { putBoolean(RECOMMENDED_EXTRA, true) })
            }
            .build()
        val item = (known?.buildUpon() ?: MediaItem.Builder().setMediaId(entity.uri)).setMediaMetadata(metadata).build()
        return MediaItemData.Builder("$index ${entity.uri}")
            .setMediaItem(item)
            .setDurationUs(length?.let { it * 1000 } ?: C.TIME_UNSET)
            .build()
    }

    /** The artists and the record as the app's own items carry them (:core's MediaExtras), when Soloist says them. */
    private fun links(entity: SoloistEntity): android.os.Bundle? {
        val artists = entity.artists.zip(entity.artistUris).filter { it.second?.startsWith("spotify:artist:") == true }
        val album = entity.albumUri?.takeIf { it.startsWith("spotify:album:") }
        if (artists.isEmpty() && album == null) return null
        return android.os.Bundle().apply {
            album?.let { putString("dev.lelonio.square.ALBUM_URI", it) }
            if (artists.isEmpty()) return@apply
            putString("dev.lelonio.square.ARTIST_MEDIA_ID", entity.uri)
            putString("dev.lelonio.square.ARTIST_URI", artists.first().second)
            putStringArrayList("dev.lelonio.square.ARTIST_NAMES", ArrayList(artists.map { it.first }))
            putStringArrayList("dev.lelonio.square.ARTIST_URIS", ArrayList(artists.map { it.second }))
        }
    }

    /** Stage a known local queue without sending play or changing options on the account.
     * [original]: for each of [items], when they are shuffled, its place in the list they come from. */
    fun stageHandover(items: List<MediaItem>, index: Int, positionMs: Long,
        contextUri: String?, shuffled: Boolean, repeatMode: Int, original: List<Int>? = null) {
        clearSelection()
        rowsAlone = false
        handoverWaitsForPlay = true
        handoverOrder = true
        lastTransport = false
        shuffle = shuffled
        requestedRepeat = repeatMode
        smart = false
        repeat = repeatName(repeatMode)
        position = still(positionMs)
        queue.stageHandover(items.map { if (isManual(it)) occurrence(it) else it }, index, positionMs, contextUri, repeatMode,
            original.takeIf { shuffled })
        invalidateState()
    }

    /** The list as it was before the shuffle, with each shown song's place in it: what is
     * saved, so that shuffle can be turned off after a restart or on librespot as well. */
    fun originalOrder(): Pair<List<MediaItem>, List<Int>>? =
        queue.takeIf { it.shownInApp && shuffle }?.originalOrder()?.let { (items, order) -> items.map(::given) to order }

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
        waitedBefore = !manual && (starved || waitingForNetwork || waitedBefore)
        starved = false
        stop = null
        lastStep = null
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
        // A list held for the next Play has nothing to pause, but a Soloist that may go on by itself does ([left]).
        val goesOn = left != null && pause.isEmpty()
        if ((pause.isNotEmpty() || goesOn) && !awaitingPause) {
            awaitingPause = true
            engine.requestFocusPause()
            commands.trySend { engine.flushFocusPause() }
            if (goesOn) send(SoloistCommand.Socket(SoloistMessages.getState()))
        }
        if (manual) focus?.abandon()
    }

    fun pauseForFocusLoss() {
        pauseLocally(manual = false)
        invalidateState()
    }

    fun resumeAfterFocusLoss() {
        val uri = queue.current?.uri ?: currentMediaItem?.mediaId ?: run { focus?.abandon(); return }
        // Nothing was in memory before the call, and the network may have come back during it: the wait takes it from
        // here, asks the account, and has the song played as a Play pressed here would (A2-7).
        if (waitedBefore || startedOver) {
            waitedBefore = false
            waitInstead(blockedAt?.takeIf { it.uri == uri }?.at)
            return
        }
        beginResume(uri, blockedAt?.takeIf { it.uri == uri }?.at, manual = false)
        invalidateState()
    }

    /**
     * The socket write only queues bytes. Keep the grant silent through
     * reconnects until Soloist confirms the track, playback and seek.
     *
     * With no network too: Soloist is on this phone, answers in a moment, and
     * may have minutes of the song in memory (A2-1, 22/12). What it cannot take
     * up again in [OFFLINE_RESUME_MS] is not there, and is waited for.
     */
    private fun beginResume(uri: String, at: Long?, manual: Boolean) {
        val timeout = if (manual) MANUAL_RESUME_MS else RESUME_MS
        val wanted = Resume(uri, at, SystemClock.elapsedRealtime() + timeout, manual)
        writesBeforePlay = audio?.audioWriteRevision
        resume = wanted
        awaitingPause = false
        engine.cancelPendingPause()
        if (manual) queue.setPlayWhenReady(true)
        val since = SystemClock.elapsedRealtime()
        main.launch {
            while (resume === wanted && resumePending) {
                if (!networkPresent() && SystemClock.elapsedRealtime() - since >= OFFLINE_RESUME_MS) return@launch waitInstead(at)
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

    /**
     * Music asked back with no network to bring it, and none in memory: the
     * call or the alarm is over, or somebody pressed play in the gap (A-2,
     * 22/12). The deadlines of a resume are of a Soloist that does not answer,
     * and its «idle» of a song it cannot have now: neither says that nobody
     * wants the music. It is the wait of [starved] from here on, with no
     * deadline here, and ends as that.
     */
    private fun waitInstead(at: Long?) {
        engine.queueNote("asked to resume with no network, waiting for it")
        resume = null
        awaitingPause = false
        engine.cancelPendingPause()
        blockedAt = null
        position = at?.let(::still) ?: position?.let { held(it, moving = false) }
        lastTransport = true
        queue.wish(true)
        starved = true
        invalidateState()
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
        if (!canResumeHere() || !engine.mayBeHeard() || !resumePending) return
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
            // It has let the song go, and a Play for it has to go through the account. After a call too: with music in
            // memory before it nobody was waiting, and the network that came during it does not give the song up (D-2).
            if (!networkPresent() || !wanted.manual && state.item?.uri == wanted.uri) return waitInstead(wanted.at)
            if (wanted.manual) {
                // A manual Play on an idle/restarted renderer is a new Play.
                // Do not seek on what could be a different song.
                resume = null
                blockedAt = null
                val at = wanted.at ?: 0L
                if (!queue.restage(at)) {
                    // A transfer has no app list. Retain the actual received
                    // window and its occurrence, including the requested seek.
                    val (items, row) = windowFrom(queue.shown().index)
                    if (row !in items.indices) return abandonResume()
                    queue.updateUsers(emptyList())
                    queue.stageHandover(items, row, at, contextOf(items).takeUnless { shuffle || smart }, requestedRepeat)
                    handoverOrder = shuffle || smart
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
            if (ticket != engine.controlTicket() || !engine.mayBeHeard()) return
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
                    ticket == engine.controlTicket() && engine.mayBeHeard() &&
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


    private fun playSelection(ticket: Long?) {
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
        // Null while the channel is down: the wish is kept, and carried out once it is back (R-7).
        val ticket = engine.controlTicket()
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
        stop = null // whoever's it was, this Play is after it
        waitedBefore = false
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
        // The song a gap was waiting for is waited for again: Soloist has never had it, and a Play for it goes
        // through the account, which nobody can reach.
        if (left != null && queue.hasPending && !networkPresent()) {
            waitInstead(null)
            return Futures.immediateVoidFuture()
        }
        val seek = blockedAt?.takeIf { it.uri == queue.current?.uri && !queue.hasPending }
        if (seek != null) {
            beginResume(seek.uri, seek.at, manual = true)
            return Futures.immediateVoidFuture()
        }
        val here = queue.current?.uri
        if (ticket == null && here != null && starting == null && !queue.hasPending) {
            beginResume(here, null, manual = true)
            return Futures.immediateVoidFuture()
        }
        playSelection(ticket)
        return Futures.immediateVoidFuture()
    }

    private fun returnToDownload(at: Long, play: Boolean) {
        clearSelection()
        handBack("using download", requestedAt = at, play = play, item = queue.appItem)
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val ticket = engine.controlTicket()
        val here = queue.shown().index
        val target = if (mediaItemIndex == C.INDEX_UNSET) null else mediaItemIndex
        // Another song is a choice, and is kept (R-7), in a list that came from a PC too: that list is the app's from
        // there on. A place in this one needs the channel, and is asked for when it is back (A-14).
        if (ticket == null && (target == null || target == here)) {
            val uri = queue.current?.uri ?: return Futures.immediateVoidFuture()
            val at = if (positionMs == C.TIME_UNSET) 0L else positionMs.coerceAtLeast(0)
            seekWhenBack = { if (queue.current?.uri == uri) handleSeek(C.INDEX_UNSET, at, seekCommand) }
            return Futures.immediateVoidFuture()
        }
        // Another song while the music is on its way back, after a Play or a call: it comes back with that one (D-5).
        val resuming = target != null && target != here && resume?.let {
            if (it.manual) playbackRequested else resumePending && !runCatching { musicElsewhere() }.getOrDefault(true)
        } == true
        if (resuming) {
            resume = null
            lastTransport = true
            queue.wish(true)
        } else if (resume != null) abandonResume()
        blockedAt = null
        // Decide before sending a skip. For an app list let the queue consume
        // manual rows and preserve its shuffle order exactly as for a Play.
        if (target != null && target != here && queue.shown().uri(target) { it.mediaId }?.let(preferDownload) == true) {
            val play = playbackRequested
            val at = positionMs.coerceAtLeast(0)
            if (queue.shownInApp) {
                queue.seek(target, at, allowSkip = false)
            } else {
                val items = windowItems()
                queue.updateUsers(emptyList())
                queue.setItems(items, target, at, contextOf(items))
            }
            returnToDownload(at, play)
            return Futures.immediateVoidFuture()
        }
        // With no step to ask of Soloist, its rows are the list from here on: sent as bare songs, only the first was left.
        if (target != null && here >= 0 && !queue.shownInApp &&
            (ticket == null || target !in here - 1..here + 1 || target != here && (positionMs > 0 || resuming || starting != null))
        ) {
            takeWindow(target, positionMs, ticket)
            return Futures.immediateVoidFuture()
        }
        // A relative skip goes where the device's queue says: only once that
        // is known to be the list's next song.
        val safe = ticket != null && !resuming && starting == null && (!queue.shownInApp || verified && !unsettled && target == queue.nextIndex)
        val held = queue.appItem.takeIf { queue.hasPending }
        val commands = queue.seek(target, if (positionMs == C.TIME_UNSET) 0L else positionMs, safe)
        // One queued by hand, in front of a list held for the next Play and stepped over: Soloist may still have it.
        if (held != null && isManual(held) && queue.appItem !== held) forget(held)
        send(commands, ticket)
        val at = if (positionMs == C.TIME_UNSET) 0L else positionMs.coerceAtLeast(0)
        // A step inside Soloist's queue. The song asked for is the one to go
        // back with, even if Soloist never says it got there.
        if (target != null && target != here && starting == null && commands.isNotEmpty() && playbackRequested) {
            val shown = queue.shown()
            val app = shown.app
            // A second step before the first is answered goes one further, in a list that came from a PC too (D-8).
            val row = if (target == (if (app != null) queue.nextIndex else here + 1)) target + steps.size else target - steps.size
            val to = if (app != null && queue.cycles) row.mod(app.size) else row
            lastStep = shown.uri(to) { it.mediaId }?.let { steps.addLast(it); Step(to, it) }
            steppedAt = SystemClock.elapsedRealtime()
            watchAudio(at, app?.getOrNull(target))
        }
        if (target == null || target == here) {
            // Not heard yet: if it never is, librespot takes it from here.
            if (selection != null || audioWatch?.isActive == true) askedAt = at
            starting?.let { it.request = it.request.copy(positionMs = at) }
            position = place(SoloistPosition(at, System.currentTimeMillis(), if (position?.moving == true) 1.0 else 0.0))
            watchEnd()
        } else {
            position = still(at)
        }
        return Futures.immediateVoidFuture()
    }

    /** Soloist's own window as a list of the app's that goes from its [row], and where that row is in it. */
    private fun windowFrom(row: Int): Pair<List<MediaItem>, Int> {
        val here = queue.shown().index
        val window = windowItems()
        val chosen = window.getOrNull(row)
        // The songs queued by hand are rows of its queue, and go on from there: the one chosen is played, and does not
        // come as well, and the others come next, as in a list of the app's.
        val users = window.filterIndexed { i, item ->
            i > here && isManual(item) && (item === chosen || !isGone(item.mediaId, queue.rowUid(i)))
        }
        users.forEach { item ->
            queue.rowUid(window.indexOfFirst { it === item })?.let { marks[item] = ManualRow(it, item.mediaId, ManualRow.State.SEEN) }
        }
        // Shuffled on a PC, the songs already heard there are to come again: they are in this list once.
        val again = if (shuffle) window.drop(here + 1).mapTo(HashSet()) { it.mediaId } else emptySet()
        val rows = window.filterIndexed { i, item -> item === chosen || !isManual(item) && (i >= here || item.mediaId !in again) }
        val target = rows.indexOfFirst { it === chosen }
        return rows.take(target + 1) + users.filter { it !== chosen } + rows.drop(target + 1) to target
    }

    /** A row of Soloist's own window: that queue becomes the list here, and goes from there. */
    private fun takeWindow(row: Int, positionMs: Long, ticket: Long?) {
        val play = playbackRequested
        val (items, target) = windowFrom(row)
        val at = if (positionMs == C.TIME_UNSET) 0L else positionMs.coerceAtLeast(0)
        clearSelection()
        rowsAlone = false
        queue.updateUsers(emptyList())
        // The context only for one of its own rows, and read from those alone: Spotify's choices after them have none.
        fun inContext(item: MediaItem) = item.mediaMetadata.extras?.getString(APP_CONTEXT_EXTRA) != null
        val context = items.getOrNull(target)?.takeIf(::inContext)?.let { contextOf(items.filter { inContext(it) || isManual(it) }) }
        val commands = queue.setItems(items, target, at, context)
        position = still(at)
        if (commands.isEmpty() && play) playSelection(ticket) else send(commands, ticket)
    }

    /**
     * Soloist's own window as items of the app's, with where they come from.
     *
     * Only the rows of the context are the context's, in its order. Spotify's own choices after it (autoplay, Smart
     * Shuffle's) are not: given the context too, a tap on one of them asked Soloist for the context from that song,
     * which the context does not have, and it started over from its first.
     */
    private fun windowItems(): List<MediaItem> {
        val context = queue.soloistContextUri?.takeIf { uri -> PLAYABLE.any { it in uri } }
        val extras = android.os.Bundle().apply {
            context?.let {
                putString(APP_CONTEXT_EXTRA, it)
                putBoolean(APP_CONTEXT_ORDERED_EXTRA, true)
            }
        }
        return queue.window().map { (song, source) -> itemData(0, song).mediaItem.let { item ->
            when {
                source == "queue" -> manualItem(item)
                // By what Soloist said of the song, not of the row: once played a row has no source left, and Smart
                // Shuffle may mark a recommendation in its metadata only.
                source == "autoplay" || source?.contains(SoloistContexts.RECOMMENDED) == true ||
                    queue.chosenBySpotify(song.uri) || queue.isRecommended(song.uri) -> item
                else -> withExtras(item, extras)
            }
        } }
    }

    override fun handleSetMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        val ticket = engine.controlTicket() // null while the channel is down: see send
        if (resume != null) abandonResume()
        blockedAt = null
        handoverWaitsForPlay = false
        handoverOrder = false
        rowsAlone = false
        clearSelection()
        val index = if (startIndex == C.INDEX_UNSET) 0 else startIndex
        val positionMs = if (startPositionMs == C.TIME_UNSET) 0L else startPositionMs
        val context = contextOf(mediaItems)
        position = still(positionMs.coerceAtLeast(0))
        val commands = queue.setItems(mediaItems.map { if (isManual(it)) occurrence(it) else it }, index, positionMs, context)
        if (inheritedUsers.isNotEmpty() && queue.userRows().isEmpty()) queue.updateUsers(inheritedUsers)
        inheritedUsers = emptyList()
        send(commands, ticket)
        return Futures.immediateVoidFuture()
    }

    /** Soloist can be told something now: its channel is up. */
    val reachable: Boolean get() = engine.controlTicket() != null

    /** Told how many of the songs being added were taken; see [enqueue]. */
    private var counting: Added? = null

    private class Added(val told: SettableFuture<Int>) {
        /** Past this whoever asked has been told that the rest did not go: it must not go later. */
        val by = SystemClock.elapsedRealtime() + ADD_ANSWER_MS
        val open get() = SystemClock.elapsedRealtime() < by
    }

    /**
     * Adds [mediaItems] and says how many were taken: at once when the list is the app's, and otherwise as many
     * as Soloist's channel was given. The rows are no proof: of its own list Soloist tells the first ten, and an
     * album of fourteen that had all gone was called a failure (CB-3).
     */
    fun enqueue(mediaItems: List<MediaItem>, index: Int = mediaItemCount): ListenableFuture<Int> {
        val added = Added(SettableFuture.create())
        counting = added
        try {
            addMediaItems(index, mediaItems)
        } finally {
            // The command was not available: none was taken.
            if (counting === added) added.told.set(0)
            counting = null
        }
        return added.told
    }

    override fun handleAddMediaItems(index: Int, mediaItems: MutableList<MediaItem>): ListenableFuture<*> {
        val ticket = engine.controlTicket()
        val count = counting
        counting = null
        if (ticket == null && !queue.shownInApp) {
            // Soloist's own list shows a song added when Soloist says so. Whoever adds one is told that it was
            // not after EDIT_WAIT_MS, and adds it again: past that this one is let go, or it was there twice (A-10).
            val songs = mediaItems.toMutableList()
            val by = SystemClock.elapsedRealtime() + EDIT_WAIT_MS
            whenBack += {
                if (engine.controlTicket() != null && SystemClock.elapsedRealtime() < by) {
                    counting = count
                    handleAddMediaItems(index, songs)
                } else count?.told?.set(0)
                invalidateState()
            }
            return Futures.immediateVoidFuture()
        }
        val before = queue.Kept()
        val songs = mediaItems.map { occurrence(manualItem(it)) }.onEach(::comesBack)
        val edits = queue.add(index, songs)
        if (ticket != null) edited(before, edits, ticket, added = songs, count = count)
        else {
            // The list is the app's: the song is in it at once, and goes wherever the list goes, to librespot too.
            // Soloist is given it when the channel is back. A check knows only of the songs there were when it began:
            // another follows.
            count?.told?.set(songs.size)
            changed = true
            plan = null
            giveWhenBack()
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleRemoveMediaItems(fromIndex: Int, toIndex: Int): ListenableFuture<*> {
        val ticket = engine.controlTicket() ?: return Futures.immediateVoidFuture()
        val before = queue.Kept()
        val coming = upcoming(fromIndex, toIndex)
        edited(before, queue.remove(fromIndex, toIndex), ticket, moved = coming, removed = coming.filter(::isManual))
        return Futures.immediateVoidFuture()
    }

    override fun handleMoveMediaItems(fromIndex: Int, toIndex: Int, newIndex: Int): ListenableFuture<*> {
        val ticket = engine.controlTicket() ?: return Futures.immediateVoidFuture()
        val before = queue.Kept()
        val coming = upcoming(fromIndex, toIndex)
        val edits = queue.move(fromIndex, toIndex, newIndex)
        // Among the songs queued by hand a song is one of them, among the list's one of the list's.
        val (byHand, byList) = queue.settleNature(newIndex, toIndex - fromIndex, ::manualItem, ::listItem)
        if (playedContext != null && (byHand.isNotEmpty() || byList.isNotEmpty())) {
            // A context keeps its own songs: one can't be made a queued song, nor the other way round.
            queue.restore(before)
            invalidateState()
            return Futures.immediateVoidFuture()
        }
        byHand.forEach(::isNew)
        byList.forEach(::forget)
        if (byHand.isNotEmpty() || byList.isNotEmpty() || coming.any(::isManual)) reordered = true
        // Put back among the songs already heard, it comes no more.
        val left = queue.userRows()
        coming.filter { item -> isManual(item) && byList.none { it === item } && left.none { it === item } }.forEach(::forget)
        edited(before, edits, ticket, moved = coming, remade = byHand.isNotEmpty() || byList.isNotEmpty())
        return Futures.immediateVoidFuture()
    }

    /** The songs still to come among these rows of the app's list. */
    private fun upcoming(from: Int, to: Int) =
        queue.shown().app.orEmpty().take(to).drop(maxOf(from, queue.appIndex + 1))

    private fun edited(before: SoloistQueue<MediaItem>.Kept, edits: List<SoloistCommand>, ticket: Long,
                       moved: List<MediaItem> = emptyList(), added: List<MediaItem> = emptyList(),
                       removed: List<MediaItem> = emptyList(), remade: Boolean = false, count: Added? = null) {
        // Whatever the moment: the next check tells the device.
        removed.forEach(::forget)
        if (queue.shown().size == 0) {
            count?.told?.set(0)
            clearSelection()
            return
        }
        if (!queue.shownInApp) {
            if (count == null) return send(edits, ticket)
            val generation = playGeneration
            commands.trySend {
                count.told.set(edits.takeWhile { count.open && playGeneration == generation &&
                    runCatching { run(it, ticket) }.getOrDefault(false) }.size)
            }
            return
        }
        // From here the list is the app's, and holds them already; only a real context can still refuse, below.
        fun held() { count?.told?.set(added.size) }
        // Held until play, or on its way: the whole list, or the first check, carries it.
        if (edits.any { it is SoloistCommand.Play }) {
            held()
            return send(edits, ticket)
        }
        starting?.let { start ->
            start.queueChanged = true
            if (start.item != null && queue.appItem !== start.item &&
                queue.shown().app?.none { it === start.item } == true) {
                // A successor never inherits the removed occurrence's seek.
                start.removed = true
                start.request = start.request.copy(positionMs = 0L)
                askedAt = null
                position = still(0L)
            }
        }
        if (queue.hasPending || starting != null) return held()
        verified = false
        changed = true
        // The check under way knows nothing of this edit, and would put the queue back as it was: another follows. Of
        // an edit that does not go through nothing comes of it: what Soloist had said is to come still is.
        val awaited = plan?.window
        plan = null
        if (managed || remade || removed.isNotEmpty() || unsettled && added.isNotEmpty()) {
            unsettled = true
            held()
            check()
            return
        }
        // A real context keeps its own queue: the songs added go after those
        // already queued with Soloist's own command, which works on the phone,
        // and the others are edited in the queue it published. What can't be
        // sent isn't shown either.
        // One added before these and not there yet, as with the channel down, comes first: the check gives them all.
        if (added.isNotEmpty() && queue.userRows().any { item ->
                added.none { it === item } && mark(item).let { it.state <= ManualRow.State.NEW && it.uid !in handed }
            }) {
            held()
            return check()
        }
        val rows = added.ifEmpty { moved }
        val uids = added.map { mark(it).uid }
        val generation = listGeneration
        fun undo(unsent: List<MediaItem>) {
            if (listGeneration != generation) return
            engine.queueNote("edit not sent, list restored")
            if (added.isEmpty()) queue.undo(before, unsent) else queue.withdraw(unsent)
            invalidateState()
        }
        fun follow(window: List<String>? = null) {
            if (listGeneration == generation && starting == null && plays) check(window)
        }
        if (edits.size < rows.size) {
            // Soloist has not said its rows yet, and all these were queued by hand: the check puts them in their order.
            if (reordered && rows.all(::isManual)) return check()
            count?.told?.set(0)
            undo(rows)
            return follow(awaited)
        }
        commands.trySend {
            // Not of the list that plays now: its own first check carries the songs added.
            if (listGeneration != generation) {
                main.launch { count?.told?.set(rows.count { row -> queue.holdsItems().any { it === row } }) }
                return@trySend
            }
            var sent = 0
            val over = if (added.isEmpty()) null else QueueSnapshot.read(sender.queueForEdit(), engine.status.value.deviceId)
            // A check begun meanwhile may have given it first.
            while (sent < edits.size && (uids.getOrNull(sent)?.let(handed::containsKey) == true ||
                    count?.open != false && runCatching { run(edits[sent], ticket) }.getOrDefault(false).also { done ->
                        if (done) uids.getOrNull(sent)?.let { handed[it] = Handed(SystemClock.elapsedRealtime(), over = over) }
                    })) sent++
            main.launch {
                // Past its time whoever added them has been told that the rest did not go.
                val kept = sent == edits.size || added.isNotEmpty() && count?.open != false
                count?.told?.set(if (kept) added.size else sent)
                when {
                    sent == edits.size -> follow()
                    // Added as the channel fell, or Soloist with it: as if it had been down already. Moved among those
                    // queued, too, but not where Soloist is there and does not take it.
                    kept || reordered && rows.all(::isManual) && ticket != engine.controlTicket() ->
                        if (ticket != engine.controlTicket() && engine.controlTicket() != null) follow() else giveWhenBack()
                    else -> {
                        undo(rows.drop(sent))
                        follow(awaited.takeIf { sent == 0 })
                    }
                }
            }
        }
    }

    /** The songs added to a list of the app's with the channel down go to Soloist when it is back, together and in
     * their order. A list chosen meanwhile has them, and its own first check. */
    private fun giveWhenBack() {
        whenBack += {
            if (starting == null && !queue.hasPending && plays) {
                verified = false
                check()
            }
            invalidateState()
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
        listGeneration++
        // Another choice, or the end of this one: what comes next is no song that followed by itself (A-17), and a
        // place asked for in the song before is not one in this.
        changedByItself = false
        seekWhenBack = null
        failed = false
        starved = false
        stop = null
        left = null
        lastStep = null
        waitedBefore = false
        startedOver = false
        plan = null
        managed = false
        playedContext = null
        saidContext = null
        unsettled = false
        verified = false
        ordered = false
        deviceShuffle = null
        askedAt = null
        if (steps.isNotEmpty()) stepped = steps.toSet()
        steps.clear()
        doubt = null
        loopsAfter = false
        asked.retainAll(songs.keys)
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
        val (on, smartOn) = shuffleWhenBack ?: (shuffle to smart)
        val (nextShuffle, nextSmart) = SoloistContexts.cycle(on, smartOn, offered)
        applyShuffle(nextShuffle, nextSmart)
        invalidateState()
    }

    private fun applyShuffle(nextShuffle: Boolean, nextSmart: Boolean) {
        val changes = nextShuffle != shuffle || nextSmart != smart
        // A list of the app's is shuffled here: for the device it is one song, with others queued. With no channel
        // too: the device is told when it is back.
        if (managed || playedContext == null && queue.appItem != null && queue.contextUri.let(SoloistContexts::spotifyContext) == null && !queue.theirs) {
            if (changes) starting?.queueChanged = true
            shuffleWhenBack = null
            return shuffleHere(nextShuffle)
        }
        val ticket = engine.controlTicket() ?: run {
            shuffleWhenBack = nextShuffle to nextSmart
            return
        }
        if (changes) starting?.queueChanged = true
        val wasSmart = smart
        if (nextShuffle) queue.rememberOrder() else queue.forgetOrder()
        shuffleWord.ask(nextShuffle)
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
        checkSoon()
    }

    /** A list of the app's, shuffled from the song playing on or put back as it was. With nothing
     * to put back (a list that came here shuffled), the order stays and the shuffle goes off. */
    private fun shuffleHere(on: Boolean) {
        if (on != shuffle || on != queue.shuffled) {
            // With no order to put back (the list came here shuffled) it stays as it is, and the shuffle goes off all
            // the same: a button that cannot be turned off is worse than an order that does not change.
            if (!on) queue.shuffle(false)
            if (on && !queue.shuffled) queue.shuffle(true, steps)
        }
        handoverOrder = false
        shuffle = on
        smart = false
        SoloistShuffle.wanted = false
        SoloistShuffle.smart.value = false
        // Waiting for play, or on its way: the check that follows sends the songs in the new order.
        if (queue.hasPending || !managed) return invalidateState()
        changed = true
        verified = false
        if (engine.controlTicket() == null) whenBack += { if (starting == null && managed) check() }
        else if (starting == null) check()
        invalidateState()
    }

    /** Another order is on its way, and no word of Soloist's has to say when it is there. */
    private fun checkSoon() {
        val context = !managed && playedContext != null
        if (!context && queue.shownInApp) return
        if (context) {
            verified = false
            ordered = false
            plan = null
        }
        val generation = listGeneration
        main.launch {
            delay(ORDER_MS)
            if (listGeneration != generation || starting != null) return@launch
            // Soloist says nothing of its queue when the order changes: its window is asked for, the one
            // on screen (somebody else's list) or the one the edits of a context go by (the uids around).
            send(SoloistCommand.Socket(SoloistMessages.getQueue()))
            if (context && plays) check()
        }
    }

    /**
     * What librespot takes back if Soloist lets go now: the app's list with its
     * context, on the song and at the place heard (S7 review, point 5), even
     * while Smart Shuffle shows Soloist's own queue. Somebody else's choice
     * goes on with librespot as well. Main thread.
     */
    fun handover(): SoloistQueue.Handover<MediaItem>? {
        val index = queue.shown().index
        if (!queue.theirs || index < 0) return queue.handover(heardAt())?.let { it.copy(items = it.items.map(::given)) }
        // Spotify's own choices after the end of their list are no songs of it, even once played (no source left then).
        val spotify = queue.window().map { (song, source) -> source == "autoplay" || queue.chosenBySpotify(song.uri) }
        val items = windowItems().filterIndexed { i, _ -> i == index || !spotify[i] }
        return SoloistQueue.Handover(items, index - spotify.take(index).count { it }, heardAt(), contextOf(items))
    }

    /** Whether the queue shown is Soloist's own (Smart Shuffle), not the app's list. */
    val showsSoloistQueue: Boolean get() = queue.shown().app == null

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
        val ticket = engine.controlTicket() ?: run {
            repeatWhenBack = repeatMode
            return Futures.immediateVoidFuture()
        }
        requestedRepeat = repeatMode
        starting?.let { start ->
            val old = start.request
            start.request = old.copy(repeatMode = repeatMode, orderedRepeat = old.orderedRepeat?.let { repeatMode })
        }
        loopsAfter = false
        val name = repeatName(repeatMode)
        if (!queue.updateStagedRepeat(repeatMode)) {
            // For a list of the app's the device repeats only a song: see syncLoop.
            deviceLoops = managed && givenAlone && name == "context"
            val told = if (managed && name == "context" && !deviceLoops) "off" else name
            send(SoloistMessages.setRepeat(told).map { SoloistCommand.Socket(it) }, ticket)
        }
        cycle(name)
        return Futures.immediateVoidFuture()
    }

    private fun repeatMode(name: String): Int = when (name) {
        "track" -> Player.REPEAT_MODE_ONE
        "context" -> Player.REPEAT_MODE_ALL
        else -> Player.REPEAT_MODE_OFF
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

        /** How long the songs of an [enqueue] have to leave: whoever asked is waiting to say how it went. */
        const val ADD_ANSWER_MS = 5_000L

        private const val APP_CONTEXT_LABEL_EXTRA = "dev.lelonio.square.CONTEXT_LABEL"

        /** How many songs the catalogue's word is kept of. */
        private const val SONGS = 500

        /** In a queue item's metadata: Smart Shuffle recommended it (S7). */
        const val RECOMMENDED_EXTRA = SoloistContexts.RECOMMENDED_EXTRA

        /** Soloist plays untouched: no speed, pitch, reverb, karaoke or crossfade of Fluidify's. */
        const val EFFECTS_OFF = true

        private const val NO_CHANNEL = -1L

        /** How long a song chosen while the channel is down waits for it, before librespot plays it. */
        private const val CHANNEL_WAIT_MS = 8_000L

        /** What Soloist says when it is not playing. */
        private val STOPPED = setOf("paused", "idle")

        /** How long a song may take to be heard, from the Play or the step that asked for it. */
        private const val AUDIO_WAIT_S = 30

        private const val END_GRACE_MS = 1_500L

        /** What Soloist says of a Play it cannot carry out. */
        private val PLAY_ERRORS = listOf("playback_error", "failed to parse playlist link", "rejecting play request")
        private const val REFUSAL_MS = 2_000L

        /** This close to its end, a song that gives way to the next one has ended. */
        private const val END_NEAR_MS = 5_000L

        /** A silence this long before a stop leaves no doubt about whose it is. */
        private const val SILENT_FOR_LONG_MS = 5_000L

        /** Music this long after a step is still of the song before; any later, the step was not taken. */
        private const val STEP_HEARD_MS = 3_000L

        /** This near its end a song has been heard, when nothing follows it. */
        private const val GAP_END_MS = 2_000L

        /** How long Soloist has to take a song up again from its memory, with no network. */
        private const val OFFLINE_RESUME_MS = 2_000L

        /** No music for this long before a stop: it is the silence that stopped it, not somebody (A-3). */
        private const val QUIET_MS = 800L

        /** How long a song added to Soloist's own list is waited for by whoever adds it (i06ObserveQueueAddition), less a little. */
        private const val EDIT_WAIT_MS = 4_500L

        /** A check of the queue lasts this long at most, and this many equal pictures make an order. */
        private const val CHECK_S = 20
        private const val STABLE = 3
        /** A song starts again this close to the Play, or it is the old one going on. */
        private const val RESTART_MS = 300L
        /** Another song still in front after this long is what the Play started; the one before, after longer. */
        private const val OTHER_MS = 1_000L
        private const val OLD_MS = 3_000L
        private const val CLOCK_MS = 100L
        private const val ORDER_MS = 1_500L
        private const val BROADCAST = 10

        /** A step not answered by now is lost. */
        private const val STEP_MS = 10_000L

        /** How long Soloist may take to say whose song it plays. */
        private const val DOUBT_MS = 1_000L
        /** Past this from a Play, another song on Soloist is not a late word. */
        private const val THEIRS_MS = 2_000L

        /** What Soloist can play as a context, of all it may name. */
        private val PLAYABLE = listOf(":playlist:", ":album:", ":artist:", ":collection", ":show:")
        private const val RESUME_MS = 60_000L
        private const val MANUAL_RESUME_MS = 6_000L
        private const val SEEK_TOLERANCE_MS = 1_500L
        private const val SEEK_GRACE_MS = 2_500L
        // Upper bound. The plan reserves room for user additions.
        private const val QUEUE_WINDOW = 80
        private const val PLAY_NEXT = "dev.lelonio.square.PLAY_NEXT"

        /**
         * The app's list played as Spotify's own context only when every item comes from it in
         * its own order (Square 705e9176; S7 review, point 3): Mix, Smart Shuffle. The songs
         * queued by hand among them are no part of it.
         */
        fun contextOf(items: List<MediaItem>): String? =
            items.firstOrNull()?.requestMetadata?.extras?.getString(CONTEXT_EXTRA) ?: SoloistContexts.contextFor(
                items.mapNotNull { item ->
                    val extras = item.mediaMetadata.extras
                    if (extras?.getBoolean(PLAY_NEXT) == true) null
                    else extras?.getString(APP_CONTEXT_EXTRA) to (extras?.getBoolean(APP_CONTEXT_ORDERED_EXTRA) == true)
                },
            )

        // SimpleBasePlayer ignores release() unless the command is advertised.
        // Old players must stop collecting events even when the socket is down.
        private val READ_COMMANDS = Player.Commands.Builder()
            .add(Player.COMMAND_RELEASE)
            .addAll(Player.COMMAND_GET_CURRENT_MEDIA_ITEM, Player.COMMAND_GET_TIMELINE, Player.COMMAND_GET_METADATA)
            .build()

        /**
         * While Soloist's channel is down: play, pause, the choice of a song,
         * shuffle and repeat, kept for when it is back (R-7, 21/12: they were not
         * offered, and Media3 drops in silence a command that is not). The bar is
         * not among them. Taking a song out and moving it cannot be told from
         * adding one here: the app's queue does not ask for them (SoloistFront).
         */
        private val CHOICE_COMMANDS = READ_COMMANDS.buildUpon()
            .addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_PREPARE,
                Player.COMMAND_SEEK_TO_MEDIA_ITEM,
                // The headset's and the notification's own (A-14), which are not the two after them.
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_SET_MEDIA_ITEM,
                Player.COMMAND_CHANGE_MEDIA_ITEMS,
                Player.COMMAND_SET_SHUFFLE_MODE,
                Player.COMMAND_SET_REPEAT_MODE,
            )
            .build()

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
