// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.requests

import dev.lelonio.square.data.AccountLocalDataFixture
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReadTurnsTest {
    /** A question stuck in the engine holds the next one for a while, and not for good. */
    @Test fun thePatienceEnds() = runTest {
        val turn = OneAtATime(patienceMs = 20_000)
        val stuck = CompletableDeferred<Unit>()
        launch { turn.run { stuck.await() } }
        runCurrent()
        var at = -1L
        launch { turn.run { at = currentTime } }
        advanceTimeBy(19_999)
        assertEquals("it waits for its turn", -1L, at)
        advanceTimeBy(2)
        assertEquals("and no longer than that", 20_000L, at)
        // The stuck one ends at last: the turn is given back once, and the next ones are one at a time again.
        stuck.complete(Unit)
        runCurrent()
        var inside = 0
        var most = 0
        repeat(3) { launch { turn.run { inside++; most = maxOf(most, inside); kotlinx.coroutines.delay(10); inside-- } } }
        advanceTimeBy(100)
        assertEquals(1, most)
    }

    @Test fun oneTurnForEachAccountAndEachThing() = runTest {
        val turns = ReadTurns()
        val account = AccountLocalDataFixture()
        val a = I07RequestProof.ownerOf(account.connect("a"))
        val b = I07RequestProof.ownerOf(account.connect("b"))
        val again = I07RequestProof.ownerOf(account.connect("a"))
        assertTrue("the same account out and in: the same list", turns.of(a, "library") === turns.of(again, "library"))
        assertFalse(turns.of(a, "library") === turns.of(b, "library"))
        assertFalse(turns.of(a, "library") === turns.of(a, "home"))
    }
}
