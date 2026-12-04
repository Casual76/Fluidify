package dev.lelonio.square.ui.library

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * A release date as a person would write it, from however much Spotify knows
 * (L8, from Square 0975aabb by Lelonio).
 *
 * The field is a full date for most records, a month for some and a year for
 * the oldest, and printing "2019-01-01" for a record that only says 2019 is
 * inventing a day it did not come out on. Anything else is shown as it came.
 */
internal fun releaseDateLabel(date: String, locale: Locale = Locale.getDefault()): String {
    val trimmed = date.trim()
    if (trimmed.isEmpty()) return ""
    return runCatching {
        when (trimmed.length) {
            4 -> trimmed.toInt().toString()
            7 -> YearMonth.parse(trimmed).format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))
            else -> LocalDate.parse(trimmed.take(10))
                .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))
        }
    }.getOrDefault(trimmed)
}

/** The release of a list's first track, the record's own date on an album page. */
internal fun albumReleaseDate(tracks: List<dev.lelonio.square.data.CatalogTrack>): String =
    tracks.firstOrNull { it.releaseDate.isNotBlank() }?.releaseDate.orEmpty()

/**
 * An album's own artists, from its songs (L1): the ones credited on every song
 * with a page, in the order the first song credits them. A record of guests
 * still names its owner; when no artist is on every song, the first song's
 * first artist stands for the record.
 */
internal fun albumArtists(tracks: List<dev.lelonio.square.data.CatalogTrack>): List<dev.lelonio.square.data.CatalogArtist> {
    val first = tracks.firstOrNull() ?: return emptyList()
    val credited = first.artists.filter { it.uri != null }.distinctBy { it.uri }
    val everywhere = credited.filter { artist -> tracks.all { track -> track.artists.any { it.uri == artist.uri } } }
    return everywhere.ifEmpty {
        credited.take(1).ifEmpty {
            first.artistUri?.let { listOf(dev.lelonio.square.data.CatalogArtist(first.artist.substringBefore(", "), it)) }
                ?: emptyList()
        }
    }
}
