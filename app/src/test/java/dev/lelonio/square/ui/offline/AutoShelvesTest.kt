// SPDX-License-Identifier: GPL-3.0-or-later
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.ui.offline

import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaController
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.SessionError
import androidx.test.core.app.ApplicationProvider
import com.google.common.util.concurrent.ListenableFuture
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.DownloadStore
import dev.lelonio.square.data.KeptPagesStore
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.playback.MediaBrowseTree
import dev.lelonio.square.playback.SessionLikedTracks
import dev.lelonio.square.testing.EnginePages
import dev.lelonio.square.testing.GatewayPages
import dev.lelonio.square.testing.MadeUpSpotify
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.testing.StillKeys
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * What a car finds, asked for as a car does: a real [MediaBrowser], Media3's session, and the app's own account,
 * downloads and catalogue. Spotify and the network are the test's.
 */
@RunWith(RobolectricTestRunner::class)
// 33, as the other tests with this stand-in for the engine: Robolectric keeps one for each version of Android.
@Config(sdk = [33], application = SquareApplication::class,
    shadows = [SignedInApp::class, EnginePages::class, GatewayPages::class, StillKeys::class])
class AutoShelvesTest {
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()
    private lateinit var phone: PagesPhone
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var close: () -> Unit = {}
    private lateinit var car: MediaBrowser
    /** The shelves the car was told to ask for again, and the messages it was given to show. */
    private val again = CopyOnWriteArrayList<String>()
    private val said = CopyOnWriteArrayList<String>()

    @Before fun prepare() {
        File(app.filesDir, DownloadStore.DIR_NAME).deleteRecursively()
        File(app.noBackupFilesDir, KeptPagesStore.DIR_NAME).deleteRecursively()
        phone = PagesPhone(app)
    }
    @After fun clear() { close(); scope.cancel(); phone.dispose() }

    private fun carComes() {
        val player = ExoPlayer.Builder(app).build()
        val tree = MediaBrowseTree(app, scope, object : SessionLikedTracks {
            override suspend fun isLiked(uri: String): Boolean? = null
            override suspend fun set(uri: String, liked: Boolean) = error("not used")
        }, app.accountLocalData)
        val session = MediaLibrarySession.Builder(app, player, tree).setId(UUID.randomUUID().toString()).build()
        car = await(MediaBrowser.Builder(app, session.token).setListener(object : MediaBrowser.Listener {
            override fun onChildrenChanged(browser: MediaBrowser, parentId: String, itemCount: Int, params: LibraryParams?) { again += parentId }
            override fun onError(controller: MediaController, sessionError: SessionError) { said += sessionError.message }
        }).buildAsync())
        close = { car.release(); session.release(); player.release() }
    }

    private fun <T> await(future: ListenableFuture<T>): T {
        phone.until("an answer") { future.isDone }
        return future.get()
    }
    private fun shelf(name: String) = "sq/account/${app.accountLocalData.capture()!!.requestSession}/$name"
    private fun ask(name: String) = car.getChildren(shelf(name), 0, 100, null)
    private fun titles(answer: LibraryResult<com.google.common.collect.ImmutableList<MediaItem>>) =
        answer.value!!.map { it.mediaMetadata.title.toString() }
    /** The car looks at a shelf, and from then on hears of it. */
    private fun open(name: String) { await(car.subscribe(shelf(name), null)); phone.settle(); again.clear() }
    private val playlists get() = MadeUpSpotify.account("alba").playlists.map { it.name }

    /** The car has started the app by itself: whose it is is known, and Spotify comes a moment later. */
    @Test fun thePlaylistsAreAllThereOnceSpotifyHasCome() {
        phone.signIn("alba"); phone.drop(told = false)
        carComes()
        val asked = ask("sq/playlists")
        phone.settle()
        assertFalse("nothing yet is not nothing", asked.isDone)
        phone.connect()
        assertEquals(playlists, titles(await(asked)))
        assertEquals(1, MadeUpSpotify.reads("library"))
    }

    /** With no network at the start it is empty at once, and the car is told when there is something to ask for. */
    @Test fun aGarageWithNoSignalIsToldOfWhenItIsOver() {
        phone.signIn("alba"); phone.drop(told = true)
        carComes()
        open("sq/playlists")
        assertEquals(emptyList<String>(), titles(await(ask("sq/playlists"))))
        phone.connect()
        phone.until("the car is told") { shelf("sq/playlists") in again }
        assertEquals(playlists, titles(await(ask("sq/playlists"))))
    }

    /** Ten seconds are for the whole answer: past them Android Auto says that the app does not work. */
    @Test fun aSlowAnswerIsEmptyInTimeAndFullTheNext() {
        phone.signIn("alba")
        carComes()
        open("sq/playlists")
        val spotify = CountDownLatch(1)
        MadeUpSpotify.asked = { if (it == "library") spotify.await(20, TimeUnit.SECONDS) }
        try {
            val asked = List(3) { ask("sq/playlists") }
            phone.settle()
            shadowOf(Looper.getMainLooper()).idleFor(9, TimeUnit.SECONDS)
            asked.forEach { assertEquals(emptyList<String>(), titles(await(it))) }
            assertEquals("one reading for the three of them", 1, MadeUpSpotify.reads("library"))
        } finally { spotify.countDown() }
        phone.until("the car is told") { shelf("sq/playlists") in again }
        assertEquals(playlists, titles(await(ask("sq/playlists"))))
        assertEquals("and it is that one that it is given", 1, MadeUpSpotify.reads("library"))
    }

    /** By the app's own search, stopped at the door of the network: neither said to be nothing, nor left unanswered. */
    @Test fun aSearchThatCannotBeMadeSaysSo() {
        phone.signIn("alba")
        carComes()
        SpotifyNetworkPolicy.setManual(true)
        car.setMediaItem(MediaItem.Builder().setRequestMetadata(
            MediaItem.RequestMetadata.Builder().setSearchQuery("Marea").build()).build())
        phone.until("something is said") { said.isNotEmpty() }
        assertEquals(listOf(app.getString(R.string.cannot_connect)), said.toList())
        assertNotEquals(LibraryResult.RESULT_SUCCESS, await(car.getSearchResult("Luma", 0, 10, null)).resultCode)
    }
}
