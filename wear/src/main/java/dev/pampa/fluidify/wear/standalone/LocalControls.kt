package dev.pampa.fluidify.wear.standalone

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.net.ConnectivityManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import dev.lelonio.square.data.Catalog
import dev.lelonio.square.nativecore.NativeBridge
import dev.lelonio.square.playback.toQueueItem
import dev.lelonio.square.ui.EXTRA_ARTIST_URI
import dev.lelonio.square.ui.EXTRA_CONTEXT_LABEL
import dev.lelonio.square.ui.EXTRA_CONTEXT_URI
import dev.pampa.fluidify.wear.link.ArtStore
import dev.pampa.fluidify.wear.link.LinkStatus
import dev.pampa.fluidify.wear.link.ReceivedSnapshot
import dev.pampa.fluidify.wear.playback.ActivePlayback
import dev.pampa.fluidify.wear.playback.NowPlaying
import dev.pampa.fluidify.wear.playback.PlaybackControls
import dev.pampa.fluidify.wear.protocol.ContextInfo
import dev.pampa.fluidify.wear.protocol.DeviceInfo
import dev.pampa.fluidify.wear.protocol.DeviceKind
import dev.pampa.fluidify.wear.protocol.PlaybackSnapshot
import dev.pampa.fluidify.wear.protocol.PlaybackSource
import dev.pampa.fluidify.wear.protocol.QueueEntry
import dev.pampa.fluidify.wear.protocol.QueueWindow
import dev.pampa.fluidify.wear.protocol.RepeatMode
import dev.pampa.fluidify.wear.protocol.SleepInfo
import dev.pampa.fluidify.wear.protocol.TrackInfo
import dev.pampa.fluidify.wear.protocol.artKeyOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.URL

/**
 * The watch's own player, behind the same interface as the phone.
 *
 * A Media3 controller on [WatchPlaybackService], read into the same
 * [PlaybackSnapshot] the phone sends, so the player, the queue and every other
 * screen draw local playback without knowing it is local. The snapshot carries
 * [PlaybackSource.WATCH] and the watch as its device.
 */
class LocalControls(
    private val context: Context,
    private val scope: CoroutineScope,
    private val art: ArtStore,
    /** A kept playlist's tracks from the watch's own disk, for when there is no session to read it. */
    private val offlineTracks: (String) -> List<dev.lelonio.square.data.CatalogTrack> = { emptyList() },
    /**
     * Whether every track of a kept playlist is on the watch's disk. Such a playlist is read from
     * the disk first (see [loadTracks]); it reads files, so it is asked off the main thread.
     */
    private val fullyKept: (String) -> Boolean = { false },
    /** Whether the watch has stopped trying to download a song: it is not one still to come. */
    private val givenUp: (String) -> Boolean = { false },
    /** Where the last thing played here is remembered; see [resumeLast]. */
    private val prefs: StandalonePrefs? = null,
    /** Whether a song is in Liked Songs, asked of the phone; null when it cannot say. */
    private val likedLookup: suspend (String) -> Boolean? = { null },
    /** Binds to the watch's player, starting it. */
    private val bind: (Context) -> ListenableFuture<MediaController> = { app ->
        MediaController.Builder(app, SessionToken(app, ComponentName(app, WatchPlaybackService::class.java)))
            .setConnectionHints(WatchPlaybackService.ownHints()).buildAsync()
    },
    /** Whether the engine has a session with Spotify. Asked off the main thread. */
    private val engineConnected: () -> Boolean = { NativeBridge.isConnected },
    /** Songs read from Spotify's catalogue, which takes the engine. */
    private val catalogue: suspend (List<String>) -> List<dev.lelonio.square.data.CatalogTrack> = Catalog::tracks,
    /** The queue of a player at rest: kept here before it is let go, put back by the next service. */
    private val memory: WatchQueueMemory = WatchQueueMemory(),
    /** What is said of a song waited for; see [rest]. */
    private val wait: WatchWait = WatchWait(),
    /** Runs a change to the account with the engine held where it is; see [WatchEngine.held]. */
    private val held: suspend (() -> Unit) -> Unit = { it() },
    /** Whose player this is: the account the watch itself is signed in as, named as the phone names its own; null for nobody's. */
    val owner: () -> String? = { null },
    /** A song is over by itself, by the engine's word; see [sleep]. */
    private val songEnds: SharedFlow<Unit> = MutableSharedFlow(),
    /** Whether a call holds the music, to give it back at its end; see [rest]. */
    private val heldByACall: () -> Boolean = { false },
    /** What the listener decides, here and elsewhere; see [start]. */
    val decisions: WatchDecisions = WatchDecisions(),
    /** Whether the watch has a network of its own asking, which Android does not count as the active one. */
    private val ownNetwork: () -> Boolean = { false },
) : PlaybackControls {

    /** How the watch appears in its own device row: the same name as in the account's list. */
    private val watchName: String by lazy { WatchName.connectName(context) }

    private val _nowPlaying = MutableStateFlow(NowPlaying(null, LinkStatus.CONNECTED))
    override val nowPlaying: StateFlow<NowPlaying> = _nowPlaying.asStateFlow()

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    override val errors: SharedFlow<String> = _errors.asSharedFlow()

    /** Spotify refused the song waiting to start (C18); see WearApp.onPlaybackRefused. */
    fun playbackRefused(accountWide: Boolean) {
        _errors.tryEmit(dev.pampa.fluidify.wear.playback.ActivePlayback.keyRefusal(accountWide))
    }

    /** The music stopped for want of a song this account may play; see WearApp.onNothingPlayable. */
    fun nothingPlayable() {
        _errors.tryEmit(ActivePlayback.NOTHING_PLAYABLE)
    }

    /** Play went nowhere; see WearApp.onMusicKeptElsewhere. */
    fun musicKeptElsewhere() {
        _errors.tryEmit(ActivePlayback.MUSIC_ELSEWHERE)
    }

    /** A song was waiting for the engine, and there is none to come; see WatchPlaybackService. */
    fun engineDidNotStart(status: EngineStatus) {
        _errors.tryEmit(ActivePlayback.engineError(status))
    }

    private var controller: MediaController? = null
    private var connecting = false

    /** The controller being built, so a disconnect can cancel it; see [connect]. */
    private var building: ListenableFuture<MediaController>? = null

    /**
     * Bumped each time the controller is let go. A controller that finishes building under an older
     * number was asked for before the disconnect, and nobody wants it any more.
     */
    private var generation = 0

    /**
     * Bumped each time the watch stops being the player (the phone took the music back, a sign-out),
     * and not when it only rests. What was asked of it before and is still waiting — for the engine,
     * for a list — has nowhere to go any more, and must not bind the player again; see [stillMine].
     */
    @Volatile private var tenure = 0
    private fun stillMine(asked: Int) = asked == tenure

    private var seq = 0L
    private var sleepJob: Job? = null
    private var sleepInfo: SleepInfo? = null
    private val pending = mutableListOf<(MediaController) -> Unit>()

    /** Songs waiting for the player to take them; see [addToQueue]. */
    private val placing = mutableSetOf<CompletableDeferred<Boolean>>()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publish(player)

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            silentSince = SystemClock.elapsedRealtime()
            if (isPlaying) main.removeCallbacks(idle) else restLater()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (sleepAtTrackEnd && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) endSleep()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (sleepAtTrackEnd && playbackState == Player.STATE_ENDED) endSleep()
        }
    }

    private val idle = Runnable { rest() }

    /** When music was last heard here, or something asked for; see [rest]. */
    private var silentSince = 0L

    private fun restLater(afterMs: Long = IDLE_MS) {
        main.removeCallbacks(idle)
        main.postDelayed(idle, afterMs)
    }

    /**
     * The listener asked something of this player: the two minutes start again. A list still being
     * read when they ran out was dropped with the engine that was reading it, and not a word said.
     */
    private fun noteAsked() {
        silentSince = SystemClock.elapsedRealtime()
        if (controller?.isPlaying == false) restLater()
    }

    /** "At the end of this song": what the sleep timer waits for on the watch's own player. */
    private var sleepAtTrackEnd = false

    private val audio: AudioManager by lazy { context.getSystemService(AudioManager::class.java) }

    /** The music volume last published, in the system's steps: a change of anything else is not news. */
    private var publishedVolumeSteps = -1

    /**
     * System volume changes (the side buttons, the system's own slider) shown on the player.
     *
     * Watches the system settings, whose volume keys are named per output device
     * (`volume_music_speaker`, `volume_music_bt_a2dp`, …), so no single address covers them; every
     * other setting that changes is let through unread, and a volume change that did not move the
     * music stream (another stream's) publishes nothing.
     */
    private val volumeObserver = object : android.database.ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: android.net.Uri?) {
            if (uri != null && uri.lastPathSegment?.startsWith(MUSIC_VOLUME_SETTING) != true) return
            val steps = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (steps == publishedVolumeSteps) return
            controller?.let(::publish)
        }
    }

    private val main = Handler(Looper.getMainLooper())

    /** True while the watch's player is bound. */
    val isConnected: Boolean get() = controller != null || connecting

    /**
     * Starts the service (and with it the engine) and binds to it.
     *
     * Always on the main thread: a Media3 controller belongs to the looper it is built on, and
     * every call from another one throws. Callers on a listener's thread are moved here.
     */
    fun connect() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post(::connect)
            return
        }
        if (controller != null || connecting) return
        connecting = true
        val asked = generation
        val future = bind(context)
        building = future
        future.addListener({
            if (asked != generation) {
                // disconnect() or stop() ran while this one was still being built. Assigned now, it
                // would be bound to the service for good, with nothing left that knows to let it go
                // (and a stop() would find the service bound again a moment after it stopped it).
                runCatching { future.get() }.getOrNull()?.release()
                return@addListener
            }
            building = null
            val built = runCatching { future.get() }
                .onFailure { Log.w(TAG, "the watch's player did not bind: ${it.message}") }
                .getOrNull()
            if (built == null) {
                connecting = false
                // What was asked of the player (play, next, a like) goes with it: say so, rather than
                // leaving a button that did nothing.
                if (pending.isNotEmpty()) _errors.tryEmit(ActivePlayback.ENGINE_FAILED)
                pending.clear()
                return@addListener
            }
            controller = built
            built.addListener(listener)
            runCatching { context.contentResolver.registerContentObserver(android.provider.Settings.System.CONTENT_URI, true, volumeObserver) }
            // Back from a rest, the service has already put the queue back as it was, at the second it
            // was left: whatever woke it (play, most likely) runs on that.
            memory.forget()
            connecting = false
            publish(built)
            runPending(built)
            // Woken for a song in the queue, a like or the shuffle, and never played: nothing goes
            // from playing to paused then, and the engine used to stay up for good.
            if (!built.isPlaying) restLater()
        }, MoreExecutors.directExecutor())
    }

    private fun runPending(player: MediaController) {
        val actions = pending.toList()
        pending.clear()
        actions.forEach { it(player) }
    }

    /**
     * Paused for [IDLE_MS]: lets the service go, and with it the engine, the Wi-Fi it held and the
     * watch's place in the account's device list. Before, the controller stayed bound for as long
     * as the watch was the player, so the service never stopped and none of that ever went.
     *
     * The song stays on screen, paused, and the place in it is kept: play brings the engine back
     * and goes on from the same second, as if it had never left.
     */
    private fun rest() {
        val current = controller ?: return
        if (current.isPlaying) return
        // Paused by a call: at its end the music comes back, and a player let go meanwhile would not be there for it.
        // For as long as a song is waited for, and no longer: the engine and the Wi-Fi are held as well. So the last look
        // is when that is over, and not two minutes after the one before: a call can end in between.
        val left = SILENCE_MS - (SystemClock.elapsedRealtime() - silentSince)
        if (heldByACall() && left > 0) return restLater(minOf(IDLE_MS, left))
        if (current.playWhenReady) {
            // Play was pressed and the song is still on its way: not a pause, but it may come to
            // nothing. Without a network it is waited for and asked for again, and with nobody
            // looking the engine and the Wi-Fi were held for it until the battery ran out.
            if (left > 0) return restLater(minOf(IDLE_MS, left))
            Log.i(TAG, "play was pressed and nothing has come: not waiting any longer")
            // Said where the wait was said, or the button goes back to play with no word of why.
            if (wait.words.value != null || current.playbackState == Player.STATE_BUFFERING) {
                wait.giveUp(current.currentMediaItem?.mediaId)
            }
            current.pause()
            publish(current)
        }
        if (!memory.save(current.currentPosition.coerceAtLeast(0), current.repeatMode, current.shuffleModeEnabled)) {
            disconnect()
            return
        }
        Log.i(TAG, "paused for a while: letting the engine go")
        releaseController()
        // The service has been idle as long, and with nothing bound it goes, and the engine with it.
        // Asked to, because one that was still trying to play is kept up by its own notification.
        runCatching { context.stopService(android.content.Intent(context, WatchPlaybackService::class.java)) }
    }

    /** Other music is about to play here: what was left before a rest is not coming back. */
    fun forgetQueueAtRest() = memory.forget()

    /** Lets the service go; it stops on its own once nothing plays. */
    fun disconnect() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post(::disconnect)
            return
        }
        tenure++
        placing.forEach { it.complete(false) }
        // "At the end of this song" goes with the song: it is not to stop one played here another day.
        if (sleepAtTrackEnd) {
            sleepJob?.cancel()
            sleepAtTrackEnd = false
            sleepInfo = null
        }
        memory.forget()
        wait.forget()
        releaseController()
        // Of whoever was hearing it: whoever plays the same song here next is asked for, and not shown another's heart.
        likedOverride = null
        likedAsked = null
        _nowPlaying.value = NowPlaying(null, LinkStatus.CONNECTED)
    }

    private fun releaseController() {
        main.removeCallbacks(idle)
        runCatching { context.contentResolver.unregisterContentObserver(volumeObserver) }
        controller?.removeListener(listener)
        controller?.release()
        controller = null
        // A controller still being built is cancelled, or released the moment it is ready; the
        // listener in [connect] also checks the generation, for the one that finishes first.
        generation++
        building?.let { runCatching { MediaController.releaseFuture(it) } }
        building = null
        connecting = false
        pending.clear()
    }

    val isPlaying: Boolean get() = controller?.isPlaying == true

    /** Stops for good: what plays stops, the controller goes and so does the service, now. */
    fun stop() {
        controller?.let {
            it.pause()
            it.clearMediaItems()
        }
        pending.clear()
        disconnect()
        runCatching { context.stopService(android.content.Intent(context, WatchPlaybackService::class.java)) }
    }

    /**
     * A confirmed consumer owns playback now. Release only this watch's session/service:
     * controller.pause() can already target that remote consumer through a Connect projection.
     */
    fun stopAfterTransfer() {
        pending.clear()
        disconnect()
        runCatching { context.stopService(android.content.Intent(context, WatchPlaybackService::class.java)) }
    }

    override fun togglePlay() = setPlaying(nowPlaying.value.snapshot?.let { !it.isPlaying && !it.playWhenReady } ?: true)

    override fun setPlaying(playing: Boolean) {
        if (playing) decisions.played() else decisions.silence()
        withController { if (playing) begin(it) else it.pause() }
    }

    /** Plays, unless the headphones there were at the tap have gone while [player] came up or a list was read: said then. */
    private fun begin(player: MediaController) {
        if (decisions.withoutHeadphones()) {
            player.pause()
            _errors.tryEmit(ActivePlayback.NO_OUTPUT)
        } else {
            player.play()
        }
    }

    override fun next() = withController { it.seekToNext() }

    override fun previous() = withController { it.seekToPrevious() }

    override fun seekTo(positionMs: Long) = withController { it.seekTo(positionMs) }

    override fun setShuffle(enabled: Boolean) = withController { it.shuffleModeEnabled = enabled }

    override fun setRepeat(mode: RepeatMode) = withController {
        it.repeatMode = when (mode) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        }
    }

    override fun setLiked(liked: Boolean) {
        val uri = nowPlaying.value.snapshot?.track?.uri ?: return
        val asked = tenure
        scope.launch {
            val ok = engineReady(asked) && change(asked) { NativeBridge.setLiked(uri, liked) }.isSuccess
            if (ok) {
                if (stillMine(asked)) {
                    likedOverride = uri to liked
                    controller?.let(::publish)
                }
            } else {
                _errors.tryEmit("like")
            }
        }
    }

    private var likedOverride: Pair<String, Boolean>? = null

    /** The song whose heart was asked of the phone, so a run of publishes asks once. */
    private var likedAsked: String? = null

    /**
     * Whether the engine has a session, waking it for a write when the player is resting: a like
     * or a playlist needs the account, and a rested watch has let its engine go.
     */
    private suspend fun engineReady(asked: Int = tenure): Boolean {
        noteAsked()
        // Asked of the engine off the main thread, and less and less often while it starts.
        suspend fun connected() = withContext(Dispatchers.IO) { runCatching { engineConnected() }.getOrDefault(false) }
        if (connected()) return true
        if (!stillMine(asked)) return false
        if (controller == null) withController { }
        return withTimeoutOrNull(ENGINE_WAKE_MS) {
            var looks = 0
            while (stillMine(asked) && !connected()) delay(PollBackoff.delayMs(looks++))
            stillMine(asked)
        } ?: false
    }

    /**
     * A change to the account's library, for whoever asked it when the player was at [asked] and for nobody after.
     * Looked at again with the engine held: a change waits its turn, and an engine that has gone down for a sign-out
     * and come up again is another account's.
     */
    private suspend fun change(asked: Int, write: () -> Unit): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            held {
                check(stillMine(asked)) { "unsent: whoever asked has gone" }
                write()
            }
            Result.success(Unit)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            Result.failure(failure)
        }
    }

    /** Through the watch's own engine, which is running whenever this is the player in front. */
    override suspend fun addToPlaylist(playlistUri: String, trackUri: String): Boolean {
        val asked = tenure
        val written = if (!engineReady(asked)) {
            Result.failure(IllegalStateException("unsent: the engine did not start"))
        } else {
            change(asked) { NativeBridge.addToPlaylist(playlistUri, trackUri) }
        }
            .onFailure { Log.w(TAG, "not added to the playlist: ${it.message}") }
        // «Not added» only when it is certain: an answer that was lost may be of a song that is there.
        written.exceptionOrNull()?.let { failure ->
            _errors.tryEmit(if (dev.lelonio.square.nativecore.WriteFailure.of(failure).nothingDone)
                dev.pampa.fluidify.wear.protocol.AckErrors.PLAYLIST
            else dev.pampa.fluidify.wear.protocol.AckErrors.PLAYLIST_UNCONFIRMED)
        }
        return written.isSuccess
    }

    override fun playContext(contextUri: String, startTrackUri: String?, shuffle: Boolean, label: String, startCopy: Int) =
        start(decisions.chosen(), contextUri, startTrackUri, shuffle, label, startCopy)

    /**
     * [playContext], for a choice already made, which goes by the number [pick]. A list takes its time to be read, more
     * with the engine to wake: one that comes after the listener has decided otherwise has nothing to play any more, and
     * nothing to say.
     */
    fun start(pick: Int, contextUri: String, startTrackUri: String?, shuffle: Boolean, label: String, startCopy: Int = 0) {
        prefs?.let {
            it.lastContext = contextUri
            it.lastContextLabel = label
        }
        noteAsked()
        val asked = tenure
        scope.launch {
            val loaded = loadTracks(contextUri)
            // The phone took the music back while the list was being read, or something else was decided: not its turn.
            if (!stillMine(asked) || !decisions.stands(pick)) return@launch
            fun unread() {
                Log.w(TAG, "cannot read $contextUri, and nothing of it is kept here")
                _errors.tryEmit(if (contextUri.startsWith("spotify:station:")) dev.pampa.fluidify.wear.protocol.AckErrors.RADIO else dev.pampa.fluidify.wear.protocol.AckErrors.CONTEXT)
            }
            // Of a list that cannot be read the song asked for can be here all the same: see below.
            if (loaded == null && startTrackUri == null) return@launch unread()
            val tracks = loaded.orEmpty()
            // Null: no song was asked for. Below zero: it is not in the list.
            // In the list more than once, it is the copy tapped, and the last one where there are not so many. A song is on
            // the disk for all of its copies or for none, so they are counted the same here as on screen, and rows are not.
            val at = startTrackUri?.let { uri ->
                val copies = tracks.indices.filter { tracks[it].uri == uri }
                copies.getOrNull(startCopy) ?: copies.lastOrNull() ?: -1
            }
            // Never another in its place: what is kept here can be without it, and the first of the list used to play.
            // By itself where it can still be had, and else what was playing goes on. It can be here all the same, brought
            // by another list, and that takes no network.
            val songs = if (startTrackUri == null || at != -1) tracks else {
                val alone = withContext(Dispatchers.IO) { offlineTracks(startTrackUri) }.takeIf { it.isNotEmpty() }
                    ?: if (loaded != null && (hasNetwork() || ownNetwork())) loadTracks(startTrackUri) else null
                // Of a list kept here, it is one still to come, unless the watch has given it up; of any other, one that
                // is not there.
                val toCome = alone == null && withContext(Dispatchers.IO) { !givenUp(startTrackUri) && offlineTracks(contextUri).isNotEmpty() }
                if (!stillMine(asked) || !decisions.stands(pick)) return@launch
                alone ?: run {
                    if (loaded == null) return@launch unread()
                    Log.w(TAG, "$startTrackUri is not in what there is of $contextUri")
                    _errors.tryEmit(if (toCome) ActivePlayback.NOT_ON_WATCH else dev.pampa.fluidify.wear.protocol.AckErrors.NOT_FOUND)
                    return@launch
                }
            }
            val from = if (at != -1) contextUri else startTrackUri
            val items = songs.map { it.toQueueItem(contextUri = from, asContext = true, contextLabel = label) }
            val start = at?.coerceAtLeast(0) ?: if (shuffle) songs.indices.random() else 0
            // Something new to play: what was left before a rest is not coming back.
            memory.forget()
            withController {
                it.shuffleModeEnabled = shuffle
                it.setMediaItems(items, start, 0)
                it.prepare()
                // The player can take its time to come up. Silence asked for meanwhile finds the list there, and paused.
                if (decisions.stands(pick)) begin(it) else it.pause()
            }
        }
    }

    /**
     * A playlist's tracks: from the watch's own downloads when the playlist is kept whole or there
     * is no network at all, through the session otherwise, and from the downloads as the last
     * resort. Null when none has it. That is how a run with no phone and no Wi-Fi still plays the
     * playlist.
     *
     * The disk comes first for a playlist that is all there: the online call costs a round trip
     * (and, with the phone away, its whole timeout) to learn what the disk already knows, and the
     * nightly sync keeps the kept list current. The sidecars are read off the main thread.
     */
    private suspend fun loadTracks(contextUri: String): List<dev.lelonio.square.data.CatalogTrack>? {
        val preferDisk = withContext(Dispatchers.IO) { fullyKept(contextUri) } || !hasNetwork()
        if (preferDisk) {
            val kept = withContext(Dispatchers.IO) { offlineTracks(contextUri) }
            if (kept.isNotEmpty()) return kept
        }
        // A watch at rest has let its engine go, and with it the only way to read a list.
        engineReady()
        val online = runCatching {
            val uris = if (contextUri.startsWith("spotify:track:")) listOf(contextUri) else Catalog.contextTrackUris(contextUri)
            catalogue(uris)
        }.getOrNull()?.takeIf { it.isNotEmpty() }
        if (online != null) return online
        if (preferDisk) return null
        return withContext(Dispatchers.IO) { offlineTracks(contextUri) }.takeIf { it.isNotEmpty() }
    }

    /** Whether the system has any network to offer; a watch with none does not wait for the online call. */
    private fun hasNetwork(): Boolean =
        runCatching { context.getSystemService(ConnectivityManager::class.java).activeNetwork != null }.getOrDefault(true)

    /** Plays again what the watch last played on its own, from the top; nothing when it never did. */
    fun resumeLast() {
        val uri = prefs?.lastContext ?: return
        playContext(uri, label = prefs.lastContextLabel)
    }

    override fun playQueueIndex(index: Int, uri: String) {
        decisions.chosen()
        withController {
            if (index in 0 until it.mediaItemCount && it.getMediaItemAt(index).mediaId == uri) it.seekTo(index, 0)
        }
    }

    /**
     * False also when the phone took the music back while the watch was still waking: the song has
     * no queue here any more, and [ActivePlayback] asks the phone for it.
     */
    override suspend fun addToQueue(uri: String): Boolean {
        noteAsked()
        val asked = tenure
        // On the watch already: no need of the engine. Otherwise it is woken first, as for a like: a
        // rested watch has let it go, and the song asked for then was "not found".
        val kept = withContext(Dispatchers.IO) { offlineTracks(uri) }.firstOrNull()
        if (kept == null && !engineReady()) {
            if (stillMine(asked)) _errors.tryEmit(ActivePlayback.ENGINE_FAILED)
            return false
        }
        val track = kept ?: loadTracks(uri)?.firstOrNull()
        if (!stillMine(asked)) return false
        if (track == null) {
            _errors.tryEmit(dev.pampa.fluidify.wear.protocol.AckErrors.NOT_FOUND)
            return false
        }
        val placed = CompletableDeferred<Boolean>().also { placing += it }
        val place: (MediaController) -> Unit = {
            it.addMediaItem((it.currentMediaItemIndex + 1).coerceAtMost(it.mediaItemCount), track.toQueueItem(playNext = true))
            placed.complete(true)
        }
        withController(place)
        val done = try { withTimeoutOrNull(ENGINE_WAKE_MS) { placed.await() } == true } finally { placing -= placed }
        if (!done) {
            // Not later either, after having said it did not.
            pending -= place
            if (stillMine(asked)) _errors.tryEmit(ActivePlayback.ENGINE_FAILED)
        }
        return done
    }

    override fun startRadio() {
        // A station is a context like any other to the access point: `spotify:station:track:…`,
        // which Spotify fills with the radio for that song — the official client's own button,
        // and nothing the watch's engine cannot read for itself. Without a session there is no
        // station to read, and playContext says so.
        val track = _nowPlaying.value.snapshot?.track ?: run {
            _errors.tryEmit(dev.pampa.fluidify.wear.protocol.AckErrors.RADIO)
            return
        }
        val id = track.uri.substringAfterLast(':')
        playContext(
            contextUri = "spotify:station:track:$id",
            startTrackUri = null,
            shuffle = false,
            label = context.getString(dev.pampa.fluidify.wear.R.string.radio_of, track.title),
        )
    }

    /** Moving playback elsewhere is the [dev.pampa.fluidify.wear.playback.ActivePlayback]'s job. */
    override fun transfer(deviceId: String) = Unit

    override fun setVolume(level: Float, deviceId: String?) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (level.coerceIn(0f, 1f) * max).toInt(), 0)
        controller?.let(::publish)
    }

    override fun sleep(minutes: Int?, atTrackEnd: Boolean, cancel: Boolean) {
        sleepJob?.cancel()
        sleepInfo = null
        sleepAtTrackEnd = false
        if (!cancel && atTrackEnd) {
            // Until the song is over by itself, whatever comes next, or the queue ends: see the listener.
            sleepAtTrackEnd = true
            sleepInfo = SleepInfo(atTrackEnd = true)
            sleepJob = scope.launch { songEnds.first(); endSleep() }
        }
        if (!cancel && minutes != null) {
            val endsAt = System.currentTimeMillis() + minutes * 60_000L
            sleepInfo = SleepInfo(endsAtEpochMs = endsAt)
            sleepJob = scope.launch {
                delay(minutes * 60_000L)
                silence()
                sleepInfo = null
                controller?.let(::publish)
            }
        }
        controller?.let(::publish)
    }

    private fun endSleep() {
        sleepJob?.cancel()
        sleepAtTrackEnd = false
        sleepInfo = null
        silence()
        controller?.let(::publish)
    }

    /** The sleep timer's pause: as good as the listener's own, but a player at rest is not woken for it. */
    private fun silence() {
        decisions.silence()
        controller?.pause()
    }

    private fun withController(action: (MediaController) -> Unit) {
        noteAsked()
        val current = controller
        if (current != null) {
            action(current)
        } else {
            pending += action
            connect()
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun publish(player: Player) {
        val item = player.currentMediaItem
        val now = System.currentTimeMillis()
        val artUrl = item?.mediaMetadata?.artworkUri?.toString()
        val key = artKeyOf(artUrl)
        if (key != null && artUrl != null && !art.has(key)) fetchArt(key, artUrl)
        val volumeSteps = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        publishedVolumeSteps = volumeSteps
        val volume = volumeSteps.toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val extras = item?.mediaMetadata?.extras
        val uri = item?.mediaId
        if (uri != null && uri.startsWith("spotify:track:") && likedOverride?.first != uri && likedAsked != uri) askLiked(uri)
        val snapshot = PlaybackSnapshot(
            seq = ++seq,
            sentAtEpochMs = now,
            source = if (item == null) PlaybackSource.NONE else PlaybackSource.WATCH,
            track = item?.let {
                TrackInfo(
                    uri = it.mediaId,
                    title = it.mediaMetadata.title?.toString().orEmpty(),
                    artist = it.mediaMetadata.artist?.toString().orEmpty(),
                    artistUri = extras?.getString(EXTRA_ARTIST_URI),
                    album = it.mediaMetadata.albumTitle?.toString(),
                    durationMs = player.duration.takeIf { d -> d > 0 } ?: (it.mediaMetadata.durationMs ?: 0),
                    artKey = key,
                    artUrl = artUrl?.takeIf { url -> url.startsWith("https://") },
                )
            },
            positionMs = player.currentPosition.coerceAtLeast(0),
            sampledAtEpochMs = now,
            speed = player.playbackParameters.speed,
            isPlaying = player.isPlaying,
            playWhenReady = player.playWhenReady,
            buffering = player.playbackState == Player.STATE_BUFFERING,
            shuffle = player.shuffleModeEnabled,
            repeat = when (player.repeatMode) {
                Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                else -> RepeatMode.OFF
            },
            liked = likedOverride?.takeIf { it.first == uri }?.second,
            hasPrevious = player.hasPreviousMediaItem() || player.currentPosition > RESTART_AFTER_MS,
            hasNext = player.hasNextMediaItem(),
            context = extras?.getString(EXTRA_CONTEXT_URI)?.let { ContextInfo(it, extras.getString(EXTRA_CONTEXT_LABEL).orEmpty()) },
            device = DeviceInfo(
                id = WATCH_DEVICE_ID,
                name = watchName,
                kind = DeviceKind.WATCH,
                volume = volume,
                canSetVolume = true,
            ),
            sleep = sleepInfo,
        )
        _nowPlaying.value = NowPlaying(ReceivedSnapshot(snapshot, now), LinkStatus.CONNECTED, queueIndex = player.currentMediaItemIndex)
    }

    /**
     * The heart of a song playing here: the watch has no way to read Liked Songs by itself, the
     * phone does. Without it the heart was always empty in watch playback, and taking a like back
     * — which asks first — could never be offered.
     */
    private fun askLiked(uri: String) {
        likedAsked = uri
        val asked = tenure
        scope.launch {
            val liked = runCatching { likedLookup(uri) }.getOrNull() ?: return@launch
            if (!stillMine(asked) || likedOverride?.first == uri) return@launch
            likedOverride = uri to liked
            controller?.let(::publish)
        }
    }

    /** A cover that could not be had: how many times in a row, and when it may be tried again. */
    private class ArtFailure(val key: String, val attempts: Int, val retryAtMs: Long)

    private var artFailure: ArtFailure? = null

    /** The covers being fetched now, so a run of publishes starts one fetch per cover. */
    private val artInFlight = HashSet<String>()

    /**
     * The cover for the player, into the same store the phone's covers go to.
     *
     * Every publish asks for a cover the store does not have, and a fetch used to end with a publish:
     * offline, or with a cover the server refused or the store rejected, that was a loop with no
     * pause. A failure is now remembered for the song's cover, and the next try waits twice as long
     * as the last (see [ArtRetry]); another song's cover starts afresh.
     * Only the main thread touches this state: the download alone runs elsewhere.
     */
    private fun fetchArt(key: String, url: String) {
        val failure = artFailure?.takeIf { it.key == key }
        if (failure != null && SystemClock.elapsedRealtime() < failure.retryAtMs) return
        if (!artInFlight.add(key)) return
        scope.launch {
            try {
                val stored = withContext(Dispatchers.IO) { download(key, url) }
                if (stored) {
                    artFailure = null
                    controller?.let(::publish)
                } else {
                    val attempts = (failure?.attempts ?: 0) + 1
                    artFailure = ArtFailure(key, attempts, SystemClock.elapsedRealtime() + ArtRetry.waitMs(attempts))
                }
            } finally {
                artInFlight.remove(key)
            }
        }
    }

    /** Whether the cover is in the store when this is done; blocking, so off the main thread. */
    private fun download(key: String, url: String): Boolean {
        var connection: HttpURLConnection? = null
        return try {
            connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            connection.inputStream.use { art.store(key, it.readBytes()) }
            // The store takes no bytes it cannot read as an image, and says nothing: ask it.
            art.has(key)
        } catch (failed: Exception) {
            Log.i(TAG, "cover not fetched: ${failed.message}")
            false
        } finally {
            connection?.disconnect()
        }
    }

    /** The queue around the song playing, for the queue screen; a player at rest still has its own. */
    fun queue(): QueueWindow {
        val player = controller
        val rested = memory.saved
        return when {
            player != null -> window(player.currentMediaItemIndex, player.mediaItemCount) { index ->
                val item = player.getMediaItemAt(index)
                val meta = item.mediaMetadata
                entry(index, item.mediaId, meta.title?.toString(), meta.artist?.toString(), meta.artworkUri?.toString())
            }
            rested != null -> window(rested.index, rested.tracks.size) { index ->
                rested.tracks[index].let { entry(index, it.uri, it.title, it.artist, it.artworkUri?.toString()) }
            }
            else -> window(-1, 0) { error("nothing queued") }
        }
    }

    private fun window(current: Int, total: Int, entry: (Int) -> QueueEntry): QueueWindow {
        val from = (current - QUEUE_BEFORE).coerceAtLeast(0)
        val to = (current + QUEUE_AFTER).coerceAtMost(total - 1)
        return QueueWindow(currentIndex = current, total = total, items = (from..to).map(entry))
    }

    private fun entry(index: Int, uri: String, title: String?, artist: String?, artUrl: String?) = QueueEntry(
        index = index,
        uri = uri,
        title = title.orEmpty(),
        artist = artist.orEmpty(),
        artKey = artKeyOf(artUrl),
        artUrl = artUrl?.takeIf { it.startsWith("https://") },
    )

    companion object {
        private const val TAG = "LocalControls"

        /** The id the watch uses for itself in output lists; never a Connect id. */
        const val WATCH_DEVICE_ID = "this-watch"

        /** Paused this long, the watch lets its engine go; see [rest]. The service's own idle stop. */
        private const val IDLE_MS = WatchPlaybackService.IDLE_MS

        /** Play pressed and nothing heard for this long: the watch goes to rest all the same. */
        private const val SILENCE_MS = WatchPlaybackService.SILENCE_MS

        /** How much of the queue the queue screen is given, around the song playing. */
        private const val QUEUE_BEFORE = 3
        private const val QUEUE_AFTER = 60

        /** How long a write waits for a resting engine to come back. */
        private const val ENGINE_WAKE_MS = 15_000L

        /** Past this far into a song, "previous" starts it again rather than going back. */
        private const val RESTART_AFTER_MS = 3_000L

        /** The prefix of the system's per-device music volume settings. */
        private const val MUSIC_VOLUME_SETTING = "volume_music"
    }
}
