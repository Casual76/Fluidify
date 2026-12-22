@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.pampa.fluidify.wear.standalone

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.lelonio.square.data.CatalogTrack
import dev.pampa.fluidify.wear.link.ArtStore
import dev.pampa.fluidify.wear.playback.ActivePlayback
import dev.pampa.fluidify.wear.protocol.AckErrors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * The queue of the watch playing by itself, through a real Media3 session and controller. Only the
 * player behind the session, the catalogue and the engine's "connected" are stand-ins.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class LocalQueueTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val main = shadowOf(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Every service start is a new, empty player, as with the real one. */
    private class ServicePlayer : SimpleBasePlayer(Looper.getMainLooper()) {
        var items = listOf<MediaItem>(); var index = 0; var position = 0L; var playing = false; var prepared = false
        var shuffle = false; var repeat = Player.REPEAT_MODE_OFF

        override fun getState(): State = State.Builder()
            .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
            .setPlaylist(items.mapIndexed { i, item -> MediaItemData.Builder("$i-${item.mediaId}").setMediaItem(item).setDurationUs(200_000_000).build() })
            .setCurrentMediaItemIndex(if (items.isEmpty()) C.INDEX_UNSET else index)
            .setContentPositionMs(position)
            .setPlayWhenReady(playing, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(if (items.isEmpty() || !prepared) Player.STATE_IDLE else Player.STATE_READY)
            .setShuffleModeEnabled(shuffle).setRepeatMode(repeat)
            .build()

        override fun handleSetMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
            // What the real player needs of an item: an address, which a controller does not hand back.
            check(mediaItems.all { it.localConfiguration != null })
            items = mediaItems.toList(); index = startIndex.coerceAtLeast(0); position = startPositionMs.coerceAtLeast(0)
            return Futures.immediateVoidFuture()
        }
        override fun handleAddMediaItems(index: Int, mediaItems: MutableList<MediaItem>): ListenableFuture<*> {
            items = items.take(index) + mediaItems + items.drop(index); return Futures.immediateVoidFuture()
        }
        override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
            index = mediaItemIndex; position = positionMs.coerceAtLeast(0); return Futures.immediateVoidFuture()
        }
        override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> { playing = playWhenReady; return Futures.immediateVoidFuture() }
        override fun handlePrepare(): ListenableFuture<*> { prepared = true; return Futures.immediateVoidFuture() }
        override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> { shuffle = shuffleModeEnabled; return Futures.immediateVoidFuture() }
        override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> { repeat = repeatMode; return Futures.immediateVoidFuture() }
        override fun handleRelease(): ListenableFuture<*> = Futures.immediateVoidFuture()

        fun names() = items.map { it.mediaId.substringAfterLast(':') }
    }

    private val players = mutableListOf<ServicePlayer>()
    private val sessions = mutableListOf<MediaSession>()
    private val player get() = players.last()

    private var engineUp = true
    private val asked = mutableListOf<String>()
    private fun track(name: String) = CatalogTrack("spotify:track:$name", name, "Artist", durationMs = 200_000)

    private val local = LocalControls(context, scope, ArtStore(context),
        offlineTracks = { uri -> if (uri == "spotify:playlist:p") listOf("a", "b", "c").map(::track) else if (uri == "spotify:track:kept") listOf(track("kept")) else emptyList() },
        fullyKept = { it == "spotify:playlist:p" },
        bind = { app ->
            players += ServicePlayer()
            sessions += MediaSession.Builder(app, player).setId("service-${players.size}").build()
            MediaController.Builder(app, sessions.last().token).buildAsync()
        },
        engineConnected = { engineUp },
        catalogue = { uris ->
            asked += uris
            check(engineUp) { "no session" }
            uris.map { track(it.substringAfterLast(':')) }
        })
    private val errors = mutableListOf<String>()

    init { scope.launch { local.errors.collect { errors += it } } }

    @After fun tearDown() {
        local.disconnect()
        scope.cancel()
        sessions.forEach { it.release() }
    }

    /**
     * Lets the main thread and the disk's threads finish what was asked, with the clock moving as it
     * does on a watch: a controller tells an old position from a new one by the time it came.
     */
    private fun settle(until: () -> Boolean = { true }) {
        repeat(200) {
            main.idleFor(Duration.ofMillis(5))
            if (it > 5 && until()) return
            Thread.sleep(10)
        }
        assertTrue("never settled", until())
    }

    private fun add(uri: String): Boolean {
        val answer = scope.async { local.addToQueue(uri) }
        settle { answer.isCompleted }
        return answer.getCompleted()
    }

    private fun playTheList(at: String) {
        local.playContext("spotify:playlist:p", "spotify:track:$at", label = "Lista")
        settle { players.isNotEmpty() && player.items.isNotEmpty() && player.playing }
    }

    /** Two minutes of pause: the watch lets its player go. */
    private fun rest() {
        local.setPlaying(false)
        settle { !player.playing }
        main.idleFor(Duration.ofMinutes(3))
        settle { !local.isConnected }
    }

    private fun playAgain() {
        val before = players.size
        local.setPlaying(true)
        settle { players.size > before && player.playing }
    }

    @Test fun aSongGoesRightAfterTheOnePlaying() {
        playTheList(at = "b")
        assertTrue(add("spotify:track:x"))
        assertEquals(listOf("a", "b", "x", "c"), player.names())
        assertTrue(errors.isEmpty())
    }

    @Test fun aSongAddedByHandIsStillThereAfterARest() {
        playTheList(at = "a")
        assertTrue(add("spotify:track:x"))
        local.seekTo(61_000)
        settle { player.position == 61_000L }
        rest()
        playAgain()
        assertEquals(listOf("a", "x", "b", "c"), player.names())
        assertEquals("a", player.items[player.index].mediaId.substringAfterLast(':'))
        assertEquals(61_000.0, player.position.toDouble(), 500.0)
    }

    @Test fun pausedOnASongAddedByHandItGoesOnFromThere() {
        playTheList(at = "a")
        assertTrue(add("spotify:track:x"))
        local.next()
        settle { player.index == 1 }
        local.seekTo(42_000)
        settle { player.position == 42_000L }
        rest()
        playAgain()
        assertEquals("x", player.items[player.index].mediaId.substringAfterLast(':'))
        assertEquals(42_000.0, player.position.toDouble(), 500.0)
        assertEquals(listOf("a", "x", "b", "c"), player.names())
        assertEquals("spotify:track:x", local.nowPlaying.value.snapshot?.track?.uri)
    }

    @Test fun addingToARestedPlayerWakesItAndKeepsItsPlace() {
        playTheList(at = "b")
        rest()
        // The engine went with the player, and comes back with it.
        engineUp = false
        val answer = scope.async { local.addToQueue("spotify:track:x") }
        settle { players.size == 2 }
        assertFalse(answer.isCompleted)
        assertTrue("nothing asked of an engine that is not there", asked.isEmpty())
        engineUp = true
        main.idleFor(Duration.ofSeconds(5))
        settle { answer.isCompleted }
        assertTrue(answer.getCompleted())
        assertEquals(listOf("a", "b", "x", "c"), player.names())
        assertEquals(1, player.index)
        assertTrue(errors.isEmpty())
    }

    @Test fun wokenOnlyForTheQueueItGoesBackToSleep() {
        playTheList(at = "a")
        rest()
        assertTrue(add("spotify:track:kept"))
        assertTrue(local.isConnected)
        main.idleFor(Duration.ofMinutes(3))
        settle()
        assertFalse("the player stays bound", local.isConnected)
        // And what it was woken for is not lost with it.
        playAgain()
        assertEquals(listOf("a", "kept", "b", "c"), player.names())
    }

    @Test fun wokenOnlyForTheShuffleItGoesBackToSleep() {
        playTheList(at = "a")
        rest()
        local.setShuffle(true)
        settle { players.size == 2 && player.shuffle }
        main.idleFor(Duration.ofMinutes(3))
        settle()
        assertFalse("the player stays bound", local.isConnected)
    }

    @Test fun aPhoneThatTakesTheMusicBackIsNotTakenOverByASongStillWaiting() {
        playTheList(at = "b")
        rest()
        engineUp = false
        val answer = scope.async { local.addToQueue("spotify:track:x") }
        settle { players.size == 2 }
        // What ActivePlayback does when the phone starts playing.
        local.stop()
        engineUp = true
        main.idleFor(Duration.ofSeconds(5))
        settle { answer.isCompleted }
        assertFalse(answer.getCompleted())
        assertFalse("the watch's player came back", local.isConnected)
        assertEquals(2, players.size)
        assertTrue(errors.isEmpty())
    }

    @Test fun aListStillBeingReadDoesNotTakeTheMusicBackFromThePhone() {
        playTheList(at = "a")
        engineUp = false
        local.playContext("spotify:track:x")
        settle()
        local.stop()
        engineUp = true
        main.idleFor(Duration.ofSeconds(5))
        settle()
        assertFalse(local.isConnected)
        assertEquals(1, players.size)
    }

    /** A list that is not on the watch, picked after a rest: the engine is what reads it. */
    @Test fun aListPickedAfterARestWaitsForTheEngine() {
        playTheList(at = "a")
        rest()
        engineUp = false
        local.playContext("spotify:track:x")
        settle { players.size == 2 }
        assertTrue(asked.isEmpty())
        engineUp = true
        main.idleFor(Duration.ofSeconds(5))
        settle { player.playing && player.names() == listOf("x") }
        assertTrue(errors.isEmpty())
    }

    @Test fun aSongOnTheWatchNeedsNoEngine() {
        playTheList(at = "a")
        engineUp = false
        assertTrue(add("spotify:track:kept"))
        assertTrue(asked.isEmpty())
        assertEquals(listOf("a", "kept", "b", "c"), player.names())
    }

    @Test fun anEngineThatDoesNotComeIsSaidAsThatAndNotAsNotFound() {
        playTheList(at = "a")
        engineUp = false
        val answer = scope.async { local.addToQueue("spotify:track:x") }
        settle()
        main.idleFor(Duration.ofSeconds(20))
        settle { answer.isCompleted }
        assertFalse(answer.getCompleted())
        assertEquals(listOf(ActivePlayback.ENGINE_FAILED), errors)
        assertFalse(AckErrors.NOT_FOUND in errors)
        assertEquals(listOf("a", "b", "c"), player.names())
        assertNull(player.items.firstOrNull { it.mediaId.endsWith(":x") })
    }
}
