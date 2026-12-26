package dev.pampa.fluidify.wear.ui.browse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Where the next page of a list goes on, when the list may have changed since the last one. A letter is a song. */
class PagePlaceTest {
    private fun after(here: String, page: String) = placeAfter(here.map { "$it" }, page.map { "$it" })

    @Test fun aListThatIsTheSameGoesOnAfterThem() {
        assertEquals(PagePlace(10, 0), after("abcdefghij", "abcdefghijklm"))
        // Also with all of them there again further down, as an album put in twice.
        assertEquals(PagePlace(10, 0), after("abcdefghij", "abcdefghijabcdefghijklm"))
        assertEquals("and at the end there is nothing to add", PagePlace(10, 0), after("abcdefghij", "abcdefghij"))
    }

    @Test fun songsTakenOutOrPutInFurtherUpMoveThePlace() {
        assertEquals(PagePlace(8, 0), after("abcdefghij", "cdefghijklm"))
        assertEquals(PagePlace(12, 0), after("abcdefghij", "xyabcdefghijklm"))
    }

    /** What is gone from the end of what is here goes from the screen too, or what follows would come twice. */
    @Test fun theLastSongTakenOutIsNotLookedForInItsOtherCopy() {
        assertEquals(PagePlace(9, 1), after("abcdefghij", "abcdefghiklmnojpq"))
        assertEquals(PagePlace(7, 3), after("abcdefghij", "abcdefgijkl"))
    }

    @Test fun oneSongByItselfDoesNotSayWhereItGoesOn() {
        assertNull(after("abcdefghij", "klmnojpq"))
        assertNull(after("abcdefghij", "jklmno"))
    }

    @Test fun twoPlacesAreNone() {
        assertNull(after("abcdefghij", "bcdefghijklabcdefghijm"))
    }

    @Test fun norIsThereOneInAnEmptyPage() = assertNull(after("abcdefghij", ""))
}
