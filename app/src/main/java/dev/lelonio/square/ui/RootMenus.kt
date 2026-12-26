package dev.lelonio.square.ui

import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.ui.components.SharedTrackCard
import dev.lelonio.square.ui.components.FriendsPanel
import dev.lelonio.square.ui.player.AddToPlaylistSheet
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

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
internal data class NamingRequest(
    val playlist: CatalogPlaylist?,
    /** What to do with the playlist once it is there: the sheet that asked for it puts its songs in (M2). */
    val then: ((CatalogPlaylist) -> Unit)? = null,
)

/** What a song's menu is asked about: the song, and where its row is. */
internal data class TrackMenuRequest(
    val track: CatalogTrack,
    /** The list it was asked from: an album's own rows do not offer that album. */
    val page: String? = null,
    val albumPage: Boolean = false,
    val removable: Boolean = false,
    val removeOccurrence: (() -> Unit)? = null,
    /** A recent search: the menu can take it out of the list too (L10). */
    val removeFromHistory: (() -> Unit)? = null,
    /** A row of the queue: «Play» goes to it, and does not put a list of one song in place of the queue. */
    val playHere: (() -> Unit)? = null,
    /** It is what is playing: it can be heard, connection or not. */
    val current: Boolean = false,
) {
    /** Whether «Play» can be heard now: what is on this phone can, and what is playing is being heard. */
    fun playable(offline: Boolean, downloaded: Boolean): Boolean =
        current || !dev.lelonio.square.ui.components.trackUnavailable(track.uri, offline, downloaded)
}

/** What the menu of a row of the queue is asked with. [gone] when «Play» finds the song no longer there. */
internal fun queueMenuRequest(
    queue: dev.lelonio.square.playback.DisplayedPlaybackQueue,
    entry: dev.lelonio.square.ui.player.QueueEntry,
    begins: () -> Unit = {},
    gone: () -> Unit,
) = TrackMenuRequest(
    queue.song(entry),
    playHere = { if (queue.play(entry)) begins() else gone() },
    current = entry.isCurrent,
)

/**
 * What is open above the app. Written by the root and its screens, read only by the menus below.
 *
 * Every opening goes through a function here, which is also where the trace of the opening starts
 * (P0, [FluidifyTrace.menuOpening]): the tap, not the first frame.
 */
@Stable
internal class RootMenus {
    val deleting = mutableStateOf<CatalogPlaylist?>(null)
    val naming = mutableStateOf<NamingRequest?>(null)
    val shared = mutableStateOf<CatalogTrack?>(null)
    val friends = mutableStateOf(false)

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

/** «Delete this playlist?», in a scope of its own: opening it must not run the root again. */
@Composable
internal fun DeletePlaylistAlert(menus: RootMenus, onDelete: (uri: String) -> Unit) {
    val res = LocalContext.current.resources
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
                    { menus.deleting.closeThen(target) { onDelete(target.uri) } },
                    FluidAlertAction.Emphasis.Destructive,
                ),
            )
        },
    )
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
    val scope = rememberCoroutineScope()

    val cancel = stringResource(R.string.cancel)
    DeletePlaylistAlert(menus, onDelete = viewModel::deletePlaylist)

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
                if (playlist != null) viewModel.renamePlaylist(playlist.uri, name)
                else {
                    val before = viewModel.libraryPlaylists().map { it.uri }.toSet()
                    val made = viewModel.createPlaylist(name)
                    request.then?.let { then -> scope.launch {
                        made.join()
                        // The one that was not there. Nothing when it could not be made, which the app says by itself.
                        viewModel.libraryPlaylists().firstOrNull { it.uri !in before && it.name == name.trim() }?.let(then)
                    } }
                }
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
        message = { asked ->
            res.getString(
                if (asked.fromWatch) R.string.download_removal_watch else R.string.download_removal_message, asked.name)
        },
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
        dev.lelonio.square.ui.downloads.LegacyDownloadsChoice(choice, viewModel.legacyRecipientName(choice), legacyError,
            viewModel::confirmLegacyDownloads, { viewModel.postponeLegacyDownloads(choice) })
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
    /** Whether a song can be put in a playlist now: see [MainViewModel.reachesSpotify]. */
    canAdd: kotlinx.coroutines.flow.StateFlow<Boolean>,
    onPlay: (CatalogTrack) -> Unit,
    /** True when the playlists are there to choose from. If not, the card stays: it was all there was on the screen. */
    onAddToPlaylist: (CatalogTrack) -> Boolean,
) {
    val shared = menus.shared.value
    val adds by canAdd.collectAsStateWithLifecycle()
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
            if (onAddToPlaylist(track)) menus.shared.value = null
        },
        onDismiss = { menus.shared.value = null },
        canAdd = adds,
    )
}

/**
 * The one «add to playlist» sheet, over everything including the player: opened from a track row in
 * the library and from the plus in the player, one sheet with one state. Its state is collected here,
 * so the sheet opening and every playlist it writes to wake this and not the app.
 */
@Composable
internal fun RootAddToPlaylist(menus: RootMenus, viewModel: MainViewModel) {
    val context = LocalContext.current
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
        onCreate = if (!viewModel.canEditPlaylists) null else { { menus.askNewPlaylist(viewModel, context) } },
    )
}

private fun MainViewModel.libraryPlaylists(): List<CatalogPlaylist> =
    (state.value as? MainViewModel.UiState.Ready)?.playlists.orEmpty()

/**
 * «New playlist» over the list of them, in the sheet and in the player. As in the library: whether it can be made is
 * seen before the name is asked for, or it would be written for nothing.
 */
internal fun RootMenus.askNewPlaylist(viewModel: MainViewModel, context: android.content.Context) {
    viewModel.withoutNetwork()?.let { AppNotices.say(context, context.getString(it)) }
        ?: askName(viewModel.newPlaylistRequest())
}

/**
 * The name of a playlist that does not exist yet, and into it what the sheet is for now: at the tap, and not once the
 * playlist is there. Opened for another song in the meantime, it was that one that went in (A5).
 */
internal fun MainViewModel.newPlaylistRequest(): NamingRequest {
    val opened = addToPlaylist.value
    return NamingRequest(null, then = { made -> addToNewPlaylist(opened, made) })
}

/**
 * Puts what the sheet was [opened] for in the playlist just [made] from it. The sheet is asked again, because what it
 * lists was read as it opened. Closed in the meantime, or at something else by now, it is left as it is found, and the
 * songs go in behind it: or the new playlist would be there with nothing in it and nobody to say why (D5).
 */
private fun MainViewModel.addToNewPlaylist(opened: MainViewModel.AddToPlaylistState, made: CatalogPlaylist) {
    if (addToPlaylist.value.revision != opened.revision) return addBehindTheSheet(opened, made)
    val songs = opened.batch
    if (songs == null) openAddToPlaylist(opened.trackUri, opened.trackTitle, asSheet = opened.open) else {
        // The list the songs come from is the one the sheet does not offer.
        val offered = opened.playlists.map { it.uri }.toSet()
        val source = libraryPlaylists().firstOrNull {
            (it.editable == true || it.uri.endsWith(":collection")) && it.uri !in offered && it.uri != made.uri
        }
        openAddAllToPlaylist(songs.map { CatalogTrack(it, "", "") }, opened.trackTitle, source?.uri)
    }
    addToPlaylist(made)
}

/** The radio being asked for, collected here and not in the root. */
@Composable
internal fun RootRadioFeedback(viewModel: MainViewModel, modifier: Modifier) {
    val radioRequest by viewModel.radioRequest.collectAsStateWithLifecycle()
    dev.lelonio.square.ui.requests.I07RadioFeedback(radioRequest, viewModel::cancelRadio, modifier)
}
