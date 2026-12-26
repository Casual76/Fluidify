// SPDX-License-Identifier: GPL-3.0-or-later
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaController
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.test.core.app.ApplicationProvider
import com.google.common.util.concurrent.ListenableFuture
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.RemoteConnect
import dev.lelonio.square.data.RemotePlayback
import dev.lelonio.square.data.RemoteQueue
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.wear.WatchSelectionTest
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/**
 * A title asked for by name with the music on a speaker: the app's own player, that knows it is there and what taking it
 * back is, behind Media3's session. Only the engine is the test's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = PlaybackCoherenceTest.Host::class)
class SpokenOnASpeakerTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val fixture = AccountLocalDataFixture().also { runBlocking { it.connect() } }
    private var found = CompletableDeferred(Unit)
    private val songs = listOf("marea", "marea-live").map { CatalogTrack("spotify:track:$it", it, "Artist", durationMs = 180_000) }
    /** Where the account's music is, as the engine has it. */
    private var elsewhere = true
    private var takenBack = 0
    /** Every queue the engine was given, and whether it was to play. */
    private val loads = mutableListOf<Pair<List<String>, Boolean>>()
    private val phone by lazy {
        LibrespotPlayer(context, Looper.getMainLooper(), PlayQueue(), fadeOutThen = { it() }, fadeIn = {},
            loadQueueCommand = { uris, _, playing, _, _, _, _ -> loads += uris to playing },
            refreshRemoteState = {}, airPodsPauseCommand = {}, airPodsPlayCommand = {}, playCommand = {}, pauseCommand = {},
            queueIsAdopted = { true }, nativeQueueSnapshot = { "{}" },
            // Spotify takes a moment to move it, and Play is there by then.
            elsewhereCommand = { elsewhere }, takeOverCommand = { takenBack++; Handler(Looper.getMainLooper()).postDelayed({ elsewhere = false }, 100) },
        ).apply { shutdownEngineOnRelease = false }
    }
    private val player by lazy { I05PlaybackIntentPlayer(phone, {}, {}) }
    private val session by lazy {
        MediaLibrarySession.Builder(context, player, MediaBrowseTree(context, scope, object : SessionLikedTracks {
            override suspend fun isLiked(uri: String) = false
            override suspend fun set(uri: String, liked: Boolean) = Unit
        }, fixture.accounts) { _, _ -> found.await(); songs }).setId(UUID.randomUUID().toString()).build()
    }
    private val car by lazy { controller() }
    private val shade by lazy { controller() }
    private fun controller() = await(MediaController.Builder(context, session.token).buildAsync())
    private val projection get() = ReflectionHelpers.getField<MutableStateFlow<RemoteConnect.Projection>>(RemoteConnect, "_projection")
    private lateinit var before: RemoteConnect.Projection
    private lateinit var policy: AutoCloseable
    /** What the speaker is told, as it leaves. */
    private val told = java.util.concurrent.CopyOnWriteArrayList<String>()

    @Before fun open() {
        SpotifyNetworkPolicy.setManual(false)
        policy = SpotifyNetworkPolicy.bindNative(enter = { AutoCloseable {} }) {}
        WatchSelectionTest.Speaker.send = { device, body ->
            told += device + " " + org.json.JSONObject(body).getJSONObject("command").getString("endpoint")
        }
        before = projection.value
        // An app that has just started: the engine has a queue of nobody, and no word of the account yet.
        projection.value = RemoteConnect.Projection(null, RemoteQueue(), null)
        car; shade; settle()
    }
    @After fun close() {
        projection.value = before
        policy.close()
        car.release(); shade.release(); session.release(); player.release(); scope.cancel()
        settle()
    }

    private fun onTheSpeaker() {
        elsewhere = true
        val there = RemotePlayback("speaker", "Kitchen", THERE, "There", "", "", "", "", 7_000, 180_000,
            playing = true, shuffle = false, repeatContext = false, repeatTrack = false)
        projection.value = RemoteConnect.Projection(there, RemoteQueue(), SpotifyNetworkPolicy.capture(), elsewhere = true, activeDeviceId = "speaker")
        phone.showRemote(there)
        settle()
    }
    /** The speaker is told from a thread of its own. */
    private fun hears(vararg commands: String) {
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (told.size < commands.size && System.nanoTime() < until) settle()
        assertEquals(commands.map { "speaker $it" }, told.toList())
        told.clear()
    }
    private fun settle() = repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS); Thread.sleep(2) }
    private fun <T> await(future: ListenableFuture<T>): T {
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!future.isDone && System.nanoTime() < until) shadowOf(Looper.getMainLooper()).idle()
        return future.get(1, TimeUnit.SECONDS)
    }
    private fun say(words: String) = car.setMediaItem(MediaItem.Builder().setRequestMetadata(
        MediaItem.RequestMetadata.Builder().setSearchQuery(words).build()).build())

    private fun staysThere(why: String) {
        assertEquals(why, 0, takenBack)
        assertTrue("$why: $loads", loads.isEmpty())
        assertTrue(why, phone.isRemotePlayback)
        assertEquals(why, THERE, player.currentMediaItem?.mediaId)
    }
    private fun playsHere() {
        assertEquals(1, takenBack)
        assertEquals(listOf(songs.map { it.uri } to true), loads)
        assertFalse(phone.isRemotePlayback)
        assertEquals(songs[0].uri, player.currentMediaItem?.mediaId)
    }

    @Test fun gettingATitleReadyLeavesTheMusicOnTheSpeakerUntilPlay() {
        onTheSpeaker()
        say("Marea"); car.prepare(); settle()
        staysThere("only got ready")
        car.play(); settle()
        playsHere()
    }

    @Test fun aTitleToPlayComesToThePhone() {
        onTheSpeaker()
        found = CompletableDeferred()
        say("Marea"); car.prepare(); car.play(); settle()
        staysThere("still being looked for")
        found.complete(Unit); settle()
        playsHere()
    }

    /** The buttons go on being the speaker's for anybody else, and for the same car once something else was decided, or later. */
    @Test @Config(shadows = [WatchSelectionTest.Speaker::class])
    fun anotherPlayIsForTheSpeaker() {
        onTheSpeaker()
        say("Marea"); car.prepare(); settle()
        shade.play(); hears("resume")
        staysThere("somebody else's")
        car.play(); hears("resume")
        staysThere("and the title was let go of")
        say("Marea once more"); car.prepare(); settle()
        shade.pause(); hears("pause")
        car.play(); hears("resume")
        staysThere("after a pause")
        say("Marea again"); car.prepare(); settle()
        shadowOf(Looper.getMainLooper()).idleFor(31, TimeUnit.SECONDS)
        car.play(); hears("resume")
        staysThere("much later")
    }

    /** A title only to be got ready, and a pause: what waited behind the title was taken for the Play that it needed. */
    @Test @Config(shadows = [WatchSelectionTest.Speaker::class])
    fun aPauseBehindATitleToGetReadyIsForTheSpeakerAndIsNotAPlay() {
        onTheSpeaker()
        found = CompletableDeferred()
        say("Marea"); car.prepare(); car.pause()
        hears("pause") // With the title still being looked for.
        found.complete(Unit); settle()
        staysThere("nobody has pressed Play")
        car.play(); hears("resume")
        staysThere("and the title was let go of")
    }

    /** The first seconds of an app that a car has started: the speaker is not known yet, and its music was taken all the same. */
    @Test fun aTitleGotReadyBeforeTheSpeakerIsHeardOfWaitsForPlayToo() {
        say("Marea"); car.prepare(); settle()
        assertEquals(0, takenBack)
        assertTrue("$loads", loads.isEmpty())
        assertEquals(0, player.mediaItemCount)
        onTheSpeaker()
        staysThere("heard of now")
        car.play(); settle()
        playsHere()
    }

    /** And a Play that is there already is one, with nothing in the queue for Media3 to play. */
    @Test fun aTitleToPlayComesToAPhoneThatHasJustStarted() {
        say("Marea"); car.prepare(); car.play(); settle()
        playsHere()
    }

    private companion object { const val THERE = "spotify:track:there" }
}
