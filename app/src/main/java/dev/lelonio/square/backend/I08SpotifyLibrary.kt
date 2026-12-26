package dev.lelonio.square.backend

import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.PageDto
import dev.lelonio.square.data.PlaylistDto
import dev.lelonio.square.data.TrackDto
import dev.lelonio.square.data.TrackList
import dev.lelonio.square.data.TrackRow
import dev.lelonio.square.data.toCatalogTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Reads an offset-paged source completely, or throws without publishing its prefix as Ready. */
internal suspend fun <T> readCompleteLibraryPages(
    checkCurrent: () -> Unit,
    page: suspend (offset: Int) -> PageDto<T>,
): List<T> {
    val loaded = mutableListOf<T>()
    var offset = 0
    var expected = 0
    while (true) {
        currentCoroutineContext().ensureActive()
        checkCurrent()
        val response = page(offset)
        currentCoroutineContext().ensureActive()
        checkCurrent()
        check(response.total >= 0) { "Invalid library total" }
        val nextOffset = offset.toLong() + response.items.size
        check(nextOffset <= Int.MAX_VALUE) { "Library offset overflow" }
        loaded += response.items
        expected = maxOf(expected, response.total)
        val more = response.next != null || nextOffset < expected
        if (!more) return loaded
        check(response.items.isNotEmpty()) { "Library pagination stopped before completion" }
        offset = nextOffset.toInt()
    }
}

/**
 * A list of songs through the listener's own application, read as [readCompleteLibraryPages] reads. An entry with nothing
 * in it is a podcast or a song gone from the catalogue, and there is no telling which: with one, or with a count that
 * does not add up or a page that is not the one asked for, the list is not [TrackList.whole].
 *
 * @param row null for that entry, and [NO_SONG] for what is no song.
 */
internal suspend fun <T> readTrackPages(
    checkCurrent: () -> Unit,
    onPage: ((List<CatalogTrack>, Boolean) -> Unit)? = null,
    page: suspend (offset: Int) -> PageDto<T>,
    row: (T) -> TrackRow?,
): TrackList {
    val rows = mutableListOf<TrackRow?>()
    val totals = mutableSetOf<Int>()
    var pages = 0
    var inPlace = true
    val entries = readCompleteLibraryPages(checkCurrent) { offset ->
        page(offset).also { read ->
            pages++
            totals += read.total
            inPlace = inPlace && (read.offset ?: offset) == offset
            rows += read.items.map(row)
            onPage?.invoke(rows.mapNotNull { it?.track }, read.next != null || offset + read.items.size < read.total)
        }
    }.size
    return TrackList(rows.filterNotNull().filter { it !== NO_SONG },
        whole = inPlace && null !in rows && entries > 0 && totals.singleOrNull() == entries, atOnce = pages == 1)
}

internal val NO_SONG = TrackRow("", null)

/** Not playable here is still in the list: its address, with no song to put in a queue. */
internal fun TrackDto.row(addedAt: String?): TrackRow? =
    if (uri.isBlank()) null else if (!uri.startsWith("spotify:track:")) NO_SONG
    else TrackRow(uri, if (isPlayable == false) null else toCatalogTrack(addedAt).copy(listedAs = linkedFrom?.uri), also = linkedFrom?.uri)

/** Existing transports only; setup is availability to TRY the Web API, never proof of access. */
internal suspend fun readSpotifyRootlist(
    accountId: String,
    checkCurrent: () -> Unit,
    primary: suspend () -> List<CatalogPlaylist>,
    fallbackReady: () -> Boolean,
    fallbackPage: suspend (offset: Int) -> PageDto<PlaylistDto>,
    fallbackUsed: (Exception) -> Unit = {},
): List<CatalogPlaylist> {
    try {
        currentCoroutineContext().ensureActive()
        checkCurrent()
        val rows = primary()
        currentCoroutineContext().ensureActive()
        checkCurrent()
        return rows
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        currentCoroutineContext().ensureActive()
        checkCurrent()
        check(fallbackReady()) { failure.message ?: "rootlist non disponibile" }
        fallbackUsed(failure)
        return readCompleteLibraryPages(checkCurrent, fallbackPage).map { dto ->
            CatalogPlaylist(dto.uri, dto.name, dto.images.firstOrNull()?.url,
                owner = dto.owner?.id,
                // The existing DTO does not carry collaborative rights. Unknown stays unknown.
                editable = if (dto.owner?.id == accountId) true else null)
        }.distinctBy { it.uri }
    }
}

/** A confirmed creation under this account is immediately writable, before another rootlist. */
internal fun createdSpotifyPlaylist(dto: PlaylistDto, accountId: String) = CatalogPlaylist(
    dto.uri, dto.name, dto.images.firstOrNull()?.url, owner = accountId, editable = true,
)
