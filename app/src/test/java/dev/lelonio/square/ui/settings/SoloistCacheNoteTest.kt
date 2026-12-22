// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.settings

import dev.lelonio.square.R
import dev.lelonio.square.playback.soloist.SoloistCacheResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** G3b-18: with nothing kept, the note told what would be deleted under a button that was not there. */
class SoloistCacheNoteTest {
    @Test fun whatWouldBeDeletedIsSaidOnlyBesideTheButton() {
        assertNull(soloistCacheNote(clearing = false, outcome = null, bytes = 0))
        assertNull(soloistCacheNote(clearing = false, outcome = null, bytes = null))
        assertEquals(R.string.soloist_cache_note, soloistCacheNote(clearing = false, outcome = null, bytes = 5))
    }

    @Test fun howTheCleaningWentIsStillSaid() {
        assertEquals(R.string.soloist_cache_clearing, soloistCacheNote(clearing = true, outcome = null, bytes = 5))
        assertEquals(R.string.soloist_cache_cleared, soloistCacheNote(clearing = false, outcome = SoloistCacheResult.CLEARED, bytes = 0))
        assertEquals(R.string.soloist_cache_busy, soloistCacheNote(clearing = false, outcome = SoloistCacheResult.BUSY, bytes = 5))
        assertEquals(R.string.soloist_cache_error, soloistCacheNote(clearing = false, outcome = SoloistCacheResult.ERROR, bytes = 0))
    }
}
