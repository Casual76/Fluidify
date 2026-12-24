// SPDX-License-Identifier: GPL-3.0-or-later
package dev.pampa.fluidify.wear.protocol.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class KeptSongsTest {
    private fun list(songs: String) = songs.map(Char::toString)
    private fun after(had: String, read: String, whole: Boolean) = songsAfterReading(list(had), list(read), whole).joinToString("")

    @Test fun onlyAWholeListTakesASongAway() {
        assertEquals("acd", after("abc", "acd", whole = true))
        assertEquals("abcd", after("abc", "acd", whole = false))
        assertEquals("where it was", "xabcy", after("abc", "xay", whole = false))
        assertEquals("first stays first", "abc", after("abc", "bc", whole = false))
        assertEquals("the order is the list's own", "cab", after("abc", "ca", whole = false))
    }

    @Test fun anEmptyListSaysNothing() {
        assertEquals("abc", after("abc", "", whole = true))
        assertEquals("abc", after("abc", "", whole = false))
        assertEquals("", after("", "", whole = true))
    }

    @Test fun theSameSongTwiceIsStillTwice() {
        assertEquals("aab", after("", "aab", whole = false))
        assertEquals("aab", after("aab", "aab", whole = false))
        assertEquals("a", after("aab", "a", whole = true))
    }

    @Test fun whateverIsReadNothingIsLostWithoutAWholeList() = repeat(2_000) { seed ->
        val random = Random(seed)
        fun some() = List(random.nextInt(8)) { ('a' + random.nextInt(9)).toString() }
        val had = some(); val read = some()
        val after = songsAfterReading(had, read, whole = false)
        assertTrue("$had + $read = $after", after.containsAll(had) && after.containsAll(read))
        var from = 0
        for (song in read) from = 1 + checkNotNull((from until after.size).firstOrNull { after[it] == song }) { "the read ones, in their order: $read in $after" }
        assertEquals("nothing comes from nowhere", (had + read).toSet(), after.toSet())
        assertEquals("the next reading adds nothing", after.sorted(), songsAfterReading(after, read, whole = false).sorted())
    }
}
