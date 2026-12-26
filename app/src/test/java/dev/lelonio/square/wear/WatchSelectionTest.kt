// SPDX-License-Identifier: GPL-3.0-or-later
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.wear

import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.Looper
import android.os.Process
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.playback.CoreHost
import dev.lelonio.square.playback.MediaBrowseTree
import dev.lelonio.square.playback.SessionLikedTracks
import dev.lelonio.square.playback.toQueueItem
import dev.pampa.fluidify.wear.protocol.AckErrors
import dev.pampa.fluidify.wear.protocol.Command
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** A playlist chosen on the watch, through the real [PhoneWearBridge] and [MediaBrowseTree], to the player. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = WatchSelectionTest.Host::class)
class WatchSelectionTest {
    class Host : Application(), CoreHost { override val qualityIsAutomatic = false }

    private val context get() = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val account = AccountLocalDataFixture()
    private lateinit var bridge: PhoneWearBridge
    private lateinit var tree: MediaBrowseTree
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaLibrarySession
    private lateinit var policy: AutoCloseable
    private val chosen = mutableListOf<String?>()

    /** The lists the watch asks for, each read when it is let through. */
    private val lists = mutableMapOf<String, CompletableDeferred<List<CatalogTrack>>>()

    @Before fun setup() {
        SpotifyNetworkPolicy.setManual(false)
        policy = SpotifyNetworkPolicy.bindNative(enter = { AutoCloseable {} }) {}
        runBlocking { account.connect() }
        val app = SquareApplication()
        ReflectionHelpers.callInstanceMethod<Unit>(app, "attachBaseContext",
            ReflectionHelpers.ClassParameter.from(Context::class.java, context))
        ReflectionHelpers.setField(app, "accountLocalData\$delegate", lazyOf(account.accounts))
        player = ExoPlayer.Builder(context).build()
        val transport = object : ForwardingPlayer(player) {
            override fun prepare() = Unit // no synthetic address is opened here
        }
        val liked = object : SessionLikedTracks {
            override suspend fun isLiked(uri: String): Boolean? = null
            override suspend fun set(uri: String, liked: Boolean) = Unit
        }
        tree = MediaBrowseTree(context, scope, liked, account.accounts, { chosen += it }) { _, _ -> emptyList() }
        session = MediaLibrarySession.Builder(context, transport, tree).setId("watch-selection").build()
        bridge = PhoneWearBridge(app)
        bridge.browseTree = tree
        bridge.tracksOf = { uri -> lists.getValue(uri).await() }
        bridge.attach(transport)
        settle()
    }

    @After fun release() {
        bridge.detach()
        scope.cancel()
        session.release()
        player.release()
        policy.close()
    }

    private fun settle() = shadowOf(Looper.getMainLooper()).idle()

    private fun songs(vararg names: String) = names.map { CatalogTrack("spotify:track:$it", it, "Artist") }

    private fun watchAsksFor(playlist: String, shuffle: Boolean = false, song: String? = null) =
        CompletableDeferred<List<CatalogTrack>>().also { lists[playlist] = it }.let {
            val asked = I11WearRequestSession(account.accounts, checkNotNull(account.accounts.capture()), requireNativeScope = false)
            scope.async { runCatching { bridge.apply(Command.PlayContext(playlist, song, shuffle = shuffle), asked) } }
        }

    private fun <T> kotlinx.coroutines.Deferred<T>.answer(): T {
        val limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!isCompleted) {
            check(System.nanoTime() < limit) { "the watch is not answered" }
            settle()
            Thread.sleep(5)
        }
        return runBlocking { await() }
    }

    private fun phoneChooses(vararg names: String) {
        val controller = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            context.packageName, Process.myPid(), Process.myUid(), 1, 1, true, Bundle.EMPTY, true)
        val result = tree.onSetMediaItems(session, controller, songs(*names).map { it.toQueueItem() }.toMutableList(), 0, 0L)
        settle()
        // What Media3 does with the answer.
        val list = result.get(5, TimeUnit.SECONDS)
        session.player.setMediaItems(list.mediaItems, list.startIndex, 0L)
        session.player.play()
    }

    private fun playing() = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId.substringAfterLast(':') }

    @Test fun aPlaylistChosenOnTheWatchPlays() {
        val asked = watchAsksFor("spotify:playlist:watch", shuffle = true)
        lists.getValue("spotify:playlist:watch").complete(songs("one", "two"))
        assertNull(asked.answer().getOrThrow())
        assertEquals(listOf("one", "two"), playing())
        assertEquals("the player that can play it is asked for first", listOf("spotify:track:one"), chosen)
        assertTrue(player.playWhenReady)
        assertTrue(player.shuffleModeEnabled)
    }

    /** The watch shows the list it had read before: a song taken out since does not start another in its place. */
    @Test fun aSongNoLongerInTheListDoesNotStartAnother() {
        phoneChooses("playing", "after")
        val gone = watchAsksFor("spotify:playlist:watch", song = "spotify:track:gone")
        lists.getValue("spotify:playlist:watch").complete(songs("one", "two"))
        assertEquals(AckErrors.NOT_FOUND, gone.answer().getOrThrow())
        assertEquals(listOf("playing", "after"), playing())

        val there = watchAsksFor("spotify:playlist:watch", song = "spotify:track:two")
        lists.getValue("spotify:playlist:watch").complete(songs("one", "two"))
        assertNull(there.answer().getOrThrow())
        assertEquals("spotify:track:two", player.currentMediaItem?.mediaId)
    }

    /** A-11: the watch's list is still being read when another is chosen on the phone: the phone's is newer. */
    @Test fun aListChosenOnThePhoneMeanwhileWins() {
        val asked = watchAsksFor("spotify:playlist:watch")
        settle()
        phoneChooses("newer")
        lists.getValue("spotify:playlist:watch").complete(songs("one", "two"))
        assertTrue("the watch is told it plays", asked.answer().let { it.isFailure || it.getOrNull() == AckErrors.CONTEXT })
        assertEquals(listOf("newer"), playing())
    }

    /** Two playlists tapped on the watch, and the first is the slower to be read. */
    @Test fun theLastOfTwoPlaylistsWins() {
        val first = watchAsksFor("spotify:playlist:first")
        val second = watchAsksFor("spotify:playlist:second")
        lists.getValue("spotify:playlist:second").complete(songs("second"))
        assertNull(second.answer().getOrThrow())
        lists.getValue("spotify:playlist:first").complete(songs("first"))
        assertTrue(first.answer().isFailure)
        assertEquals(listOf("second"), playing())
    }
}
