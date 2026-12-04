package dev.lelonio.square.data.wrapped

import java.time.LocalDate
import java.time.Month

/**
 * When it is worth asking Spotify for the Wrapped at all.
 *
 * The Wrapped is a season, not a page: Spotify opens it at the start of December (29 November in
 * 2023, 4 December in 2024, 3 December in 2025) and lets it go during January. Fluidify asks only
 * inside a window around those dates, so out of season there is no request, no chip and nothing
 * to fail; inside it, the answer decides (an account with no Wrapped, or a feed Spotify has
 * closed, shows nothing either).
 *
 * Fluidify's own rule, not Square's: Square asks once a run all year round.
 */
object WrappedSeason {

    /** The first day the window is open: a little before Spotify has ever opened it. */
    const val OPENS_DAY_OF_NOVEMBER = 15

    /** The last day of January the window is still open, for the year before. */
    const val CLOSES_DAY_OF_JANUARY = 31

    /**
     * The year whose Wrapped could be out on [today], or null out of season: from 15 November
     * to 31 December it is this year's, in January last year's.
     */
    fun yearOn(today: LocalDate): Int? = when {
        today.month == Month.DECEMBER -> today.year
        today.month == Month.NOVEMBER && today.dayOfMonth >= OPENS_DAY_OF_NOVEMBER -> today.year
        today.month == Month.JANUARY && today.dayOfMonth <= CLOSES_DAY_OF_JANUARY -> today.year - 1
        else -> null
    }

    /**
     * Whether a Wrapped read for [year] is still the one to show on [today]: not after the
     * season has closed, and not last year's once this year's window has opened.
     */
    fun stillShown(year: Int, today: LocalDate): Boolean = yearOn(today) == year
}
