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
    class Host : Application(), CoreHost { override val qualityIsAutomatic = false }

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
    private val handback = mutableListOf<String>()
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

    @Before fun setup() {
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
            onSpeedAndPitch = { _, _ -> }, fadeOutThen = { it() }, fadeIn = {},
            onPlaybackActive = {}, onDuckReverb = {},
            loadQueueCommand = { _, index, play, at, _, _, _ ->
                handback += "load $index $play $at"
                check(play || connectOwner == null) { "another device has playback" }
                loads++
                lastLoad = index to play
            },
            playCommand = { localPlays++ }, pauseCommand = { pauses++ }, refreshRemoteState = {},
            queueIsAdopted = { true }, nativeQueueSnapshot = { "{}" },
            elsewhereCommand = { connectOwner != null }, elsewhereDevice = { connectOwner },
            takeOverCommand = { reclaims++; handback += "takeOver" },
        ).also { it.shutdownEngineOnRelease = false }
        ReflectionHelpers.setField(service, "container", app)
        ReflectionHelpers.setField(service, "playbackStore", store)
        ReflectionHelpers.setField(service, "player", local)
        ReflectionHelpers.setField(service, "librespot", local)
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
        try {
            // Cancellation resumes the trial cleanup on Main. Keep the fake
            // installed through its finally block, including keepSounding(false).
            main.idle()
            val cleanup = ReflectionHelpers.getField<kotlinx.coroutines.Job?>(service, "soloistCleanup")
            assertFalse("trial cleanup still pending", cleanup?.isCompleted == false)
        } finally {
            SoloistProcessFlags.switches = switches
        }
    }

    private fun choose() {
        local.setMediaItems(tracks.map { MediaItem.Builder().setMediaId(it.uri).build() }, 1, 1_000L)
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
            anotherDevice = { localDevice -> RemoteConnect.isAnotherDevice(activeDevice, localDevice) })
        ReflectionHelpers.setField(service, "soloistLink\$delegate", lazyOf(link))
        ReflectionHelpers.setField(link, "decision", EngineDecision(SoloistEngineChoice.SOLOIST))
        ReflectionHelpers.setField(link, "sender", object : SoloistQueueSender {
            override fun play(request: SoloistPlayRequest): Boolean {
                requests.offer(request)
                beforePlayReturns()
                return true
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
        ReflectionHelpers.getField<AtomicLong>(link.soloist.audioBridge, "renderedPackets").incrementAndGet()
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

    @Test fun downloadOnWifiReturnsOnMeteringAndStaysLocalUntilNextTrack() {
        startMixed(1)
        networkChanged(wifi.copy(metered = true))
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
            onSpeedAndPitch = { _, _ -> }, fadeOutThen = { it() }, fadeIn = {},
            onPlaybackActive = {}, onDuckReverb = {},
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
        ReflectionHelpers.setField(link, "active", true)
        // Being active, it would go and look for a real Soloist in the background.
        ReflectionHelpers.getField<CoroutineScope>(link, "io").cancel()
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
}
