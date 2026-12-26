// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.offline

import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.testing.EnginePages
import dev.lelonio.square.testing.GatewayPages
import dev.lelonio.square.testing.MadeUpSpotify
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.testing.StillKeys
import dev.lelonio.square.ui.MainViewModel.AddFriend
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What an account asks to change, with another one coming in before it has left. The app's own view model, gateway and
 * account authority: only Spotify, its engine and the day's keys are the test's.
 */
@RunWith(RobolectricTestRunner::class)
// 33, with the others that have this stand-in for the engine: see OfflinePagesTest.
@Config(sdk = [33], application = SquareApplication::class,
    shadows = [SignedInApp::class, EnginePages::class, GatewayPages::class, StillKeys::class])
class ChangesOfWhoAskedTest {
    private lateinit var phone: PagesPhone
    private val model get() = phone.model
    private fun of(id: String) = MadeUpSpotify.account(id)

    @Before fun prepare() { phone = PagesPhone(ApplicationProvider.getApplicationContext()) }
    @After fun clear() {
        StillKeys.reading.complete(Unit)
        StillKeys.reading = CompletableDeferred(Unit)
        phone.dispose()
    }

    private fun loaded() {
        phone.signIn("alba")
        phone.open()
        phone.until("the pages") { phone.ready?.offline == false && model.savedAlbums.value != null && model.followedArtists.value != null }
        phone.settle()
    }

    /** [change] is asked, and [meanwhile] comes while the day's keys are still being read. */
    private fun waiting(change: () -> Unit, meanwhile: () -> Unit) {
        StillKeys.reading = CompletableDeferred()
        change()
        phone.until("the change to wait for the keys") { StillKeys.waiting.get() > 0 }
        meanwhile()
        StillKeys.reading.complete(Unit)
        phone.settle()
    }

    private fun keep(row: CatalogPlaylist): () -> Unit {
        val change = model.libraryChange(row)
        return { MainScope().launch { change(true) } }
    }

    private val record = CatalogPlaylist("spotify:album:new", "New", null)

    @Test fun aRecordOfWhoeverHasGoneIsNotKeptForTheNext() {
        loaded()
        val theirs = of("bruno").albums.toList()
        waiting(keep(record)) { phone.signOut(); phone.signIn("bruno") }
        assertEquals("nothing has left", 0, MadeUpSpotify.changes.get())
        assertEquals(theirs, of("bruno").albums.toList())
    }

    @Test fun whoeverIsStillThereKeepsIt() {
        loaded()
        waiting(keep(record)) {}
        phone.until("the record") { of("alba").albums.any { it.uri == record.uri } }
        assertEquals(1, MadeUpSpotify.changes.get())
    }

    /** Between looking at whose the phone is and taking the engine's session for the change, there is no room for another. */
    @Test fun aPlaylistDoesNotGoWithTheSessionOfWhoeverComesInAsItLeaves() {
        loaded()
        val theirs = of("bruno").playlists.toList()
        val read = AtomicBoolean()
        var next: Thread? = null
        // The library is read first; the session taken after that is the change's own.
        MadeUpSpotify.asked = { if (it == "library") read.set(true) }
        MadeUpSpotify.taking = {
            if (read.getAndSet(false)) next = Thread {
                runBlocking { phone.account.connect("bruno") }
                MadeUpSpotify.session = "bruno"
            }.also { it.start(); it.join(500) } // held back until the change has its session, and not for ever
        }
        keep(CatalogPlaylist("spotify:playlist:new", "New", null))()
        phone.until("the change to arrive") { listOf("alba", "bruno").any { id -> of(id).playlists.any { it.uri.endsWith(":new") } } }
        MadeUpSpotify.taking = {}
        checkNotNull(next).join(10_000)
        assertEquals("bruno is in", "bruno", MadeUpSpotify.session)
        assertEquals(theirs, of("bruno").playlists.toList())
        assertTrue("it is where it was asked for", of("alba").playlists.any { it.uri.endsWith(":new") })
    }

    // ------------------------------------------------ «Add a friend»

    private fun answered() = phone.until("an answer: ${model.addFriendState.value}") { model.addFriendState.value != AddFriend.WORKING }

    /** The connection drops and is back, with the same account: the button is not left turning. */
    @Test fun afterAReconnectionAFriendCanBeAskedForAgain() {
        loaded()
        waiting({ model.addFriend("carla") }) {
            assertEquals(AddFriend.WORKING, model.addFriendState.value)
            phone.drop(); phone.connect()
        }
        answered()
        assertEquals("it did not get through, and is said", AddFriend.ERROR, model.addFriendState.value)
        assertEquals(emptyList<String>(), of("alba").friends.toList())
        model.addFriend("carla")
        phone.settle(); answered()
        assertEquals(AddFriend.DONE, model.addFriendState.value)
        assertEquals(listOf("carla"), of("alba").friends.toList())
    }

    @Test fun aFriendTakenAsTheConnectionGoesIsAdded() {
        loaded()
        MadeUpSpotify.written = { phone.account.nativeReady = false; phone.account.accounts.capture() }
        model.addFriend("carla")
        phone.settle(); answered()
        assertEquals(AddFriend.DONE, model.addFriendState.value)
        assertEquals(listOf("carla"), of("alba").friends.toList())
    }

    @Test fun aFriendOfWhoeverHasGoneIsNotAddedToTheNext() {
        loaded()
        waiting({ model.addFriend("carla") }) { phone.signOut(); phone.signIn("bruno") }
        answered()
        assertEquals("nothing to tell who is in now", AddFriend.IDLE, model.addFriendState.value)
        assertEquals(0, MadeUpSpotify.changes.get())
        assertEquals(emptyList<String>(), of("bruno").friends.toList())
    }

    /** Closed and opened again, the panel does not say how the one before went. */
    @Test fun theAnswerToAClosedPanelIsNotSaidInTheNextOne() {
        loaded()
        waiting({ model.addFriend("carla") }) { model.clearAddFriend() }
        phone.until("the friend") { "carla" in of("alba").friends }
        phone.settle()
        assertEquals(AddFriend.IDLE, model.addFriendState.value)
    }
}
