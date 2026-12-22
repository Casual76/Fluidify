// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** G2-24: the heart fills under the finger, and empties again when the account does not take it. */
class PendingLikesTest {
    private val song = "spotify:track:one"

    @Test fun shownAtOnceAndConfirmedByTheAccount() = runBlocking {
        val known = MutableStateFlow(emptySet<String>())
        val likes = PendingLikes(known)
        val answer = CompletableDeferred<Unit>()
        val press = launch(start = CoroutineStart.UNDISPATCHED) {
            likes.put(song) { answer.await(); known.update { it + song } }
        }
        assertEquals("before any answer", setOf(song), likes.shown.first())
        assertEquals("and nobody else is told yet", emptySet<String>(), known.value)
        answer.complete(Unit)
        press.join()
        assertEquals(setOf(song), likes.shown.first())
        assertEquals(setOf(song), known.value)
    }

    @Test fun takenBackWhenTheWriteFails() = runBlocking {
        val likes = PendingLikes(MutableStateFlow(emptySet()))
        val failure = runCatching { likes.put(song) { error("refused") } }
        assertTrue(failure.isFailure)
        assertEquals(emptySet<String>(), likes.shown.first())
    }

    @Test fun aSecondPressWritesNothing() = runBlocking {
        val likes = PendingLikes(MutableStateFlow(emptySet()))
        val answer = CompletableDeferred<Unit>()
        var writes = 0
        val press = launch(start = CoroutineStart.UNDISPATCHED) { likes.put(song) { writes++; answer.await() } }
        likes.put(song) { writes++ }
        answer.complete(Unit)
        press.join()
        assertEquals(1, writes)
        val already = PendingLikes(MutableStateFlow(setOf(song)))
        already.put(song) { writes++ }
        assertEquals(1, writes)
    }
}
