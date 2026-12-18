// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A row in the hand while the queue changes by itself (giro 8, the point the review could not verify). */
class QueueDragTest {
    private val height = 60f
    private fun rows(vararg names: String) = names.map { "$it#0" }
    private fun List<String>.moved(move: Pair<Int, Int>) = toMutableList().apply { add(move.second, removeAt(move.first)) }.toList()

    @Test fun aSongEndingUnderTheFingerDoesNotMoveAnother() {
        val drag = QueueDrag()
        val before = rows("now", "a", "b", "c", "d")
        drag.start("c#0", before)
        assertNull(drag.by(20f, before, height))
        // "now" ends: every row is one place up, the finger is where it was.
        val after = rows("a", "b", "c", "d")
        drag.follow(after, height)
        assertEquals("still under the finger", 80f, drag.offset)
        val move = requireNotNull(drag.by(45f, after, height))
        assertEquals("c", "c#0", after[move.first])
        assertEquals(after.moved(move), rows("a", "b", "d", "c"))
    }

    @Test fun aRowTakenOutFromAPcIsNoLongerHeld() {
        val drag = QueueDrag()
        val before = rows("now", "a", "b", "c")
        drag.start("b#0", before)
        val after = rows("now", "a", "c")
        assertNull("the row that took its place stays", drag.by(70f, after, height))
        assertNull(drag.key)
        assertEquals(0f, drag.offset)
        assertNull(drag.by(70f, after, height))
    }

    /** Between a move and the queue it makes, no place is known: one command at a time. */
    @Test fun oneMoveAtATime() {
        val drag = QueueDrag()
        var shown = rows("now", "a", "b", "c", "d")
        drag.start("a#0", shown)
        val first = requireNotNull(drag.by(65f, shown, height))
        assertEquals(1 to 2, first)
        assertNull(drag.by(65f, shown, height))
        drag.follow(shown, height)
        assertEquals(130f, drag.offset)
        shown = shown.moved(first)
        drag.follow(shown, height)
        assertEquals(70f, drag.offset)
        assertEquals(2 to 3, drag.by(0f, shown, height))
        drag.stop()
        assertNull(drag.key)
    }

    @Test fun aSongQueuedAheadDoesNotPullTheRowBack() {
        val drag = QueueDrag()
        val before = rows("now", "a", "b")
        drag.start("b#0", before)
        val after = rows("now", "new", "a", "b")
        drag.follow(after, height)
        assertEquals(-60f, drag.offset)
        assertEquals("where the finger is", 3 to 2, drag.by(-1f, after, height))
    }

    // ------------------------------------------------------------ RICONTROLLO SOLOIST 8

    /** N3. Fra la mossa e la coda che fa, arriva la stessa coda in un'altra lista (un nome completato, una copertina):
     * la riga non va mossa una seconda volta per lo stesso tratto. */
    @Test fun ricontrollo8_laStessaCodaRifattaNonRaddoppiaLaMossa() {
        val drag = QueueDrag()
        val shown = rows("now", "a", "b", "c", "d")
        drag.start("a#0", shown)
        assertEquals(1 to 2, drag.by(65f, shown, height))
        val again = shown.toList() // stesse chiavi, un'altra lista: remember(queue) la rifa' se cambia un titolo
        drag.follow(again, height)
        assertNull("una seconda mossa prima che la prima si veda", drag.by(1f, again, height))
    }
}
