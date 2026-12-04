package dev.lelonio.square.data.wrapped

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** When Fluidify asks for the Wrapped, and when it lets it go. */
class WrappedSeasonTest {

    private fun on(text: String) = LocalDate.parse(text)

    @Test fun outOfSeasonThereIsNothingToAsk() {
        assertNull(WrappedSeason.yearOn(on("2026-02-01")))
        assertNull(WrappedSeason.yearOn(on("2026-06-15")))
        assertNull(WrappedSeason.yearOn(on("2026-10-31")))
        assertNull(WrappedSeason.yearOn(on("2026-11-14")))
    }

    @Test fun fromMidNovemberItIsThisYearsWrapped() {
        assertEquals(2026, WrappedSeason.yearOn(on("2026-11-15")))
        assertEquals(2026, WrappedSeason.yearOn(on("2026-12-03")))
        assertEquals(2026, WrappedSeason.yearOn(on("2026-12-04")))
        assertEquals(2026, WrappedSeason.yearOn(on("2026-12-31")))
    }

    @Test fun inJanuaryItIsLastYearsUntilTheMonthEnds() {
        assertEquals(2026, WrappedSeason.yearOn(on("2027-01-01")))
        assertEquals(2026, WrappedSeason.yearOn(on("2027-01-31")))
        assertNull(WrappedSeason.yearOn(on("2027-02-01")))
    }

    @Test fun aLeapYearChangesNothing() {
        assertEquals(2027, WrappedSeason.yearOn(on("2028-01-31")))
        assertNull(WrappedSeason.yearOn(on("2028-02-29")))
    }

    @Test fun aWrappedReadEarlierGoesWhenItsSeasonIsOver() {
        // Read on 4 December, still shown over the new year...
        assertTrue(WrappedSeason.stillShown(2026, on("2026-12-04")))
        assertTrue(WrappedSeason.stillShown(2026, on("2027-01-15")))
        // ...and gone from 1 February, without anything to fail.
        assertFalse(WrappedSeason.stillShown(2026, on("2027-02-01")))
        // Last year's is never shown in this year's season.
        assertFalse(WrappedSeason.stillShown(2025, on("2026-12-04")))
    }
}
