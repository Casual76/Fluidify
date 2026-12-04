@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.KeyEvent
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaLibraryService
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.auth.TokenStore
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.PlaybackStore
import dev.lelonio.square.data.RemotePlayback
import dev.lelonio.square.data.SavedPlayback
import dev.lelonio.square.playback.soloist.EngineDecision
import dev.lelonio.square.playback.soloist.SoloistEngineChoice
import dev.lelonio.square.playback.soloist.SoloistEntity
import dev.lelonio.square.playback.soloist.SoloistEvent
import dev.lelonio.square.playback.soloist.SoloistPlayRequest
import dev.lelonio.square.playback.soloist.SoloistQueueSender
import dev.lelonio.square.playback.soloist.SoloistPlayer
import kotlinx.coroutines.CoroutineScope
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
    private var loads = 0
    private val queue = PlayQueue()
    private val requests = LinkedBlockingQueue<SoloistPlayRequest>()
    private val switches = SoloistProcessFlags.switches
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
            loadQueueCommand = { _, _, _, _, _, _, _ -> loads++ },
            playCommand = {}, pauseCommand = { pauses++ }, refreshRemoteState = {},
            queueIsAdopted = { true }, nativeQueueSnapshot = { "{}" }, elsewhereCommand = { false },
        ).also { it.shutdownEngineOnRelease = false }
        ReflectionHelpers.setField(service, "container", app)
        ReflectionHelpers.setField(service, "playbackStore", store)
        ReflectionHelpers.setField(service, "player", local)
        ReflectionHelpers.setField(service, "librespot", local)
        SoloistProcessFlags.switches = object : SoloistProcessFlags.Switches {
            override fun keepSounding(on: Boolean) = Unit
            override fun soloistOwns(on: Boolean) = Unit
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
            ReflectionHelpers.callInstanceMethod<Unit>(service, "detachAirPodsPlayer")
        }
        val front = ReflectionHelpers.getField<androidx.media3.common.Player>(service, "player")
        if (front !== local) front.release()
        local.release()
        SoloistProcessFlags.switches = switches
        store.clear()
        main.idle()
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

    private fun observeSoloist() {
        context.applicationInfo.nativeLibraryDir = context.cacheDir.resolve("fixture-native").absolutePath
        link = SoloistLink(context, isDownloaded = { false }, offline = { false })
        ReflectionHelpers.setField(service, "soloistLink\$delegate", lazyOf(link))
        ReflectionHelpers.setField(link, "decision", EngineDecision(SoloistEngineChoice.SOLOIST))
        ReflectionHelpers.setField(link, "sender", object : SoloistQueueSender {
            override fun play(request: SoloistPlayRequest): Boolean = requests.offer(request)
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

    @Test fun aSilentTrialLeavesTheOriginalQueuePlaying() {
        startTrial()
        main.idleFor(Duration.ofMillis(SoloistLink.HANDOVER_MS + 100))
        assertSame(local, front)
        assertEquals(0, pauses)
        assertTrue(local.isLocalPlaybackRequested)
        assertTrue(local.isPlaying)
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
