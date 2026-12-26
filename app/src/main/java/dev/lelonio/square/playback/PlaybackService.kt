@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback


import android.content.Intent
import androidx.media3.common.Player
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import dev.lelonio.square.auth.SpotifyOAuth
import dev.lelonio.square.auth.TokenStore
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.data.restoredListeningOccurrence
import dev.lelonio.square.data.listeningRestoreAuthorization
import dev.lelonio.square.data.PlaybackStore
import dev.lelonio.square.backend.spotify.SpotifyVideoMode
import dev.lelonio.square.backend.spotify.VideoManifest
import dev.lelonio.square.backend.spotify.licenseUrl
import dev.lelonio.square.backend.spotify.toMpd
import dev.lelonio.square.data.SavedPlayback
import dev.lelonio.square.nativecore.NativeBridge
import dev.lelonio.square.data.RemoteConnect
import dev.lelonio.square.playback.soloist.SoloistPlayer
import dev.lelonio.square.playback.soloist.SoloistDownloads
import dev.lelonio.square.playback.soloist.TrackKind
import dev.lelonio.square.playback.soloist.FallbackReason
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import dev.lelonio.square.auth.AccountLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Set on the intent the notification fires: open straight into the player. */
const val EXTRA_OPEN_PLAYER = "dev.lelonio.square.OPEN_PLAYER"

/** Its action; see the note where the PendingIntent is built. */
const val ACTION_OPEN_PLAYER = "dev.lelonio.square.action.OPEN_PLAYER"

/**
 * Hosts the media session and owns the lifetime of the native engine.
 *
 * The engine lives in the service rather than in an activity or a singleton so
 * that playback survives the UI being destroyed, and so a single `shutdown()`
 * in [onDestroy] is guaranteed to run.
 *
 * The file opts in to Media3's unstable API as a whole, because the service is
 * where the notification provider, the browse tree and the renderers are built
 * and they are unstable throughout. (An `@UnstableApi` used to sit between this
 * comment and the constants above it, where it marked the intent extra unstable
 * instead of doing anything.)
 */
class PlaybackService : MediaLibraryService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var tokens: TokenStore
    private var session: MediaLibrarySession? = null
    private var airPodsPlayerAttachment: java.io.Closeable? = null
    private var browseTree: MediaBrowseTree? = null

    /**
     * What is drawn away from the app's own screens, from whichever player is
     * in front (R-4): the widget and the shuffle and repeat buttons of the
     * notification and the car. Attached with each player ([attachAirPodsPlayer]):
     * on the first one only, they stood still while Soloist, a file or a video
     * played.
     *
     * The home screen cannot ask. A widget is drawn by the launcher's process
     * out of state the system stored, possibly long after this one has died, so
     * whatever knows the truth has to write it down first.
     */
    private val outsideListener = object : androidx.media3.common.Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            // A place in the song nobody waited for, whoever chose it: everything else may be as it was, and the
            // card counts by itself from the last place it was told (B-4).
            if (events.contains(Player.EVENT_POSITION_DISCONTINUITY)) pushWidget(anyway = true)
            else if (events.containsAny(Player.EVENT_MEDIA_METADATA_CHANGED, Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_PLAYBACK_PARAMETERS_CHANGED, Player.EVENT_AVAILABLE_COMMANDS_CHANGED)) pushWidget()
        }
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = redrawButtons()
        override fun onRepeatModeChanged(repeatMode: Int) = redrawButtons()
    }

    private var widgetKey: List<Any?>? = null

    /**
     * Drawn again only for something it shows: Soloist and the covers change the timeline many times a song. Or
     * [anyway], for the one thing that is not in the key, since it changes all the time: where the song is.
     */
    private fun pushWidget(anyway: Boolean = false) {
        val key = listOf(player.currentMediaItem?.mediaId, player.mediaMetadata.title, player.mediaMetadata.artist,
            player.mediaMetadata.artworkUri, player.playWhenReady, player.isPlaying, player.playbackState,
            NextSong.available(player), PreviousSong.available(player), player.duration, player.playbackParameters.speed,
            player.isCommandAvailable(Player.COMMAND_PLAY_PAUSE),
            player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM), NetworkWait.line.value)
        if (!anyway && key == widgetKey) return
        widgetKey = key
        runCatching { dev.lelonio.square.widget.media.NowPlayingWidgetBridge.push(this, player) }
            .onFailure { android.util.Log.w(TAG, "widget not told: ${it.javaClass.simpleName}") }
    }

    /**
     * Soloist says nothing of a new place, and Media3 cannot tell: it asks him where the song is and where it was in one
     * breath. A song on repeat that has started over and a place chosen on a PC are seen from here, by looking.
     */
    private fun keepWidgetClock() {
        runCatching { dev.lelonio.square.widget.media.NowPlayingWidgetBridge.keepPlace(this, player) }
            .onFailure { android.util.Log.w(TAG, "widget not told the place: ${it.javaClass.simpleName}") }
    }

    /** The player is going and nobody will tell the card anything more: left as it was, it went on counting (B-5). */
    private fun stillWidget() {
        runCatching { dev.lelonio.square.widget.media.NowPlayingWidgetBridge.still(this, player) }
            .onFailure { android.util.Log.w(TAG, "widget not stopped: ${it.javaClass.simpleName}") }
    }

    /** One pair for the shade and for the car; see [MediaBrowseTree.layoutFor]. */
    private fun redrawButtons() {
        session?.setMediaButtonPreferences(browseTree?.layoutFor(player) ?: return)
    }

    /** The headphones taken off are a pause, and a title still being looked for would come out of the loudspeaker. */
    private val headphonesOff = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) = SpokenRequest.decided()
    }

    private fun hearHeadphones() {
        androidx.core.content.ContextCompat.registerReceiver(this, headphonesOff,
            android.content.IntentFilter(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private var idleObservedPlayer: androidx.media3.common.Player? = null
    private val nativeConnectJobs = java.util.concurrent.ConcurrentHashMap.newKeySet<Job>()
    private var idleStopRequested = false
    private var retirement: PlaybackConnectionGate.Retirement? = null
    private val idleShutdown = PlaybackIdleShutdown(
        clock = android.os.SystemClock::elapsedRealtime,
        facts = ::idleFacts,
        onIdle = {
            val ending = connections.beginRetirement()
            if (ending == null) {
                noteIdleActivity()
            } else {
                retirement = ending
                runCatching { savePlayback() }
                    .onFailure { android.util.Log.w(TAG, "idle queue save failed", it) }
                idleStopRequested = true
                // Reject late bindings and retire the notification/controller session too.
                // New wrist/UI clients wait through native teardown before acquiring again.
                container.wearBridge.detach()
                val retiredSession = session
                session = null
                retiredSession?.release()
                engineUp = false
                closeNativePolicyBinding()
                stopSelf()
            }
        },
    )
    private val idleActivityListener = object : androidx.media3.common.Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (playWhenReady) noteIdleActivity()
        }
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) return
            noteIdleActivity()
            if ((player as? LibrespotPlayer)?.isRemotePlayback != true) {
                coldMediaButton?.cancel()
                coldMediaButton = null
            }
        }
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == androidx.media3.common.Player.STATE_BUFFERING) noteIdleActivity()
        }
    }

    private fun noteIdleActivity() {
        idleStopRequested = false
        idleShutdown.activity()
    }

    private fun idleFacts(): PlaybackIdleFacts {
        val live = session
        return PlaybackIdleFacts(
            visible = uiOnScreen(),
            controllerConnected = connections.hasClients ||
                live?.connectedControllers?.any { !live.isMediaNotificationController(it) } == true,
            playing = player.isPlaying,
            playWhenReady = player.playWhenReady,
            buffering = player.playbackState == androidx.media3.common.Player.STATE_BUFFERING,
            remoteActive = dev.lelonio.square.data.RemoteConnect.elsewhereActive.value,
            downloading = container.downloadQueue.status.value.running,
            nativeWork = nativeConnectJobs.any { it.isActive } ||
                logoutWork?.isActive == true || nativeTeardownWork?.isActive == true,
            watchWork = container.wearBridge.keepsPlaybackAlive,
            airPodsAutomation = PlaybackAirPodsMediaBridge.keepsPlaybackAlive,
            awaitingResume = heldByACall(player),
        )
    }

    /** Paused by a call or an alarm, which gives the music back when it is over. */
    private fun heldByACall(front: androidx.media3.common.Player): Boolean = when (front) {
        is SoloistPlayer -> front.awaitingFocusResume
        is LibrespotPlayer -> front.awaitingFocusResume
        else -> false
    }

    private fun detachAirPodsPlayer() {
        idleObservedPlayer?.removeListener(idleActivityListener)
        idleObservedPlayer?.removeListener(requestOwnershipListener)
        idleObservedPlayer?.removeListener(outsideListener)
        nativeIntentBinding?.close()
        nativeIntentBinding = null
        idleObservedPlayer = null
        airPodsPlayerAttachment?.close()
        airPodsPlayerAttachment = null
    }

    private fun listenToFront() {
        idleObservedPlayer = player
        player.addListener(idleActivityListener)
        player.addListener(requestOwnershipListener)
        player.addListener(outsideListener)
    }

    /** Replace the observation provider along with the session player; no playback start/bind. */
    private fun attachAirPodsPlayer(): androidx.media3.common.Player {
        detachAirPodsPlayer()
        noteIdleActivity()
        ownedVolumeWrite = null
        listenToFront()
        // An empty player on its way to a queue is no news, and would blank a widget that is right. Any other has
        // a place of its own, even in the same song.
        if (player.mediaItemCount > 0) pushWidget(anyway = true)
        redrawButtons()
        nativeIntentBinding = (player as? LibrespotPlayer)?.observeAirPodsCommands { playbackRevision++ }
        val bridge = PlaybackAirPodsProvider(this, player,
            if (player is LibrespotPlayer) audioOutput else null,
            { mediaAccountEpoch }, { sleepFadeActive ||
                (player as? LibrespotPlayer)?.airPodsForeignDuckActive == true }, onGesture = { SpokenRequest.decided(); waitAnew() })
        airPodsPlayerAttachment = PlaybackAirPodsMediaBridge.attach(bridge)
        return I05PlaybackIntentPlayer(bridge.sessionPlayer, { transportIntent(); waitAnew() }) { volumeRevision++ }
    }

    @Volatile private var commandRevision = 0L
    private var playbackRevision = 0L
    private var volumeRevision = 0L
    private var videoSelectionBinding: java.io.Closeable? = null
    private var nativeIntentBinding: java.io.Closeable? = null
    private var ownedVolumeWrite: Float? = null
    private var changingPlayer = false
    private var sleepFadeOwner: Any? = null

    private fun transportIntent() {
        commandRevision++
        playbackRevision++
        if (engineFailed && !engineStarted) {
            engineFailed = false
            connectEngine()
        }
        SpotifyVideoMode.invalidateRequests()
        // The worker can outlive the trial. A new local command needs the
        // native grant before it returns from this synchronous callback.
        (soloistTrial?.selection?.source ?: cleaningSource)?.takeIf { it === librespot }?.let {
            SoloistProcessFlags.switches.keepSounding(false)
            it.cancelSoloistHandover()
        }
        abortSoloistTrial()
        soloistChanges.trySend(Unit)
    }

    private val requestOwnershipListener = object : androidx.media3.common.Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_POSITION_DISCONTINUITY)) {
                soloistChanges.trySend(Unit)
                noteWaiting()
            }
        }
        override fun onPlayWhenReadyChanged(value: Boolean, reason: Int) { playbackRevision++ }
        override fun onMediaItemTransition(item: androidx.media3.common.MediaItem?, reason: Int) { playbackRevision++ }
        override fun onPositionDiscontinuity(old: androidx.media3.common.Player.PositionInfo,
            new: androidx.media3.common.Player.PositionInfo, reason: Int) { playbackRevision++ }
        override fun onVolumeChanged(volume: Float) {
            if (volume != ownedVolumeWrite) volumeRevision++
        }
    }

    private fun videoSelection(): SpotifyVideoMode.Selection? {
        // Soloist's song as well (R-10): its queue is handed to librespot before the video takes its place.
        val onSoloist = playerKind == PlayerKind.SOLOIST
        if (!::player.isInitialized || playerKind != PlayerKind.SPOTIFY && !onSoloist) return null
        val item = player.currentMediaItem ?: return null
        if (!item.mediaId.startsWith("spotify:")) return null
        val index = player.currentMediaItemIndex
        val timeline = player.currentTimeline
        val uid = if (index in 0 until timeline.windowCount)
            timeline.getWindow(index, androidx.media3.common.Timeline.Window()).uid else null
        // Soloist says where it is by itself, and each word of it counts as a change of place.
        return SpotifyVideoMode.Selection(player, item.mediaId, index, uid,
            librespot?.listeningOccurrence?.id, if (onSoloist) commandRevision else playbackRevision, player.playWhenReady)
    }

    private var engineStarted = false

    private lateinit var container: dev.lelonio.square.SquareApplication

    /** Whatever the active backend plays through. */
    private lateinit var player: androidx.media3.common.Player

    /**
     * The same player, when the active backend is Spotify — null otherwise.
     *
     * Everything below that reads this is genuinely Spotify's and has no
     * meaning for a backend with no native engine behind it: the saved queue's
     * shuffle order, the bitrate restart, the access-point login.
     */
    private var librespot: LibrespotPlayer? = null

    /**
     * Spotify's active queue, or its parked queue while watching its video.
     * Local files own their timeline and position independently of parked Spotify.
     */
    private val queue: PlayQueue?
        get() = if (playerKind == PlayerKind.LOCAL || playerKind == PlayerKind.SOLOIST) null
            else (librespot ?: parkedSpotify)?.let { container.spotifyBackend.queue }

    /** Owns the AudioTrack the native sink writes into; Spotify's alone. */
    private val audioOutput get() = container.spotifyBackend.audioOutput

    /** The countdown that is running, if one is; see [SleepTimer]. */
    private var sleepJob: Job? = null

    /**
     * The end of a sleep timer: down to silence, then paused.
     *
     * Falling asleep to music and being cut off mid-bar is the one thing a sleep
     * timer should not do. Where the player cannot be turned down it pauses,
     * which is still the promise kept.
     *
     * The volume is put back once it is paused, so pressing play afterwards is
     * not silent.
     */
    private fun pauseApplicationPlayer() {
        (player as? LibrespotPlayer)?.recordAirPodsApplicationCommand()
        player.pause()
    }
    private var sleepFadeActive = false
    private suspend fun fadeOutAndPause() {
        val owner = Any()
        sleepFadeOwner = owner
        sleepFadeActive = true
        PlaybackAirPodsMediaBridge.changed()
        try { fadeOutAndPauseApplied() } finally {
            if (sleepFadeOwner === owner) {
                sleepFadeOwner = null
                sleepFadeActive = false
                PlaybackAirPodsMediaBridge.changed()
            }
        }
    }
    private suspend fun fadeOutAndPauseApplied() {
        if (player is LibrespotPlayer) {
            // A song that changed or stopped during the fade still ends here:
            // the timer is about the time, not about the song.
            if (!fadeEngineOutAndPause(SLEEP_FADE_MS, player.currentMediaItem?.mediaId)) {
                pauseApplicationPlayer()
            }
            return
        }
        (player as? SoloistPlayer)?.let { soloist ->
            fadeSoloistOutAndPause(soloist)
            return
        }
        if (!player.isCommandAvailable(androidx.media3.common.Player.COMMAND_SET_VOLUME)) {
            pauseApplicationPlayer()
            return
        }
        val target = player
        val ticket = accountLifecycle.generation
        val revision = volumeRevision
        i05FadeAndPause(
            steps = SLEEP_FADE_STEPS,
            stepMillis = SLEEP_FADE_MS / SLEEP_FADE_STEPS,
            ownsVolume = { player === target && activeService === this &&
                accountLifecycle.current(ticket) && volumeRevision == revision },
            read = { target.volume },
            write = { level -> ownedVolumeWrite = level; target.volume = level },
            pause = { target.pause() },
        )
    }

    /**
     * Soloist's own output down to silence, as the engine's (R-20): on the way
     * out of the phone, never in the music, and back to full once it is paused.
     * The timer is about the time: whatever plays when it is over is paused.
     */
    private suspend fun fadeSoloistOutAndPause(soloist: SoloistPlayer) {
        val ticket = accountLifecycle.generation
        try {
            for (step in 1..SLEEP_FADE_STEPS) {
                if (player !== soloist || !accountLifecycle.current(ticket) || !soloist.playWhenReady) break
                soloist.outputGain = 1f - step.toFloat() / SLEEP_FADE_STEPS
                delay(SLEEP_FADE_MS / SLEEP_FADE_STEPS)
            }
            if (accountLifecycle.current(ticket)) pauseApplicationPlayer()
        } finally { soloist.outputGain = 1f }
    }

    /**
     * How many songs the integrated player in front has let end by themselves. Told at the end itself: with no
     * Connect device the player goes on by a skip of its own, after which nothing tells it from one by hand.
     */
    private var songsEnded = 0

    /** Tells the engine its crossfade. A field for the tests. */
    private var tellCrossfade: (Int) -> Unit = { NativeBridge.setCrossfade(it) }

    /**
     * The crossfade the engine is to have now: none with the end-of-track timer
     * set. With one it goes on to the next song that much before the end, and
     * the music the timer was to stop had already gone past it.
     */
    private fun engineCrossfadeMs(): Int = if (SleepTimer.atTrackEnd.value) 0 else crossfade.durationMs()

    /**
     * The engine's crossfade goes with the timer, and comes back with it. Every change is told to its end, one after
     * the other, each with what is wanted by then: a timer taken back while the engine was still being told of it left
     * the crossfade at nothing, whatever the settings said.
     */
    private suspend fun keepTheCrossfadeWithTheTimer() = SleepTimer.atTrackEnd.drop(1).collect {
        withContext(Dispatchers.IO) { tellTheCrossfade() }
    }

    private fun tellTheCrossfade() {
        runCatching { tellCrossfade(engineCrossfadeMs()) }
            .onFailure { android.util.Log.w(TAG, "could not change the crossfade: $it") }
    }

    /**
     * The end-of-track timer, watched by position.
     *
     * Not by waiting for the player to report moving on by itself: Spotify's
     * player never says so. It is a SimpleBasePlayer, whose reason for a
     * change of track is worked out from where the position was, and the
     * engine moves on before the estimated position reaches the end - so the
     * change arrives as something else and the music goes on. Watching the
     * clock works the same way for every player.
     *
     * With a crossfade the song is faded to silence over its last seconds, and
     * pauses on the last of them: no other comes in under it meanwhile (see
     * [engineCrossfadeMs]). A song the listener skipped away from early is not
     * the end of anything, and the timer moves on with them. One the engine let
     * end by itself is, wherever the clock was: the fade can take a moment
     * longer than the music does.
     */
    private suspend fun followTheEndOfTrackTimer() = SleepTimer.atTrackEnd.collectLatest { armed ->
        if (!armed) return@collectLatest
        var watched = player.currentMediaItem?.mediaId
        var lastLeft = Long.MAX_VALUE
        var ends = songsEnded
        while (true) {
            kotlinx.coroutines.delay(END_WATCH_MS)
            val id = player.currentMediaItem?.mediaId
            val ended = songsEnded != ends
            ends = songsEnded
            if (id != watched || ended) {
                // In a Mix playlist Soloist lets the next song in long before this one is over.
                val mixed = (player as? SoloistPlayer)?.changedByItself == true &&
                    soloistLink.soloist.engine.status.value.let { it.automix || it.ownCrossfade }
                if (ended || lastLeft <= (if (mixed) MIX_NEAR_MS else END_NEAR_MS)) {
                    pauseApplicationPlayer()
                    SleepTimer.cancel()
                    return@collectLatest
                }
                watched = id
                lastLeft = Long.MAX_VALUE
                continue
            }
            val duration = player.duration
            if (duration <= 0 || duration == androidx.media3.common.C.TIME_UNSET) continue
            val left = duration - player.currentPosition
            lastLeft = left
            if (!player.isPlaying) continue

            val fade = crossfade.durationMs().toLong()
            if (player is LibrespotPlayer && fade > 0 && left <= fade + END_STOP_MS) {
                if (fadeEngineOutAndPause(left - END_STOP_MS, watched)) {
                    SleepTimer.cancel()
                    return@collectLatest
                }
                continue
            }
            if (left <= END_STOP_MS) {
                pauseApplicationPlayer()
                SleepTimer.cancel()
                return@collectLatest
            }
        }
    }

    /**
     * Spotify's engine down to silence over [durationMs], then paused, then put
     * back to the level it was at.
     *
     * Through the engine's own volume, which is the one this player has; the
     * ducking for a notification has a level of its own ([EngineLevel]). Given up, with the level put
     * back, if the song changes or stops playing on the way down, since the fade
     * was for a song that is no longer the one being heard.
     *
     * @return true when it got to the end and paused.
     */
    private suspend fun fadeEngineOutAndPause(durationMs: Long, mediaId: String?): Boolean {
        val level = librespot?.level
        if (level == null || durationMs <= 0) {
            pauseApplicationPlayer()
            return true
        }
        val steps = (durationMs / ENGINE_FADE_STEP_MS).coerceIn(1, 400).toInt()
        try {
            for (step in 1..steps) {
                if (!player.isPlaying || player.currentMediaItem?.mediaId != mediaId) return false
                withContext(Dispatchers.IO) { level.fade = 1f - step.toFloat() / steps }
                kotlinx.coroutines.delay(durationMs / steps)
            }
            pauseApplicationPlayer()
            return true
        } finally {
            withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { level.fade = 1f }
        }
    }

    private lateinit var playbackStore: PlaybackStore
    private lateinit var quality: dev.lelonio.square.data.QualityStore
    private lateinit var crossfade: dev.lelonio.square.data.CrossfadeStore
    private var saveJob: Job? = null
    private var listeningRecorder: ListeningRecorder? = null

    private val playbackHost = object : dev.lelonio.square.backend.PlaybackHost {
        override val context get() = this@PlaybackService
        override val looper get() = mainLooper
    }

    override fun onCreate() {
        super.onCreate()
        activeService = this
        playbackStore = PlaybackStore(this)
        container = application as dev.lelonio.square.SquareApplication
        // The container's own store, not one of this service's making. Two
        // instances mean two refresh locks, so the screen and the engine could
        // refresh the same token at once: Spotify retires it as it issues the
        // next, the slower of the two is told the session is revoked, and the
        // user is asked to sign in again for no reason at all.
        tokens = container.tokenStore
        quality = container.quality
        crossfade = container.crossfade

        player = buildPlayer(PlayerKind.SPOTIFY)
        if (container.spotifySignedIn) container.listeningHistory.restoreAccount()
        // A recording/delete generation also revokes local-data leases. Reverify only after
        // this service has observed an authenticated native session, never on restore alone.
        scope.launch {
            container.listeningHistory.session.collect {
                container.accountLocalData.historyChanged()
                if (localDataNativeVerified && !accountLifecycle.blocked &&
                    container.accountLocalData.captureOnline() == null) {
                    container.downloadQueue.stopAndJoin()
                    container.wearBridge.files.stopAndJoin()
                    if (localDataNativeVerified && !accountLifecycle.blocked &&
                        container.accountLocalData.verifyNativeAccount()) {
                        dev.lelonio.square.download.DownloadService.start(this@PlaybackService)
                    }
                }
            }
        }
        listeningRecorder = ListeningRecorder(container.listeningHistory, scope, { player })
        // Soloist (experimental): started in the background when it should run;
        // a queue goes to it when it can play it (see ensurePlayerFor), and
        // back to librespot when it no longer can.
        soloistLink.start()
        observeSoloistReadiness()
        // S5: the music left Soloist for another device (a PC took it): the phone shows that
        // device again, as librespot's player does for a remote.
        scope.launch {
            dev.lelonio.square.data.RemoteConnect.elsewhereActive.collectLatest { elsewhere ->
                if (!elsewhere || playerKind != PlayerKind.SOLOIST) return@collectLatest
                // A moment's disagreement during a handover is not a move.
                delay(SOLOIST_ELSEWHERE_MS)
                if (dev.lelonio.square.data.RemoteConnect.elsewhereActive.value &&
                    playerKind == PlayerKind.SOLOIST &&
                    dev.lelonio.square.data.RemoteConnect.soloistDevice != null
                ) {
                    android.util.Log.i(TAG, "the music left Soloist for another device")
                    runCatching {
                        swapPlayer(PlayerKind.SPOTIFY, restore = false)
                        // The remote is drawn in librespot's player, which was parked: told again.
                        withContext(Dispatchers.IO) { dev.lelonio.square.data.RemoteConnect.refresh() }
                    }
                }
            }
        }
        val browseTree = MediaBrowseTree(this, scope, ::ensurePlayerFor).also { this.browseTree = it }
        hearHeadphones()
        videoSelectionBinding = SpotifyVideoMode.bindSelection(::videoSelection)
        session = MediaLibrarySession.Builder(this, attachAirPodsPlayer(), browseTree)
            // Without this the notification is inert to a tap: Media3 has no way
            // to know which activity owns the session. `SINGLE_TOP` so an app
            // already running comes forward rather than starting a second copy
            // on top of itself.
            .setSessionActivity(
                android.app.PendingIntent.getActivity(
                    this,
                    0,
                    // Deliberately not ACTION_MAIN/CATEGORY_LAUNCHER. A launcher
                    // intent aimed at a singleTask activity that is already
                    // running is treated as "bring the task forward" and the
                    // intent is never delivered — the app came up on whatever
                    // screen it was last on and onNewIntent never fired. A
                    // custom action is delivered.
                    android.content.Intent(this, dev.lelonio.square.ui.MainActivity::class.java)
                        .setAction(ACTION_OPEN_PLAYER)
                        .putExtra(EXTRA_OPEN_PLAYER, true),
                    android.app.PendingIntent.FLAG_IMMUTABLE or
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .build()

        // The watch remote follows whichever player is current; see PhoneWearBridge.
        container.wearBridge.browseTree = browseTree
        container.wearBridge.attach(session?.player ?: player)
        redrawNotificationWhenItsWordsChange()

        // The app's own mark in the shade, instead of Media3's generic note.
        // The provider is built rather than subclassed: the small icon is the
        // only thing being changed.
        setMediaNotificationProvider(
            WatchAwareNotificationProvider(
                androidx.media3.session.DefaultMediaNotificationProvider.Builder(this)
                    .build()
                    .apply { setSmallIcon(dev.lelonio.square.R.drawable.ic_notification) },
                localOnly = { container.wearBridge.phoneMediaLocalOnly },
                status = { NetworkWait.line.value?.let(::wordsOf) },
            ),
        )

        // Their names are written in them, and are all TalkBack has of the icons: again when the language changes (N-7).
        scope.launch { container.language.spoken.drop(1).collect { redrawButtons() } }

        // The sleep timer runs here rather than on the screen that set it; see
        // SleepTimer.
        scope.launch {
            SleepTimer.endsAt.collect { deadline ->
                sleepJob?.cancel()
                sleepJob?.join()
                if (deadline == null) return@collect
                sleepJob = scope.launch {
                    val wait = deadline - android.os.SystemClock.elapsedRealtime()
                    if (wait > 0) kotlinx.coroutines.delay(wait)
                    fadeOutAndPause()
                    if (SleepTimer.endsAt.value == deadline) SleepTimer.cancel()
                }
            }
        }

        scope.launch { keepTheCrossfadeWithTheTimer() }
        scope.launch { followTheEndOfTrackTimer() }

        // Already read by the application object, and harmless twice: `load`
        // returns at once once the file is open.
        AudioEffects.load(this)

        // What was paused, back on screen before anything is authenticated.
        //
        // Connecting is a handshake and a catalogue call, and on a cold start
        // that is seconds. Waiting for it meant the app came back with an empty
        // player, as if nothing had ever been playing, and the track appeared
        // only once the access point answered. The queue is on disk, so it goes
        // up straight away and shows as loading; the engine is given it in
        // `connectEngine`.
        restoreQueue(handOverNow = false)

        // The bitrate is fixed when the player is built, so a change means a new
        // engine. Watched here rather than acted on from the settings screen:
        // the service owns the engine's lifetime, and it is the only place that
        // can put playback back afterwards.
        scope.launch {
            quality.quality.drop(1).collect { reconfigureEngine("quality") }
        }

        // The link estimate is the opening guess only. What corrects it is the
        // music itself, in BandwidthWatch: a rebuild for every change of
        // network was a second of silence for an answer that is often wrong,
        // and the engine can now be told a new bitrate without one.

        // Watching, and going back to listening. The video replaces what the
        // session plays rather than running beside it, so this is a swap of the
        // player like changing source — see SpotifyVideoMode.
        scope.launch {
            SpotifyVideoMode.requests.collectLatest { request ->
                try { playVideoRequest(request) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) { android.util.Log.w(TAG, "video: $error") }
            }
        }

        // The crossfade is part of the same configuration and just as fixed, so
        // it takes the same road: a new engine, with the queue put back where
        // it was.
        scope.launch {
            crossfade.seconds.drop(1).collect { reconfigureEngine("crossfade") }
        }

        // Playback handed to this phone from another client's device list.
        //
        // The engine obeys that transfer on its own and starts playing, so the
        // only thing missing is the queue: without it there is one track and
        // nothing after it. Watched here rather than in the UI because the
        // queue belongs to the service, and this has to work with no screen on.
        scope.launch {
            dev.lelonio.square.data.RemoteConnect.here.collect { here ->
                adoptRemoteQueue(here, accountLifecycle.generation)
            }
        }

        // Playback on another device, mirrored into this one's player.
        //
        // The notification, the lock screen and anything else holding a media
        // controller read the player and nothing else, so without this they
        // showed a stopped app while the account was playing in the next room.
        followElsewhere(dev.lelonio.square.data.RemoteConnect.projection)

        // Staying in the account's device list, without being asked.
        //
        // A Connect device dies with its session, and a session dies of a
        // network drop or of another client taking the account over. The repair
        // used to be lazy — it happened on the next transport command — which
        // meant the phone was missing from every other client's device list
        // precisely when someone was looking at that list *because* they did not
        // have the phone in their hand.
        //
        // A poll rather than an event because the engine sets a flag and sends
        // nothing, and reading one boolean over JNI a few times a minute is not
        // worth a new event, a new name in the protocol and a new way for the
        // two sides to disagree. The rebuild itself is the engine's, in the
        // background, underneath a player that keeps playing; this only nudges.
        //
        // The same tick asks the account what its other devices are doing.
        // Spotify pushes that whenever something changes, and a push can be
        // missed — the socket dies quietly, the phone was asleep — so the
        // listener saw a laptop playing that the phone said was silent. Asked
        // outright every tick while the app is on screen, where the device
        // list and the "playing on" line are being looked at, and every few
        // ticks otherwise, for the notification's sake.
        scope.launch {
            var tick = 0L
            while (true) {
                kotlinx.coroutines.delay(DEVICE_WATCH_MS)
                idleShutdown.sample()
                if (idleStopRequested) continue
                tick += 1
                val ticket = accountLifecycle.generation
                accountLifecycle.runCurrent(ticket) {
                    if (!engineUp) return@runCurrent
                    val visible = uiOnScreen()
                    // A paused player in a pocket needs no cluster refresh or device repair.
                    // Commands reconnect on demand; pushed account events still arrive normally.
                    if (!visible && !player.isPlaying && !player.playWhenReady &&
                        !dev.lelonio.square.data.RemoteConnect.elsewhereActive.value) return@runCurrent
                    runCatching { librespot?.ensureDevice() }
                        .onFailure { android.util.Log.w(TAG, "device watch: $it") }
                    if (tick % 2 == 0L) watchConnection()
                    if (visible || tick % BACKGROUND_CLUSTER_TICKS == 0L) {
                        withContext(Dispatchers.IO) {
                            runCatching { SpotifyNetworkPolicy.capture().dispatch { NativeBridge.refreshCluster() } }
                                .onFailure { android.util.Log.d(TAG, "cluster not refreshed: ${it.message}") }
                        }
                    }
                }
            }
        }

        // Handovers chosen in the phone's own output switcher; see
        // ConnectRouteProvider, which lists the devices there.
        scope.launch {
            dev.lelonio.square.data.RemoteConnect.requests.collectLatest { request ->
                try { withOutputSelection { handleTransferRequest(request) } }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) { android.util.Log.w(TAG, "handover from the switcher: $error") }
            }
        }

        watchForNetwork()
        offerDevicesToSystem()
        startSpotifyEngineIfActive()
    }

    /**
     * Puts the account's devices in the phone's output switcher.
     *
     * The switcher shows an app the routes that match what the app itself
     * asked to discover, so the service that owns the player asks for the
     * provider's own feature, and keeps asking for as long as it lives: that
     * is what makes the laptop appear beside the Bluetooth earpiece when the
     * "Media output" tile is tapped with this app's session up. From Android
     * 14 the list can also be named outright, which is what the listing
     * preference is; it is rebuilt whenever the account's list changes.
     */
    private fun offerDevicesToSystem() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) return
        val router = android.media.MediaRouter2.getInstance(this)
        systemRouter = router
        router.registerRouteCallback(
            androidx.core.content.ContextCompat.getMainExecutor(this),
            systemRouteCallback!!,
            android.media.RouteDiscoveryPreference.Builder(
                listOf(ConnectRouteProvider.FEATURE),
                true,
            ).build(),
        )
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        scope.launch {
            dev.lelonio.square.data.RemoteConnect.devices.collect { devices ->
                val items = devices
                    .filterNot { it.isThisPhone }
                    .map { device ->
                        android.media.RouteListingPreference.Item.Builder(device.id).build()
                    }
                runCatching {
                    router.routeListingPreference = android.media.RouteListingPreference.Builder()
                        .setItems(items)
                        .setUseSystemOrdering(true)
                        .setLinkedItemComponentName(
                            android.content.ComponentName(
                                this@PlaybackService,
                                dev.lelonio.square.ui.MainActivity::class.java,
                            ),
                        )
                        .build()
                }.onFailure { android.util.Log.w(TAG, "route listing: $it") }
            }
        }
    }

    private var systemRouter: android.media.MediaRouter2? = null

    /** Nothing to do on a change: the provider publishes, the system draws. */
    private val systemRouteCallback by lazy {
        if (android.os.Build.VERSION.SDK_INT >= 30) object : android.media.MediaRouter2.RouteCallback() {} else null
    }

    /**
     * Carries out a handover chosen in the phone's output switcher.
     *
     * The same two roads as the app's own picker, minus the Web API one: a
     * device elsewhere is told to take the playback over the dealer, after the
     * queue has been republished as something it can resolve; this phone
     * takes it back by resuming the account's track here. See
     * MainViewModel.switchTo and takeBackPlayback, which say why each step is
     * there.
     */
    private suspend fun handleTransferRequest(
        request: dev.lelonio.square.data.RemoteConnect.TransferRequest,
    ) {
        when (request) {
            is dev.lelonio.square.data.RemoteConnect.TransferRequest.To -> {
                var transferred = false
                try {
                    request.check()
                    val position = player.currentPosition.coerceAtLeast(0)
                    transferred = withContext(Dispatchers.IO) {
                        request.check()
                        // With Soloist in front the parked librespot has nothing to publish: its
                        // old song would be loaded, and played, on the device chosen.
                        if (!dev.lelonio.square.data.RemoteConnect.elsewhereActive.value &&
                            !SoloistFront.active.value
                        ) {
                            val before = NativeBridge.stateAcks
                            val republished = runCatching { request.dispatch {
                                NativeBridge.publishContext(position.toInt())
                            } }.getOrDefault(false)
                            if (republished) dev.lelonio.square.data.RemoteConnect.awaitStatePublished(before)
                        }
                        request.check()
                        dev.lelonio.square.data.RemoteConnect.transferTo(request.deviceId, request.lease, request::isLive)
                    }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    currentCoroutineContext().ensureActive()
                } catch (failure: Exception) {
                    android.util.Log.w(TAG, "transfer request refused: ${failure.javaClass.simpleName}")
                } finally { request.done?.complete(transferred) }
            }

            dev.lelonio.square.data.RemoteConnect.TransferRequest.Here -> {
                kotlinx.coroutines.withTimeoutOrNull(PHONE_ACQUISITION_MS) {
                    acquirePlaybackHereOwned { true }
                }
            }
            is dev.lelonio.square.data.RemoteConnect.TransferRequest.HereConfirmed -> {
                i05CompletePhoneAcquisition(request.done, request.isCurrent, PHONE_ACQUISITION_MS) { current ->
                    acquirePlaybackHereOwned(current)
                }
            }
        }
    }

    /** Completion means local playback and its renderer are active on the requested track. */
    private suspend fun acquirePlaybackHereOwned(callerCurrent: () -> Boolean): Boolean {
        val ticket = accountLifecycle.generation
        val command = commandRevision
        fun valid() = activeService === this && session != null && retirement == null && !idleStopRequested &&
            accountLifecycle.current(ticket) && commandRevision == command && callerCurrent()
        if (!valid()) return false
        noteIdleActivity()
        val remote = dev.lelonio.square.data.RemoteConnect.playback.value
            ?: dev.lelonio.square.data.RemoteConnect.here.value ?: return false
        if (remote.uri.isBlank()) return false
        val permit = try { SpotifyNetworkPolicy.capture() }
            catch (_: SpotifyNetworkPolicy.Offline) { return false }
        // S5: with Soloist as this phone's player, "here" is Soloist's device (the app's
        // picker, the output switcher, the watch's «move to phone»).
        soloistLink.handbackDevice(remote.uri)?.let { soloistId ->
            return try { acquireOnSoloist(soloistId, remote, ::valid) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                android.util.Log.w(TAG, "could not move the music to Soloist: ${error.javaClass.simpleName}")
                false
            }
        }
        try {
            accountLifecycle.exclusive {
                if (!valid()) return@exclusive
                if (playerKind != PlayerKind.SPOTIFY) {
                    SpotifyVideoMode.reset()
                    swapPlayerOwned(PlayerKind.SPOTIFY, restore = false)
                }
            }
            if (!valid() || librespot == null) return false
            withContext(Dispatchers.IO) {
                accountLifecycle.requireCurrent(ticket)
                permit.dispatch {
                    if (commandRevision != command || !callerCurrent())
                        throw CancellationException("Transfer intent changed")
                    accountLifecycle.requireCurrent(ticket)
                    NativeBridge.resumeHere(remote.realContext.orEmpty(), remote.uri,
                        remote.positionMs.coerceIn(0, Int.MAX_VALUE.toLong()).toInt())
                }
            }
            if (!valid()) return false
            return i05AwaitPhoneAcquisition(
                valid = { valid() && SpotifyNetworkPolicy.isCurrent(permit.revision) },
                acquired = {
                    val nativeHere = withContext(Dispatchers.IO) {
                        permit.dispatch {
                            !NativeBridge.playbackElsewhere &&
                                org.json.JSONObject(NativeBridge.playingHere())
                                    .optString("trackUri") == remote.uri
                        }
                    }
                    // A cluster saying "phone" or an accepted resume command is insufficient.
                    valid() && I05PhonePlaybackFacts(
                        nativeLocal = nativeHere,
                        spotifySource = playerKind == PlayerKind.SPOTIFY,
                        remoteProjection = librespot?.isRemotePlayback != false,
                        playing = player.isPlaying,
                        mediaId = player.currentMediaItem?.mediaId,
                        rendererActive = audioOutput.readAirPodsRoute().active,
                    ).acquiredFor(remote.uri)
                },
            )
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            android.util.Log.w(TAG, "could not acquire playback here", error)
            return false
        }
    }

    /**
     * The account's music to Soloist's device: Spotify's transfer, which brings
     * the queue and the position with it; if there is nothing to transfer, the
     * song where it was, through Connect's play. Done once Soloist's device is
     * the account's active one and its player is in front. S5.
     */
    private suspend fun acquireOnSoloist(
        soloistId: String,
        remote: dev.lelonio.square.data.RemotePlayback,
        valid: () -> Boolean,
    ): Boolean {
        val queue = RemoteConnect.projection.value.queue.takeIf { it.current?.uri == remote.uri }
        fun wanted() = valid() && soloistLink.handbackDevice(remote.uri) == soloistId
        val permit = try { SpotifyNetworkPolicy.capture() } catch (_: SpotifyNetworkPolicy.Offline) { return false }
        val moved = withContext(Dispatchers.IO) {
            // Asked again before each attempt: the pause between two of them
            // is time enough for another command.
            wanted() && RemoteConnect.transferTo(soloistId, dev.lelonio.square.data.ConnectCommandLease(
                permit, ::wanted, { it() }, requireNativeScope = false))
        }
        if (!valid()) return false
        if (!moved) {
            // Nothing to transfer. The song starts here as any other selection:
            // SoloistPlayer queues what follows it, waits for the sound and gives it
            // back if there is none.
            accountLifecycle.exclusive {
                if (!wanted()) return@exclusive
                if (playerKind != PlayerKind.SOLOIST) swapPlayerOwned(PlayerKind.SOLOIST, restore = false)
                val items = queue?.items ?: listOf(dev.lelonio.square.data.RemoteQueueItem(
                    remote.uri, "", remote.title, remote.artist, remote.album, remote.coverUri))
                player.setMediaItems(items.map { item ->
                    CatalogTrack(item.uri, item.title, item.artist, artworkUrl = item.coverUrl.ifEmpty { null })
                        .toQueueItem(contextUri = remote.realContext)
                }, queue?.index ?: 0, remote.positionMs.coerceAtLeast(0))
                player.prepare()
                player.play()
            }
            if (!valid()) return false
        }
        val taken = kotlinx.coroutines.withTimeoutOrNull(PHONE_ACQUISITION_MS) {
            dev.lelonio.square.data.RemoteConnect.soloistActive.first { it }
        } != null
        if (!taken || !valid()) return false
        if (playerKind != PlayerKind.SOLOIST) {
            accountLifecycle.exclusive {
                if (valid() && playerKind != PlayerKind.SOLOIST) swapPlayerOwned(PlayerKind.SOLOIST, restore = false)
            }
        }
        return valid() && playerKind == PlayerKind.SOLOIST
    }

    /**
     * Which player is behind the session.
     *
     * The Spotify engine, plus one for the music already on the phone — those
     * files belong to no service and the engine cannot open them — and one for
     * the music video Spotify has for a track. So what decides this is not a
     * setting but what is being played; see [ensurePlayerFor].
     */
    private enum class PlayerKind { SPOTIFY, LOCAL, VIDEO, SOLOIST }

    /**
     * Spotify's Soloist (experimental, `:soloist`): the session's player when
     * it is switched on, ready and signed in, librespot parked behind it. See
     * [SoloistLink].
     */
    private val soloistLink by lazy {
        SoloistLink(
            this,
            isDownloaded = { uri -> runCatching { container.downloads.isDownloaded(uri) }.getOrDefault(false) },
            offline = { OfflineMode.active.value },
        )
    }

    private fun observeSoloistReadiness() {
        soloistLink.onFocusChanged = { soloistChanges.trySend(Unit) }
        soloistLink.onRouteChanged = { soloistChanges.trySend(Unit) }
        soloistLink.onPlayFailed = { returnFromFailedPlay(it) }
        librespot?.let(::observeSourceFocus)
        scope.launch {
            combine(soloistLink.playsNow, RemoteConnect.projection, OfflineMode.active) { _, _, _ -> Unit }
                .collect { soloistChanges.trySend(Unit) }
        }
        scope.launch {
            for (change in soloistChanges) {
                // A Player listener can run inside setMediaItems or pause. Recheck
                // after the command has returned and under the account's swap lock.
                yield()
                val ticket = accountLifecycle.generation
                try {
                    accountLifecycle.runCurrent(ticket) { updateSoloistOwned(ticket) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    android.util.Log.w(TAG, "Soloist handover failed", failure)
                }
            }
        }
        // A PC or the watch transferring to Soloist uses the active device's queue.
        // Leave the event pending while an abandoned trial's commands drain.
        scope.launch {
            RemoteConnect.soloistActive.collect { onSoloist ->
                pendingSoloistTransfer = onSoloist && soloistTrial == null
                if (pendingSoloistTransfer) soloistChanges.trySend(Unit)
            }
        }
    }

    /** The PCM and queue deadlines can expire together. Only the current
     * session may hand back, and it must not immediately retry the same Play. */
    private fun returnFromFailedPlay(expected: SoloistPlayer, reason: String? = null) {
        val ticket = accountLifecycle.generation
        val generation = expected.playGeneration
        scope.launch {
            yield() // let Media3 publish the current selection and repeat mode
            accountLifecycle.runCurrent(ticket) {
                if (expected.playGeneration != generation || expected.awaitingFocusResume) return@runCurrent
                if (soloistTrial?.candidate === expected) {
                    interruptSoloistTrial()
                    return@runCurrent
                }
                if (player !== expected) return@runCurrent
                val elsewhere = soloistLink.anotherDevicePlays(expected.localDevice)
                reason?.let(::noteReturn)
                android.util.Log.w(TAG, "S2 return selection to librespot, elsewhere=$elsewhere")
                pendingSoloistTransfer = false
                val afterAGap = soloistSawNoNetwork
                val song = expected.currentMediaItem?.mediaId
                swapPlayerOwned(PlayerKind.SPOTIFY, restore = !elsewhere)
                // Suppress just this occurrence. A natural transition does
                // not increment commandRevision and may try Soloist again.
                if (!elsewhere) failedSoloistSelection = librespot?.let(::sourceSelection)
                if (afterAGap) {
                    if (!elsewhere) endsOnLibrespot(song)
                    soloistLink.restartSilent()
                }
            }
        }
    }

    /** The returns this service decides; SoloistPlayer writes its own. One line each. */
    private fun noteReturn(reason: String) =
        soloistLink.soloist.engine.queueNote("leaving Soloist reason=\"$reason\" to=librespot")

    private fun observeSourceFocus(source: LibrespotPlayer) {
        source.onFocusPause = {
            if (source.awaitingFocusResume) interruptSoloistTrial()
            soloistChanges.trySend(Unit)
        }
        source.resumeElsewhere = {
            soloistChanges.trySend(Unit)
            pendingSoloistTransfer && !retiredTrialEcho() && RemoteConnect.soloistActive.value && soloistLink.playsNow.value
        }
    }

    private fun interruptSoloistTrial() {
        val trial = soloistTrial ?: return
        // The Play can already have made Soloist the active Connect device.
        // Re-evaluate the exact selection on GAIN, after cleanup has finished.
        pendingSoloistTransfer = false
        reclaimSoloistSelection = trial.selection
        failedSoloistSelection = trial.selection
        abortSoloistTrial()
    }

    private val soloistChanges = Channel<Unit>(Channel.CONFLATED)

    private data class SoloistSelection(
        val source: LibrespotPlayer,
        val uri: String,
        val index: Int,
        val count: Int,
        val queueRevision: Long,
        val command: Long,
        /** Which round of the song on «repeat one» (LibrespotPlayer.turn). */
        val turn: Int,
    )
    private data class SoloistTrial(val selection: SoloistSelection, val candidate: SoloistPlayer, val device: String?)
    private var cleaningSource: LibrespotPlayer? = null

    private fun retiredTrialEcho(): Boolean {
        val projection = RemoteConnect.projection.value
        // soloistActive may precede the projection. Never use a PC's URI
        // to classify a new activation of this phone.
        val device = RemoteConnect.soloistDevice ?: projection.activeDeviceId
        val uri = projection.queue.current?.uri.takeIf { projection.activeDeviceId == device }
        return soloistLink.retiredPlays.matches(device, uri)
    }

    private var soloistTrial: SoloistTrial? = null
    private var soloistCleanup: Job? = null
    private var pendingSoloistTransfer = false
    private var reclaimSoloistSelection: SoloistSelection? = null
    private var failedSoloistSelection: SoloistSelection? = null
    // Keep a downloaded occurrence on disk when Wi-Fi comes back mid-song.
    // A new selection or an explicit preference change may try Soloist again.
    private var heldDownload: SoloistSelection? = null
    private var heldChoice: SoloistDownloads? = null
    private var outputSelections = 0

    // A song changes neither player nor quality halfway because of the network
    // (21/12, Alessio): the one that was playing it takes it to its end.
    private data class SoloistSong(val uri: String?, val turn: Int, val choice: SoloistDownloads?)
    private data class LibrespotSong(val uri: String, val turn: Int?, val choice: SoloistDownloads?)

    /** The song Soloist is playing by right: the network and the choices allowed it when it began. */
    private var songOnSoloist: SoloistSong? = null

    /** Goes up each time a song on «repeat one» starts over: for the network it is another song. */
    private var songTurn = 0

    /** The song librespot took over from Soloist for the network's sake; Soloist comes back with the next one. */
    private var songOnLibrespot: LibrespotSong? = null

    /** Since then Soloist has not been back: it may be ready again in the middle of a later song. */
    private var awaySinceNetwork = false

    private fun endsOnLibrespot(uri: String?) {
        songOnLibrespot = uri?.let { LibrespotSong(it, (librespot ?: parkedSpotify)?.turn, soloistLink.downloadChoice) }
        awaySinceNetwork = uri != null
    }

    private fun stillOnLibrespot(selection: SoloistSelection): Boolean {
        // Another round of a song on repeat is another song here: Soloist comes back with it (A-8).
        val held = songOnLibrespot?.takeIf { it.uri == selection.uri && it.turn == selection.turn }
        if (held != null && held.choice == soloistLink.downloadChoice) return true
        songOnLibrespot = null
        if (held != null) {
            // The listener has just chosen otherwise for the songs on the phone: that counts at once.
            awaySinceNetwork = false
            return false
        }
        if (!awaySinceNetwork || selection.source.currentPosition < SONG_BEGUN_MS) return false
        endsOnLibrespot(selection.uri)
        return true
    }

    private suspend fun <T> withOutputSelection(action: suspend () -> T): T {
        SpokenRequest.decided()
        transportIntent()
        // Once the listener names a device, let that transfer finish before an
        // earlier trial can send its last command or the watcher can start another.
        soloistSelection()?.let { failedSoloistSelection = it }
        outputSelections++
        try {
            awaitSoloistCleanup()
            return action()
        } finally {
            outputSelections--
            soloistChanges.trySend(Unit)
        }
    }

    private suspend fun awaitSoloistCleanup() {
        val cleanup = soloistCleanup ?: return
        withTimeoutOrNull(SoloistLink.CLEANUP_MS) { cleanup.join() }
    }

    private fun soloistSelection(): SoloistSelection? {
        val source = librespot ?: return null
        val uri = source.currentMediaItem?.mediaId ?: return null
        val projection = RemoteConnect.projection.value
        val fromTrial = projection.activeDeviceId?.let { source.ignoreRemoteProjection?.invoke(it) } == true
        if (!SoloistLink.TAKEOVER.movesNow(
                dev.lelonio.square.playback.soloist.TakeoverState(
                    hasQueue = source.mediaItemCount > 0,
                    settled = source.canHandOverQueue,
                    librespotInFront = playerKind == PlayerKind.SPOTIFY && !changingPlayer,
                    mirroring = source.isMirroring,
                    accountElsewhere = projection.elsewhere && !fromTrial,
                    soloistTakesCurrent = soloistLink.wantsSoloist(uri),
                ),
            )) return null
        return sourceSelection(source)
    }

    private fun sourceSelection(source: LibrespotPlayer): SoloistSelection? {
        val uri = source.currentMediaItem?.mediaId ?: return null
        return SoloistSelection(source, uri, source.currentMediaItemIndex, source.mediaItemCount,
            source.queueRevision, commandRevision, source.turn)
    }

    /** Runs with the same account lock as a user selection, transfer or logout. */
    private suspend fun updateSoloistOwned(ticket: Long) {
        if (session == null || idleStopRequested || outputSelections > 0 || soloistCleanup?.isActive == true) return

        // Observe the accepted intent after the session command returns.
        // Browsing, queue edits and pauses do not turn warmup into demand.
        val stream = when (val front = player) {
            is LibrespotPlayer -> front.isLocalPlaybackRequested
            is SoloistPlayer -> front.playbackRequested || front.awaitingFocusResume
            else -> false
        }
        val uri = player.currentMediaItem?.mediaId
        val kind = soloistLink.trackKind(uri)
        val downloaded = kind == TrackKind.DOWNLOADED
        val onDisk = downloaded && !soloistLink.canStreamDownload()
        SoloistFront.localReason = when {
            playerKind == PlayerKind.SOLOIST -> null
            downloaded -> FallbackReason.DOWNLOADED_TRACK
            kind == TrackKind.LOCAL_FILE -> FallbackReason.LOCAL_FILE
            else -> null
        }
        val sourceNow = if (downloaded) librespot?.let(::sourceSelection) else null
        val choice = if (downloaded) soloistLink.downloadChoice else null
        if (heldDownload != sourceNow || choice != heldChoice) {
            heldDownload = null
            heldChoice = null
        }
        if (onDisk && stream && sourceNow != null && choice != null) {
            heldDownload = sourceNow
            heldChoice = choice
        }
        soloistLink.playbackDemand(uri.takeIf { stream && heldDownload == null }, kind)

        // The source is paused by Android, not by the listener. Keep it in the
        // session until its resume, then the player event retries this selection.
        if (librespot?.awaitingFocusResume == true) {
            interruptSoloistTrial()
            return
        }
        // Keep the grant with the interrupted output in both directions.
        // The focus callback also wakes us when Soloist has no working socket.
        if ((player as? SoloistPlayer)?.awaitingFocusResume == true) return

        val reclaim = reclaimSoloistSelection
        if (RemoteConnect.soloistActive.value && soloistTrial == null &&
            (pendingSoloistTransfer || reclaim != null) && retiredTrialEcho()
        ) {
            pendingSoloistTransfer = false
            reclaimSoloistSelection = null
            // Never restore the retired index. If the user has since skipped,
            // reclaim the *current* transport, and respect a manual pause.
            if (!RemoteConnect.anotherDeviceNow()) {
                soloistLink.pauseAbandonedTrial()
                librespot?.reclaimAfterSoloist()
            }
            return
        }
        reclaimSoloistSelection = null
        if (pendingSoloistTransfer && soloistTrial == null &&
            RemoteConnect.soloistActive.value && soloistLink.playsNow.value
        ) {
            pendingSoloistTransfer = false
            val current = player as? SoloistPlayer
            if (current != null) current.adoptExternalPlayback()
            else swapPlayerOwned(PlayerKind.SOLOIST, restore = false)
            return
        }
        if (reclaim != null && RemoteConnect.soloistActive.value && !RemoteConnect.anotherDeviceNow() &&
            librespot === reclaim.source && commandRevision == reclaim.command &&
            reclaim.source.queueRevision == reclaim.queueRevision &&
            reclaim.source.currentMediaItemIndex == reclaim.index &&
            reclaim.source.currentMediaItem?.mediaId == reclaim.uri && reclaim.source.isLocalPlaybackRequested
        ) {
            reclaim.source.reclaimAfterSoloist()
            return
        }
        if (playerKind == PlayerKind.SOLOIST) {
            val song = SoloistSong(uri, songTurn, soloistLink.downloadChoice)
            // The song goes on where it is, even when the network now asks for
            // the copy: only its silence takes it away (watchSoloist). Not for a
            // paused one, which nobody hears change, nor for a new choice.
            val goesOn = stream && song == songOnSoloist
            val newQuality = soloistLink.qualityWaits && songOnSoloist != null && song != songOnSoloist
            if (!soloistLink.playsNow.value || onDisk && !goesOn || newQuality) {
                noteReturn(when {
                    onDisk -> "using download"
                    newQuality -> "another quality for this network"
                    else -> "Soloist cannot play now"
                })
                val elsewhere = (onDisk || newQuality) && soloistLink.anotherDevice((player as SoloistPlayer).localDevice)
                swapPlayerOwned(PlayerKind.SPOTIFY, restore = !elsewhere)
                if (onDisk && !elsewhere) {
                    heldDownload = librespot?.let(::sourceSelection)
                    heldChoice = choice
                }
                if ((onDisk && stream || newQuality) && !elsewhere) endsOnLibrespot(uri)
            } else {
                awaySinceNetwork = false
                if (!onDisk) songOnSoloist = song
            }
            return
        }
        val selection = soloistSelection()
        val active = soloistTrial
        if (active != null) {
            if (active.selection != selection || !active.selection.source.isLocalPlaybackRequested) abortSoloistTrial()
            return
        }
        val failed = failedSoloistSelection
        if (failed != null && (librespot !== failed.source || failed.source.queueRevision != failed.queueRevision ||
                commandRevision != failed.command)
        ) failedSoloistSelection = null
        if (selection == null || selection == failedSoloistSelection || selection == heldDownload ||
            stillOnLibrespot(selection)) return

        val source = selection.source
        // Do not install a paused candidate over a recently cancelled
        // trial. A later audible track is free to start a new trial.
        if (!source.isLocalPlaybackRequested && retiredTrialEcho()) return
        // Librespot's timeline is already in playback order, including shuffle.
        val items = (0 until selection.count).map(source::getMediaItemAt)
        // Only a context in its own order is the same list for Soloist: any other goes song by song.
        val context = dev.lelonio.square.playback.soloist.SoloistPlayer.contextOf(items)
            .takeUnless { source.shuffleModeEnabled }
        val candidate = soloistLink.newPlayer(mainLooper)
        try {
            candidate.stageHandover(items, selection.index, source.currentPosition.coerceAtLeast(0), context,
                source.shuffleModeEnabled, source.repeatMode, queue?.shuffleOrder)
            if (!source.isLocalPlaybackRequested) {
                swapPlayerOwned(PlayerKind.SOLOIST, restore = false, preparedSoloist = candidate)
                return
            }
        } catch (failure: Exception) {
            if (player !== candidate) candidate.release()
            failedSoloistSelection = selection
            android.util.Log.w(TAG, "could not install the Soloist queue", failure)
            return
        }

        // Keep librespot in the session while Soloist warms up. A pause, a new track,
        // or a device choice can still act on the same player the listener sees.
        val trial = SoloistTrial(selection, candidate,
            RemoteConnect.soloistDevice ?: soloistLink.soloist.engine.status.value.deviceId)
        soloistTrial = trial
        // Only this instance of Soloist can be an echo of our own trial.
        // A projection from any other Connect device still takes priority.
        source.ignoreRemoteProjection = { deviceId ->
            deviceId.isNotBlank() && (RemoteConnect.isSoloist(deviceId) ||
                deviceId == soloistLink.soloist.engine.status.value.deviceId)
        }
        SoloistProcessFlags.switches.keepSounding(true)
        val beforeWrite = soloistLink.audioWriteRevision
        candidate.startHandover { soloistTrial === trial && source.canSharePlaybackFocus }
        scope.launch {
            val audible = withTimeoutOrNull(SoloistLink.HANDOVER_MS) {
                while (soloistTrial === trial) {
                    if (candidate.audibleSince(beforeWrite) && candidate.reportsPlaying(selection.uri)) {
                        return@withTimeoutOrNull true
                    }
                    delay(50)
                }
                false
            } == true
            accountLifecycle.runCurrent(ticket) {
                if (soloistTrial !== trial) return@runCurrent
                val current = soloistSelection() == selection && source.isLocalPlaybackRequested
                if (current && audible && candidate.takeHandoverFocus()) {
                    soloistTrial = null
                    source.ignoreRemoteProjection = null
                    swapPlayerOwned(PlayerKind.SOLOIST, restore = false, preparedSoloist = candidate)
                } else {
                    if (current) {
                        noteReturn(if (audible) "audio focus refused" else "trial without sound")
                        failedSoloistSelection = selection
                        reclaimSoloistSelection = selection
                    }
                    abortSoloistTrial()
                }
            }
        }
    }

    /** Since music was last heard from Soloist with a network there, there has been none for a while. */
    private var soloistSawNoNetwork = false

    /** The network was lost since the last look of [watchSoloist], which may find it there again and think nothing of it. */
    private var networkBlinked = false

    /** Asks the account who has the music now ([AccountWord]). A field for the tests. */
    private var accountAnew: suspend () -> Boolean = { AccountWord.anew() }

    /** A list, and songs by name, as Spotify has them; and what the engine says it plays. Fields for the tests. */
    private var songsOf: suspend (String) -> List<CatalogTrack> = { uri -> container.activeBackend.tracksOf(uri) }
    private var songsNamed: suspend (List<String>, SpotifyNetworkPolicy.Permit?) -> List<CatalogTrack> = { uris, permit ->
        if (permit == null) dev.lelonio.square.data.Catalog.tracks(uris) else dev.lelonio.square.data.Catalog.tracks(uris, permit)
    }
    private var engineSays: () -> String = { NativeBridge.playingHere() }

    /** When the account last answered that question, and the question on its way. */
    private var accountSaidAt = 0L
    private var accountQuestion: Job? = null

    /** Soloist is to be left, and the account has not said yet that the music may go on here: a wait like the others (A2-3). */
    private var leavingUnanswered = false

    /**
     * Whether the account has said who has the music after [since]; asked if it
     * has not. Nothing starts by itself after a gap before that (A-6).
     */
    private fun accountSaidSince(since: Long): Boolean {
        if (accountSaidAt > since) return true
        if (accountQuestion?.isActive != true) accountQuestion = scope.launch {
            if (accountAnew()) accountSaidAt = android.os.SystemClock.elapsedRealtime() else delay(ACCOUNT_AGAIN_MS)
        }
        return false
    }

    /**
     * While Soloist is in front: is it heard, and if not, what then (R-6 and the
     * silent half of R-5)? [SoloistSilence] decides; here it is asked, more
     * often while the network is away or the copy is due, since what it finds
     * then is the end of the music in memory. Ends by itself with [front].
     */
    private fun watchSoloist(front: SoloistPlayer) {
        val silence = SoloistSilence(android.os.SystemClock::elapsedRealtime)
        songOnSoloist = null
        soloistSawNoNetwork = false
        networkBlinked = false
        leavingUnanswered = false
        scope.launch {
            var written = -1L
            // The last moment with music, or without a network: what the account said before it is old.
            var gapAt = android.os.SystemClock.elapsedRealtime()
            var lastAt = 0L
            // The stop being asked about, and when the asking began.
            var stop: Long? = null
            var stopAskedAt = 0L
            // The song, the network it began on, and whether it is on another since (D-1).
            var song: String? = null
            var songNetwork = soloistLink.networkNow
            var networkMoved = false
            var command = commandRevision
            while (player === front) {
                // The phone may have slept through the end of the wait: looked at before anything resumes.
                endOverdueWait()
                val network = soloistLink.networkPresent
                // Past the end of a song, the one that is to come (A-1).
                val uri = front.awaitedSong
                val copy = soloistLink.trackKind(uri) == TrackKind.DOWNLOADED
                val wantsCopy = copy && !soloistLink.canStreamDownload()
                val heard = soloistLink.audioWriteRevision
                if (!network || networkBlinked) soloistSawNoNetwork = true
                else if (heard != written) soloistSawNoNetwork = false
                networkBlinked = false
                if (heard != written || !network) gapAt = android.os.SystemClock.elapsedRealtime()
                written = heard
                if (uri != song) {
                    song = uri
                    songNetwork = soloistLink.networkNow
                    networkMoved = false
                } else if (soloistLink.networkNow != songNetwork) networkMoved = true
                if (stop != front.stopInDoubt) stopAskedAt = android.os.SystemClock.elapsedRealtime()
                stop = front.stopInDoubt
                stop?.let { settleStop(front, since = it, askedAt = stopAskedAt, networkMoved) }
                // A PC may have the music by now: then it stays there, and this phone shows it.
                if (network && front.waitsToResume && front.stopInDoubt == null && accountSaidSince(gapAt)) {
                    if (soloistLink.anotherDevicePlays(front.localDevice)) leaveSilentSoloist(front, forCopy = false)
                    else front.resumeStarved()
                }
                // Nobody says that a song on repeat has started over: its place does.
                val at = front.currentPosition
                if (front.repeatMode == Player.REPEAT_MODE_ONE && command == commandRevision &&
                    lastAt > at + SONG_AGAIN_MS && at < SONG_AGAIN_MS
                ) {
                    songTurn++
                    soloistChanges.trySend(Unit)
                }
                lastAt = at
                command = commandRevision
                val found = silence.update(SoloistSilence.Facts(
                    wanted = front.playbackRequested && !front.awaitingFocusResume,
                    written = heard, network = network, copy = copy, copyPreferred = wantsCopy,
                    starting = front.awaitingPlayback,
                ))
                // A pause of somebody's is not to be answered with a copy: it is settled in a moment.
                val step = if (front.stopInDoubt != null) SoloistSilence.Step.NOTHING else found
                if (step == SoloistSilence.Step.LEAVE || step == SoloistSilence.Step.WAIT && !network) front.goToAwaitedSong()
                front.waitingForNetwork = step == SoloistSilence.Step.WAIT
                keepWidgetClock()
                // The copy needs nobody's leave: it is this phone's, and the engine does not put it over a PC.
                leavingUnanswered = step == SoloistSilence.Step.LEAVE && !copy && !accountSaidSince(gapAt)
                noteWaiting()
                if (step == SoloistSilence.Step.LEAVE && !leavingUnanswered) leaveSilentSoloist(front, forCopy = copy)
                val closely = front.playbackRequested &&
                    (!network || wantsCopy || step != SoloistSilence.Step.NOTHING || front.waitsToResume)
                delay(if (closely) SOLOIST_WATCH_MS else SOLOIST_WATCH_IDLE_MS)
            }
        }
    }

    /**
     * Soloist stopped after a silence, with a network there (A2-6): who stopped
     * it? An account that answers within [SOMEBODYS_STOP_MS] is one that can be
     * reached, and so could whoever pressed pause on a PC while a song was
     * loading. No answer, or a network that has been away since the last music,
     * is the gap. So is one that has changed during the song: out of the house
     * on a Wi-Fi that brought nothing any more, Android goes over to mobile data
     * without a word, the account answers at once from there, and the music
     * stayed still for good (D-1, 22/12). A pause to press twice costs less.
     */
    private fun settleStop(front: SoloistPlayer, since: Long, askedAt: Long, networkMoved: Boolean) {
        if (soloistSawNoNetwork || networkMoved) return front.stopWasTheGap()
        val said = accountSaidSince(since)
        val took = (if (said) accountSaidAt else android.os.SystemClock.elapsedRealtime()) - askedAt
        when {
            took >= SOMEBODYS_STOP_MS -> front.stopWasTheGap()
            said -> front.believeStop()
        }
    }

    /** The song goes on from librespot, from where the music stopped: its copy, or the same stream asked for anew. */
    private suspend fun leaveSilentSoloist(front: SoloistPlayer, forCopy: Boolean) {
        val ticket = accountLifecycle.generation
        accountLifecycle.runCurrent(ticket) {
            // A pause, a call or another choice may have come while waiting for the lock.
            if (player !== front || !front.playbackRequested || front.awaitingFocusResume) return@runCurrent
            val elsewhere = soloistLink.anotherDevicePlays(front.localDevice)
            val song = front.currentMediaItem?.mediaId
            noteReturn((if (forCopy) "no more music, using download" else "silent") + " network=${soloistLink.networkPresent}")
            pendingSoloistTransfer = false
            swapPlayerOwned(PlayerKind.SPOTIFY, restore = !elsewhere)
            if (!elsewhere) {
                endsOnLibrespot(song)
                if (forCopy) {
                    heldDownload = librespot?.let(::sourceSelection)
                    heldChoice = soloistLink.downloadChoice
                }
            } else {
                // The music is the other device's, and librespot shows it: nothing changes there, and nobody else says
                // that the wait is over. «The song does not load» stayed over that one, paused.
                noteWaiting()
            }
            // It did not get over the change of network by itself: a new run reads the new name servers.
            if (!forCopy || soloistLink.networkPresent) soloistLink.restartSilent()
        }
    }

    /** Android's word on the network, for what is said while librespot is in front ([watchForNetwork]). */
    @Volatile private var networkWorks = true
    private var waitingLock: android.os.PowerManager.WakeLock? = null

    /**
     * «In attesa della rete»: the music is wanted, none comes, and a network is
     * what is missing. With a network there it says that the song does not load,
     * which is the truth of it (B-10).
     *
     * One wait goes from the last music heard, or the last command of
     * somebody's ([waitAnew]), to the next music, or to a pause, however many
     * tries it holds. The phone is kept awake for its first
     * minutes, or the music would not start again before somebody turned the
     * screen on; once for each wait, not for each try, which on a network that
     * lets nothing through kept it awake for good (A-12). And it has an end
     * ([NetworkWait.LIMIT_MS]), past which even music that does come is late.
     */
    private fun noteWaiting(last: NetworkWait.Ended? = NetworkWait.ended) {
        if (endOverdueWait()) return
        val front = player
        val wanted = when (front) {
            is SoloistPlayer -> front.playbackRequested && !front.awaitingFocusResume
            is LibrespotPlayer -> front.isLocalPlaybackRequested
            else -> false
        }
        val waits = wanted && when (front) {
            is SoloistPlayer -> front.waitingForNetwork || front.waitsToResume && front.stopInDoubt == null || leavingUnanswered
            is LibrespotPlayer -> front.waitingForSong ||
                !networkWorks && front.playbackState == Player.STATE_BUFFERING && !isOnThePhone(front)
            else -> false
        }
        val heard = when (front) {
            is SoloistPlayer -> soloistLink.soloist.audioBridge.quietMs < SoloistSilence.DRY_MS
            else -> front.isPlaying
        }
        // A call or an alarm holds the music, and not the time of its wait (A2-11).
        val interrupted = heldByACall(front)
        if (heard || !wanted && !interrupted) endWait() else if (waits && waitingSince == 0L) beginWait()
        var missing = if (waits) missingNow() else null
        // The network is named only after a silence: a song a moment late asks for nothing. Said once, it stays.
        if (missing == NetworkWait.Missing.NETWORK && NetworkWait.missing.value == null &&
            (waitingSince == 0L || quietLeft() > 0)) missing = null
        // Music of another kind: a file, the song's video, the same song on a PC.
        val other = when (front) {
            is SoloistPlayer -> false
            is LibrespotPlayer -> front.isRemotePlayback && front.isPlaying
            else -> front.playWhenReady
        }
        // With no song at all the queue is still on its way: a service that has just started again (see [NetworkWait.ended]).
        val ended = last?.takeIf { !wanted && !other && front.currentMediaItem?.mediaId.let { song -> song == null || song == it.song } }
        val line = NetworkWait.lineOf(missing, ended)?.let(::wordsOf)
        parkedSpotify?.statusLine = null
        when (front) {
            is SoloistPlayer -> front.statusLine = line
            is LibrespotPlayer -> front.statusLine = line
        }
        NetworkWait.set(missing, ended)
    }

    private fun missingNow(): NetworkWait.Missing {
        val front = player
        val there = if (front is SoloistPlayer) soloistLink.networkPresent else networkWorks || isOnThePhone(front)
        return if (there) NetworkWait.Missing.SONG else NetworkWait.Missing.NETWORK
    }

    /** A song that is on the phone asks nothing of the network: its short load is no wait for one. */
    private fun isOnThePhone(front: Player) =
        soloistLink.trackKind(front.currentMediaItem?.mediaId) == TrackKind.DOWNLOADED

    /**
     * How much longer the silence has to last before the network is named. Soloist says when its music last went out,
     * a second and more before the service takes the silence for a wait; librespot's is counted from the wait.
     */
    private fun quietLeft(): Long {
        val quiet = if (player is SoloistPlayer) soloistLink.soloist.audioBridge.quietMs
            else android.os.SystemClock.elapsedRealtime() - waitingSince
        return (SAY_AFTER_MS - quiet).coerceAtLeast(0)
    }

    /** Looks again once the silence is long enough to be named. */
    private var waitSay: Job? = null

    /** Since when the music wanted has not come, on the clock that goes on while the phone sleeps; 0 when it has. */
    private var waitingSince = 0L
    private var waitEnd: Job? = null

    /** The phone may sleep before the end ([WAIT_AWAKE_MS]), and a delay stands still while it does: looked at every
     * second it is awake, the wait ends, and says how, as soon as somebody turns the screen on. */
    private fun beginWait() {
        waitingSince = android.os.SystemClock.elapsedRealtime()
        stayAwake(WAIT_AWAKE_MS)
        waitEnd = scope.launch {
            while (!endOverdueWait()) delay(WAIT_LOOK_MS)
        }
        waitSay = scope.launch {
            // Never at once: this is called from noteWaiting itself.
            delay(quietLeft().coerceAtLeast(1))
            noteWaiting()
        }
    }

    /**
     * Somebody has asked for something: they are there, and the wait begins from now (Alessio, 22/12). Called for what
     * comes through the session, from the app, the headphones, the notification, the watch or a car, and for a gesture
     * of the AirPods: never for what is tried by itself, a call, or a network that comes and goes.
     */
    private fun waitAnew() {
        if (waitingSince == 0L) return
        endWait()
        beginWait()
    }

    private fun endWait() {
        if (waitingSince == 0L) return
        waitingSince = 0L
        waitEnd?.cancel()
        waitSay?.cancel()
        stayAwake(0)
    }

    private fun waitIsOver() = waitingSince != 0L &&
        android.os.SystemClock.elapsedRealtime() - waitingSince >= NetworkWait.LIMIT_MS

    /** True when the wait had gone on for too long, and has ended here: nothing is to start by itself any more. */
    private fun endOverdueWait(): Boolean {
        if (!waitIsOver()) return false
        android.util.Log.i(TAG, "no music for ${NetworkWait.LIMIT_MS / 60_000} minutes: it is not waited for any longer")
        val missing = NetworkWait.missing.value ?: missingNow()
        endWait()
        pauseApplicationPlayer()
        noteWaiting(NetworkWait.Ended(player.currentMediaItem?.mediaId, missing))
        return true
    }

    /** The one line about the wait, for the notification and the locked screen. */
    private fun wordsOf(line: NetworkWait.Line): String = container.language.wrap(this).getString(line.words)

    /**
     * What the notification and the widget say changes with nothing changing in the player: a
     * setting of the watch, the wait for the network. Media3 draws it again for
     * its own reasons only; `onUpdateNotification`, called from here, was a
     * mark and no more (A-4, 22/12).
     */
    private fun redrawNotificationWhenItsWordsChange() {
        scope.launch { container.wearBridge.notificationRefresh.collect { triggerNotificationUpdate() } }
        scope.launch {
            NetworkWait.line.drop(1).collect {
                triggerNotificationUpdate()
                pushWidget()
            }
        }
    }

    private fun stayAwake(ms: Long) {
        runCatching {
            val lock = waitingLock ?: getSystemService(android.os.PowerManager::class.java)
                .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "fluidify:rete")
                .also { it.setReferenceCounted(false); waitingLock = it }
            if (ms > 0) lock.acquire(ms) else if (lock.isHeld) lock.release()
        }.onFailure { android.util.Log.w(TAG, "wake lock: ${it.javaClass.simpleName}") }
    }

    private fun abortSoloistTrial() {
        val trial = soloistTrial ?: return
        val soloistWasActive = RemoteConnect.soloistActive.value
        trial.device?.let { soloistLink.retiredPlays.add(it, trial.selection.uri) }
        cleaningSource = trial.selection.source
        soloistTrial = null
        trial.candidate.release()
        soloistCleanup = scope.launch {
            try {
                val stopped = withTimeoutOrNull(SoloistLink.CLEANUP_MS) {
                    trial.candidate.awaitCommandsStopped()
                    true
                } == true
                // Give a new transfer priority over the abandoned trial's pause and reclaim.
                if (RemoteConnect.soloistActive.value && (!soloistWasActive || trial.device != null)) {
                    pendingSoloistTransfer = true
                }
                if (stopped && !pendingSoloistTransfer) soloistLink.pauseAbandonedTrial()
            } finally {
                cleaningSource = null
                trial.selection.source.ignoreRemoteProjection = null
                SoloistProcessFlags.switches.keepSounding(false)
                soloistChanges.trySend(Unit)
            }
        }
    }

    private var playerKind = PlayerKind.SPOTIFY
    private var videoNetworkPermit: SpotifyNetworkPolicy.Permit? = null
    private var videoOwnerAlive = java.util.concurrent.atomic.AtomicBoolean(false)
    private var videoNetworkOwner: () -> Boolean = { false }

    /**
     * The Spotify player while a local file is in front of it.
     *
     * Kept rather than released because releasing it stops the engine, and the
     * engine is what every catalogue read goes through: a phone playing an mp3
     * would otherwise have no library.
     */
    private var parkedSpotify: LibrespotPlayer? = null

    /**
     * Swaps between the song and its video, keeping the position.
     *
     * The manifest and the licence both come from the engine's own token: the
     * app's sign-in lapses while playback goes on working, and a video that
     * stops working on those days would be a video nobody trusts.
     */
    private suspend fun playVideoRequest(request: SpotifyVideoMode.Request) {
        val ticket = accountLifecycle.generation
        val command = commandRevision
        fun currentCommand() = activeService === this && session != null && retirement == null &&
            !idleStopRequested && accountLifecycle.current(ticket) &&
            commandRevision == command && SpotifyVideoMode.isCurrent(request)
        if (!currentCommand()) return
        when (request) {
            is SpotifyVideoMode.Request.Watch -> {
                val selection = request.selection ?: return
                fun currentSelection() = currentCommand() && videoSelection() == selection
                val lease = I05PlaybackRequestLease(::currentSelection)
                lease.requireCurrent()
                val playing = player.currentMediaItem ?: return
                val videoPermit = SpotifyNetworkPolicy.capture()
                var file: java.io.File? = null
                var installed = false
                try {
                    val token = lease.await {
                        withContext(Dispatchers.IO) { videoPermit.dispatch { NativeBridge.accessToken() } }
                    }
                    if (token == null) error("the engine has no token")
                    val manifest = lease.await {
                        dev.lelonio.square.backend.spotify.SpotifyVideo
                            .manifest(request.fileId, token, videoPermit)
                    }
                    // Allocate before the cancellable write so even a cancelled result has an owner.
                    val manifestFile = cacheDir.resolve("video-${request.revision}.mpd")
                    file = manifestFile
                    lease.await {
                        withContext(Dispatchers.IO) { manifestFile.writeText(manifest.toMpd()) }
                    }
                    val item = androidx.media3.common.MediaItem.Builder()
                        .setUri(android.net.Uri.fromFile(manifestFile))
                        .setMediaId(selection.mediaId)
                        .setMediaMetadata(playing.mediaMetadata)
                        .setMimeType(androidx.media3.common.MimeTypes.APPLICATION_MPD)
                        .setDrmConfiguration(
                            androidx.media3.common.MediaItem.DrmConfiguration
                                .Builder(androidx.media3.common.C.WIDEVINE_UUID)
                                .setLicenseUri(manifest.licenseUrl())
                                .setLicenseRequestHeaders(mapOf("authorization" to "Bearer $token"))
                                .build(),
                        )
                        .build()
                    accountLifecycle.exclusive {
                        // Includes the wait for account ownership. Only Spotify can be parked here;
                        // that swap branch does not suspend or tear down the native engine.
                        lease.requireCurrent()
                        videoPermit.check()
                        showVideoOwned(item, manifest, request.positionMs, selection.playWhenReady, videoPermit, ticket) {
                            if (!currentCommand()) throw CancellationException("Video command changed")
                        }
                        installed = true
                    }
                } finally {
                    if (!installed) file?.delete()
                }
            }
            is SpotifyVideoMode.Request.Skip, is SpotifyVideoMode.Request.Listen, is SpotifyVideoMode.Request.Ended -> {
                if (playerKind != PlayerKind.VIDEO) return
                accountLifecycle.exclusive {
                    if (!currentCommand() || playerKind != PlayerKind.VIDEO) return@exclusive
                    leaveVideoOwned(request, ::currentCommand)
                }
            }
        }
    }

    /**
     * Puts [item], a song's video, in the place of the song, with the account's
     * lock. The song's player is parked behind it with its queue. [admitted] is
     * asked last, and throws if somebody has chosen otherwise meanwhile.
     */
    private suspend fun showVideoOwned(item: androidx.media3.common.MediaItem, manifest: VideoManifest?, at: Long, play: Boolean,
        permit: SpotifyNetworkPolicy.Permit, ticket: Long, admitted: () -> Unit) {
        videoNetworkPermit = permit
        videoOwnerAlive.set(false)
        videoOwnerAlive = java.util.concurrent.atomic.AtomicBoolean(true)
        val owner = videoOwnerAlive
        videoNetworkOwner = { owner.get() && accountLifecycle.current(ticket) }
        (player as? SoloistPlayer)?.let { soloist ->
            // Silent, and then parked with the queue Soloist was playing: the video shows
            // that queue, and gives it back ([leaveVideoOwned]).
            soloist.pause()
            swapPlayerOwned(PlayerKind.SPOTIFY, restore = true)
        }
        swapPlayerOwned(PlayerKind.VIDEO, restore = false)
        permit.admit {
            admitted()
            player.setMediaItem(item)
            player.prepare()
            player.seekTo(at)
            // Switching the picture does not turn a paused selection into PLAY.
            player.playWhenReady = play
            SpotifyVideoMode.setManifest(manifest)
            SpotifyVideoMode.setEnabled(true)
        }
        parkedSpotify?.let { spotify ->
            VideoPlaybackQueue.show(VideoQueueOwner(spotify, ticket,
                handOver = ::handOverVideoQueue, changed = ::savePlayback))
        }
    }

    /**
     * From the video back to the song: the same one at the same place, or the
     * one the skip or the end of the video leads to, on the player that would
     * play it now. Soloist takes its queue back directly (R-10), without a few
     * seconds of librespot in between.
     */
    private suspend fun leaveVideoOwned(request: SpotifyVideoMode.Request, current: () -> Boolean) {
        val parked = parkedSpotify ?: return
        val to = afterVideo(request, parked, player.currentPosition.coerceAtLeast(0), player.playWhenReady)
        val uri = if (to.index in 0 until parked.mediaItemCount) parked.getMediaItemAt(to.index).mediaId else null
        if (uri != null && soloistLink.wantsSoloist(uri)) {
            val items = (0 until parked.mediaItemCount).map(parked::getMediaItemAt)
            val candidate = soloistLink.newPlayer(mainLooper)
            try {
                candidate.stageHandover(items, to.index, to.positionMs,
                    SoloistPlayer.contextOf(items).takeUnless { parked.shuffleModeEnabled },
                    parked.shuffleModeEnabled, parked.repeatMode, queue?.shuffleOrder)
                swapPlayerOwned(PlayerKind.SOLOIST, restore = false, preparedSoloist = candidate)
            } finally { if (player !== candidate) candidate.release() }
            if (current() && to.play) player.play()
            return
        }
        swapPlayerOwned(PlayerKind.SPOTIFY, restore = true)
        if (!current()) return
        player.seekTo(to.index, to.positionMs)
        player.playWhenReady = to.play
    }

    private fun handOverVideoQueue(snapshot: DisplayedPlaybackQueue, selected: (androidx.media3.common.Player) -> Unit) {
        val ticket = accountLifecycle.generation
        scope.launch {
            accountLifecycle.runCurrent(ticket) {
                if (!snapshot.isCurrent() || playerKind != PlayerKind.VIDEO) return@runCurrent
                swapPlayerOwned(PlayerKind.SPOTIFY, restore = false)
                selected(player)
            }
        }
    }

    /**
     * Puts the right player behind the session for what is about to play.
     *
     * Called before a queue is handed over, because a local file arriving at
     * the Spotify engine is a track it cannot fetch and a Spotify URI arriving
     * at the local player is a file that is not there. Returns having swapped
     * only when it had to: the ordinary case is a queue of the same kind as the
     * last one, which is nothing at all.
     */
    suspend fun ensurePlayerFor(firstUri: String?) {
        transportIntent()
        // Note on starting with the local player, which this deliberately does
        // not do: the Spotify engine is started by the player that needs it,
        // and everything the catalogue does needs it too. Coming up with the
        // local player behind the session left the engine unstarted, so the
        // library sat on its spinner for ever while a local file played.
        // Startup now restores the local timeline after starting that engine.
        val wanted = if (firstUri != null && dev.lelonio.square.data.LocalLibrary.isLocal(firstUri)) {
            PlayerKind.LOCAL
        } else if (soloistLink.wantsSoloist(firstUri)) {
            // A download, a local file or no network stays on librespot (S4).
            PlayerKind.SOLOIST
        } else {
            PlayerKind.SPOTIFY
        }
        // A song chosen anew owes nothing to the one the network had moved. Chosen while Soloist
        // waits to start again for this network, it is librespot's to its end.
        songOnLibrespot = null
        awaySinceNetwork = false
        if (wanted == PlayerKind.SPOTIFY && firstUri != null && soloistLink.playsNow.value &&
            (soloistLink.qualityWaits || !soloistLink.networkPresent)
        ) endsOnLibrespot(firstUri)
        if (wanted == playerKind) return

        // Nothing to put back: the queue that caused this swap is about to be
        // set on the new player by the session itself.
        swapPlayer(wanted, restore = false)
    }

    private fun buildPlayer(
        kind: PlayerKind,
    ): androidx.media3.common.Player = when (kind) {
        PlayerKind.LOCAL -> {
            librespot = null
            playerKind = kind
            LocalPlayerFactory.create(playbackHost).also { built ->
                built.addListener(SkipBrokenFiles(built) {
                    android.widget.Toast.makeText(this, container.language.wrap(this)
                        .getString(dev.lelonio.square.R.string.rete_file_non_leggibile), android.widget.Toast.LENGTH_SHORT).show()
                })
            }
        }

        // The video is an ordinary ExoPlayer: what makes it a video is the
        // media item it is given, which carries the DASH manifest and the
        // licence to decrypt it. See SpotifyVideo.
        PlayerKind.VIDEO -> {
            librespot = null
            playerKind = kind
            // The same sink as everything else that is not the engine, which is
            // where the app's own karaoke and the music light live.
            val renderers = LocalPlayerFactory.renderers(playbackHost)
            val mediaSources = androidx.media3.exoplayer.source.DefaultMediaSourceFactory(this)
                .setDataSourceFactory(SpotifyMediaDataSource.factory(this, videoNetworkPermit, videoNetworkOwner))
                .setDrmSessionManagerProvider(androidx.media3.exoplayer.drm.DefaultDrmSessionManagerProvider().apply {
                    setDrmHttpDataSourceFactory(SpotifyMediaDataSource.factory(this@PlaybackService, videoNetworkPermit, videoNetworkOwner))
                })
            androidx.media3.exoplayer.ExoPlayer.Builder(this, renderers)
                .setMediaSourceFactory(mediaSources)
                .setLooper(playbackHost.looper)
                .setHandleAudioBecomingNoisy(true)
                .setAudioAttributes(
                    androidx.media3.common.AudioAttributes.Builder()
                        .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                        .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    /* handleAudioFocus = */ false,
                )
                .build()
                .let { LocalPlayerFactory.trackFocus(it, this, renderers) }
                .also { built ->
                    // A video that ends is a song that ended.
                    //
                    // This player holds one item — the video — and knows
                    // nothing about the queue, so reaching the end of it left
                    // the app sitting in silence on the last frame while a
                    // whole queue waited behind it. What happens instead is
                    // what happens when a song finishes: back to the audio
                    // player, on to the next track.
                    built.addListener(object : androidx.media3.common.Player.Listener {
                        override fun onPlaybackStateChanged(state: Int) {
                            if (state == androidx.media3.common.Player.STATE_ENDED) leave { SpotifyVideoMode.Request.Ended() }
                        }

                        // A video that cannot go on, most often for want of a network: the song
                        // from the same place, which knows how to wait for one, or has a copy
                        // (A-15). The player of the video only stopped, and nothing came after.
                        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                            android.util.Log.w(TAG, "the video cannot go on: ${error.errorCodeName}")
                            leave { SpotifyVideoMode.Request.Listen(built.currentPosition.coerceAtLeast(0)) }
                        }

                        private fun leave(request: () -> SpotifyVideoMode.Request) {
                            if (playerKind != PlayerKind.VIDEO || player !== built) return
                            scope.launch {
                                if (player !== built || playerKind != PlayerKind.VIDEO) return@launch
                                runCatching {
                                    playVideoRequest(request())
                                }.onFailure {
                                    android.util.Log.w(TAG, "after the video: $it")
                                }
                            }
                        }
                    })
                }
        }

        PlayerKind.SPOTIFY -> buildSpotifyPlayer()

        // No effect is ever applied to it: its audio never reaches AudioOutput.
        PlayerKind.SOLOIST -> {
            librespot = null
            playerKind = kind
            soloistLink.newPlayer(mainLooper)
        }
    }

    /**
     * Builds the Spotify player and wires up everything the native engine
     * needs: the sink it writes into, and the JNI context.
     */
    private fun buildSpotifyPlayer(): androidx.media3.common.Player {
        val built = container.spotifyBackend.createPlayer(playbackHost) as LibrespotPlayer
        librespot = built
        observeSourceFocus(built)

        // Another client pointing this device at a track of its own; see
        // LibrespotPlayer.onUnknownTrack.
        bindAccountCallbacks(built, accountLifecycle.generation)
        // What came of a handshake, whenever one is made; see onSessionOutcome.


        NativeBridge.initContext(this)
        // Before connectEngine: the sink is built as soon as playback starts
        // and has nowhere to write without it.
        NativeBridge.setAudioOutput(audioOutput)

        playerKind = PlayerKind.SPOTIFY
        return built
    }

    private fun bindAccountCallbacks(engine: LibrespotPlayer, ticket: Long) {
        engine.onUnknownTrack = { uri -> scope.launch { adoptPlayingTrack(uri, ticket) } }
        // Parked behind a file or a video, it may still be started from a PC (R-1).
        engine.onEnginePlaying = { uri ->
            phoneVolume.onPlaying()
            // A song that starts over changes nothing Media3 tells of, and may be Soloist's to play.
            if (engine === librespot) soloistChanges.trySend(Unit)
            if (engine === parkedSpotify && playerKind != PlayerKind.SOLOIST) scope.launch {
                yield() // the event that says so is still being applied
                // Or it is the last word of the song paused a moment ago to make room for the file.
                val since = android.os.SystemClock.elapsedRealtime() - parkedAt
                if (since < PARKED_ECHO_MS) delay(PARKED_ECHO_MS - since)
                accountLifecycle.runCurrent(ticket) { bringEngineForward(engine, uri) }
            }
        }
        engine.onWaitingForSong = { noteWaiting() }
        engine.waitIsOver = ::endOverdueWait
        engine.onSongEnded = { if (engine === player) songsEnded++ }
        engine.onConnectVolume = { raw -> if (librespot === engine) phoneVolume.onConnect(raw) }
        engine.onSession = { outcome ->
            val revision = SpotifyNetworkPolicy.revision
            scope.launch { accountLifecycle.runCurrent(ticket) {
                if (SpotifyNetworkPolicy.isCurrent(revision)) onSessionOutcome(outcome)
            } }
        }
    }

    /** The volume another device sees and moves, while librespot plays here (R-11). */
    private val phoneVolume by lazy { ConnectPhoneVolume(this, scope) }

    /** When the engine was last parked behind a file or a video, paused. */
    private var parkedAt = 0L

    /**
     * The engine plays although a file or a video is in front: somebody chose a
     * song on this phone from another device (R-1). One thing plays, and it is
     * what was chosen last: the engine comes to the front, the file stops, and
     * the notification and the headset command what is heard.
     */
    private suspend fun bringEngineForward(engine: LibrespotPlayer, uri: String) {
        if (engine !== parkedSpotify || !engine.isLocalPlaybackRequested ||
            playerKind != PlayerKind.LOCAL && playerKind != PlayerKind.VIDEO
        ) return
        android.util.Log.i(TAG, "the engine was started from another device: it comes to the front")
        swapPlayerOwned(PlayerKind.SPOTIFY, restore = false)
        // On its own: it reads, and this holds the account's lock.
        val ticket = accountLifecycle.generation
        if (queue?.items.orEmpty().none { it.uri == uri }) scope.launch { adoptPlayingTrack(uri, ticket) }
    }

    /** The service owns this even while bound and while Spotify is parked. */
    private suspend fun tearDownAccount() {
        dev.lelonio.square.playback.soloist.Soloist.awaitAccountCleanup()
        soloistLink.playbackDemand(null)
        heldDownload = null
        heldChoice = null
        SoloistFront.localReason = null
        abortSoloistTrial()
        soloistLink.retiredPlays.clear()
        reclaimSoloistSelection = null
        pendingSoloistTransfer = false
        songOnSoloist = null
        songOnLibrespot = null
        closeNativePolicyBinding()
        engineUp = false
        sleepJob?.cancel()
        stopObservingForSaving()
        val spotify = librespot ?: parkedSpotify
        spotify?.onSession = null
        spotify?.onUnknownTrack = null
        spotify?.onEnginePlaying = null
        pauseApplicationPlayer()
        spotify?.recordAirPodsApplicationCommand()
        spotify?.pause()
        stopService(Intent(this, dev.lelonio.square.download.DownloadService::class.java))
        // Never time out this join: JNI must have returned before native shutdown.
        container.downloadQueue.stopAndJoin()
        container.wearBridge.files.stopAndJoin()
        // Soloist in front: let go first (librespot reports listens again, no handover left
        // running), and the player is emptied whatever it is: a failure here used to stop the
        // whole teardown with the old account's queue still showing.
        val soloistInFront = playerKind == PlayerKind.SOLOIST
        if (soloistInFront) soloistLink.onSoloistLeft()
        runCatching {
            player.stop()
            player.clearMediaItems()
        }
        spotify?.clearForRestart()
        spotify?.shutdownEngineOnRelease = false
        if (engineStarted) withContext(Dispatchers.IO) { closeNativePolicyBinding(); NativeBridge.shutdown() }
        if (player === spotify) detachAirPodsPlayer()
        spotify?.release()
        engineStarted = false
        parkedSpotify = null
        if (librespot != null || soloistInFront) {
            if (soloistInFront) runCatching { player.release() }
            librespot = null
            player = buildSpotifyPlayer()
            session?.player = attachAirPodsPlayer()
            container.wearBridge.attach(session?.player ?: player)
        }
        playbackStore.clear()
        adoptedContext = null
        describedQueue.clear()
        dev.lelonio.square.data.RemoteConnect.clear()
        slowLink = false
        slowTicks = 0
        OfflineMode.setNoSession(true)
        OfflineMode.setSlow(false)
        // Native start can write a credential after the UI's immediate clear.
        dev.lelonio.square.auth.EngineCredentials.clear(this)
    }

    private suspend fun releaseSpotifyOwned(stale: LibrespotPlayer) {
        closeNativePolicyBinding()
        stale.onSession = null
        stale.onUnknownTrack = null
        stale.onEnginePlaying = null
        engineUp = false
        container.downloadQueue.stopAndJoin()
        container.wearBridge.files.stopAndJoin()
        stale.shutdownEngineOnRelease = false
        stale.release()
        withContext(Dispatchers.IO) { closeNativePolicyBinding(); NativeBridge.shutdown() }
        engineStarted = false
    }

    /** The swap itself; see [ensurePlayerFor]. */
    private suspend fun swapPlayer(kind: PlayerKind, restore: Boolean = true) {
        val ticket = accountLifecycle.generation
        accountLifecycle.runCurrent(ticket) { swapPlayerOwned(kind, restore) }
    }

    private suspend fun swapPlayerOwned(kind: PlayerKind, restore: Boolean, preparedSoloist: SoloistPlayer? = null) {
        // Two watchers can ask for Soloist at once (its device took the music, and the
        // handback that sent it there): checked here, where the swaps are one at a time.
        if (kind == PlayerKind.SOLOIST && playerKind == PlayerKind.SOLOIST) return
        abortSoloistTrial()
        changingPlayer = true
        try {
            if (kind == PlayerKind.SOLOIST && preparedSoloist == null) awaitSoloistCleanup()
            swapPlayerApplied(kind, restore, preparedSoloist)
        } finally {
            changingPlayer = false
            soloistChanges.trySend(Unit)
        }
    }

    private suspend fun swapPlayerApplied(kind: PlayerKind, restore: Boolean, preparedSoloist: SoloistPlayer?) {
        if (playerKind == PlayerKind.SOLOIST && kind != PlayerKind.SOLOIST) {
            soloistLink.onSoloistLeft()
            audioOutput.fadeIn()
        }
        if (kind != PlayerKind.VIDEO) videoOwnerAlive.set(false)
        if (kind != PlayerKind.VIDEO) VideoPlaybackQueue.clear()
        if (kind != PlayerKind.VIDEO && playerKind == PlayerKind.VIDEO) {
            // The screens are told here, whoever takes the video's place (A-5): a song chosen
            // elsewhere in the app, one sent from a PC, this phone picked in the list of devices.
            // Told by each of them, one was forgotten: the video's slot stayed there, a black
            // rectangle over a song that was playing perfectly well, with buttons that did nothing.
            SpotifyVideoMode.setEnabled(false)
            SpotifyVideoMode.setManifest(null)
        }
        detachAirPodsPlayer()
        // Only a player with something in it has anything to save, and saving
        // an empty one does not write nothing: it clears the store. At startup
        // the player being swapped away from is the one just built, empty, so
        // the first act of restoring a queue was deleting it.
        if (player.mediaItemCount > 0) runCatching { savePlayback() }
        stopObservingForSaving()

        // The engine goes only when another *service* takes over.
        //
        // Playing a file from the phone is not leaving Spotify: the session is
        // what the whole catalogue is read through, so shutting it down to play
        // an mp3 left the library unable to answer anything until the listener
        // went back to a Spotify track. It stays up, and the local player takes
        // the speaker for as long as it is in front.
        //
        // Going to a local file: the Spotify player is set aside rather than
        // released.
        //
        // Releasing it shuts the engine down — that is what its own release
        // does — and the engine is what the whole catalogue is read through.
        // Worse, it went down while the flag saying it was up stayed set, so
        // coming back built a player over an engine nobody restarted and every
        // command answered "engine not started". Parked, it keeps the session
        // alive behind the local player and is picked up again on the way back,
        // already configured.
        // The video is the same case as a local file: the session plays
        // something else for a while, and the engine has to be there when the
        // song comes back — it is also what the whole catalogue is read
        // through while the video plays.
        val parking = librespot != null &&
            (kind == PlayerKind.LOCAL || kind == PlayerKind.VIDEO || kind == PlayerKind.SOLOIST)
        if (parking) {
            // Going to Soloist, librespot's song goes on until Soloist is heard,
            // then fades out (SoloistLink.onSoloistFront): no silence between.
            if (kind != PlayerKind.SOLOIST) {
                runCatching { player.playWhenReady = false }
                parkedAt = android.os.SystemClock.elapsedRealtime()
            }
            parkedSpotify = librespot
            librespot = null
            playerKind = kind
            player = preparedSoloist ?: buildPlayer(kind)
            session?.player = attachAirPodsPlayer()
            container.wearBridge.attach(session?.player ?: player)
            // The queue on disk belongs to this player when it is the one being
            // restored into — leaving it out is what made a local song paused
            // at closing time impossible to start again: the screen had it, the
            // player had nothing.
            if (restore) restoreTimeline()
            observeForSaving()
            if (kind == PlayerKind.SOLOIST) onSoloistInFront(checkNotNull(parkedSpotify), preparedSoloist)
            return
        }

        // From one player in front of the parked engine to another (a local
        // file to Soloist, Soloist to a video): the engine stays parked.
        val parkedEngine = parkedSpotify
        if (parkedEngine != null && kind != PlayerKind.SPOTIFY && playerKind != PlayerKind.SPOTIFY) {
            runCatching {
                player.stop()
                player.clearMediaItems()
            }
            runCatching { player.release() }
            playerKind = kind
            player = preparedSoloist ?: buildPlayer(kind)
            session?.player = attachAirPodsPlayer()
            container.wearBridge.attach(session?.player ?: player)
            if (restore) restoreTimeline()
            observeForSaving()
            // From a file as from librespot (R-13): the songs queued by hand, and the way back if nothing is heard.
            if (kind == PlayerKind.SOLOIST) onSoloistInFront(parkedEngine, preparedSoloist)
            return
        }

        // Coming back to a parked one: nothing to build and nothing to connect.
        val parked = parkedSpotify
        if (parked != null && kind == PlayerKind.SPOTIFY) {
            // Back from Soloist (S4): librespot goes on from where Soloist was (its queue, its
            // song, its position), not from the queue it had before Soloist, and keeps playing
            // if Soloist was. Read before Soloist's player is emptied.
            val fromSoloist = playerKind == PlayerKind.SOLOIST
            val soloistPlaying = fromSoloist && (player as SoloistPlayer).let {
                it.playbackRequested || it.resumeOnHandback
            }
            val soloistDevice = (player as? SoloistPlayer)?.localDevice
            if (fromSoloist && restore) runCatching { saveTimeline() }
            runCatching {
                player.stop()
                player.clearMediaItems()
            }
            runCatching { player.release() }
            parkedSpotify = null
            librespot = parked
            playerKind = kind
            player = parked
            session?.player = attachAirPodsPlayer()
            container.wearBridge.attach(session?.player ?: player)
            if (restore) {
                restoreQueue(handOverNow = !fromSoloist, replace = fromSoloist)
                if (fromSoloist) parked.handOverFromSoloist(soloistDevice, soloistPlaying)
            }
            observeForSaving()
            return
        }

        // Anything else is a real change of source, and the parked player has
        // no place in it.
        parkedSpotify?.let { stale ->
            parkedSpotify = null
            releaseSpotifyOwned(stale)
        }

        // Emptied before it goes: the session keeps reporting whatever the old
        // player had loaded until something replaces it, and the new source's
        // queue may legitimately be empty — which would leave the previous
        // source's track sitting in the player with the new source's controls
        // around it.
        runCatching {
            player.stop()
            player.clearMediaItems()
        }
        val leavingSpotify = player as? LibrespotPlayer
        if (leavingSpotify != null) releaseSpotifyOwned(leavingSpotify)
        else runCatching { player.release() }

        player = buildPlayer(kind)
        session?.player = attachAirPodsPlayer()
        container.wearBridge.attach(session?.player ?: player)
        // The engine is what the Spotify player plays through, so it is started
        // whatever brought us here — without this, coming back from a local file
        // left a player wired to an engine that was never connected, and nothing
        // from Spotify would play again until the app was restarted.
        //
        // What is conditional is putting the last queue back: when the swap was
        // caused by a queue arriving, that queue is moments away and the saved
        // one would land on top of it.
        if (librespot != null) {
            connectEngine(restoreQueue = restore)
        } else {
            if (restore) restoreTimeline()
            observeForSaving()
        }
    }

    /** Soloist is the session's player, over [parked]: what goes with it whoever was in front before. */
    private fun onSoloistInFront(parked: LibrespotPlayer, preparedSoloist: SoloistPlayer?) {
        val front = player as SoloistPlayer
        if (preparedSoloist == null && !parked.isMirroring) front.inheritManualQueue(parked)
        // Trial audio is already confirmed. For a fresh selection or external
        // transfer, only a successful write can authorize fading the old audio.
        soloistLink.onSoloistFront(
            parked = parked,
            audible = preparedSoloist != null && preparedSoloist.playWhenReady,
            current = { playerKind == PlayerKind.SOLOIST && parkedSpotify === parked },
            fadeOutParked = { action -> audioOutput.fadeOutThen(SoloistLink.FADE_MS, action) },
            onTimeout = { expected -> returnFromFailedPlay(expected, "no sound after taking over") },
            front = front,
        )
        watchSoloist(front)
    }

    /**
     * Starts whatever the active backend needs before it can play.
     *
     * For Spotify that is the engine, and the queue is put back once it has
     * connected — it is the engine that holds it. A backend playing through a
     * plain player has nothing to wait for, so its queue goes back now.
     */
    private fun startSpotifyEngineIfActive() {
        if (librespot != null) {
            connectEngine()
        } else {
            restoreTimeline()
            observeForSaving()
        }
        restoreLocalQueueIfLast()
    }

    /**
     * Puts a queue of the phone's own files back after a restart.
     *
     * It cannot be done by starting with the local player, which is what was
     * tried first: the engine is started by the Spotify player, everything the
     * catalogue does needs the engine, and coming up without it left the
     * library on its spinner for ever. So the session starts as it always did
     * and the local player is swapped in afterwards, with the engine left
     * running behind it.
     */
    private fun restoreLocalQueueIfLast() {
        val saved = runCatching { playbackStore.load() }.getOrNull() ?: return
        val first = saved.tracks.firstOrNull()?.uri ?: return
        if (!dev.lelonio.square.data.LocalLibrary.isLocal(first)) return
        val command = commandRevision
        val ticket = accountLifecycle.generation
        scope.launch {
            // Not if something has started in the meantime.
            //
            // This is queued at startup and runs whenever the engine has
            // finished coming up, which can be after the listener has already
            // opened a playlist and tapped a song. Swapping then put the local
            // player — holding the file that was paused when the app was last
            // closed — in front of a session that was playing something else:
            // the new song came out of the speaker while the screen showed the
            // old one, paused.
            accountLifecycle.exclusive {
                if (!accountLifecycle.current(ticket) || commandRevision != command ||
                    player.mediaItemCount > 0) return@exclusive
                swapPlayerOwned(PlayerKind.LOCAL, restore = true)
            }
        }
    }

    /**
     * Each word on its own: the names one lacks may take half a minute to read,
     * and whoever stops there meanwhile, or goes on to another song, was still
     * shown playing the one before (E-5, 22/12).
     */
    private fun followElsewhere(said: kotlinx.coroutines.flow.Flow<RemoteConnect.Projection>) {
        scope.launch { said.collect { scope.launch { showElsewhere(it, accountLifecycle.generation) } } }
    }

    /** How many words of that there have been, and the last one shown: an older one, named later, is not. */
    private var elsewhereSaid = 0L
    private var elsewhereShown = 0L

    /**
     * What plays on another device, on this one's player. What has to be read
     * for it is read with the account's lock open, as in [adoptPlayingTrack].
     */
    private suspend fun showElsewhere(projection: RemoteConnect.Projection, ticket: Long) {
        val said = ++elsewhereSaid
        fun show(playback: dev.lelonio.square.data.RemotePlayback?) {
            if (said < elsewhereShown) return
            elsewhereShown = said
            librespot?.showRemote(playback, projection.queue)
        }
        val permit = projection.permit
        if (permit == null) return accountLifecycle.runCurrent(ticket) { show(null) }
        if (!accountLifecycle.current(ticket)) return
        try {
            permit.check()
            val described = projection.playback?.let { describeRemote(it, permit, ticket) }
            accountLifecycle.runCurrent(ticket) { permit.admit { show(described) } }
            if (projection.playback != null) describeRemoteQueue(projection.queue, permit, ticket)
        } catch (_: SpotifyNetworkPolicy.Offline) { /* A retired projection never resumes. */ }
    }

    /**
     * Fills in what the other device did not say about its track.
     *
     * Whether a client publishes a title and an artist beside the uri is up to
     * that client: the web player does, the desktop app does not always, and
     * what reached the notification then was a song with no name. The uri is
     * always there, and this app can read a track from a uri, so it does.
     */
    private suspend fun describeRemote(
        playback: dev.lelonio.square.data.RemotePlayback,
        permit: SpotifyNetworkPolicy.Permit,
        ticket: Long,
    ): dev.lelonio.square.data.RemotePlayback {
        if (playback.title.isNotEmpty() && playback.artist.isNotEmpty()) return playback
        val track = runCatching { songsNamed(listOf(playback.uri), permit).firstOrNull() }
            .onFailure { android.util.Log.w(TAG, "cannot read remote track: ${it.javaClass.simpleName}") }
            .getOrNull() ?: return playback

        val filled = playback.copy(
            title = playback.title.ifEmpty { track.name },
            artist = playback.artist.ifEmpty { track.artist },
            album = playback.album.ifEmpty { track.album },
            coverUri = playback.coverUri.ifEmpty { track.artworkUrl.orEmpty() },
        )
        // Kept there rather than here: every part of the app reads that state,
        // and the next cluster update rebuilds it from what the other device
        // published, which is what left this out in the first place.
        if (accountLifecycle.current(ticket)) permit.admit { dev.lelonio.square.data.RemoteConnect.describe(filled) }
        return filled
    }

    /**
     * Uris of the other device's queue already looked up, so each is asked once.
     *
     * Bounded: the window moves as the other device plays, and a long evening
     * on a speaker would otherwise leave every track it passed in here for
     * ever. The oldest are forgotten, which at worst costs one lookup if the
     * queue comes back round to them.
     */
    private val describedQueue = object : LinkedHashSet<String>() {
        fun trim() {
            while (size > DESCRIBED_QUEUE_MAX) remove(first())
        }
    }

    /**
     * Fills in what the other device did not say about the tracks around its
     * own; see [describeRemote], which does the same for the one playing.
     *
     * One catalogue read for the whole window rather than one per track, and
     * only for the tracks that arrived without a name. The answer goes back
     * into RemoteConnect, which redraws the queue from it.
     */
    private suspend fun describeRemoteQueue(queue: dev.lelonio.square.data.RemoteQueue,
        permit: SpotifyNetworkPolicy.Permit, ticket: Long) {
        if (!accountLifecycle.current(ticket)) return
        permit.check()
        val missing = queue.items
            .filter { it.title.isEmpty() && it.uri.startsWith("spotify:track:") }
            .map { it.uri }
            .filterNot(describedQueue::contains)
            .distinct()
        if (missing.isEmpty()) return
        describedQueue += missing
        describedQueue.trim()
        val tracks = runCatching { songsNamed(missing, permit) }
            .onFailure { android.util.Log.w(TAG, "cannot read the other device's queue: $it") }
            .getOrDefault(emptyList())
        if (tracks.isEmpty() || !accountLifecycle.current(ticket)) return
        permit.check()
        permit.admit { dev.lelonio.square.data.RemoteConnect.describeQueue(
            tracks.map { track ->
                dev.lelonio.square.data.RemoteQueueItem(
                    uri = track.uri,
                    uid = "",
                    title = track.name,
                    artist = track.artist,
                    album = track.album,
                    coverUri = track.artworkUrl.orEmpty(),
                    durationMs = track.durationMs,
                    explicit = track.explicit,
                )
            },
        ) }
    }

    /**
     * The queue being read, so the same transfer, said by the account and by
     * the engine, is not resolved twice. Only while it is: a PC that starts the
     * same song of the same list again later on has it shown again.
     */
    private var adoptedContext: String? = null

    /** The last one the account handed over that could not be read: it says the same again at each change. */
    private var unreadableContext: String? = null

    /**
     * Fills in the queue behind a track the engine was handed.
     *
     * Only when this side does not already know the track: playing from Square
     * puts it in the queue first, and re-resolving the context then would throw
     * away the order the listener is looking at.
     *
     * Read with the account's lock open: see [adoptPlayingTrack].
     */
    private suspend fun adoptRemoteQueue(here: dev.lelonio.square.data.RemotePlayback?, ticket: Long) {
        if (here == null || here.uri.isEmpty()) return
        var adopting: LibrespotPlayer? = null
        var reading = 0L
        val key = "${here.contextUri}|${here.uri}"
        accountLifecycle.runCurrent(ticket) {
            if (queue?.items.orEmpty().any { it.uri == here.uri }) return@runCurrent
            if (librespot == null || adoptedContext == key || unreadableContext == key) return@runCurrent
            adoptedContext = key
            reading = ++adoptions
            adopting = librespot
        }
        val engine = adopting ?: return

        val tracks = runCatching {
            songsOf(here.realContext ?: here.uri)
        }
            .onFailure { android.util.Log.w(TAG, "handed a queue we cannot read: $it") }
            .getOrDefault(emptyList())
        if (adoptedContext == key) adoptedContext = null

        val index = tracks.indexOfFirst { it.uri == here.uri }
        if (tracks.isEmpty()) { unreadableContext = key; return }
        accountLifecycle.runCurrent(ticket) {
            if (librespot !== engine || reading < adopted) return@runCurrent
            // A long context takes seconds to read, and an answer about a track the
            // engine has already left behind would drag the screen back to it; see
            // adoptPlayingTrack.
            val playing = engineUri()
            if (playing.isNotEmpty() && playing != here.uri) {
                android.util.Log.i(TAG, "track is over by now, leaving the queue alone")
                return@runCurrent
            }

            adopted = reading
            engine.adopt(
                tracks = tracks.map(::toQueueTrack),
                index = index.coerceAtLeast(0),
                positionMs = here.positionMs,
                contextUri = here.realContext,
                contextLabel = "",
                playing = here.playing,
            )
        }
    }

    /**
     * How many lists of songs begun elsewhere have been asked for, and the last
     * one taken: one asked for before it that comes later is not, whichever of
     * the two roads it came by (E-8).
     */
    private var adoptions = 0L
    private var adopted = 0L

    /**
     * Puts the queue behind a track another client started here.
     *
     * A pause on this phone and a tap in the web player on some playlist track:
     * the engine obeys and plays it, and this side had no idea. Not a transfer,
     * so nothing arrives that way, and not a cluster update either, since the
     * account does not describe a device to that device. The Connect state the
     * engine publishes is the one place the answer exists, so it is asked
     * directly, and what comes back is resolved the same way a handover is.
     *
     * The account's lock is held to begin and to take the list, never while it
     * is read: over a network that brings nothing that is half a minute for
     * each of three reads, and Soloist, a file, a video and the way out of the
     * account waited for them (REV-LETTORE-3, 22/12). So whatever may have
     * changed meanwhile is looked at again: the account, the player, the song.
     */
    private suspend fun adoptPlayingTrack(uri: String, ticket: Long) {
        var adopting: LibrespotPlayer? = null
        var here: org.json.JSONObject? = null
        var awaited = false
        var reading = 0L
        var key = ""
        accountLifecycle.runCurrent(ticket) {
            val engine = librespot ?: return@runCurrent
            here = withContext(Dispatchers.IO) {
                runCatching { org.json.JSONObject(engineSays()) }
                    .onFailure { android.util.Log.w(TAG, "cannot read what we play: $it") }
                    .getOrNull()
            }
            // A song that did not load, and is being asked for again: whatever came of it before (C-6).
            awaited = engine.awaitedOutside == uri
            key = "${here?.optString("contextUri").orEmpty()}|$uri"
            if (adoptedContext == key && !awaited) return@runCurrent
            adoptedContext = key
            reading = ++adoptions
            adopting = engine
        }
        val engine = adopting ?: return
        val source = dev.lelonio.square.data.playableContext(here?.optString("contextUri").orEmpty())

        // The context first, because it is the whole list in its own order: a
        // playlist read this way comes back complete, while what the account
        // hands a device is a window of the next few dozen tracks.
        var tracks = if (source == null) {
            emptyList()
        } else {
            withContext(Dispatchers.IO) {
                runCatching { songsOf(source) }
                    .onFailure { android.util.Log.w(TAG, "cannot read context: ${it.javaClass.simpleName}") }
                    .getOrDefault(emptyList())
            }
        }

        // Nothing came back, which is the normal answer for the playlists
        // Spotify makes rather than stores: a daily mix, a radio, "Pop Mix"
        // exist for the account and resolve to nothing for anyone else. The
        // account sent the list along with the order to play it, so that is
        // what is used.
        if (tracks.none { it.uri == uri }) {
            val queued = buildList {
                val array = here?.optJSONArray("tracks")
                for (i in 0 until (array?.length() ?: 0)) add(array!!.getString(i))
            }
            tracks = withContext(Dispatchers.IO) {
                runCatching { songsNamed(queued, null) }
                    .onFailure { android.util.Log.w(TAG, "cannot read the engine's queue: $it") }
                    .getOrDefault(emptyList())
            }
            // The engine may have lost its queue with the session. The song is still the one that is awaited.
            if (awaited && tracks.none { it.uri == uri }) tracks = withContext(Dispatchers.IO) {
                runCatching { songsNamed(listOf(uri), null) }.getOrDefault(emptyList())
            }
            android.util.Log.i(TAG, "adopting ${tracks.size} tracks from the engine itself")
        } else {
            android.util.Log.i(TAG, "adopting ${tracks.size} tracks from the context")
        }

        if (adoptedContext == key) adoptedContext = null
        val index = tracks.indexOfFirst { it.uri == uri }
        if (index < 0) return
        accountLifecycle.runCurrent(ticket) {
            if (librespot !== engine || reading < adopted) return@runCurrent
            // Resolving a long context takes seconds, and in those seconds the
            // listener can have moved on: an answer about a track that is no longer
            // playing would put the screen somewhere the engine has already left.
            if (if (awaited) engine.awaitedOutside != uri else engineUri() != uri) {
                android.util.Log.i(TAG, "track is over by now, leaving the queue alone")
                return@runCurrent
            }

            adopted = reading
            engine.adopt(
                tracks = tracks.map(::toQueueTrack),
                index = index,
                positionMs = 0L,
                contextUri = source,
                contextLabel = "",
                playing = true,
            )
        }
    }

    /** What the engine says it is playing this instant. */
    private suspend fun engineUri(): String = withContext(Dispatchers.IO) {
        runCatching { org.json.JSONObject(engineSays()).optString("trackUri") }
            .getOrDefault("")
    }

    /**
     * Rebuilds the engine so a new bitrate takes effect.
     *
     * librespot reads the bitrate when a track loads but the player owns its
     * configuration until it is dropped, so there is nothing to set: the
     * session is torn down and started again. The queue and position are saved
     * first and put back after, which is the same path a cold start takes.
     */
    /**
     * Rebuilds the player so a new bitrate or crossfade takes effect.
     *
     * The engine is not shut down for this any more. Tearing it down from here
     * meant dropping the tokio runtime from a JNI thread while librespot's own
     * threads were still inside it, which aborted the process on a destroyed
     * mutex: that is the crash that came back the moment the audio quality was
     * changed. The engine can now replace its session and player on its own and
     * leave the runtime and the output alone; all this side has to do is hand
     * the queue back afterwards, since the new Connect device has never seen it.
     */
    private fun reconfigureEngine(reason: String) {
        // Behind Soloist, a file or a video as well: the engine is up, and plays the next song it is
        // given with what it was last told (R-8).
        if (!engineStarted) return
        android.util.Log.i(TAG, "quality: $reason changed, telling the player")

        val ticket = accountLifecycle.generation
        scope.launch { accountLifecycle.runCurrent(ticket) {
            withContext(Dispatchers.IO) {
                runCatching {
                    android.util.Log.i(
                        TAG,
                        "quality: asking for ${quality.bitrateKbps()} kbps" +
                            " (link estimate ${quality.linkKbps()} kbps)",
                    )
                    // In place: nothing is rebuilt and nothing has to be put
                    // back. What is playing keeps the file and the fade it
                    // started with; the next track gets the new ones.
                    NativeBridge.setQuality(quality.bitrateKbps(), engineCrossfadeMs())
                }
                    .onFailure { android.util.Log.e(TAG, "could not change the quality: $it") }
            }
        } }
    }

    /**
     * What came of a handshake — the first one, or any the engine made on its
     * own after a network drop.
     *
     * The player never waited for it: whatever was on the phone has been
     * playing all along. What waits is the rest — the library, which reads the
     * catalogue through the session; the downloads, which need it too; and the
     * offline notice, which says only downloaded music is on offer until there
     * is one.
     */
    private var localDataNativeVerified = false

    private fun onSessionOutcome(outcome: Long) {
        if (accountLifecycle.blocked || !container.spotifySignedIn) return
        when (outcome) {
            NativeBridge.SESSION_CONNECTED -> {
                android.util.Log.i(TAG, "engine connected")
                val priorHistorySession = container.listeningHistory.session.value
                val ticket = accountLifecycle.generation
                scope.launch {
                    val id = runCatching { dev.lelonio.square.data.Catalog.username() }
                        .getOrNull()
                    if (!accountLifecycle.current(ticket)) { return@launch }
                    if (id.isNullOrBlank()) { return@launch }
                    if (!container.spotifySignedIn) { return@launch }
                    if (container.listeningHistory.session.value != priorHistorySession) { return@launch }
                    if (container.accountLocalData.capture()?.account?.id != id) {
                        // Serialize revocation BEFORE HistoryAccess can point at another account.
                        container.accountLocalData.revoke()
                        container.downloadQueue.stopAndJoin()
                        container.wearBridge.files.stopAndJoin()
                        if (!accountLifecycle.current(ticket)) { return@launch }
                        if (!container.spotifySignedIn) { return@launch }
                        if (container.listeningHistory.session.value != priorHistorySession) { return@launch }
                    }
                    container.listeningHistory.connect(dev.lelonio.square.data.HistoryAccount(id))
                    localDataNativeVerified = true
                    if (container.accountLocalData.verifyNativeAccount()) {
                        dev.lelonio.square.download.DownloadService.start(this@PlaybackService)
                    }
                }
                OfflineMode.setNoSession(false)
                watchConnection()
            }

            NativeBridge.SESSION_FAILED -> {
                android.util.Log.w(TAG, "no session; playing what is on the phone")
                OfflineMode.setNoSession(true)
            }

            NativeBridge.SESSION_PREMIUM_REQUIRED -> {
                // Back to the login screen, with a reason. Staying signed in
                // would leave an app that looks connected and plays nothing.
                android.util.Log.e(TAG, "the account cannot stream to this client")
                container.listeningHistory.disconnect()
                tokens.clear()
                disconnectAccount()
                dev.lelonio.square.auth.EngineCredentials.clear(this)
                android.widget.Toast.makeText(
                    this,
                    getString(dev.lelonio.square.R.string.premium_required),
                    android.widget.Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    /**
     * Whether the app's own screen is connected to the session.
     *
     * The activity holds a controller while it is started and releases it
     * when it stops, so a controller from this package that is not the
     * notification's is the screen being looked at.
     */
    private fun uiOnScreen(): Boolean {
        val live = session ?: return false
        return live.connectedControllers.any { controller ->
            controller.packageName == packageName && !live.isMediaNotificationController(controller)
        }
    }


    /**
     * Re-runs [connectEngine] on demand.
     *
     * The service is created when the UI binds its controller, which happens
     * before the user has logged in, so the engine cannot be started once in
     * [onCreate] and left alone. The login flow sends this action when it has a
     * session.
     */
    private var coldMediaButton: Job? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == Intent.ACTION_MEDIA_BUTTON && !ColdMediaButtonReceiver.admitted(intent)) {
            return super.onStartCommand(null, flags, startId)
        }
        noteIdleActivity()
        if (ColdMediaButtonReceiver.admitted(intent) && !isPlaybackOngoing) {
            // A saved credential can be revoked remotely between the broadcast and
            // the first handshake. Acknowledge Android's foreground start immediately,
            // even if Media3 can never publish a playing media notification.
            promoteColdMediaButton()
            if (!ColdMediaButtonReceiver.hasAccountAccess(this) || playbackStore.load() == null) {
                super.onStartCommand(null, flags, startId)
                (player as? LibrespotPlayer)?.stopMirroring()
                pauseAllPlayersAndStopSelf()
                stopForeground(STOP_FOREGROUND_REMOVE)
                return START_NOT_STICKY
            }
            watchColdMediaButtonPlay()
        }
        if (intent?.action == ACTION_CONNECT) connectEngine()
        return super.onStartCommand(intent, flags, startId)
    }

    private fun watchColdMediaButtonPlay() {
        coldMediaButton?.cancel()
        coldMediaButton = scope.launch {
            delay(COLD_MEDIA_BUTTON_TIMEOUT_MS)
            coldMediaButton = null
            val native = player as? LibrespotPlayer
            if (!player.isPlaying || native?.isRemotePlayback == true) {
                native?.stopMirroring()
                pauseAllPlayersAndStopSelf()
                stopForeground(STOP_FOREGROUND_REMOVE)
            }
        }
    }

    private fun promoteColdMediaButton() {
        val channel = androidx.media3.session.DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID
        val channelName = getString(androidx.media3.session.DefaultMediaNotificationProvider.DEFAULT_CHANNEL_NAME_RESOURCE_ID)
        getSystemService(android.app.NotificationManager::class.java).createNotificationChannel(
            android.app.NotificationChannel(channel, channelName, android.app.NotificationManager.IMPORTANCE_LOW),
        )
        val pending = androidx.core.app.NotificationCompat.Builder(this, channel)
            .setSmallIcon(dev.lelonio.square.R.drawable.ic_notification)
            .setContentTitle(applicationInfo.loadLabel(packageManager))
            .setForegroundServiceBehavior(androidx.core.app.NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
            .setVisibility(androidx.core.app.NotificationCompat.VISIBILITY_SECRET)
            .build()
        androidx.core.app.ServiceCompat.startForeground(
            this, androidx.media3.session.DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID,
            pending, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )
    }

    /**
     * Authenticates the native session. Runs off the main thread because the
     * access-point handshake is blocking.
     */
    private var nativeHandle = 0L
    private var nativePolicyBinding: AutoCloseable? = null
    private var nativeSourceJob: Job? = null

    private fun connectEngine(restoreQueue: Boolean = true): Job {
        noteIdleActivity()
        val ticket = accountLifecycle.generation
        return scope.launch { accountLifecycle.runCurrent(ticket) {
            connectEngineOwned(restoreQueue, ticket)
        } }.also { job ->
            nativeConnectJobs.add(job)
            job.invokeOnCompletion { nativeConnectJobs.remove(job) }
        }
    }

    /** The next command asks for the engine again; see [engineDidNotStart]. */
    private var engineFailed = false

    /** Without an engine a Play would load for ever: said, and the button back to play (R-23). Rare. */
    private fun engineDidNotStart(engine: LibrespotPlayer) {
        engineFailed = true
        if (!engine.giveUpWaitingForEngine()) return
        android.widget.Toast.makeText(this, container.language.wrap(this)
            .getString(dev.lelonio.square.R.string.rete_motore_non_parte), android.widget.Toast.LENGTH_LONG).show()
    }

    private suspend fun connectEngineOwned(restoreQueue: Boolean, ticket: Long) {
        if (!container.spotifySignedIn) return
        val engine = librespot ?: return
        if (!engineStarted) {
            bindAccountCallbacks(engine, ticket)
            try {
                // Without them the music still plays, from Spotify.
                container.downloads.ready()
                accountLifecycle.requireCurrent(ticket)
                // OAuth bootstrap needs no local download authority. A later canonical receipt
                // can admit the first source for this owner; no unverified file is readable.
                val sourceOwner = NativeDownloadSourceOwner(container.downloads)
                val source = sourceOwner.binding()
                // Complete ownership even if cancellation arrives while JNI constructs the player.
                // Teardown cannot pass the lifecycle owner until this native call really returns.
                withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
                    accountLifecycle.requireCurrent(ticket)
                    NativeBridge.setDownloadRoot(container.downloads.root.absolutePath)
                    val initial = SpotifyNetworkPolicy.snapshot()
                    val crossfadeMs = engineCrossfadeMs()
                    nativeHandle = NativeBridge.startLocal(
                        clientId = SpotifyOAuth.CLIENT_ID,
                        deviceName = ConnectName.of(this@PlaybackService),
                        deviceId = container.preferences.deviceId(),
                        credentialsDir = filesDir.resolve("librespot").absolutePath,
                        cacheDir = cacheDir.absolutePath,
                        language = appLanguage(), bitrateKbps = quality.bitrateKbps(),
                        crossfadeMs = crossfadeMs, sourceJson = source,
                        revision = initial.revision, manual = initial.manual, listener = engine,
                    )
                    engineStarted = true
                    // Changed while the engine was being made, when there was nobody to tell.
                    if (engineCrossfadeMs() != crossfadeMs) tellTheCrossfade()
                    val ownedHandle = nativeHandle
                    nativePolicyBinding = SpotifyNetworkPolicy.bindNative(
                        enter = { revision -> NativeBridge.enterNetworkScope(ownedHandle, revision) },
                    ) { snapshot ->
                        check(NativeBridge.applyNetworkSnapshot(ownedHandle, snapshot.revision,
                            snapshot.manual) == snapshot.revision) { "Native policy acknowledgement mismatch" }
                    }
                }
                accountLifecycle.requireCurrent(ticket)
                engineUp = true
                nativeSourceJob?.cancel()
                val ownedHandle = nativeHandle
                nativeSourceJob = scope.launch {
                    sourceOwner.follow(container.accountLocalData.access) {
                        accountLifecycle.runCurrent(ticket) {
                            if (ownedHandle != nativeHandle || !engineUp) return@runCurrent
                            val binding = sourceOwner.binding()
                            NativeBridge.bindDownloadSource(ownedHandle, binding)
                        }
                    }
                }
                // Without a queue to put back there may still be one chosen before the engine was up (B-9).
                if (restoreQueue) restoreQueue() else engine.handOverToEngine()
                observeForSaving()
                watchConnection()
                phoneVolume.engineIsUp()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                android.util.Log.e(TAG, "local engine initialization failed", error)
                engineDidNotStart(engine)
                return
            }
        }
        // Local readiness is independent of online readiness. OFF gets a fresh permit/token attempt.
        if (nativePolicyBinding == null) return
        val permit = runCatching { SpotifyNetworkPolicy.capture() }.getOrNull() ?: return
        try {
            val kept = dev.lelonio.square.auth.EngineCredentials.exist(this@PlaybackService)
            val token = if (kept) "" else tokens.validAccessToken(permit)
            accountLifecycle.requireCurrent(ticket)
            withContext(Dispatchers.IO) {
                permit.check()
                NativeBridge.ensureOnline(nativeHandle, permit.revision, token)
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error !is SpotifyNetworkPolicy.Offline) android.util.Log.w(TAG, "online admission deferred", error)
        }
    }

    /** Unregister before destroying the JNI owner; toggles never destroy this owner. */
    private fun closeNativePolicyBinding() {
        videoOwnerAlive.set(false)
        nativeSourceJob?.cancel()
        nativeSourceJob = null
        if (nativeHandle != 0L) NativeBridge.retireNetworkOwner(nativeHandle)
        nativePolicyBinding?.close()
        nativePolicyBinding = null
        nativeHandle = 0L
    }

    /**
     * Watches for a network to come back, so offline can end by itself.
     *
     * The engine tries again on its own after a failure, but later each time
     * — five seconds, ten, twenty, up to two minutes — so a phone that has
     * just found wi-fi could otherwise sit offline for most of that. This is
     * the one signal that says the network is back, and it brings the next
     * attempt forward to now. A network that turns out to be a captive portal
     * fails the handshake like any other and leaves things as they were.
     */
    private fun watchForNetwork() {
        val manager = getSystemService(android.net.ConnectivityManager::class.java) ?: return
        // Read once: Android tells of a network that comes or goes, not of one that was never there (A-13).
        networkWorks = manager.activeNetwork?.let(manager::getNetworkCapabilities)
            ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        noteWaiting()
        val callback = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(
                network: android.net.Network,
                capabilities: android.net.NetworkCapabilities,
            ) {
                // Validated, not merely present: a Wi-Fi that has associated but
                // not yet reached anything would start a handshake that fails,
                // and the backoff behind it is the listener's silence.
                if (!capabilities.hasCapability(
                        android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED,
                    )
                ) {
                    onNetworkWorks(false)
                    return
                }
                onNetworkWorks(true)
                if (runCatching { NativeBridge.isConnected }.getOrDefault(false)) return
                // Not before the engine exists. This fires once as soon as it
                // is registered, which on a cold start is while the native side
                // is still being built: asking then is a call that can only
                // answer "engine not started", and the engine is connecting on
                // its own anyway.
                if (!engineUp) return
                if (SpotifyNetworkPolicy.manual.value) return
                android.util.Log.i(TAG, "a network is back, connecting now")
                // Returns at once; what comes of it arrives as a `session`
                // event, see onSessionOutcome.
                val ticket = accountLifecycle.generation
                val permit = runCatching { SpotifyNetworkPolicy.capture() }.getOrNull() ?: return
                scope.launch { accountLifecycle.runCurrent(ticket) {
                    if (engineUp) withContext(Dispatchers.IO) {
                        runCatching { permit.dispatch { NativeBridge.reconnect(force = true) } }
                            .onFailure { android.util.Log.w(TAG, "could not ask to reconnect: $it") }
                    }
                } }
            }

            override fun onLost(network: android.net.Network) = onNetworkWorks(false)
        }
        runCatching { manager.registerDefaultNetworkCallback(callback) }
            .onSuccess { networkCallback = callback }
    }

    /** From the network's own thread. A song that could not load is asked for again as soon as one works (R-3). */
    private fun onNetworkWorks(works: Boolean) {
        if (networkWorks == works) return
        networkWorks = works
        scope.launch {
            if (!works) networkBlinked = true
            if (works && !endOverdueWait() && NetworkWait.missing.value != null) stayAwake(BACK_AWAKE_MS)
            if (works) librespot?.retryFailedLoad()
            noteWaiting()
        }
    }

    private var networkCallback: android.net.ConnectivityManager.NetworkCallback? = null

    /** Whether the native engine has been built; see [watchForNetwork]. */
    private var engineUp = false

    /**
     * Decides whether the connection is worse than the phone already holds.
     *
     * The listener asked for this: a link that would stream at 96 or 160 while
     * the downloads are at 320 is a link worth ignoring. It is only ever asked
     * of the automatic quality — someone who pinned 160 chose 160 and should
     * not be told their own setting is too poor — and only when there is
     * something downloaded to prefer.
     *
     * Two ticks either way before it changes its mind. One reading is a lift
     * doorway, and an app that dropped in and out of offline every thirty
     * seconds would be worse than one that never did it at all.
     */
    private fun watchConnection() {
        val downloadKbps = container.downloadSettings.quality.value.kbps
        val worseThanDisk = quality.quality.value == dev.lelonio.square.data.Quality.Auto &&
            container.downloads.files.value.isNotEmpty() &&
            quality.bitrateKbps() < downloadKbps

        if (worseThanDisk == slowLink) {
            slowTicks = 0
            return
        }
        slowTicks += 1
        if (slowTicks < SLOW_TICKS_TO_TURN) return
        slowTicks = 0
        slowLink = worseThanDisk
        OfflineMode.setSlow(worseThanDisk)
        val verdict = if (worseThanDisk) "worse" else "no worse"
        android.util.Log.i(TAG, "the connection is now $verdict than the downloads")
    }

    private var slowLink = false
    private var slowTicks = 0

    /**
     * Puts the last queue back, paused at the saved position.
     *
     * Skipped when something is already loaded: the user opened the app, played
     * something and only then did the engine finish connecting, and overwriting
     * that would be worse than not restoring at all.
     */
    /** [replace]: the saved queue goes in over the one librespot holds (back from Soloist). */
    private fun restoreQueue(handOverNow: Boolean = true, replace: Boolean = false) {
        val engine = librespot ?: return
        if (player.mediaItemCount > 0 && !replace) {
            // Already on screen from the early restore; all that is left is to
            // give it to the engine that has just come up.
            if (handOverNow) engine.handOverToEngine()
            return
        }
        val saved = playbackStore.load() ?: return
        // Spotify's own queue only. The store holds whichever source was last
        // playing, and handing librespot a queue of `ytmusic:` URIs would fill
        // the player with tracks it cannot load.
        if (saved.tracks.none { it.uri.startsWith("spotify:") }) return

        // One call rather than a sequence of commands: see LibrespotPlayer.restore
        // for why the order, position and modes have to be applied together.
        val history = container.listeningHistory
        val (restoreToken, restoreValid) = saved.listeningRestoreAuthorization(history)
        engine.restore(
            tracks = saved.tracks.mapIndexed { i, track ->
                toQueueTrack(track).copy(queued = i in saved.manualIndices)
            },
            shuffleOrder = saved.shuffleOrder,
            index = saved.index,
            positionMs = saved.positionMs,
            repeatMode = saved.repeatMode,
            contextUri = saved.contextUri,
            contextIsOrdered = saved.contextOrdered,
            contextLabel = saved.contextLabel,
            handOverNow = handOverNow,
            listeningOccurrenceId = restoreToken,
            listeningContinuityValid = restoreValid,
            cycleAnchorIndex = saved.cycleAnchorIndex,
        )
        android.util.Log.i(TAG, "restored ${saved.tracks.size} tracks at ${saved.index}")
    }

    /**
     * Writes the queue back on every meaningful change, and on a slow tick while
     * playing.
     *
     * The tick is what makes the *position* survive being force-stopped, which
     * fires no lifecycle callback at all; events alone would only ever save the
     * position at the moment playback started.
     */
    private var savingPlayer: Player? = null
    private var savingListener: Player.Listener? = null

    private fun stopObservingForSaving() {
        savingListener?.let { listener -> savingPlayer?.removeListener(listener) }
        savingListener = null
        savingPlayer = null
        saveJob?.cancel()
        saveJob = null
    }

    private fun observeForSaving() {
        stopObservingForSaving()
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onEvents(
                p: androidx.media3.common.Player,
                events: androidx.media3.common.Player.Events,
            ) {
                if (p !== player || changingPlayer) return
                if (events.containsAny(
                        androidx.media3.common.Player.EVENT_TIMELINE_CHANGED,
                        androidx.media3.common.Player.EVENT_MEDIA_ITEM_TRANSITION,
                        androidx.media3.common.Player.EVENT_IS_PLAYING_CHANGED,
                        androidx.media3.common.Player.EVENT_PLAY_WHEN_READY_CHANGED,
                        androidx.media3.common.Player.EVENT_POSITION_DISCONTINUITY,
                        androidx.media3.common.Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                        androidx.media3.common.Player.EVENT_REPEAT_MODE_CHANGED,
                    )
                ) {
                    savePlayback()
                }
            }
        }
        savingPlayer = player
        savingListener = listener
        player.addListener(listener)

        saveJob?.cancel()
        saveJob = scope.launch {
            while (true) {
                delay(SAVE_INTERVAL_MS)
                // The list is as the last change left it, and may be thousands of songs long: only
                // the place has moved (R-25).
                if (player.isPlaying && !showsAnotherDevice) playbackStore.savePlace(player.currentPosition.coerceAtLeast(0))
            }
        }
    }

    /** The song and the place on screen are a PC's: they are not those of the queue of this phone (B-15). */
    private val showsAnotherDevice: Boolean get() = (player as? LibrespotPlayer)?.isMirroring == true

    /**
     * Snapshots the queue.
     *
     * Read from [PlayQueue] rather than through the Media3 timeline because only
     * the queue knows the pre-shuffle order and the permutation on top of it;
     * the timeline exposes just the current sequence.
     */
    private fun savePlayback() {
        if (showsAnotherDevice) return
        // Of an account on its way out: signing out has thrown it away already, and the next one would find it.
        if (accountLifecycle.blocked) return
        // Local files own the active timeline even with Spotify parked behind it.
        // Their original timeline and effective shuffle permutation are saved together.
        val queue = queue ?: return saveTimeline()
        if (queue.items.isEmpty()) {
            playbackStore.clear()
            return
        }

        val historyHandoff = listeningRecorder?.playbackHandoff()
        playbackStore.save(
            SavedPlayback(
                tracks = queue.originalTracks.map(::toCatalogTrack),
                manualIndices = if (librespot?.keepsManualQueue == true)
                    queue.originalTracks.indices.filter { queue.originalTracks[it].queued }.toSet() else emptySet(),
                shuffleOrder = queue.shuffleOrder?.toList(),
                index = queue.currentIndex,
                positionMs = player.currentPosition.coerceAtLeast(0),
                repeatMode = (librespot ?: parkedSpotify)?.repeatMode ?: player.repeatMode,
                contextUri = queue.contextUri,
                contextOrdered = queue.contextIsOrdered,
                contextLabel = queue.contextLabel,
                listeningOccurrenceId = historyHandoff?.first,
                historyContinuity = historyHandoff?.second,
                cycleAnchorIndex = queue.cycleAnchorIndex,
            ),
        )
    }

    /**
     * The app's list Soloist was playing, saved for librespot (S7 review,
     * point 5): its songs with their context, the song heard and where. Smart
     * Shuffle's recommendations are not in it.
     */
    private fun saveHandover(handover: dev.lelonio.square.playback.soloist.SoloistQueue.Handover<androidx.media3.common.MediaItem>) {
        val tracks = handover.items.map { item ->
            val metadata = item.mediaMetadata
            CatalogTrack(
                uri = item.mediaId,
                name = metadata.title?.toString().orEmpty(),
                artist = metadata.artist?.toString().orEmpty(),
                artistUri = metadata.extras?.getString(dev.lelonio.square.ui.EXTRA_ARTIST_URI),
                artists = creditedArtists(metadata.extras),
                durationMs = metadata.durationMs ?: 0L,
                artworkUrl = metadata.artworkUri?.toString(),
            ).withRecordOf(metadata)
        }
        val extras = handover.items.getOrNull(handover.index)?.mediaMetadata?.extras
        playbackStore.save(
            SavedPlayback(
                tracks = tracks,
                // Shuffled it was, and shuffled it stays, in the order heard (R-19). The list's own
                // order is Soloist's to know.
                shuffleOrder = if (player.shuffleModeEnabled) tracks.indices.toList() else null,
                index = handover.index,
                manualIndices = handover.items.indices.filter {
                    handover.items[it].mediaMetadata.extras?.getBoolean(dev.lelonio.square.ui.EXTRA_PLAY_NEXT) == true
                }.toSet(),
                cycleAnchorIndex = 0,
                positionMs = handover.positionMs,
                repeatMode = player.repeatMode,
                contextUri = extras?.getString(dev.lelonio.square.ui.EXTRA_CONTEXT_URI),
                contextOrdered = extras?.getBoolean(dev.lelonio.square.ui.EXTRA_CONTEXT_ORDERED) == true,
                contextLabel = extras?.getString(dev.lelonio.square.ui.EXTRA_CONTEXT_LABEL).orEmpty(),
            ),
        )
    }

    /**
     * The same snapshot, taken from the player's own timeline.
     *
     * Everything written here is already in the media items — the app puts the
     * track's URI, its metadata and the context it came from into each one — so
     * this is a read of what is loaded rather than a second bookkeeping of it.
     */
    private fun saveTimeline() {
        // A window can contain 20 previous and 80 upcoming rows, including
        // repeated context tracks and old user entries. It is not the local
        // timeline. Use the same rule for periodic saves and for handback.
        val remote = (player as? SoloistPlayer)?.takeIf { it.showsSoloistQueue }
        if (remote != null) {
            val selection = remote.handover() ?: remote.currentMediaItem?.let {
                dev.lelonio.square.playback.soloist.SoloistQueue.Handover(
                    listOf(it), 0, remote.currentPosition.coerceAtLeast(0), null,
                )
            } ?: return
            return saveHandover(selection)
        }
        val count = player.mediaItemCount
        if (count == 0) {
            playbackStore.clear()
            return
        }
        // Soloist's timeline is in playback order, as librespot's. Saved as that one: before the shuffle.
        val original = (player as? SoloistPlayer)?.originalOrder()?.takeIf { it.first.size == count }
        val items = original?.first ?: (0 until count).map(player::getMediaItemAt)
        val tracks = items.map { item ->
            val metadata = item.mediaMetadata
            CatalogTrack(
                uri = item.mediaId,
                name = metadata.title?.toString().orEmpty(),
                artist = metadata.artist?.toString().orEmpty(),
                // Kept per track rather than taken from the current one: the
                // artist page a row opens is its own.
                artistUri = metadata.extras
                    ?.getString(dev.lelonio.square.ui.EXTRA_ARTIST_URI),
                artists = creditedArtists(metadata.extras),
                durationMs = metadata.durationMs ?: 0L,
                artworkUrl = metadata.artworkUri?.toString(),
            ).withRecordOf(metadata)
        }
        val shuffleOrder = original?.second ?: if (player.shuffleModeEnabled) i05TimelineOrder(player) else null
        val anchorInTimeline = (0 until count).firstOrNull { index ->
            player.getMediaItemAt(index).mediaMetadata.extras
                ?.getBoolean(dev.lelonio.square.ui.EXTRA_QUEUE_CYCLE_ANCHOR) == true
        } ?: 0
        val extras = player.currentMediaItem?.mediaMetadata?.extras
        playbackStore.save(
            SavedPlayback(
                tracks = tracks,
                shuffleOrder = shuffleOrder,
                manualIndices = if (player is SoloistPlayer) (0 until count).filter {
                    items[it].mediaMetadata.extras?.getBoolean(dev.lelonio.square.ui.EXTRA_PLAY_NEXT) == true
                }.toSet() else emptySet(),
                index = shuffleOrder?.takeIf { original == null }?.indexOf(player.currentMediaItemIndex)?.takeIf { it >= 0 }
                    ?: player.currentMediaItemIndex,
                cycleAnchorIndex = shuffleOrder?.takeIf { original == null }?.indexOf(anchorInTimeline)?.takeIf { it >= 0 }
                    ?: anchorInTimeline,
                positionMs = player.currentPosition.coerceAtLeast(0),
                repeatMode = player.repeatMode,
                contextUri = extras?.getString(dev.lelonio.square.ui.EXTRA_CONTEXT_URI),
                contextOrdered = extras?.getBoolean(dev.lelonio.square.ui.EXTRA_CONTEXT_ORDERED) == true,
                contextLabel = extras?.getString(dev.lelonio.square.ui.EXTRA_CONTEXT_LABEL).orEmpty(),
            ),
        )
    }

    /**
     * Puts the last queue back into a plain [androidx.media3.common.Player].
     *
     * Paused, like the Spotify one: see [dev.lelonio.square.data.PlaybackStore].
     * A queue saved by the other backend is left alone — its URIs mean nothing
     * to this player, and loading them would fill the screen with tracks that
     * fail one after another.
     */
    private fun restoreTimeline() {
        if (player.mediaItemCount > 0) return
        val saved = playbackStore.load() ?: return
        // The phone's own files belong to no backend, so they are matched
        // against the player that is actually behind the session rather than
        // against a catalogue.
        if (playerKind == PlayerKind.LOCAL) {
            if (!saved.tracks.all { dev.lelonio.square.data.LocalLibrary.isLocal(it.uri) }) return
        } else {
            if (saved.tracks.none { container.spotifyBackend.owns(it.uri) }) return
        }

        val permutation = saved.shuffleOrder?.takeIf { order ->
            order.size == saved.tracks.size && order.toSet() == saved.tracks.indices.toSet()
        }
        val selected = permutation?.getOrNull(saved.index) ?: saved.index
        val anchor = (permutation?.getOrNull(saved.cycleAnchorIndex) ?: saved.cycleAnchorIndex)
            .coerceIn(0, saved.tracks.lastIndex)
        player.setMediaItems(
            saved.tracks.mapIndexed { index, track ->
                androidx.media3.common.MediaItem.Builder()
                    .setMediaId(track.uri)
                    .setUri(track.uri)
                    .setMediaMetadata(
                        androidx.media3.common.MediaMetadata.Builder()
                            .setTitle(track.name)
                            .setArtist(track.artist)
                            .setAlbumTitle(track.album.ifEmpty { null })
                            .setDurationMs(track.durationMs.takeIf { it > 0 })
                            .setArtworkUri(track.artworkUrl?.let(android.net.Uri::parse))
                            .setExtras(
                                android.os.Bundle().apply {
                                    putBoolean(dev.lelonio.square.ui.EXTRA_QUEUE_CYCLE_ANCHOR, index == anchor)
                                    if (index in saved.manualIndices) putBoolean(dev.lelonio.square.ui.EXTRA_PLAY_NEXT, true)
                                    track.artistUri?.let {
                                        putString(dev.lelonio.square.ui.EXTRA_ARTIST_URI, it)
                                    }
                                    track.albumUri?.let { putString(dev.lelonio.square.ui.EXTRA_ALBUM_URI, it) }
                                    if (track.explicit) putBoolean(dev.lelonio.square.ui.EXTRA_EXPLICIT, true)
                                    val credited = track.artists.filter { it.uri != null }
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
                                    saved.contextUri?.let {
                                        putString(dev.lelonio.square.ui.EXTRA_CONTEXT_URI, it)
                                    }
                                    putBoolean(
                                        dev.lelonio.square.ui.EXTRA_CONTEXT_ORDERED,
                                        saved.contextOrdered,
                                    )
                                    putString(
                                        dev.lelonio.square.ui.EXTRA_CONTEXT_LABEL,
                                        saved.contextLabel,
                                    )
                                },
                            )
                            .build(),
                    )
                    .build()
            },
            selected.coerceIn(0, saved.tracks.lastIndex),
            saved.positionMs.coerceAtLeast(0),
        )
        (player as? androidx.media3.exoplayer.ExoPlayer)?.let { exo ->
            if (permutation != null) exo.setShuffleOrder(
                androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder(
                    permutation.toIntArray(), 0L),
            )
        }
        player.shuffleModeEnabled = permutation != null
        player.repeatMode = saved.repeatMode
        player.playWhenReady = false
        player.prepare()
        android.util.Log.i(TAG, "restored ${saved.tracks.size} tracks at ${saved.index}")
    }

    private fun toCatalogTrack(track: PlayQueue.Track) = CatalogTrack(
        uri = track.uri,
        name = track.title,
        artist = track.artist,
        artistUri = track.artistUri,
        artists = track.artists,
        albumUri = track.albumUri,
        explicit = track.explicit,
        durationMs = track.durationMs,
        artworkUrl = track.artworkUri?.toString(),
    )

    /** The record and the rating, as they came with the song (R-22): lost here, the player asked the network for them. */
    private fun CatalogTrack.withRecordOf(metadata: androidx.media3.common.MediaMetadata) = copy(
        album = metadata.albumTitle?.toString().orEmpty(),
        albumUri = metadata.extras?.getString(dev.lelonio.square.ui.EXTRA_ALBUM_URI),
        explicit = metadata.extras?.getBoolean(dev.lelonio.square.ui.EXTRA_EXPLICIT) == true,
    )

    private fun toQueueTrack(track: CatalogTrack) = PlayQueue.Track(
        uri = track.uri,
        title = track.name,
        artist = track.artist,
        artistUri = track.artistUri,
        artists = track.artists,
        albumUri = track.albumUri,
        explicit = track.explicit,
        durationMs = track.durationMs,
        artworkUri = track.artworkUrl?.let(android.net.Uri::parse),
    )

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        if (retirement != null) return null
        return session.also { live ->
            if (live?.isMediaNotificationController(controllerInfo) != true) noteIdleActivity()
        }
    }

    /** Media3 owns the playback foreground timeout; a paused queue is saved for resumption. */
    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        super.onUpdateNotification(session, startInForegroundRequired)
        // Whether the notification is up decides whether the watch shows its own entry.
        container.wearBridge.onNotificationUpdated()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Saved first: this is the last chance to record where the track was,
        // and stopping is what makes the position worth having.
        runCatching { savePlayback(); playbackStore.sync() }
        // Swiping the app away stops it. The service used to survive a swipe
        // while something was playing, on the grounds that killing audio
        // mid-track is rude, but a player that goes on after its app has been
        // dismissed is a player the gesture did not reach: the one obvious way
        // to stop it did nothing, and what was left was a notification the user
        // had already tried to get rid of.
        //
        // Unless the listener has asked for the music to survive the gesture
        // (R10, off by default): a swipe is easy to make by accident. Then the
        // service is left alone while something plays, whichever player it is,
        // and the notification is still what stops it.
        val native = player as? LibrespotPlayer
        if (KeepPlayingOnClose.keepsService(
                container.preferences.keepPlayingOnClose.value,
                native?.isLocalPlaybackRequested ?: player.playWhenReady,
                player.playbackState,
            )
        ) {
            if (!isPlaybackOngoing) session?.let { onUpdateNotification(it, true) }
            android.util.Log.i(TAG, "task removed while playing: kept alive by the setting")
            return
        }
        //
        // Media3's own helper rather than a bare stopSelf: it pauses every
        // player attached to the service first, so the engine is told to stop
        // instead of being cut off when onDestroy releases it.
        detachAirPodsPlayer()
        native?.stopMirroring()
        pauseAllPlayersAndStopSelf()
        stillWidget()
        // A watch or a car may still hold the service up, and what is played from there is news as well (L-3).
        listenToFront()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(headphonesOff) }
        stillWidget()
        abortSoloistTrial()
        soloistChanges.close()
        runCatching { soloistLink.release() }
        val ending = retirement ?: checkNotNull(connections.beginRetirement(force = true))
        SpotifyVideoMode.invalidateRequests()
        videoSelectionBinding?.close()
        videoSelectionBinding = null
        VideoPlaybackQueue.clear()
        detachAirPodsPlayer()
        stopObservingForSaving()
        endWait()
        // Nothing is waited for any more. Why the last wait ended is still so, and the app may be opened on it later.
        NetworkWait.set(null, NetworkWait.ended)
        stayAwake(0)
        phoneVolume.close()
        listeningRecorder?.close()
        container.wearBridge.detach()
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            systemRouter?.let { router ->
                runCatching { router.unregisterRouteCallback(systemRouteCallback!!) }
            }
            systemRouter = null
        }
        networkCallback?.let { callback ->
            runCatching {
                getSystemService(android.net.ConnectivityManager::class.java)
                    ?.unregisterNetworkCallback(callback)
            }
        }
        networkCallback = null
        if (activeService === this) activeService = null
        val dyingSession = session
        val dyingPlayer = player
        session = null
        if (!accountLifecycle.blocked) runCatching { savePlayback() }
        runCatching { playbackStore.sync() }
        scope.cancel()
        ownershipScope.launch {
            try {
                accountLifecycle.exclusive {
                    closeNativePolicyBinding()
                    container.downloadQueue.stopAndJoin()
                    container.wearBridge.files.stopAndJoin()
                    (dyingPlayer as? LibrespotPlayer)?.shutdownEngineOnRelease = false
                    parkedSpotify?.shutdownEngineOnRelease = false
                    dyingPlayer.release()
                    parkedSpotify?.release()
                    dyingSession?.release()
                    if (engineStarted || librespot != null || parkedSpotify != null) {
                        withContext(Dispatchers.IO) { closeNativePolicyBinding(); NativeBridge.shutdown() }
                        audioOutput.release()
                    }
                    engineStarted = false
                    engineUp = false
                }
            } finally { connections.finish(ending) }
        }.also { nativeTeardownWork = it }
        super.onDestroy()
    }

    companion object {
        internal val connections = PlaybackConnectionGate()
        private const val TAG = "PlaybackService"
        private const val PHONE_ACQUISITION_MS = 4_000L
        private const val COLD_MEDIA_BUTTON_TIMEOUT_MS = 15_000L

        /** How long the account must say "elsewhere" before Soloist's player gives way (S5). */
        private const val SOLOIST_ELSEWHERE_MS = 1_500L

        /** How often Soloist's silence is looked for: with no network or the copy due, and otherwise. */
        private const val SOLOIST_WATCH_MS = 250L
        private const val SOLOIST_WATCH_IDLE_MS = 1_000L

        /** After the account has not said who has the music, how long before it is asked again. */
        private const val ACCOUNT_AGAIN_MS = 1_000L

        /** An account that answers this soon is there, and a stop of Soloist's is somebody's. */
        private const val SOMEBODYS_STOP_MS = 2_000L

        /** A song back within this of its start, from further on, has started over. */
        private const val SONG_AGAIN_MS = 3_000L

        /** Past this a song has begun: moved to Soloist now, it would change quality halfway. */
        private const val SONG_BEGUN_MS = 10_000L

        /** The engine parked behind a file may still say, for this long, that its song plays. */
        private const val PARKED_ECHO_MS = 1_500L

        /** How long the phone stays awake waiting for a network, and once there is one again. */
        private const val WAIT_AWAKE_MS = 10 * 60_000L
        private const val BACK_AWAKE_MS = 60_000L
        private const val WAIT_LOOK_MS = 1_000L

        /** «In attesa della rete» is said after this long with nothing heard. */
        private const val SAY_AFTER_MS = 2_000L
        private val accountLifecycle = AccountLifecycle()
        private val ownershipScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private var activeService: PlaybackService? = null
        private var logoutWork: Deferred<Unit>? = null
        private var nativeTeardownWork: Job? = null

        /** Route requests from the device picker use the same handover fence as the service. */
        internal suspend fun <T> withUserOutputSelection(action: suspend () -> T): T =
            withContext(Dispatchers.Main.immediate) {
                val service = activeService
                if (service != null) service.withOutputSelection(action) else action()
            }

        /** Read-only guard for process-local media automation; does not start or bind playback. */
        internal val mediaAccountEpoch: Long
            get() = accountLifecycle.generation

        /** Process-local API; no exported action or caller-controlled Intent. Main thread only. */
        internal fun disconnectAccount(): Deferred<Unit> {
            SpokenRequest.decided()
            activeService?.closeNativePolicyBinding()
            accountLifecycle.invalidate()
            // The song it was about goes with the account.
            NetworkWait.set(NetworkWait.missing.value)
            // And so does the hour it was to stop at: it stopped the music of the next one.
            SleepTimer.cancel()
            activeService?.localDataNativeVerified = false
            activeService?.container?.accountLocalData?.revoke()
            activeService?.container?.downloadQueue?.stop()
            VideoPlaybackQueue.clear()
            PlaybackAirPodsMediaBridge.changed()
            activeService?.engineUp = false
            logoutWork?.takeIf { it.isActive }?.let { return it }
            return ownershipScope.async<Unit> {
                withContext(NonCancellable) {
                    accountLifecycle.exclusive { activeService?.tearDownAccount() }
                }
            }.also { logoutWork = it }
        }

        internal suspend fun awaitAccountTeardown() { logoutWork?.await() }
        internal fun authenticatedAccount() { accountLifecycle.activate() }
        /** Gate download wake/start until a new authentication has completed. */
        val accountAllowsDownloads: Boolean get() = !accountLifecycle.blocked


        /** How long the music takes to go quiet at the end of a sleep timer. */
        private const val SLEEP_FADE_MS = 6_000L
        private const val SLEEP_FADE_STEPS = 60

        /** How often the end-of-track timer looks at the clock. */
        private const val END_WATCH_MS = 200L

        /** How close to its end a song is stopped, before any crossfade. */
        private const val END_STOP_MS = 400L

        /** How close a song has to have been for a change of track to be its end. */
        private const val END_NEAR_MS = 2_500L

        /** And in a Mix playlist, when nobody asked for the change. */
        private const val MIX_NEAR_MS = 30_000L

        /** One step of a fade through the engine's volume. */
        private const val ENGINE_FADE_STEP_MS = 50L

        /**
         * How often the Connect device is checked for still being there, and
         * the account asked what its other devices are doing.
         *
         * Fifteen seconds: long enough that the check itself costs nothing,
         * short enough that a laptop starting a song shows up on the phone
         * before the chorus even when the push that should have said so was
         * missed.
         */
        private const val DEVICE_WATCH_MS = 15_000L

        /**
         * Every how many ticks the account is asked with the app off screen.
         *
         * A minute. The notification is the only thing looking then, and a
         * request a minute keeps it honest without keeping the radio up.
         */
        private const val BACKGROUND_CLUSTER_TICKS = 4L

        /** How often the position is written back while playing. */
        private const val SAVE_INTERVAL_MS = 10_000L

        /** How long Spotify is given to see a republished context before the handover. */

        /** How many looked-up tracks of another device's queue are remembered. */
        private const val DESCRIBED_QUEUE_MAX = 500

        /** What the engine reports for an account it cannot stream to. */
        private const val PREMIUM_REQUIRED = "premium account required"

        /** Tells the service a Spotify session now exists. */
        /** Readings in a row before the connection is called good or bad. */
        private const val SLOW_TICKS_TO_TURN = 2

        const val ACTION_CONNECT = "dev.lelonio.square.action.CONNECT"
        private const val EXTRA_NETWORK_REVISION = "spotify-network-revision"

        fun connect(context: android.content.Context) {
            val revision = SpotifyNetworkPolicy.revision
            context.startService(
                Intent(context, PlaybackService::class.java).setAction(ACTION_CONNECT)
                    .putExtra(EXTRA_NETWORK_REVISION, revision),
            )
        }
    }
}

/** Where the music goes on once the video is left. */
internal data class AfterVideo(val index: Int, val positionMs: Long, val play: Boolean)

/**
 * [queue] is the player parked behind the video, with the list the listener is
 * in. A video that ends is a song that ended (R-9): on «repeat one» it starts
 * over, and after the last song of the list nothing plays. It used to go to the
 * next one in the first case, and back to the middle of the same in the second.
 */
internal fun afterVideo(request: SpotifyVideoMode.Request, queue: Player, videoMs: Long, playing: Boolean): AfterVideo {
    val here = queue.currentMediaItemIndex
    val unset = androidx.media3.common.C.INDEX_UNSET
    // Next and previous are about the list, whatever «repeat one» says of the song.
    fun beside(forward: Boolean): Int {
        val mode = if (queue.repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else queue.repeatMode
        val timeline = queue.currentTimeline
        if (here !in 0 until timeline.windowCount) return unset
        return if (forward) timeline.getNextWindowIndex(here, mode, queue.shuffleModeEnabled)
            else timeline.getPreviousWindowIndex(here, mode, queue.shuffleModeEnabled)
    }
    return when (request) {
        is SpotifyVideoMode.Request.Skip -> {
            val to = beside(request.forward)
            when {
                to != unset -> AfterVideo(to, 0L, playing)
                request.forward -> AfterVideo(here, videoMs, playing)
                else -> AfterVideo(here, 0L, playing)
            }
        }
        is SpotifyVideoMode.Request.Listen -> AfterVideo(here, request.positionMs.coerceAtLeast(0), playing)
        else -> {
            val to = if (queue.repeatMode == Player.REPEAT_MODE_ONE) here else beside(forward = true)
            if (to != unset) AfterVideo(to, 0L, playing) else AfterVideo(here, 0L, play = false)
        }
    }
}

/**
 * The language Spotify should answer in.
 *
 * Read from the resources rather than from the device, so it follows what the
 * app is actually showing: today that is Italian for everyone, and the day it
 * has more languages this keeps pointing at the one in use.
 */
/**
 * The language to ask Spotify to answer in.
 *
 * Read from the app's own setting rather than from this context's resources: a
 * service is not re-created when the language changes, and its configuration
 * would still be yesterday's.
 */
private fun android.content.Context.appLanguage(): String =
    (applicationContext as dev.lelonio.square.SquareApplication).language.language()
