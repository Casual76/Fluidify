package dev.pampa.fluidify.wear.downloads

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The night work wakes the engine for the listens of the account it signs in with, and for no others. */
class WaitingListensTest {
    @get:Rule val folder = TemporaryFolder()

    private val credentials get() = File(folder.root, "files/librespot")
    private val cache get() = File(folder.root, "cache")

    @Before fun setUp() { cache.mkdirs() }

    private fun signIn(account: String) = File(credentials, "reusable/credentials.json").run {
        parentFile!!.mkdirs()
        writeText("""{"auth_type":1,"username":"$account","auth_data":"AQ=="}""")
    }

    private fun listens(account: String, file: String, text: String) =
        File(folder.root, "files/listens/${WatchDownloadAuthority.namespace(account)}/$file").run {
            parentFile!!.mkdirs()
            writeText(text)
        }

    private fun waiting() = NightlySyncWorker.listensWaiting(credentials, cache)

    @Test fun onlyTheOwnListensOfWhoeverIsSignedIn() {
        listens("alice", "listen-outbox", "synthetic\n")
        assertFalse("nobody is in", waiting())
        signIn("bob")
        assertFalse("somebody else's", waiting())
        signIn("alice")
        assertTrue(waiting())
        listens("alice", "listen-outbox", "")
        assertFalse("an empty file is nothing to send", waiting())
        listens("alice", "pending-listen", "synthetic")
        assertTrue("the song the app was closed on", waiting())
    }

    /** From before 3.0.2: the engine decides whose they are, when it starts. */
    @Test fun theOnesLeftInTheCacheAreLookedAtToo() {
        File(cache, "listen-outbox").writeText("synthetic\n")
        assertFalse(waiting())
        signIn("alice")
        assertTrue(waiting())
    }

    /** The native side works out the same name: the same value is in its own test (events.rs, ALICE). */
    @Test fun theDirectoryIsTheOneTheEngineWritesIn() = assertEquals(
        "52c7feed328ff537ed759c7819b35600e2bb95c1c041387b5aad1c223716c87c", WatchDownloadAuthority.namespace("alice"))
}
