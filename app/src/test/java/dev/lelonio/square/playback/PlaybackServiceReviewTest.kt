@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import android.app.Application
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import android.view.KeyEvent
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaLibraryService
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.auth.TokenStore
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.PlaybackStore
import dev.lelonio.square.data.RemoteConnect
import dev.lelonio.square.data.RemotePlayback
import dev.lelonio.square.data.RemoteQueue
import dev.lelonio.square.data.SavedPlayback
import dev.lelonio.square.playback.soloist.EngineDecision
import dev.lelonio.square.playback.soloist.DownloadNetwork
import dev.lelonio.square.playback.soloist.SoloistDownloads
import dev.lelonio.square.playback.soloist.SoloistEngineChoice
import dev.lelonio.square.playback.soloist.SoloistEntity
import dev.lelonio.square.playback.soloist.SoloistEvent
import dev.lelonio.square.playback.soloist.SoloistMessages
import dev.lelonio.square.playback.soloist.SoloistPlayRequest
import dev.lelonio.square.playback.soloist.SoloistQueueSender
import dev.lelonio.square.playback.soloist.SoloistPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import dev.lelonio.square.ui.togglePlay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** Real service methods and player listeners, including the account-lock handover watcher. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = PlaybackServiceReviewTest.Host::class)
class PlaybackServiceReviewTest {
    class Host : Application(), CoreHost {
        override val qualityIsAutomatic = false
        var nothingPlayable = 0
        override fun onNothingPlayable() { nothingPlayable++ }
        var keptElsewhere = 0
        override fun onMusicKeptElsewhere() { keptElsewhere++ }
    }

    private val context get() = RuntimeEnvironment.getApplication()
    private val main get() = shadowOf(Looper.getMainLooper())
    private val store get() = PlaybackStore(context)
    private lateinit var service: PlaybackService
    private lateinit var app: SquareApplication
    private lateinit var local: LibrespotPlayer
    private lateinit var link: SoloistLink
    private var pauses = 0
    private var reclaims = 0
    private var connectOwner: String? = null

    /** Whether music is coming out of [connectOwner], or it was only paused there. */
    private var ownerPlays = true
    private var networkHere = true
    private var sessionLost = false

    /** The engine of the sequences at random, that answers as the real one: null is one that says what the test says. */
    private var acting: ActingLibrespot? = null

    /** The integrated player goes on by itself, as with the session lost. */
    private var noDevice = false

    /** No engine yet: whatever is loaded into it is refused. */
    private var engineMissing = false

    /** What the last load carried, for the engine to give back with its request. */
    private var loadNonce: String? = null

    /** Whether the account answers when asked who has the music, and how many times it was asked. */
    private var accountAnswers = true
    private var accountAsked = 0

    /** How long it takes over it. */
    private var accountTakesMs = 0L
    private suspend fun account(): Boolean {
        accountAsked++
        if (accountTakesMs > 0) kotlinx.coroutines.delay(accountTakesMs)
        return accountAnswers && accountReached()
    }
    @Volatile private var accountReached: () -> Boolean = { true }

    /** Whether a Play for Soloist gets to the account: null is always. */
    @Volatile private var playReached: (() -> Boolean)? = null
    private val handback = mutableListOf<String>()

    /** The account's last song, each time it was taken here; asked for from a thread of its own. */
    private val taken = java.util.concurrent.CopyOnWriteArrayList<String>()
    private var loads = 0
    private var lastLoad: Pair<Int, Boolean>? = null
    private var localPlays = 0
    private var soloistOwns = false
    private var activeDevice: String? = null
    private val queue = PlayQueue()
    private val requests = LinkedBlockingQueue<SoloistPlayRequest>()
    private val switches = SoloistProcessFlags.switches
    private var beforePlayReturns: () -> Unit = {}
    private val keepSounding = mutableListOf<Boolean>()
    private var failAfterSwap = false
    private val tracks = listOf("first", "second", "third").map { id ->
        CatalogTrack("spotify:track:$id", id, "Artist")
    }

    /** What would have closed the app: under a test it is only written down, and the test went on (22/12). */
    private val crashes = java.util.concurrent.CopyOnWriteArrayList<Throwable>()

    @Before fun setup() {
        crashes.clear()
        Thread.currentThread().setUncaughtExceptionHandler { _, crash -> crashes += crash }
        service = Robolectric.buildService(PlaybackService::class.java).get()
        app = SquareApplication()
        ReflectionHelpers.callInstanceMethod<Unit>(app, "attachBaseContext",
            ReflectionHelpers.ClassParameter.from(Context::class.java, context))
        ReflectionHelpers.setField(app, "tokenStore\$delegate", lazyOf(TokenStore(
            context.getSharedPreferences("review-tokens", Context.MODE_PRIVATE), "review-tokens",
            { "test" }, { _, _ -> error("no network in the test") }, { 0L },
        )))
        ReflectionHelpers.setField(app.spotifyBackend, "queue", queue)
        local = LibrespotPlayer(context, Looper.getMainLooper(), queue,
            fadeOutThen = { it() }, fadeIn = {},
            loadQueueCommand = { uris, index, play, at, _, _, nonce ->
                check(!engineMissing) { "the engine is not running" }
                handback += "load $index $play $at"
                acting?.load(uris, index, play, at.toLong())
                loadNonce = nonce
                check(play || connectOwner == null) { "another device has playback" }
                loads++
                lastLoad = index to play
            },
            playCommand = { localPlays++; acting?.play() }, pauseCommand = { pauses++; acting?.pause() }, refreshRemoteState = {},
            queueIsAdopted = { !noDevice && acting?.hasADevice != false }, nativeQueueSnapshot = { "{}" },
            elsewhereCommand = { connectOwner != null }, elsewhereDevice = { connectOwner },
            takeOverCommand = { reclaims++; handback += "takeOver" },
            networkPresent = { networkHere }, sessionLost = { sessionLost },
            accountAnew = ::account, listenerChose = {}, elsewherePlays = { ownerPlays },
            stepCommand = { forward -> acting?.steps(forward) },
            resumeCommand = { list, song, at ->
                check(!engineMissing) { "the engine is not running" }
                taken += "$song of $list at $at"
                acting?.takesTheAccountsSong(list, song, at.toLong())
            },
        ).also { it.shutdownEngineOnRelease = false }
        ReflectionHelpers.setField(service, "container", app)
        ReflectionHelpers.setField(service, "playbackStore", store)
        ReflectionHelpers.setField(service, "player", local)
        ReflectionHelpers.setField(service, "librespot", local)
        val anew: suspend () -> Boolean = ::account
        ReflectionHelpers.setField(service, "accountAnew", anew)
        SoloistProcessFlags.switches = object : SoloistProcessFlags.Switches {
            override fun keepSounding(on: Boolean) { keepSounding += on }
            override fun soloistOwns(on: Boolean) {
                soloistOwns = on
                check(!on || !failAfterSwap) { "failure after installing Soloist" }
            }
            override fun connectHidden(on: Boolean) = Unit
        }
    }

    @After fun release() {
        ReflectionHelpers.getField<MediaLibraryService.MediaLibrarySession?>(service, "session")?.release()
        ReflectionHelpers.callInstanceMethod<Unit>(service, "abortSoloistTrial")
        ReflectionHelpers.getField<CoroutineScope>(service, "scope").cancel()
        if (::link.isInitialized) {
            link.release()
            app.wearBridge.detach()
        }
        ReflectionHelpers.callInstanceMethod<Unit>(service, "detachAirPodsPlayer")
        val front = ReflectionHelpers.getField<androidx.media3.common.Player>(service, "player")
        if (front !== local) front.release()
        local.release()
        RemoteConnect.clear()
        store.clear()
        NetworkWait.set(null)
        ReflectionHelpers.setStaticField(PlaybackService::class.java, "activeService", null)
        try {
            // Cancellation resumes the trial cleanup on Main. Keep the fake
            // installed through its finally block, including keepSounding(false).
            main.idle()
            val cleanup = ReflectionHelpers.getField<kotlinx.coroutines.Job?>(service, "soloistCleanup")
            assertFalse("trial cleanup still pending", cleanup?.isCompleted == false)
            // The account's lock is the process's. A question on its way when the test ends gives it back on Main, and
            // Robolectric empties Main before the next one: left locked, no test after that had Soloist any more (132
            // fell at once, 22/12). Waited for here, and the test that keeps it falls, not the others.
            val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (accountMutex.isLocked && System.nanoTime() < until) { main.idle(); Thread.sleep(5) }
            assertFalse("the account's lock is still held", accountMutex.isLocked)
            // Nor is Soloist's engine this test's alone: the link has it stopped from a thread of its own, and one that
            // comes late takes away what the next test has said of it (the odd falls of [acquire]'s, 22/12).
            val stops = ReflectionHelpers.getStaticField<CoroutineScope>(SoloistLink::class.java, "PROCESS")
                .coroutineContext[kotlinx.coroutines.Job]!!
            while (stops.children.any() && System.nanoTime() < until) { main.idle(); Thread.sleep(5) }
            assertFalse("Soloist is still being stopped", stops.children.any())
            crashes.firstOrNull()?.let { throw AssertionError("the app closes", it) }
        } finally {
            Thread.currentThread().uncaughtExceptionHandler = null
            SoloistProcessFlags.switches = switches
        }
    }

    private val accountLifecycle get() = ReflectionHelpers.getStaticField<dev.lelonio.square.auth.AccountLifecycle>(
        PlaybackService::class.java, "accountLifecycle")
    private val accountMutex get() = ReflectionHelpers.getField<kotlinx.coroutines.sync.Mutex>(accountLifecycle, "mutex")

    private fun choose(index: Int = 1, at: Long = 1_000L) {
        local.setMediaItems(tracks.map { MediaItem.Builder().setMediaId(it.uri).build() }, index, at)
    }

    @Test fun removingTaskKeepsAnAcceptedPlayDuringTheFirstLoad() {
        app.preferences.setKeepPlayingOnClose(true)
        choose()
        local.play()
        service.onTaskRemoved(null)
        assertFalse(shadowOf(service).isStoppedBySelf)
        assertEquals(0, pauses)
        assertTrue(local.isLocalPlaybackRequested)
        main.idle()
        assertEquals(1, loads)
    }

    @Test fun removingTaskWithRemoteMusicStopsThisService() {
        app.preferences.setKeepPlayingOnClose(true)
        local.showRemote(RemotePlayback(
            "pc", "PC", tracks[0].uri, "Song", "Artist", "", "", "", 0, 60_000,
            playing = true, shuffle = false, repeatContext = false, repeatTrack = false,
        ))
        assertTrue(local.isPlaying)
        service.onTaskRemoved(null)
        assertTrue(shadowOf(service).isStoppedBySelf)
        assertFalse(local.isRemotePlayback)
    }

    @Test fun revocationBetweenBroadcastAndStartFinishesTheForegroundRequest() {
        store.save(SavedPlayback(tracks, index = 0, positionMs = 0))
        val receiver = ColdMediaButtonReceiver { true }
        receiver.onReceive(context, Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(
            Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY),
        ))
        val admittedStart = shadowOf(context).nextStartedService
        assertTrue(ColdMediaButtonReceiver.admitted(admittedStart))
        service.onStartCommand(admittedStart, 0, 1)
        assertTrue(shadowOf(service).isStoppedBySelf)
        assertEquals(androidx.media3.session.DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID,
            shadowOf(service).lastForegroundNotificationId)
        assertFalse(local.isLocalPlaybackRequested)
    }

    @Test fun twoResumeCommandsWithoutConfirmedPlayStillTimeOut() {
        ReflectionHelpers.callInstanceMethod<Unit>(service, "attachAirPodsPlayer")
        ReflectionHelpers.callInstanceMethod<Unit>(service, "watchColdMediaButtonPlay")
        ReflectionHelpers.callInstanceMethod<Unit>(service, "transportIntent")
        choose()
        ReflectionHelpers.callInstanceMethod<Unit>(service, "transportIntent")
        local.play()
        main.idleFor(Duration.ofMillis(14_999))
        assertFalse(shadowOf(service).isStoppedBySelf)
        assertFalse(local.isPlaying)
        main.idleFor(Duration.ofMillis(1))
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test fun aConfirmedLocalPlayDisarmsTheColdStartDeadlineEvenIfItThenPauses() {
        ReflectionHelpers.callInstanceMethod<Unit>(service, "attachAirPodsPlayer")
        ReflectionHelpers.callInstanceMethod<Unit>(service, "watchColdMediaButtonPlay")
        choose()
        local.play()
        main.idle()
        local.onEvent("playing", local.currentMediaItem!!.mediaId, 1_000L)
        main.idle()
        assertTrue(local.isPlaying)
        local.pause()
        local.onEvent("paused", local.currentMediaItem!!.mediaId, 1_000L)
        main.idleFor(Duration.ofSeconds(15))
        assertFalse(shadowOf(service).isStoppedBySelf)
    }

    private fun observeSoloist(accountConfirmed: () -> Boolean = { true }) {
        context.applicationInfo.nativeLibraryDir = context.cacheDir.resolve("fixture-native").absolutePath
        link = SoloistLink(context, isDownloaded = { false }, offline = { false }, accountConfirmed = accountConfirmed,
            anotherDevice = { localDevice -> RemoteConnect.isAnotherDevice(activeDevice, localDevice) },
            elsewherePlays = { ownerPlays })
        ReflectionHelpers.setField(service, "soloistLink\$delegate", lazyOf(link))
        ReflectionHelpers.setField(link, "decision", EngineDecision(SoloistEngineChoice.SOLOIST))
        ReflectionHelpers.setField(link, "sender", object : SoloistQueueSender {
            override fun play(request: SoloistPlayRequest): Boolean {
                val reached = playReached?.invoke() ?: true
                if (reached) requests.offer(request)
                beforePlayReturns()
                return reached
            }
            override fun edit(op: String, uid: String, before: String?): Boolean = false
            override fun command(body: String): Boolean = false
        })
        val sessionPlayer = ReflectionHelpers.callInstanceMethod<androidx.media3.common.Player>(service, "attachAirPodsPlayer")
        val session = MediaLibraryService.MediaLibrarySession.Builder(
            context, sessionPlayer, object : MediaLibraryService.MediaLibrarySession.Callback {},
        ).setId("reproduction-review").build()
        ReflectionHelpers.setField(service, "session", session)
        ReflectionHelpers.callInstanceMethod<Unit>(service, "observeSoloistReadiness")
        main.idle()
    }

    private fun ready() {
        ReflectionHelpers.getField<MutableStateFlow<Boolean>>(link, "_playsNow").value = true
        main.idle()
    }

    private val front get() = ReflectionHelpers.getField<androidx.media3.common.Player>(service, "player")
    private val sessionPlayer get() =
        ReflectionHelpers.getField<MediaLibraryService.MediaLibrarySession>(service, "session").player

    @Test fun cachedReadinessCannotMoveAQueueAfterAccountRevocation() {
        observeSoloist(accountConfirmed = { false })
        choose()
        ready()
        assertFalse(link.wantsSoloist(local.currentMediaItem?.mediaId))
        assertSame(local, front)
    }

    @Test fun readinessWhileBufferingRetriesAndPausedShuffleReachesSoloistOnFirstPlay() {
        observeSoloist()
        choose()
        ready()
        assertSame(local, front)
        local.shuffleModeEnabled = true
        val order = (0 until local.mediaItemCount).map { local.getMediaItemAt(it).mediaId }
        val index = local.currentMediaItemIndex
        local.onEvent("paused", local.currentMediaItem!!.mediaId, 1_000L)
        main.idle()
        assertTrue(handoverDiagnostics(), front is SoloistPlayer)
        assertFalse(front.playWhenReady)
        assertNull(requests.poll())
        sessionPlayer.play()
        val request = requests.poll(5, TimeUnit.SECONDS)!!
        assertEquals(order, request.uris)
        assertEquals(index, request.index)
        assertTrue(front.shuffleModeEnabled)
    }

    private fun startTrial(): SoloistPlayRequest {
        observeSoloist()
        choose()
        local.play()
        main.idle()
        local.onEvent("playing", local.currentMediaItem!!.mediaId, 1_000L)
        main.idle()
        ready()
        assertSame(local, front)
        return checkNotNull(requests.poll(5, TimeUnit.SECONDS), ::handoverDiagnostics)
    }

    private fun handoverDiagnostics(): String =
        "settled=${local.canHandOverQueue}, play=${local.isLocalPlaybackRequested}, " +
            "preferred=${link.wantsSoloist(local.currentMediaItem?.mediaId)}, " +
            org.robolectric.shadows.ShadowLog.getLogsForTag("PlaybackService").joinToString {
                "${it.msg} ${it.throwable?.stackTraceToString()}"
            }

    private fun confirmTrack(uri: String) {
        val events = ReflectionHelpers.getField<MutableSharedFlow<SoloistEvent>>(link.soloist.engine, "_events")
        events.tryEmit(SoloistEvent.PlaybackState(
            "playing", SoloistEntity(uri, "track", "Song", 60_000, null, emptyList(), null),
            null, null, null, true, null,
        ))
        main.idleFor(Duration.ofMillis(100))
    }

    private fun writeAudio() {
        musicGoesOut()
        main.idleFor(Duration.ofMillis(100))
    }

    @Test fun theServiceMovesAndPausesLibrespotOnlyAfterSoloistAudio() {
        val request = startTrial()
        assertEquals(0, pauses)
        confirmTrack(request.uris[request.index])
        assertSame(local, front)
        assertEquals(0, pauses)
        writeAudio()
        assertTrue(front is SoloistPlayer)
        assertEquals(1, pauses)
    }

    @Test fun soundOfAnEarlierSongCannotEndTheTrial() {
        val request = startTrial()
        writeAudio()
        confirmTrack(request.uris[request.index])
        assertSame("that sound came before the song", local, front)
        assertEquals(0, pauses)
        writeAudio()
        assertTrue(front is SoloistPlayer)
    }

    @Test fun readinessDuringACallLeavesTheResumeWithTheSessionPlayer() {
        observeSoloist()
        choose()
        local.play()
        main.idle()
        val uri = local.currentMediaItem!!.mediaId
        local.onEvent("playing", uri, 1_000L)
        main.idle()
        val focus = shadowOf(context.getSystemService(AudioManager::class.java)).lastAudioFocusRequest.listener
        focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        local.onEvent("paused", uri, 1_250L)
        main.idle()
        ready()
        assertSame("the interrupted session must keep its resume", local, front)
        assertFalse(soloistOwns)
        assertNull(requests.poll())
        val playsBeforeGain = localPlays
        repeat(2) { focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN) }
        assertEquals(playsBeforeGain + 1, localPlays)
        assertTrue(local.isLocalPlaybackRequested)
        local.onEvent("playing", uri, 1_250L)
        main.idle()
        val request = checkNotNull(requests.poll(5, TimeUnit.SECONDS), ::handoverDiagnostics)
        assertEquals(uri, request.uris[request.index])
        confirmTrack(uri)
        writeAudio()
        assertTrue(front is SoloistPlayer && front.isPlaying && soloistOwns)
        assertFalse(local.isLocalPlaybackRequested)
        assertNull(requests.poll())
    }

    private val focusListener get() =
        shadowOf(context.getSystemService(AudioManager::class.java)).lastAudioFocusRequest.listener

    @Test fun pcTransferDuringACallCannotWritePcmBeforeThePlayerIsInstalled() {
        observeSoloist()
        choose()
        local.play()
        main.idle()
        val uri = local.currentMediaItem!!.mediaId
        local.onEvent("playing", uri, 1_000L)
        main.idle()
        val listener = focusListener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        local.onEvent("paused", uri, 1_250L)
        ready()
        setSoloistActive()
        assertSame(local, front)
        val audio = link.soloist.audioBridge
        SoloistTestFeed(audio).use { feed ->
            val before = audio.audioWriteRevision
            confirmTrack(uri)
            feed.send(dev.lelonio.square.playback.soloist.PcmPacket.Resume)
            feed.write()
            assertEquals("no grant for this output", before, audio.audioWriteRevision)
            assertFalse(feed.playing)
            listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            main.idle()
            assertTrue(front is SoloistPlayer)
            confirmTrack(uri)
            feed.write()
            assertTrue(feed.playing && audio.audioWriteRevision > before)
        }
    }

    /** Past five minutes of a call the service took itself for idle and went, and the end of the call found no player. */
    @Test fun aLongCallIsNoReasonToLetThePlayerGo() {
        playingOnLibrespot()
        val kept = { ReflectionHelpers.callInstanceMethod<PlaybackIdleFacts>(service, "idleFacts").keepsAlive }
        val listener = focusListener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        local.onEvent("paused", tracks[1].uri, 2_000L)
        main.idle()
        assertFalse(local.playWhenReady)
        assertTrue("nobody is there when the call ends", kept())
        // The headphones taken off during it: nothing is to come back, and it is a pause like any other.
        context.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        main.idle()
        assertFalse(kept())
    }

    @Test fun callAfterTrialPlayMustReclaimTheAccountOnGain() = interruptedTrial(false)
    @Test fun ownActivationAfterInterruptionIsNotATransferFromAPc() = interruptedTrial(true)

    /** The worker that sends the Play lives in real time: the call can end while the cleanup still waits for it. */
    @Test fun aGainDuringTheCleanupStillReclaimsTheAccount() {
        RemoteConnect.setSoloistDevice("soloist")
        val unblock = CountDownLatch(1)
        beforePlayReturns = { check(unblock.await(30, TimeUnit.SECONDS)) }
        val request = startTrial()
        val worker = trialWorker()
        setSoloistActive()
        val listener = focusListener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        local.onEvent("paused", request.uris[request.index], 1_200L)
        main.idleFor(Duration.ofMillis(SoloistLink.CLEANUP_MS - 100))
        val posted = CountDownLatch(1)
        worker.invokeOnCompletion { posted.countDown() }
        unblock.countDown()
        assertTrue("worker did not stop", posted.await(5, TimeUnit.SECONDS))
        repeat(2) { listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN) }
        main.idle()
        assertEquals(1, reclaims)
        assertTrue(local.isLocalPlaybackRequested)
        assertNull(requests.poll())
    }

    private fun trialWorker(): kotlinx.coroutines.Job {
        val trial = ReflectionHelpers.getField<Any>(service, "soloistTrial")
        return ReflectionHelpers.getField(ReflectionHelpers.getField<SoloistPlayer>(trial, "candidate"), "worker")
    }

    private fun interruptedTrial(late: Boolean) {
        RemoteConnect.setSoloistDevice("soloist")
        val request = startTrial()
        val worker = trialWorker()
        if (!late) setSoloistActive()
        val listener = focusListener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        local.onEvent("paused", request.uris[request.index], 1_200L)
        if (late) setSoloistActive()
        // Behind the cleanup's join: its continuation is on Main when this opens.
        main.idle()
        val posted = CountDownLatch(1)
        worker.invokeOnCompletion { posted.countDown() }
        assertTrue("worker did not stop", posted.await(5, TimeUnit.SECONDS))
        main.idleFor(Duration.ofMillis(SoloistLink.CLEANUP_MS + 100))
        assertSame(local, front)
        assertEquals(0, reclaims)
        repeat(2) { listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN) }
        main.idle()
        assertEquals("play alone is ignored when Soloist owns Connect", 1, reclaims)
        assertTrue(local.isLocalPlaybackRequested)
        assertNull(requests.poll())
    }

    @Test fun unavailableSoloistReturnsTheResumeToLibrespotOnlyAfterGain() = handbackAfterCall("soloist")
    @Test fun unavailableSoloistCannotTakeTheResumeFromAPc() = handbackAfterCall("pc")

    private fun handbackAfterCall(device: String) {
        RemoteConnect.setSoloistDevice("soloist")
        val request = startTrial()
        val uri = request.uris[request.index]
        confirmTrack(uri)
        writeAudio()
        assertTrue(front is SoloistPlayer)
        val listener = focusListener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        main.idle()
        ReflectionHelpers.getField<MutableStateFlow<Boolean>>(link, "_playsNow").value = false
        // The picker drops an unavailable device before the cluster catches up.
        RemoteConnect.setSoloistDevice(null)
        activeDevice = device
        connectOwner = device
        main.idle()
        assertFalse(local.isLocalPlaybackRequested)
        repeat(2) { listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN) }
        main.idle()
        assertSame(handoverDiagnostics(), local, front)
        assertEquals("resume only our interrupted queue", device == "soloist", local.isLocalPlaybackRequested)
        assertEquals(uri, local.currentMediaItem?.mediaId)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun coldStartWarmsOnceAfterReconciliationAndExpiresWithoutPlayback() {
        for (play in listOf(false, true)) {
            val clock = TestScope()
            val warmup = SoloistWarmup()
            var eligible = false
            val starts = mutableListOf<Boolean>()
            var stops = 0
            fun checkReady() = warmup.start(clock, { eligible }, { starts += it }, { stops++; true })
            checkReady()
            assertTrue(starts.isEmpty())
            eligible = true
            checkReady()
            checkReady()
            assertEquals(listOf(true), starts)
            if (play) warmup.requestPlayback()
            clock.advanceTimeBy(60_001)
            clock.runCurrent()
            assertEquals(if (play) 0 else 1, stops)
            if (!play) {
                checkReady()
                assertEquals(1, starts.size)
                warmup.requestPlayback()
                checkReady()
                assertEquals(listOf(true, false), starts)
            }
        }
    }

    @Test fun firstMiniPlayerPlayWhileSoloistRestartsDoesNotRevokePendingAdoption() {
        observeSoloist()
        choose()
        main.idle()
        val uri = local.currentMediaItem!!.mediaId
        local.onEvent("paused", uri, 15_800L)
        main.idle()
        sessionPlayer.togglePlay()
        assertEquals(1, localPlays)
        // The native device has queued Adopt + Activate + Play, but the
        // paused timeline is still READY when Soloist comes back online.
        ready()
        assertSame(local, front)
        assertTrue(local.isLocalPlaybackRequested)
        assertFalse(keepSounding.contains(true))
        assertNull(requests.poll())
        local.onEvent("playing", uri, 15_800L)
        main.idle()
        val play = checkNotNull(requests.poll(5, TimeUnit.SECONDS))
        assertFalse(play.paused)
        assertEquals(uri, play.uris[play.index])
        confirmTrack(uri)
        writeAudio()
        assertTrue(front is SoloistPlayer && front.isPlaying)
    }

    @Test fun skipDuringCleanupAfterTimeoutReleasesTheNativeGateSynchronously() {
        val unblock = CountDownLatch(1)
        beforePlayReturns = { check(unblock.await(30, TimeUnit.SECONDS)) }
        try {
            startTrial()
            main.idleFor(Duration.ofMillis(SoloistLink.HANDOVER_MS + 1))
            assertNull(ReflectionHelpers.getField<Any?>(service, "soloistTrial"))
            lastLoad = null
            sessionPlayer.seekToNextMediaItem()
            assertEquals(false, keepSounding.last())
            main.idle()
            assertEquals(2 to true, lastLoad)
        } finally {
            unblock.countDown()
        }
    }

    @Test fun retiredTrialCannotOverrideManualPauseAfterCleanup() = lateActivation(false)
    @Test fun retiredTrialCannotOverrideManualNextAfterCleanup() = lateActivation(true)

    private fun lateActivation(next: Boolean) {
        RemoteConnect.setSoloistDevice("soloist")
        val unblock = CountDownLatch(1)
        beforePlayReturns = { check(unblock.await(30, TimeUnit.SECONDS)) }
        try {
            val request = startTrial()
            if (next) sessionPlayer.seekToNextMediaItem() else sessionPlayer.pause()
            main.idleFor(Duration.ofMillis(SoloistLink.CLEANUP_MS + 100))
            unblock.countDown()
            confirmTrack(request.uris[request.index])
            setSoloistActive()
            main.idle()
            assertSame(local, front)
            assertEquals(if (next) 2 else 1, local.currentMediaItemIndex)
            assertEquals(next, local.isLocalPlaybackRequested)
        } finally {
            unblock.countDown()
        }
    }

    @Test fun lateTrialAfterGainDoesNotInstallTheRetiredPlayer() {
        RemoteConnect.setSoloistDevice("soloist")
        val request = startTrial()
        val listener = focusListener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        local.onEvent("paused", request.uris[request.index], 1_200L)
        main.idleFor(Duration.ofMillis(SoloistLink.CLEANUP_MS + 100))
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        main.idle()
        confirmTrack(request.uris[request.index])
        setSoloistActive()
        assertSame(local, front)
        assertEquals(1, reclaims)
    }

    @Test fun differentSongTransferredFromPcStillWinsAfterCancelledTrial() {
        RemoteConnect.setSoloistDevice("soloist")
        startTrial()
        sessionPlayer.pause()
        main.idleFor(Duration.ofMillis(SoloistLink.CLEANUP_MS + 100))
        val incoming = dev.lelonio.square.data.RemoteQueueItem(
            "spotify:track:frompc", "frompc", "New", "Artist", "", "",
        )
        val projections = ReflectionHelpers.getField<MutableStateFlow<RemoteConnect.Projection>>(
            RemoteConnect, "_projection",
        )
        // Same cluster update, just like RemoteConnect: the flag comes first.
        ReflectionHelpers.getField<MutableStateFlow<Boolean>>(RemoteConnect, "_soloistActive").value = true
        projections.value = RemoteConnect.Projection(null, RemoteQueue(listOf(incoming)), null, activeDeviceId = "soloist")
        main.idle()
        assertTrue(front is SoloistPlayer)
        assertEquals(0, reclaims)
    }

    @Test fun leavingSoloistRevokesOwnershipBeforeClearingKeepSounding() {
        observeSoloist()
        val calls = mutableListOf<String>()
        SoloistProcessFlags.switches = object : SoloistProcessFlags.Switches {
            override fun keepSounding(on: Boolean) { calls += "keep=$on" }
            override fun soloistOwns(on: Boolean) { calls += "owns=$on" }
            override fun connectHidden(on: Boolean) = Unit
        }
        link.onSoloistFront()
        link.onSoloistLeft()
        assertEquals(listOf("owns=true", "owns=false", "keep=false"), calls)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun transientActivityAtTheIdleDeadlineDelaysShutdownOnlyWhileBusy() {
        val clock = TestScope()
        val warmup = SoloistWarmup()
        var busy = true
        var stops = 0
        warmup.start(clock, { true }, {}, { if (!busy) stops++; !busy })
        clock.advanceTimeBy(60_001)
        assertEquals(0, stops)
        busy = false
        clock.advanceTimeBy(31_000)
        assertEquals(1, stops)
    }

    private fun playbackDemand(): Boolean {
        val warmup = ReflectionHelpers.getField<SoloistWarmup>(link, "warmup")
        return warmup.requested
    }

    @Test fun aDownloadedTrackDoesNotRequestSoloistBeforeTheNetworkIsKnown() {
        observeSoloist()
        ReflectionHelpers.setField(link, "isDownloaded", { _: String -> true })
        choose()
        local.play()
        main.idle()
        assertTrue(local.isLocalPlaybackRequested)
        assertFalse(playbackDemand())
    }

    private val wifi = DownloadNetwork(validated = true, wifi = true, metered = false, roaming = false)

    private fun networkChanged(network: DownloadNetwork) {
        ReflectionHelpers.setField(link, "downloadNetwork", network)
        link.onRouteChanged()
        main.idle()
    }

    @Test fun firstWifiObservationAfterColdStartCanStillUpgradeTheDownload() {
        observeSoloist()
        ReflectionHelpers.setField(link, "isDownloaded", { _: String -> true })
        choose()
        local.play()
        main.idle()
        local.onEvent("playing", tracks[1].uri, 1_000L)
        main.idle()
        ready()
        assertSame(local, front)
        assertFalse(playbackDemand())
        networkChanged(wifi)
        assertTrue(playbackDemand())
        val request = checkNotNull(requests.poll(5, TimeUnit.SECONDS))
        assertEquals(tracks[1].uri, request.uris[request.index])
        networkChanged(wifi.copy(wifi = false))
        confirmTrack(tracks[1].uri)
        writeAudio()
        main.idleFor(Duration.ofMillis(SoloistLink.CLEANUP_MS + 100))
        assertSame(local, front)
        assertTrue(local.isPlaying)
        assertFalse(playbackDemand())
        assertEquals(0, pauses)
    }

    @Test fun losingWifiWhenPausedKeepsThePositionAndDoesNotResume() {
        startMixed(1)
        sessionPlayer.pause()
        main.idle()
        val events = ReflectionHelpers.getField<MutableSharedFlow<SoloistEvent>>(link.soloist.engine, "_events")
        events.tryEmit(SoloistEvent.PlaybackState(
            "paused", SoloistEntity(tracks[1].uri, "track", "Song", 60_000, null, emptyList(), null),
            null, dev.lelonio.square.playback.soloist.SoloistPosition(23_000, System.currentTimeMillis(), 0.0),
            null, true, null,
        ))
        main.idle()
        assertFalse(front.playWhenReady)
        networkChanged(DownloadNetwork())
        assertSame(local, front)
        assertEquals(23_000L, local.currentPosition)
        assertEquals(1, local.currentMediaItemIndex)
        assertFalse(local.isLocalPlaybackRequested)
        assertFalse(front.playWhenReady)
        assertEquals(dev.lelonio.square.playback.soloist.FallbackReason.DOWNLOADED_TRACK, SoloistFront.localReason)
    }

    @Test fun previousDownloadRespectsTheRequestedPositionAndPause() {
        startMixed(0)
        networkChanged(wifi.copy(metered = true))
        sessionPlayer.pause()
        main.idle()
        sessionPlayer.seekTo(0, 12_345L)
        main.idleFor(Duration.ofMillis(200))
        assertSame(local, front)
        assertEquals(0, local.currentMediaItemIndex)
        assertEquals(12_345L, local.currentPosition)
        assertFalse(local.isLocalPlaybackRequested)
        assertNull(requests.poll(250, TimeUnit.MILLISECONDS))
    }

    private fun startMixed(downloaded: Int) {
        observeSoloist()
        ReflectionHelpers.setField(link, "isDownloaded", { uri: String -> uri == tracks[downloaded].uri })
        networkChanged(wifi)
        choose()
        local.play()
        main.idle()
        local.onEvent("playing", tracks[1].uri, 1_000L)
        main.idle()
        ready()
        assertTrue(playbackDemand())
        val request = checkNotNull(requests.poll(5, TimeUnit.SECONDS))
        assertEquals(tracks[1].uri, request.uris[request.index])
        confirmTrack(tracks[1].uri)
        assertSame(local, front)
        writeAudio()
        assertTrue(front is SoloistPlayer)
    }

    /** The song that has a copy is heard to its end where it is (21/12): the copy only when the music stops. */
    @Test fun downloadOnWifiReturnsOnMeteringAndStaysLocalUntilNextTrack() {
        startMixed(1)
        networkChanged(wifi.copy(metered = true))
        writeAudio()
        assertTrue("the song changed player halfway", front is SoloistPlayer)
        main.idleFor(Duration.ofMillis(3_000))
        assertSame(local, front)
        assertEquals(tracks[1].uri, local.currentMediaItem?.mediaId)
        assertTrue(local.isLocalPlaybackRequested)
        assertFalse(playbackDemand())
        assertTrue(link.playsNow.value)
        assertEquals(tracks.map { it.uri }, (0 until local.mediaItemCount).map { local.getMediaItemAt(it).mediaId })
        local.onEvent("playing", tracks[1].uri, 4_000L)
        main.idle()
        networkChanged(wifi)
        assertSame(local, front)
        assertNull(ReflectionHelpers.getField<Any?>(service, "soloistTrial"))
        local.onEvent("playing", tracks[2].uri, 0)
        main.idle()
        assertEquals(tracks[2].uri, requests.poll(5, TimeUnit.SECONDS)?.let { it.uris[it.index] })
    }

    @Test fun downloadSelectionOnNextSendsNoSoloistPlay() {
        startMixed(2)
        networkChanged(wifi.copy(wifi = false, metered = true))
        assertTrue(front is SoloistPlayer)
        handback.clear()
        sessionPlayer.seekToNextMediaItem()
        main.idleFor(Duration.ofMillis(200))
        assertSame(local, front)
        assertEquals(tracks[2].uri, local.currentMediaItem?.mediaId)
        assertTrue(local.isLocalPlaybackRequested)
        assertEquals(0L, local.currentPosition)
        assertEquals(listOf("load 2 true 0"), handback)
        assertNull(requests.poll(250, TimeUnit.MILLISECONDS))
    }

    @Test fun explicitChoiceChangeAllowsAnUpgradeButKeepsTheFileUntilAudio() {
        observeSoloist()
        ReflectionHelpers.setField(link, "isDownloaded", { _: String -> true })
        link.soloist.settings.setDownloads(SoloistDownloads.NEVER)
        networkChanged(wifi)
        choose()
        local.play()
        main.idle()
        local.onEvent("playing", tracks[1].uri, 1_000L)
        main.idle()
        ready()
        assertFalse(playbackDemand())
        assertSame(local, front)
        link.soloist.settings.setDownloads(SoloistDownloads.WIFI)
        link.onRouteChanged()
        main.idle()
        assertTrue(playbackDemand())
        val request = checkNotNull(requests.poll(5, TimeUnit.SECONDS))
        assertEquals(tracks[1].uri, request.uris[request.index])
        confirmTrack(tracks[1].uri)
        assertSame(local, front)
        main.idleFor(Duration.ofMillis(SoloistLink.HANDOVER_MS + 100))
        assertSame(local, front)
        assertTrue(local.isPlaying)
        assertNull(requests.poll())
    }

    @Test fun downloadedSuccessorInSoloistWindowReturnsToLocalPlayer() {
        startMixed(2)
        link.soloist.settings.setDownloads(SoloistDownloads.NEVER)
        link.onRouteChanged()
        main.idle()
        confirmTrack(tracks[2].uri)
        assertSame(local, front)
        assertEquals(2, local.currentMediaItemIndex)
        assertTrue(local.isLocalPlaybackRequested)
        assertFalse(playbackDemand())
    }

    @Test fun alwaysUsesMobileDataButManualOfflineStillWinsForDownloads() {
        observeSoloist()
        ReflectionHelpers.setField(link, "isDownloaded", { _: String -> true })
        networkChanged(wifi.copy(wifi = false, metered = true))
        ready()
        val uri = tracks[1].uri
        assertFalse(link.wantsSoloist(uri))
        link.soloist.settings.setDownloads(SoloistDownloads.ONLINE)
        assertTrue(link.wantsSoloist(uri))
        ReflectionHelpers.setField(link, "offline", { true })
        assertFalse(link.wantsSoloist(uri))
        link.playbackDemand(uri)
        assertFalse(playbackDemand())
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun playFollowedByPauseStartsANewIdlePeriod() {
        val clock = TestScope()
        val warmup = SoloistWarmup()
        var stops = 0
        warmup.start(clock, { true }, {}, { stops++; true })
        clock.advanceTimeBy(59_000)
        warmup.requestPlayback()
        warmup.requestPlayback(false)
        clock.advanceTimeBy(60_000)
        assertEquals(0, stops)
        clock.advanceTimeBy(10_000)
        assertEquals(1, stops)
    }

    @Test fun aPauseReleasesWarmupDemand() {
        observeSoloist()
        choose()
        local.play()
        main.idle()
        assertTrue(playbackDemand())
        local.pause()
        main.idle()
        assertFalse(playbackDemand())
    }

    @Test fun warmupLogIncludesElapsedTimeAndTrafficCounters() {
        val clock = TestScope()
        SoloistWarmup().start(clock, { true }, {}, { true })
        val lines = org.robolectric.shadows.ShadowLog.getLogsForTag("PlaybackService")
        assertTrue(lines.any { "R1" in it.msg && "elapsedMs=" in it.msg && "rxBytes=" in it.msg && "txBytes=" in it.msg })
    }

    @Test fun nextCancelsABlockedTrialBeforeDispatch() = skipDuringTrial(true)
    @Test fun previousCancelsABlockedTrialBeforeDispatch() = skipDuringTrial(false)

    private fun skipDuringTrial(next: Boolean) {
        val unblock = CountDownLatch(1)
        beforePlayReturns = { check(unblock.await(30, TimeUnit.SECONDS)) }
        try {
            startTrial()
            assertEquals(true, keepSounding.last())
            lastLoad = null
            if (next) sessionPlayer.seekToNextMediaItem() else sessionPlayer.seekToPreviousMediaItem()
            assertEquals(false, keepSounding.last())
            main.idle()
            val target = if (next) 2 else 0
            assertEquals(target to true, lastLoad)
            assertEquals(target, local.currentMediaItemIndex)
        } finally {
            unblock.countDown()
        }
    }

    @Test fun s25IdleRestoresTheRequestedStartAndReclaimsSoloistBeforeLoading() = s25Handback(false)
    @Test fun aPcTakingOverDuringTheReclaimKeepsTheMusic() = s25Handback(true)

    private fun s25Handback(pc: Boolean) {
        RemoteConnect.setSoloistDevice("soloist")
        observeSoloist()
        choose()
        local.onEvent("paused", tracks[1].uri, 0L)
        main.idle()
        ready()
        sessionPlayer.seekTo(0L)
        sessionPlayer.play()
        val request = checkNotNull(requests.poll(5, TimeUnit.SECONDS))
        assertEquals(0L, request.positionMs)
        connectOwner = "soloist"
        setSoloistActive()
        handback.clear()
        val device = FixtureSoloist().apply { positionMs = 144_652 }
        val events = ReflectionHelpers.getField<MutableSharedFlow<SoloistEvent>>(link.soloist.engine, "_events")
        events.tryEmit(device.play(SoloistMessages.connectPlay(request, false)))
        assertEquals(144_652L, device.positionMs)
        main.idleFor(Duration.ofMillis(8_100))
        assertSame(local, front)
        assertEquals(listOf("takeOver"), handback)
        connectOwner = if (pc) "pc" else null
        main.idleFor(Duration.ofMillis(1_600))
        assertEquals(if (pc) listOf("takeOver") else listOf("takeOver", "load 1 true 0"), handback)
        assertEquals(!pc, local.isLocalPlaybackRequested)
        assertEquals(0L, local.currentPosition)
        assertNull(requests.poll())
    }

    @Test fun s25OldPositionDuringAnUnconfirmedPlayCannotContaminateTheHandback() {
        observeSoloist()
        choose()
        local.onEvent("paused", tracks[1].uri, 1_000L)
        main.idle()
        ready()
        sessionPlayer.play()
        val request = checkNotNull(requests.poll(5, TimeUnit.SECONDS))
        val events = ReflectionHelpers.getField<MutableSharedFlow<SoloistEvent>>(link.soloist.engine, "_events")
        val item = SoloistEntity(tracks[1].uri, "track", "Song", 200_000, null, emptyList(), null)
        events.tryEmit(SoloistEvent.PlaybackState("buffering", item, null,
            dev.lelonio.square.playback.soloist.SoloistPosition(144_652, 0, 0.0), null, true, null))
        val device = FixtureSoloist().apply { positionMs = 144_652 }
        events.tryEmit(device.play(SoloistMessages.connectPlay(request, false)))
        main.idleFor(Duration.ofSeconds(9))
        assertSame(local, front)
        assertEquals(request.positionMs, store.load()?.positionMs)
    }

    @Test fun s25PersistedListNeverImportsTheForeignWindowOf101Entries() {
        val request = startTrial()
        confirmTrack(request.uris[request.index])
        writeAudio()
        val events = ReflectionHelpers.getField<MutableSharedFlow<SoloistEvent>>(link.soloist.engine, "_events")
        val stale = SoloistEntity("spotify:track:stale", "track", "Old", 60_000, null, emptyList(), null)
        val row = dev.lelonio.square.playback.soloist.SoloistQueueEntry("old", "context", stale)
        events.tryEmit(SoloistEvent.TrackChanged(stale))
        events.tryEmit(SoloistEvent.QueueChanged(List(20) { row }, List(80) { row }))
        main.idle()
        ReflectionHelpers.callInstanceMethod<Unit>(service, "savePlayback")
        val saved = checkNotNull(store.load())
        assertEquals(request.uris, saved.tracks.map { it.uri })
        assertEquals(request.index, saved.index)
    }

    @Test fun idleAfterRejectedInternalPlayKeepsTheItemAndReturnsItToLibrespot() {
        observeSoloist()
        val cover = android.net.Uri.parse("https://example.test/cover.jpg")
        local.setMediaItems(tracks.map { track ->
            MediaItem.Builder().setMediaId(track.uri).setMediaMetadata(androidx.media3.common.MediaMetadata.Builder()
                .setTitle(track.name).setArtworkUri(cover).build()).build()
        }, 1, 1_000L)
        main.idle()
        local.onEvent("paused", tracks[1].uri, 1_000L)
        ready()
        assertTrue(front is SoloistPlayer)
        sessionPlayer.play()
        val request = checkNotNull(requests.poll(5, TimeUnit.SECONDS))
        val fixture = FixtureSoloist()
        val reply = fixture.play(SoloistMessages.connectPlay(request, false))
        assertEquals("idle", (reply as SoloistEvent.PlaybackState).status)
        assertTrue(fixture.queue.isEmpty())
        val events = ReflectionHelpers.getField<MutableSharedFlow<SoloistEvent>>(link.soloist.engine, "_events")
        events.tryEmit(reply)
        events.tryEmit(SoloistEvent.QueueChanged(emptyList(), emptyList()))
        main.idle()
        fun assertSelection() {
            assertEquals(tracks[1].uri, sessionPlayer.currentMediaItem?.mediaId)
            assertEquals(tracks[1].name, sessionPlayer.currentMediaItem?.mediaMetadata?.title)
            assertEquals(cover, sessionPlayer.currentMediaItem?.mediaMetadata?.artworkUri)
        }
        assertSelection()
        main.idleFor(Duration.ofSeconds(9))
        assertSame(local, front)
        assertSelection()
        assertEquals(tracks.size, sessionPlayer.mediaItemCount)
        assertTrue(local.isLocalPlaybackRequested)
        assertNull(requests.poll())
    }

    @Test fun enablingRepeatAllDuringAnInternalListStaysOnSoloist() {
        val request = startTrial()
        confirmTrack(request.uris[request.index])
        writeAudio()
        assertTrue(front is SoloistPlayer)
        sessionPlayer.repeatMode = Player.REPEAT_MODE_ALL
        main.idle()
        assertTrue(front is SoloistPlayer)
        assertEquals(Player.REPEAT_MODE_ALL, sessionPlayer.repeatMode)
        assertEquals(request.uris, (0 until sessionPlayer.mediaItemCount).map { sessionPlayer.getMediaItemAt(it).mediaId })
        assertEquals(request.index, sessionPlayer.currentMediaItemIndex)
        assertFalse(local.isLocalPlaybackRequested)
        assertNull(requests.poll())
    }

    private fun restoreAndReady() {
        ReflectionHelpers.callInstanceMethod<Unit>(service, "restoreQueue",
            ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType!!, true),
            ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType!!, false))
        main.idle()
        ready()
    }

    /** Sorted by title, say: given as the playlist, Soloist would play it in the playlist's own order. */
    @Test fun aPlaylistInAnotherOrderReachesSoloistSongBySong() {
        val songs = List(50) { CatalogTrack("spotify:track:song$it", "Song $it", "Artist") }
        store.save(SavedPlayback(songs, index = 20, positionMs = 12_345, contextUri = "spotify:playlist:mix"))
        observeSoloist()
        restoreAndReady()
        sessionPlayer.play()
        val request = checkNotNull(requests.poll(5, TimeUnit.SECONDS), ::handoverDiagnostics)
        assertNull(request.contextUri)
        assertEquals(songs.map { it.uri }, request.uris)
        assertEquals(20, request.index)
    }

    @Test fun restoredQueueReachesSoloistAndOnlyItPlaysPastTheNativeDeadline() {
        val songs = List(50) { CatalogTrack("spotify:track:song$it", "Song $it", "Artist") }
        store.save(SavedPlayback(songs, index = 20, positionMs = 12_345, contextUri = "spotify:playlist:mix",
            contextOrdered = true))
        observeSoloist()
        restoreAndReady()
        assertTrue(handoverDiagnostics(), front is SoloistPlayer && soloistOwns)
        assertFalse(local.isLocalPlaybackRequested)
        val before = loads to localPlays
        sessionPlayer.play()
        val request = checkNotNull(requests.poll(5, TimeUnit.SECONDS), ::handoverDiagnostics)
        val body = SoloistMessages.connectPlay(request)
        val old = org.json.JSONObject(body)
        old.getJSONObject("command").getJSONObject("context").put("uri", "spotify:internal:fluidify")
        val refusal = FixtureSoloist().play(old.toString()) as SoloistEvent.Error
        assertTrue(refusal.message.contains("playback_error"))

        val device = FixtureSoloist(asSent = true)
        val events = ReflectionHelpers.getField<MutableSharedFlow<SoloistEvent>>(link.soloist.engine, "_events")
        events.tryEmit(device.play(body))
        main.idle()
        assertEquals("spotify:playlist:mix", request.contextUri)
        assertEquals(songs.map { it.uri }, device.queue)
        assertEquals(songs[20].uri, device.uri)
        assertEquals(12_345L, device.positionMs)
        val audio = link.soloist.audioBridge
        SoloistTestFeed(audio).use { feed ->
            repeat(9) {
                val writes = audio.audioWriteRevision
                repeat(100) { feed.write() }
                assertTrue(feed.playing && audio.audioWriteRevision > writes)
                main.idleFor(Duration.ofSeconds(1))
                device.positionMs += 1_000
                events.tryEmit(device.state())
                main.idle()
                assertTrue(front is SoloistPlayer && front.isPlaying && soloistOwns)
                assertFalse(local.isPlaying || local.isLocalPlaybackRequested)
                assertEquals(before, loads to localPlays)
                assertEquals(0, reclaims)
                assertEquals(20, front.currentMediaItemIndex)
            }
            assertTrue(front.currentPosition >= 21_345)
        }
        assertNull(requests.poll())
    }

    @Test fun aSilentTrialLeavesTheOriginalQueuePlaying() {
        startTrial()
        main.idleFor(Duration.ofMillis(SoloistLink.HANDOVER_MS + 100))
        assertSame(local, front)
        assertEquals(0, pauses)
        assertTrue(local.isLocalPlaybackRequested)
        assertTrue(local.isPlaying)
    }

    @Test fun fadeDoesNotPauseADeviceThatBecameMirroredBeforeThePostedCallback() {
        startTrial()
        val candidate = link.newPlayer(Looper.getMainLooper())
        try {
            link.onSoloistFront(
                parked = local,
                audible = true,
                current = { true },
                fadeOutParked = { it() },
                onTimeout = { error("the trial was already audible") },
                front = candidate,
            )
            local.showRemote(projection("pc"))
            assertTrue(local.isMirroring)
            var transportCommands = 0
            local.observeAirPodsCommands { transportCommands++ }.use { main.idle() }
            assertTrue(local.isPlaying)
            assertEquals(0, transportCommands)
            assertEquals(0, pauses)
            assertEquals(false, keepSounding.last())
        } finally {
            candidate.release()
        }
    }

    @Test fun timedOutCleanupClearsKeepSoundingAndRechecksAnExternalTransfer() {
        val unblock = CountDownLatch(1)
        beforePlayReturns = { check(unblock.await(30, TimeUnit.SECONDS)) }
        try {
            startTrial()
            main.idleFor(Duration.ofMillis(SoloistLink.HANDOVER_MS + 1))
            assertEquals(true, keepSounding.last())
            assertNull(ReflectionHelpers.getField<Any?>(service, "soloistTrial"))
            setSoloistActive()
            main.idle()
            assertSame(local, front)
            val updatesBeforeDeadline = keepSounding.size
            main.idleFor(Duration.ofMillis(SoloistLink.CLEANUP_MS + 1))
            assertTrue(handoverDiagnostics(), front is SoloistPlayer)
            // Cleanup clears its flag before the new owner starts its own fade.
            assertEquals(listOf(false, true), keepSounding.drop(updatesBeforeDeadline))
            assertEquals(0, reclaims)
        } finally {
            unblock.countDown()
        }
    }

    @Test fun deadSoloistIsStillThisPhoneWhileConnectCatchesUp() {
        RemoteConnect.setSoloistDevice("soloist")
        val request = startTrial()
        confirmTrack(request.uris[request.index])
        writeAudio()
        connectOwner = "soloist"
        activeDevice = connectOwner
        RemoteConnect.setSoloistDevice(null)
        ReflectionHelpers.getField<MutableStateFlow<Boolean>>(link, "_playsNow").value = false
        main.idle()
        assertSame(local, front)
        assertTrue(local.isLocalPlaybackRequested)
        assertEquals(1, reclaims)
    }

    @Test fun returningFromSoloistCannotResumeAParkedPcProjection() {
        for (standby in listOf(false, true)) {
            if (standby) local.showAccountLast(projection("pc")) else local.showRemote(projection("pc"))
            local.restore(tracks.map { PlayQueue.Track(it.uri, it.name, it.artist, durationMs = 60_000, artworkUri = null) }, null, 1, 23_000,
                Player.REPEAT_MODE_OFF, null, false, "", handOverNow = false)
            local.handOverFromSoloist("soloist", true)
            main.idle()
            assertFalse(local.isMirroring)
            assertTrue(local.isLocalPlaybackRequested)
            assertEquals("load 1 true 23000", handback.last())
            local.pause()
        }
    }

    @Test fun directPlayAtNineSecondsCannotCancelPause() = delayedDirect(9, false)
    @Test fun directPlayAtTwelveSecondsCannotUndoNext() = delayedDirect(12, true)
    @Test fun directPlayAtTwentyFiveSecondsCannotUndoNext() = delayedDirect(25, true)

    private fun delayedDirect(seconds: Long, next: Boolean) {
        RemoteConnect.setSoloistDevice("soloist")
        observeSoloist()
        choose()
        local.onEvent("paused", tracks[1].uri, 0)
        main.idle()
        ready()
        sessionPlayer.play()
        val request = checkNotNull(requests.poll(5, TimeUnit.SECONDS))
        main.idleFor(Duration.ofMillis(8_100))
        assertSame(local, front)
        if (next) sessionPlayer.seekToNextMediaItem() else sessionPlayer.pause()
        main.idleFor(Duration.ofMillis(seconds * 1_000 - 8_100))
        confirmTrack(request.uris[request.index])
        setSoloistActive()
        assertSame(local, front)
        assertEquals(if (next) 2 else 1, local.currentMediaItemIndex)
        assertEquals(next, local.isLocalPlaybackRequested)
    }

    @Test fun theSameSongCanBeTransferredWhenTheRetiredPlayHasExpired() {
        RemoteConnect.setSoloistDevice("soloist")
        startTrial()
        sessionPlayer.pause()
        main.idleFor(Duration.ofSeconds(35))
        setSoloistActive()
        assertTrue(front is SoloistPlayer)
    }

    @Test fun skipDuringTrialDoesNotBlacklistTheFollowingTrack() {
        RemoteConnect.setSoloistDevice("soloist")
        val unblock = CountDownLatch(1)
        beforePlayReturns = { check(unblock.await(30, TimeUnit.SECONDS)) }
        try {
            startTrial()
            sessionPlayer.seekToPreviousMediaItem()
            main.idle()
            // Advance with the first worker still held. Only the natural
            // successor can enter a trial when cleanup finishes.
            local.onEvent("playing", tracks[0].uri, 0)
            main.idle()
            local.onEvent("playing", tracks[1].uri, 0)
            main.idleFor(Duration.ofMillis(SoloistLink.CLEANUP_MS + 100))
            assertEquals(tracks[1].uri, local.currentMediaItem?.mediaId)
            val retry = requests.poll(5, TimeUnit.SECONDS)
            assertEquals(handoverDiagnostics(), tracks[1].uri, retry?.let { it.uris[it.index] })
        } finally {
            unblock.countDown()
        }
    }

    @Test fun aDeadRendererProjectionCannotBecomeARemoteTargetAfterLocalLoad() {
        local.restore(tracks.map { PlayQueue.Track(it.uri, it.name, it.artist, durationMs = 60_000, artworkUri = null) },
            null, 1, 3_000, Player.REPEAT_MODE_OFF, null, false, "", handOverNow = false)
        local.handOverFromSoloist("soloist", true)
        main.idle()
        local.showRemote(projection("soloist"))
        assertFalse(local.isMirroring)
        local.showRemote(projection("pc"))
        assertTrue(local.isMirroring)
    }

    @Test fun aPhoneAdditionRemainsManualInTheFallbackAndOnDisk() {
        RemoteConnect.setSoloistDevice("soloist")
        observeSoloist()
        choose()
        local.onEvent("paused", tracks[1].uri, 0)
        main.idle()
        ready()
        sessionPlayer.play()
        checkNotNull(requests.poll(5, TimeUnit.SECONDS))
        sessionPlayer.addMediaItem(MediaItem.Builder().setMediaId("spotify:track:manual").build())
        main.idleFor(Duration.ofSeconds(9))
        assertSame(local, front)
        assertTrue(local.isLocalPlaybackRequested)
        assertEquals(listOf("first", "second", "manual", "third").map { "spotify:track:$it" },
            queue.items.map { it.uri })
        assertTrue(queue.items[2].queued)
        assertEquals(2, store.load()?.tracks?.indexOfFirst { it.uri == "spotify:track:manual" })
        local.setMediaItems(tracks.take(2).map { MediaItem.Builder().setMediaId(it.uri).build() })
        assertEquals(listOf("first", "manual", "second").map { "spotify:track:$it" }, queue.items.map { it.uri })
    }

    /** A new process: another queue and player, over the same file. */
    private fun restartWithoutSoloist(): Pair<PlayQueue, LibrespotPlayer> {
        val queue = PlayQueue()
        val player = LibrespotPlayer(context, Looper.getMainLooper(), queue,
            fadeOutThen = { it() }, fadeIn = {},
            loadQueueCommand = { _, _, _, _, _, _, _ -> }, playCommand = {}, pauseCommand = {},
            refreshRemoteState = {}, queueIsAdopted = { true }, nativeQueueSnapshot = { "{}" },
            elsewhereCommand = { false }, elsewhereDevice = { null }, takeOverCommand = {},
        ).also { it.shutdownEngineOnRelease = false }
        ReflectionHelpers.setField(app.spotifyBackend, "queue", queue)
        ReflectionHelpers.setField(service, "player", player)
        ReflectionHelpers.setField(service, "librespot", player)
        return queue to player
    }

    @Test fun theManualMarkSurvivesEveryRestartAndASelectionMadeMeanwhile() {
        val manual = CatalogTrack("spotify:track:manual", "manual", "Artist")
        store.save(SavedPlayback(listOf(tracks[0], manual, tracks[1]), index = 0, positionMs = 0,
            manualIndices = setOf(1)))
        try {
            repeat(3) {
                val (queue, player) = restartWithoutSoloist()
                try {
                    ReflectionHelpers.callInstanceMethod<Unit>(service, "restoreQueue",
                        ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, false),
                        ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, false))
                    ReflectionHelpers.callInstanceMethod<Unit>(service, "savePlayback")
                    assertEquals("restart $it", setOf(1), store.load()?.manualIndices)
                    if (it == 2) {
                        player.setMediaItems(tracks.map { track -> MediaItem.Builder().setMediaId(track.uri).build() }, 0, 0)
                        assertEquals(listOf("first", "manual", "second", "third").map { id -> "spotify:track:$id" },
                            queue.items.map { item -> item.uri })
                    }
                } finally { player.release() }
            }
        } finally {
            ReflectionHelpers.setField(app.spotifyBackend, "queue", queue)
            ReflectionHelpers.setField(service, "player", local)
            ReflectionHelpers.setField(service, "librespot", local)
        }
    }

    @Test fun aQueueWithoutSoloistIsSavedAsBefore() {
        choose()
        local.addMediaItem(tracks[0].toQueueItem(playNext = true))
        ReflectionHelpers.callInstanceMethod<Unit>(service, "savePlayback")
        assertEquals(emptySet<Int>(), store.load()?.manualIndices)
    }

    /** «Su questo telefono», with Soloist as this phone's player. The native transfer is missing
     * in the test, so it fails as one refused by Spotify does. */
    private fun acquire(valid: () -> Boolean): kotlinx.coroutines.Deferred<Any?> {
        RemoteConnect.setSoloistDevice("soloist")
        observeSoloist()
        val status = ReflectionHelpers.getField<MutableStateFlow<dev.lelonio.square.playback.soloist.SoloistStatus>>(
            link.soloist.engine, "_status")
        status.value = status.value.copy(deviceId = "soloist")
        // Being active, it would go and look for a real Soloist in the background: it is stopped first, or what it finds
        // may come after what the test says of it.
        val io = ReflectionHelpers.getField<CoroutineScope>(link, "io").apply { cancel() }
        pumpUntil { io.coroutineContext[kotlinx.coroutines.Job]!!.isCompleted }
        ReflectionHelpers.setField(link, "active", true)
        ReflectionHelpers.getField<MutableStateFlow<Boolean>>(link, "_playsNow").value = true
        val items = tracks.map { dev.lelonio.square.data.RemoteQueueItem(it.uri, "", it.name, it.artist, "", "") }
        ReflectionHelpers.getField<MutableStateFlow<RemoteConnect.Projection>>(RemoteConnect, "_projection").value =
            RemoteConnect.Projection(projection("pc"), RemoteQueue(items, 0), null, elsewhere = true, activeDeviceId = "pc")
        activeDevice = "pc"
        val method = PlaybackService::class.java.declaredMethods.single { it.name == "acquireOnSoloist" }
        method.isAccessible = true
        val scope = ReflectionHelpers.getField<CoroutineScope>(service, "scope")
        return scope.async<Any?> {
            kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn<Any?> { next ->
                method.invoke(service, "soloist", projection("pc"), valid, next)
            }
        }
    }

    private fun pumpUntil(done: () -> Boolean) {
        val limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!done()) {
            check(System.nanoTime() < limit) { handoverDiagnostics() }
            main.idle()
            Thread.sleep(10)
        }
    }

    @Test fun aNewCommandStopsTheTransferBetweenItsAttempts() {
        // The second attempt waits 1.5 s. The listener does something else
        // meanwhile, counted from when the transfer first asks.
        val asked = java.util.concurrent.atomic.AtomicLong()
        val result = acquire {
            asked.compareAndSet(0, System.nanoTime())
            System.nanoTime() - asked.get() < TimeUnit.SECONDS.toNanos(1)
        }
        pumpUntil { result.isCompleted }
        val refusals = org.robolectric.shadows.ShadowLog.getLogsForTag("RemoteConnect").map { it.msg }
        assertEquals(listOf("transfer refused: CancellationException"), refusals.filter { "transfer refused" in it })
        assertTrue(requests.isEmpty())
    }

    @Test fun theReplacementPlayOfATransferIsAnOrdinarySelection() {
        val result = acquire { true }
        pumpUntil { requests.isNotEmpty() }
        val request = requests.poll()!!
        assertEquals(tracks[0].uri, request.uris[request.index])
        assertTrue(handoverDiagnostics(), front is SoloistPlayer)
        assertEquals(tracks.map { it.uri }, (0 until front.mediaItemCount).map { front.getMediaItemAt(it).mediaId })
        result.cancel()
    }

    private fun setSoloistActive() {
        ReflectionHelpers.getField<MutableStateFlow<Boolean>>(RemoteConnect, "_soloistActive").value = true
        main.idle()
    }

    @Test fun failedTrialReclaimsAnActivationSeenBeforeTheCleanup() = reclaimAfterCleanup(timeout = false)

    @Test fun failedTrialReclaimsOnceEvenIfTheWorkerOutlivesCleanup() = reclaimAfterCleanup(timeout = true)

    private fun reclaimAfterCleanup(timeout: Boolean) {
        // The sender runs on Dispatchers.IO. Moving Robolectric's main clock
        // cannot order the end of that real job relative to the cleanup timer.
        val unblock = CountDownLatch(1)
        beforePlayReturns = { check(unblock.await(30, TimeUnit.SECONDS)) }
        try {
            startTrial()
            val trial = ReflectionHelpers.getField<Any>(service, "soloistTrial")
            val candidate = ReflectionHelpers.getField<SoloistPlayer>(trial, "candidate")
            val worker = ReflectionHelpers.getField<kotlinx.coroutines.Job>(candidate, "worker")
            setSoloistActive()
            main.idleFor(Duration.ofMillis(SoloistLink.HANDOVER_MS + 1))
            val cleanup = ReflectionHelpers.getField<kotlinx.coroutines.Job>(service, "soloistCleanup")
            assertTrue(cleanup.isActive)
            assertEquals(0, reclaims)

            // Register behind cleanup's join while the worker is still held.
            // Its completion will have posted the continuation to Main before
            // this latch opens. The wall-clock limit only detects a deadlock.
            val posted = CountDownLatch(1)
            worker.invokeOnCompletion { posted.countDown() }
            if (timeout) {
                main.idleFor(Duration.ofMillis(SoloistLink.CLEANUP_MS + 1))
                assertTrue(cleanup.isCompleted)
                assertEquals(1, reclaims)
            }
            unblock.countDown()
            assertTrue("worker did not stop", posted.await(5, TimeUnit.SECONDS))
            main.idle()
            assertTrue(cleanup.isCompleted)
            assertSame(local, front)
            assertEquals(1, reclaims)
            main.idleFor(Duration.ofMillis(SoloistLink.CLEANUP_MS + 1))
            assertEquals("a late cleanup must not reclaim again", 1, reclaims)
        } finally {
            unblock.countDown()
        }
    }

    @Test fun failedTrialIsRememberedAcrossBufferingUntilTheNextCommand() {
        val request = startTrial()
        main.idleFor(Duration.ofMillis(SoloistLink.HANDOVER_MS + SoloistLink.CLEANUP_MS + 100))
        val uri = request.uris[request.index]
        // A temporary change in the renderer state keeps the same queue and intent.
        ReflectionHelpers.setField(local, "playbackState", Player.STATE_BUFFERING)
        val changes = ReflectionHelpers.getField<kotlinx.coroutines.channels.Channel<Unit>>(service, "soloistChanges")
        changes.trySend(Unit)
        main.idle()
        assertFalse(local.canHandOverQueue)
        local.onEvent("playing", uri, 1_000L)
        main.idle()
        assertSame(local, front)
        assertTrue(local.canHandOverQueue)
        assertNull(requests.poll(200, TimeUnit.MILLISECONDS))

        sessionPlayer.seekTo(2_000L)
        main.idle()
        assertEquals(uri, requests.poll(5, TimeUnit.SECONDS)?.let { it.uris[it.index] })
    }

    @Test fun failureAfterInstallingAPausedCandidateKeepsItUsable() {
        observeSoloist()
        choose()
        local.onEvent("paused", local.currentMediaItem!!.mediaId, 1_000L)
        failAfterSwap = true
        ready()
        assertTrue(handoverDiagnostics(), front is SoloistPlayer)
        assertTrue(handoverDiagnostics().contains("failure after installing Soloist"))
        sessionPlayer.play()
        assertNotNull(requests.poll(5, TimeUnit.SECONDS))
    }

    private fun projection(device: String) = RemotePlayback(
        device, device, tracks[0].uri, "Other track", "Artist", "", "", "", 0, 60_000,
        playing = true, shuffle = false, repeatContext = false, repeatTrack = false,
    )

    @Test fun aTrialIgnoresOnlyTheProjectionFromItsOwnSoloistDevice() {
        RemoteConnect.setSoloistDevice("soloist")
        startTrial()
        val projections = ReflectionHelpers.getField<MutableStateFlow<RemoteConnect.Projection>>(
            RemoteConnect, "_projection",
        )
        val soloist = projection("soloist")
        projections.value = RemoteConnect.Projection(
            null, RemoteQueue(), null, elsewhere = true, activeDeviceId = soloist.deviceId,
        )
        local.showRemote(soloist)
        main.idle()
        assertFalse(local.isMirroring)
        assertNotNull(ReflectionHelpers.getField<Any?>(service, "soloistTrial"))

        val pc = projection("pc")
        projections.value = RemoteConnect.Projection(pc, RemoteQueue(), null, elsewhere = true, activeDeviceId = pc.deviceId)
        local.showRemote(pc)
        main.idle()
        assertTrue(local.isMirroring)
        assertNull(ReflectionHelpers.getField<Any?>(service, "soloistTrial"))
    }

    @Test fun aPauseWhileWarmingUpWinsOverLateSoloistAudio() {
        val request = startTrial()
        sessionPlayer.pause()
        local.onEvent("paused", request.uris[request.index], 1_000L)
        confirmTrack(request.uris[request.index])
        writeAudio()
        assertFalse(front.playWhenReady)
        assertFalse(local.isLocalPlaybackRequested)
        assertEquals(1, pauses)
    }
    @Test fun choosingAnotherQueueRetiresTheEarlierTrial() {
        val earlier = startTrial()
        val replacement = MediaItem.Builder().setMediaId("spotify:track:replacement").build()
        sessionPlayer.setMediaItem(replacement)
        confirmTrack(earlier.uris[earlier.index])
        writeAudio()
        assertSame(local, front)
        assertEquals(replacement.mediaId, front.currentMediaItem?.mediaId)
    }

    // ------------------------------------------------------------------
    // The review of 21/12 (docs/piano-4.0/revisioni/APP-21-12/R.md).

    /** A file of the phone's in front, librespot parked behind it as the service leaves it. */
    private fun fileInFront(): androidx.media3.exoplayer.ExoPlayer {
        val kind = PlaybackService::class.java.declaredClasses.first { it.simpleName == "PlayerKind" }
            .enumConstants!!.first { it.toString() == "LOCAL" }
        val file = androidx.media3.exoplayer.ExoPlayer.Builder(context).build()
        file.setMediaItem(MediaItem.Builder().setMediaId("local:track:7").setUri("local:track:7").build())
        ReflectionHelpers.setField(service, "parkedSpotify", local)
        ReflectionHelpers.setField(service, "librespot", null)
        ReflectionHelpers.setField(service, "player", file)
        ReflectionHelpers.setField(service, "playerKind", kind)
        return file
    }

    private fun bindCallbacks() {
        ReflectionHelpers.callInstanceMethod<Unit>(service, "bindAccountCallbacks",
            ReflectionHelpers.ClassParameter.from(LibrespotPlayer::class.java, local),
            ReflectionHelpers.ClassParameter.from(Long::class.javaPrimitiveType, PlaybackService.mediaAccountEpoch))
    }

    /** R-1: the last word of the song paused to make room for the file is not a song from a PC. */
    @Test fun theEchoOfTheSongJustParkedDoesNotTakeTheFileAway() {
        choose()
        main.idle()
        bindCallbacks()
        val file = fileInFront()
        ReflectionHelpers.setField(service, "parkedAt", android.os.SystemClock.elapsedRealtime())
        file.playWhenReady = true
        local.onEvent("playing", tracks[1].uri, 0L)
        main.idle()
        local.onEvent("paused", tracks[1].uri, 0L)
        main.idleFor(Duration.ofSeconds(3))
        assertSame(file, front)
        assertTrue(file.playWhenReady)
    }

    /** R-1: a song sent from a PC starts the engine parked behind a file. */
    @Test fun musicSentFromThePcNeverSoundsOverALocalFile() {
        choose()
        main.idle()
        bindCallbacks()
        val file = fileInFront()
        ReflectionHelpers.setField(service, "parkedAt", -60_000L) // a while ago
        file.playWhenReady = true
        local.onEvent("playing", tracks[1].uri, 0L)
        main.idle()
        assertFalse("two players at once", front === file && local.isLocalPlaybackRequested)
        assertSame(local, front)
        assertTrue(local.isPlaying)
    }

    /** The same with the song the account was left at, that this phone was showing before the file. */
    @Test fun theAccountsSongSentFromThePcNeverSoundsOverALocalFile() {
        theAccountsLastSongIsShown()
        val file = fileInFront()
        ReflectionHelpers.setField(service, "parkedAt", -60_000L)
        file.playWhenReady = true
        local.onEvent("playing", "spotify:track:theirs", 0L)
        main.idle()
        assertSame("two players at once", local, front)
        assertTrue(local.isPlaying)
    }

    private fun failToLoad(index: Int = 1, at: Long = 1_000L) {
        bindCallbacks()
        choose(index, at)
        local.play()
        main.idle()
        doesNotLoad()
        handback.clear()
    }

    /** What the engine says of the song on screen when it does not come. */
    private fun doesNotLoad() {
        val song = local.currentMediaItem!!.mediaId
        local.onEvent("loading", song, 0L)
        local.onEvent("unavailable", song, 0L)
        main.idle()
    }

    /** R-3: the engine gave up on the song; Play alone leaves it loading for ever. */
    @Test fun playAfterAFailedLoadAsksForTheSongAgain() {
        failToLoad()
        local.pause()
        local.play()
        main.idle()
        assertEquals(listOf("load 1 true 1000"), handback)
    }

    @Test fun aSongThatCouldNotLoadStartsByItselfWhenTheSessionIsBack() {
        networkHere = false
        ReflectionHelpers.setField(service, "networkWorks", false)
        failToLoad()
        assertTrue(local.playWhenReady)
        assertEquals(Player.STATE_BUFFERING, local.playbackState)
        main.idleFor(Duration.ofSeconds(2))
        assertTrue("nobody is told what the song waits for", NetworkWait.waiting.value)
        networkHere = true
        ReflectionHelpers.setField(service, "networkWorks", true)
        local.onEvent("session", "", dev.lelonio.square.nativecore.NativeBridge.SESSION_CONNECTED)
        main.idle()
        assertEquals(listOf("load 1 true 1000"), handback)
        assertNull(NetworkWait.missing.value)
    }

    /** B-10: with a network there, what is missing is the song, and that is what is said. */
    @Test fun aSongThatDoesNotLoadWithANetworkIsNotWaitingForOne() {
        failToLoad()
        assertFalse(NetworkWait.waiting.value)
        assertEquals(NetworkWait.Missing.SONG, NetworkWait.missing.value)
        ReflectionHelpers.callInstanceMethod<Unit>(service, "onNetworkWorks",
            ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, false))
        main.idle()
        assertEquals("the network has gone as well", NetworkWait.Missing.NETWORK, NetworkWait.missing.value)
    }

    /** A-4: the card of a locked phone draws the title and the artist of the session, and nothing else of ours. */
    @Test fun theSessionSaysWhatIsMissingAndKeepsTheTitle() {
        failToLoad()
        val shown = local.mediaMetadata.displayTitle.toString()
        val line = context.getString(dev.lelonio.square.R.string.rete_brano_riprovo)
        assertTrue(shown, shown.startsWith(line))
        assertNull("the song in the queue is as it was", local.currentMediaItem!!.mediaMetadata.displayTitle)
        assertEquals(local.currentMediaItem!!.mediaMetadata.title, local.mediaMetadata.title)
        assertEquals(local.currentMediaItem!!.mediaMetadata.artist, local.mediaMetadata.artist)
        local.pause()
        main.idle()
        assertNull(local.mediaMetadata.displayTitle)
    }

    /** A-4: the wait changes nothing else in the player, and the notification is drawn again all the same. */
    @Test fun theNotificationIsDrawnAgainWhenOnlyTheWaitChanges() {
        observeSoloist()
        choose()
        local.play()
        main.idle()
        local.onEvent("playing", tracks[1].uri, 1_000L)
        main.idle()
        var drawn = 0
        val media3 = androidx.media3.session.DefaultMediaNotificationProvider.Builder(context).build()
        val counting = object : androidx.media3.session.MediaNotification.Provider by media3 {
            override fun createNotification(
                mediaSession: androidx.media3.session.MediaSession,
                mediaButtonPreferences: com.google.common.collect.ImmutableList<androidx.media3.session.CommandButton>,
                actionFactory: androidx.media3.session.MediaNotification.ActionFactory,
                onNotificationChangedCallback: androidx.media3.session.MediaNotification.Provider.Callback,
            ): androidx.media3.session.MediaNotification {
                drawn++
                return media3.createNotification(mediaSession, mediaButtonPreferences, actionFactory, onNotificationChangedCallback)
            }
        }
        ReflectionHelpers.callInstanceMethod<Unit>(service, "setMediaNotificationProvider",
            ReflectionHelpers.ClassParameter.from(androidx.media3.session.MediaNotification.Provider::class.java, counting))
        service.addSession(ReflectionHelpers.getField<MediaLibraryService.MediaLibrarySession>(service, "session"))
        ReflectionHelpers.callInstanceMethod<Unit>(service, "redrawNotificationWhenItsWordsChange")
        main.idleFor(Duration.ofSeconds(1))
        val before = drawn
        assertTrue("there is no notification to draw", before > 0)
        NetworkWait.set(NetworkWait.Missing.NETWORK)
        main.idleFor(Duration.ofSeconds(1))
        assertTrue("$before then $drawn", drawn > before)
        NetworkWait.set(null)
    }

    private val awake get() = org.robolectric.shadows.ShadowPowerManager.getLatestWakeLock()

    /** A-12: many tries are one wait, and the phone is kept awake for its first minutes only. */
    @Test fun thePhoneIsNotKeptAwakeForEveryTry() {
        failToLoad()
        assertTrue(awake.isHeld)
        main.idleFor(Duration.ofMinutes(11))
        repeat(3) {
            doesNotLoad()
            assertFalse("awake again at try $it", awake.isHeld)
            main.idleFor(Duration.ofMinutes(1))
        }
        assertEquals(NetworkWait.Missing.SONG, NetworkWait.missing.value)
    }

    /** After a quarter of an hour nothing starts by itself any more: the song is there, with Play to press. */
    @Test fun afterAQuarterOfAnHourTheMusicIsNotWaitedForAnyLonger() {
        failToLoad()
        repeat(4) {
            main.idleFor(Duration.ofMinutes(3))
            doesNotLoad()
        }
        // The last try before the end, answered as the others.
        main.idleFor(Duration.ofMinutes(2))
        doesNotLoad()
        assertTrue("it is not over yet", local.isLocalPlaybackRequested)
        main.idleFor(Duration.ofMinutes(2))
        assertStaysSilent(dev.lelonio.square.R.string.rete_brano_non_caricato)
        assertEquals(1_000L, local.currentPosition)
        local.play()
        main.idle()
        assertEquals(listOf("load 1 true 1000"), handback)
    }

    /** The wait of librespot has ended: it says how, and neither the session nor the time starts the music. */
    private fun assertStaysSilent(line: Int) {
        assertFalse(local.isLocalPlaybackRequested)
        assertNull(NetworkWait.missing.value)
        assertTrue("$shownTitle", shownTitle.orEmpty().startsWith(theLine(line)))
        handback.clear()
        local.onEvent("session", "", dev.lelonio.square.nativecore.NativeBridge.SESSION_CONNECTED)
        main.idleFor(Duration.ofMinutes(10))
        assertEquals(emptyList<String>(), handback)
        assertFalse(local.isLocalPlaybackRequested)
        assertTrue("$shownTitle", shownTitle.orEmpty().startsWith(theLine(line)))
    }

    private fun failToLoadWithNoNetwork() {
        networkHere = false
        ReflectionHelpers.setField(service, "networkWorks", false)
        failToLoad()
        main.idleFor(Duration.ofSeconds(2))
        assertEquals(NetworkWait.Missing.NETWORK, NetworkWait.missing.value)
    }

    /** «In attesa della rete» is for a silence: a song a moment late asks for nothing. */
    @Test fun theNetworkIsNamedOnlyAfterACoupleOfSecondsOfSilence() {
        // The service follows its player, as from its first moment on a phone.
        ReflectionHelpers.callInstanceMethod<Player>(service, "attachAirPodsPlayer")
        networkHere = false
        ReflectionHelpers.setField(service, "networkWorks", false)
        bindCallbacks()
        choose()
        local.play()
        main.idle()
        assertEquals(Player.STATE_BUFFERING, local.playbackState)
        main.idleFor(Duration.ofMillis(1_800))
        assertNull(NetworkWait.missing.value)
        main.idleFor(Duration.ofMillis(300))
        assertEquals(NetworkWait.Missing.NETWORK, NetworkWait.missing.value)
    }

    /** A song that is on the phone is not waiting for the network, however long it takes to open. */
    @Test fun aSongOnThePhoneIsNeverSaidToWaitForTheNetwork() {
        observeSoloist()
        ReflectionHelpers.setField(link, "isDownloaded", { _: String -> true })
        networkHere = false
        ReflectionHelpers.setField(service, "networkWorks", false)
        bindCallbacks()
        choose()
        local.play()
        main.idle()
        assertEquals(Player.STATE_BUFFERING, local.playbackState)
        main.idleFor(Duration.ofSeconds(5))
        assertNull(NetworkWait.missing.value)
        // Should the copy not open, it is the song that does not load, and not the network that is missing.
        doesNotLoad()
        main.idleFor(Duration.ofSeconds(2))
        assertEquals(NetworkWait.Missing.SONG, NetworkWait.missing.value)
        assertFalse(NetworkWait.waiting.value)
    }

    /** The wait of the song on screen has ended, with the service told of its player as from its first moment. */
    private fun theWaitEnds() {
        ReflectionHelpers.callInstanceMethod<Player>(service, "attachAirPodsPlayer")
        failToLoadWithNoNetwork()
        assertEquals(NetworkWait.Line.NETWORK, NetworkWait.line.value)
        main.idleFor(Duration.ofMillis(NetworkWait.LIMIT_MS).plusSeconds(5))
        assertFalse(local.isLocalPlaybackRequested)
        assertEquals(NetworkWait.Line.NETWORK_OVER, NetworkWait.line.value)
    }

    /** How it ended is said by whoever shows the song, for hours and with the network back, until somebody presses Play. */
    @Test fun howTheWaitEndedIsSaidUntilPlay() {
        theWaitEnds()
        networkHere = true
        ReflectionHelpers.callInstanceMethod<Unit>(service, "onNetworkWorks",
            ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, true))
        main.idleFor(Duration.ofHours(2))
        assertEquals(NetworkWait.Line.NETWORK_OVER, NetworkWait.line.value)
        local.play()
        main.idle()
        assertFalse("${NetworkWait.line.value}", NetworkWait.line.value?.over == true)
        local.onEvent("playing", local.currentMediaItem!!.mediaId, 1_000L)
        main.idle()
        assertNull(NetworkWait.line.value)
        local.pause()
        main.idle()
        assertNull("it is only paused now", NetworkWait.line.value)
    }

    /** Or until another song is there, paused too. A queue still on its way is no other song: a service that starts again. */
    @Test fun howTheWaitEndedIsNotSaidOfAnotherSong() {
        theWaitEnds()
        local.clearMediaItems()
        main.idle()
        assertEquals("nothing there yet", NetworkWait.Line.NETWORK_OVER, NetworkWait.line.value)
        choose()
        main.idle()
        assertEquals("the same song, back", NetworkWait.Line.NETWORK_OVER, NetworkWait.line.value)
        choose(2)
        main.idle()
        assertNull("another", NetworkWait.line.value)
    }

    /** Nor over the video of that very song. */
    @Test fun howTheWaitEndedIsNotSaidOverItsVideo() {
        theWaitEnds()
        videoInFront()
        ReflectionHelpers.callInstanceMethod<Unit>(service, "onNetworkWorks",
            ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, true))
        main.idle()
        assertNull(NetworkWait.line.value)
    }

    @Test fun howTheWaitEndedGoesWithTheAccount() {
        theWaitEnds()
        try {
            PlaybackService.disconnectAccount()
            assertNull(NetworkWait.line.value)
            main.idle()
        } finally { PlaybackService.authenticatedAccount() }
    }

    /** Set by who has gone: it stopped the music of who came after. */
    @Test fun theSleepTimerGoesWithTheAccount() {
        SleepTimer.inMinutes(20)
        try {
            PlaybackService.disconnectAccount()
            assertNull(SleepTimer.endsAt.value)
            main.idle()
        } finally { PlaybackService.authenticatedAccount(); SleepTimer.cancel() }
    }

    /** Ten minutes awake, then a sleep in which the wait should have ended: the timers of a phone stand still meanwhile. */
    private fun sleepThroughTheEnd() {
        main.idleFor(Duration.ofMinutes(10).plusSeconds(1))
        assertFalse("nothing lets the phone sleep", awake.isHeld)
        handback.clear() // the tries of the first minutes
        org.robolectric.shadows.ShadowSystemClock.simulateDeepSleep(Duration.ofHours(3))
    }

    /** Somebody turns the screen on, and the network is still away: the song says at once how the wait ended. */
    @Test fun aPhoneThatSleptThroughTheEndSaysSoAsSoonAsItWakes() {
        failToLoadWithNoNetwork()
        sleepThroughTheEnd()
        main.idleFor(Duration.ofSeconds(2))
        assertStaysSilent(dev.lelonio.square.R.string.rete_non_tornata)
    }

    /** The network wakes it, or the session with it: whichever is first, nothing starts, and the song says why. */
    @Test fun aPhoneWokenByTheNetworkAfterTheEndStaysSilentToo() {
        failToLoadWithNoNetwork()
        sleepThroughTheEnd()
        ReflectionHelpers.callInstanceMethod<Unit>(service, "onNetworkWorks",
            ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, true))
        main.idle()
        assertEquals(emptyList<String>(), handback)
        assertStaysSilent(dev.lelonio.square.R.string.rete_non_tornata)
    }

    @Test fun aPhoneWokenByTheSessionAfterTheEndStaysSilentToo() {
        failToLoadWithNoNetwork()
        sleepThroughTheEnd()
        doesNotLoad()
        local.onEvent("session", "", dev.lelonio.square.nativecore.NativeBridge.SESSION_CONNECTED)
        main.idle()
        assertEquals(emptyList<String>(), handback)
        assertStaysSilent(dev.lelonio.square.R.string.rete_non_tornata)
    }

    /** A Wi-Fi that brought nothing brings the song asked for hours ago, and Android has nothing to say of it. */
    @Test fun aSongThatComesAfterTheEndDoesNotPlay() {
        // The service follows its player, as from its first moment on a phone.
        ReflectionHelpers.callInstanceMethod<Player>(service, "attachAirPodsPlayer")
        failToLoad()
        sleepThroughTheEnd()
        local.onEvent("playing", local.currentMediaItem!!.mediaId, 1_000L)
        main.idle()
        assertStaysSilent(dev.lelonio.square.R.string.rete_brano_non_caricato)
    }

    /** Alessio, 22/12: whoever touches the phone at the fourteenth minute is there, and has their quarter of an hour. */
    private fun atTheFourteenthMinute(command: (Player) -> Unit) {
        val person = ReflectionHelpers.callInstanceMethod<Player>(service, "attachAirPodsPlayer")
        failToLoadWithNoNetwork()
        main.idleFor(Duration.ofMinutes(14))
        assertFalse(awake.isHeld)
        command(person)
        main.idle()
        doesNotLoad()
        assertTrue("the phone may sleep before it is asked again", awake.isHeld)
    }

    private fun assertWaitsAnew(command: (Player) -> Unit) {
        atTheFourteenthMinute(command)
        main.idleFor(Duration.ofMinutes(14))
        assertTrue("it is not waited for as long as any other", local.isLocalPlaybackRequested)
        main.idleFor(Duration.ofMinutes(1).plusSeconds(1))
        assertStaysSilent(dev.lelonio.square.R.string.rete_non_tornata)
    }

    @Test fun nextBeginsTheWaitAnew() = assertWaitsAnew { it.seekToNextMediaItem() }
    @Test fun previousBeginsTheWaitAnew() = assertWaitsAnew { it.seekToPreviousMediaItem() }
    @Test fun aSongChosenBeginsTheWaitAnew() = assertWaitsAnew {
        it.setMediaItems(tracks.map { track -> MediaItem.Builder().setMediaId(track.uri).build() }, 2, 0L)
        it.play()
    }

    /** From a car or the headphones, which do not see that the button is already on Pause. */
    @Test fun playBeginsTheWaitAnew() = assertWaitsAnew { it.play() }

    /** The network that comes and goes is nobody's command, nor are the tries it brings; a call has its own test. */
    @Test fun aNetworkThatComesAndGoesDoesNotBeginTheWaitAnew() {
        ReflectionHelpers.callInstanceMethod<Player>(service, "attachAirPodsPlayer")
        failToLoadWithNoNetwork()
        main.idleFor(Duration.ofMinutes(14))
        doesNotLoad()
        handback.clear()
        networkHere = true
        theServiceIsTold()
        assertEquals("not even asked for", 1, handback.size)
        doesNotLoad()
        networkHere = false
        theServiceIsTold()
        main.idleFor(Duration.ofMinutes(1).plusSeconds(1))
        assertStaysSilent(dev.lelonio.square.R.string.rete_non_tornata)
    }

    /** The same with Soloist. */
    @Test fun nextBeginsTheWaitOfSoloistAnew() = leavingHome {
        networkIs(nothing)
        saysPlaying(1, 70_000)
        saysPlaying(1, 70_000, "paused")
        pass(30, sounding = false)
        assertWaiting()
        main.idleFor(Duration.ofMinutes(13))
        sessionPlayer.seekToNextMediaItem()
        pass(5, sounding = false)
        main.idleFor(Duration.ofMinutes(14))
        assertTrue(front.playWhenReady)
        assertEquals(NetworkWait.Missing.NETWORK, NetworkWait.missing.value)
        main.idleFor(Duration.ofMinutes(1))
        assertFalse(front.playWhenReady)
        assertTrue("$shownTitle", shownTitle.orEmpty().startsWith(theLine(dev.lelonio.square.R.string.rete_non_tornata)))
    }

    /** The tries of librespot, ever further apart: the last comes before the end, and an answer after it loads nothing. */
    @Test fun noTryComesAfterTheEndOfTheWait() {
        failToLoad()
        val since = android.os.SystemClock.elapsedRealtime()
        val tries = mutableListOf<Long>()
        repeat(30 * 60) {
            main.idleFor(Duration.ofSeconds(1))
            if (handback.isNotEmpty()) {
                tries += android.os.SystemClock.elapsedRealtime() - since
                doesNotLoad()
                handback.clear()
            }
        }
        assertTrue("$tries", tries.size >= 4 && tries.last() < NetworkWait.LIMIT_MS)
        assertFalse(local.isLocalPlaybackRequested)
    }

    @Test fun anAnswerThatComesAfterTheEndLoadsNothing() {
        failToLoad()
        main.idleFor(Duration.ofMillis(NetworkWait.LIMIT_MS - 3_000))
        accountAnswers = false
        handback.clear()
        local.onEvent("session", "", dev.lelonio.square.nativecore.NativeBridge.SESSION_CONNECTED)
        main.idleFor(Duration.ofSeconds(5))
        accountAnswers = true
        local.onEvent("cluster", "", 0L)
        main.idle()
        assertEquals(emptyList<String>(), handback)
        assertStaysSilent(dev.lelonio.square.R.string.rete_brano_non_caricato)
    }

    /** A2-11 with librespot: the end comes during a call. After it nothing starts, and the song says why. */
    @Test fun aCallThatOutlastsTheWaitIsFollowedByNoMusic() {
        failToLoadWithNoNetwork()
        main.idleFor(Duration.ofMinutes(5))
        val listener = focusListener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        main.idleFor(Duration.ofMinutes(12))
        handback.clear()
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        main.idleFor(Duration.ofSeconds(2))
        assertEquals(emptyList<String>(), handback)
        assertStaysSilent(dev.lelonio.square.R.string.rete_non_tornata)
    }

    /** A-13: opened with no network, the app knows it at once. Android tells of a network lost, not of one never had. */
    @Test fun anAppOpenedWithNoNetworkKnowsIt() {
        val manager = context.getSystemService(android.net.ConnectivityManager::class.java)
        shadowOf(manager).setDefaultNetworkActive(false)
        shadowOf(manager).setActiveNetworkInfo(null)
        ReflectionHelpers.callInstanceMethod<Unit>(service, "watchForNetwork")
        assertFalse(ReflectionHelpers.getField(service, "networkWorks"))
    }

    /** Song 1 plays to its end by itself. */
    private fun firstSongEnds() {
        bindCallbacks()
        choose()
        local.play()
        main.idle()
        local.onEvent("playing", tracks[1].uri, 1_000L)
        main.idle()
    }

    /** B-1: the song that comes by itself does not load, and is asked for again like one chosen by hand. */
    @Test fun theNextSongThatDoesNotLoadIsAskedForAgainToo() {
        firstSongEnds()
        local.onEvent("end_of_track", tracks[1].uri, 0L)
        local.onEvent("loading", tracks[2].uri, 0L)
        main.idle()
        assertEquals("the screen shows the song that is awaited", 2, local.currentMediaItemIndex)
        assertEquals(0L, local.currentPosition)
        local.onEvent("unavailable", tracks[2].uri, 0L)
        main.idle()
        handback.clear()
        local.onEvent("session", "", dev.lelonio.square.nativecore.NativeBridge.SESSION_CONNECTED)
        main.idle()
        assertEquals(listOf("load 2 true 0"), handback)
    }

    /** B-1: and so is one another device skipped to, which ends no song. */
    @Test fun aSongSkippedToFromAPcThatDoesNotLoadIsAskedForAgainToo() {
        firstSongEnds()
        local.onEvent("loading", tracks[2].uri, 0L)
        main.idle()
        assertEquals("a load alone is not a change of song", 1, local.currentMediaItemIndex)
        local.onEvent("unavailable", tracks[2].uri, 0L)
        main.idle()
        assertEquals(2, local.currentMediaItemIndex)
        handback.clear()
        local.onEvent("session", "", dev.lelonio.square.nativecore.NativeBridge.SESSION_CONNECTED)
        main.idle()
        assertEquals(listOf("load 2 true 0"), handback)
    }

    /** The other half of B-1: a song that could only not be fetched ahead of its turn changes nothing. */
    @Test fun aSongFetchedAheadThatDoesNotLoadLeavesTheOnePlaying() {
        firstSongEnds()
        local.onEvent("position", tracks[1].uri, 30_000L)
        local.onEvent("unavailable", tracks[2].uri, 0L)
        main.idle()
        assertEquals(1, local.currentMediaItemIndex)
        assertTrue(local.isPlaying)
        assertEquals(30_000L, local.currentPosition)
        assertFalse(local.waitingForSong)
        handback.clear()
        main.idleFor(Duration.ofMinutes(10))
        assertEquals(emptyList<String>(), handback)
        // Its turn comes, and it loads: nothing is held against it.
        local.onEvent("end_of_track", tracks[1].uri, 0L)
        local.onEvent("loading", tracks[2].uri, 0L)
        local.onEvent("playing", tracks[2].uri, 0L)
        main.idle()
        assertEquals(2, local.currentMediaItemIndex)
        assertTrue(local.isPlaying)
    }

    /** The watch says why its Play did nothing; the phone shows the other device, and says nothing. */
    @Test fun aPlayLeftToAnotherDeviceIsSaidToTheApp() {
        bindCallbacks()
        choose()
        local.play()
        main.idle()
        local.pause()
        local.onEvent("stopped", local.currentMediaItem!!.mediaId, 0L)
        main.idle()
        assertEquals(0, (context as Host).keptElsewhere)
        connectOwner = "pc"
        local.play()
        main.idle()
        assertFalse(local.playWhenReady)
        assertEquals(1, (context as Host).keptElsewhere)
    }

    /** B-4: a PC took the music while the phone had no network. The account is asked anew, and the PC keeps it. */
    @Test fun aSongThatWaitedForTheNetworkLeavesTheMusicToAPc() {
        failToLoad()
        // What the engine knows is from before the gap; the account has not spoken yet.
        accountAnswers = false
        local.onEvent("session", "", dev.lelonio.square.nativecore.NativeBridge.SESSION_CONNECTED)
        main.idle()
        assertEquals("loaded without asking who has the music", emptyList<String>(), handback)
        assertTrue(local.isLocalPlaybackRequested)
        connectOwner = "pc"
        accountAnswers = true
        local.onEvent("session", "", dev.lelonio.square.nativecore.NativeBridge.SESSION_CONNECTED)
        main.idle()
        main.idleFor(Duration.ofMinutes(10))
        assertEquals(emptyList<String>(), handback)
        assertFalse(local.isLocalPlaybackRequested)
        assertEquals("the song is still there", 1_000L, local.currentPosition)
    }

    /** A2-8: the account takes longer than the question waits for. Its answer, when it comes, is the answer. */
    @Test fun anAnswerThatComesLateLoadsTheSongAtOnce() {
        failToLoad()
        accountAnswers = false
        local.onEvent("session", "", dev.lelonio.square.nativecore.NativeBridge.SESSION_CONNECTED)
        main.idle()
        assertEquals(emptyList<String>(), handback)
        local.onEvent("cluster", "", 0L)
        main.idle()
        assertEquals(listOf("load 1 true 1000"), handback)
        local.onEvent("cluster", "", 0L)
        main.idle()
        assertEquals("once", listOf("load 1 true 1000"), handback)
    }

    /** A2-8: and if it says that a PC has the music, the PC keeps it. */
    @Test fun anAnswerThatComesLateCanBeAPcs() {
        failToLoad()
        accountAnswers = false
        local.onEvent("session", "", dev.lelonio.square.nativecore.NativeBridge.SESSION_CONNECTED)
        main.idle()
        connectOwner = "pc"
        local.onEvent("cluster", "", 0L)
        main.idle()
        assertEquals(emptyList<String>(), handback)
        assertFalse(local.isLocalPlaybackRequested)
    }

    /** B-4: with no session nothing is left waiting in the engine, where it would start with no question asked. */
    @Test fun withoutASessionTheSongIsNotLeftWaitingInTheEngine() {
        failToLoad()
        sessionLost = true
        main.idleFor(Duration.ofMinutes(12))
        assertEquals(emptyList<String>(), handback)
        sessionLost = false
        local.onEvent("session", "", dev.lelonio.square.nativecore.NativeBridge.SESSION_CONNECTED)
        main.idle()
        assertEquals(listOf("load 1 true 1000"), handback)
    }

    /** With no word from the session, it is asked for again after half a minute, then ever less often. */
    @Test fun aSongThatCouldNotLoadIsAskedForAgainNowAndThen() {
        networkHere = false
        failToLoad()
        main.idleFor(Duration.ofMinutes(5))
        assertTrue("$handback", handback.isNotEmpty() && handback.all { it == "load 1 true 1000" })
        val asked = handback.size
        local.onEvent("unavailable", tracks[1].uri, 0L)
        main.idleFor(Duration.ofMinutes(5))
        assertTrue(handback.size > asked)
    }

    /** R-16: with a network, a song gets a second try and the next one its own; then the music waits. */
    @Test fun theQueueNeverRunsPastTwoSongsThatDoNotLoad() {
        failToLoad(index = 0, at = 0L)
        main.idleFor(Duration.ofSeconds(5))
        doesNotLoad()
        assertEquals("the next song gets its try", 1, local.currentMediaItemIndex)
        repeat(6) {
            doesNotLoad()
            main.idleFor(Duration.ofMinutes(2))
        }
        assertEquals(1, local.currentMediaItemIndex)
        assertTrue(local.isLocalPlaybackRequested)
    }

    /** A-9: a song heard halfway is not left for the next one, however many times it does not come back. */
    @Test fun aSongAlreadyBegunIsNeverLeftForTheNext() {
        failToLoad(index = 0, at = 90_000L)
        repeat(6) {
            main.idleFor(Duration.ofMinutes(2))
            doesNotLoad()
        }
        assertTrue(local.isLocalPlaybackRequested)
        assertEquals(0, local.currentMediaItemIndex)
        assertEquals(90_000L, local.currentPosition)
        assertTrue("$handback", handback.isNotEmpty() && handback.all { it == "load 0 true 90000" })
    }

    /** A-9: nor is any, while there is no session to ask Spotify through: that is not about the song. */
    @Test fun withoutASessionNoSongIsLeftForTheNext() {
        sessionLost = true
        failToLoad(index = 0, at = 0L)
        repeat(6) {
            main.idleFor(Duration.ofMinutes(2))
            doesNotLoad()
        }
        assertTrue(local.isLocalPlaybackRequested)
        assertEquals(0, local.currentMediaItemIndex)
    }

    @Test fun aSongPausedWhileTheNetworkWasAwayStaysPaused() {
        failToLoad()
        local.pause()
        assertNull(NetworkWait.missing.value)
        local.onEvent("session", "", dev.lelonio.square.nativecore.NativeBridge.SESSION_CONNECTED)
        main.idleFor(Duration.ofMinutes(10))
        assertEquals(emptyList<String>(), handback)
        assertFalse(local.isLocalPlaybackRequested)
    }

    /** R-8: the engine is up behind a file, and keeps the old quality. */
    @Test fun aQualityChosenBehindAnotherPlayerReachesTheEngine() {
        fileInFront()
        ReflectionHelpers.setField(service, "engineStarted", true)
        ReflectionHelpers.callInstanceMethod<Unit>(service, "reconfigureEngine",
            ReflectionHelpers.ClassParameter.from(String::class.java, "quality"))
        assertTrue(org.robolectric.shadows.ShadowLog.getLogsForTag("PlaybackService")
            .any { it.msg.startsWith("quality: quality changed") })
    }

    /** R-13: from a file to Soloist, the songs queued by hand on librespot come along. */
    @Test fun aFilePlayedInBetweenDoesNotLoseTheSongsQueuedByHand() {
        observeSoloist()
        choose()
        local.addMediaItem(CatalogTrack("spotify:track:manual", "manual", "Artist").toQueueItem(playNext = true))
        main.idle()
        fileInFront()
        ready()
        ReflectionHelpers.getField<CoroutineScope>(service, "scope").launch { service.ensurePlayerFor(tracks[2].uri) }
        main.idle()
        assertTrue(handoverDiagnostics(), front is SoloistPlayer)
        sessionPlayer.setMediaItems(listOf(tracks[2].toQueueItem()), 0, 0L)
        main.idle()
        assertEquals(listOf(tracks[2].uri, "spotify:track:manual"),
            (0 until front.mediaItemCount).map { front.getMediaItemAt(it).mediaId })
    }

    /** R-10: Spotify's video of the song Soloist is playing. */
    @Test fun aSongOnSoloistCanBeWatched() {
        val request = startTrial()
        confirmTrack(request.uris[request.index])
        writeAudio()
        assertTrue(front is SoloistPlayer)
        assertNotNull(ReflectionHelpers.callInstanceMethod<Any?>(service, "videoSelection"))
    }

    // Leaving home (R-5, R-6, R-3): Soloist plays in lossless, the network goes.

    @get:org.junit.Rule val folder = org.junit.rules.TemporaryFolder()

    private lateinit var phone: SoloistTestEngine
    private var oldEngine: Any? = null

    /** The song [copies] says is on the phone or not, playing on Soloist over Wi-Fi, by the real engine's decisions. */
    private fun leavingHome(copies: Set<Int> = emptySet(), from: DownloadNetwork = wifi, test: () -> Unit) {
        val holder = dev.lelonio.square.playback.soloist.Soloist.get(context)
        oldEngine = ReflectionHelpers.getField(holder, "engineLazy")
        phone = SoloistTestEngine(folder.newFolder(), metered = from.metered)
        phone.engine.holdRestarts = { SoloistFront.active.value }
        ReflectionHelpers.setField(holder, "engineLazy", lazyOf(phone.engine))
        try {
            observeSoloist()
            ReflectionHelpers.setField(link, "isDownloaded", { uri: String -> copies.any { tracks[it].uri == uri } })
            ReflectionHelpers.setField(link, "active", true)
            // Its timers run on real threads: the test asks again itself, on the test's clock.
            ReflectionHelpers.getField<CoroutineScope>(link, "io").cancel()
            ReflectionHelpers.setField(link, "grace", dev.lelonio.square.playback.soloist.SoloistPlaysGrace(
                now = android.os.SystemClock::elapsedRealtime))
            link.soloist.settings.setDownloads(SoloistDownloads.WIFI)
            networkIs(from)
            // A playlist in its own order: Soloist follows it by itself, with nothing to queue song by song.
            local.setMediaItems(tracks.map { it.toQueueItem("spotify:playlist:walk", asContext = true) }, 1, 1_000L)
            local.play()
            main.idle()
            local.onEvent("playing", tracks[1].uri, 1_000L)
            main.idle()
            val request = checkNotNull(requests.poll(5, TimeUnit.SECONDS), ::handoverDiagnostics)
            confirmTrack(request.uris[request.index])
            writeAudio()
            assertTrue(handoverDiagnostics(), front is SoloistPlayer)
            saysPlaying(1, 60_000)
            handback.clear()
            test()
        } finally {
            phone.close()
            ReflectionHelpers.setField(holder, "engineLazy", oldEngine)
        }
    }

    /** Soloist says it plays the song, and where. */
    private fun saysPlaying(track: Int, at: Long, status: String = "playing") {
        val events = ReflectionHelpers.getField<MutableSharedFlow<SoloistEvent>>(link.soloist.engine, "_events")
        events.tryEmit(SoloistEvent.PlaybackState(
            status, SoloistEntity(tracks[track].uri, "track", tracks[track].name, 200_000, null, emptyList(), null), null,
            dev.lelonio.square.playback.soloist.SoloistPosition(at, System.currentTimeMillis(), if (status == "playing") 1.0 else 0.0),
            null, true, null,
        ))
        main.idle()
    }

    /** What the link does by itself on a phone: at each change, and every so often. */
    private fun refresh() {
        runCatching { ReflectionHelpers.callInstanceMethod<Unit>(link, "refresh") }
        main.idle()
    }

    private fun networkIs(network: DownloadNetwork) {
        phone.online = network.validated
        phone.metered = network.metered
        networkHere = network.validated
        ReflectionHelpers.setField(link, "downloadNetwork", network)
        phone.engine.checkQuality() // what SoloistLink.onNetwork does, on its own thread
        networkChanged(network)
        refresh()
    }

    private fun musicGoesOut() {
        ReflectionHelpers.getField<AtomicLong>(link.soloist.audioBridge, "renderedPackets").incrementAndGet()
        ReflectionHelpers.setField(link.soloist.audioBridge, "renderedAt", android.os.SystemClock.elapsedRealtime())
    }

    /** [seconds] go by, with music coming out or in silence. */
    private fun pass(seconds: Int, sounding: Boolean) = repeat(seconds) {
        repeat(5) {
            if (sounding) musicGoesOut()
            main.idleFor(Duration.ofMillis(200))
        }
        refresh()
    }

    private val mobile = wifi.copy(wifi = false, metered = true)
    private val nothing = DownloadNetwork()

    /** As [saysPlaying], on Soloist's own channel: a resume goes by what it says there. */
    private fun soloistSays(status: String, at: Long = 60_000, track: Int = 1) {
        phone.says("""{"type":"playback_state","status":"$status","item":{"uri":"${tracks[track].uri}","decorations":{"playback":{"duration_ms":200000}}},""" +
            """"position":{"position_ms":$at,"timestamp_ms":${System.currentTimeMillis()},"speed":${if (status == "playing") 1 else 0}}}""")
        main.idle()
    }

    private fun theLine(id: Int) = app.language.wrap(service).getString(id)
    private val shownTitle get() = front.mediaMetadata.displayTitle?.toString()

    /** 1. A short gap: whatever the network says, the music in memory goes on. */
    @Test fun leavingHomeTheMusicInMemoryGoesOn() = leavingHome {
        networkIs(nothing)
        pass(30, sounding = true)
        assertTrue("Soloist was left while it was sounding", front is SoloistPlayer)
        assertTrue(front.playWhenReady)
        assertEquals(emptyList<String>(), handback)
    }

    @Test fun leavingHomeTheMusicInMemoryGoesOnWithACopyToo() = leavingHome(setOf(1)) {
        networkIs(nothing)
        pass(30, sounding = true)
        assertTrue("Soloist was left while it was sounding", front is SoloistPlayer)
        networkIs(mobile)
        pass(5, sounding = true)
        assertTrue("the quality changed in the middle of the song", front is SoloistPlayer)
        assertEquals(emptyList<String>(), handback)
    }

    /** 2. The music in memory ends, and the song is on the phone: its copy, from there, and to its end. */
    @Test fun leavingHomeTheCopyGoesOnWhereTheMusicEnds() = leavingHome(setOf(1)) {
        networkIs(nothing)
        pass(20, sounding = true)
        saysPlaying(1, 81_000)
        pass(3, sounding = false)
        assertSame(handoverDiagnostics(), local, front)
        assertEquals(listOf("load 1 true 81000"), handback)
        assertTrue(local.isLocalPlaybackRequested)
        assertNull(NetworkWait.missing.value)
        local.onEvent("playing", tracks[1].uri, 81_000L)
        main.idle()
        // Home again before the end: the song stays where it is, and so does its quality.
        networkIs(wifi)
        pass(10, sounding = false)
        assertSame(local, front)
        assertNull(requests.poll(200, TimeUnit.MILLISECONDS))
        local.onEvent("playing", tracks[2].uri, 0L)
        main.idle()
        assertEquals(tracks[2].uri, requests.poll(5, TimeUnit.SECONDS)?.let { it.uris[it.index] })
    }

    private fun assertWaiting(missing: NetworkWait.Missing = NetworkWait.Missing.NETWORK) {
        assertTrue(handoverDiagnostics(), front is SoloistPlayer)
        assertTrue("the wish for music was lost", front.playWhenReady)
        assertEquals(Player.STATE_BUFFERING, front.playbackState)
        assertEquals(missing, NetworkWait.missing.value)
        assertEquals(emptyList<String>(), handback)
    }

    /** 3. No copy, a network again after a few seconds: Soloist takes the song up by itself. */
    @Test fun leavingHomeForAMomentSoloistGoesOnByItself() = leavingHome {
        networkIs(nothing)
        pass(10, sounding = true)
        assertNull(NetworkWait.missing.value)
        saysPlaying(1, 70_000, "buffering")
        pass(5, sounding = false)
        assertWaiting()
        networkIs(mobile)
        pass(4, sounding = false)
        assertWaiting(NetworkWait.Missing.SONG)
        saysPlaying(1, 70_000)
        pass(5, sounding = true)
        assertTrue(front is SoloistPlayer && front.isPlaying)
        assertNull(NetworkWait.missing.value)
        assertEquals(emptyList<String>(), handback)
    }

    /** 3. No copy, and minutes without a network: it waits, then goes on from the same place whoever plays it. */
    @Test fun leavingHomeForMinutesTheSongGoesOnFromItsPlace() = leavingHome {
        networkIs(nothing)
        pass(10, sounding = true)
        saysPlaying(1, 70_000)
        // Out of music, Soloist says it is paused. Nobody has paused it.
        saysPlaying(1, 70_000, "paused")
        pass(240, sounding = false)
        assertWaiting()
        networkIs(mobile)
        pass(15, sounding = false)
        assertSame(handoverDiagnostics(), local, front)
        assertEquals(listOf("load 1 true 70000"), handback)
        assertTrue(local.isLocalPlaybackRequested)
        // Librespot's to the end of the song, although Soloist is well again.
        local.onEvent("playing", tracks[1].uri, 70_000L)
        pass(5, sounding = false)
        assertSame(local, front)
        assertNull(NetworkWait.missing.value)
        assertNull(requests.poll(200, TimeUnit.MILLISECONDS))
    }

    /** A-1: the song has been heard to its end in the gap. What comes next is the next one, from its copy. */
    @Test fun aSongThatEndsInTheGapGoesOnWithTheNextOnesCopy() = leavingHome(setOf(2)) {
        networkIs(nothing)
        pass(5, sounding = true)
        saysPlaying(1, 199_900)
        saysPlaying(1, 200_000, "idle")
        pass(5, sounding = false)
        assertSame(handoverDiagnostics(), local, front)
        assertEquals("load 2 true 0", handback.last())
        assertTrue(local.isLocalPlaybackRequested)
    }

    /** The same when Soloist never says it has stopped. */
    @Test fun aSongThatEndsInSilenceGoesOnWithTheNextOnesCopy() = leavingHome(setOf(2)) {
        networkIs(nothing)
        saysPlaying(1, 199_000)
        pass(5, sounding = false)
        assertSame(handoverDiagnostics(), local, front)
        assertEquals("load 2 true 0", handback.last())
    }

    /** A-1, with no copy of it either: the next song is the one that waits, and the one that plays when the network is back. */
    @Test fun aSongThatEndsInTheGapWaitsForTheNextOne() = leavingHome {
        networkIs(nothing)
        saysPlaying(1, 199_900)
        saysPlaying(1, 200_000, "paused")
        pass(60, sounding = false)
        assertWaiting()
        assertEquals(tracks[2].uri, front.currentMediaItem!!.mediaId)
        assertEquals(0L, front.currentPosition)
        networkIs(mobile)
        pass(2, sounding = false)
        val request = checkNotNull(requests.poll(5, TimeUnit.SECONDS), ::handoverDiagnostics)
        assertEquals(tracks[2].uri, request.uris[request.index])
        assertEquals(0L, request.positionMs)
        // And if Soloist does not make it, librespot plays that one.
        pass(40, sounding = false)
        assertSame(handoverDiagnostics(), local, front)
        assertEquals("load 2 true 0", handback.last())
    }

    /** A-1 with the other ways of going on: over again, round the list, and in the order heard when it is shuffled. */
    @Test fun aSongOnRepeatThatEndsInTheGapStartsOver() = endsInTheGap(1) { it.repeatMode = Player.REPEAT_MODE_ONE }
    @Test fun theLastSongOfARepeatedListGoesOnWithTheFirst() = endsInTheGap(0, ending = 2) { it.repeatMode = Player.REPEAT_MODE_ALL }

    private fun endsInTheGap(next: Int, ending: Int = 1, prepare: (androidx.media3.common.Player) -> Unit) =
        leavingHome(setOf(next)) {
            prepare(sessionPlayer)
            main.idle()
            if (ending != 1) saysPlaying(ending, 1_000)
            networkIs(nothing)
            saysPlaying(ending, 199_900)
            saysPlaying(ending, 200_000, "idle")
            pass(5, sounding = false)
            assertSame(handoverDiagnostics(), local, front)
            assertEquals("load $next true 0", handback.last())
        }

    /** The last song of a list has nothing after it: it ends, gap or not. */
    @Test fun theLastSongThatEndsInTheGapIsTheEnd() = leavingHome(setOf(1)) {
        saysPlaying(2, 1_000)
        networkIs(nothing)
        saysPlaying(2, 199_900)
        saysPlaying(2, 200_000, "idle")
        pass(30, sounding = false)
        networkIs(mobile)
        pass(30, sounding = false)
        assertTrue("$handback", handback.none { "true" in it })
        assertNull(NetworkWait.missing.value)
    }

    /** And with Soloist: a quarter of an hour in a tunnel, and the network does not start the music. */
    @Test fun afterAQuarterOfAnHourSoloistIsNotWaitedForEither() = leavingHome {
        networkIs(nothing)
        saysPlaying(1, 70_000)
        saysPlaying(1, 70_000, "paused")
        pass(30, sounding = false)
        main.idleFor(Duration.ofMinutes(14))
        assertWaiting()
        main.idleFor(Duration.ofMinutes(1))
        assertSoloistStaysSilent()
    }

    /** The wait of Soloist has ended: it says that the network did not come back, and its coming back starts nothing. */
    private fun assertSoloistStaysSilent(line: Int = dev.lelonio.square.R.string.rete_non_tornata) {
        assertFalse(front.playWhenReady)
        assertNull(NetworkWait.missing.value)
        assertEquals("the same, for the app", line, NetworkWait.line.value?.words)
        assertTrue("$shownTitle", shownTitle.orEmpty().startsWith(theLine(line)))
        networkIs(mobile)
        pass(30, sounding = false)
        assertFalse(front.playWhenReady)
        assertTrue("$handback", handback.none { "true" in it })
        assertEquals(tracks[1].uri, front.currentMediaItem!!.mediaId)
        assertTrue("$shownTitle", shownTitle.orEmpty().startsWith(theLine(line)))
        assertEquals(line, NetworkWait.line.value?.words)
    }

    /** The same when the phone has slept through the end, whether the screen or the network wakes it. */
    @Test fun aPhoneThatSleptThroughTheEndDoesNotStartSoloist() = leavingHome {
        networkIs(nothing)
        saysPlaying(1, 70_000)
        saysPlaying(1, 70_000, "paused")
        pass(30, sounding = false)
        assertWaiting()
        sleepThroughTheEnd()
        main.idleFor(Duration.ofSeconds(2))
        assertSoloistStaysSilent()
    }

    @Test fun aPhoneWokenByTheNetworkAfterTheEndDoesNotStartSoloist() = leavingHome {
        networkIs(nothing)
        saysPlaying(1, 70_000)
        saysPlaying(1, 70_000, "buffering")
        pass(30, sounding = false)
        assertWaiting()
        sleepThroughTheEnd()
        networkIs(mobile)
        pass(2, sounding = false)
        assertSoloistStaysSilent()
    }

    /** A-6: during the wait the music has gone to a PC. This phone finds the network again, and leaves it there. */
    @Test fun aSoloistThatWaitedForTheNetworkLeavesTheMusicToAPc() = leavingHome {
        networkIs(nothing)
        saysPlaying(1, 70_000)
        saysPlaying(1, 70_000, "paused")
        pass(60, sounding = false)
        assertWaiting()
        accountAnswers = false
        networkIs(mobile)
        pass(5, sounding = false)
        assertTrue("not before the account has answered", accountAsked > 0)
        assertEquals(emptyList<String>(), handback)
        assertNull(requests.poll(100, TimeUnit.MILLISECONDS))
        activeDevice = "pc"
        connectOwner = "pc"
        accountAnswers = true
        pass(20, sounding = false)
        assertSame(handoverDiagnostics(), local, front)
        assertTrue("$handback", handback.none { "true" in it })
        assertFalse(local.isLocalPlaybackRequested)
    }

    /** 3. Whoever pauses while it waits has paused: no network starts the music again. */
    @Test fun aPauseWhileSoloistBuffersIsAPause() = pausedWhileWaiting("buffering")
    @Test fun aPauseAfterSoloistStoppedByItselfIsAPause() = pausedWhileWaiting("paused")
    @Test fun aPauseAfterSoloistWentIdleIsAPause() = pausedWhileWaiting("idle")

    private fun pausedWhileWaiting(said: String) = leavingHome {
        networkIs(nothing)
        saysPlaying(1, 70_000)
        saysPlaying(1, 70_000, said)
        pass(5, sounding = false)
        assertWaiting()
        sessionPlayer.pause()
        main.idle()
        assertNull(NetworkWait.missing.value)
        networkIs(mobile)
        pass(60, sounding = false)
        assertFalse(front.playWhenReady)
        assertFalse(local.isLocalPlaybackRequested)
        assertTrue("$handback", handback.none { "true" in it })
    }

    /** 3. So is the headset pulled out, and another app that has taken the audio for good. */
    @Test fun theHeadsetPulledOutWhileWaitingIsAPause() = stoppedWhileWaiting {
        context.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
    }
    @Test fun anotherAppsMusicWhileWaitingIsAPause() = stoppedWhileWaiting {
        focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
    }

    private fun stoppedWhileWaiting(stop: () -> Unit) = leavingHome {
        networkIs(nothing)
        saysPlaying(1, 70_000)
        saysPlaying(1, 70_000, "paused")
        pass(5, sounding = false)
        assertWaiting()
        stop()
        main.idle()
        assertFalse(front.playWhenReady)
        assertNull(NetworkWait.missing.value)
        networkIs(mobile)
        pass(60, sounding = false)
        assertFalse(front.playWhenReady)
        assertTrue("$handback", handback.none { "true" in it })
        assertNull(requests.poll(100, TimeUnit.MILLISECONDS))
    }

    /** 3. And so has a call: the music comes back when the call is over, not when the network does. */
    @Test fun aCallWhileWaitingForTheNetworkHoldsTheMusic() = leavingHome {
        networkIs(nothing)
        saysPlaying(1, 70_000, "buffering")
        pass(3, sounding = false)
        assertWaiting()
        val listener = focusListener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        main.idle()
        assertNull(NetworkWait.missing.value)
        networkIs(mobile)
        pass(20, sounding = false)
        assertFalse(front.playWhenReady)
        assertTrue("$handback", handback.none { "true" in it })
    }

    /** A-2: the call is over and the network is still away, for longer than any deadline. The wait goes on. */
    @Test fun aCallThatEndsInTheGapDoesNotEndTheWait() = interruptedInTheGap("buffering")
    @Test fun anAlarmThatEndsInTheGapDoesNotEndTheWait() = interruptedInTheGap("idle")

    private fun interruptedInTheGap(said: String) = leavingHome {
        networkIs(nothing)
        saysPlaying(1, 70_000, "buffering")
        pass(3, sounding = false)
        assertWaiting()
        val listener = focusListener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        main.idle()
        saysPlaying(1, 70_000, "paused")
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        main.idle()
        saysPlaying(1, 70_000, said)
        pass(90, sounding = false)
        assertWaiting()
        networkIs(mobile)
        pass(20, sounding = false)
        assertSame(handoverDiagnostics(), local, front)
        assertEquals(listOf("load 1 true 70000"), handback)
    }

    /** A-2: a call, and an alarm after it. */
    @Test fun oneInterruptionAfterAnotherDoesNotEndTheWait() = leavingHome {
        networkIs(nothing)
        saysPlaying(1, 70_000)
        saysPlaying(1, 70_000, "paused")
        pass(3, sounding = false)
        repeat(3) {
            focusListener.let { listener ->
                listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
                pass(20, sounding = false)
                assertFalse(front.playWhenReady)
                listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            }
            pass(3, sounding = false)
            assertWaiting()
        }
        networkIs(mobile)
        pass(20, sounding = false)
        assertSame(handoverDiagnostics(), local, front)
        assertEquals("load 1 true 70000", handback.last())
    }

    /** A-2: and a pause after the call is a pause. */
    @Test fun aPauseAfterACallInTheGapIsAPause() = leavingHome {
        networkIs(nothing)
        saysPlaying(1, 70_000, "buffering")
        pass(3, sounding = false)
        val listener = focusListener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        main.idle()
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        main.idle()
        pass(5, sounding = false)
        sessionPlayer.pause()
        main.idle()
        networkIs(mobile)
        pass(60, sounding = false)
        assertFalse(front.playWhenReady)
        assertTrue("$handback", handback.none { "true" in it })
    }

    /** A-2 with librespot: the song that did not load is asked for after the call, once the account has been asked. */
    @Test fun aCallWhileLibrespotWaitsDoesNotEndTheWait() {
        failToLoad()
        networkHere = false
        sessionLost = true
        local.pause()
        local.play()
        main.idle()
        doesNotLoad()
        handback.clear()
        val listener = focusListener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        main.idle()
        assertFalse(local.isLocalPlaybackRequested)
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        main.idleFor(Duration.ofMinutes(5))
        assertTrue(local.isLocalPlaybackRequested)
        assertEquals("nobody to ask yet", emptyList<String>(), handback)
        sessionLost = false
        networkHere = true
        local.onEvent("session", "", dev.lelonio.square.nativecore.NativeBridge.SESSION_CONNECTED)
        main.idle()
        assertEquals(listOf("load 1 true 1000"), handback)
    }

    /** A-3a: the Wi-Fi is left behind and Android still believes in it. The copy does not wait for it to change its mind. */
    @Test fun onADeadWifiTheCopyGoesOnAfterSeconds() = leavingHome(setOf(1)) {
        pass(3, sounding = true)
        saysPlaying(1, 64_000, "buffering")
        pass(4, sounding = false)
        assertSame(handoverDiagnostics(), local, front)
        assertEquals(listOf("load 1 true 64000"), handback)
    }

    /** A-3b: a stop nobody asked for, after a silence, is no pause, although Android says the network is there. */
    @Test fun aStopOfItsOwnOnADeadWifiIsNoPause() = leavingHome {
        pass(5, sounding = true)
        accountAnswers = false
        saysPlaying(1, 70_000, "buffering")
        pass(2, sounding = false)
        saysPlaying(1, 70_000, "paused")
        pass(3, sounding = false)
        assertTrue(front.playWhenReady)
        networkIs(nothing)
        pass(5, sounding = false)
        assertWaiting()
        accountAnswers = true
        networkIs(mobile)
        pass(20, sounding = false)
        assertSame(handoverDiagnostics(), local, front)
        assertEquals(listOf("load 1 true 70000"), handback)
    }

    /** The other half: whoever pauses from a PC pauses music that sounds, and it stays paused whatever the network does. */
    @Test fun aPauseFromAnotherDeviceIsNeverTakenBack() = leavingHome(setOf(1)) {
        pass(5, sounding = true)
        saysPlaying(1, 65_000, "paused")
        pass(5, sounding = false)
        assertFalse(front.playWhenReady)
        networkIs(nothing)
        pass(5, sounding = false)
        networkIs(mobile)
        pass(60, sounding = false)
        assertFalse(front.playWhenReady)
        assertFalse(local.isLocalPlaybackRequested)
        assertNull(NetworkWait.missing.value)
        assertTrue("$handback", handback.none { "true" in it })
    }

    /** 5. Wi-Fi to mobile data: the song ends in its quality, the next one is librespot's while Soloist starts again. */
    @Test fun leavingTheWifiTheQualityChangesBetweenTwoSongs() = qualityBetweenTwoSongs(wifi, mobile,
        dev.lelonio.square.playback.soloist.SoloistQuality.VERY_HIGH)

    /** 5. And back. */
    @Test fun findingTheWifiTheQualityChangesBetweenTwoSongs() = qualityBetweenTwoSongs(mobile, wifi,
        dev.lelonio.square.playback.soloist.SoloistQuality.LOSSLESS)

    private fun qualityBetweenTwoSongs(from: DownloadNetwork, to: DownloadNetwork,
                                       quality: dev.lelonio.square.playback.soloist.SoloistQuality) = leavingHome(from = from) {
        networkIs(to)
        pass(20, sounding = true)
        assertTrue("the quality changed halfway through a song", front is SoloistPlayer)
        assertEquals(1, phone.processes.size)
        confirmTrack(tracks[2].uri)
        assertSame(handoverDiagnostics(), local, front)
        assertEquals("load 2 true 0", handback.last())
        phone.engine.onReleasedFront() // what the link does when SoloistFront says so
        phone.signIn(2)
        assertEquals(quality, phone.engine.status.value.quality)
        assertEquals(2, phone.processes.size)
        refresh()
        local.onEvent("playing", tracks[2].uri, 1_000L)
        pass(5, sounding = false)
        assertSame("the quality changed halfway through a song", local, front)
        assertNull(requests.poll(200, TimeUnit.MILLISECONDS))
        // Ready only now, well into yet another song: that one ends where it is as well.
        ReflectionHelpers.getField<MutableStateFlow<Boolean>>(link, "_playsNow").value = false
        local.onEvent("playing", tracks[1].uri, 0L)
        main.idle()
        local.onEvent("position", tracks[1].uri, 30_000L)
        refresh()
        pass(3, sounding = false)
        assertNull(requests.poll(200, TimeUnit.MILLISECONDS))
        local.onEvent("playing", tracks[0].uri, 0L)
        main.idle()
        assertEquals(tracks[0].uri, requests.poll(5, TimeUnit.SECONDS)?.let { it.uris[it.index] })
    }

    /** A-8: on repeat the song never changes, and its next round is Soloist's again all the same. */
    @Test fun aSongOnRepeatGoesBackToSoloistWithItsNextRound() = leavingHome(setOf(1)) {
        bindCallbacks()
        sessionPlayer.repeatMode = Player.REPEAT_MODE_ONE
        main.idle()
        networkIs(nothing)
        saysPlaying(1, 81_000)
        pass(3, sounding = false)
        assertSame(handoverDiagnostics(), local, front)
        assertEquals(Player.REPEAT_MODE_ONE, local.repeatMode)
        local.onEvent("playing", tracks[1].uri, 81_000L)
        main.idle()
        networkIs(wifi)
        pass(5, sounding = false)
        assertSame("not halfway through a round", local, front)
        assertNull(requests.poll(200, TimeUnit.MILLISECONDS))
        local.onEvent("end_of_track", tracks[1].uri, 0L)
        local.onEvent("playing", tracks[1].uri, 0L)
        main.idle()
        assertEquals(tracks[1].uri, requests.poll(5, TimeUnit.SECONDS)?.let { it.uris[it.index] })
    }

    /** A2-1: with no network, whatever stops the music for a moment, Soloist is asked for what it has in memory. */
    @Test fun pauseAndPlayInTheGapTakeUpTheMusicInMemory() = takenUpFromMemory {
        sessionPlayer.pause()
        main.idle()
        soloistSays("paused")
        phone.sent.clear()
        sessionPlayer.play()
    }

    @Test fun playPressedTwiceInTheGapTakesUpTheMusicInMemory() = takenUpFromMemory {
        sessionPlayer.pause()
        main.idle()
        soloistSays("paused")
        phone.sent.clear()
        sessionPlayer.play()
        main.idle()
        sessionPlayer.play()
    }

    @Test fun aShortCallInTheGapGivesBackTheMusicInMemory() = takenUpFromMemory {
        val listener = focusListener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        main.idle()
        soloistSays("paused")
        phone.sent.clear()
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
    }

    /** And when Soloist takes the loss of the network for a sign-out: it is paused, and played again, all the same. */
    @Test fun theMusicInMemoryIsTakenUpThoughSoloistSaysItIsOut() = takenUpFromMemory {
        phone.says("""{"type":"auth_state","logged_in":false,"is_active":true}""")
        phone.sent.clear()
        sessionPlayer.pause()
        main.idle()
        pumpUntil { dev.lelonio.square.playback.soloist.SoloistMessages.pause() in phone.sent }
        soloistSays("paused")
        phone.sent.clear()
        sessionPlayer.play()
    }

    private fun takenUpFromMemory(interrupt: () -> Unit) = leavingHome {
        soloistSays("playing")
        networkIs(nothing)
        pass(5, sounding = true)
        interrupt()
        main.idle()
        pumpUntil {
            soloistSays("paused")
            dev.lelonio.square.playback.soloist.SoloistMessages.play() in phone.sent
        }
        pumpUntil {
            soloistSays("playing")
            front.isPlaying
        }
        pass(10, sounding = true)
        assertTrue(front is SoloistPlayer && front.isPlaying)
        assertNull(NetworkWait.missing.value)
        assertEquals(emptyList<String>(), handback)
        assertNull("no Play goes through the account", requests.poll(100, TimeUnit.MILLISECONDS))
    }

    /** A2-1, the other half: with nothing in memory a Play is the wait, a moment later. */
    @Test fun playInTheGapWithNothingInMemoryWaits() = leavingHome {
        networkIs(nothing)
        saysPlaying(1, 70_000)
        saysPlaying(1, 70_000, "paused")
        pass(5, sounding = false)
        sessionPlayer.pause()
        main.idle()
        pass(5, sounding = false)
        repeat(2) {
            sessionPlayer.play()
            pass(5, sounding = false)
            assertWaiting()
        }
        assertEquals("the artist is still there", "Artist", front.mediaMetadata.subtitle?.toString())
        networkIs(mobile)
        pass(20, sounding = false)
        assertSame(handoverDiagnostics(), local, front)
        assertEquals("load 1 true 70000", handback.last())
    }

    /** A2-2: the next song is awaited, and Soloist starts it by itself before the account has answered. */
    @Test fun aSoloistThatGoesOnByItselfAfterTheEndIsFollowed() = goesOnByItself {
        saysPlaying(2, 0)
        tracks[2].uri
    }

    /** The same when it had some of the song before, and goes on from there. On the same network: with another
     * quality to change to, a song that changes is given to librespot, as always. */
    @Test fun aSoloistThatGoesBackToTheSongBeforeIsFollowedToo() = goesOnByItself(back = wifi) {
        saysPlaying(1, 199_950)
        assertEquals("its end, said again", tracks[2].uri, front.currentMediaItem!!.mediaId)
        saysPlaying(1, 120_000)
        tracks[1].uri
    }

    private fun goesOnByItself(back: DownloadNetwork = mobile, goOn: () -> String) = leavingHome {
        networkIs(nothing)
        saysPlaying(1, 199_900)
        pass(5, sounding = false)
        assertEquals(tracks[2].uri, front.currentMediaItem!!.mediaId)
        saysPlaying(1, 200_000, "paused")
        saysPlaying(1, 200_000, "idle")
        assertWaiting()
        accountAnswers = false
        networkIs(back)
        val playing = goOn()
        pass(5, sounding = true)
        assertEquals(playing, front.currentMediaItem!!.mediaId)
        assertTrue("it sounds, and the screen stands still", front.isPlaying)
        assertNull(NetworkWait.missing.value)
        accountAnswers = true
        pass(3, sounding = false)
        assertNull("the song starts over", requests.poll(200, TimeUnit.MILLISECONDS))
        // And from here on it is followed as ever.
        saysPlaying(0, 1_000)
        assertEquals(tracks[0].uri, front.currentMediaItem!!.mediaId)
    }

    /** A2-2: paused here while the next song was awaited. Soloist is told, and only another device starts it again. */
    @Test fun aPauseWhileTheNextSongIsAwaitedIsSoloistsToo() = leavingHome {
        networkIs(nothing)
        saysPlaying(1, 199_900)
        pass(5, sounding = false)
        phone.sent.clear()
        sessionPlayer.pause()
        main.idle()
        pumpUntil { dev.lelonio.square.playback.soloist.SoloistMessages.pause() in phone.sent }
        saysPlaying(2, 0) // on its way already
        assertFalse(front.playWhenReady)
        saysPlaying(2, 500, "paused")
        networkIs(mobile)
        pass(20, sounding = false)
        assertFalse(front.playWhenReady)
        assertNull(requests.poll(100, TimeUnit.MILLISECONDS))
        // A PC presses Play on this phone.
        saysPlaying(2, 500)
        assertTrue(front.playWhenReady)
        assertEquals(tracks[2].uri, front.currentMediaItem!!.mediaId)
    }

    /** A2-3: a network that brings nothing is said, and has the same end. The song says then why it stands there. */
    @Test fun aNetworkThatBringsNothingIsSaidAndHasItsEnd() = leavingHome {
        pass(3, sounding = true)
        accountAnswers = false
        saysPlaying(1, 64_000, "buffering")
        pass(30, sounding = false)
        assertEquals(NetworkWait.Missing.SONG, NetworkWait.missing.value)
        assertTrue("$shownTitle", shownTitle!!.startsWith(theLine(dev.lelonio.square.R.string.rete_brano_riprovo)))
        assertEquals("the artist is still there", "Artist", front.mediaMetadata.subtitle?.toString())
        main.idleFor(Duration.ofMinutes(13))
        assertEquals(NetworkWait.Missing.SONG, NetworkWait.missing.value)
        main.idleFor(Duration.ofMinutes(2))
        assertFalse(front.playWhenReady)
        assertNull(NetworkWait.missing.value)
        assertTrue("$shownTitle", shownTitle!!.startsWith(theLine(dev.lelonio.square.R.string.rete_brano_non_caricato)))
        accountAnswers = true
        pass(30, sounding = false)
        assertFalse(front.playWhenReady)
        assertTrue("$handback", handback.none { "true" in it })
        sessionPlayer.play()
        pass(1, sounding = false)
        assertFalse("$shownTitle", shownTitle.orEmpty().startsWith(theLine(dev.lelonio.square.R.string.rete_brano_non_caricato)))
    }

    /** A2-4: as [aStopOfItsOwnOnADeadWifiIsNoPause], with Soloist's other word. */
    @Test fun anIdleOfItsOwnOnADeadWifiIsNoStop() = leavingHome {
        pass(5, sounding = true)
        accountAnswers = false
        saysPlaying(1, 70_000, "buffering")
        pass(2, sounding = false)
        saysPlaying(1, 70_000, "idle")
        pass(3, sounding = false)
        assertTrue(front.playWhenReady)
        accountAnswers = true
        pass(20, sounding = false)
        assertSame(handoverDiagnostics(), local, front)
        assertEquals("load 1 true 70000", handback.last())
    }

    /** Found by the sequences (22/12): the network is away for a moment, between two looks at it, and Soloist stops. */
    @Test fun aNetworkAwayForAMomentIsNotAPauseFromAPc() = leavingHome {
        pass(5, sounding = true)
        saysPlaying(1, 70_000, "buffering")
        // As Android tells it, and gone again before the service looks by itself.
        networkHere = false
        theServiceIsTold()
        networkHere = true
        theServiceIsTold()
        pass(2, sounding = false)
        saysPlaying(1, 70_000, "paused")
        pass(20, sounding = false)
        assertSame(handoverDiagnostics(), local, front)
        assertEquals("load 1 true 70000", handback.last())
    }

    /** But one of long ago, with librespot in front, says nothing of a pause pressed on a PC now (E-7, 22/12). */
    @Test fun aNetworkAwayBeforeSoloistCameDoesNotUndoAPause() {
        networkHere = false
        theServiceIsTold()
        networkHere = true
        theServiceIsTold()
        leavingHome {
            // Its next song is loading, and nothing has been heard of it since Soloist came.
            saysPlaying(1, 60_000, "buffering")
            pass(1, sounding = false)
            saysPlaying(1, 60_000, "paused")
            pass(20, sounding = false)
            assertFalse("the pause is undone: $handback", front.playWhenReady)
            assertTrue("$handback", handback.none { "true" in it })
            assertNull(requests.poll())
        }
    }

    /** And one at the end of the song goes on with the next. */
    @Test fun anIdleAtTheEndOnADeadWifiGoesOnWithTheNextSong() = leavingHome {
        pass(5, sounding = true)
        accountAnswers = false
        saysPlaying(1, 199_500)
        pass(1, sounding = false)
        saysPlaying(1, 199_900, "idle")
        pass(3, sounding = false)
        assertTrue(front.playWhenReady)
        accountAnswers = true
        pass(3, sounding = false)
        val request = checkNotNull(requests.poll(5, TimeUnit.SECONDS), ::handoverDiagnostics)
        assertEquals(tracks[2].uri, request.uris[request.index])
        assertEquals(0L, request.positionMs)
    }

    /** A2-6: a pause pressed on a PC while a song was loading. The account answers at once: it is somebody's. */
    @Test fun aPauseFromAPcWhileASongLoadsIsAPause() = leavingHome(setOf(1)) {
        pass(5, sounding = true)
        saysPlaying(1, 65_000, "buffering")
        pass(1, sounding = false)
        saysPlaying(1, 65_000, "paused")
        pass(10, sounding = false)
        assertTrue(handoverDiagnostics(), front is SoloistPlayer)
        assertFalse(front.playWhenReady)
        networkIs(nothing)
        pass(5, sounding = false)
        networkIs(mobile)
        pass(30, sounding = false)
        assertFalse(front.playWhenReady)
        assertNull(NetworkWait.missing.value)
        assertTrue("$handback", handback.none { "true" in it })
        assertNull(requests.poll(100, TimeUnit.MILLISECONDS))
    }

    /** A2-6: and played again from there, it is followed. */
    @Test fun aSongPausedFromAPcWhileItLoadedIsPlayedFromThereToo() = leavingHome {
        pass(5, sounding = true)
        saysPlaying(1, 65_000, "buffering")
        pass(1, sounding = false)
        saysPlaying(1, 65_000, "paused")
        pass(5, sounding = false)
        assertFalse(front.playWhenReady)
        saysPlaying(1, 65_000)
        assertTrue(front.playWhenReady)
        pass(5, sounding = true)
        assertTrue(front is SoloistPlayer && front.isPlaying)
    }

    /** And a Play pressed here before the account has answered is after that pause. */
    @Test fun aPlayPressedHereRightAfterThePcsPauseStands() = leavingHome {
        pass(5, sounding = true)
        accountTakesMs = 1_000
        saysPlaying(1, 65_000, "buffering")
        pass(1, sounding = false)
        saysPlaying(1, 65_000, "paused")
        sessionPlayer.play()
        main.idle()
        saysPlaying(1, 65_000)
        pass(5, sounding = true)
        assertTrue(front.isPlaying)
    }

    /** The other half: an account that takes its time is a network that hardly works, and nobody has paused. */
    @Test fun aStopTheAccountIsSlowToAnswerForIsTheGap() = leavingHome {
        pass(5, sounding = true)
        accountTakesMs = 4_000
        saysPlaying(1, 65_000, "buffering")
        pass(1, sounding = false)
        saysPlaying(1, 65_000, "paused")
        pass(30, sounding = false)
        assertSame(handoverDiagnostics(), local, front)
        assertEquals("load 1 true 65000", handback.last())
    }

    /** And so is one with the network gone since the last music, however soon the account answers. */
    @Test fun aStopAfterTheNetworkWasAwayIsTheGap() = leavingHome {
        pass(5, sounding = true)
        networkIs(nothing)
        saysPlaying(1, 70_000, "buffering")
        pass(3, sounding = false)
        networkIs(mobile)
        saysPlaying(1, 70_000, "paused")
        pass(20, sounding = false)
        assertSame(handoverDiagnostics(), local, front)
        assertEquals("load 1 true 70000", handback.last())
    }

    /** D-1: out of the house on a Wi-Fi that brings nothing, and on to mobile data with Android never saying «none».
     * The account answers at once from there: it is the gap all the same. */
    @Test fun aStopRightAfterTheMoveToMobileIsTheGap() = straightToMobile("paused", 3)
    @Test fun anIdleRightAfterTheMoveToMobileIsTheGap() = straightToMobile("idle", 3)

    /** D-1: and so is a stop after a silence nobody would have waited through, on the same network too. */
    @Test fun aStopAfterALongSilenceIsTheGap() = straightToMobile("paused", 9, to = wifi)

    private fun straightToMobile(word: String, silence: Int, to: DownloadNetwork = mobile) = leavingHome {
        pass(5, sounding = true)
        accountAnswers = false
        saysPlaying(1, 70_000, "buffering")
        pass(silence, sounding = false)
        networkIs(to)
        accountAnswers = true
        accountTakesMs = 1_200
        saysPlaying(1, 70_000, word)
        pass(20, sounding = false)
        assertSame(handoverDiagnostics(), local, front)
        assertEquals("load 1 true 70000", handback.last())
    }

    /** D-2: music in memory, a call, the network back during it, and Soloist lets the song go. After the call it plays. */
    @Test fun aCallOverMusicInMemoryGivesTheSongBack() = leavingHome {
        soloistSays("playing")
        networkIs(nothing)
        pass(5, sounding = true)
        val listener = focusListener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        main.idle()
        soloistSays("paused", at = 65_000)
        networkIs(mobile)
        soloistSays("idle", at = 65_000)
        pass(10, sounding = false)
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        pumpUntil {
            main.idleFor(Duration.ofMillis(20))
            soloistSays("idle", at = 65_000)
            requests.isNotEmpty()
        }
        assertEquals(tracks[1].uri, requests.poll()!!.let { it.uris[it.index] })
    }

    /** D-3: the network is back, and Soloist, signed out with it, takes some seconds to sign in. Its music goes on. */
    @Test fun theNetworkDoesNotCutTheMusicItWasWaitedFor() = leavingHome {
        soloistSays("playing")
        networkIs(nothing)
        phone.says("""{"type":"auth_state","logged_in":false,"is_active":true}""")
        pass(5, sounding = true)
        networkIs(mobile)
        fun seconds(count: Int) = repeat(count) {
            pass(1, sounding = true)
            phone.scope.testScheduler.advanceTimeBy(1_000)
            phone.scope.runCurrent()
        }
        seconds(12)
        assertTrue(handoverDiagnostics(), front is SoloistPlayer && front.isPlaying)
        assertTrue(phone.engine.mayBeHeard())
        assertEquals("started over with music in its memory", 1, phone.processes.size)
        phone.says("""{"type":"auth_state","logged_in":true,"is_active":true}""")
        refresh()
        seconds(20)
        assertTrue(front is SoloistPlayer && front.isPlaying)
        assertEquals(1, phone.processes.size)
        assertEquals(emptyList<String>(), handback)
    }

    /** D-5: with no network, Play and at once Next: the Play is for the next song, from its copy or as a wait. */
    @Test fun nextRightAfterPlayInTheGapKeepsThePlay() = playThenNext(setOf(2)) {
        assertSame(handoverDiagnostics(), local, front)
        assertEquals("load 2 true 0", handback.last())
        assertTrue(local.isLocalPlaybackRequested)
    }
    @Test fun nextRightAfterPlayInTheGapIsStillWaitedFor() = playThenNext(emptySet()) {
        assertTrue("the wish for music was lost", front.playWhenReady)
        assertEquals(tracks[2].uri, front.currentMediaItem!!.mediaId)
    }

    /** The same after a call, with Soloist slow to answer (sequence 11313): the music that was playing goes on, from the
     * next song. Not if a PC has taken it meanwhile. */
    @Test fun nextRightAfterACallKeepsTheMusic() = callThenNext { request ->
        assertFalse("the next song stands there paused", request.paused)
        assertTrue(front.playWhenReady)
    }
    @Test fun nextRightAfterACallLeavesAPcItsMusic() = callThenNext(pc = true) { request ->
        assertTrue(request.paused)
        assertFalse(front.playWhenReady)
    }

    /** Found by the sequences (22/12): Soloist starts over during a call, and has no song after it. */
    private fun soloistStartsOverInACall(then: (AudioManager.OnAudioFocusChangeListener) -> Unit) = leavingHome {
        soloistSays("playing")
        pass(3, sounding = true)
        val listener = focusListener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        main.idle()
        soloistSays("paused", at = 63_000)
        // On a Wi-Fi left behind it is out, and Android does not know.
        phone.says("""{"type":"auth_state","logged_in":false,"is_active":true}""")
        pass(1, sounding = false)
        assertEquals("it does not start over", 2, phone.processes.size)
        phone.signIn(2)
        phone.says("""{"type":"playback_state","status":"idle","is_active":true}""")
        pass(5, sounding = false)
        handback.clear()
        requests.clear()
        then(listener)
    }

    @Test fun theMusicComesBackAfterACallInWhichSoloistStartedOver() = soloistStartsOverInACall { listener ->
        assertFalse(front.playWhenReady)
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertItPlaysAgain()
    }

    private fun assertItPlaysAgain() {
        pass(15, sounding = false)
        assertTrue("$handback", front.playWhenReady)
        pumpUntil { requests.isNotEmpty() || handback.isNotEmpty() } // it leaves from a thread of its own
        val request = requests.poll()
        assertTrue("$request $handback", request?.let { it.uris[it.index] == tracks[1].uri && it.positionMs in 60_000L..66_000L } == true ||
            handback.any { it.startsWith("load 1 true 6") })
    }

    /** It started over in a pause, and is not in yet when Play is pressed: that Play is not lost with the song. */
    private fun playOnASoloistThatStartedOver(call: Boolean) = leavingHome {
        soloistSays("playing")
        pass(3, sounding = true)
        sessionPlayer.pause()
        main.idle()
        soloistSays("paused", at = 63_000)
        phone.says("""{"type":"auth_state","logged_in":false,"is_active":true}""")
        pass(1, sounding = false)
        assertEquals("it does not start over", 2, phone.processes.size)
        handback.clear()
        requests.clear()
        sessionPlayer.play()
        pass(2, sounding = false)
        val listener = focusListener
        if (call) listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        pass(2, sounding = false)
        if (call) listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        phone.signIn(2)
        phone.says("""{"type":"playback_state","status":"idle","is_active":true}""")
        assertItPlaysAgain()
    }

    @Test fun aPlayOnASoloistThatStartedOverIsNotLost() = playOnASoloistThatStartedOver(call = false)

    @Test fun norWithACallRightAfterIt() = playOnASoloistThatStartedOver(call = true)

    /** Whoever took it meanwhile keeps it, and a pause during the call is a pause. */
    @Test fun norDoesItTakeItFromAPc() = soloistStartsOverInACall { listener ->
        pcIsNamed(playing = true)
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        pass(20, sounding = false)
        assertNull(requests.poll())
        assertTrue("$handback", handback.none { "true" in it })
    }

    @Test fun norAfterAPauseDuringTheCall() = soloistStartsOverInACall { listener ->
        sessionPlayer.pause()
        main.idle()
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        pass(20, sounding = false)
        assertFalse(front.playWhenReady)
        assertNull(requests.poll())
        assertTrue("$handback", handback.none { "true" in it })
    }

    /** Nor what a PC has played on it meanwhile, and paused: that is the PC's affair (E-6, 22/12). */
    @Test fun norWhatAPcPlaysAndPausesDuringTheCall() = soloistStartsOverInACall { listener ->
        saysPlaying(2, 1_000)
        pass(2, sounding = false)
        saysPlaying(2, 3_000, "paused")
        pass(2, sounding = false)
        requests.clear()
        handback.clear()
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        pass(20, sounding = false)
        assertNull(requests.poll())
        assertTrue("$handback", handback.none { "true" in it })
        assertFalse(front.playWhenReady)
    }

    /** It has a song again, a PC's: the start is over and done with, and a list taken away later is taken away. */
    @Test fun aListTakenAwayLongAfterASoloistStartedOverIsGone() = leavingHome {
        soloistSays("playing")
        pass(3, sounding = true)
        sessionPlayer.pause()
        main.idle()
        soloistSays("paused", at = 63_000)
        phone.says("""{"type":"auth_state","logged_in":false,"is_active":true}""")
        pass(1, sounding = false)
        assertEquals("it does not start over", 2, phone.processes.size)
        phone.signIn(2)
        saysPlaying(2, 1_000)
        pass(5, sounding = true)
        assertTrue(front.isPlaying)
        val listener = focusListener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        main.idle()
        saysPlaying(2, 6_000, "paused")
        phone.says("""{"type":"playback_state","status":"idle","is_active":true}""")
        pass(2, sounding = false)
        requests.clear()
        handback.clear()
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        pass(20, sounding = false)
        assertNull(requests.poll())
        assertTrue("$handback", handback.none { "true" in it })
        assertFalse(front.playWhenReady)
    }

    private fun callThenNext(pc: Boolean = false, then: (SoloistPlayRequest) -> Unit) = leavingHome {
        soloistSays("playing")
        pass(3, sounding = true)
        val listener = focusListener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        main.idle()
        soloistSays("paused")
        if (pc) pcIsNamed(playing = true)
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        sessionPlayer.seekToNextMediaItem()
        main.idle()
        val request = checkNotNull(requests.poll(5, TimeUnit.SECONDS), ::handoverDiagnostics)
        assertEquals(tracks[2].uri, request.uris[request.index])
        then(request)
    }

    private fun playThenNext(copies: Set<Int>, then: () -> Unit) = leavingHome(copies) {
        soloistSays("playing")
        pass(3, sounding = true)
        networkIs(nothing)
        sessionPlayer.pause()
        main.idle()
        soloistSays("paused")
        pass(2, sounding = false)
        sessionPlayer.play()
        main.idleFor(Duration.ofMillis(700))
        inOrder()
        sessionPlayer.seekToNextMediaItem()
        main.idle()
        pass(4, sounding = false)
        then()
    }

    /** D-6: the account still names a PC that was paused. A Play pressed here is not for the PC, with Soloist either. */
    @Test fun aPausedPcDoesNotKeepTheMusicFromSoloist() = leavingHome {
        soloistSays("playing")
        pass(3, sounding = true)
        sessionPlayer.pause()
        main.idle()
        soloistSays("paused")
        pcIsNamed(playing = false)
        phone.sent.clear()
        sessionPlayer.play()
        pumpUntil {
            soloistSays("paused")
            dev.lelonio.square.playback.soloist.SoloistMessages.play() in phone.sent
        }
        assertTrue(front.playWhenReady)
    }

    /** D-6: nor does it keep the phone silent at the end of a gap, whoever plays the song then. */
    @Test fun aPausedPcDoesNotEndTheWait() = waitWithAPc(playing = false) {
        assertSame(handoverDiagnostics(), local, front)
        assertEquals("load 1 true 70000", handback.last())
    }

    /** The other half: one that plays keeps its music. */
    @Test fun aPlayingPcEndsTheWait() = waitWithAPc(playing = true) {
        assertTrue("$handback", handback.none { "true" in it })
        assertFalse(local.isLocalPlaybackRequested)
    }

    private fun waitWithAPc(playing: Boolean, then: () -> Unit) = leavingHome {
        pass(5, sounding = true)
        networkIs(nothing)
        saysPlaying(1, 70_000)
        saysPlaying(1, 70_000, "paused")
        pass(10, sounding = false)
        pcIsNamed(playing)
        networkIs(mobile)
        pass(25, sounding = false)
        then()
    }

    private fun pcIsNamed(playing: Boolean) {
        activeDevice = "pc"
        connectOwner = "pc"
        ownerPlays = playing
    }

    /** D-8: Next twice, unanswered, in a list a PC has sent: the copy of the second song, as with a list of the app's. */
    @Test fun twoStepsInAPcsListAreTwo() = leavingHome {
        ReflectionHelpers.setField(link, "isDownloaded", { _: String -> true })
        pcsList(1)
        pass(3, sounding = true)
        pcsList(1)
        phone.sent.clear()
        repeat(2) {
            sessionPlayer.seekToNextMediaItem()
            main.idleFor(Duration.ofMillis(300))
        }
        pass(6, sounding = false)
        assertSame(handoverDiagnostics(), local, front)
        assertEquals(playlist[3].uri, front.currentMediaItem!!.mediaId)
        assertTrue("$handback", handback.last().endsWith("true 0"))
    }

    private val playlist = (0..5).map { CatalogTrack("spotify:track:n$it", "n$it", "Artist") }

    /** Soloist plays a playlist picked on a PC, and is at row [now]. */
    private fun pcsList(now: Int) {
        fun item(i: Int) = """{"uri":"${playlist[i].uri}","decorations":{"identity":{"name":"n$i"},"playback":{"duration_ms":200000}}}"""
        fun rows(rows: Iterable<Int>) = rows.joinToString(",") { """{"uid":"u$it","source":"context","item":${item(it)}}""" }
        phone.says("""{"type":"queue_changed","previous":[${rows((0 until now).reversed())}],"upcoming":[${rows(now + 1..5)}]}""")
        phone.says("""{"type":"playback_state","status":"playing","item":${item(now)},"context":{"uri":"spotify:playlist:pc"},""" +
            """"position":{"position_ms":9000,"timestamp_ms":${System.currentTimeMillis()},"speed":1}}""")
        main.idle()
    }

    /** A2-7: the network comes back during the call, and Soloist has let the song go. After the call it plays. */
    @Test fun aNetworkBackDuringTheCallGivesTheSongBackAfterIt() = leavingHome {
        networkIs(nothing)
        soloistSays("buffering", at = 70_000)
        pass(3, sounding = false)
        assertWaiting()
        val listener = focusListener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        main.idle()
        networkIs(mobile)
        soloistSays("idle", at = 70_000)
        pass(10, sounding = false)
        assertFalse(front.playWhenReady)
        assertNull(requests.poll(100, TimeUnit.MILLISECONDS))
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        main.idle()
        pumpUntil {
            main.idleFor(Duration.ofMillis(20))
            soloistSays("idle", at = 70_000)
            requests.isNotEmpty()
        }
        val request = requests.poll()!!
        assertEquals(tracks[1].uri, request.uris[request.index])
        assertEquals(70_000L, request.positionMs)
    }

    /** A2-10: four seconds before its end a song is not over: it waits, and is heard to the end. */
    @Test fun aSongSecondsFromItsEndIsNotLeftForTheNext() = leavingHome {
        networkIs(nothing)
        saysPlaying(1, 196_000)
        pass(5, sounding = false)
        assertWaiting()
        assertEquals(tracks[1].uri, front.currentMediaItem!!.mediaId)
    }

    /** A2-11: a call in the middle of the wait does not begin it anew. */
    @Test fun aCallDoesNotBeginTheWaitAnew() = leavingHome {
        networkIs(nothing)
        saysPlaying(1, 70_000)
        saysPlaying(1, 70_000, "paused")
        pass(30, sounding = false)
        assertWaiting()
        main.idleFor(Duration.ofMinutes(9))
        val listener = focusListener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        main.idleFor(Duration.ofMinutes(3))
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        main.idleFor(Duration.ofMinutes(2))
        assertWaiting()
        main.idleFor(Duration.ofMinutes(1))
        assertSoloistStaysSilent()
    }

    /** And one that outlasts the wait is followed by no music, with the network away or back meanwhile. */
    @Test fun aCallThatOutlastsTheWaitDoesNotStartSoloist() = leavingHome { callThatOutlastsTheWait(back = false) }

    @Test fun norWithTheNetworkBackDuringTheCall() = leavingHome { callThatOutlastsTheWait(back = true) }

    private fun callThatOutlastsTheWait(back: Boolean) {
        networkIs(nothing)
        saysPlaying(1, 70_000)
        saysPlaying(1, 70_000, "paused")
        pass(30, sounding = false)
        assertWaiting()
        main.idleFor(Duration.ofMinutes(5))
        val listener = focusListener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        main.idleFor(Duration.ofMinutes(2))
        if (back) networkIs(mobile)
        main.idleFor(Duration.ofMinutes(10))
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        main.idleFor(Duration.ofSeconds(2))
        assertSoloistStaysSilent(if (back) dev.lelonio.square.R.string.rete_brano_non_caricato
            else dev.lelonio.square.R.string.rete_non_tornata)
    }

    /** A2-13: Next on a slow network, and Soloist says nothing of the new song: its copy plays, not the one left. */
    @Test fun aStepSoloistDoesNotAnswerGoesOnWithTheCopyOfTheSongAskedFor() = leavingHome(setOf(1, 2)) {
        pass(3, sounding = true)
        inOrder()
        phone.sent.clear()
        sessionPlayer.seekToNextMediaItem()
        main.idle()
        pumpUntil { dev.lelonio.square.playback.soloist.SoloistMessages.skipNext() in phone.sent }
        pass(5, sounding = false)
        assertSame(handoverDiagnostics(), local, front)
        assertEquals(listOf("load 2 true 0"), handback.takeLast(1))
    }

    /** The other half: the music goes on, so Soloist did not take the step. Later it is its own song that is missing. */
    @Test fun aStepLongForgottenIsNotTheSongAwaited() = leavingHome(setOf(1, 2)) {
        pass(3, sounding = true)
        inOrder()
        sessionPlayer.seekToNextMediaItem()
        main.idle()
        pass(8, sounding = true)
        saysPlaying(1, 80_000)
        pass(5, sounding = false)
        assertSame(handoverDiagnostics(), local, front)
        assertEquals("load 1 true 80000", handback.last())
    }

    /** What a check of the device's queue finds a few seconds into a playlist: a step can go by a skip. */
    private fun inOrder() {
        ReflectionHelpers.setField(front, "unsettled", false)
        ReflectionHelpers.setField(front, "verified", true)
    }

    /** Next in the gap, to a song that is on the phone: at once. */
    @Test fun nextInTheGapPlaysTheCopy() = leavingHome(setOf(2)) {
        networkIs(nothing)
        pass(5, sounding = true)
        sessionPlayer.seekToNextMediaItem()
        main.idle()
        pass(1, sounding = false)
        assertSame(handoverDiagnostics(), local, front)
        assertEquals("load 2 true 0", handback.last())
        assertTrue(local.isLocalPlaybackRequested)
        assertNull(NetworkWait.missing.value)
    }

    /** Next in the gap, to one that is not: it is that one that waits, and that plays when the network is back. */
    @Test fun nextInTheGapWaitsForTheSongAskedFor() = leavingHome {
        networkIs(nothing)
        pass(5, sounding = true)
        inOrder()
        sessionPlayer.seekToNextMediaItem()
        main.idle()
        pass(5, sounding = false)
        assertWaiting()
        assertEquals(tracks[2].uri, front.currentMediaItem!!.mediaId)
        assertEquals(0L, front.currentPosition)
        networkIs(mobile)
        pass(2, sounding = false)
        val request = checkNotNull(requests.poll(5, TimeUnit.SECONDS), ::handoverDiagnostics)
        assertEquals(tracks[2].uri, request.uris[request.index])
        assertEquals(0L, request.positionMs)
    }

    /** With a network there, a Soloist that goes silent for good does not take the music with it. */
    @Test fun aSoloistGoneSilentGivesTheSongBack() = leavingHome {
        pass(3, sounding = true)
        saysPlaying(1, 64_000, "buffering")
        pass(8, sounding = false)
        assertTrue(front is SoloistPlayer)
        assertNull(NetworkWait.missing.value)
        pass(5, sounding = false)
        assertSame(local, front)
        assertEquals(listOf("load 1 true 64000"), handback)
    }

    // ------------------------------------------------------------------ second part

    /** R-4: the widget is told by whoever plays, not by librespot alone. */
    @Test fun theWidgetFollowsSoloist() {
        val request = startTrial()
        confirmTrack(request.uris[request.index])
        writeAudio()
        assertTrue(front is SoloistPlayer)
        confirmTrack(request.uris[request.index + 1])
        assertEquals(request.uris[request.index + 1], front.currentMediaItem!!.mediaId)
        val drawn = ReflectionHelpers.getField<Any>(dev.lelonio.square.widget.media.NowPlayingWidgetBridge, "last")
        assertEquals(front.currentMediaItem!!.mediaId, ReflectionHelpers.getField<String>(drawn, "mediaId"))
        sessionPlayer.pause()
        main.idle()
        val paused = ReflectionHelpers.getField<Any>(dev.lelonio.square.widget.media.NowPlayingWidgetBridge, "last")
        assertFalse(ReflectionHelpers.getField<Boolean>(paused, "isPlaying"))
    }

    /** What the card on the home screen was told last, by the service itself. */
    private val card: Any get() = ReflectionHelpers.getField(dev.lelonio.square.widget.media.NowPlayingWidgetBridge, "last")
    private fun <T> told(name: String): T = ReflectionHelpers.getField(card, name)
    private fun assertCardAt(what: String, wanted: Long, near: Long = 600) {
        val at = told<Long>("positionMs")
        assertTrue("$what: the card counts from $at, the song is at $wanted", kotlin.math.abs(at - wanted) <= near)
    }

    /** B-4, B-10: a place nobody asked this phone for is news for the card, which counts by itself from the last it was told. */
    @Test fun aPlaceChosenElsewhereReachesTheCard() {
        observeSoloist()
        choose()
        local.play()
        main.idle()
        local.onEvent("playing", tracks[1].uri, 12_345L)
        main.idle()
        assertCardAt("as it starts", 12_345)
        local.onEvent("playing", tracks[1].uri, 90_000L)
        main.idle()
        assertEquals("the player is there", 90_000L, front.currentPosition)
        assertCardAt("moved from a PC", 90_000)
        // «Repeat this song»: it starts over, and nothing else about it changes.
        repeat(2) { round ->
            local.onEvent("playing", tracks[1].uri, 178_000L)
            main.idle()
            assertCardAt("round $round, near its end", 178_000)
            local.onEvent("playing", tracks[1].uri, 200L)
            main.idle()
            assertCardAt("round $round, started over", 200)
        }
        local.onEvent("paused", tracks[1].uri, 12_000L)
        main.idle()
        sessionPlayer.pause()
        main.idle()
        sessionPlayer.seekTo(90_000L)
        main.idle()
        assertFalse(told("isPlaying"))
        assertCardAt("moved while paused", 90_000)
    }

    /** B-4 with Soloist, which says nothing of a new place: Media3 asks where the song is, and was, in one breath. */
    @Test fun aPlaceChosenElsewhereReachesTheCardFromSoloistToo() = leavingHome {
        fun assertCardFollows(what: String, song: LongRange) {
            pass(2, sounding = true)
            val here = front.currentPosition
            val shown = (card as dev.lelonio.square.widget.media.MediaPlaybackSnapshot).at(android.os.SystemClock.elapsedRealtime()).positionMs
            assertTrue("$what: the song is at $here", here in song)
            assertTrue("$what: the card is at $shown, the song at $here", kotlin.math.abs(shown - here) <= 1_500)
        }
        assertCardFollows("as it starts", 60_000L..64_000L)
        saysPlaying(1, 150_000)
        assertCardFollows("moved from a PC", 150_000L..154_000L)
        saysPlaying(1, 190_000)
        assertCardFollows("near its end", 190_000L..194_000L)
        // Past its end and still going: on repeat that is where it has started over, and nobody says so.
        ReflectionHelpers.setField(front, "repeat", "track")
        saysPlaying(1, 200_400)
        assertCardFollows("on repeat, started over", 0L..4_000L)
        sessionPlayer.pause()
        main.idle()
        saysPlaying(1, 30_000, "paused")
        assertCardFollows("paused, and moved from a PC", 30_000L..30_000L)
        assertFalse(told("isPlaying"))
    }

    /** B-4: whoever comes to the front, the card starts from his place, and not from where the last one left it. */
    @Test fun aNewPlayerTellsTheCardItsOwnPlace() {
        choose()
        ReflectionHelpers.callInstanceMethod<Unit>(service, "attachAirPodsPlayer")
        main.idle()
        ReflectionHelpers.callInstanceMethod<Unit>(service, "detachAirPodsPlayer")
        local.seekTo(45_000L)
        main.idle()
        ReflectionHelpers.callInstanceMethod<Unit>(service, "attachAirPodsPlayer")
        main.idle()
        assertCardAt("the same song, further on", 45_000)
    }

    /** B-5: the app is swiped away with the music on, and the music stops: so does the clock on the card. */
    @Test fun closingTheAppStopsTheCard() {
        observeSoloist()
        choose()
        local.play()
        main.idle()
        local.onEvent("playing", tracks[1].uri, 30_000L)
        main.idle()
        assertTrue(told("isPlaying"))
        service.onTaskRemoved(null)
        main.idle()
        assertTrue(shadowOf(service).isStoppedBySelf)
        assertFalse("a card that says it plays, with the app gone", told("isPlaying"))
        assertEquals(0f, told<Float>("playbackSpeed"), 0f)
        assertEquals(tracks[1].uri, told("mediaId"))
        assertCardAt("still, where it was left", 30_000)
    }

    /** L-3: a watch or a car holds the service up after the app has gone, and what is played from there is on the card. */
    @Test fun whatAWatchPlaysWithTheAppClosedIsOnTheCard() {
        observeSoloist()
        choose()
        local.play()
        main.idle()
        local.onEvent("playing", tracks[1].uri, 30_000L)
        main.idle()
        service.onTaskRemoved(null)
        main.idle()
        assertFalse(told("isPlaying"))
        sessionPlayer.play()
        main.idle()
        local.onEvent("playing", tracks[1].uri, 31_000L)
        main.idle()
        assertTrue("the music goes and the card does not", told("isPlaying"))
        assertCardAt("from where it had been left", 31_000)
        local.onEvent("end_of_track", tracks[1].uri, 0L)
        local.onEvent("playing", tracks[2].uri, 0L)
        main.idle()
        assertEquals("the next song", tracks[2].uri, told("mediaId"))
    }

    /** B-5, the other way out: nobody closed the app, and the service comes to its end by itself. */
    @Test fun aServiceThatEndsByItselfStopsTheCard() {
        observeSoloist()
        choose()
        local.play()
        main.idle()
        local.onEvent("playing", tracks[1].uri, 30_000L)
        main.idle()
        assertTrue(told("isPlaying"))
        val session = ReflectionHelpers.getField<MediaLibraryService.MediaLibrarySession>(service, "session")
        // What it leaves to do is to shut down an engine, and there is none in a test: it waits for the account's lock,
        // and is called off there. Left to run it fell in the first test that looked, in another class.
        assertTrue(accountMutex.tryLock())
        try {
            service.onDestroy()
            assertFalse("a card that says it plays, with nobody playing", told("isPlaying"))
            assertEquals(0f, told<Float>("playbackSpeed"), 0f)
            assertCardAt("still, where it was", 30_000)
        } finally {
            ReflectionHelpers.getStaticField<kotlinx.coroutines.Job?>(PlaybackService::class.java, "nativeTeardownWork")?.cancel()
            main.idle()
            accountMutex.unlock()
            session.release()
        }
    }

    /**
     * Five minutes after a wait has ended with nobody looking the service goes too. The card, and an app opened later,
     * still say why the song is not playing.
     */
    @Test fun aServiceThatEndsLeavesHowTheWaitEnded() {
        ReflectionHelpers.callInstanceMethod<Unit>(service, "redrawNotificationWhenItsWordsChange")
        theWaitEnds()
        assertEquals("on the card", NetworkWait.Line.NETWORK_OVER, told("wait"))
        assertTrue(accountMutex.tryLock())
        try {
            service.onDestroy()
            assertEquals("for an app opened later", NetworkWait.Line.NETWORK_OVER, NetworkWait.line.value)
            assertEquals("and on the card", NetworkWait.Line.NETWORK_OVER, told("wait"))
        } finally {
            ReflectionHelpers.getStaticField<kotlinx.coroutines.Job?>(PlaybackService::class.java, "nativeTeardownWork")?.cancel()
            main.idle()
            accountMutex.unlock()
        }
    }

    /** Soloist says it plays and the song stands where it was: the card stands with it, and is not drawn over and over. */
    @Test fun aSongThatDoesNotMoveIsNotDrawnAgainAndAgain() = leavingHome {
        pass(3, sounding = true)
        val drawn = mutableListOf(card)
        repeat(30) { pass(1, sounding = true); if (card !== drawn.last()) drawn += card }
        assertTrue("drawn ${drawn.size} times in half a minute", drawn.size <= 3)
        assertCardAt("where the song stands", front.currentPosition)
        saysPlaying(1, 90_000)
        pass(2, sounding = true)
        assertCardAt("and off again with it", 90_000, near = 1_500)
    }

    /** B-20: nothing in the player changes when a wait begins, turns into another and ends; the card changes all the same. */
    @Test fun theCardHearsOfTheWaitAsItBeginsAndAsItEnds() {
        ReflectionHelpers.callInstanceMethod<Unit>(service, "redrawNotificationWhenItsWordsChange")
        observeSoloist()
        choose()
        local.play()
        main.idle()
        val before = card
        try {
            NetworkWait.set(NetworkWait.Missing.NETWORK)
            main.idle()
            val waiting = card
            assertTrue("the wait began and nobody drew the card again", waiting !== before)
            assertTrue("$waiting", "NETWORK" in waiting.toString())
            NetworkWait.set(NetworkWait.Missing.SONG)
            main.idle()
            assertTrue("$card", "SONG" in card.toString())
        } finally {
            NetworkWait.set(null)
        }
        main.idle()
        assertFalse("$card", "SONG" in card.toString())
    }

    private fun videoInFront(playing: Boolean = true): androidx.media3.exoplayer.ExoPlayer {
        val kind = PlaybackService::class.java.declaredClasses.first { it.simpleName == "PlayerKind" }
            .enumConstants!!.first { it.toString() == "VIDEO" }
        val video = androidx.media3.exoplayer.ExoPlayer.Builder(context).build()
        video.setMediaItem(MediaItem.Builder().setMediaId(local.currentMediaItem!!.mediaId).setUri("file:///video.mpd").build())
        video.playWhenReady = playing
        ReflectionHelpers.setStaticField(PlaybackService::class.java, "activeService", service)
        ReflectionHelpers.setField(service, "parkedSpotify", local)
        ReflectionHelpers.setField(service, "librespot", null)
        ReflectionHelpers.setField(service, "player", video)
        ReflectionHelpers.setField(service, "playerKind", kind)
        return video
    }

    private fun videoRequest(request: dev.lelonio.square.backend.spotify.SpotifyVideoMode.Request) =
        inTheService("playVideoRequest", request)

    private fun inTheService(name: String, vararg arguments: Any?) {
        val method = PlaybackService::class.java.declaredMethods.single { it.name == name }
        method.isAccessible = true
        ReflectionHelpers.getField<CoroutineScope>(service, "scope").launch {
            kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn<Any?> { next -> method.invoke(service, *arguments, next) }
        }
        main.idle()
    }

    /** R-10, the way there: Soloist gives way to the video, and its queue waits behind it. */
    @Test fun fromSoloistToTheVideoAndBack() {
        ReflectionHelpers.setStaticField(PlaybackService::class.java, "activeService", service)
        val request = startTrial()
        confirmTrack(request.uris[request.index])
        writeAudio()
        assertTrue(front is SoloistPlayer)
        val soloist = front
        // A server that never answers: the video is always about to start. One that cannot go on is for the next test.
        val silent = java.net.ServerSocket(0, 5, java.net.InetAddress.getLoopbackAddress())
        val video = MediaItem.Builder().setMediaId(tracks[1].uri).setUri("http://127.0.0.1:${silent.localPort}/video.mpd").build()
        inTheService("showVideoOwned", video, null, 42_000L, false, dev.lelonio.square.data.SpotifyNetworkPolicy.capture(),
            PlaybackService.mediaAccountEpoch, {})
        assertTrue(handoverDiagnostics(), front is androidx.media3.exoplayer.ExoPlayer)
        assertTrue(dev.lelonio.square.backend.spotify.SpotifyVideoMode.enabled.value)
        assertFalse(soloist.playWhenReady)
        assertFalse("two players at once", local.isLocalPlaybackRequested)
        assertEquals(tracks.map { it.uri }, (0 until local.mediaItemCount).map { local.getMediaItemAt(it).mediaId })
        assertEquals(1, local.currentMediaItemIndex)
        assertEquals(42_000L, front.currentPosition)
        requests.clear()
        videoRequest(dev.lelonio.square.backend.spotify.SpotifyVideoMode.Request.Listen(42_000L))
        assertTrue(handoverDiagnostics(), front is SoloistPlayer)
        assertFalse(dev.lelonio.square.backend.spotify.SpotifyVideoMode.enabled.value)
        assertEquals(tracks[1].uri, front.currentMediaItem!!.mediaId)
        assertEquals(42_000L, front.currentPosition)
        silent.close()
    }

    /** A-15: the network goes in the middle of a video. The song goes on from there, and it knows how to wait. */
    @Test fun aVideoThatCannotGoOnGivesTheSongBack() {
        ReflectionHelpers.setStaticField(PlaybackService::class.java, "activeService", service)
        observeSoloist()
        choose()
        local.play()
        main.idle()
        local.onEvent("playing", tracks[1].uri, 1_000L)
        main.idle()
        handback.clear()
        val video = MediaItem.Builder().setMediaId(tracks[1].uri).setUri("file:///missing.mpd").build()
        inTheService("showVideoOwned", video, null, 42_000L, true, dev.lelonio.square.data.SpotifyNetworkPolicy.capture(),
            PlaybackService.mediaAccountEpoch, {})
        pumpUntil {
            main.idleFor(Duration.ofMillis(20)) // the song fades out before the video takes its place
            front === local && org.robolectric.shadows.ShadowLog.getLogsForTag("PlaybackService")
                .any { it.msg.startsWith("the video cannot go on") }
        }
        main.idle()
        assertFalse(dev.lelonio.square.backend.spotify.SpotifyVideoMode.enabled.value)
        assertTrue(local.isLocalPlaybackRequested)
        assertEquals(1, local.currentMediaItemIndex)
        // The clock of the test has gone on by a few steps of the wait above.
        assertTrue("${local.currentPosition}", local.currentPosition in 42_000L..42_200L)
    }

    /** A-5: music sent from the PC to Soloist takes the video's place, and the screens are told so. */
    @Test fun musicSentToSoloistOverAVideoTurnsTheVideoOff() {
        observeSoloist()
        choose()
        local.onEvent("paused", tracks[1].uri, 1_000L)
        videoInFront()
        dev.lelonio.square.backend.spotify.SpotifyVideoMode.setEnabled(true)
        ready()
        setSoloistActive()
        assertTrue(handoverDiagnostics(), front is SoloistPlayer)
        assertFalse(dev.lelonio.square.backend.spotify.SpotifyVideoMode.enabled.value)
    }

    /** R-10: from the video back to Soloist, the same song from where the video was. */
    @Test fun leavingTheVideoGoesBackToSoloistAtTheSamePlace() {
        observeSoloist()
        choose()
        local.onEvent("paused", tracks[1].uri, 1_000L)
        videoInFront()
        ready()
        videoRequest(dev.lelonio.square.backend.spotify.SpotifyVideoMode.Request.Listen(42_000L))
        assertTrue(handoverDiagnostics(), front is SoloistPlayer)
        val request = checkNotNull(requests.poll(5, TimeUnit.SECONDS), ::handoverDiagnostics)
        assertEquals(tracks[1].uri, request.uris[request.index])
        assertEquals(tracks.map { it.uri }, request.uris)
        assertEquals(42_000L, request.positionMs)
        assertFalse(local.isLocalPlaybackRequested)
    }

    @Test fun leavingAPausedVideoStaysPaused() {
        observeSoloist()
        choose()
        local.onEvent("paused", tracks[1].uri, 1_000L)
        videoInFront(playing = false)
        ready()
        videoRequest(dev.lelonio.square.backend.spotify.SpotifyVideoMode.Request.Listen(42_000L))
        assertTrue(front is SoloistPlayer)
        assertFalse(front.playWhenReady)
        assertEquals(42_000L, front.currentPosition)
        assertNull(requests.poll(200, TimeUnit.MILLISECONDS))
    }

    /** R-9: a video that ends is a song that ended. */
    @Test fun theEndOfAVideoIsTheEndOfItsSong() {
        val ended = dev.lelonio.square.backend.spotify.SpotifyVideoMode.Request.Ended()
        fun after() = afterVideo(ended, local, 200_000, playing = true)
        choose()
        assertEquals(AfterVideo(2, 0, true), after())
        local.repeatMode = Player.REPEAT_MODE_ONE
        assertEquals("repeat one plays it again", AfterVideo(1, 0, true), after())
        local.setMediaItems(tracks.map { it.toQueueItem() }, 2, 0L)
        local.repeatMode = Player.REPEAT_MODE_OFF
        assertEquals("after the last song nothing plays", AfterVideo(2, 0, false), after())
        local.repeatMode = Player.REPEAT_MODE_ALL
        assertEquals(AfterVideo(0, 0, true), after())
        val next = dev.lelonio.square.backend.spotify.SpotifyVideoMode.Request.Skip(true)
        local.repeatMode = Player.REPEAT_MODE_ONE
        assertEquals("a skip is a skip on repeat one too", AfterVideo(2, 9_000, true), afterVideo(next, local, 9_000, true))
    }

    @Test fun theLastVideoOfAListEndsInSilence() {
        observeSoloist()
        choose()
        main.idle()
        local.setMediaItems(tracks.map { it.toQueueItem() }, 2, 0L)
        main.idle()
        videoInFront()
        handback.clear()
        videoRequest(dev.lelonio.square.backend.spotify.SpotifyVideoMode.Request.Ended())
        assertSame(local, front)
        assertFalse(local.isLocalPlaybackRequested)
        assertEquals(2, local.currentMediaItemIndex)
        assertTrue("$handback", handback.none { "true" in it })
    }

    /** R-19: back from Smart Shuffle the list is still shuffled, in the order heard. */
    @Test fun smartShuffleHandsOverAShuffledList() {
        choose()
        local.shuffleModeEnabled = true
        val items = tracks.map { it.toQueueItem() }
        val handover = dev.lelonio.square.playback.soloist.SoloistQueue.Handover(items, 1, 5_000L, null)
        ReflectionHelpers.callInstanceMethod<Unit>(service, "saveHandover",
            ReflectionHelpers.ClassParameter.from(dev.lelonio.square.playback.soloist.SoloistQueue.Handover::class.java, handover))
        val saved = store.load()!!
        assertEquals(listOf(0, 1, 2), saved.shuffleOrder)
        assertEquals(1, saved.index)
        assertEquals(tracks.map { it.uri }, saved.tracks.map { it.uri })
    }

    /** R-22: the record and the rating survive a restart and a passage between the players. */
    @Test fun theRecordAndTheRatingAreSavedWithTheSong() {
        val song = CatalogTrack("spotify:track:e", "E", "Artist", album = "Record", albumUri = "spotify:album:r", explicit = true)
        local.setMediaItems(listOf(song.toQueueItem()), 0, 0L)
        ReflectionHelpers.callInstanceMethod<Unit>(service, "savePlayback")
        store.load()!!.tracks.single().let { assertEquals("spotify:album:r" to true, it.albumUri to it.explicit) }
        ReflectionHelpers.callInstanceMethod<Unit>(service, "saveTimeline")
        store.load()!!.tracks.single().let {
            assertEquals("spotify:album:r" to true, it.albumUri to it.explicit)
        }
        val file = song.copy(uri = "local:track:7", albumUri = null, explicit = false)
        val player = fileInFront()
        player.setMediaItem(file.toQueueItem())
        ReflectionHelpers.callInstanceMethod<Unit>(service, "saveTimeline")
        assertEquals("Record", store.load()!!.tracks.single().album)
        player.clearMediaItems()
        ReflectionHelpers.callInstanceMethod<Unit>(service, "restoreTimeline")
        assertEquals("Record", player.currentMediaItem?.mediaMetadata?.albumTitle?.toString())
    }

    /** R-20: a timer in minutes turns Soloist down before it stops it, as it does librespot. */
    @Test fun theSleepTimerFadesSoloist() {
        val request = startTrial()
        confirmTrack(request.uris[request.index])
        writeAudio()
        val soloist = front as SoloistPlayer
        inTheService("fadeOutAndPause")
        main.idleFor(Duration.ofMillis(3_000))
        assertTrue(soloist.playWhenReady)
        assertTrue("${soloist.outputGain}", soloist.outputGain in 0.3f..0.7f)
        main.idleFor(Duration.ofMillis(4_000))
        assertFalse(soloist.playWhenReady)
        assertEquals(1f, soloist.outputGain)
    }

    /**
     * «At the end of the song» on the integrated player with [seconds] of crossfade, six as it comes, the song [left]
     * from its end a second before the test begins. What the engine is told of the crossfade is written down.
     */
    private fun asleepAtTheEnd(left: Long, seconds: Int = 6, repeat: Int = Player.REPEAT_MODE_OFF, test: (List<Int>) -> Unit) {
        val told = java.util.concurrent.CopyOnWriteArrayList<Int>()
        val tell: (Int) -> Unit = { told += it }
        ReflectionHelpers.setField(service, "tellCrossfade", tell)
        ReflectionHelpers.setField(service, "crossfade", dev.lelonio.square.data.CrossfadeStore(context).also { it.set(seconds) })
        bindCallbacks()
        local.setMediaItems(tracks.map { it.copy(durationMs = 180_000).toQueueItem() }, 1, 0L)
        local.repeatMode = repeat
        local.play()
        main.idle()
        local.onEvent("playing", tracks[1].uri, 180_000L - left)
        main.idle()
        pauses = 0
        try {
            inTheService("keepTheCrossfadeWithTheTimer")
            inTheService("followTheEndOfTrackTimer")
            SleepTimer.atEndOfTrack()
            pass(1)
            test(told)
        } finally {
            SleepTimer.cancel()
            pass(1)
        }
    }

    /** The engine went on to the next song six seconds early, and the timer went on with it. */
    @Test fun theEndOfTrackTimerHasTheSongToItselfToTheEnd() = asleepAtTheEnd(left = 6_600) { told ->
        assertEquals("the next song comes in under this one", listOf(0), told)
        assertEquals("it goes down, and is not cut", 0, pauses)
        pass(20)
        assertEquals(1, pauses)
        assertFalse(SleepTimer.atTrackEnd.value)
        assertEquals("the crossfade is not put back", listOf(0, 6_000), told)
    }

    /** And should the song be over before the fade is, however far from its end the clock was: that is the end. */
    @Test fun aSongThatEndsByItselfIsTheEndForTheTimer() = asleepAtTheEnd(left = 6_600) {
        local.onEvent("end_of_track", tracks[1].uri, dev.lelonio.square.nativecore.NativeBridge.END_EARLY)
        local.onEvent("loading", tracks[2].uri, 0L)
        local.onEvent("playing", tracks[2].uri, 0L)
        main.idle()
        assertEquals(2, local.currentMediaItemIndex)
        pass(2)
        assertEquals("the music goes on all night", 1, pauses)
        assertFalse(SleepTimer.atTrackEnd.value)
        assertEquals(1f, local.level.fade)
    }

    /** With no Connect device the player goes on to the next song by a skip of its own, which looked like one by hand. */
    @Test fun aSongThatEndsWithNoConnectDeviceIsTheEndForTheTimer() = asleepAtTheEnd(left = 6_600) {
        noDevice = true
        local.onEvent("end_of_track", tracks[1].uri, 0L)
        main.idle()
        assertEquals("the player goes on by itself", 2, local.currentMediaItemIndex)
        local.onEvent("loading", tracks[2].uri, 0L)
        local.onEvent("playing", tracks[2].uri, 0L)
        pass(2)
        assertEquals("the music goes on all night", 1, pauses)
        assertFalse(SleepTimer.atTrackEnd.value)
    }

    /** Shorter than its name says, and on «repeat one»: only the engine's word tells one round from the next. */
    @Test fun aSongThatStartsOverIsTheEndForTheTimer() = asleepAtTheEnd(left = 2_000, seconds = 0, repeat = Player.REPEAT_MODE_ONE) {
        assertEquals(0, pauses)
        local.onEvent("end_of_track", tracks[1].uri, 0L)
        local.onEvent("loading", tracks[1].uri, 0L)
        local.onEvent("playing", tracks[1].uri, 0L)
        pass(2)
        assertEquals(1, pauses)
        assertFalse(SleepTimer.atTrackEnd.value)
    }

    /** Set and taken back while the engine is still being told: the crossfade stayed at nothing for good. */
    @Test fun aTimerTakenBackAtOnceGivesTheCrossfadeBack() {
        val told = java.util.concurrent.CopyOnWriteArrayList<Int>()
        val asked = CountDownLatch(1)
        val answer = CountDownLatch(1)
        val tell: (Int) -> Unit = { ms -> told += ms; asked.countDown(); check(answer.await(10, TimeUnit.SECONDS)) }
        ReflectionHelpers.setField(service, "tellCrossfade", tell)
        ReflectionHelpers.setField(service, "crossfade", dev.lelonio.square.data.CrossfadeStore(context))
        try {
            inTheService("keepTheCrossfadeWithTheTimer")
            inTheService("followTheEndOfTrackTimer")
            SleepTimer.atEndOfTrack()
            main.idle()
            assertTrue(asked.await(5, TimeUnit.SECONDS))
            SleepTimer.cancel()
            main.idle()
            answer.countDown()
            pass(1)
            assertEquals(listOf(0, 6_000), told)
        } finally {
            answer.countDown()
            SleepTimer.cancel()
            pass(1)
        }
    }

    /** A song left by hand is not the end of anything, there too. */
    @Test fun aSkipInTheLastSecondsTakesTheTimerAlong() = asleepAtTheEnd(left = 6_600) {
        local.seekToNextMediaItem()
        main.idle()
        local.onEvent("loading", tracks[2].uri, 0L)
        local.onEvent("playing", tracks[2].uri, 0L)
        pass(2)
        assertEquals(0, pauses)
        assertTrue(local.isLocalPlaybackRequested)
        assertTrue(SleepTimer.atTrackEnd.value)
    }

    /** R-21: said a crossfade early, the end of the last song is not its end yet. */
    @Test fun theLastSongIsOverOnlyWhenItIsOver() {
        val queue = PlayQueue()
        val player = LibrespotPlayer(context, Looper.getMainLooper(), queue,
            fadeOutThen = { it() }, fadeIn = {},
            loadQueueCommand = { _, _, _, _, _, _, _ -> }, playCommand = {}, pauseCommand = {}, refreshRemoteState = {},
            queueIsAdopted = { false }, nativeQueueSnapshot = { "{}" }, elsewhereCommand = { false },
            elsewhereDevice = { null }, takeOverCommand = {},
        ).also { it.shutdownEngineOnRelease = false }
        try {
            player.setMediaItems(tracks.map { it.toQueueItem() }, 2, 0L)
            player.play()
            main.idle()
            player.onEvent("playing", tracks[2].uri, 50_000L)
            player.onEvent("end_of_track", tracks[2].uri, dev.lelonio.square.nativecore.NativeBridge.END_EARLY)
            main.idle()
            assertTrue(player.isPlaying)
            player.onEvent("end_of_track", tracks[2].uri, 0L)
            main.idle()
            assertEquals(Player.STATE_ENDED, player.playbackState)
            assertFalse(player.playWhenReady)
        } finally { player.release() }
    }

    /** A player with no Connect device: the queue is this side's to move. */
    private fun withoutADevice(test: (LibrespotPlayer, MutableList<String>) -> Unit) {
        val asked = mutableListOf<String>()
        val player = LibrespotPlayer(context, Looper.getMainLooper(), PlayQueue(),
            fadeOutThen = { it() }, fadeIn = {},
            loadQueueCommand = { _, index, play, at, _, _, _ -> asked += "load $index $play $at" },
            playCommand = {}, pauseCommand = {}, refreshRemoteState = {},
            queueIsAdopted = { false }, nativeQueueSnapshot = { "{}" }, elsewhereCommand = { connectOwner != null },
            elsewhereDevice = { connectOwner }, takeOverCommand = {},
            networkPresent = { networkHere }, sessionLost = { sessionLost }, accountAnew = ::account, listenerChose = {},
            elsewherePlays = { ownerPlays },
        ).also { it.shutdownEngineOnRelease = false }
        try {
            player.setMediaItems(tracks.map { it.toQueueItem() }, 0, 0L)
            player.play()
            main.idle()
            player.onEvent("playing", tracks[0].uri, 0L)
            main.idle()
            asked.clear()
            test(player, asked)
        } finally { player.release() }
    }

    /**
     * E-9 (22/12): the song is over, and whether the next may play is being asked of the account, a PC having the
     * music. Paused in that moment, a Play starts it over: the engine has nothing left of it to go on with.
     */
    @Test fun aPauseAtTheEndOfASongLeavesAPlayThatPlays() = withoutADevice { player, asked ->
        connectOwner = "pc"
        accountTakesMs = 1_500
        player.onEvent("end_of_track", tracks[0].uri, 0L)
        main.idleFor(Duration.ofMillis(300))
        player.pause()
        main.idleFor(Duration.ofSeconds(5))
        connectOwner = null
        assertEquals(emptyList<String>(), asked)
        player.play()
        main.idle()
        assertEquals("the button does nothing", listOf("load 0 true 0"), asked)
    }

    /** B-7: the early end and the real one can come close together. They are one song ended, not two. */
    @Test fun twoEndsOfOneSongAreOneStep() = withoutADevice { player, asked ->
        player.onEvent("end_of_track", tracks[0].uri, dev.lelonio.square.nativecore.NativeBridge.END_EARLY)
        main.idle()
        player.onEvent("end_of_track", tracks[0].uri, 0L)
        main.idle()
        assertEquals(1, player.currentMediaItemIndex)
        assertEquals(listOf("load 1 true 0"), asked)
    }

    /** B-8: a song on repeat cannot fade into itself, and is heard to its end each time. */
    @Test fun aSongOnRepeatPlaysToItsEnd() = withoutADevice { player, asked ->
        player.repeatMode = Player.REPEAT_MODE_ONE
        main.idle()
        player.onEvent("end_of_track", tracks[0].uri, dev.lelonio.square.nativecore.NativeBridge.END_EARLY)
        main.idle()
        assertEquals("six seconds before the end", emptyList<String>(), asked)
        assertTrue(player.isPlaying)
        player.onEvent("end_of_track", tracks[0].uri, 0L)
        main.idle()
        assertEquals(listOf("load 0 true 0"), asked)
    }

    /** R-23: with no engine a Play is given up, and the queue is still there. */
    @Test fun aPlayWithNoEngineIsGivenUp() {
        local.restore(tracks.map { PlayQueue.Track(it.uri, it.name, it.artist, durationMs = 60_000, artworkUri = null) },
            null, 1, 3_000, Player.REPEAT_MODE_OFF, null, false, "", handOverNow = false)
        assertFalse("nobody was waiting", local.giveUpWaitingForEngine())
        local.play()
        main.idle()
        assertEquals(Player.STATE_BUFFERING, local.playbackState)
        assertTrue(local.giveUpWaitingForEngine())
        assertFalse(local.playWhenReady)
        assertEquals(Player.STATE_READY, local.playbackState)
        assertEquals(1, local.currentMediaItemIndex)
        assertEquals(0, loads)
    }

    /** B-9: the same with nothing saved, as at the first use: a song touched, and no engine to play it. */
    @Test fun aSongChosenWithNoEngineIsGivenUpToo() {
        engineMissing = true
        choose()
        assertFalse("nobody has pressed play", local.giveUpWaitingForEngine())
        local.play()
        main.idle()
        assertTrue(local.isLocalPlaybackRequested)
        assertTrue(local.giveUpWaitingForEngine())
        assertFalse(local.playWhenReady)
        assertEquals(Player.STATE_READY, local.playbackState)
        assertEquals(1, local.currentMediaItemIndex)
    }

    /** B-9: the engine comes up a moment after the song was chosen: it plays, with no second Play. */
    @Test fun aSongChosenBeforeTheEngineWasUpPlaysOnceItIs() {
        engineMissing = true
        choose()
        local.play()
        main.idle()
        engineMissing = false
        local.handOverToEngine()
        main.idle()
        assertEquals(listOf("load 1 true 1000"), handback)
        local.handOverToEngine()
        main.idle()
        assertEquals("once", listOf("load 1 true 1000"), handback)
    }

    /** B-9: and one left paused meanwhile stays so. */
    @Test fun aSongPausedBeforeTheEngineWasUpStaysPaused() {
        engineMissing = true
        choose()
        local.play()
        main.idle()
        local.pause()
        engineMissing = false
        local.handOverToEngine()
        main.idle()
        assertFalse(handback.any { "true" in it })
        assertFalse(local.isLocalPlaybackRequested)
    }

    private val said get() = (context as Host).nothingPlayable

    /** The engine's word that the account cannot have the song on screen. */
    private fun LibrespotPlayer.isRefused(uri: String = currentMediaItem!!.mediaId) {
        onEvent("loading", uri, 0L)
        onEvent("unavailable", uri, dev.lelonio.square.nativecore.NativeBridge.SONG_UNPLAYABLE)
        main.idle()
    }

    /** C-3: a whole list the account cannot play, on repeat. It stops, and somebody says why. */
    @Test fun aListNobodyCanPlayStopsAndSaysSo() = withoutADevice { player, asked ->
        player.repeatMode = Player.REPEAT_MODE_ALL
        repeat(3) { player.isRefused() }
        assertFalse(player.playWhenReady)
        assertEquals(Player.STATE_ENDED, player.playbackState)
        assertEquals(1, said)
        val before = asked.size
        main.idleFor(Duration.ofMinutes(5))
        assertEquals("nothing more is asked for", before, asked.size)
    }

    /** The same with a Connect device, which goes past them by itself: its last word is that it has stopped. */
    @Test fun aListTheDeviceCannotPlaySaysSo() {
        bindCallbacks()
        choose(0, 0L)
        local.play()
        main.idle()
        tracks.forEach { local.isRefused(it.uri) }
        assertEquals(0, said)
        local.onEvent("stopped", "", 0L)
        main.idle()
        assertEquals(1, said)
        assertFalse(local.playWhenReady)
        // A song that plays, and then a stop: nothing to say.
        choose(0, 0L)
        local.play()
        main.idle()
        local.isRefused(tracks[0].uri)
        local.onEvent("playing", tracks[1].uri, 0L)
        local.onEvent("stopped", "", 0L)
        main.idle()
        assertEquals(1, said)
    }

    /** C-3: a pause among songs that are refused is a pause. */
    @Test fun aPauseAmongRefusedSongsStops() = withoutADevice { player, asked ->
        player.pause()
        main.idle()
        asked.clear()
        player.isRefused()
        assertEquals("it went on in a pause", emptyList<Any>(), asked)
        assertEquals(Player.STATE_READY, player.playbackState)
        player.play()
        main.idle()
        player.isRefused()
        assertEquals(1, player.currentMediaItemIndex)
    }

    /** C-4: played from a file with the session away, and a PC begins. The song after it is not to stop the PC. */
    @Test fun theNextSongIsNotPutOverAPcsMusic() = withoutADevice { player, asked ->
        player.onEvent("playing", player.currentMediaItem!!.mediaId, 0L)
        main.idle()
        asked.clear()
        connectOwner = "pc"
        accountAsked = 0
        player.onEvent("end_of_track", player.currentMediaItem!!.mediaId, 0L)
        main.idleFor(Duration.ofMinutes(10))
        assertEquals("the PC was stopped", emptyList<Any>(), asked)
        assertEquals("by an answer of now", 1, accountAsked)
        assertFalse(player.playWhenReady)
        assertEquals("the next one waits for Play", 1, player.currentMediaItemIndex)
        // Whoever presses Play here gets the music, once the PC is done with it or not.
        connectOwner = null
        player.play()
        main.idle()
        assertEquals(1, asked.size)
    }

    /** C-4, the other side: paused there, or named by an account that does not answer, the PC keeps nothing. */
    @Test fun theNextSongGoesOnWhenNobodyIsListeningToThePc() {
        for (paused in listOf(true, false)) withoutADevice { player, asked ->
            player.onEvent("playing", player.currentMediaItem!!.mediaId, 0L)
            main.idle()
            asked.clear()
            connectOwner = "pc"
            ownerPlays = !paused
            accountAnswers = paused
            player.onEvent("end_of_track", player.currentMediaItem!!.mediaId, 0L)
            main.idleFor(Duration.ofSeconds(10))
            assertEquals("paused=$paused", 1, asked.size)
            assertEquals(1, player.currentMediaItemIndex)
        }
    }

    /** C-5: the account still names a PC that was paused: a song chosen here, and waited for, plays here. */
    @Test fun aPausedPcDoesNotKeepTheMusic() {
        failToLoad()
        connectOwner = "pc"
        ownerPlays = false
        local.onEvent("session", "", dev.lelonio.square.nativecore.NativeBridge.SESSION_CONNECTED)
        main.idle()
        assertEquals(listOf("load 1 true 1000"), handback)
    }

    // The account's lock, and a list read over a network that brings nothing (REV-LETTORE-3, 22/12): up to half a
    // minute a read, and meanwhile nobody could go to Soloist or to a file, or sign out.

    /** What was asked for over the network, each answered when the test says so. */
    private val reads = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.CompletableDeferred<List<CatalogTrack>>>()
    private fun read(what: String) = reads.getOrPut(what) { kotlinx.coroutines.CompletableDeferred() }
    private val theirs = CatalogTrack("spotify:track:theirs", "theirs", "Artist")

    /** Lists and names come when the test completes their [read]. */
    private fun namesTakeTheirTime() {
        val context: suspend (String) -> List<CatalogTrack> = { read(it).await() }
        val named: suspend (List<String>, dev.lelonio.square.data.SpotifyNetworkPolicy.Permit?) -> List<CatalogTrack> =
            { uris, _ -> if (uris.isEmpty()) emptyList() else read(uris.first()).await() }
        ReflectionHelpers.setField(service, "songsOf", context)
        ReflectionHelpers.setField(service, "songsNamed", named)
    }

    /** A PC starts [song] here, of a list this phone has never opened: heard at once, or still [first] to load. */
    private fun aPcStarts(song: CatalogTrack, list: String, first: String = "playing") {
        namesTakeTheirTime()
        val says: () -> String = { """{"trackUri":"${song.uri}","contextUri":"$list","tracks":["${song.uri}"]}""" }
        ReflectionHelpers.setField(service, "engineSays", says)
        local.onEvent(first, song.uri, 0L)
        pumpUntil { reads.containsKey(list) }
    }

    @Test fun aListThatDoesNotComeKeepsNobodyWaiting() {
        observeSoloist()
        playingOnLibrespot()
        aPcStarts(theirs, "spotify:playlist:theirs")
        assertFalse("nothing else can be done until the list is read", accountMutex.isLocked)
        // Soloist is asked for meanwhile, and comes.
        ready()
        ReflectionHelpers.getField<CoroutineScope>(service, "scope").launch { service.ensurePlayerFor(tracks[2].uri) }
        pumpUntil { front is SoloistPlayer }
        sessionPlayer.setMediaItems(listOf(tracks[2].toQueueItem()), 0, 0L)
        main.idle()
        // The list of a song left long ago comes too late.
        read("spotify:playlist:theirs").complete(listOf(tracks[0], theirs))
        pass(1)
        assertEquals(tracks[2].uri, front.currentMediaItem!!.mediaId)
        assertEquals(tracks[1].uri, queue.items[queue.currentIndex].uri)
    }

    private fun pass(seconds: Int) = repeat(seconds * 20) { main.idleFor(Duration.ofMillis(50)); Thread.sleep(5) }

    @Test fun theListOfAPcsSongIsShownWhenItComes() {
        playingOnLibrespot()
        aPcStarts(theirs, "spotify:playlist:theirs")
        read("spotify:playlist:theirs").complete(listOf(tracks[0], theirs, tracks[2]))
        pumpUntil { local.currentMediaItem?.mediaId == theirs.uri }
        assertEquals(3, local.mediaItemCount)
        assertEquals(1, local.currentMediaItemIndex)
        assertTrue(local.isPlaying)
        assertFalse(accountMutex.isLocked)
    }

    /** L-1 again: paused while it is read, the engine has already said so, and does not say it twice. */
    @Test fun aPauseWhileTheListOfAPcsSongIsReadIsAPause() {
        playingOnLibrespot()
        aPcStarts(theirs, "spotify:playlist:theirs")
        local.pause()
        local.onEvent("paused", theirs.uri, 5_000L)
        main.idle()
        read("spotify:playlist:theirs").complete(listOf(tracks[0], theirs, tracks[2]))
        pumpUntil { local.currentMediaItem?.mediaId == theirs.uri }
        assertFalse("the button is on Pause, and nothing plays", local.playWhenReady)
        val plays = localPlays
        local.togglePlay()
        main.idle()
        assertEquals(plays + 1, localPlays)
    }

    /** E-1 (22/12): the list is there before the music, and nothing sounds yet, whatever the PC has asked for. */
    private fun aPcsSongIsLoadingWithItsListHere() {
        playingOnLibrespot()
        networkHere = false
        theServiceIsTold()
        aPcStarts(theirs, "spotify:playlist:theirs", first = "loading")
        read("spotify:playlist:theirs").complete(listOf(tracks[0], theirs, tracks[2]))
        pumpUntil { local.currentMediaItem?.mediaId == theirs.uri }
    }

    /** Of a song it is loading the engine confirms no pause: the button was left on Pause for good (L-1, E-1). */
    @Test fun aPauseOfAPcsSongThatIsLoadingIsAPause() {
        aPcsSongIsLoadingWithItsListHere()
        assertTrue(local.playWhenReady)
        local.togglePlay()
        main.idle()
        assertFalse("the button is still on Pause", local.playWhenReady)
        local.onEvent("unavailable", theirs.uri, 0L)
        assertPausedForGood("load 1 true 0")
    }

    /** And nobody pauses it: the time does not run, the wait is said, and has its end. */
    @Test fun aPcsSongThatDoesNotLoadIsWaitedForAsAnyOther() {
        aPcsSongIsLoadingWithItsListHere()
        assertFalse("music that is not there", local.isPlaying)
        main.idleFor(Duration.ofSeconds(2))
        assertEquals(NetworkWait.Missing.NETWORK, NetworkWait.missing.value)
        main.idleFor(Duration.ofSeconds(30))
        assertEquals("the time runs with no music", 0L, local.currentPosition)
        local.onEvent("unavailable", theirs.uri, 0L)
        main.idleFor(Duration.ofMinutes(16))
        assertFalse("a wait with no end", local.playWhenReady)
        handback.clear()
        networkHere = true
        theServiceIsTold()
        main.idleFor(Duration.ofSeconds(5))
        assertEquals("the music starts by itself", emptyList<String>(), handback)
    }

    /** Music handed to this phone, while its list is read: what the engine has said last is what is so (E-4). */
    private fun handedOver(playing: Boolean, first: String = "loading") {
        playingOnLibrespot()
        // Its list as the engine has it is never read: the account's comes first.
        aPcStarts(theirs, "spotify:playlist:never", first)
        theAccountSaysItIsHere(playing)
    }

    private fun theAccountSaysItIsHere(playing: Boolean) {
        inTheService("adoptRemoteQueue", projection("").copy(uri = theirs.uri, contextUri = "spotify:playlist:handed",
            positionMs = 9_000, playing = playing), accountLifecycle.generation)
        pumpUntil { reads.containsKey("spotify:playlist:handed") }
    }

    private fun itsListComes() {
        read("spotify:playlist:handed").complete(listOf(theirs, tracks[0]))
        pumpUntil { local.currentMediaItem?.mediaId == theirs.uri }
    }

    @Test fun musicHandedOverPausedAndPlayedMeanwhilePlays() {
        handedOver(playing = false)
        local.onEvent("paused", theirs.uri, 9_000L)
        main.idle()
        local.togglePlay()
        main.idle()
        local.onEvent("playing", theirs.uri, 9_000L)
        main.idle()
        itsListComes()
        assertTrue("music, with the button on Play", local.isPlaying)
        val before = pauses
        local.togglePlay()
        main.idle()
        assertEquals("the button does not stop it", before + 1, pauses)
    }

    /** The same, with the engine that has not answered the Play yet. */
    @Test fun musicHandedOverPausedKeepsThePlayPressedMeanwhile() {
        handedOver(playing = false)
        local.onEvent("paused", theirs.uri, 9_000L)
        main.idle()
        local.togglePlay()
        main.idle()
        itsListComes()
        assertTrue("the Play is lost", local.playWhenReady)
        assertFalse(local.isPlaying)
    }

    /** E-10: paused before its list came, a song a PC has started here stays where it was heard to. */
    @Test fun aPcsSongPausedBeforeItsListComesKeepsItsPlace() {
        playingOnLibrespot()
        aPcStarts(theirs, "spotify:playlist:theirs")
        local.onEvent("position", theirs.uri, 40_000L)
        local.pause()
        local.onEvent("paused", theirs.uri, 41_000L)
        main.idle()
        read("spotify:playlist:theirs").complete(listOf(tracks[0], theirs, tracks[2]))
        pumpUntil { local.currentMediaItem?.mediaId == theirs.uri }
        assertEquals(41_000L, local.currentPosition)
    }

    /** The other way round: the PC takes it back before the list is read. */
    @Test fun musicHandedOverAndTakenBackDoesNotPlay() {
        handedOver(playing = true, first = "playing")
        ReflectionHelpers.setField(service, "engineSays", { "{}" } as () -> String)
        local.onEvent("stopped", theirs.uri, 0L)
        main.idle()
        itsListComes()
        assertFalse("nothing sounds, with the button on Pause", local.playWhenReady)
        // The engine holds nothing: a bare Play would do nothing there.
        handback.clear()
        local.togglePlay()
        main.idle()
        assertEquals(listOf("load 0 true 9000"), handback)
    }

    /** The same lock, for music handed to this phone from another device. */
    @Test fun aListOfMusicHandedOverKeepsNobodyWaiting() {
        playingOnLibrespot()
        aPcStarts(theirs, "spotify:playlist:theirs")
        val here = projection("").copy(uri = theirs.uri, contextUri = "spotify:playlist:handed", positionMs = 9_000)
        inTheService("adoptRemoteQueue", here, accountLifecycle.generation)
        pumpUntil { reads.containsKey("spotify:playlist:handed") }
        assertFalse(accountMutex.isLocked)
        // The account knows where it began, the engine where it is.
        local.onEvent("position", theirs.uri, 12_000L)
        main.idle()
        read("spotify:playlist:handed").complete(listOf(theirs, tracks[0]))
        pumpUntil { local.currentMediaItem?.mediaId == theirs.uri }
        assertEquals(2, local.mediaItemCount)
        assertTrue("${local.currentPosition}", local.currentPosition in 12_000L..13_000L)
    }

    /** And for the name of a song that plays elsewhere. */
    @Test fun aNameThatDoesNotComeKeepsNobodyWaiting() {
        playingOnLibrespot()
        aPcStarts(theirs, "spotify:playlist:theirs")
        val nameless = projection("pc").copy(uri = "spotify:track:nameless", title = "", artist = "")
        inTheService("showElsewhere", RemoteConnect.Projection(nameless, RemoteQueue(),
            dev.lelonio.square.data.SpotifyNetworkPolicy.capture()), accountLifecycle.generation)
        pumpUntil { reads.containsKey("spotify:track:nameless") }
        assertFalse(accountMutex.isLocked)
        read("spotify:track:nameless").complete(listOf(CatalogTrack("spotify:track:nameless", "Its name", "Artist")))
        pumpUntil { local.isRemotePlayback }
        assertEquals("Its name", local.mediaMetadata.title.toString())
    }

    private fun elsewhere(uri: String?, vararg after: String) = RemoteConnect.Projection(
        uri?.let { projection("pc").copy(uri = it, title = "", artist = "") },
        RemoteQueue(after.map { dev.lelonio.square.data.RemoteQueueItem(it, "", "", "", "", "") }),
        dev.lelonio.square.data.SpotifyNetworkPolicy.capture(),
    )

    /** E-5 (22/12): names take their time, and whoever stops on the PC meanwhile has stopped. */
    @Test fun aPcThatStopsWhileNamesAreReadHasStopped() {
        for (slow in listOf("spotify:track:nameless", "spotify:track:next")) {
            playingOnLibrespot()
            aPcStarts(theirs, "spotify:playlist:theirs")
            val said = MutableStateFlow(elsewhere("spotify:track:nameless", "spotify:track:next"))
            ReflectionHelpers.callInstanceMethod<Unit>(service, "followElsewhere",
                ReflectionHelpers.ClassParameter.from(kotlinx.coroutines.flow.Flow::class.java, said))
            val name = listOf(CatalogTrack("spotify:track:nameless", "Its name", "Artist"))
            if (slow != "spotify:track:nameless") read("spotify:track:nameless").complete(name)
            pumpUntil { reads.containsKey(slow) }
            pass(1)
            assertEquals(slow != "spotify:track:nameless", local.isRemotePlayback)
            said.value = elsewhere(null)
            pass(1)
            assertFalse("the PC has stopped, and the screen says that it plays", local.isRemotePlayback)
            // What is read for it comes too late to be shown.
            read(slow).complete(name)
            pass(1)
            assertFalse("a PC that has stopped long ago is shown", local.isRemotePlayback)
            release()
            reads.clear()
            setup()
        }
    }

    /** Signed out while a name is read: nothing of that account is shown. */
    @Test fun aNameReadForAnAccountThatIsGoneIsNotShown() {
        playingOnLibrespot()
        aPcStarts(theirs, "spotify:playlist:theirs")
        inTheService("showElsewhere", elsewhere("spotify:track:nameless"), accountLifecycle.generation)
        pumpUntil { reads.containsKey("spotify:track:nameless") }
        accountLifecycle.invalidate()
        try {
            read("spotify:track:nameless").complete(listOf(CatalogTrack("spotify:track:nameless", "Its name", "Artist")))
            pass(1)
            assertFalse(local.isRemotePlayback)
        } finally {
            accountLifecycle.activate()
        }
    }

    /** Music handed over, and a file chosen while its list is read: the list is nobody's any more. */
    @Test fun aListOfMusicHandedOverIsNotGivenToThePlayerThatWent() {
        handedOver(playing = true)
        val before = queue.items.map { it.uri }
        fileInFront()
        read("spotify:playlist:handed").complete(listOf(theirs, tracks[0]))
        pass(1)
        assertEquals(before, queue.items.map { it.uri })
    }

    /** Or another song begun on the PC meanwhile. */
    @Test fun aListOfMusicHandedOverIsNotTakenForAnotherSong() {
        handedOver(playing = true)
        val before = queue.items.map { it.uri }
        ReflectionHelpers.setField(service, "engineSays", { """{"trackUri":"spotify:track:another"}""" } as () -> String)
        read("spotify:playlist:handed").complete(listOf(theirs, tracks[0]))
        pass(1)
        assertEquals(before, queue.items.map { it.uri })
    }

    /** One song, begun from one list and then from another: the older list, slower, does not cover the newer (E-8). */
    @Test fun theOlderOfTwoListsOfASongDoesNotCoverTheNewer() {
        playingOnLibrespot()
        namesTakeTheirTime()
        theAccountSaysItIsHere(playing = true)
        aPcStarts(theirs, "spotify:playlist:newer")
        read("spotify:playlist:newer").complete(listOf(tracks[2], theirs, tracks[0]))
        pumpUntil { local.currentMediaItem?.mediaId == theirs.uri }
        read("spotify:playlist:handed").complete(listOf(theirs, tracks[0]))
        pass(1)
        assertEquals(3, local.mediaItemCount)
        assertEquals(1, local.currentMediaItemIndex)
    }

    /** But it is better than none, when the newer cannot be read. */
    @Test fun theOlderOfTwoListsOfASongIsTakenWhenTheNewerCannotBeRead() {
        playingOnLibrespot()
        namesTakeTheirTime()
        theAccountSaysItIsHere(playing = true)
        aPcStarts(theirs, "spotify:playlist:newer")
        read(theirs.uri).complete(emptyList())
        read("spotify:playlist:newer").complete(emptyList())
        pass(1)
        read("spotify:playlist:handed").complete(listOf(theirs, tracks[0]))
        pumpUntil { local.currentMediaItem?.mediaId == theirs.uri }
        assertEquals(2, local.mediaItemCount)
    }

    /** Paused here, and then a PC starts a song: the pause was of the song before. */
    @Test fun aPauseBeforeAPcStartsASongIsNotAPauseOfThatSong() {
        playingOnLibrespot()
        local.pause()
        local.onEvent("paused", tracks[1].uri, 5_000L)
        main.idle()
        aPcStarts(theirs, "spotify:playlist:theirs", first = "loading")
        read("spotify:playlist:theirs").complete(listOf(tracks[0], theirs, tracks[2]))
        pumpUntil { local.currentMediaItem?.mediaId == theirs.uri }
        assertTrue("the song is coming, and the button says Play", local.playWhenReady)
    }

    /** Found by the sequences (22/12): the same song of the same list, started again after something else was chosen here. */
    @Test fun aSongAPcStartsHereAgainIsShownAgain() {
        playingOnLibrespot()
        aPcStarts(theirs, "spotify:playlist:theirs")
        read("spotify:playlist:theirs").complete(listOf(tracks[0], theirs))
        pumpUntil { local.currentMediaItem?.mediaId == theirs.uri }
        choose(1, 0L)
        local.play()
        main.idle()
        local.onEvent("playing", tracks[1].uri, 0L)
        main.idle()
        assertEquals(tracks[1].uri, local.currentMediaItem!!.mediaId)
        local.onEvent("playing", theirs.uri, 0L)
        pumpUntil { local.currentMediaItem?.mediaId == theirs.uri }
    }

    /** And one whose list could not be read the first time. */
    @Test fun aSongAPcStartsHereAgainIsShownWhenItsListCanBeRead() {
        playingOnLibrespot()
        aPcStarts(theirs, "spotify:playlist:theirs")
        read("spotify:playlist:theirs").complete(emptyList())
        read(theirs.uri).complete(emptyList())
        pass(1)
        local.onEvent("paused", theirs.uri, 5_000L)
        main.idle()
        reads.clear()
        aPcStarts(theirs, "spotify:playlist:theirs", first = "loading")
        read("spotify:playlist:theirs").complete(listOf(tracks[0], theirs))
        pumpUntil { local.currentMediaItem?.mediaId == theirs.uri }
    }

    /** Found by the sequences: Next before the list is read is a step of the PC's list, not of the one on the screen. */
    @Test fun nextInAListNotReadYetShowsTheSongThatPlays() {
        playingOnLibrespot()
        aPcStarts(theirs, "spotify:playlist:theirs")
        local.seekToNextMediaItem()
        main.idleFor(Duration.ofSeconds(1))
        assertEquals(tracks[2].uri, local.currentMediaItem!!.mediaId)
        // After theirs comes a song that is in this phone's queue too, in another row.
        local.onEvent("loading", tracks[0].uri, 0L)
        local.onEvent("playing", tracks[0].uri, 0L)
        repeat(9) { second ->
            main.idleFor(Duration.ofSeconds(1))
            local.onEvent("position", tracks[0].uri, second * 1_000L)
        }
        main.idle()
        assertEquals("another song is in the ears", tracks[0].uri, local.currentMediaItem!!.mediaId)
        assertEquals(8_000L, local.currentPosition)
    }

    /**
     * Found by the sequences (22/12): the app closed. The song is already waited for, with its word on the screen,
     * when its list comes, longer than the queue there was: the row was read in the old one.
     */
    @Test fun aLongerListThatComesDuringTheWaitIsTaken() {
        playingOnLibrespot()
        aPcStarts(theirs, "spotify:playlist:theirs", first = "loading")
        local.onEvent("unavailable", theirs.uri, 0L)
        main.idle()
        assertEquals(NetworkWait.Missing.SONG, NetworkWait.missing.value)
        assertNotNull(shownTitle)
        handback.clear()
        read("spotify:playlist:theirs").complete(tracks + tracks + theirs)
        pumpUntil { local.currentMediaItem?.mediaId == theirs.uri }
        assertEquals(6, local.currentMediaItemIndex)
        assertEquals(listOf("load 6 true 0"), handback)
    }

    /** Found by the sequences (23/12): music sent here that has not come yet is waited for with the headphones on, and not without. */
    @Test fun headphonesTakenOffWhileAPcsSongIsWaitedForAreAPause() {
        playingOnLibrespot()
        // The PC had the music, and nothing of this phone holds the output any more.
        local.onEvent("stopped", "", 0L)
        main.idle()
        aPcStarts(theirs, "spotify:playlist:theirs", first = "loading")
        read("spotify:playlist:theirs").complete(listOf(tracks[0], theirs))
        pumpUntil { local.currentMediaItem?.mediaId == theirs.uri }
        local.onEvent("unavailable", theirs.uri, 0L)
        main.idle()
        assertTrue(local.playWhenReady)
        handback.clear()
        RuntimeEnvironment.getApplication().sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        main.idle()
        assertFalse("the button is still on Pause", local.playWhenReady)
        local.onEvent("session", "", dev.lelonio.square.nativecore.NativeBridge.SESSION_CONNECTED)
        main.idleFor(Duration.ofMinutes(5))
        assertEquals("it starts from the loudspeaker", emptyList<String>(), handback)
    }

    private val output get() = shadowOf(RuntimeEnvironment.getApplication().getSystemService(AudioManager::class.java))

    /** D-1 (23/12): music sent here paused, whose list comes before the engine has said so, took the output of another app for good. */
    @Test fun musicAPcSendsHerePausedStopsNoOtherApp() {
        playingOnLibrespot()
        local.onEvent("paused", tracks[0].uri, 1_000L)
        main.idle()
        val asked = output.lastAudioFocusRequest
        output.setIsMusicActive(true)
        aPcStarts(theirs, "spotify:playlist:theirs", first = "loading")
        read("spotify:playlist:theirs").complete(listOf(tracks[0], theirs))
        pumpUntil { local.currentMediaItem?.mediaId == theirs.uri }
        assertSame("the other app is stopped", asked, output.lastAudioFocusRequest)
        local.onEvent("paused", theirs.uri, 0L)
        main.idle()
        assertFalse(local.playWhenReady)
        // Played there, it is chosen: the output is asked for as ever.
        local.onEvent("playing", theirs.uri, 0L)
        main.idle()
        assertNotSame(asked, output.lastAudioFocusRequest)
        assertTrue(local.isPlaying)
    }

    /** The same place: the engine gives up on the song before its list is there, and the button says Play. */
    @Test fun aPcsSongGivenUpOnWithTheButtonOnPlayHoldsNoOutput() {
        playingOnLibrespot()
        local.onEvent("paused", tracks[0].uri, 1_000L)
        main.idle()
        val asked = output.lastAudioFocusRequest
        aPcStarts(theirs, "spotify:playlist:theirs", first = "loading")
        local.onEvent("unavailable", theirs.uri, 0L)
        main.idle()
        read("spotify:playlist:theirs").complete(listOf(tracks[0], theirs))
        pumpUntil { local.currentMediaItem?.mediaId == theirs.uri }
        assertFalse(local.playWhenReady)
        assertSame("the output is held for a song nobody plays", asked, output.lastAudioFocusRequest)
    }

    /** The same sequence, by the other road: its list is there while the engine, that says so once, is still trying. */
    @Test fun aPcsSongPausedWhileItLoadsHasItsButtonWhenItsListIsThere() {
        playingOnLibrespot()
        aPcStarts(theirs, "spotify:playlist:theirs", first = "loading")
        local.togglePlay()
        main.idle()
        read("spotify:playlist:theirs").complete(listOf(tracks[0], theirs))
        pumpUntil { local.currentMediaItem?.mediaId == theirs.uri }
        assertFalse(local.playWhenReady)
        local.togglePlay()
        main.idle()
        assertTrue("the button does nothing", local.playWhenReady)
        assertFalse("music that is not there", local.isPlaying)
        local.togglePlay()
        main.idle()
        assertFalse(local.playWhenReady)
    }

    /**
     * Found by the sequences (23/12): the engine gave up on a PC's song, paused here, and a Next pressed before its list
     * came took the memory of that away. With the list there, Play was a bare one, that the engine lets go by.
     */
    @Test fun aSongGivenUpOnIsAskedForByPlayWhateverWasPressedMeanwhile() {
        for (nextFirst in listOf(true, false)) {
            playingOnLibrespot()
            aPcStarts(theirs, "spotify:playlist:theirs", first = "loading")
            local.togglePlay()
            main.idle()
            if (nextFirst) local.seekToNextMediaItem()
            main.idle()
            local.onEvent("unavailable", theirs.uri, 0L)
            main.idle()
            if (!nextFirst) local.seekToNextMediaItem()
            main.idleFor(Duration.ofSeconds(9))
            // The session is back, and the engine is still on that song with nothing of it.
            local.onEvent("session", "", dev.lelonio.square.nativecore.NativeBridge.SESSION_CONNECTED)
            main.idle()
            read("spotify:playlist:theirs").complete(listOf(tracks[0], theirs))
            pumpUntil { local.currentMediaItem?.mediaId == theirs.uri }
            assertFalse(local.playWhenReady)
            handback.clear()
            local.togglePlay()
            main.idle()
            assertEquals("nextFirst=$nextFirst: the button does nothing", listOf("load 1 true 0"), handback)
            release()
            reads.clear()
            setup()
        }
    }

    /** Still trying, the engine says that it loads the song again: that is no answer to the pause of it. */
    @Test fun aSongThatIsLoadedAgainStaysPaused() {
        playingOnLibrespot()
        aPcStarts(theirs, "spotify:playlist:theirs", first = "loading")
        local.togglePlay()
        main.idle()
        assertFalse(local.playWhenReady)
        local.onEvent("loading", theirs.uri, 0L)
        main.idle()
        read("spotify:playlist:theirs").complete(listOf(tracks[0], theirs))
        pumpUntil { local.currentMediaItem?.mediaId == theirs.uri }
        assertFalse("the pause is undone", local.playWhenReady)
    }

    /** Two songs, one after the other: the list of the first is slower, and does not cover that of the second. */
    @Test fun aSlowListDoesNotCoverTheOneAfterIt() {
        playingOnLibrespot()
        aPcStarts(theirs, "spotify:playlist:theirs")
        val another = CatalogTrack("spotify:track:another", "another", "Artist")
        aPcStarts(another, "spotify:playlist:another")
        read("spotify:playlist:another").complete(listOf(another))
        pumpUntil { local.currentMediaItem?.mediaId == another.uri }
        read("spotify:playlist:theirs").complete(listOf(theirs))
        pass(1)
        assertEquals(another.uri, local.currentMediaItem!!.mediaId)
    }

    /** Signed out while it is read: nothing of that account is shown. */
    @Test fun aListReadForAnAccountThatIsGoneIsNotShown() {
        playingOnLibrespot()
        aPcStarts(theirs, "spotify:playlist:theirs")
        accountLifecycle.invalidate()
        try {
            read("spotify:playlist:theirs").complete(listOf(theirs))
            pass(1)
            assertTrue(queue.items.none { it.uri == theirs.uri })
        } finally {
            accountLifecycle.activate()
        }
    }

    /** C-6: after the last song Spotify chooses one that is not in the queue, and it does not load. */
    @Test fun aSongOfSpotifysThatDoesNotLoadIsAskedForAgain() {
        bindCallbacks()
        val asked = mutableListOf<String>()
        local.onUnknownTrack = { asked += it }
        choose(2, 1_000L)
        local.play()
        main.idle()
        local.onEvent("playing", tracks[2].uri, 1_000L)
        local.onEvent("end_of_track", tracks[2].uri, 0L)
        val theirs = "spotify:track:theirs"
        local.onEvent("loading", theirs, 0L)
        local.onEvent("unavailable", theirs, 0L)
        main.idle()
        assertEquals("a wheel with no word", NetworkWait.Missing.SONG, NetworkWait.missing.value)
        handback.clear()
        asked.clear()
        local.onEvent("session", "", dev.lelonio.square.nativecore.NativeBridge.SESSION_CONNECTED)
        main.idle()
        assertEquals(listOf(theirs), asked)
        assertEquals("the last song does not start over", emptyList<String>(), handback)
        // Its list has been read: now it has a row, and is loaded.
        local.adopt(listOf(PlayQueue.Track(theirs, "Theirs", "Artist", durationMs = 60_000, artworkUri = null)),
            0, 0L, null, "", playing = true)
        main.idle()
        assertEquals(listOf("load 0 true 0"), handback)
        local.onEvent("playing", theirs, 0L)
        main.idle()
        assertNull(NetworkWait.missing.value)
    }

    /** C-6: paused meanwhile, its list comes and nothing plays. */
    @Test fun aSongOfSpotifysPausedWhileAwaitedStaysPaused() {
        bindCallbacks()
        choose(2, 1_000L)
        local.play()
        main.idle()
        local.onEvent("end_of_track", tracks[2].uri, 0L)
        local.onEvent("loading", "spotify:track:theirs", 0L)
        local.onEvent("unavailable", "spotify:track:theirs", 0L)
        local.pause()
        main.idle()
        handback.clear()
        local.adopt(listOf(PlayQueue.Track("spotify:track:theirs", "Theirs", "Artist", durationMs = 60_000, artworkUri = null)),
            0, 0L, null, "", playing = true)
        main.idle()
        assertEquals(emptyList<String>(), handback)
        assertFalse(local.playWhenReady)
        local.play()
        main.idle()
        assertEquals(listOf("load 0 true 0"), handback)
    }

    // L-1 (22/12): the engine confirms a pause of music it has. Of a song it is loading, or could not load, it says nothing.

    /** Song 1 has played, so the engine has said that it plays; and the service follows its player, as on a phone. */
    private fun playingOnLibrespot() {
        ReflectionHelpers.callInstanceMethod<Player>(service, "attachAirPodsPlayer")
        firstSongEnds()
        handback.clear()
    }

    /** Found by the sequences (22/12): a step that an engine with nothing loaded does not take, as one that has just lost its session. */
    @Test fun aStepTheEngineDoesNotTakeIsASongToAskForAgain() {
        for (paused in listOf(false, true)) {
            playingOnLibrespot()
            theNextIsLoading()
            theNextDoesNotLoad()
            local.seekToPreviousMediaItem()
            if (paused) local.pause()
            main.idleFor(Duration.ofSeconds(1))
            assertEquals(tracks[1].uri, local.currentMediaItem!!.mediaId)
            handback.clear()
            networkHere = true
            theServiceIsTold()
            main.idleFor(Duration.ofSeconds(15))
            if (paused) {
                assertEquals("paused, it starts by itself", emptyList<String>(), handback)
                local.play()
                main.idle()
            }
            assertEquals("paused=$paused: silence for good", listOf("load 1 true 0"), handback)
            release()
            setup()
        }
    }

    /** The next song is asked for by the engine itself, with no network to bring it. */
    private fun theNextIsLoading() {
        networkHere = false
        ReflectionHelpers.setField(service, "networkWorks", false)
        local.onEvent("end_of_track", tracks[1].uri, 0L)
        local.onEvent("loading", tracks[2].uri, 0L)
        main.idle()
        assertTrue(local.playWhenReady)
    }

    private fun theNextDoesNotLoad() {
        local.onEvent("unavailable", tracks[2].uri, 0L)
        main.idle()
    }

    /** The button says Play, no word of a wait is left, and the next touch of it asks for the song. */
    private fun assertPausedForGood(asks: String? = "load 2 true 0") {
        main.idleFor(Duration.ofSeconds(1))
        assertFalse("the button is still on Pause", local.playWhenReady)
        assertFalse(local.isLocalPlaybackRequested)
        assertNull(NetworkWait.missing.value)
        assertNull(shownTitle)
        handback.clear()
        val plays = localPlays
        local.togglePlay()
        main.idle()
        if (asks != null) assertEquals(listOf(asks), handback) else assertEquals("a bare play", plays + 1, localPlays)
        // Of a song that was refused in the pause, the engine goes to the next, and says so.
        if (local.playbackState == Player.STATE_READY) local.onEvent("loading", tracks[0].uri, 0L)
        main.idle()
        assertTrue("the button does nothing", local.playWhenReady)
    }

    @Test fun aPauseWhileTheSongCannotLoadIsAPause() {
        playingOnLibrespot()
        theNextIsLoading()
        theNextDoesNotLoad()
        main.idleFor(Duration.ofSeconds(2))
        assertEquals(NetworkWait.Missing.NETWORK, NetworkWait.missing.value)
        local.togglePlay()
        assertPausedForGood()
    }

    /** Still trying: the engine will load it paused, or say later that it could not. */
    @Test fun aPauseWhileTheSongIsLoadingIsAPause() {
        playingOnLibrespot()
        theNextIsLoading()
        local.togglePlay()
        assertPausedForGood(asks = null)
    }

    @Test fun aSongThatFailsAfterThePauseStaysPaused() {
        playingOnLibrespot()
        theNextIsLoading()
        local.togglePlay()
        main.idle()
        theNextDoesNotLoad()
        assertPausedForGood()
    }

    /** The same with a song this account cannot play. */
    @Test fun aSongRefusedAfterThePauseStaysPaused() {
        playingOnLibrespot()
        theNextIsLoading()
        local.togglePlay()
        main.idle()
        local.onEvent("unavailable", tracks[2].uri, dev.lelonio.square.nativecore.NativeBridge.SONG_UNPLAYABLE)
        assertPausedForGood(asks = null)
    }

    /** Pause in the moment between two songs: the first is over, and the word of the second comes after it. */
    @Test fun aPauseBetweenTwoSongsIsAPause() {
        playingOnLibrespot()
        networkHere = false
        ReflectionHelpers.setField(service, "networkWorks", false)
        local.onEvent("end_of_track", tracks[1].uri, 0L)
        main.idle()
        local.pause()
        local.onEvent("loading", tracks[2].uri, 0L)
        local.onEvent("unavailable", tracks[2].uri, 0L)
        assertPausedForGood()
    }

    /** C-6: a song of Spotify's own choice, which has no row yet. */
    @Test fun aPauseWhileSpotifysSongIsAwaitedIsAPause() {
        ReflectionHelpers.callInstanceMethod<Player>(service, "attachAirPodsPlayer")
        bindCallbacks()
        val asked = mutableListOf<String>()
        local.onUnknownTrack = { asked += it }
        choose(2, 1_000L)
        local.play()
        main.idle()
        local.onEvent("playing", tracks[2].uri, 1_000L)
        local.onEvent("end_of_track", tracks[2].uri, 0L)
        local.onEvent("loading", "spotify:track:theirs", 0L)
        local.onEvent("unavailable", "spotify:track:theirs", 0L)
        main.idle()
        local.togglePlay()
        main.idleFor(Duration.ofSeconds(1))
        assertFalse(local.playWhenReady)
        assertNull(NetworkWait.missing.value)
        asked.clear()
        local.togglePlay()
        main.idle()
        assertTrue(local.playWhenReady)
        assertEquals(listOf("spotify:track:theirs"), asked)
    }

    /** A list chosen over the music, whose load waits for this device to be the active one: it goes out paused. */
    @Test fun aPauseWhileTheQueueIsOnItsWayIsAPause() {
        playingOnLibrespot()
        choose(0, 0L)
        local.play()
        local.pause()
        main.idle()
        assertTrue("$handback", handback.none { "true" in it })
        local.onEvent("loading", tracks[0].uri, 0L)
        main.idle()
        assertFalse(local.playWhenReady)
        local.onEvent("unavailable", tracks[0].uri, 0L)
        assertPausedForGood("load 0 true 0")
    }

    /** An engine with nothing in it is given the queue by a Play, and says nothing of the Pause after it. */
    @Test fun aPauseAfterAPlayOnAnEmptyEngineIsAPause() {
        playingOnLibrespot()
        local.onEvent("stopped", "", 0L)
        main.idle()
        networkHere = false
        local.play()
        main.idle()
        local.onEvent("loading", tracks[1].uri, 0L)
        main.idle()
        local.togglePlay()
        main.idle()
        local.onEvent("unavailable", tracks[1].uri, 0L)
        assertPausedForGood("load 1 true 1000")
    }

    /** The headset taken off, or another app that takes the output for good, pause it by another road. */
    @Test fun headphonesTakenOffWhileTheSongCannotLoadAreAPause() {
        playingOnLibrespot()
        theNextIsLoading()
        theNextDoesNotLoad()
        context.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        assertPausedForGood()
    }

    /** Taken off with a title still being looked for, it came out of the loudspeaker. A call decides nothing. */
    @Test fun theHeadphonesTakenOffAreADecisionForATitleAskedForByVoiceAndACallIsNot() {
        playingOnLibrespot()
        ReflectionHelpers.callInstanceMethod<Unit>(service, "hearHeadphones")
        val words = SpokenRequest()
        val listener = focusListener
        for (change in listOf(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_GAIN)) {
            listener.onAudioFocusChange(change)
            main.idle()
            assertTrue("$change", words.stands)
        }
        context.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        main.idle()
        assertFalse(words.stands)
        // Nor does it take music of this app's: with none, nobody here has Android's focus.
        local.stop()
        main.idle()
        val more = SpokenRequest()
        context.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        main.idle()
        assertFalse(more.stands)
    }

    @Test fun anotherAppsMusicWhileTheSongIsLoadingIsAPause() {
        playingOnLibrespot()
        theNextIsLoading()
        focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        main.idle()
        theNextDoesNotLoad()
        assertPausedForGood()
    }

    /** A call is a pause for the button as well, and after it the wait goes on with the button on Pause. */
    @Test fun aCallWhileTheSongIsLoadingGivesTheButtonBack() {
        playingOnLibrespot()
        theNextIsLoading()
        val listener = focusListener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        main.idle()
        assertFalse(local.playWhenReady)
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        main.idle()
        assertTrue(local.playWhenReady)
        main.idleFor(Duration.ofSeconds(2))
        assertEquals(NetworkWait.Missing.NETWORK, NetworkWait.missing.value)
    }

    /** Nobody plays, and the screen has the song the account was left at, on a PC that is gone. */
    private fun theAccountsLastSongIsShown() {
        ReflectionHelpers.callInstanceMethod<Player>(service, "attachAirPodsPlayer")
        bindCallbacks()
        local.showAccountLast(RemotePlayback(
            "", "", "spotify:track:theirs", "Song", "Artist", "", "", "spotify:playlist:theirs", 7_000, 60_000,
            playing = false, shuffle = false, repeatContext = false, repeatTrack = false,
        ))
        assertEquals("spotify:track:theirs", local.currentMediaItem!!.mediaId)
    }

    /** What is still on its way from the player's own thread of commands has left it. */
    private fun commandsHaveLeft() {
        ReflectionHelpers.getField<java.util.concurrent.ExecutorService>(local, "remoteCommands").submit { }.get()
        main.idle()
    }

    /** E-3 (22/12): the Play waits behind a command to the PC, and the Pause does not. */
    @Test fun aPauseIsNotUndoneByThePlayBeforeIt() {
        theAccountsLastSongIsShown()
        val answer = CountDownLatch(1)
        ReflectionHelpers.getField<java.util.concurrent.ExecutorService>(local, "remoteCommands").execute { answer.await() }
        local.togglePlay()
        main.idle()
        local.togglePlay()
        main.idle()
        answer.countDown()
        commandsHaveLeft()
        assertEquals("the Play gets to the engine after the Pause", emptyList<String>(), taken)
        local.togglePlay()
        main.idle()
        commandsHaveLeft()
        assertEquals(listOf("spotify:track:theirs of spotify:playlist:theirs at 7000"), taken)
    }

    /** The account's last song, taken here with no network: a Play that nothing answers can be taken back too. */
    @Test fun aPauseWhileTheAccountsSongIsTakenHereIsAPause() {
        theAccountsLastSongIsShown()
        local.togglePlay()
        main.idle()
        assertTrue(local.playWhenReady)
        local.togglePlay()
        main.idle()
        assertFalse("the button is still on Pause", local.playWhenReady)
        assertEquals("spotify:track:theirs", local.currentMediaItem!!.mediaId)
        local.togglePlay()
        main.idle()
        assertTrue(local.playWhenReady)
    }

    /** Taken here, and nothing sounds yet: the button says Pause, and the time stays where the song was left. */
    private fun theAccountsSongIsTakenHere() {
        theAccountsLastSongIsShown()
        local.togglePlay()
        main.idle()
        commandsHaveLeft()
        assertTrue(local.playWhenReady)
        assertFalse("music that is not there", local.isPlaying)
        assertEquals(listOf("spotify:track:theirs of spotify:playlist:theirs at 7000"), taken)
        taken.clear()
        handback.clear()
    }

    /** The button says Play, and a touch of it takes the account's song again, never this phone's queue. */
    private fun assertTheAccountsSongIsPaused(at: Long = 7_000) {
        main.idleFor(Duration.ofSeconds(1))
        assertFalse("the button is still on Pause", local.playWhenReady)
        assertNull(NetworkWait.missing.value)
        assertEquals(at, local.currentPosition)
        taken.clear()
        local.togglePlay()
        main.idle()
        commandsHaveLeft()
        assertTrue("the button does nothing", local.playWhenReady)
        assertEquals(listOf("spotify:track:theirs of spotify:playlist:theirs at $at"), taken)
        assertEquals(emptyList<String>(), handback)
    }

    /** E-2 (22/12): every other road to a pause, for that song too. */
    @Test fun headphonesTakenOffWhileTheAccountsSongIsTakenHereAreAPause() {
        theAccountsSongIsTakenHere()
        context.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        assertTheAccountsSongIsPaused()
    }

    @Test fun anotherAppsMusicWhileTheAccountsSongIsTakenHereIsAPause() {
        theAccountsSongIsTakenHere()
        focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        assertTheAccountsSongIsPaused()
    }

    /** After a call it is that song that is asked for again, not the queue of this phone. */
    @Test fun aCallWhileTheAccountsSongIsTakenHereGivesTheButtonBack() {
        theAccountsSongIsTakenHere()
        // As a phone left alone for a while: its engine holds nothing.
        local.onEvent("stopped", "", 0L)
        main.idle()
        local.play()
        commandsHaveLeft()
        taken.clear()
        val listener = focusListener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        main.idle()
        assertFalse("the button is still on Pause", local.playWhenReady)
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        main.idle()
        commandsHaveLeft()
        assertTrue(local.playWhenReady)
        assertEquals(listOf("spotify:track:theirs of spotify:playlist:theirs at 7000"), taken)
        assertEquals(emptyList<String>(), handback)
    }

    /** It does not come: that is said, it is asked for again with the network back, and the wait has its end. */
    @Test fun theAccountsSongThatDoesNotComeIsWaitedForAsAnyOther() {
        networkHere = false
        theAccountsSongIsTakenHere()
        theServiceIsTold()
        main.idleFor(Duration.ofSeconds(2))
        assertEquals(NetworkWait.Missing.NETWORK, NetworkWait.missing.value)
        assertNotNull(shownTitle)
        main.idleFor(Duration.ofMinutes(5))
        assertEquals("the time runs with no music", 7_000L, local.currentPosition)
        taken.clear()
        networkHere = true
        theServiceIsTold()
        main.idleFor(Duration.ofSeconds(5))
        commandsHaveLeft()
        assertEquals("the network is back, and nobody asks", listOf("spotify:track:theirs of spotify:playlist:theirs at 7000"), taken)
        networkHere = false
        theServiceIsTold()
        main.idleFor(Duration.ofMinutes(16))
        assertFalse("a wait with no end", local.playWhenReady)
        taken.clear()
        networkHere = true
        theServiceIsTold()
        main.idleFor(Duration.ofMinutes(10))
        commandsHaveLeft()
        assertEquals("the music starts by itself", emptyList<String>(), taken)
        assertTheAccountsSongIsPaused()
    }

    /** No engine to take it: refused, it is waited for too. And with a network it is not this phone's next song that starts. */
    @Test fun theAccountsSongThatIsRefusedIsAskedForAgain() {
        // This phone has a queue of its own, with songs still to come.
        choose(0, 0L)
        main.idleFor(Duration.ofSeconds(10))
        engineMissing = true
        theAccountsLastSongIsShown()
        handback.clear()
        local.togglePlay()
        // Refused on a thread of its own, which the clock of the test does not wait for.
        repeat(10) { main.idleFor(Duration.ofSeconds(1)); commandsHaveLeft() }
        assertTrue(local.playWhenReady)
        assertEquals(NetworkWait.Missing.SONG, NetworkWait.missing.value)
        engineMissing = false
        repeat(80) { main.idleFor(Duration.ofSeconds(1)); commandsHaveLeft() }
        assertEquals(setOf("spotify:track:theirs of spotify:playlist:theirs at 7000"), taken.toSet())
        assertEquals(emptyList<String>(), handback)
        assertEquals("spotify:track:theirs", local.currentMediaItem!!.mediaId)
    }

    /** The account says again that nobody plays: the song that is on its way here stays on the screen. */
    @Test fun anotherWordOfTheAccountLeavesItsSongBeingTakenHere() {
        theAccountsSongIsTakenHere()
        local.showRemote(null)
        main.idle()
        assertEquals("spotify:track:theirs", local.currentMediaItem!!.mediaId)
        local.showAccountLast(null)
        main.idle()
        assertEquals("spotify:track:theirs", local.currentMediaItem!!.mediaId)
        local.togglePlay()
        assertTheAccountsSongIsPaused()
    }

    /** Heard here, with its list still to read: it is this phone's music, as far as anybody can tell. */
    @Test fun theAccountsSongHeardHereIsThisPhonesMusic() {
        theAccountsSongIsTakenHere()
        local.onUnknownTrack = { }
        local.onEvent("loading", "spotify:track:theirs", 0L)
        main.idle()
        assertFalse(local.isPlaying)
        local.onEvent("playing", "spotify:track:theirs", 7_000L)
        main.idle()
        assertTrue(local.isPlaying)
        assertTrue(local.isLocalPlaybackRequested)
        assertEquals("spotify:track:theirs", local.currentMediaItem!!.mediaId)
        val before = pauses
        local.togglePlay()
        main.idle()
        assertEquals(before + 1, pauses)
        local.onEvent("paused", "spotify:track:theirs", 7_000L)
        assertTheAccountsSongIsPaused()
    }

    /** E-10 (22/12): paused before its list is read, it goes on from where it was, and not from where the PC left it. */
    @Test fun theAccountsSongPausedHereKeepsItsPlace() {
        theAccountsSongIsTakenHere()
        local.onUnknownTrack = { }
        local.onEvent("loading", "spotify:track:theirs", 0L)
        local.onEvent("playing", "spotify:track:theirs", 7_000L)
        local.onEvent("position", "spotify:track:theirs", 40_000L)
        main.idle()
        assertEquals(40_000L, local.currentPosition)
        local.togglePlay()
        local.onEvent("paused", "spotify:track:theirs", 41_000L)
        assertTheAccountsSongIsPaused(at = 41_000)
    }

    /** Found by the sequences: one that is in this phone's queue as well, whose own song came back while it loaded. */
    @Test fun theAccountsSongThatIsInThisQueueTooStaysOnTheScreen() {
        choose(0, 0L)
        main.idleFor(Duration.ofSeconds(10))
        ReflectionHelpers.callInstanceMethod<Player>(service, "attachAirPodsPlayer")
        bindCallbacks()
        local.showAccountLast(projection("pc").copy(uri = tracks[2].uri, positionMs = 42_000))
        assertEquals(tracks[2].uri, local.currentMediaItem!!.mediaId)
        local.togglePlay()
        main.idle()
        commandsHaveLeft()
        local.onEvent("loading", tracks[2].uri, 0L)
        main.idle()
        assertEquals(tracks[2].uri, local.currentMediaItem!!.mediaId)
        assertEquals(42_000L, local.currentPosition)
        // It does not come, and is asked for again from there.
        local.onEvent("unavailable", tracks[2].uri, 0L)
        main.idle()
        handback.clear()
        local.pause()
        local.play()
        main.idle()
        assertEquals(listOf("load 2 true 42000"), handback)
    }

    /**
     * Found by the sequences: handed over paused, its list comes just after a Play that the engine could not take.
     * The list was taken for the answer, and nobody asked for the music again.
     */
    @Test fun aPlayOfTheAccountsSongIsNotLostWhenItsListComesFirst() {
        engineMissing = true
        theAccountsLastSongIsShown()
        local.onEvent("paused", "spotify:track:theirs", 7_000L)
        main.idle()
        handback.clear()
        val answer = CountDownLatch(1)
        ReflectionHelpers.getField<java.util.concurrent.ExecutorService>(local, "remoteCommands").execute { answer.await() }
        local.togglePlay()
        main.idle()
        engineMissing = false
        local.adopt(listOf(PlayQueue.Track("spotify:track:theirs", "Song", "Artist", durationMs = 60_000, artworkUri = null)),
            0, 0L, "spotify:playlist:theirs", "", playing = false)
        answer.countDown()
        commandsHaveLeft()
        assertTrue(local.playWhenReady)
        assertEquals(emptyList<String>(), taken)
        assertEquals(listOf("load 0 true 7000"), handback)
    }

    /**
     * Asked for here, and a PC takes the music before the engine has it: an empty engine has no word for that. The
     * PC done with it, nothing is wanted here any more, and the button of this phone's queue is its own again.
     */
    @Test fun theAccountsSongTakenByAPcMeanwhileIsNotWantedHereAnyMore() {
        choose(1, 1_000L)
        main.idleFor(Duration.ofSeconds(10))
        for (failed in listOf(false, true)) {
            theAccountsSongIsTakenHere()
            if (failed) main.idleFor(Duration.ofSeconds(20))
            assertEquals(if (failed) NetworkWait.Missing.SONG else null, NetworkWait.missing.value)
            local.showRemote(projection("pc"))
            main.idle()
            assertNull(NetworkWait.missing.value)
            local.showRemote(null)
            main.idleFor(Duration.ofSeconds(1))
            assertFalse("failed=$failed: the button is on Pause, and nothing comes", local.playWhenReady)
            handback.clear()
            taken.clear()
            main.idleFor(Duration.ofMinutes(5))
            commandsHaveLeft()
            assertEquals("failed=$failed: the music starts by itself", emptyList<String>(), handback + taken)
        }
        // A song chosen here is that song, and nothing is left of the other.
        choose(2, 0L)
        local.play()
        main.idle()
        assertEquals("load 2 true 0", handback.last())
        assertEquals(emptyList<String>(), taken.toList())
    }

    /** A headset's Play that woke the app is watched for music that does not come. This one has come. */
    @Test fun theAccountsSongHeardHereIsWhatAHeadsetsPlayWasFor() {
        theAccountsSongIsTakenHere()
        local.onUnknownTrack = { }
        ReflectionHelpers.callInstanceMethod<Unit>(service, "watchColdMediaButtonPlay")
        local.onEvent("loading", "spotify:track:theirs", 0L)
        local.onEvent("playing", "spotify:track:theirs", 7_000L)
        main.idle()
        val before = pauses
        main.idleFor(Duration.ofMinutes(1))
        assertEquals("the music is stopped", before, pauses)
        assertTrue(local.isPlaying)
        assertEquals("spotify:track:theirs", local.currentMediaItem!!.mediaId)
    }

    /** And moved in while it plays, it is the music that moves. */
    @Test fun theAccountsSongHeardHereCanBeMovedIn() {
        theAccountsSongIsTakenHere()
        local.onUnknownTrack = { }
        local.seekTo(30_000)
        main.idle()
        commandsHaveLeft()
        assertEquals("on its way, it is asked for from there", listOf("spotify:track:theirs of spotify:playlist:theirs at 30000"), taken)
        taken.clear()
        local.onEvent("loading", "spotify:track:theirs", 0L)
        local.onEvent("playing", "spotify:track:theirs", 30_000L)
        main.idle()
        org.robolectric.shadows.ShadowLog.clear()
        local.seekTo(50_000)
        main.idle()
        commandsHaveLeft()
        // There is no engine under the tests, and what it is asked for says so in the log.
        assertTrue("only the bar moves", org.robolectric.shadows.ShadowLog.getLogs().any { it.msg.startsWith("seek ") })
        assertEquals(emptyList<String>(), taken)
        assertEquals(50_000L, local.currentPosition)
    }

    /** What the engine says when it takes a load: whose request it is, and that it sounds. */
    private fun engineTakes(request: String, at: Long) {
        loadNonce?.let {
            local.onEvent("playback_restore_bound", """{"nonce":"$it","request":"$request"}""", 0L)
        }
        local.onEvent("playback_request", request, 0L)
        local.onEvent("playing", local.currentMediaItem!!.mediaId, at)
        main.idle()
    }

    /** B-11: a song cut short by the network, and asked for again from the same place, is one listen. */
    @Test fun aSongAskedForAgainIsTheSameListen() {
        bindCallbacks()
        choose()
        local.play()
        main.idle()
        engineTakes("request 1", 1_000L)
        val listen = checkNotNull(local.listeningOccurrence.id)
        for (tryAgain in listOf<() -> Unit>(
            { local.onEvent("session", "", dev.lelonio.square.nativecore.NativeBridge.SESSION_CONNECTED) },
            { local.pause(); local.play() },
        )) {
            handback.clear()
            doesNotLoad()
            tryAgain()
            main.idle()
            assertEquals(1, handback.size)
            engineTakes("request after $handback ${loads}", 1_000L)
            assertEquals(listen, local.listeningOccurrence.id)
            assertFalse("read back from what was saved", local.listeningOccurrence.restored)
        }
        // The same song chosen anew is another.
        choose()
        local.play()
        main.idle()
        engineTakes("request of the listener's", 1_000L)
        assertTrue(listen != local.listeningOccurrence.id)
    }

    /** B-15: a PC's song is on screen, and its place is not that of the song this phone was left at. */
    @Test fun thePlaceOfAPcsSongIsNotSavedOnThisPhonesOwn() {
        choose(at = 42_000L)
        main.idle()
        ReflectionHelpers.callInstanceMethod<Unit>(service, "savePlayback")
        assertEquals(42_000L, store.load()?.positionMs)
        ReflectionHelpers.callInstanceMethod<Unit>(service, "observeForSaving")
        local.showRemote(RemotePlayback(
            "pc", "PC", "spotify:track:theirs", "Song", "Artist", "", "", "", 7_000, 60_000,
            playing = true, shuffle = false, repeatContext = false, repeatTrack = false,
        ))
        main.idleFor(Duration.ofSeconds(25))
        assertTrue(local.isPlaying)
        ReflectionHelpers.callInstanceMethod<Unit>(service, "savePlayback")
        store.sync()
        assertEquals(1, store.load()?.index)
        assertEquals(42_000L, store.load()?.positionMs)
    }

    /** Signing out throws the queue away at once; the player still has it, and its last words are not to bring it back. */
    @Test fun theQueueOfAnAccountOnItsWayOutIsNotSavedAgain() {
        choose()
        main.idle()
        accountLifecycle.invalidate()
        try {
            store.clear()
            ReflectionHelpers.callInstanceMethod<Unit>(service, "savePlayback")
            assertNull(store.load())
        } finally { PlaybackService.authenticatedAccount() }
        ReflectionHelpers.callInstanceMethod<Unit>(service, "savePlayback")
        assertEquals("of whoever is in, as ever", tracks.map { it.uri }, store.load()?.tracks?.map { it.uri })
    }

    // ------------------------------------------------------------------ sequences at random

    /**
     * A Soloist that behaves as one is known to, in steps of 200 ms: with no
     * network it plays what it has in memory, runs dry, says one of the words
     * it may say then, and goes on by itself, or lets the song go, or neither,
     * once the network is back. It takes the app's commands from its channel
     * and from the account, and has a volume of its own that a PC can see.
     */
    private inner class ActingSoloist(private val dice: java.util.Random) {
        private val songMs = 200_000L
        private val gaveUp = -2L
        val whenDry = listOf("buffering", "paused", "idle")[dice.nextInt(3)]
        val goesOn = dice.nextBoolean()
        val signsOut = dice.nextInt(3) == 0
        val letsGo = dice.nextInt(4) == 0
        val hasTheNext = dice.nextBoolean()

        /** Whether this phone's network brings anything, whatever Android says of it. */
        @Volatile var reached = true
            private set
        @Volatile private var over = false
        @Volatile private var step = 0L

        var song = 3
            private set
        private var at = 5_000L
        private var memoryTo = 60_000L
        private var status = "playing"
        private var signedIn = true
        private var lost = false
        private var pcWantsIt = false
        private var dryAt = -1L
        private var backAt = -1L
        private var runs = 1
        private var signsInAt = -1L
        private var read = 0
        private val now get() = step * 200

        /** What a PC sees of the phone's volume. */
        var volume = 0
            private set
        var heardMs = 0L
            private set
        val story = StringBuilder()
        fun note(what: String) { story.append("\n   ${now / 1000.0}s $what") }

        /** Its sound gets out of the phone. */
        val sounds get() = status == "playing" && !lost && (reached || at < memoryTo) &&
            !ReflectionHelpers.getField<Boolean>(link.soloist.audioBridge, "focusBlocked") && phone.engine.mayBeHeard()
        val seenByAPc get() = reached && signedIn && !lost

        /** A Play is on its way through the account. */
        @Volatile var asked = false
            private set

        /** It gets there: with a dead network it hangs for eight seconds, and fails. */
        fun reachedByAPlay(): Boolean {
            if (!networkHere) return false
            val since = step
            asked = true
            while (!reached && step - since < 40 && networkHere && !over) Thread.sleep(1)
            asked = false
            return reached
        }

        private fun item() = """"item":{"uri":"${playlist[song].uri}","decorations":{"playback":{"duration_ms":200000}}}"""
        fun says() = phone.says("""{"type":"playback_state","status":"$status","volume":$volume,${if (lost) "" else item() + ","}""" +
            """"position":{"position_ms":$at,"timestamp_ms":${System.currentTimeMillis()},"speed":${if (status == "playing") 1 else 0}}}""")
        fun changes() {
            phone.says("""{"type":"track_changed",${item()}}""")
            phone.says("""{"type":"playback_changed","status":"$status"}""")
        }
        private fun becomes(what: String) { status = what; phone.says("""{"type":"playback_changed","status":"$status"}""") }
        private fun signs(on: Boolean) { signedIn = on; phone.says("""{"type":"auth_state","logged_in":$on,"is_active":true}""") }

        private fun goesTo(index: Int, from: Long = 0) {
            song = index
            at = from
            lost = false
            dryAt = -1
            memoryTo = if (reached || hasTheNext) songMs else 0L
            status = if (at < memoryTo) "playing" else "buffering"
            changes()
        }

        fun network(on: Boolean) {
            if (reached == on) return
            reached = on
            if (on) backAt = now + 1_000 + dice.nextInt(2_500)
            else {
                backAt = -1
                memoryTo = minOf(songMs, at + if (dice.nextBoolean()) songMs else 8_000L)
                if (signsOut) signs(false)
            }
        }

        /** A PC takes the music: Soloist hears of it as soon as it can. */
        fun pcTakesIt() {
            pcWantsIt = true
            if (reached) leavesItToThePc()
        }
        private fun leavesItToThePc() {
            pcWantsIt = false
            lost = true
            status = "idle"
            phone.says("""{"type":"playback_state","status":"idle","is_active":false}""")
        }

        /** Somebody turns the phone's volume from a PC, which has the one Soloist last said. */
        fun volumeFromAPc(percent: Int) = volumeIs(percent)

        /** It is heard on a thread of its own, while the clock here runs a hundred times faster than that one's. */
        private fun volumeIs(percent: Int) {
            volume = percent
            phone.says("""{"type":"volume_changed","volume":$percent}""")
            Thread.sleep(10)
        }

        fun obeys() {
            while (read < phone.sent.size) {
                val command = phone.sent[read++]
                fun number(name: String) = Regex("$name\":(\\d+)").find(command)!!.groupValues[1].toLong()
                when {
                    "get_state" in command -> says()
                    "set_volume" in command -> volumeIs(number("volume").toInt())
                    lost -> Unit
                    "\"pause\"" in command -> { dryAt = -1; if (status != "idle") becomes("paused") }
                    "\"play\"" in command -> if (status != "idle") { dryAt = -1; becomes(if (reached || at < memoryTo) "playing" else "buffering") }
                    "\"seek\"" in command -> at = number("position_ms")
                    "skip_next" in command -> if (song < playlist.lastIndex) goesTo(song + 1)
                    "skip_prev" in command -> if (song > 0) goesTo(song - 1)
                }
            }
            while (true) {
                val play = requests.poll() ?: break
                val uri = play.uris[play.index]
                note("Play of $uri at ${play.positionMs}")
                goesTo(playlist.indexOfFirst { it.uri == uri }, play.positionMs)
                if (play.paused) becomes("paused")
                says()
            }
        }

        /** The app has started it anew: it has no song, and signs in as soon as it can. */
        private fun isAnew() {
            runs = phone.processes.size
            lost = true
            status = "idle"
            signedIn = false
            signsInAt = now + 1_500
        }

        fun lives() {
            step++
            if (phone.processes.size != runs) isAnew()
            if (reached && signsInAt in 0..now) {
                signsInAt = -1
                if (!signedIn) signs(true)
            }
            if (backAt in 0..now) {
                backAt = -1
                memoryTo = songMs
                if (!signedIn) signs(true)
                when {
                    pcWantsIt -> return leavesItToThePc()
                    dice.nextInt(3) == 0 && status == "buffering" -> { becomes("paused"); says() }
                    letsGo && status != "playing" -> becomes("idle")
                    goesOn && (status == "buffering" || dryAt == gaveUp) -> { dryAt = -1; becomes("playing"); says() }
                }
            }
            when {
                lost -> Unit
                status == "playing" && (reached || at < memoryTo) -> {
                    at += 200
                    if (sounds) { musicGoesOut(); heardMs += 200 }
                    if (at >= songMs) if (song < playlist.lastIndex) goesTo(song + 1) else becomes("idle")
                }
                status == "playing" -> { dryAt = now; becomes("buffering") }
                status == "buffering" && dryAt >= 0 && now - dryAt > 3_000 && !reached -> {
                    dryAt = gaveUp
                    if (whenDry != "buffering") { becomes(whenDry); says() }
                }
            }
            obeys()
        }

        fun ends() { over = true }

        override fun toString() = "Soloist's own word: $status on n$song${if (lost) ", lost" else ""}${if (signedIn) "" else ", signed out"}, " +
            "heard=$sounds runs=${phone.processes.size}"
    }

    /**
     * librespot as player.rs and spirc.rs have it, in steps of 200 ms. It says
     * what it does and no more: a pause is confirmed only of music it has. Of
     * a song it is loading it keeps the pause for when it has it, and of one it
     * could not load it says nothing, nor does a bare play do anything there
     * (L-1). It tries three times, says so each time, and then stays on it.
     */
    private inner class ActingLibrespot(private val songMs: Long, private val reached: () -> Boolean) {
        /** It says once that it loads a song, and then nothing until it has it or gives up: so it does for the key. */
        var saysItOnce = false

        /** The account's repeat is on, whatever this phone's button says. */
        var repeats = false

        /** The lists Spotify has, for one that is named to it and not given song by song. */
        var lists = emptyMap<String, List<String>>()
        var context = ""
            private set

        /** The account's song it has been asked for, until it can read its list; and whether to play it. */
        @Volatile private var asked: Triple<String, String, Long>? = null
        private var askedToPlay = true
        val hasBeenAsked get() = asked != null

        /** As NativeBridge.resumeHere, called from a thread of the player's: refused with no device to take it. */
        fun takesTheAccountsSong(list: String, song: String, position: Long) {
            check(hasADevice) { "no Connect device" }
            askedToPlay = true
            asked = Triple(list, song, position)
        }

        /** A PC chooses this phone for one of its lists, or for the music it had. */
        fun aPcGivesIt(list: String, song: String, play: Boolean, position: Long = 0L) {
            asked = null
            context = list
            uris = lists.getValue(list)
            goesTo(uris.indexOf(song), play, position)
        }

        /** The music has gone to another device. */
        fun letsGo() {
            asked = null
            // One that holds nothing has nothing to say (player.rs, handle_player_stop).
            if (state != "empty") { state = "empty"; says("stopped") }
        }

        /** NativeBridge.playingHere. */
        fun itsWord() = if (state == "empty") "{}" else """{"trackUri":"${song.orEmpty()}","contextUri":"$context",""" +
            """"tracks":[${uris.joinToString(",") { "\"$it\"" }}]}"""

        private var uris = emptyList<String>()
        private var index = -1
        private var at = 0L
        private var memoryTo = 0L
        private var tries = 0
        private var steps = 0
        private var starts = false
        private var backAt = -1
        var state = "empty"
            private set

        /** Its Connect device, gone a while after the network and back with the session a moment after it. */
        var hasADevice = true
            private set
        val sounds get() = state == "playing"
        val song get() = uris.getOrNull(index)
        private val here get() = song in copiesHere || reached()
        var copiesHere = emptyList<String>()

        private fun says(what: String, position: Long = 0L) { local.onEvent(what, song.orEmpty(), position); main.idle() }

        /** Paused when Soloist was heard, behind which it is parked. */
        fun isParked(all: List<String>, which: Int, position: Long) {
            uris = all
            index = which
            at = position
            state = "paused"
            says("paused", at)
        }

        fun load(all: List<String>, which: Int, play: Boolean, position: Long) {
            asked = null
            context = ""
            uris = all
            goesTo(which, play, position)
        }

        private fun goesTo(which: Int, play: Boolean, position: Long) {
            index = which
            at = position
            starts = play
            tries = 0
            loads()
        }

        private fun loads() {
            state = "loading"
            steps = 0
            if (tries == 0 || !saysItOnce) says("loading")
        }

        fun play() {
            askedToPlay = true
            starts = true
            if (state == "paused") { state = "playing"; says("playing", at) }
        }

        fun pause() {
            askedToPlay = false
            starts = false
            if (state == "playing") { state = "paused"; says("paused", at) }
        }

        /** The Connect device's own Next and Previous: a song that was playing, or was to, goes on as such. */
        fun steps(forward: Boolean) {
            val to = if (repeats) (index + if (forward) 1 else uris.size - 1) % uris.size else index + if (forward) 1 else -1
            if (hasADevice && to in uris.indices) goesTo(to, starts, 0L)
        }

        fun lives() {
            steps++
            if (reached()) {
                if (!hasADevice && backAt < 0) backAt = steps + 10
                if (backAt in 0..steps) {
                    backAt = -1
                    hasADevice = true
                    local.onEvent("session", "", dev.lelonio.square.nativecore.NativeBridge.SESSION_CONNECTED)
                    main.idle()
                }
            } else {
                backAt = -1
                if (steps > 25) hasADevice = false
            }
            asked?.takeIf { hasADevice }?.let { (list, song, position) ->
                asked = null
                // With no way to read the list nothing comes of it, and nothing is said.
                if (reached()) aPcGivesIt(list, song, askedToPlay, position)
            }
            // Stopped by the app, for good.
            if (local.playbackState == Player.STATE_IDLE && state != "loading") state = "empty"
            when (state) {
                "loading" -> if (here && steps >= 5) {
                    state = if (starts) "playing" else "paused"
                    memoryTo = if (song in copiesHere) songMs else minOf(songMs, at + 20_000L)
                    says(state, at)
                } else if (steps >= 10) if (++tries < 3) loads() else {
                    state = "stays there"
                    says("unavailable")
                }
                "playing" -> {
                    if (here) memoryTo = minOf(songMs, maxOf(memoryTo, at + 20_000L))
                    at += 200
                    if (steps % 5 == 0) says("position", at)
                    when {
                        at >= songMs -> ends()
                        // A stream that runs out early is loaded again, from there.
                        at >= memoryTo -> { tries = 0; loads() }
                    }
                }
            }
        }

        private fun ends() {
            state = "stays there"
            says("end_of_track")
            // The app may have answered already, with a song of its own ([hasADevice]).
            if (state != "stays there" || !hasADevice) return
            if (index < uris.lastIndex || repeats || local.repeatMode == Player.REPEAT_MODE_ALL) goesTo((index + 1) % uris.size, play = true, position = 0L)
            else { state = "empty"; local.onEvent("stopped", "", 0L); main.idle() }
        }

        override fun toString() = "librespot's own word: $state on ${song?.substringAfterLast(':')}${if (hasADevice) "" else ", no device"}"
    }

    /** The service, an [ActingSoloist], an [ActingLibrespot], the phone's volume, and what must never be. */
    private inner class Sequence(private val seed: Long) {
        private val dice = java.util.Random(seed)
        private val soloist = ActingSoloist(dice)
        private var wrong: String? = null
        private var call: AudioManager.OnAudioFocusChangeListener? = null
        private var twoFor = 0
        private var otherSongFor = 0
        private var wanted = true
        private val button = ButtonWatch { never(it) }

        /** The songs that are on the phone: none, most times. */
        private val copies = playlist.filter { dice.nextInt(3) == 0 }.takeIf { dice.nextInt(3) == 0 }.orEmpty().map { it.uri }

        private val volumes = context.getSystemService(AudioManager::class.java)
        private val loudest = volumes.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        private val volume get() = volumes.getStreamVolume(AudioManager.STREAM_MUSIC)
        private val bridge = dev.lelonio.square.playback.soloist.SoloistVolumeBridge(context, phone.engine,
            dev.lelonio.square.playback.soloist.SoloistAudio(context))
        private var level = 0
        private var raisedTo = 0
        private var raisedFor = 0

        private fun never(what: String) { if (wrong == null) { wrong = what; soloist.note("!!! $what") } }
        private val librespot = ActingLibrespot(200_000L) { networkHere && soloist.reached }
        private val librespotPlays get() = librespot.sounds
        private val sounds: Boolean get() {
            val before = soloist.heardMs
            fun now() = librespotPlays || soloist.heardMs > before
            repeat(10) { step() }
            // Between two songs, a moment longer.
            repeat(15) { if (!now()) step() }
            return now()
        }

        private fun step() {
            soloist.lives()
            main.idleFor(Duration.ofMillis(200))
            phone.scope.testScheduler.advanceTimeBy(200)
            phone.scope.runCurrent()
            Thread.sleep(1) // Soloist's commands leave from a thread of their own
            main.idle()
            soloist.obeys()
            main.idle()
            librespot.lives()
            val handover = ReflectionHelpers.getField<Any?>(service, "soloistTrial") != null
            twoFor = if (librespotPlays && soloist.sounds && !handover) twoFor + 1 else 0
            if (twoFor > 10) never("two musics")
            val shown = front.currentMediaItem?.mediaId
            // While the account is being asked for the new song, over a network that brings nothing, the one before goes on.
            otherSongFor = if (front !== local && soloist.sounds && !soloist.asked && shown != playlist[soloist.song].uri) otherSongFor + 1 else 0
            if (otherSongFor > 25) never("$shown on the screen, ${playlist[soloist.song].uri} in the ears")
            val louder = volume > level
            if (louder && (raisedFor == 0 || volume > raisedTo)) never("the volume went from $level to $volume by itself")
            level = volume
            if (raisedFor > 0) raisedFor--
            if (front === local) button.looks(wanted && call == null, librespot.sounds) else button.forgets()
            tells()
        }

        /** For whoever reads the story of one that fell. */
        private fun tells() {
            val word = "${if (front === local) "librespot" else "Soloist"} in front, on ${front.currentMediaItem?.mediaId?.substringAfterLast(':')}, " +
                "wants=${front.playWhenReady} missing=${NetworkWait.missing.value}; ${if (front === local) "$librespot; " else ""}$soloist, volume $volume"
            if (word != told) soloist.note("     $word")
            told = word
        }
        private var told = ""

        private fun starts() {
            ReflectionHelpers.setField(link, "isDownloaded", { uri: String -> uri in copies })
            bindCallbacks()
            librespot.copiesHere = copies
            acting = librespot
            librespot.isParked(tracks.map { it.uri }, 1, 1_000L)
            level = volume
            bridge.start()
            front.setMediaItems(playlist.map { it.toQueueItem("spotify:playlist:long", asContext = true) }, 3, 5_000L)
            front.play()
            main.idle()
            pumpUntil { requests.isNotEmpty() }
            requests.clear()
            accountTakesMs = 300
            accountReached = { networkHere && soloist.reached }
            playReached = soloist::reachedByAPlay
            soloist.changes()
            soloist.says()
            main.idle()
            soloist.note("dry=${soloist.whenDry} goesOn=${soloist.goesOn} signsOut=${soloist.signsOut} letsGo=${soloist.letsGo} hasTheNext=${soloist.hasTheNext} copies=$copies")
        }

        private fun ends() {
            acting = null
            soloist.ends()
            bridge.stop()
            accountReached = { true }
            playReached = null
        }

        private fun network(what: Int) {
            when (what) {
                0 -> { soloist.note("no network"); soloist.network(false); networkIs(nothing) }
                1 -> { soloist.note("mobile data"); networkIs(mobile); soloist.network(true) }
                2 -> { soloist.note("the Wi-Fi"); networkIs(wifi); soloist.network(true) }
                else -> { soloist.note("the network brings nothing, and Android does not know"); soloist.network(false) }
            }
            theServiceIsTold()
        }

        private fun callComes() {
            soloist.note("a call")
            call = focusListener.also { it.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) }
        }

        private fun callEnds() {
            val listener = call ?: return
            soloist.note("the call ends")
            call = null
            listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        }

        private fun somebodyTurnsTheVolume() {
            val to = dice.nextInt(loudest) + 1
            when (dice.nextInt(3)) {
                0 -> { soloist.note("the keys: $to"); volumes.setStreamVolume(AudioManager.STREAM_MUSIC, to, 0) }
                1 -> {
                    // Android goes to the headphones' own volume, and says nothing of it.
                    soloist.note("other headphones: $to")
                    shadowOf(volumes).setStreamVolume(to)
                    shadowOf(volumes).addOutputDevice(org.robolectric.shadows.AudioDeviceInfoBuilder.newBuilder()
                        .setType(android.media.AudioDeviceInfo.TYPE_USB_HEADSET).build(), true)
                }
                else -> {
                    if (!soloist.seenByAPc) return
                    val percent = dice.nextInt(101)
                    soloist.note("a PC turns it from ${soloist.volume} to $percent, phone at $volume")
                    if (percent > soloist.volume) {
                        raisedTo = dev.lelonio.square.playback.soloist.SoloistVolume.indexFor(percent, loudest)
                        raisedFor = 25
                    }
                    soloist.volumeFromAPc(percent)
                    return
                }
            }
            context.contentResolver.notifyChange(android.provider.Settings.System.CONTENT_URI, null)
            level = volume
            raisedFor = 0
        }

        /** Whatever has happened, forty seconds of peace put it right. */
        private fun peace() {
            callEnds()
            accountAnswers = true
            network(1)
            soloist.note("peace")
            repeat(200) { step() }
        }

        /** The listener, the network, the telephone and the account do as they like; then there is peace. Four times. */
        fun anythingHappens(): String? = played {
            repeat(4) {
                repeat(2 + dice.nextInt(7)) {
                    when (dice.nextInt(18)) {
                        0, 1 -> network(0)
                        2 -> network(1)
                        3 -> network(2)
                        4, 5 -> network(3)
                        6 -> if (call == null) { soloist.note("Pause"); wanted = false; sessionPlayer.pause() }
                        7, 8 -> if (call == null) { soloist.note("Play"); wanted = true; sessionPlayer.play() }
                        9 -> if (call == null && wanted && sessionPlayer.hasNextMediaItem()) {
                            soloist.note("Next")
                            if (front is SoloistPlayer && dice.nextInt(3) != 0) inOrder()
                            sessionPlayer.seekToNextMediaItem()
                        }
                        10, 11 -> if (call == null && wanted) callComes()
                        12 -> callEnds()
                        13 -> { accountAnswers = dice.nextInt(3) != 0; soloist.note("the account answers: $accountAnswers") }
                        14 -> { accountTakesMs = listOf(300L, 1_500L, 4_000L)[dice.nextInt(3)]; soloist.note("in $accountTakesMs ms") }
                        15, 16 -> somebodyTurnsTheVolume()
                    }
                    main.idle()
                    repeat(1 + dice.nextInt(30)) { step() }
                    if (wrong != null) return@played
                }
                peace()
                val heard = sounds
                val listOver = soloist.song == playlist.lastIndex || !front.hasNextMediaItem()
                if (wanted && !heard && !listOver) never("silence, with the music wanted")
                if (!wanted && heard) never("music, after a pause")
                if (wrong != null) return@played
            }
        }

        /** Nobody touches the phone any more, and somewhere in there a PC takes the music. It keeps it. */
        fun aPcTakesTheMusic(): String? = played {
            val then = 1 + dice.nextInt(8)
            repeat(10) { turn ->
                if (turn == then) {
                    if (front === local) return@played // the music was librespot's: another story, for other tests
                    soloist.note("a PC takes the music")
                    soloist.pcTakesIt()
                    pcIsNamed(playing = true)
                    handback.clear()
                }
                when (dice.nextInt(9)) {
                    0, 1 -> network(0)
                    2, 3 -> network(1)
                    4 -> network(3)
                    5 -> if (call == null) callComes()
                    6 -> callEnds()
                }
                main.idle()
                repeat(1 + dice.nextInt(40)) { step() }
            }
            peace()
            if (sounds || handback.any { "true" in it }) never("the PC's music was taken back")
        }

        private fun played(what: () -> Unit): String? {
            try { starts(); what() } finally { ends() }
            return wrong?.let { "sequence $seed: $it${soloist.story}" }
        }
    }

    /** What the network's own callback tells the service on a phone. */
    private fun theServiceIsTold() {
        ReflectionHelpers.callInstanceMethod<Unit>(service, "onNetworkWorks",
            ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, networkHere))
        main.idle()
    }

    /** The button tells the truth: a pause is on it within three seconds, with no word of a wait, and so is a Play. */
    private inner class ButtonWatch(private val never: (String) -> Unit) {
        private var pausedFor = 0
        private var playingFor = 0
        private var silentFor = 0
        fun forgets() { pausedFor = 0; playingFor = 0; silentFor = 0 }
        fun looks(wanted: Boolean, sounds: Boolean) {
            crashes.firstOrNull()?.let { never("the app closes: $it at ${it.stackTrace.firstOrNull { at -> "square" in at.className }}") }
            pausedFor = if (!wanted && (front.playWhenReady || NetworkWait.missing.value != null)) pausedFor + 1 else 0
            silentFor = if (front.isPlaying && !sounds) silentFor + 1 else 0
            playingFor = if (sounds && !front.playWhenReady) playingFor + 1 else 0
            if (pausedFor > 15) never("paused, and the button says that it plays (missing=${NetworkWait.missing.value})")
            if (silentFor > 15) never("the button says that it plays, and nothing sounds")
            if (playingFor > 15) never("music, with the button on Play")
        }
    }

    /**
     * librespot alone, with no Soloist: short songs, so that most of what
     * happens happens between two of them, where the engine says nothing of a
     * pause. The listener has only the button, and touches it when it does not
     * say what they want (L-1, 22/12).
     */
    private inner class LibrespotSequence(private val seed: Long) {
        private val dice = java.util.Random(seed)
        private var reached = true
        private var step = 0
        private var wrong: String? = null
        private var wanted = true
        private var call: AudioManager.OnAudioFocusChangeListener? = null
        private val story = StringBuilder()
        private var told = ""
        private val button = ButtonWatch(::never)
        private val engine = ActingLibrespot(15_000L) { networkHere && reached }
        private fun note(what: String) { story.append("\n   ${step / 5.0}s $what") }
        private fun never(what: String) { if (wrong == null) { wrong = what; note("!!! $what") } }

        private fun step() {
            step++
            main.idleFor(Duration.ofMillis(200))
            engine.lives()
            button.looks(wanted && call == null, engine.sounds)
            val word = "on ${front.currentMediaItem?.mediaId?.substringAfterLast(':')}, the button=${if (front.playWhenReady) "Pause" else "Play"} " +
                "state=${front.playbackState} missing=${NetworkWait.missing.value}; $engine"
            if (word != told) note("     $word")
            told = word
        }

        private fun network(android: Boolean, brings: Boolean) {
            note("Android says ${if (android) "a network" else "no network"}, and it brings ${if (brings) "music" else "nothing"}")
            networkHere = android
            reached = brings
            theServiceIsTold()
        }

        /** The button is touched when it does not say what is wanted. */
        private fun wants(music: Boolean) {
            note(if (music) "Play" else "Pause")
            wanted = music
            if (front.playWhenReady != music) sessionPlayer.togglePlay()
        }

        private fun callEnds() {
            val listener = call ?: return
            note("the call ends")
            call = null
            listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        }

        fun anythingHappens(): String? {
            observeSoloist()
            bindCallbacks()
            accountReached = { networkHere && reached }
            engine.copiesHere = playlist.filter { dice.nextInt(4) == 0 }.map { it.uri }
            acting = engine
            try {
                val list = List(12) { playlist[it % playlist.size] }
                local.setMediaItems(list.map { it.toQueueItem("spotify:playlist:long", asContext = true) }, 0, 0L)
                local.repeatMode = Player.REPEAT_MODE_ALL
                sessionPlayer.play()
                main.idle()
                note("copies=${engine.copiesHere}")
                repeat(10) { step() }
                repeat(5) {
                    repeat(2 + dice.nextInt(7)) {
                        when (dice.nextInt(15)) {
                            0, 1, 2 -> network(android = false, brings = false)
                            3 -> network(android = true, brings = true)
                            4 -> network(android = true, brings = false)
                            5, 6, 7 -> if (call == null) wants(false)
                            8, 9 -> if (call == null) wants(true)
                            10 -> if (call == null && sessionPlayer.hasNextMediaItem()) { note("Next"); sessionPlayer.seekToNextMediaItem() }
                            11 -> if (call == null && wanted) {
                                note("a call")
                                call = focusListener.also { it.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) }
                            }
                            12 -> callEnds()
                            13 -> if (call == null && wanted) {
                                note("the headphones are taken off")
                                wanted = false
                                context.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
                            }
                            14 -> { accountAnswers = dice.nextInt(3) != 0; note("the account answers: $accountAnswers") }
                        }
                        main.idle()
                        repeat(1 + dice.nextInt(30)) { step() }
                        if (wrong != null) return@repeat
                    }
                    callEnds()
                    accountAnswers = true
                    network(android = true, brings = true)
                    // What is wanted now, asked for as anybody would: with the button.
                    if (dice.nextInt(3) == 0) wants(true)
                    note("peace")
                    repeat(150) { step() }
                    var heard = false
                    repeat(15) { step(); heard = heard || engine.sounds }
                    if (wanted && !heard) never("silence, with the music wanted")
                    if (!wanted && heard) never("music, after a pause")
                    if (wrong != null) return@anythingHappens told()
                }
            } finally {
                acting = null
                accountReached = { true }
            }
            return told()
        }

        private fun told() = wrong?.let { "librespot, sequence $seed: $it$story" }
    }

    private fun librespotSequence(seed: Long) = assertNull(LibrespotSequence(seed).anythingHappens())
    @Test fun librespotSequence1() = librespotSequence(1)
    @Test fun librespotSequence2() = librespotSequence(2)

    /**
     * librespot and a PC (22/12, the fourth review): the PC starts its songs
     * here, hands its music over, playing or paused, takes it, and lets go of
     * it, which leaves the account's last song on the screen, for a Play to
     * take here. The lists come before the music, after it, or never; the
     * engine says each time that it loads, or once and no more. And Pause,
     * Play, Next, calls, headphones and a network that comes and goes.
     *
     * The button says what is heard, or waited for; a touch of it does
     * something; the time runs with the music, and not without; the song on
     * the screen is the one in the ears, once its list has been read.
     */
    private inner class PcSequence(private val seed: Long) {
        private val dice = java.util.Random(seed)
        private var reached = true
        private var step = 0
        private var wrong: String? = null
        private var wanted = true
        private var call: AudioManager.OnAudioFocusChangeListener? = null
        private val story = StringBuilder()
        private var told = ""
        private val button = ButtonWatch(::never)
        private val engine = ActingLibrespot(15_000L) { online }
        private val online get() = networkHere && reached
        private fun note(what: String) { story.append("\n   ${step / 5.0}s $what") }
        private fun never(what: String) { if (wrong == null) { wrong = what; note("!!! $what") } }

        private fun songs(vararg names: String) = names.map { CatalogTrack("spotify:track:$it", it, "Artist") }

        /** The PC's lists: one of songs of its own, one that has a song of this phone's too, and one single song. */
        private val lists = mapOf(
            "spotify:playlist:pc1" to songs("a1", "a2", "a3"),
            "spotify:playlist:pc2" to songs("b1", "n2", "b3", "a2"),
            "spotify:playlist:pc3" to songs("c1"),
        )
        private val names = (lists.values.flatten() + playlist).associateBy { it.uri }

        /** What is being read, when it is answered, and with what. A read begun with no network gives up in the end. */
        private inner class Read(val at: Int, val givesUp: Int, val answer: kotlinx.coroutines.CompletableDeferred<List<CatalogTrack>>, val songs: List<CatalogTrack>)
        private val reading = java.util.concurrent.CopyOnWriteArrayList<Read>()
        @Volatile private var slow = 0
        private var peace = false
        private suspend fun reads(songs: List<CatalogTrack>): List<CatalogTrack> {
            val answer = kotlinx.coroutines.CompletableDeferred<List<CatalogTrack>>()
            reading += Read(step + slow, step + 150, answer, songs)
            return answer.await()
        }

        /** What the account says of the other devices, and what the PC is on. */
        private val said = MutableStateFlow(RemoteConnect.Projection(null, RemoteQueue(), null))
        private var pc: Pair<String, String>? = null
        private val pcHasIt get() = pc != null
        private var otherSongFor = 0
        private var otherButtonFor = 0
        private var elsewhereFor = 0
        private var runsFor = 0
        private var lastPlace = 0L
        private var lastSong: String? = null
        private var touchedAt = -1

        /** A PC has started a song here, not heard yet. The engine does not say whether it will play: the button may not know. */
        private var pcsWish = false

        /** A list could not be read: what sounds has no name here, until another song begins. */
        private var gaveUp = false

        private fun accountSays(playback: RemotePlayback?) {
            said.value = RemoteConnect.Projection(playback, RemoteQueue(), dev.lelonio.square.data.SpotifyNetworkPolicy.capture(),
                elsewhere = playback != null, activeDeviceId = playback?.deviceId)
            main.idle()
        }

        private fun words(list: String, song: String, device: String, playing: Boolean, at: Long, named: Boolean = true) = RemotePlayback(
            device, "", song, if (named) names.getValue(song).name else "", if (named) "Artist" else "", "", "", list, at, 15_000L,
            playing = playing, shuffle = false, repeatContext = false, repeatTrack = false)

        private fun step() {
            step++
            main.idleFor(Duration.ofMillis(200))
            ReflectionHelpers.getField<java.util.concurrent.ExecutorService>(local, "remoteCommands").submit { }.get()
            engine.lives()
            for (read in reading) {
                val songs = if (online && (step >= read.at || peace)) read.songs else if (step >= read.givesUp) emptyList() else continue
                reading -= read
                if (songs.isEmpty()) gaveUp = true
                read.answer.complete(songs)
            }
            // The reading leaves from threads of its own.
            repeat(2) { main.idle(); Thread.sleep(1) }
            main.idle()
            looks()
            val word = "on ${front.currentMediaItem?.mediaId?.substringAfterLast(':')} at ${front.currentPosition}, " +
                "the button=${if (front.playWhenReady) "Pause" else "Play"}${if (local.isRemotePlayback) " (PC)" else ""} " +
                "state=${front.playbackState} missing=${NetworkWait.missing.value}; $engine${if (reading.isEmpty()) "" else "; reading"}"
            if (word.replace(Regex(" at \\d+"), "") != told.replace(Regex(" at \\d+"), "")) note("     $word")
            told = word
        }

        private fun looks() {
            if (engine.sounds && pcsWish) { pcsWish = false; wanted = true }
            if (pcsWish) wanted = front.playWhenReady
            val wants = wanted && call == null
            val shown = front.currentMediaItem?.mediaId
            // The PC's music on the screen for as long as it has it, and no longer.
            elsewhereFor = if (local.isRemotePlayback != pcHasIt) elsewhereFor + 1 else 0
            if (elsewhereFor > 15) never(if (pcHasIt) "the PC plays, and the screen does not say it" else "a PC that has let go is still on the screen")
            if (pcHasIt || local.isRemotePlayback) {
                button.forgets(); otherButtonFor = 0; otherSongFor = 0; runsFor = 0; touchedAt = -1
                if (pcHasIt && engine.sounds) otherSongFor++
                return
            }
            button.looks(wants, engine.sounds)
            otherButtonFor = if (wants && !front.playWhenReady) otherButtonFor + 1 else 0
            if (otherButtonFor > 15) never("music is wanted, and the button says Play")
            if (touchedAt >= 0 && step - touchedAt >= 5) {
                if (front.playWhenReady != wants) never("a touch of the button did nothing")
                touchedAt = -1
            }
            val place = front.currentPosition
            runsFor = if (!engine.sounds && shown == lastSong && place > lastPlace) runsFor + 1 else 0
            if (runsFor > 15) never("the time runs, and nothing sounds")
            lastPlace = place
            lastSong = shown
            otherSongFor = if (engine.sounds && shown != engine.song && !gaveUp && reading.isEmpty()) otherSongFor + 1 else 0
            // A Next is given eight seconds to land, and until then the screen has the song that was asked for.
            if (otherSongFor > 45) never("$shown on the screen, ${engine.song} in the ears")
            // The account's own last song, asked for by the button under it: it stays there while it comes.
            if (engine.sounds || !wants) taken = null
            if (taken != null && shown != taken) never("$taken was asked for, and $shown is on the screen")
        }

        private fun network(android: Boolean, brings: Boolean) {
            note("Android says ${if (android) "a network" else "no network"}, and it brings ${if (brings) "music" else "nothing"}")
            networkHere = android
            reached = brings
            theServiceIsTold()
        }

        private fun wants(music: Boolean) {
            note(if (music) "Play" else "Pause")
            // Under a button that says Play there is nothing to pause yet: whoever hears the PC's song will.
            if (!music && pcsWish && !front.playWhenReady) return
            pcsWish = false
            wanted = music
            if (front.playWhenReady != music) {
                if (music && lastSaid && engine.state == "empty") taken = front.currentMediaItem?.mediaId
                sessionPlayer.togglePlay()
                touchedAt = step
            }
        }
        private var taken: String? = null

        /** The last word of the account was of a PC that let go. */
        private var lastSaid = false

        private fun callEnds() {
            val listener = call ?: return
            note("the call ends")
            call = null
            listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        }

        /** How long the next lists take: at once, some seconds, or longer than anybody waits. */
        private fun listsTake() {
            slow = when (dice.nextInt(4)) { 0 -> 0; 1 -> 1 + dice.nextInt(5); 2 -> 5 + dice.nextInt(60); else -> 200 }
        }

        private fun aPcStartsASong() {
            listsTake()
            val (list, songs) = lists.entries.toList()[dice.nextInt(lists.size)]
            val song = songs[dice.nextInt(songs.size)].uri
            note("a PC starts ${song.substringAfterLast(':')} of ${list.substringAfterLast(':')} here, its list in $slow")
            pcsWish = true
            taken = null
            lastSaid = false
            touchedAt = -1
            gaveUp = false
            engine.aPcGivesIt(list, song, play = true)
        }

        private fun aPcHandsItOver() {
            val (list, song) = pc ?: return
            listsTake()
            val play = dice.nextBoolean()
            val at = 1_000L + dice.nextInt(10_000)
            val firstTheAccount = dice.nextBoolean()
            note("the PC hands its music over${if (play) "" else ", paused"}, the ${if (firstTheAccount) "account" else "engine"} first, its list in $slow")
            pc = null
            connectOwner = null
            gaveUp = false
            pcsWish = play
            wanted = false
            val here = { inTheService("adoptRemoteQueue", words(list, song, "", play, at), accountLifecycle.generation) }
            if (firstTheAccount) { accountSays(null); here(); if (dice.nextBoolean()) step() }
            engine.aPcGivesIt(list, song, play, at)
            if (!firstTheAccount) { if (dice.nextBoolean()) step(); accountSays(null); here() }
            // That it comes paused only the account and the song itself know: with no network to bring it, the app does not.
            if (!play) repeat(8) { step() }
        }

        private fun aPcTakesIt() {
            val (list, songs) = lists.entries.toList()[dice.nextInt(lists.size)]
            val song = songs[dice.nextInt(songs.size)].uri
            val named = dice.nextInt(3) != 0
            listsTake()
            note("a PC takes the music, on ${song.substringAfterLast(':')} of ${list.substringAfterLast(':')}${if (named) "" else ", with no name"}")
            wanted = false
            pcsWish = false
            taken = null
            pc = list to song
            connectOwner = "pc"
            ownerPlays = true
            val firstTheAccount = dice.nextBoolean()
            // A name that is slow to come holds the screen back: that one is for another test.
            if (!named) slow = 0
            if (firstTheAccount) accountSays(words(list, song, "pc", true, 3_000L, named))
            if (dice.nextBoolean()) step()
            engine.letsGo()
            if (!firstTheAccount) accountSays(words(list, song, "pc", true, 3_000L, named))
        }

        private fun aPcLetsGo() {
            note("the PC lets go")
            pc = null
            connectOwner = null
            wanted = false
            touchedAt = -1
            lastSaid = true
            accountSays(null)
        }

        fun anythingHappens(): String? {
            observeSoloist()
            bindCallbacks()
            accountReached = { online }
            engine.copiesHere = names.keys.filter { dice.nextInt(5) == 0 }
            engine.saysItOnce = dice.nextBoolean()
            engine.repeats = true
            engine.lists = lists.mapValues { (_, songs) -> songs.map { it.uri } }
            acting = engine
            val context: suspend (String) -> List<CatalogTrack> = { uri -> reads(lists[uri].orEmpty()) }
            val named: suspend (List<String>, dev.lelonio.square.data.SpotifyNetworkPolicy.Permit?) -> List<CatalogTrack> =
                { uris, _ -> reads(uris.mapNotNull(names::get)) }
            ReflectionHelpers.setField(service, "songsOf", context)
            ReflectionHelpers.setField(service, "songsNamed", named)
            ReflectionHelpers.setField(service, "engineSays", { engine.itsWord() } as () -> String)
            ReflectionHelpers.callInstanceMethod<Unit>(service, "followElsewhere",
                ReflectionHelpers.ClassParameter.from(kotlinx.coroutines.flow.Flow::class.java, said))
            try {
                val list = List(6) { playlist[it % playlist.size] }
                local.setMediaItems(list.map { it.toQueueItem("spotify:playlist:long", asContext = true) }, 0, 0L)
                local.repeatMode = Player.REPEAT_MODE_ALL
                sessionPlayer.play()
                main.idle()
                note("copies=${engine.copiesHere.map { it.substringAfterLast(':') }} saysItOnce=${engine.saysItOnce}")
                repeat(10) { step() }
                repeat(5) {
                    repeat(3 + dice.nextInt(7)) {
                        val connected = online && engine.hasADevice && call == null
                        when (dice.nextInt(20)) {
                            0, 1 -> network(android = false, brings = false)
                            2, 3 -> network(android = true, brings = true)
                            4 -> network(android = true, brings = false)
                            5, 6, 7 -> if (call == null && !pcHasIt) wants(false)
                            8, 9, 10 -> if (call == null && !pcHasIt) wants(true)
                            11 -> if (call == null && !pcHasIt && sessionPlayer.hasNextMediaItem()) { note("Next"); taken = null; sessionPlayer.seekToNextMediaItem() }
                            12 -> if (call == null && wanted && !pcsWish) {
                                note("a call")
                                call = focusListener.also { it.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) }
                            } else callEnds()
                            13 -> if (call == null && wanted && !pcsWish) {
                                note("the headphones are taken off")
                                wanted = false
                                RuntimeEnvironment.getApplication().sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
                            }
                            14, 15 -> if (connected && !pcHasIt) aPcStartsASong()
                            16, 17 -> if (connected) { if (pcHasIt) aPcLetsGo() else aPcTakesIt() }
                            18 -> if (connected) aPcHandsItOver()
                            19 -> { accountAnswers = dice.nextInt(3) != 0; note("the account answers: $accountAnswers") }
                        }
                        main.idle()
                        repeat(1 + dice.nextInt(30)) { step() }
                        if (wrong != null) return@anythingHappens told()
                    }
                    callEnds()
                    accountAnswers = true
                    network(android = true, brings = true)
                    if (pcHasIt && dice.nextBoolean()) { repeat(20) { step() }; aPcLetsGo(); repeat(5) { step() } }
                    if (!pcHasIt && dice.nextInt(3) == 0) wants(true)
                    note("peace")
                    peace = true
                    repeat(150) { step() }
                    var heard = false
                    repeat(15) { step(); heard = heard || engine.sounds }
                    if (pcHasIt && heard) never("two musics, here and on the PC")
                    if (!pcHasIt && wanted && !heard) never("silence, with the music wanted")
                    if (!wanted && heard) never("music, after a pause")
                    if (wrong != null) return@anythingHappens told()
                    peace = false
                }
            } finally {
                acting = null
                accountReached = { true }
            }
            return told()
        }

        private fun told() = wrong?.let { "librespot and a PC, sequence $seed: $it$story" }
    }

    private fun pcAndLibrespot(seed: Long) = assertNull(PcSequence(seed).anythingHappens())

    /**
     * The first eight fell before the fourth review: a time that ran with no music, music with the button on Play, a
     * touch that did nothing, a song on the screen and another in the ears. The others while that was being put right.
     */
    @Test fun pcAndLibrespot6() = pcAndLibrespot(6)
    @Test fun pcAndLibrespot13() = pcAndLibrespot(13)
    @Test fun pcAndLibrespot26() = pcAndLibrespot(26)
    @Test fun pcAndLibrespot33() = pcAndLibrespot(33)
    @Test fun pcAndLibrespot41() = pcAndLibrespot(41)
    @Test fun pcAndLibrespot80() = pcAndLibrespot(80)
    @Test fun pcAndLibrespot83() = pcAndLibrespot(83)
    @Test fun pcAndLibrespot119() = pcAndLibrespot(119)
    @Test fun pcAndLibrespot249() = pcAndLibrespot(249)
    @Test fun pcAndLibrespot387() = pcAndLibrespot(387)
    @Test fun pcAndLibrespot448() = pcAndLibrespot(448)
    @Test fun pcAndLibrespot2559() = pcAndLibrespot(2_559)
    @Test fun pcAndLibrespot3649() = pcAndLibrespot(3_649)
    @Test fun pcAndLibrespot60009() = pcAndLibrespot(60_009)
    @Test fun anotherPcAndLibrespotSequence() = pcAndLibrespot(java.lang.Long.getLong("sequence", 1L))

    /** These fell before L-1 was put right: a button on Pause for good, with a word of a wait and without, and silence. */
    @Test fun librespotSequence9() = librespotSequence(9)
    @Test fun librespotSequence13() = librespotSequence(13)
    @Test fun librespotSequence14() = librespotSequence(14)
    @Test fun librespotSequence16() = librespotSequence(16)
    @Test fun librespotSequence18() = librespotSequence(18)
    @Test fun librespotSequence25() = librespotSequence(25)
    @Test fun anotherLibrespotSequence() = librespotSequence(java.lang.Long.getLong("sequence", 11L))

    /**
     * The network, calls, Play, Pause, Next, a slow account, the volume keys and
     * a PC's slider, in any order. Never silence with the music wanted and a
     * network to bring it, never two musics, never a song on the screen and
     * another in the ears, never a volume that goes up with nobody turning it up,
     * never music after a pause (D-1, 22/12: found by the reviewer in this way).
     *
     * The same sequences each time, a minute in all. For others, by hand:
     * `-Dsequence=<number>` with [anotherSequence] and [anotherPcSequence], or
     * [anotherLibrespotSequence] and [anotherPcAndLibrespotSequence]; the
     * message of one that falls tells its story. What is not here: a step that
     * Soloist does not take (D-7).
     */
    private fun sequence(seed: Long) = leavingHome { assertNull(Sequence(seed).anythingHappens()) }
    private fun pcSequence(seed: Long) = leavingHome { assertNull(Sequence(seed).aPcTakesTheMusic()) }

    @Test fun sequence1() = sequence(1)
    @Test fun sequence2() = sequence(2)
    @Test fun sequence3() = sequence(3)
    @Test fun sequence4() = sequence(4)
    @Test fun sequence5() = sequence(5)
    @Test fun sequence6() = sequence(6)
    @Test fun sequence7() = sequence(7)
    @Test fun sequence8() = sequence(8)
    @Test fun sequence9() = sequence(9)
    @Test fun sequence10() = sequence(10)
    @Test fun sequence11() = sequence(11)

    /** These fell before: D-1 in the first three, D-2 in the next, D-4 in the last. */
    @Test fun sequence114() = sequence(114)
    @Test fun sequence281() = sequence(281)
    @Test fun sequence331() = sequence(331)
    @Test fun sequence59() = sequence(59)
    @Test fun sequence73() = sequence(73)
    @Test fun sequence376() = sequence(376)
    @Test fun sequence1031() = sequence(1_031)

    /** And these: Soloist that starts over with nothing playing, in a call or before a Play, and a network that blinks. */
    @Test fun sequence28() = sequence(28)
    @Test fun sequence1153() = sequence(1_153)
    @Test fun sequence30328() = sequence(30_328)

    @Test fun pcSequence1() = pcSequence(1)
    @Test fun pcSequence2() = pcSequence(2)
    @Test fun pcSequence3() = pcSequence(3)
    @Test fun pcSequence4() = pcSequence(4)
    @Test fun pcSequence5() = pcSequence(5)
    @Test fun pcSequence6() = pcSequence(6)
    @Test fun pcSequence7() = pcSequence(7)
    @Test fun pcSequence8() = pcSequence(8)
    /** This failed before a correction of 23/12: «The song does not load» stayed over a PC's song. */
    @Test fun pcSequence219009() = pcSequence(219_009)

    @Test fun anotherSequence() = sequence(java.lang.Long.getLong("sequence", 12L))
    @Test fun anotherPcSequence() = pcSequence(java.lang.Long.getLong("sequence", 9L))
}
