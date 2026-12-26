package dev.pampa.fluidify.wear.ui.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import dev.pampa.fluidify.wear.ui.theme.WearDimens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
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
    val following = remember(page) { FollowingSongs(page, scope, songsFrom) }

    WatchList(title = page?.title?.ifEmpty { null } ?: title) {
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
                val songs = loaded.tracks + following.songs
                songs.forEachIndexed { index, track -> item(key = "$index:${track.uri}") {
                    if (index == songs.lastIndex && following.expected) LaunchedEffect(index) { following.read() }
                    val song = songRowActions(track.uri, track.title)
                    WatchRow(
                        title = track.title,
                        subtitle = track.subtitle.ifEmpty { null },
                        modifier = song.modifier,
                        selected = true.takeIf { track.uri == playingUri },
                        onClick = {
                            app.controls.playContext(uri, startTrackUri = track.uri, label = loaded.title, startIndex = index)
                            onPlaying()
                        },
                        onLongClick = song.onLongClick,
                        leading = { Thumb(track.artKey, track.artUrl, app.art, PhosphorIcons.Regular.MusicNote) },
                    )
                } }
                when {
                    following.failed -> failedRow(texts.failed, texts.retry) { following.read() }
                    following.expected -> loadingItem(texts.loading)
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

/**
 * The songs after those of the [first] page, which is a hundred: the list ended there without a word. A page at a time,
 * as the last row comes on screen.
 */
private class FollowingSongs(
    private val first: ContextPage?,
    private val scope: CoroutineScope,
    private val songsFrom: suspend (offset: Int) -> Result<ContextPage>,
) {
    var songs by mutableStateOf(emptyList<LibraryItem>())
        private set
    var failed by mutableStateOf(false)
        private set
    /** The phone had no more to give, whatever it had counted. */
    private var ended by mutableStateOf(false)
    private var reading: Job? = null

    /** There are more than there are here. A phone of before 3.0 says it in the total. */
    val expected: Boolean get() = first != null && !ended && first.tracks.size + songs.size < (first.rows ?: first.total)

    fun read() {
        if (first == null || reading?.isActive == true) return
        failed = false
        reading = scope.launch {
            val answer = songsFrom(first.tracks.size + songs.size).getOrNull()?.takeIf { it.unavailableReason == null }
            if (answer == null) failed = true else {
                songs = songs + answer.tracks
                ended = answer.tracks.isEmpty()
            }
        }
    }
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

private const val OffPillAlpha = 0.08f
private const val OffGlyphAlpha = 0.38f
