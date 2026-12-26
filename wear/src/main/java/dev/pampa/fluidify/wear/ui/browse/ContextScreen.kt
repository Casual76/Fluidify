package dev.pampa.fluidify.wear.ui.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.fill.Play
import com.adamglin.phosphoricons.regular.MusicNote
import com.adamglin.phosphoricons.regular.Shuffle
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.pampa.fluidify.wear.ui.common.WatchRow
import dev.antigravity.fluidengine.wear.components.FluidWearConfirmDialog
import dev.antigravity.fluidengine.wear.components.FluidWearPill
import dev.pampa.fluidify.wear.ui.common.WatchToggle
import dev.antigravity.fluidengine.wear.theme.FluidWearDimens
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.protocol.ContextPage
import dev.pampa.fluidify.wear.protocol.LibraryItem
import dev.pampa.fluidify.wear.protocol.LibraryKind
import dev.pampa.fluidify.wear.ui.common.Thumb
import dev.pampa.fluidify.wear.ui.common.failedRow
import dev.pampa.fluidify.wear.ui.common.songRowActions
import dev.pampa.fluidify.wear.ui.common.WatchList
import dev.antigravity.fluidengine.wear.components.loadingItem
import dev.antigravity.fluidengine.wear.components.noticeItem
import dev.antigravity.fluidengine.wear.components.rememberFluidWearListState
import dev.pampa.fluidify.wear.ui.theme.WearDimens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * A playlist, album, artist or Liked Songs: the cover, Play and Shuffle, then the tracks, with the
 * one playing marked as it is in the queue.
 */
@Composable
fun ContextScreen(
    app: WearApp,
    uri: String,
    title: String,
    onPlaying: () -> Unit,
    songsFrom: suspend (offset: Int) -> Result<ContextPage> = { app.library.contextFrom(uri, it) },
) {
    val localAccount by app.downloads.authority.access.collectAsStateWithLifecycle()
    val phoneAccount by app.link.accountSessions.scope.collectAsStateWithLifecycle()
    val displayedLocal = localAccount
    val displayedPhone = phoneAccount
    val data = rememberPhoneData(uri, { app.library.cachedContext(uri) }, { app.library.peekContext(uri) }) { app.library.context(uri) }
    val texts = rememberPhoneDataTexts()
    val nothingHere = stringResource(R.string.nothing_here)
    val page = data.value
    val nowState = app.controls.nowPlaying.collectAsStateWithLifecycle()
    // The song only, not the snapshot a second that carries it.
    val playingUri by remember { derivedStateOf { nowState.value.snapshot?.track?.uri } }

    // Keeping it on the watch, for listening without the phone.
    val owners by app.downloads.store.owners.collectAsStateWithLifecycle()
    val status by app.downloads.status.collectAsStateWithLifecycle()
    val kept = owners.any { it.uri == uri }
    val progress = status.owners.firstOrNull { it.uri == uri }?.takeIf { kept }
    val scope = rememberCoroutineScope()
    val keep: (Boolean) -> Unit = { wanted ->
        // Files are written and deleted: never on the main thread, one edit after the other.
        val name = page?.title ?: title
        val artUrl = page?.artUrl
        scope.launch(app.downloads.edits) {
            if (displayedLocal != null && app.downloads.authority.isCurrent(displayedLocal)) {
                if (wanted) app.downloads.keep(displayedLocal, uri, name, artUrl) else app.downloads.drop(displayedLocal, uri)
            } else if (displayedLocal == null && displayedPhone != null && app.link.accountSessions.isCurrent(displayedPhone)) {
                app.downloads.onRequest(dev.pampa.fluidify.wear.protocol.DownloadRequest(
                    uri, name, wanted, artUrl, accountSession = displayedPhone.session,
                    accountNamespace = displayedPhone.namespace))
            }
        }
    }
    var confirmDrop by remember(uri) { mutableStateOf(false) }
    val following = remember(page) { FollowingSongs(page, scope, songsFrom, startOver = data.retry) }
    val listState = rememberFluidWearListState()
    // A page for each time a hand comes to the end, and none without: a list of thousands is not read for somebody who
    // is only looking at where it stops.
    LaunchedEffect(listState, following) {
        var byHand = false
        snapshotFlow { listState.isScrollInProgress to listState.endInSight() }.collect { (scrolling, end) ->
            if (scrolling) byHand = true
            if (byHand && end) {
                byHand = false
                following.goOn()
            }
        }
    }

    WatchList(title = page?.title?.ifEmpty { null } ?: title, state = listState) {
        page?.unavailableReason?.let { unavailableItem(it, data, texts); return@WatchList }
        item {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Thumb(
                    artKey = page?.artKey,
                    artUrl = page?.artUrl,
                    art = app.art,
                    fallback = kindIcon(kindOf(uri)),
                    size = 72.dp,
                    large = true,
                    modifier = Modifier.clip(ContinuousCornerShape(FluidRadius.Card)),
                )
            }
        }
        item {
            // Nothing to play in a list known to be empty; one still loading can be asked for.
            val playable = page?.tracks?.isEmpty() != true
            fun play(shuffle: Boolean) {
                app.controls.playContext(uri, shuffle = shuffle, label = page?.title ?: title)
                onPlaying()
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlayPill(PhosphorIcons.Fill.Play, stringResource(R.string.play), playable) { play(shuffle = false) }
                PlayPill(PhosphorIcons.Regular.Shuffle, stringResource(R.string.shuffle), playable) { play(shuffle = true) }
            }
        }
        // Playlists, albums and Liked Songs only: an artist has no fixed list of tracks to keep.
        if (kindOf(uri) != LibraryKind.ARTIST) {
            item {
                WatchToggle(
                    label = stringResource(R.string.keep_on_watch),
                    labelMaxLines = WearDimens.NameLines,
                    checked = kept,
                    onCheckedChange = { wanted ->
                        // Turning it off deletes the files: asked first, when there are any.
                        if (!wanted && (progress?.done ?: 0) > 0) confirmDrop = true else keep(wanted)
                    },
                    secondaryLabel = progress?.let { keptProgress(it.done, it.tracks) },
                )
            }
        }
        val loaded = phoneDataNotices(data, texts)
        when {
            loaded == null -> Unit
            loaded.tracks.isEmpty() -> noticeItem(nothingHere)
            // By position as well as by uri: Spotify lets a playlist hold the same song twice, and a
            // key used twice takes the list down.
            else -> {
                val songs = following.songs
                items(Rows(songs.size), key = { "$it:${songs[it].uri}" }) { index ->
                    val track = songs[index]
                    val song = songRowActions(track.uri, track.title)
                    WatchRow(
                        title = track.title,
                        subtitle = track.subtitle.ifEmpty { null },
                        modifier = song.modifier,
                        selected = true.takeIf { track.uri == playingUri },
                        onClick = {
                            app.controls.playContext(uri, startTrackUri = track.uri, label = loaded.title, startCopy = songs.copyAt(index))
                            onPlaying()
                        },
                        onLongClick = song.onLongClick,
                        leading = { Thumb(track.artKey, track.artUrl, app.art, PhosphorIcons.Regular.MusicNote) },
                    )
                }
                when {
                    following.failed -> failedRow(texts.failed, texts.retry) { following.retry() }
                    following.reading -> loadingItem(texts.loading)
                }
            }
        }
    }

    val done = progress?.done ?: 0
    FluidWearConfirmDialog(
        show = confirmDrop,
        onDismissRequest = { confirmDrop = false },
        title = stringResource(R.string.orologio_drop_title),
        text = if (done > 0) pluralStringResource(R.plurals.orologio_drop_text, done, done) else null,
        onConfirm = {
            confirmDrop = false
            keep(false)
        },
        destructive = true,
        confirmLabel = stringResource(R.string.orologio_drop_confirm),
    )
}

/** Which copy of its song the one at [row] is, from zero: a list can have the same one more than once. */
internal fun List<LibraryItem>.copyAt(row: Int): Int {
    val uri = this[row].uri
    return subList(0, row).count { it.uri == uri }
}

/** The places of a list by themselves, for rows told apart by where they are: nothing is copied to make them. */
private class Rows(override val size: Int) : AbstractList<Int>() {
    override fun get(index: Int): Int = index
}

/** Whether the last song is on screen or about to be: after it come the row that waits and the room at the end. */
private fun TransformingLazyColumnState.endInSight(): Boolean {
    val last = layoutInfo.visibleItems.lastOrNull()?.index ?: return false
    return last >= layoutInfo.totalItemsCount - EndRows
}

/**
 * The songs of a list: those of its [first] page, a hundred, and the ones after them, which used to be left out without a
 * word. They are asked for a page at a time, as the end is reached.
 *
 * Each page is asked for from a little before the end of what is here. The phone's list may have changed since: with a
 * song taken out further up all the others are a place earlier, and going on by the number skipped one. The last songs
 * here are found again in the page, wherever they are by now, and it goes on after them; see [placeAfter].
 */
private class FollowingSongs(
    private val first: ContextPage?,
    private val scope: CoroutineScope,
    private val songsFrom: suspend (offset: Int) -> Result<ContextPage>,
    /** Asks for the first page again: the list is not the one that is here any more. */
    private val startOver: () -> Unit,
) {
    /** Grows at its end, and is read as it is: neither copies the thousands that may be in it. */
    private val held = mutableStateListOf<LibraryItem>().apply { addAll(first?.tracks.orEmpty()) }
    val songs: List<LibraryItem> get() = held.toList()
    var reading by mutableStateOf(false)
        private set
    /** Nothing is asked again after this but by [retry]. */
    var failed by mutableStateOf(false)
        private set

    /** Where the phone's list goes on after what is here, and how long it is, by its last word. */
    private var next = held.size
    private var total = first?.let { countOf(it) } ?: 0

    fun goOn() {
        if (!failed) read()
    }

    fun retry() {
        failed = false
        read()
    }

    private fun read() {
        if (reading || next >= total) return
        reading = true
        scope.launch {
            val from = (next - Overlap).coerceAtLeast(0)
            val answer = songsFrom(from).getOrNull()?.takeIf { it.unavailableReason == null }
            reading = false
            if (answer == null) {
                failed = true
                return@launch
            }
            val page = answer.tracks
            val place = placeAfter(held.takeLast(next - from).map { it.uri }, page.map { it.uri })
            if (place == null) {
                held.clear()
                held.addAll(first?.tracks.orEmpty())
                next = held.size
                startOver()
                return@launch
            }
            if (place.gone > 0) held.removeRange(held.size - place.gone, held.size)
            held.addAll(page.subList(place.at, page.size))
            next = from + page.size
            // Nothing after them is the end, whatever is counted.
            total = if (place.at < page.size) countOf(answer) else next
        }
    }

    /** A phone of before 3.0 says it in the total. */
    private fun countOf(page: ContextPage) = page.rows ?: page.total
}

/** A page goes on from [at]; the last [gone] of the songs before it are not in the list any more. */
internal data class PagePlace(val at: Int, val gone: Int)

/**
 * Where [page] goes on after the songs [here], which are the last ones read; it was asked for from the first of these.
 *
 * They are at its beginning, if nothing has changed. If something has, a few of them in a row say where they are by now,
 * and one by itself does not: a song can be in the list twice, and going on after its other copy left out all there was
 * between the two. Null when they are nowhere, or in more places than one: the list is then to be read from the top.
 */
internal fun placeAfter(here: List<String>, page: List<String>): PagePlace? {
    if (page.take(here.size) == here) return PagePlace(here.size, gone = 0)
    for (gone in 0..here.size - InARow) {
        val row = here.subList(here.size - gone - InARow, here.size - gone)
        val places = (0..page.size - InARow).filter { page.subList(it, it + InARow) == row }
        if (places.isNotEmpty()) return places.singleOrNull()?.let { PagePlace(it + InARow, gone) }
    }
    return null
}

/** "3 of 24", or that the list of songs has not been read yet: "0 of 0" said neither. */
@Composable
internal fun keptProgress(done: Int, tracks: Int): String =
    if (tracks == 0) stringResource(R.string.orologio_preparing) else stringResource(R.string.kept_progress, done, tracks)

/**
 * Play or Shuffle. Off, it is drawn here: the engine's pill has no such state, and one that only
 * looked faded would still sink and buzz under the finger.
 */
@Composable
private fun RowScope.PlayPill(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    if (enabled) {
        FluidWearPill(onClick = onClick, modifier = Modifier.weight(1f)) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(WearDimens.PillIcon))
        }
    } else {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(FluidWearDimens.MinTouchTarget)
                .semantics {
                    contentDescription = label
                    role = Role.Button
                    disabled()
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(FluidWearDimens.PillHeight)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = OffPillAlpha), FluidCapsuleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = OffGlyphAlpha),
                    modifier = Modifier.size(WearDimens.PillIcon),
                )
            }
        }
    }
}

/** How many songs a page has in common with what is here; see [FollowingSongs]. */
private const val Overlap = 10

/** How many songs one after the other tell a place of the list from another; see [placeAfter]. */
private const val InARow = 3

/** Rows from the bottom at which the end of the songs is in sight. */
private const val EndRows = 4

private const val OffPillAlpha = 0.08f
private const val OffGlyphAlpha = 0.38f
