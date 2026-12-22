// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The queue on screen while a row is in the hand (G2-21): the engine moves the row at every neighbour, the
 * player hears of one move when it is put down. The cases are those of the hand-made drag this replaced
 * (QueueDragTest, giro 8 and ricontrollo Soloist 8).
 */
class QueueOrderTest {
    private fun rows(vararg names: String) = names.map { "$it#0" }
    private fun List<String>.after(move: Pair<Int, Int>) =
        toMutableList().apply { add(move.second, removeAt(move.first)) }.toList()
    private fun order(fixed: Int = 1) = QueueOrder().apply { this.fixed = fixed }

    @Test fun severalNeighboursPassedAreOneMove() {
        val order = order()
        val queue = rows("now", "a", "b", "c", "d")
        order.move(queue, 1, 2)
        order.move(queue, 2, 3)
        assertEquals(rows("now", "b", "c", "a", "d"), order.shown(queue))
        val move = requireNotNull(order.drop(queue))
        assertEquals(1 to 3, move)
        assertEquals("the queue makes what was on screen", order.shown(queue), queue.after(move))
        // Shown until the queue answers, and then the queue is what is shown.
        assertTrue(order.pending)
        order.follow(queue.after(move))
        assertFalse(order.pending)
    }

    /** Two copies of one song: the queue answers with the same keys, so there is nothing to wait for. */
    @Test fun aCopyPastAnotherCopyIsAskedForAndNotWaitedFor() {
        val order = order()
        val queue = listOf("now#0", "a#0", "a#1")
        order.move(queue, 2, 1)
        assertEquals(2 to 1, order.drop(queue))
        assertFalse(order.pending)
        assertEquals(queue, order.shown(queue))
    }

    @Test fun aRowPutBackWhereItWasAsksForNothing() {
        val order = order()
        val queue = rows("now", "a", "b", "c")
        order.move(queue, 1, 2)
        order.move(queue, 2, 1)
        assertNull(order.drop(queue))
        assertFalse(order.pending)
    }

    @Test fun aSongEndingUnderTheFingerDoesNotMoveAnother() {
        val order = order()
        val before = rows("now", "a", "b", "c", "d")
        order.move(before, 3, 4)
        assertEquals(rows("now", "a", "b", "d", "c"), order.shown(before))
        // "now" ends: every row is one place up, and "a" is the one playing.
        val after = rows("a", "b", "c", "d")
        assertEquals("the same neighbours", rows("a", "b", "d", "c"), order.shown(after))
        order.follow(after)
        val move = requireNotNull(order.drop(after))
        assertEquals("c", "c#0", after[move.first])
        assertEquals(rows("a", "b", "d", "c"), after.after(move))
    }

    @Test fun aRowTakenOutFromAPcIsNoLongerHeld() {
        val order = order()
        val before = rows("now", "a", "b", "c")
        order.move(before, 2, 3)
        val after = rows("now", "a", "c")
        assertEquals(after, order.shown(after))
        order.follow(after)
        assertFalse(order.pending)
        assertNull("the row that took its place stays", order.drop(after))
    }

    @Test fun nothingEndsUpAboveTheSongThatIsPlaying() {
        val order = order()
        val before = rows("now", "a", "b", "c")
        // Held right under the playing song, which ends.
        order.move(before, 2, 1)
        val after = rows("a", "b", "c")
        order.follow(after)
        assertEquals(rows("a", "b", "c"), order.shown(after))
        assertNull(order.drop(after))
    }

    /** B-1: the song in the hand is the next one, and the one playing ends. */
    @Test fun theHeldRowThatStartsPlayingIsLetGo() {
        for (steps in 1..2) {
            val order = order()
            val before = rows("now", "a", "b", "c")
            repeat(steps) { order.move(before, 1 + it, 2 + it) }
            val after = rows("a", "b", "c")
            assertEquals("on screen at once, before the effect", after, order.shown(after))
            order.follow(after)
            assertEquals(after, order.shown(after))
            // The finger is still down and passes another row.
            order.move(after, 0, 1)
            assertEquals(after, order.shown(after))
            assertNull("what plays is not moved", order.drop(after))
            assertFalse(order.pending)
        }
        // And let go before the list has heard that the song had changed.
        val order = order()
        order.move(rows("now", "a", "b", "c"), 1, 2)
        assertNull(order.drop(rows("a", "b", "c")))
    }

    /** B-16: another queue altogether, which happens to have the song in the hand. */
    @Test fun aRowWithNoneOfItsNeighboursLeftIsLetGo() {
        val order = order()
        order.move(rows("now", "a", "b", "c"), 1, 3)
        val after = rows("x", "y", "z", "a", "w")
        assertEquals(after, order.shown(after))
        order.follow(after)
        assertNull(order.drop(after))
    }

    /** Of the old QueueDragTest: a song added ahead of the row in the hand does not pull it back. */
    @Test fun aSongQueuedAheadDoesNotPullTheRowBack() {
        val order = order()
        val before = rows("now", "a", "b", "c", "d")
        order.move(before, 1, 2)
        order.move(before, 2, 3)
        val after = rows("now", "new", "a", "b", "c", "d")
        order.follow(after)
        assertEquals(rows("now", "new", "b", "c", "a", "d"), order.shown(after))
        val move = requireNotNull(order.drop(after))
        assertEquals(rows("now", "new", "b", "c", "a", "d"), after.after(move))
    }

    /** N3 of the Soloist check: the same queue in another list (a name, a cover filled in) is not an answer. */
    @Test fun theSameQueueMadeAgainIsNotAnAnswer() {
        val order = order()
        val queue = rows("now", "a", "b", "c", "d")
        order.move(queue, 1, 2)
        order.follow(queue.toList())
        assertEquals(rows("now", "b", "a", "c", "d"), order.shown(queue))
        assertEquals(1 to 2, order.drop(queue))
        order.follow(queue.toList())
        assertTrue("still waiting", order.pending)
        order.forget()
        assertEquals("an answer that never came", queue, order.shown(queue))
    }
}
