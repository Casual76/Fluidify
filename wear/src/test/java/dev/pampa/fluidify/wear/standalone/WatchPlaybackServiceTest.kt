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
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.playback.ActivePlayback
import dev.pampa.fluidify.wear.testing.NativeBridgeShadow
import dev.pampa.fluidify.wear.testing.QuietFileObserverShadow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
import java.time.Duration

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

    private val local = LocalControls(app, scope, app.art,
        offlineTracks = { uri -> if (uri == "spotify:playlist:p") list.map(::track) else if (uri.startsWith("spotify:track:")) listOf(track(uri.substringAfterLast(':'))) else emptyList() },
        fullyKept = { it == "spotify:playlist:p" },
        bind = { context ->
            val service = Robolectric.buildService(WatchPlaybackService::class.java).create()
            services += service
            // The service gives every controller the one session it has.
            MediaController.Builder(context, service.get().onGetSession(MediaSession.ControllerInfo.createTestOnlyControllerInfo(
                app.packageName, 0, 0, 0, 0, true, android.os.Bundle.EMPTY, true))!!.token).buildAsync()
        },
        memory = app.standalone.queueMemory)
    private val errors = mutableListOf<String>()

    private fun track(name: String) = CatalogTrack("spotify:track:$name", name, "Artist", durationMs = 200_000)

    @Before fun setUp() {
        NativeBridgeShadow.reset()
        val audio = app.getSystemService(AudioManager::class.java)
        shadowOf(audio).setOutputDevices(listOf(AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER).build()))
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
     * has asked for that one can be missing. A song that did not load is asked for again at once with a route, and
     * left for half a minute without one.
     */
    @Test fun aSongThatDidNotLoadIsAskedForAgainAtOnceOnAWifiOfTheWatchsOwn() {
        val connectivity = app.getSystemService(android.net.ConnectivityManager::class.java)
        val wifi = connectivity.allNetworks.first()
        shadowOf(connectivity).setNetworkCapabilities(wifi, org.robolectric.shadows.ShadowNetworkCapabilities.newInstance().also {
            shadowOf(it).addTransportType(android.net.NetworkCapabilities.TRANSPORT_WIFI)
            shadowOf(it).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        })
        shadowOf(connectivity).setActiveNetworkInfo(null)
        assertEquals(null, connectivity.activeNetwork)
        playTheList(at = "b")
        settle { app.standalone.network.route.value == Route.WIFI }
        assertEquals("asked for again", 1, loadsAfterAFailure())

        shadowOf(connectivity).networkCallbacks.toList().forEach { it.onLost(wifi) }
        assertEquals(Route.NONE, app.standalone.network.route.value)
        assertEquals("nobody to ask", 0, loadsAfterAFailure())
    }

    /** The song in front does not come, and five seconds go by. */
    private fun loadsAfterAFailure(): Int {
        local.setPlaying(true)
        settle { shown?.isPlaying == true }
        val before = NativeBridgeShadow.loads.size
        checkNotNull(NativeBridgeShadow.events).onEvent("unavailable", "spotify:track:${song()}", 0L)
        repeat(50) { main.idleFor(Duration.ofMillis(100)) }
        return NativeBridgeShadow.loads.size - before
    }
}
