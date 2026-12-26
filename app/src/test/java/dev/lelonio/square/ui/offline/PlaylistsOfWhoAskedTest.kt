// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.offline

import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.testing.EnginePages
import dev.lelonio.square.testing.GatewayPages
import dev.lelonio.square.testing.MadeUpSpotify
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.testing.StillKeys
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A playlist made, renamed, deleted or given a song by an account, with another one coming in just as the engine's session is
 * taken for it: between looking at whose the phone is and taking the session there was room for that, and the change was the
 * other's, or nobody's.
 */
@RunWith(RobolectricTestRunner::class)
// 33, with the others that have this stand-in for the engine: see OfflinePagesTest.
@Config(sdk = [33], application = SquareApplication::class,
    shadows = [SignedInApp::class, EnginePages::class, GatewayPages::class, StillKeys::class])
class PlaylistsOfWhoAskedTest {
    private lateinit var phone: PagesPhone
    private val model get() = phone.model
    private fun of(id: String) = MadeUpSpotify.account(id)

    @Before fun prepare() {
        phone = PagesPhone(ApplicationProvider.getApplicationContext())
        phone.signIn("alba")
        phone.open()
        phone.until("the pages") { phone.ready?.offline == false && model.savedAlbums.value != null && model.followedArtists.value != null }
        phone.settle()
    }
    @After fun clear() { phone.dispose() }

    /** [change] is alba's, and bruno comes in at the first session taken for it, or at the first after the library is read. */
    private fun overtaken(afterTheLibrary: Boolean = false, change: () -> Unit, arrived: () -> Boolean) {
        val theirs = of("bruno").playlists.toList()
        val now = AtomicBoolean(!afterTheLibrary)
        var next: Thread? = null
        MadeUpSpotify.asked = { if (afterTheLibrary && it == "library") now.set(true) }
        MadeUpSpotify.taking = {
            if (now.getAndSet(false)) next = Thread {
                runBlocking { phone.account.connect("bruno") }
                MadeUpSpotify.session = "bruno"
            }.also { it.start(); it.join(500) } // held back until the change has its session, and not for ever
        }
        change()
        phone.until("the change to arrive where it was asked for", arrived)
        MadeUpSpotify.taking = {}; MadeUpSpotify.asked = {}
        checkNotNull(next).join(10_000)
        assertEquals("bruno is in", "bruno", MadeUpSpotify.session)
        assertEquals("and has what was there", theirs, of("bruno").playlists.toList())
    }

    @Test fun aNewPlaylistIsOfWhoeverAskedForIt() =
        overtaken(change = { model.createPlaylist("Festa") }) { of("alba").playlists.any { it.name == "Festa" } }

    @Test fun aNewNameGoesWithTheSessionOfWhoeverGaveIt() {
        val row = of("alba").playlists[0]
        overtaken(change = { model.renamePlaylist(row.uri, "Un altro nome") }) { of("alba").playlists.any { it.name == "Un altro nome" } }
    }

    @Test fun aSongGoesInWithTheSessionOfWhoeverAddedIt() {
        val row = of("alba").playlists[0]
        val song = "spotify:track:added"
        model.openAddToPlaylist(song, "Aggiunta")
        phone.settle()
        overtaken(change = { model.addToPlaylist(row) }) { of("alba").songs[row.uri].orEmpty().any { it.uri == song } }
        assertEquals("bruno has no such list", null, of("bruno").songs[row.uri])
    }

    @Test fun aPlaylistIsDeletedByWhoeverAskedForIt() {
        val row = of("alba").playlists[0]
        overtaken(afterTheLibrary = true, change = { model.deletePlaylist(row.uri) }) { of("alba").playlists.none { it.uri == row.uri } }
    }
}
