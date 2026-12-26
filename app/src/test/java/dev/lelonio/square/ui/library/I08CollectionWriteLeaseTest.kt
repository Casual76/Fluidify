package dev.lelonio.square.ui.library

import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.nativecore.WriteFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Real dispatch/publication guard, synthetic writes. Prepared, NOT EXECUTED. */
class I08CollectionWriteLeaseTest {
    /** Whose session the engine has, and whose the write that is being made was given; both as in native/src/engine.rs. */
    @Volatile private var engine = "a"
    @Volatile private var given: String? = null
    private var taking: () -> Unit = {}
    private lateinit var native: AutoCloseable

    @Before fun online() {
        SpotifyNetworkPolicy.setManual(false)
        native = SpotifyNetworkPolicy.bindNative(enter = {
            taking()
            given = engine
            AutoCloseable { given = null }
        }) {}
    }
    @After fun reset() { native.close(); SpotifyNetworkPolicy.setManual(false) }

    @Test fun manualBlocksNewWritesAndRevokesOldReceiptEvenAfterReturningOnline() = runTest {
        val account = AccountLocalDataFixture(); account.connect()
        val old = CollectionWriteLease.capture(account.accounts)!!
        var dispatches = 0
        var commits = 0
        old.dispatch { dispatches++ }
        SpotifyNetworkPolicy.setManual(true)
        assertNull(CollectionWriteLease.capture(account.accounts))
        SpotifyNetworkPolicy.setManual(false)
        assertTrue(runCatching { old.confirm { commits++ } }.exceptionOrNull() is SpotifyNetworkPolicy.Offline)
        assertTrue(runCatching { old.dispatch { dispatches++ } }.exceptionOrNull() is SpotifyNetworkPolicy.Offline)
        val fresh = CollectionWriteLease.capture(account.accounts)!!
        fresh.dispatch { dispatches++ }; fresh.confirm { commits++ }
        assertEquals(2, dispatches)
        assertEquals(1, commits)
    }

    /** The hundred songs were in, the connection went, and the count with it: «Continue» sent them again. */
    @Test fun whatWasWrittenIsKnownEvenWhenTheConnectionGoesRightAfter() = runTest {
        val account = AccountLocalDataFixture(); account.connect()
        val lease = CollectionWriteLease.capture(account.accounts)!!
        assertEquals(100, lease.receipt { account.nativeReady = false; 100 })

        // Its own failure is what is said, and not the connection's.
        val again = AccountLocalDataFixture(); again.connect()
        val failing = CollectionWriteLease.capture(again.accounts)!!
        val failure = runCatching { failing.receipt { again.nativeReady = false; error("added:0:doubt:1-00:timed out") } }.exceptionOrNull()
        assertEquals("added:0:doubt:1-00:timed out", failure?.message)

        // And what was never begun is certainly not there.
        var begun = false
        val refused = runCatching { lease.receipt { begun = true } }.exceptionOrNull()
        assertFalse(begun)
        assertEquals(WriteFailure.UNSENT, WriteFailure.of(refused!!))
    }

    /** Another account comes in just as the engine's session is taken: it waits, and the songs go where they were sent. */
    @Test fun theSessionTakenIsOfWhoeverAsked() = runTest {
        val account = AccountLocalDataFixture(); account.connect("a")
        val lease = CollectionWriteLease.capture(account.accounts)!!
        var next: Thread? = null
        taking = {
            if (next == null) next = Thread { runBlocking { account.connect("b") }; engine = "b" }
                .also { it.start(); it.join(500) } // held back until the session is taken, and not for ever
        }
        var sentAs: String? = null
        assertEquals(1, lease.receipt { sentAs = given; 1 })
        assertEquals("a", sentAs)
        next!!.join(10_000)
        assertFalse(lease.sameAccount())
        // And from here on nothing of the first one's leaves with the session of the second.
        assertEquals(WriteFailure.UNSENT, WriteFailure.of(runCatching { lease.receipt { sentAs = given } }.exceptionOrNull()!!))
        assertEquals("a", sentAs)
    }

    /** The engine is going down or coming up: there is no session to hold on to, and whoever's came next took the songs. */
    @Test fun withNoSessionToTakeNothingIsSent() = runTest {
        val account = AccountLocalDataFixture(); account.connect("a")
        val lease = CollectionWriteLease.capture(account.accounts)!!
        native.close()
        var begun = false
        val refused = runCatching { lease.receipt { begun = true } }.exceptionOrNull()
        assertFalse(begun)
        assertEquals(WriteFailure.UNSENT, WriteFailure.of(refused!!))
    }

    @Test fun accountReplacementCannotConfirmIntoAnotherLibraryAndFailureIsNeverReplayed() = runTest {
        val account = AccountLocalDataFixture(); account.connect("a")
        val old = CollectionWriteLease.capture(account.accounts)!!
        var dispatches = 0
        var commits = 0
        assertTrue(runCatching { old.dispatch { dispatches++; error("ambiguous write") } }.isFailure)
        assertEquals(1, dispatches)
        account.connect("b")
        assertFalse(old.accountCurrent())
        assertTrue(runCatching { old.confirm { commits++ } }.exceptionOrNull() is CancellationException)
        assertTrue(runCatching { old.dispatch { dispatches++ } }.exceptionOrNull() is CancellationException)
        assertEquals(0, commits)
        assertEquals(1, dispatches)
        CollectionWriteLease.capture(account.accounts)!!.dispatch { dispatches++ }
        assertEquals(2, dispatches)
    }
}
