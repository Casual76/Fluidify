@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.pampa.fluidify.wear.standalone

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import dev.lelonio.square.data.Catalog
import dev.lelonio.square.data.playableContext
import dev.lelonio.square.nativecore.NativeBridge
import dev.lelonio.square.playback.LibrespotPlayer
import dev.lelonio.square.playback.PlayQueue
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.system.PlayerIntents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * The watch playing on its own: the shared librespot player behind a media
 * session, for as long as the watch is the one playing.
 *
 * A fraction of the phone's PlaybackService, on purpose. No other backends, no
 * local files, no queue saved across days: the watch plays what it was handed
 * (a playlist picked on the wrist, or the phone's queue moved over through
 * Spotify Connect) and goes away when it stops. After [IDLE_MS] paused the
 * service stops itself, which takes the Connect device off the account and
 * lets the Wi-Fi go; nothing of the engine stays running in the background.
 *
 * Media3 posts the media notification while it plays, which is also what
 * Wear turns into the icon on the watch face for local playback.
 */
class WatchPlaybackService : MediaSessionService() {

    private val app get() = application as WearApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var output: WearAudioOutput
    private lateinit var player: LibrespotPlayer
    private val queue = PlayQueue()
    private var session: MediaSession? = null

    /**
     * This service's lease on the engine, as it is being taken; see WatchEngine.acquire. Taken in
     * the app's scope rather than the service's: a service destroyed while a first sign-in is
     * still going must still give the lease back once it lands, or the engine stays up for good.
     */
    private var lease: kotlinx.coroutines.Deferred<Boolean>? = null

    /** Which context and track are being read, so a repeat of the same event does nothing. Sent again later, they are again. */
    private var adopted: String? = null
    private var lightPlayer: dev.lelonio.square.playback.AudioReactivePlayer? = null

    /**
     * The player as the session has it. What stops it from outside the app (the system's controls, a button on the
     * headphones) is a decision of the listener's like the app's own pause, which is counted at the tap: see
     * [WatchDecisions].
     */
    private inner class SessionPlayer(player: Player) : ForwardingPlayer(player) {
        private fun stopped() {
            val own = session?.controllerForCurrentRequest?.connectionHints?.getBoolean(OWN) == true
            if (!own) app.decisions.silence()
        }
        override fun pause() { stopped(); super.pause() }
        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (!playWhenReady) stopped()
            super.setPlayWhenReady(playWhenReady)
        }
        override fun stop() { stopped(); super.stop() }
    }

    /**
     * The headphones taken off. The player pauses by itself, if it plays; here it is only noted, for the music still on
     * its way: Android says so a moment before it takes them off its list, and that moment is enough to begin.
     */
    private val headphonesOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) app.decisions.headphonesOff()
        }
    }

    /** Since when the music wanted has not come; 0 while it is heard, or not wanted. */
    private var quietSince = 0L

    /** The silence has gone on for long enough to be named. */
    private val sayTheWait = Runnable { noteWaiting() }

    private val idleStop = Runnable {
        if (!player.isPlaying) {
            Log.i(TAG, "idle, letting the engine go")
            stopSelf()
        }
    }

    /**
     * The output is told where the listener lets the music out, and opened only once that has been found: the
     * headphones can be gone since the list was read, and with no device named the system would play from the
     * speaker. The list hears of it a moment later, and this is done again.
     */
    private fun nameTheOutput() {
        val router = app.standalone.router
        val device = router.deviceFor(router.best)
        // Closed first, and opened last: nothing sounds in between.
        if (device == null) output.allowed = false
        output.preferredDevice = device
        if (device != null) output.allowed = true
    }

    override fun onCreate() {
        super.onCreate()
        app.standalone.router.acquire()
        output = WearAudioOutput()
        nameTheOutput()
        player = LibrespotPlayer(
            this,
            Looper.getMainLooper(),
            queue,
            fadeOutThen = output::fadeOutThen,
            fadeIn = output::fadeIn,
            // Not Android's own active network: over a Wi-Fi asked for by the watch itself that one can be missing,
            // and a song that did not load waited half a minute with a network that worked.
            networkPresent = { app.standalone.network.route.value != Route.NONE },
            // Somebody asked for something: a wait under way begins again from now.
            listenerChose = { quietSince = 0L; NativeBridge.listenerChose() },
        )
        // The engine is shared by leases; only WatchEngine stops it.
        player.shutdownEngineOnRelease = false
        lightPlayer = dev.lelonio.square.playback.AudioReactivePlayer(player)
        // Music usually arrives here by a handoff, which this side never pressed play for.
        player.takeFocusOnEnginePlay = true
        // Spotify Connect brought something the queue does not hold (the phone moved
        // its music here): read what the engine is playing and make it the queue.
        player.onUnknownTrack = { uri -> scope.launch { adoptPlayingTrack(uri) } }
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                handler.removeCallbacks(idleStop)
                if (!isPlaying) handler.postDelayed(idleStop, IDLE_MS)
                // Music arriving (a handoff) with nowhere the listener allows it to sound.
                if (isPlaying && app.standalone.router.best == null) player.pause()
            }

            override fun onEvents(player: Player, events: Player.Events) = noteWaiting()

            // Play, on an engine that did not start: asked for again, or the song would load for ever.
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady) retryLease()
            }
        })
        player.onWaitingForSong = ::noteWaiting
        player.waitIsOver = ::endOverdueWait
        // Not from inside the event: whoever hears of it may pause the player.
        player.onSongEnded = { handler.post { app.standalone.songEnds.tryEmit(Unit) } }
        app.standalone.heldByACall = { player.awaitingFocusResume }
        ContextCompat.registerReceiver(this, headphonesOff, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        // Where the listener said, and again whenever they say somewhere else, the
        // headphones come and go, or the speaker is forbidden.
        scope.launch {
            val router = app.standalone.router
            kotlinx.coroutines.flow.combine(router.chosen, router.outputs, router.speakerAllowed) { _, _, _ -> }
                .collect {
                    nameTheOutput()
                    // The phone's music on its way here learns from this that they are gone, also from before the player was up.
                    app.decisions.outputsChanged()
                    // The headphones went and there is nowhere the listener allows instead (the
                    // speaker is off in the settings): pause, rather than let the system's default
                    // — the speaker — carry on out loud.
                    if (router.best == null && player.isPlaying) player.pause()
                }
        }
        // Before the session is up, so that whoever binds finds the queue already there.
        app.standalone.queueMemory.serviceUp(player, queue)
        // Only now: heard on an empty queue, the network would take away what was said of the song of the last one.
        scope.launch { app.standalone.network.route.collect { noteWaiting() } }
        session = MediaSession.Builder(this, SessionPlayer(player))
            .setSessionActivity(PlayerIntents.openPlayer(this))
            .build()
        takeLease()
        // A start that failed is tried again when the listener picks the watch again.
        scope.launch { app.standalone.engine.retries.collect { retryLease() } }
        handler.postDelayed(idleStop, IDLE_MS)
    }

    /**
     * The music wanted does not come: said on the player and by the system's controls, or the
     * button stays on pause over silence with no word of why (see [WatchWait]).
     */
    private fun noteWaiting() {
        endOverdueWait()
        val wanted = player.isLocalPlaybackRequested
        val song = player.currentMediaItem?.mediaId
        // A song that is on the watch asks nothing of the network: its short load is no wait for one.
        val online = app.standalone.network.route.value != Route.NONE ||
            song != null && app.downloads.store.has(song)
        val waits = wanted && (player.waitingForSong || !online && player.playbackState == Player.STATE_BUFFERING)
        val now = SystemClock.elapsedRealtime()
        if (!wanted || player.isPlaying) {
            quietSince = 0L
            handler.removeCallbacks(sayTheWait)
        } else if (waits && quietSince == 0L) {
            quietSince = now
            handler.postDelayed(sayTheWait, SAY_AFTER_MS)
        }
        val wait = app.standalone.wait
        wait.update(wanted = wanted, waits = waits, online = online, song = song,
            quietLong = quietSince != 0L && now - quietSince >= SAY_AFTER_MS)
        player.statusLine = wait.words.value?.let(::getString)
    }

    /**
     * A quarter of an hour with nothing heard is the end of the wait. [LocalControls] looks every two minutes, and not
     * at all while the watch sleeps: a network that came back meanwhile started the music by itself, minutes or hours
     * after anybody had asked for it. So it is asked here as well, before every try and for whatever does come.
     */
    private fun endOverdueWait(): Boolean {
        if (quietSince == 0L || SystemClock.elapsedRealtime() - quietSince < SILENCE_MS) return false
        Log.i(TAG, "nothing heard for too long: not waited for any longer")
        quietSince = 0L
        app.standalone.wait.giveUp(player.currentMediaItem?.mediaId)
        player.pause()
        return true
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    private fun takeLease() {
        val taken = app.scope.async { app.standalone.engine.acquire(player, output) }
        lease = taken
        // A queue put back before there was an engine goes over now, playing if play was pressed; and
        // so does a list picked meanwhile, which the engine that was not there had refused. With no
        // engine to come, a play that waited for it is given up and said, and the next one tries again.
        scope.launch {
            if (taken.await()) player.handOverToEngine()
            else if (player.giveUpWaitingForEngine()) app.local.engineDidNotStart(app.standalone.engine.status.value)
        }
    }

    /** A new try, when the last one has failed; nothing while one is under way or has worked. */
    private fun retryLease() {
        val current = lease
        if (current == null || (current.isCompleted && !current.getCompleted())) takeLease()
    }

    override fun onDestroy() {
        lightPlayer?.close(); lightPlayer = null
        unregisterReceiver(headphonesOff)
        app.standalone.router.release()
        handler.removeCallbacks(idleStop)
        handler.removeCallbacks(sayTheWait)
        app.standalone.heldByACall = { false }
        app.standalone.queueMemory.serviceDown(queue)
        session?.release()
        session = null
        player.release()
        val engine = app.standalone.engine
        val player = player
        val lease = lease
        // Off the service's lifetime: the service is going, the lease still has to — once it has
        // been taken, if it is still being taken.
        if (lease != null) app.scope.launch { if (lease.await()) engine.release(player) }
        output.release()
        scope.cancel()
        app.standalone.wait.stop()
        super.onDestroy()
    }

    /** The phone's PlaybackService does the same thing for a transfer from a computer; this is its short form. */
    private suspend fun adoptPlayingTrack(uri: String) {
        val here = withContext(Dispatchers.IO) {
            runCatching { JSONObject(NativeBridge.playingHere()) }.getOrNull()
        }
        val named = here?.optString("contextUri").orEmpty()
        val contextUri = playableContext(named)
        // By the name as it is given: two that Spotify can't open are still two lists.
        val key = "$named|$uri"
        // Spotify's own choice after the last song did not load, and the player asks for it again and
        // again: with the network back it is read anew, whatever came of it before (C-6).
        val awaited = player.awaitedOutside == uri
        if (adopted == key && !awaited) return
        adopted = key
        val uris = buildList {
            val array = here?.optJSONArray("tracks")
            for (i in 0 until (array?.length() ?: 0)) add(array!!.getString(i))
        }.ifEmpty { contextUri?.let { runCatching { Catalog.contextTrackUris(it) }.getOrNull() }.orEmpty() }
        val tracks = runCatching { Catalog.tracks(uris.ifEmpty { listOf(uri) }) }.getOrDefault(emptyList())
        // Another song has been sent since, and its list is the one that counts.
        if (adopted != key) return
        adopted = null
        val index = tracks.indexOfFirst { it.uri == uri }
        if (index < 0) return
        // Something else was chosen while the list was being read.
        if (awaited && player.awaitedOutside != uri) return
        player.adopt(
            tracks = tracks.map { track ->
                PlayQueue.Track(
                    uri = track.uri,
                    title = track.name,
                    artist = track.artist,
                    artistUri = track.artistUri,
                    artists = track.artists,
                    durationMs = track.durationMs,
                    artworkUri = track.artworkUrl?.let(android.net.Uri::parse),
                )
            },
            index = index,
            positionMs = 0L,
            contextUri = contextUri,
            contextLabel = "",
            playing = true,
        )
    }

    companion object {
        private const val TAG = "WatchPlayback"

        private const val OWN = "dev.pampa.fluidify.wear.own"

        /** By these the session knows the app's own controller from any other; see [SessionPlayer]. */
        fun ownHints() = Bundle().apply { putBoolean(OWN, true) }

        /** Two minutes paused and the watch stops being a Connect device (LocalControls lets go too). */
        const val IDLE_MS = 120_000L

        /**
         * Play pressed and nothing heard for this long: it is not waited for any longer. A quarter of an hour, by
         * Alessio's choice (22/12), as on the phone (its NetworkWait.LIMIT_MS).
         */
        const val SILENCE_MS = 15 * 60_000L

        /** «In attesa della rete» is said after this long with nothing heard, as on the phone. */
        const val SAY_AFTER_MS = 2_000L
    }
}
