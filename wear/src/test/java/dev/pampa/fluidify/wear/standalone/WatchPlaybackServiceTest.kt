@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.pampa.fluidify.wear.standalone

import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Looper
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.lelonio.square.data.CatalogTrack
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.link.I12CommandHarness
import dev.pampa.fluidify.wear.link.LinkStatus
import dev.pampa.fluidify.wear.link.WatchState
import dev.pampa.fluidify.wear.playback.ActivePlayback
import dev.pampa.fluidify.wear.playback.PhoneRemote
import dev.pampa.fluidify.wear.playback.PlaybackMode
import dev.pampa.fluidify.wear.protocol.AccountState
import dev.pampa.fluidify.wear.protocol.AckErrors
import dev.pampa.fluidify.wear.protocol.Command
import dev.pampa.fluidify.wear.protocol.CommandAck
import dev.pampa.fluidify.wear.protocol.PlaybackSnapshot
import dev.pampa.fluidify.wear.protocol.PlaybackSource
import dev.pampa.fluidify.wear.protocol.RepeatMode
import dev.pampa.fluidify.wear.protocol.TrackInfo
import dev.pampa.fluidify.wear.testing.NativeBridgeShadow
import dev.pampa.fluidify.wear.testing.QuietFileObserverShadow
import dev.pampa.fluidify.wear.ui.common.ErrorMessages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.shadows.AudioDeviceInfoBuilder
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The watch playing by itself through its real service: what [LocalQueueTest] tries on a player of
 * its own is worth nothing if [WatchPlaybackService] does not hand the queue on, or does not give it
 * to the engine once there is one. Only the native engine is a stand-in ([NativeBridgeShadow]).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], shadows = [NativeBridgeShadow::class, QuietFileObserverShadow::class])
class WatchPlaybackServiceTest {
    private val app: WearApp = ApplicationProvider.getApplicationContext()
    private val main = shadowOf(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val services = mutableListOf<ServiceController<WatchPlaybackService>>()
    private val list = ('a'..'f').map { it.toString() }

    /** The disk takes its time over «slow». */
    private var slow = CountDownLatch(0)

    private val local = LocalControls(app, scope, app.art,
        offlineTracks = { uri -> if (uri == "spotify:playlist:slow") slow.await(20, TimeUnit.SECONDS).let { list.map(::track) }
            else if (uri == "spotify:playlist:p") list.map(::track) else if (uri.startsWith("spotify:track:")) listOf(track(uri.substringAfterLast(':'))) else emptyList() },
        fullyKept = { it.startsWith("spotify:playlist:") || it == "spotify:track:z" },
        prefs = app.standalone.prefs,
        bind = { context ->
            val service = Robolectric.buildService(WatchPlaybackService::class.java).create()
            services += service
            MediaController.Builder(context, token(service.get())).setConnectionHints(WatchPlaybackService.ownHints()).buildAsync()
        },
        memory = app.standalone.queueMemory,
        wait = app.standalone.wait,
        songEnds = app.standalone.songEnds,
        heldByACall = { app.standalone.heldByACall() },
        decisions = app.decisions)

    /** The service gives every controller the one session it has. */
    private fun token(service: WatchPlaybackService) = service.onGetSession(MediaSession.ControllerInfo.createTestOnlyControllerInfo(
        app.packageName, 0, 0, 0, 0, true, android.os.Bundle.EMPTY, true))!!.token

    private val errors = mutableListOf<String>()

    private fun track(name: String) = CatalogTrack("spotify:track:$name", name, "Artist", durationMs = 200_000)

    private fun output(type: Int) = AudioDeviceInfoBuilder.newBuilder().setType(type).build()

    /** What the watch has to play from, with nobody told that it changed. */
    private fun outputsAre(vararg types: Int) =
        shadowOf(app.getSystemService(AudioManager::class.java)).setOutputDevices(types.map(::output))

    @Before fun setUp() {
        NativeBridgeShadow.reset()
        outputsAre(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        // Signed in before: a stored credential's shape, no real account or blob.
        app.standalone.auth.credentialsDir.resolve("reusable").resolve("credentials.json").apply { parentFile!!.mkdirs() }
            .writeText("""{"auth_type":1,"username":"synthetic","auth_data":"AQ=="}""")
        scope.launch { local.errors.collect { errors += it } }
        scope.launch { app.local.errors.collect { errors += it } }
    }

    @After fun tearDown() {
        NativeBridgeShadow.held = false
        local.disconnect()
        services.indices.forEach(::goes)
        settle()
        scope.cancel()
    }

    private val gone = mutableSetOf<Int>()

    /** Nothing holds the service any more, and the system destroys it. */
    private fun goes(at: Int) { if (gone.add(at)) services[at].destroy() }

    private fun settle(until: () -> Boolean = { true }) {
        repeat(300) {
            main.idleFor(Duration.ofMillis(5))
            if (it > 10 && until()) return
            Thread.sleep(10)
        }
        assertTrue("never settled", until())
    }

    private val shown get() = local.nowPlaying.value.snapshot
    private fun song() = shown?.track?.title
    private fun order() = local.queue().items.map { it.title }

    private fun playTheList(at: String) {
        local.playContext("spotify:playlist:p", "spotify:track:$at", label = "Lista")
        settle { shown?.isPlaying == true && song() == at }
    }

    private fun rest() {
        local.setPlaying(false)
        settle { shown?.isPlaying == false }
        main.idleFor(Duration.ofMinutes(3))
        settle { !local.isConnected }
        goes(services.lastIndex)
        settle { NativeBridgeShadow.events == null }
    }

    @Test fun afterARestTheNextServicePlaysTheSameQueueFromTheSameSong() {
        playTheList(at = "b")
        rest()
        val loaded = NativeBridgeShadow.loads.size
        local.setPlaying(true)
        settle { shown?.isPlaying == true }
        assertEquals(2, services.size)
        assertEquals("b", song())
        assertEquals(list, order())
        assertEquals("given to the engine once", loaded + 1, NativeBridgeShadow.loads.size)
    }

    @Test fun afterARestTheShuffledOrderIsTheOneItWasPlaying() {
        playTheList(at = "b")
        local.setShuffle(true)
        settle { shown?.shuffle == true && order() != list || order().first() == "b" }
        val before = order()
        rest()
        local.setPlaying(true)
        settle { shown?.isPlaying == true }
        assertEquals(before, order())
        assertEquals(before, NativeBridgeShadow.loads.last().map { it.substringAfterLast(':') })
        local.setShuffle(false)
        settle { order() == list }
    }

    /** Point 1 of the third review: the list reaches the player while the engine is still starting. */
    @Test fun aListPickedAtRestIsGivenToTheEngineWhenItComes() {
        playTheList(at = "b")
        rest()
        NativeBridgeShadow.held = true
        local.playContext("spotify:playlist:p", "spotify:track:d", label = "Lista")
        settle { services.size == 2 && song() == "d" }
        settle()
        assertFalse(shown!!.isPlaying)
        NativeBridgeShadow.held = false
        settle { shown?.isPlaying == true }
        assertEquals("d", song())
    }

    /** The next song does not load, and the engine has no word for a pause of it: the button must not stay on Pause. */
    @Test fun aPauseWhileTheNextSongDoesNotLoadIsAPause() {
        playTheList(at = "b")
        val engine = NativeBridgeShadow.events!!
        NativeBridgeShadow.silent = true
        engine.onEvent("end_of_track", "spotify:track:b", 0L)
        engine.onEvent("loading", "spotify:track:c", 0L)
        engine.onEvent("unavailable", "spotify:track:c", 0L)
        settle { song() == "c" && shown?.isPlaying == false }
        assertTrue(shown!!.playWhenReady)
        local.togglePlay()
        settle { shown?.playWhenReady == false }
        NativeBridgeShadow.silent = false
        local.togglePlay()
        settle { shown?.isPlaying == true }
        assertEquals("c", song())
    }

    /** The button stays on pause over silence: a line says what is waited for, and then how the wait ended. */
    @Test fun aSongThatDoesNotLoadIsSaidAndSoIsTheEndOfTheWait() {
        playTheList(at = "b")
        val engine = NativeBridgeShadow.events!!
        NativeBridgeShadow.silent = true
        local.playContext("spotify:playlist:p", "spotify:track:c", label = "Lista")
        settle { song() == "c" }
        engine.onEvent("loading", "spotify:track:c", 0L)
        engine.onEvent("unavailable", "spotify:track:c", 0L)
        main.idleFor(Duration.ofSeconds(2))
        val waiting = setOf(R.string.rete_in_attesa, R.string.rete_brano_riprovo)
        settle { app.standalone.wait.words.value in waiting }
        val ended = if (app.standalone.wait.words.value == R.string.rete_in_attesa) R.string.rete_non_tornata
            else R.string.rete_brano_non_caricato
        main.idleFor(Duration.ofMinutes(18))
        settle { !local.isConnected }
        goes(services.lastIndex)
        settle()
        assertEquals(ended, app.standalone.wait.words.value)
        // A new service woken without Play, its queue put back: how the wait ended is still said.
        val before = services.size
        local.setShuffle(true)
        settle { services.size > before }
        settle()
        assertEquals(ended, app.standalone.wait.words.value)
        NativeBridgeShadow.silent = false
        local.setPlaying(true)
        settle { shown?.isPlaying == true }
        assertEquals(null, app.standalone.wait.words.value)
    }

    /** Spotify's own choice after the last song is none of the queue: waited for, it is said the same way. */
    @Test fun aSongOutsideTheQueueThatDoesNotLoadIsSaidToo() {
        playTheList(at = "b")
        val engine = NativeBridgeShadow.events!!
        NativeBridgeShadow.silent = true
        engine.onEvent("loading", "spotify:track:x", 0L)
        engine.onEvent("unavailable", "spotify:track:x", 0L)
        main.idleFor(Duration.ofSeconds(2))
        settle { app.standalone.wait.words.value in setOf(R.string.rete_in_attesa, R.string.rete_brano_riprovo) }
    }

    private fun noNetwork() {
        shadowOf(app.getSystemService(android.net.ConnectivityManager::class.java)).setActiveNetworkInfo(null)
    }

    /** A song of the watch's own store, whole on the disk. */
    private fun keptOnTheWatch(uri: String) {
        val authority = app.downloads.authority
        assertTrue(authority.confirm("synthetic", authority.startTicket()))
        val access = authority.capture()!!
        app.downloads.keep(access, uri, "Tenuto")
        val files = app.downloads.store.forAccount(access)
        files.setTracks(uri, listOf(uri), whole = true)
        files.partFile(uri)!!.apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) }
        assertTrue(files.adopt(uri, """{"uri":"$uri","format":"OGG_VORBIS_160","name":"Tenuto","artists":[]}"""))
        app.downloads.changed(schedule = false)
    }

    /** «In attesa della rete» is for a silence: a song a moment late asks for nothing. */
    @Test fun theNetworkIsNamedOnlyAfterACoupleOfSecondsOfSilence() {
        noNetwork()
        playTheList(at = "b")
        assertEquals(Route.NONE, app.standalone.network.route.value)
        NativeBridgeShadow.silent = true
        local.playContext("spotify:playlist:p", "spotify:track:c", label = "Lista")
        settle { song() == "c" }
        NativeBridgeShadow.events!!.onEvent("loading", "spotify:track:c", 0L)
        main.idle()
        main.idleFor(Duration.ofSeconds(3))
        assertEquals(R.string.rete_in_attesa, app.standalone.wait.words.value)
        // The next one is not named at once: it has its own two seconds only once it has been heard.
        NativeBridgeShadow.silent = false
        NativeBridgeShadow.events!!.onEvent("playing", "spotify:track:c", 0L)
        settle { app.standalone.wait.words.value == null }
        NativeBridgeShadow.silent = true
        local.playContext("spotify:playlist:p", "spotify:track:d", label = "Lista")
        settle { song() == "d" }
        NativeBridgeShadow.events!!.onEvent("loading", "spotify:track:d", 0L)
        main.idle()
        assertEquals(null, app.standalone.wait.words.value)
    }

    /** A song that is on the watch is not waiting for the network, however long it takes to open. */
    @Test fun aSongOnTheWatchIsNeverSaidToWaitForTheNetwork() {
        val kept = "spotify:track:0000000000000000000009"
        noNetwork()
        playTheList(at = "b")
        keptOnTheWatch(kept)
        NativeBridgeShadow.silent = true
        local.playContext(kept, kept, label = "Tenuto")
        settle { song() == kept.substringAfterLast(':') }
        NativeBridgeShadow.events!!.onEvent("loading", kept, 0L)
        main.idle()
        main.idleFor(Duration.ofSeconds(5))
        assertEquals(Route.NONE, app.standalone.network.route.value)
        assertEquals(null, app.standalone.wait.words.value)
        // Should the copy not open, it is the song that does not load, and not the network that is missing.
        NativeBridgeShadow.events!!.onEvent("unavailable", kept, 0L)
        settle { app.standalone.wait.words.value != null }
        assertEquals(R.string.rete_brano_riprovo, app.standalone.wait.words.value)
    }

    /** What the player has no words for on the watch: the app says it as its other failures. */
    @Test fun theSongsNotToBeHadAndThePlayLeftToAnotherDeviceAreSaid() {
        app.local
        app.onNothingPlayable()
        app.onMusicKeptElsewhere()
        settle { errors.size == 2 }
        assertEquals(listOf(ActivePlayback.NOTHING_PLAYABLE, ActivePlayback.MUSIC_ELSEWHERE), errors)
        assertEquals(R.string.rete_brani_non_disponibili, ErrorMessages.textFor(ActivePlayback.NOTHING_PLAYABLE))
        assertEquals(R.string.orologio_music_elsewhere, ErrorMessages.textFor(ActivePlayback.MUSIC_ELSEWHERE))
    }

    /** A song sent from another device, its list read before it loads: nothing sounds, and a pause of it is one (E-1). */
    @Test fun aSongSentHereThatIsStillLoadingDoesNotPlayAndIsPaused() {
        playTheList(at = "b")
        val engine = NativeBridgeShadow.events!!
        NativeBridgeShadow.playingHere = """{"contextUri":"","tracks":["spotify:track:x","spotify:track:y"]}"""
        NativeBridgeShadow.names = """[{"uri":"spotify:track:x","name":"x","artist":"A"},{"uri":"spotify:track:y","name":"y","artist":"A"}]"""
        NativeBridgeShadow.silent = true
        engine.onEvent("loading", "spotify:track:x", 0L)
        settle { song() == "x" }
        assertTrue(shown!!.playWhenReady)
        assertFalse("music that is not there", shown!!.isPlaying)
        local.togglePlay()
        settle { shown?.playWhenReady == false }
        engine.onEvent("unavailable", "spotify:track:x", 0L)
        settle()
        assertFalse(shown!!.playWhenReady)
        // Asked for again by the button, and it plays.
        NativeBridgeShadow.silent = false
        val loaded = NativeBridgeShadow.loads.size
        local.togglePlay()
        settle { shown?.isPlaying == true }
        assertEquals(loaded + 1, NativeBridgeShadow.loads.size)
        assertEquals("x", song())
    }

    /** The same song of the same list, sent again after something else was chosen on the watch. */
    @Test fun aSongSentHereAgainIsShownAgain() {
        playTheList(at = "b")
        val engine = NativeBridgeShadow.events!!
        NativeBridgeShadow.playingHere = """{"contextUri":"spotify:playlist:far","tracks":["spotify:track:x"]}"""
        NativeBridgeShadow.names = """[{"uri":"spotify:track:x","name":"x","artist":"A"}]"""
        engine.onEvent("playing", "spotify:track:x", 0L)
        settle { song() == "x" }
        playTheList(at = "c")
        engine.onEvent("playing", "spotify:track:x", 0L)
        settle { song() == "x" }
        assertTrue(shown!!.isPlaying)
    }

    private fun says(what: String, name: String) = NativeBridgeShadow.events!!.onEvent(what, "spotify:track:$name", 0L)

    /** Play on "c", and it does not come: the engine takes what it is told, and says nothing, until [comes]. */
    private fun waitingForASong() {
        playTheList(at = "b")
        NativeBridgeShadow.silent = true
        local.playContext("spotify:playlist:p", "spotify:track:c", label = "Lista")
        settle { song() == "c" }
        says("loading", "c"); says("unavailable", "c")
        settle()
    }

    private fun comes(name: String) {
        NativeBridgeShadow.silent = false
        says("playing", name)
    }

    /** Looked at every two minutes, the wait had ended at the sixteenth: the network back at 15:10 started the music by itself. */
    @Test fun musicThatComesPastTheEndOfTheWaitDoesNotStart() {
        waitingForASong()
        main.idleFor(Duration.ofSeconds(15 * 60 + 10))
        assertTrue("the round of two minutes has seen it first", local.isConnected)
        comes("c")
        settle { shown?.playWhenReady == false }
        settle()
        assertFalse("it starts by itself", shown!!.isPlaying)
        assertTrue(app.standalone.wait.words.value in setOf(R.string.rete_non_tornata, R.string.rete_brano_non_caricato))
        // A Play is somebody's: it plays, and the word goes.
        local.setPlaying(true)
        settle { shown?.isPlaying == true }
        main.idleFor(Duration.ofMinutes(1))
        assertTrue(shown!!.isPlaying)
        assertEquals(null, app.standalone.wait.words.value)
    }

    @Test fun musicThatComesBeforeTheEndOfTheWaitStarts() {
        waitingForASong()
        main.idleFor(Duration.ofSeconds(14 * 60 + 50))
        comes("c")
        settle { shown?.isPlaying == true }
        main.idleFor(Duration.ofMinutes(1))
        assertTrue(shown!!.isPlaying)
    }

    /** Another song asked for at the fourteenth minute is waited for a quarter of an hour of its own. */
    @Test fun askingAgainStartsTheWaitAgain() {
        waitingForASong()
        main.idleFor(Duration.ofMinutes(14))
        local.playQueueIndex(3, "spotify:track:d")
        settle { song() == "d" }
        says("loading", "d"); says("unavailable", "d")
        main.idleFor(Duration.ofMinutes(3))
        comes("d")
        settle { shown?.isPlaying == true }
        settle()
        assertTrue("the wait of the song before ends this one", shown!!.isPlaying)
    }

    private val focusListener get() =
        shadowOf(app.getSystemService(AudioManager::class.java)).lastAudioFocusRequest.listener

    private fun aCallComes() {
        focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        settle { shown?.isPlaying == false }
    }

    /** Longer than the two minutes a pause is given: the player went, and the end of the call gave the music to nobody. */
    @Test fun aLongCallGivesTheMusicBack() {
        playTheList(at = "b")
        aCallComes()
        main.idleFor(Duration.ofMinutes(6))
        settle()
        assertTrue("the player has gone", local.isConnected)
        focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        settle { shown?.isPlaying == true }
        assertEquals("b", song())
        assertEquals(1, services.size)
        // With the headphones taken off during it nothing is to come back: a pause like any other.
        aCallComes()
        app.sendBroadcast(android.content.Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        main.idleFor(Duration.ofMinutes(5))
        settle { !local.isConnected }
    }

    /**
     * A list picked and still being read comes to nothing once silence is asked for, by whatever asks for it: only the
     * button of the app did, and the list started over a pause from the system's controls or from the headphones.
     */
    @Test fun aListStillBeingReadFallsWithAnyPause() {
        playTheList(at = "a")
        val system = MediaController.Builder(app, token(services.last().get())).buildAsync().also { settle { it.isDone } }.get()
        fun after(what: String, silence: () -> Unit) {
            playTheList(at = "b")
            slow = CountDownLatch(1)
            local.playContext("spotify:playlist:slow", "spotify:track:d", label = "Lenta")
            settle()
            silence()
            settle { shown?.isPlaying == false }
            slow.countDown()
            repeat(3) { settle() }
            assertEquals(what, "b", song())
            assertFalse(what, shown!!.playWhenReady)
        }
        after("the system's controls") { system.pause() }
        after("the sleep timer") { local.sleep(minutes = 1); main.idleFor(Duration.ofSeconds(61)) }
        system.release()
    }

    /** The app's own pause counts when it is pressed, and not when a player that was at rest comes to hear of it. */
    @Test fun aPauseDoesNotCountAgainstWhatIsPickedAfterIt() {
        playTheList(at = "b")
        rest()
        local.setPlaying(false)
        local.playContext("spotify:playlist:p", "spotify:track:d", label = "Lista")
        assertTrue("nothing has reached the player yet", shown!!.track!!.title == "b")
        settle { shown?.isPlaying == true && song() == "d" }
    }

    /** A call is nobody's decision: what was picked before it plays. */
    @Test fun aListStillBeingReadOutlivesACall() {
        playTheList(at = "b")
        slow = CountDownLatch(1)
        local.playContext("spotify:playlist:slow", "spotify:track:d", label = "Lenta")
        settle()
        aCallComes()
        focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        settle { shown?.isPlaying == true }
        slow.countDown()
        settle { song() == "d" && shown?.isPlaying == true }
    }

    /** Android says the headphones are off a moment before they leave its list, and in that moment the list was ready. */
    @Test fun aListDoesNotStartWithTheHeadphonesTakenOffMeanwhile() {
        outputsAre(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        playTheList(at = "b")
        slow = CountDownLatch(1)
        local.playContext("spotify:playlist:slow", "spotify:track:d", label = "Lenta")
        settle()
        app.sendBroadcast(android.content.Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        settle { shown?.isPlaying == false }
        slow.countDown()
        settle { song() == "d" }
        repeat(2) { settle() }
        assertFalse(shown!!.playWhenReady)
        assertEquals(listOf(ActivePlayback.NO_OUTPUT), errors)
    }

    /** Headphones at the tap, and none once the list is read: with the player still down nobody hears them go. */
    @Test fun aListAskedForOnHeadphonesDoesNotComeOutOfTheSpeaker() {
        outputsAre(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        slow = CountDownLatch(1)
        local.playContext("spotify:playlist:slow", "spotify:track:d", label = "Lenta")
        settle()
        assertFalse("the player is up already: the test says nothing", local.isConnected)
        outputsAre(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        slow.countDown()
        settle { song() == "d" }
        repeat(2) { settle() }
        assertFalse(shown!!.playWhenReady)
        assertEquals(listOf(ActivePlayback.NO_OUTPUT), errors)
        // Play after that is for what there is, and the speaker is allowed.
        local.setPlaying(true)
        settle { shown?.isPlaying == true }
        assertEquals("d", song())
        assertEquals(1, errors.size)
    }

    /** The speaker picked, before the list or while it is being read: headphones that go are nothing to it. */
    @Test fun aListAskedForOnTheSpeakerPlaysWhateverBecomesOfTheHeadphones() {
        val router = app.standalone.router
        val audio = shadowOf(app.getSystemService(AudioManager::class.java))
        val devices = listOf(output(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER), output(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
        for ((before, wanted) in listOf(true to "d", false to "e")) {
            audio.setOutputDevices(devices)
            router.refresh()
            val speaker = router.outputs.value.single { it.kind == LocalOutput.Kind.SPEAKER }
            router.choose(speaker.takeIf { before })
            slow = CountDownLatch(1)
            local.playContext("spotify:playlist:slow", "spotify:track:$wanted", label = "Lenta")
            settle()
            router.choose(speaker)
            audio.setOutputDevices(devices.take(1))
            router.refresh()
            slow.countDown()
            settle { shown?.isPlaying == true && song() == wanted }
        }
        assertTrue("$errors", errors.isEmpty())
    }

    /** The last look was two minutes after the one before: past the quarter of an hour, and the music came back in between. */
    @Test fun aCallOverAfterAQuarterOfAnHourGivesNothingBack() {
        playTheList(at = "b")
        aCallComes()
        main.idleFor(Duration.ofSeconds(14 * 60 + 40))
        settle()
        assertTrue("let go too soon", local.isConnected)
        main.idleFor(Duration.ofSeconds(40))
        settle { !local.isConnected }
        assertEquals("b", song())
    }

    /** And one that never ends does not hold the engine and the Wi-Fi for good. */
    @Test fun aCallWithoutAnEndLetsThePlayerGo() {
        playTheList(at = "b")
        aCallComes()
        main.idleFor(Duration.ofMinutes(18))
        settle { !local.isConnected }
        assertEquals("b", song())
    }

    /** «At the end of the song»: with the clock short of the end the next song looked like a skip, and a round of this one like nothing. */
    @Test fun theSleepTimerStopsAtTheEndOfTheSongWhateverComesNext() {
        for ((repeat, next) in listOf(RepeatMode.ONE to "b", RepeatMode.OFF to "c")) {
            playTheList(at = "b")
            local.setRepeat(repeat)
            settle { shown?.repeat == repeat }
            local.sleep(minutes = null, atTrackEnd = true, cancel = false)
            assertTrue(shown!!.sleep!!.atTrackEnd)
            // With no Connect device the player itself goes on, and the engine plays what it is given.
            NativeBridgeShadow.events!!.onEvent("end_of_track", "spotify:track:b", 0L)
            settle { shown?.sleep == null && song() == next }
            settle()
            assertFalse("repeat=$repeat: the music goes on", shown!!.isPlaying)
            assertFalse(shown!!.playWhenReady)
            // The timer is spent: the next song goes on to the one after it.
            local.setRepeat(RepeatMode.OFF)
            local.setPlaying(true)
            settle { shown?.isPlaying == true }
            NativeBridgeShadow.events!!.onEvent("end_of_track", "spotify:track:$next", 0L)
            settle { shown?.isPlaying == true && song() == (next[0] + 1).toString() }
        }
    }

    /** The headphones went back in their case with the question still on the wrist: it was about them, not the speaker. */
    @Test fun theHeadphonesQuestionAnsweredWithoutThemStartsNothing() {
        app.standalone.prefs.lastContext = "spotify:playlist:p"
        val said = mutableListOf<String>()
        scope.launch { app.playback.errors.collect { said += it } }
        main.idle()
        HeadphonesPrompt.listen(app)
        main.idleFor(Duration.ofSeconds(4))
        // The list is read on a thread of its own, and only then would the player be woken.
        repeat(3) { settle() }
        assertEquals(listOf(ActivePlayback.NO_OUTPUT), said)
        assertFalse("the last playlist starts from the speaker", app.local.isConnected)
        assertEquals(PlaybackMode.PHONE, app.playback.mode.value)
    }

    /** Picked in the list, then forbidden in Altro: it was hidden from the list, and went on sounding. */
    @Test fun theSpeakerPickedAndThenForbiddenIsNotPlayedFrom() {
        val router = app.standalone.router
        router.refresh()
        val speaker = router.outputs.value.single()
        router.choose(speaker)
        playTheList(at = "b")
        assertEquals(speaker, router.best)
        val sound = ReflectionHelpers.getField<WearAudioOutput>(services.last().get(), "output")
        assertTrue(sound.allowed)
        router.allowSpeaker(false)
        assertEquals(null, router.best)
        main.idle()
        assertFalse("the engine still hands over its sound", sound.allowed)
        settle { shown?.isPlaying == false }
        // Nor does the next Play, without headphones.
        local.setPlaying(true)
        settle()
        settle { shown?.isPlaying == false }

        outputsAre(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        router.refresh()
        assertEquals(LocalOutput.Kind.HEADPHONES, router.best?.kind)
        main.idle()
        assertTrue(sound.allowed)
        local.setPlaying(true)
        settle { shown?.isPlaying == true }
        settle()
        assertTrue(shown!!.isPlaying)
    }

    /** Tapped as soon as it is there, the question is answered before the headphones are an output: they are a moment away. */
    @Test fun headphonesOnTheirWayAreWaitedForAMoment() {
        val router = app.standalone.router
        val audio = shadowOf(app.getSystemService(AudioManager::class.java))
        val found = scope.async { router.headphonesWithin(3_000) }
        main.idleFor(Duration.ofSeconds(1))
        assertFalse(found.isCompleted)
        audio.addOutputDevice(output(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP), true)
        settle { found.isCompleted }
        assertEquals(LocalOutput.Kind.HEADPHONES, found.getCompleted()?.kind)
        // Gone for good, they are not waited for longer.
        outputsAre(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        val none = scope.async { router.headphonesWithin(3_000) }
        main.idleFor(Duration.ofSeconds(4))
        assertTrue(none.isCompleted)
        assertEquals(null, none.getCompleted())
    }

    /** Gone between the choice and the moment they are looked for: the list still has them, and Android would play from the speaker. */
    @Test fun headphonesGoneBeforeTheyAreFoundLetNothingOut() {
        val router = app.standalone.router
        outputsAre(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        router.refresh()
        playTheList(at = "b")
        val sound = ReflectionHelpers.getField<WearAudioOutput>(services.last().get(), "output")
        assertTrue(sound.allowed)
        outputsAre()
        router.choose(router.best)
        main.idle()
        assertEquals("the list knows already: the test says nothing", LocalOutput.Kind.HEADPHONES, router.best?.kind)
        assertEquals(null, sound.preferredDevice)
        assertFalse("the engine still hands over its sound", sound.allowed)
        // The list hears of it, and there is the speaker, which is allowed.
        outputsAre(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        router.refresh()
        main.idle()
        assertEquals(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, sound.preferredDevice?.type)
        assertTrue("the music does not come back", sound.allowed)
    }

    /** «Ascolta qui» is about the music there was at the tap: a pause while the headphones come, or another choice, and it is over. */
    @Test fun whatIsChosenWhileTheHeadphonesComeTakesThePlaceOfTheQuestion() {
        val audio = shadowOf(app.getSystemService(AudioManager::class.java))
        val router = app.standalone.router
        class Wrist(plays: Boolean) {
            private val phone = WatchState(File.createTempFile("asked-", ".json").apply { delete() })
            private var seq = 0L
            val said = mutableListOf<String>()

            fun phoneSays(plays: Boolean) {
                val now = System.currentTimeMillis()
                phone.accept(PlaybackSnapshot(++seq, now, source = PlaybackSource.PHONE, sampledAtEpochMs = now,
                    track = TrackInfo("spotify:track:z", "Z", durationMs = 3_600_000), isPlaying = plays, playWhenReady = plays))
                main.idle()
            }

            init { phoneSays(plays) }
            val active = ActivePlayback(scope, PhoneRemote(scope, phone, I12CommandHarness()), { local }, { app.standalone }, app.decisions)
            init { scope.launch { active.errors.collect { said += it } } }

            fun answers(meanwhile: Wrist.() -> Unit) {
                main.idle()
                active.listenHere { router.headphonesWithin(3_000) }
                main.idleFor(Duration.ofSeconds(1))
                meanwhile()
                audio.addOutputDevice(output(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP), true)
            }
        }
        app.standalone.prefs.lastContext = "spotify:playlist:p"
        fun nothingMovesAfter(what: String, plays: Boolean, choice: Wrist.() -> Unit) {
            val wrist = Wrist(plays)
            wrist.answers(choice)
            repeat(2) { settle() }
            assertEquals(what, PlaybackMode.PHONE, wrist.active.mode.value)
            assertFalse("$what, and the watch's last list starts", local.isConnected)
            assertFalse(what, ActivePlayback.NO_OUTPUT in wrist.said)
            outputsAre(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
            router.refresh()
        }
        nothingMovesAfter("a pause on the phone", plays = true) { phoneSays(plays = false) }
        nothingMovesAfter("a pause and Play again on the phone", plays = true) { phoneSays(plays = false); phoneSays(plays = true) }
        nothingMovesAfter("a pause here", plays = true) { active.setPlaying(false) }
        nothingMovesAfter("music begun on the phone", plays = false) { phoneSays(plays = true) }
        nothingMovesAfter("another list", plays = false) { active.playContext("spotify:playlist:q") }
        nothingMovesAfter("another device", plays = false) { active.transfer("synthetic-pc") }
        // Left alone, it is answered as it was asked.
        val moved = Wrist(plays = true)
        moved.answers {}
        settle { moved.active.mode.value == PlaybackMode.WATCH }
        assertEquals(LocalOutput.Kind.HEADPHONES, router.chosen.value?.kind)
    }

    /** With no music on the phone, and nothing touched meanwhile, the last list played here starts when the headphones come. */
    @Test fun theLastListStartsWhenTheHeadphonesCome() {
        app.standalone.prefs.lastContext = "spotify:playlist:p"
        val active = withThePhoneAway()
        active.listenHere { app.standalone.router.headphonesWithin(3_000) }
        main.idleFor(Duration.ofSeconds(1))
        assertFalse(local.isConnected)
        shadowOf(app.getSystemService(AudioManager::class.java)).addOutputDevice(output(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP), true)
        settle { shown?.isPlaying == true && song() == "a" }
        assertEquals(PlaybackMode.WATCH, active.mode.value)
    }

    /** The watch's own controls, the phone out of reach and every list kept here. */
    private fun withThePhoneAway(): ActivePlayback {
        val phone = I12CommandHarness().apply { status.value = LinkStatus.UNREACHABLE }
        val remote = PhoneRemote(scope, WatchState(File.createTempFile("away-", ".json").apply { delete() }), phone)
        return ActivePlayback(scope, remote, { local }, { app.standalone }, app.decisions, keptOnWatch = { true })
    }

    /** The phone in reach, playing Z, and its music asked for here; Spotify's own ways to move it lead nowhere. */
    private inner class Moving(val phone: I12CommandHarness = I12CommandHarness()) {
        private val state = WatchState(File.createTempFile("moving-", ".json").apply { delete() })
        private var seq = 0L

        fun phoneSays(plays: Boolean, source: PlaybackSource = PlaybackSource.PHONE) {
            val now = System.currentTimeMillis()
            state.accept(PlaybackSnapshot(++seq, now, source = source, sampledAtEpochMs = now,
                track = TrackInfo("spotify:track:z", "Z", durationMs = 3_600_000), isPlaying = plays, playWhenReady = plays))
            main.idle()
        }

        init { phoneSays(plays = true) }
        val active = ActivePlayback(scope, PhoneRemote(scope, state, phone), { local }, { app.standalone }, app.decisions)
        val said = mutableListOf<String>()
        fun asked(command: Command) = phone.sent.count { it.command == command }

        init {
            NativeBridgeShadow.established = true
            // It does pause when it is asked to.
            phone.afterSend = { if (it.command == Command.Pause) phone.ack(it) }
            scope.launch { active.errors.collect { said += it } }
            settle()
            assertTrue(active.moveToWatch(app.standalone.router.bestNow(), fromPhone = true))
        }

        /** As far as the request to the phone, which is left without an answer. */
        fun sent() = apply { settle { phone.sent.any { it.command is Command.Transfer } } }
        fun longAfter() { repeat(4) { main.idleFor(Duration.ofSeconds(10)); settle() } }
        fun nothingOfThePhones() = NativeBridgeShadow.loads.none { "spotify:track:z" in it }
    }

    /** Left alone, it ends in the same song begun here. That is what the next ones must not come to. */
    @Test fun aMoveNobodyAnswersBeginsTheSameSongHere() {
        val moving = Moving().sent()
        moving.longAfter()
        settle { shown?.isPlaying == true && song() == "z" }
        assertEquals(PlaybackMode.WATCH, moving.active.mode.value)
        assertEquals("and the phone's stops", 1, moving.asked(Command.Pause))
    }

    /** Something else picked while the phone's music was on its way, and paused: that music began over it, a minute later. */
    @Test fun aMoveFallsWithTheListPickedMeanwhile() {
        val moving = Moving().sent()
        moving.active.playContext("spotify:playlist:p", "spotify:track:c")
        settle { shown?.isPlaying == true && song() == "c" }
        assertFalse(moving.active.moving.value)
        moving.active.setPlaying(false)
        settle { shown?.isPlaying == false }
        moving.longAfter()
        assertEquals("c", song())
        assertFalse(shown!!.playWhenReady)
        assertTrue(moving.nothingOfThePhones())
        assertEquals(PlaybackMode.WATCH, moving.active.mode.value)
        assertTrue("${moving.said}", moving.said.isEmpty())
    }

    /** Silence before it has come: it is the phone's music still, and it is paused there, once. */
    @Test fun aMoveFallsWithAPauseAndThePhoneIsPaused() {
        val moving = Moving().sent()
        moving.active.setPlaying(false)
        settle { moving.active.mode.value == PlaybackMode.PHONE }
        assertEquals(1, moving.asked(Command.Pause))
        moving.longAfter()
        assertTrue(moving.nothingOfThePhones())
        assertFalse(moving.active.moving.value)
    }

    /** The headphones lost for a moment while the music was on its way: it does not come, and the phone was paused too. */
    @Test fun aMoveFallsWithTheHeadphonesAndThePhonePlaysOn() {
        for (announced in listOf(true, false)) {
            outputsAre(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
            val moving = Moving().sent()
            // Android says so, or they do no more than leave its list.
            if (announced) app.sendBroadcast(android.content.Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
            else {
                outputsAre(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
                app.standalone.router.refresh()
            }
            settle { moving.active.mode.value == PlaybackMode.PHONE }
            outputsAre(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
            app.standalone.router.refresh()
            moving.longAfter()
            assertEquals("announced=$announced", 0, moving.asked(Command.Pause))
            assertTrue("announced=$announced", moving.nothingOfThePhones())
            assertEquals("announced=$announced", listOf(ActivePlayback.NO_OUTPUT), moving.said)
            assertFalse(moving.active.moving.value)
            services.indices.forEach(::goes)
            settle { NativeBridgeShadow.events == null }
        }
    }

    /** Paused on the phone while its music was coming, and then nothing more from it: the song began here over the pause. */
    @Test fun aMoveNobodyAnswersDoesNotPlayOverAPauseOnThePhone() {
        val moving = Moving().sent()
        moving.phoneSays(plays = false)
        moving.longAfter()
        assertEquals(PlaybackMode.PHONE, moving.active.mode.value)
        assertTrue(moving.nothingOfThePhones())
        assertEquals("it is paused already", 0, moving.asked(Command.Pause))
        assertTrue("${moving.said}", moving.said.isEmpty())
    }

    /** A phone that gives its music away is paused, and then says that another device plays: that is no pause of anybody's. */
    @Test fun thePhoneFallingSilentForTheMoveIsNotAPause() {
        val moving = Moving().sent()
        moving.phoneSays(plays = false)
        moving.phoneSays(plays = true, source = PlaybackSource.CONNECT_REMOTE)
        moving.longAfter()
        settle { shown?.isPlaying == true && song() == "z" }
        assertEquals(PlaybackMode.WATCH, moving.active.mode.value)
    }

    /** A phone updated a moment ago, and of somebody else by now, refuses; whose it is, it has not said yet. */
    @Test fun aMoveRefusedByAPhoneJustUpdatedStartsNothingHere() {
        val phone = I12CommandHarness()
        phone.accounts.phoneSays(24)
        phone.accounts.accept(AccountState(true, "alba", 2))
        val moving = Moving(phone).sent()
        val transfer = phone.sent.single { it.command is Command.Transfer }
        assertEquals("an old phone's account has no session", null, transfer.accountSession)
        phone.delivery.onAck(CommandAck(transfer.id, false, error = "account-changed"))
        moving.longAfter()
        assertEquals(PlaybackMode.PHONE, moving.active.mode.value)
        assertTrue(moving.nothingOfThePhones())
        assertEquals(listOf(AckErrors.TRANSFER), moving.said)
    }

    /**
     * The headphones connected with the watch not playing, when nobody keeps its list of outputs: they were not in it,
     * and the playlist was refused with the headphones on, or sent to the speaker.
     */
    @Test fun headphonesConnectedMeanwhileAreWhereAKeptPlaylistPlays() {
        for (speaker in listOf(false, true)) {
            outputsAre(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
            app.standalone.router.refresh()
            app.standalone.router.allowSpeaker(speaker)
            val active = withThePhoneAway()
            val said = mutableListOf<String>()
            scope.launch { active.errors.collect { said += it } }
            outputsAre(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
            val picked = if (speaker) "d" else "c"
            active.playContext("spotify:playlist:p", "spotify:track:$picked")
            settle { shown?.isPlaying == true && song() == picked }
            assertEquals("speaker=$speaker", emptyList<String>(), said)
            assertEquals("speaker=$speaker", LocalOutput.Kind.HEADPHONES, app.standalone.router.chosen.value?.kind)
        }
    }

    /** A playlist kept here, the phone away: with nowhere to play it the player is not woken; with the speaker it plays. */
    @Test fun aKeptPlaylistWakesThePlayerOnlyWithSomewhereToPlayIt() {
        val active = withThePhoneAway()
        val said = mutableListOf<String>()
        scope.launch { active.errors.collect { said += it } }
        app.standalone.prefs.speakerAllowed = false
        main.idle()
        active.playContext("spotify:playlist:p")
        repeat(3) { settle() }
        assertEquals(listOf(ActivePlayback.NO_OUTPUT), said)
        assertEquals("the player starts, and the speaker with it", 0, services.size)

        app.standalone.prefs.speakerAllowed = true
        active.playContext("spotify:playlist:p", "spotify:track:c")
        settle { shown?.isPlaying == true && song() == "c" }
        assertEquals(PlaybackMode.WATCH, active.mode.value)
        assertEquals(1, said.size)
    }

    @Test fun anEngineThatDoesNotStartIsSaidAndTheNextPlayTriesAgain() {
        playTheList(at = "b")
        rest()
        val starts = NativeBridgeShadow.starts
        NativeBridgeShadow.refuses = true
        local.setPlaying(true)
        settle { errors.isNotEmpty() }
        assertEquals(ActivePlayback.ENGINE_FAILED, errors.distinct().single())
        settle { shown?.playWhenReady == false }
        assertEquals("b", song())
        assertTrue(NativeBridgeShadow.starts > starts)
        NativeBridgeShadow.refuses = false
        local.setPlaying(true)
        settle { shown?.isPlaying == true }
        assertEquals("b", song())
        assertEquals("the same service", 2, services.size)
    }

    /**
     * Whether there is a network is the watch's own route, and not Android's active network: over a Wi-Fi the watch
     * has asked for that one can be missing. A song that will not come is left for the next only with a network:
     * without one it is no song's fault, and the list is not run through in silence.
     */
    @Test fun aSongThatWillNotLoadIsLeftForTheNextOverAWifiOfTheWatchsOwn() {
        val connectivity = app.getSystemService(android.net.ConnectivityManager::class.java)
        val wifi = connectivity.allNetworks.first()
        val itCarries = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance().also {
            shadowOf(it).addTransportType(android.net.NetworkCapabilities.TRANSPORT_WIFI)
            shadowOf(it).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
        shadowOf(connectivity).setActiveNetworkInfo(null)
        assertEquals(null, connectivity.activeNetwork)
        playTheList(at = "b")
        assertEquals(Route.NONE, app.standalone.network.route.value)
        fun doesNotCome() = listOf("loading", "unavailable").forEach { NativeBridgeShadow.events!!.onEvent(it, "spotify:track:b", 0L) }
        repeat(2) { doesNotCome(); settle() }
        assertEquals("nobody to have it from", "b", song())

        shadowOf(connectivity).networkCallbacks.toList().forEach { it.onCapabilitiesChanged(wifi, itCarries) }
        assertEquals(Route.WIFI, app.standalone.network.route.value)
        assertEquals("Android still has none of its own", null, connectivity.activeNetwork)
        doesNotCome()
        settle()
        assertEquals("the next one", "c", song())
    }
}
