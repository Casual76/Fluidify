package dev.lelonio.square.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.fill.Play
import com.adamglin.phosphoricons.regular.LinkSimple
import com.adamglin.phosphoricons.regular.PencilSimple
import com.adamglin.phosphoricons.regular.Plus
import com.adamglin.phosphoricons.regular.PushPin
import com.adamglin.phosphoricons.regular.Queue
import com.adamglin.phosphoricons.regular.Trash
import com.adamglin.phosphoricons.regular.User
import com.adamglin.phosphoricons.regular.VinylRecord
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidHairline
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.ui.components.Artwork
import dev.lelonio.square.ui.components.SharedTrackCard
import dev.lelonio.square.ui.components.FriendsPanel
import dev.lelonio.square.ui.library.openLink
import dev.lelonio.square.ui.player.AddToPlaylistSheet

/*
 * The menus, sheets and alerts the app draws above everything, out of the root.
 *
 * P3 (docs/piano-4.0/ricontrollo-14-12/PRESTAZIONI.md, §2.4): their state used to be `var x by
 * remember` in `SquareApp` and was read there, in the body of a function three thousand lines long.
 * Opening any of them made that body run again. Here the state is held as objects ([RootMenus]) that
 * the root writes and never reads, and each menu reads its own in a composable of its own, which is
 * the only thing that wakes when it opens.
 */

/** A name being asked for: null playlist means one that does not exist yet. */
internal data class NamingRequest(val playlist: CatalogPlaylist?)

/** A track menu waiting to be drawn: what it is about, and where it points. */
internal data class TrackMenuRequest(
    val track: CatalogTrack,
    val removable: Boolean,
    val removeOccurrence: (() -> Unit)? = null,
    /** A recent search: the menu can take it out of the list too (L10). */
    val removeFromHistory: (() -> Unit)? = null,
)

/**
 * What is open above the app. Written by the root and its screens, read only by the menus below.
 *
 * Every opening goes through a function here, which is also where the trace of the opening starts
 * (P0, [FluidifyTrace.menuOpening]): the tap, not the first frame.
 */
@Stable
internal class RootMenus {
    val track = mutableStateOf<TrackMenuRequest?>(null)
    val playlist = mutableStateOf<CatalogPlaylist?>(null)
    val deleting = mutableStateOf<CatalogPlaylist?>(null)
    val naming = mutableStateOf<NamingRequest?>(null)
    val shared = mutableStateOf<CatalogTrack?>(null)
    val friends = mutableStateOf(false)

    fun openTrack(request: TrackMenuRequest) {
        FluidifyTrace.menuOpening(TRACK)
        track.value = request
    }

    fun openPlaylist(target: CatalogPlaylist) {
        FluidifyTrace.menuOpening(PLAYLIST)
        playlist.value = target
    }

    fun askDelete(target: CatalogPlaylist) {
        FluidifyTrace.menuOpening(DELETE)
        deleting.value = target
    }

    fun askName(request: NamingRequest) {
        FluidifyTrace.menuOpening(NAMING)
        naming.value = request
    }

    fun openShared(target: CatalogTrack?) {
        if (target != null) FluidifyTrace.menuOpening(SHARED)
        shared.value = target
    }

    fun openFriends() {
        FluidifyTrace.menuOpening(FRIENDS)
        friends.value = true
    }

    companion object {
        const val TRACK = "track-sheet"
        const val PLAYLIST = "playlist-sheet"
        const val DELETE = "delete-playlist"
        const val NAMING = "name-playlist"
        const val SHARED = "shared-track"
        const val FRIENDS = "friends"
        const val ADD_TO_PLAYLIST = "add-to-playlist"
        const val AIRPODS_SETTINGS = "airpods-settings"
    }
}

/**
 * Reads [read] here and hands the value on, so that a value which changes often (a modal opening
 * anywhere in the app) wakes this scope and [content], and not the body this is called from.
 */
@Composable
internal fun <T> ReadGate(read: () -> T, content: @Composable (T) -> Unit) {
    content(read())
}

/**
 * Closes the menu held in this state and runs [action], **only if** the menu is still [shown] (revisione,
 * medio). A menu keeps its item on screen while it leaves (about 200 ms), and its rows are still there under
 * the finger: a second tap on «Add to queue», «Pin» or «Remove» did it twice. The first tap closes it; a tap
 * on a menu on its way out, or on one already replaced by another, does nothing.
 *
 * Compared by value, not by identity (ricontrollo, grave). The engine's portal and alert keep the item they
 * were last given in a state with structural equality: opened again on the same track, the app hands a new
 * request equal to the old one, the portal keeps the old object, and [shown] is that one while the state holds
 * the new. Checked by identity, every row of the reopened menu did nothing. By value: on the way out the state
 * is null, and replaced by another item it is a different one, so the double tap stays stopped.
 */
internal inline fun <T : Any> androidx.compose.runtime.MutableState<T?>.closeThen(shown: T, action: () -> Unit) {
    if (value != shown) return
    value = null
    action()
}

/** The head of a menu about one thing: its cover, its name and a line under it. */
@Composable
private fun ColumnScope.MenuHeader(title: String, subtitle: String, artworkUrl: String?) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(url = artworkUrl, title = title, modifier = Modifier.size(58.dp), corner = 12.dp, decodeSize = 58.dp)
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                // Two: the artists and, since L8, the release date.
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    // The engine's hairline, where a 1 dp box of the app's own film was in the old track sheet
    // (`components/TrackSheet.kt`, removed: the menus are this file's popovers now).
    FluidHairline(Modifier.padding(top = 16.dp, bottom = 6.dp).padding(horizontal = 22.dp))
}

/** One action of a menu: the engine's row, an icon without a tile and no disclosure arrow. */
@Composable
private fun MenuAction(label: String, icon: ImageVector, destructive: Boolean = false, onClick: () -> Unit) {
    val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    FluidListRow(
        title = if (destructive) {
            buildAnnotatedString { withStyle(SpanStyle(color = tint)) { append(label) } }
        } else {
            AnnotatedString(label)
        },
        subtitle = "",
        leading = { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp)) },
        leadingTile = false,
        disclosure = false,
        onClick = onClick,
    )
}

/**
 * The actions of a playlist, from a long press in the library or the page's own menu.
 *
 * Was the old `TrackSheet` (removed) with a hand-made header, a 1 dp box for a divider, hand-made rows and a copy of
 * the playlist kept by hand for the exit (`lastPlaylistMenu`). The engine's portal keeps the item
 * itself while it leaves ([FluidGlassModalPortal] with `item`), and its rows are the engine's.
 */
@Composable
internal fun RootPlaylistMenu(
    menus: RootMenus,
    pinned: () -> Collection<String>,
    onTogglePinned: (String) -> Unit,
) {
    val open = menus.playlist.value
    MenuFirstFrame(RootMenus.PLAYLIST, open != null)
    val subtitle = stringResource(R.string.playlist)
    FluidGlassModalPortal(
        item = open,
        onDismissRequest = { menus.playlist.value = null },
        paneTitle = open?.name,
    ) { shown ->
        Column(Modifier.padding(vertical = 22.dp)) {
            MenuHeader(shown.name, subtitle, shown.artworkUrl)
            // First action: this is the one that costs nothing and can be undone by pressing it
            // again. Pinning is about where a row sits in the library, so it is offered for what is
            // in the library.
            val isPinned = shown.uri in pinned()
            MenuAction(stringResource(if (isPinned) R.string.unpin else R.string.pin), PhosphorIcons.Regular.PushPin) {
                menus.playlist.closeThen(shown) { onTogglePinned(shown.uri) }
            }
            // Liked Songs is Spotify's own list: it can be pinned like any other row, but there is
            // no name to change and no way to delete it.
            val editable = !shown.uri.endsWith(":collection")
            if (editable) {
                MenuAction(stringResource(R.string.rename), PhosphorIcons.Regular.PencilSimple) {
                    menus.playlist.closeThen(shown) { menus.askName(NamingRequest(shown)) }
                }
                MenuAction(stringResource(R.string.delete), PhosphorIcons.Regular.Trash, destructive = true) {
                    // Asked rather than done: see RootPlaylistAlerts.
                    menus.playlist.closeThen(shown) { menus.askDelete(shown) }
                }
            }
        }
    }
}

/**
 * What can be done with one track (from the search, the recent searches, a playlist's row menu).
 *
 * The same pane as before, now the engine's portal keeping its item through the exit: the hand-kept
 * `lastMenu` that stopped the title emptying while the pane slid out is the portal's job now.
 */
@Composable
internal fun RootTrackMenu(
    menus: RootMenus,
    resolveReleaseDate: suspend (String) -> String?,
    onPlay: (CatalogTrack) -> Unit,
    onEnqueue: (CatalogTrack) -> Unit,
    onAddToPlaylist: (CatalogTrack) -> Unit,
    /** The album page: `known` when the track names it, null when it has to be looked up. */
    onOpenAlbum: (track: CatalogTrack, known: CatalogPlaylist?) -> Unit,
    onOpenArtist: (CatalogPlaylist) -> Unit,
) {
    val open = menus.track.value
    MenuFirstFrame(RootMenus.TRACK, open != null)
    // L8: the day the record came out. A song from a search or the home page usually comes without
    // it, so the catalogue is asked once the menu is open, and the answer kept for the next time.
    val menuDates = remember { mutableStateMapOf<String, String>() }
    LaunchedEffect(open?.track?.uri) {
        val track = open?.track ?: return@LaunchedEffect
        if (track.releaseDate.isNotBlank() || track.uri in menuDates) return@LaunchedEffect
        if (!track.uri.startsWith("spotify:track:")) return@LaunchedEffect
        resolveReleaseDate(track.uri)?.let { menuDates[track.uri] = it }
    }
    val clipboard = LocalClipboardManager.current
    FluidGlassModalPortal(
        item = open,
        onDismissRequest = { menus.track.value = null },
        paneTitle = open?.track?.name,
    ) { menu ->
        val track = menu.track
        Column(Modifier.padding(vertical = 22.dp)) {
            MenuHeader(
                title = track.name,
                // L8 (Square 0975aabb): and when it came out, where the source says.
                subtitle = dev.lelonio.square.ui.components.trackMenuSubtitle(
                    track.artist,
                    dev.lelonio.square.ui.library.releaseDateLabel(
                        track.releaseDate.ifBlank { null } ?: menuDates[track.uri].orEmpty(),
                    ),
                ),
                artworkUrl = track.artworkUrl,
            )
            MenuAction(stringResource(R.string.play), PhosphorIcons.Fill.Play) {
                menus.track.closeThen(menu) { onPlay(track) }
            }
            MenuAction(stringResource(R.string.add_to_queue), PhosphorIcons.Regular.Queue) {
                menus.track.closeThen(menu) { onEnqueue(track) }
            }
            MenuAction(stringResource(R.string.add_to_playlist), PhosphorIcons.Regular.Plus) {
                menus.track.closeThen(menu) { onAddToPlaylist(track) }
            }
            // L1 (Square 067fe5d5): the record the song is on, and each artist with a page.
            val destinations = remember(track) { dev.lelonio.square.ui.components.trackMenuDestinations(track) }
            if (destinations.offersAlbum) {
                MenuAction(stringResource(R.string.go_to_album), PhosphorIcons.Regular.VinylRecord) {
                    menus.track.closeThen(menu) { onOpenAlbum(track, destinations.album) }
                }
            }
            destinations.artists.forEach { credit ->
                val label = if (destinations.artists.size == 1) {
                    stringResource(R.string.go_to_artist)
                } else {
                    stringResource(R.string.go_to_named_artist, credit.name)
                }
                MenuAction(label, PhosphorIcons.Regular.User) {
                    menus.track.closeThen(menu) { onOpenArtist(CatalogPlaylist(credit.uri!!, credit.name)) }
                }
            }
            MenuAction(stringResource(R.string.copy_link), PhosphorIcons.Regular.LinkSimple) {
                menus.track.closeThen(menu) { clipboard.setText(AnnotatedString(track.openLink())) }
            }
            menu.removeFromHistory?.let { remove ->
                MenuAction(stringResource(R.string.remove_from_recent_searches), PhosphorIcons.Regular.Trash) {
                    menus.track.closeThen(menu) { remove() }
                }
            }
            if (menu.removable) {
                MenuAction(stringResource(R.string.remove_from_playlist), PhosphorIcons.Regular.Trash, destructive = true) {
                    menus.track.closeThen(menu) { menu.removeOccurrence?.invoke() }
                }
            }
        }
    }
}

/**
 * The questions about a playlist and about downloads: delete, rename, remove a download, download an
 * artist, and the old downloads waiting for an owner. Each reads its own state here.
 *
 * The three plain questions are the engine's alert in its `item` form (COMPONENTI.md: `FluidAlert`
 * inside an `if` or a `?.let` lost its exit, the pane vanishing the instant it was answered).
 */
@Composable
internal fun RootPlaylistAlerts(
    menus: RootMenus,
    viewModel: MainViewModel,
) {
    val context = LocalContext.current
    val res = context.resources

    val deleting = menus.deleting.value
    MenuFirstFrame(RootMenus.DELETE, deleting != null)
    val deleteTitle = stringResource(R.string.delete_playlist_title)
    val cancel = stringResource(R.string.cancel)
    val delete = stringResource(R.string.delete)
    FluidAlert(
        item = deleting,
        onDismissRequest = { menus.deleting.value = null },
        title = { deleteTitle },
        message = { target -> res.getString(R.string.delete_playlist_message, target.name) },
        actions = { target ->
            listOf(
                FluidAlertAction(cancel, { menus.deleting.value = null }),
                FluidAlertAction(
                    delete,
                    // Once: a second tap on the alert on its way out does not delete again.
                    { menus.deleting.closeThen(target) { viewModel.deletePlaylist(target.uri) } },
                    FluidAlertAction.Emphasis.Destructive,
                ),
            )
        },
    )

    // The engine's prompt: one line of text, the button is the validation, and Enter confirms. It
    // has no `item` form, so it is still declared while the request is there.
    val naming = menus.naming.value
    MenuFirstFrame(RootMenus.NAMING, naming != null)
    naming?.let { request ->
        dev.antigravity.fluidengine.ui.fluid.FluidPromptAlert(
            title = stringResource(if (request.playlist == null) R.string.new_playlist else R.string.rename),
            initialValue = request.playlist?.name.orEmpty(),
            confirmLabel = stringResource(if (request.playlist == null) R.string.create else R.string.save),
            cancelLabel = cancel,
            onConfirm = { name ->
                val playlist = request.playlist
                if (playlist == null) viewModel.createPlaylist(name) else viewModel.renamePlaylist(playlist.uri, name)
                menus.naming.value = null
            },
            onDismissRequest = { menus.naming.value = null },
        )
    }

    // The one tap in the app that can cost gigabytes. The albums have already been resolved by the
    // time this appears, so the numbers in it are real rather than a guess.
    val downloadRemoval by viewModel.downloadRemoval.collectAsStateWithLifecycle()
    val removalTitle = stringResource(R.string.download_removal_title)
    val removeDownload = stringResource(R.string.remove_download)
    FluidAlert(
        item = downloadRemoval,
        onDismissRequest = { downloadRemoval?.let(viewModel::dismissDownloadRemoval) },
        title = { removalTitle },
        message = { asked -> res.getString(R.string.download_removal_message, asked.name) },
        actions = { asked ->
            listOf(
                FluidAlertAction(cancel, { viewModel.dismissDownloadRemoval(asked) }),
                FluidAlertAction(
                    removeDownload,
                    { viewModel.confirmDownloadRemoval(asked) },
                    FluidAlertAction.Emphasis.Destructive,
                ),
            )
        },
    )

    val legacyChoice by viewModel.legacyDownloadChoice.collectAsStateWithLifecycle()
    val legacyError by viewModel.legacyDownloadError.collectAsStateWithLifecycle()
    legacyChoice?.let { choice ->
        dev.lelonio.square.ui.downloads.LegacyDownloadsChoice(choice, legacyError,
            viewModel::confirmLegacyDownloads, viewModel::dismissLegacyDownloads)
    }

    val artistDownload by viewModel.artistDownload.collectAsStateWithLifecycle()
    val download = stringResource(R.string.download)
    FluidAlert(
        item = artistDownload,
        onDismissRequest = viewModel::dismissArtistDownload,
        title = { download },
        message = { asked ->
            res.getQuantityString(
                R.plurals.download_artist_confirm,
                asked.tracks.size,
                asked.tracks.size,
                asked.name,
                android.text.format.Formatter.formatShortFileSize(context, asked.estimate),
            )
        },
        actions = {
            listOf(
                FluidAlertAction(cancel, viewModel::dismissArtistDownload),
                // Not red: a download costs room, not anything that cannot be had back.
                FluidAlertAction(download, viewModel::confirmArtistDownload, FluidAlertAction.Emphasis.Preferred),
            )
        },
    )

    val editFeedback by viewModel.playlistEditFeedback.collectAsStateWithLifecycle()
    dev.lelonio.square.ui.playlist.PlaylistEditAlert(editFeedback.firstOrNull(), viewModel::dismissPlaylistEditFeedback)
}

/** The people the account follows and what they are playing; the faces in Home open it. */
@Composable
internal fun RootFriends(menus: RootMenus, viewModel: MainViewModel) {
    val open = menus.friends.value
    MenuFirstFrame(RootMenus.FRIENDS, open)
    val friends by viewModel.friends.collectAsStateWithLifecycle()
    val addFriendState by viewModel.addFriendState.collectAsStateWithLifecycle()
    FriendsPanel(
        visible = open,
        friends = friends,
        onOpenTrack = { friend ->
            menus.friends.value = false
            menus.openShared(
                CatalogTrack(
                    uri = friend.trackUri,
                    name = friend.trackName,
                    artist = friend.artist,
                    artworkUrl = friend.artworkUrl,
                ),
            )
        },
        onAddFriend = viewModel::addFriend,
        addState = addFriendState,
        onDismiss = {
            menus.friends.value = false
            viewModel.clearAddFriend()
        },
    )
}

/**
 * A song that arrived by link or from a friend. Held one beat past the dismissal: the card is still on
 * its way out, and reading the track off the state that closed it would empty the cover and the title
 * as it goes.
 */
@Composable
internal fun RootSharedTrack(
    menus: RootMenus,
    onPlay: (CatalogTrack) -> Unit,
    onAddToPlaylist: (CatalogTrack) -> Unit,
) {
    val shared = menus.shared.value
    MenuFirstFrame(RootMenus.SHARED, shared != null)
    var last by remember { mutableStateOf<CatalogTrack?>(null) }
    LaunchedEffect(shared) { shared?.let { last = it } }
    SharedTrackCard(
        visible = shared != null,
        track = shared ?: last,
        onPlay = {
            val track = menus.shared.value ?: return@SharedTrackCard
            menus.shared.value = null
            onPlay(track)
        },
        onAddToPlaylist = {
            val track = menus.shared.value ?: return@SharedTrackCard
            menus.shared.value = null
            onAddToPlaylist(track)
        },
        onDismiss = { menus.shared.value = null },
    )
}

/**
 * The one «add to playlist» sheet, over everything including the player: opened from a track row in
 * the library and from the plus in the player, one sheet with one state. Its state is collected here,
 * so the sheet opening and every playlist it writes to wake this and not the app.
 */
@Composable
internal fun RootAddToPlaylist(viewModel: MainViewModel) {
    val state by viewModel.addToPlaylist.collectAsStateWithLifecycle()
    val batch by viewModel.collectionBatch.collectAsStateWithLifecycle()
    MenuFirstFrame(RootMenus.ADD_TO_PLAYLIST, state.open)
    AddToPlaylistSheet(
        state = state,
        onSelect = viewModel::addToPlaylist,
        onDismiss = viewModel::closeAddToPlaylist,
        // L5: the whole album or playlist on its way.
        batch = batch,
        onStopBatch = viewModel::stopCollectionBatch,
        onResumeBatch = viewModel::resumeCollectionBatch,
    )
}

/** The radio being asked for, collected here and not in the root. */
@Composable
internal fun RootRadioFeedback(viewModel: MainViewModel, modifier: Modifier) {
    val radioRequest by viewModel.radioRequest.collectAsStateWithLifecycle()
    dev.lelonio.square.ui.requests.I07RadioFeedback(radioRequest, viewModel::cancelRadio, modifier)
}
