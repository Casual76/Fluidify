// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.components

import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One list for a playlist, an album or an artist (F-7, F-8, G1-03): «Rename» and «Delete» used to be offered on
 * albums, artists and the downloaded songs, asked «Delete this playlist?», and then did nothing.
 */
class CollectionContextActionsTest {
    private val done = mutableListOf<String>()

    private fun ids(uri: String, standing: CollectionStanding, page: Boolean = false): List<Int> =
        actions(uri, standing, page).map { it.label.toInt() }

    private fun actions(uri: String, standing: CollectionStanding, page: Boolean = false) = collectionContextActions(
        uri = uri, standing = standing, word = { it.toString() },
        onQueue = if (page) ({ done += "queue" }) else null, onAddAll = if (page) ({ done += "all" }) else null,
        onLibrary = { done += "library $it" }, onShare = { done += "share" }, onCopyLink = { done += "link" },
        onPin = { done += "pin" }, onRename = { done += "rename" }, onDelete = { done += "delete" },
    )

    private val links = listOf(R.string.action_share, R.string.copy_link)

    @Test fun onlyTheAccountsOwnPlaylistIsRenamedAndDeleted() {
        val mine = CollectionStanding(saved = true, mine = true, writable = true)
        assertEquals(links + listOf(R.string.pin, R.string.rename, R.string.delete), ids(PLAYLIST, mine))
        for (other in listOf(ALBUM, ARTIST, "spotify:user:someone:collection", "downloads:tracks", "local:library")) {
            val offered = ids(other, mine)
            assertFalse(other, R.string.rename in offered)
            assertFalse(other, R.string.delete in offered)
        }
    }

    /** D-11: deleted with its page open it went on being offered «Rename» and «Delete», beside «Add to library». */
    @Test fun aPlaylistDeletedWithItsPageOpenIsOnlyOfferedBack() {
        val library = CollectionStanding(saved = false, mine = false, writable = true)
        assertEquals(listOf(R.string.add_to_library) + links, ids(PLAYLIST, library.onPage(saved = false, mine = true)))
    }

    @Test fun somebodyElsesPlaylistIsTakenOutOfTheLibraryAndNotDeleted() {
        val offered = ids(PLAYLIST, CollectionStanding(saved = true, mine = false, writable = true))
        assertEquals(listOf(R.string.remove_from_library) + links + R.string.pin, offered)
    }

    @Test fun whatIsNotInTheLibraryCanBePutThere() {
        val unknown = CollectionStanding(saved = false, mine = false, writable = true)
        assertEquals(listOf(R.string.add_to_library) + links, ids(PLAYLIST, unknown))
        assertEquals(listOf(R.string.add_to_library) + links, ids(ALBUM, unknown))
        assertEquals(listOf(R.string.follow) + links, ids(ARTIST, unknown))
        assertEquals(listOf(R.string.action_unfollow) + links, ids(ARTIST, unknown.copy(saved = true)))
    }

    /** An entry offered on a guess is the one that does the wrong thing. */
    @Test fun nothingIsOfferedOnAGuessOrWithoutAConnection() {
        assertEquals(links, ids(PLAYLIST, CollectionStanding(writable = true)))
        assertEquals(links + R.string.pin, ids(PLAYLIST, CollectionStanding(saved = true, mine = true, writable = false)))
    }

    /** With no network the menu keeps its shape: what has to reach Spotify is there, and spent. */
    @Test fun withoutANetworkWhatNeedsItIsSpentAndNotGone() {
        for ((uri, standing) in listOf(
            PLAYLIST to CollectionStanding(saved = true, mine = true, writable = true),
            PLAYLIST to CollectionStanding(saved = true, mine = false, writable = true),
            ALBUM to CollectionStanding(saved = false, writable = true),
            ARTIST to CollectionStanding(saved = true, writable = true),
        )) {
            val before = actions(uri, standing, page = true)
            val without = actions(uri, standing.copy(writable = false, waiting = R.string.senza_rete_azione), page = true)
            assertEquals(before.map { it.label }, without.map { it.label })
            assertEquals(emptyList<String>(), before.filterNot { it.enabled }.map { it.label })
            val local = setOf(R.string.wf_root_enqueue_collection, R.string.wf_root_enqueue_album, R.string.action_share,
                R.string.copy_link, R.string.pin).map { it.toString() }
            assertEquals(without.map { it.label }.filter { it in local }, without.filter { it.enabled }.map { it.label })
            assertEquals("and why, under the finger and to TalkBack", setOf(R.string.senza_rete_azione.toString()),
                without.filterNot { it.enabled }.map { it.disabledReason }.toSet())
        }
    }

    private fun standing(
        uri: String, playlists: List<CatalogPlaylist>? = listOf(CatalogPlaylist(PLAYLIST, "P", owner = "me")),
        whole: Boolean = true, album: Boolean? = null, artist: Boolean? = null,
    ) = collectionStandingOf(uri, "me", playlists, whole, album, artist, pinned = false, writable = true)

    /** CA-3: «not read yet» became «no», and an album already saved was offered «Add to library». */
    @Test fun aListNotReadYetOffersNeitherToAddNorToTakeOut() {
        for (uri in listOf(ALBUM, ARTIST)) assertEquals(uri, links, ids(uri, standing(uri)))
        assertEquals(links, ids(PLAYLIST, standing(PLAYLIST, playlists = null)))
        // The downloads standing in for the library do not hold everything the library does.
        assertEquals(links, ids(PLAYLIST, standing(PLAYLIST, playlists = emptyList(), whole = false)))
    }

    @Test fun aListThatWasReadIsBelieved() {
        assertEquals(CollectionStanding(saved = true, mine = true, writable = true), standing(PLAYLIST))
        assertEquals(CollectionStanding(saved = false, mine = false, writable = true), standing("spotify:playlist:q"))
        assertEquals(true, standing(ALBUM, album = true).saved)
        assertEquals(false, standing(ARTIST, album = true, artist = false).saved)
    }

    /** CA-4: a page opened from a link, or without a connection, knows less of its playlist than the library does. */
    @Test fun aPageThatDoesNotKnowKeepsTheWordOfTheLibrary() {
        val library = CollectionStanding(saved = true, mine = true, writable = true)
        assertEquals(ids(PLAYLIST, library), ids(PLAYLIST, library.onPage(saved = null, mine = null)))
        assertEquals(CollectionStanding(saved = false, mine = false, writable = true), library.onPage(saved = false, mine = false))
        assertEquals(library, CollectionStanding(writable = true).onPage(saved = true, mine = true))
    }

    /** The shelves of the app have no page of Spotify's: the link that was copied for them opened nothing. */
    @Test fun theAppsOwnShelvesArePinnedAndNothingElse() {
        for (uri in listOf("spotify:user:someone:collection", "downloads:tracks", "local:library")) {
            assertEquals(uri, listOf(R.string.pin), ids(uri, CollectionStanding(writable = true)))
        }
    }

    @Test fun thePageAddsWhatNeedsTheWholeListAndKeepsTheOrder() {
        val saved = CollectionStanding(saved = true, writable = true, pinned = true)
        assertEquals(
            listOf(R.string.wf_root_enqueue_album, R.string.add_album_to_playlist, R.string.remove_from_library) + links + R.string.unpin,
            ids(ALBUM, saved, page = true),
        )
        assertEquals(ids(ALBUM, saved), ids(ALBUM, saved, page = true).drop(2))
    }

    @Test fun eachEntryDoesWhatItSays() {
        actions(PLAYLIST, CollectionStanding(saved = true, mine = true, writable = true), page = true).forEach { it.onClick() }
        actions(ARTIST, CollectionStanding(saved = true, writable = true)).first().onClick()
        actions(ALBUM, CollectionStanding(saved = false, writable = true)).first().onClick()
        assertEquals(listOf("queue", "all", "share", "link", "pin", "rename", "delete", "library false", "library true"), done)
    }

    private fun song(uri: String, kept: Boolean = false, downloaded: Boolean = false) = trackContextActions(
        track = CatalogTrack(uri, "Song", "Band"), word = { id, _ -> id.toString() }, kept = kept, downloaded = downloaded,
        onPlay = {}, onQueue = {}, onAddToPlaylist = {}, onOpen = {}, onFindAlbum = {}, onDownload = {}, onShare = {},
        onCopyLink = {},
    ).map { it.label.toInt() }

    /** F-31: a song here because its playlist is offered «Download», which it already was. */
    @Test fun aSongHeldByAListIsOfferedOnItsOwn() {
        assertTrue(R.string.download in song("spotify:track:a"))
        val held = song("spotify:track:a", downloaded = true)
        assertTrue(R.string.action_keep_download in held)
        assertFalse(R.string.download in held)
        assertTrue(R.string.remove_download in song("spotify:track:a", kept = true, downloaded = true))
    }

    /** Without a connection the row said why it did not play, and «Play» in its menu tried all the same. */
    @Test fun playAnswersAsTheRowDoesWhenTheSongIsNotHere() {
        val answers = mutableListOf<String>()
        fun play(uri: String, offline: Boolean, downloaded: Boolean) = trackContextActions(
            track = CatalogTrack(uri, "Song", "Band"), word = { id, _ -> id.toString() }, kept = false, downloaded = downloaded,
            unavailable = trackUnavailable(uri, offline, downloaded), onUnavailable = { answers += "not here" },
            onPlay = { answers += "plays" }, onQueue = {}, onAddToPlaylist = {}, onOpen = {}, onFindAlbum = {},
            onDownload = {}, onShare = {}, onCopyLink = {},
        ).single { it.label == R.string.play.toString() }.onClick()
        play("spotify:track:a", offline = true, downloaded = false)
        play("spotify:track:a", offline = true, downloaded = true)
        play("spotify:track:a", offline = false, downloaded = false)
        play("local:track:5", offline = true, downloaded = false)
        assertEquals(listOf("not here", "plays", "plays", "plays"), answers)
    }

    @Test fun aFileOfThePhoneHasNothingToShareNorToDownload() {
        val local = song("local:track:5")
        for (id in listOf(R.string.action_share, R.string.copy_link, R.string.download, R.string.add_to_playlist)) {
            assertFalse(id in local)
        }
    }

    private companion object {
        const val PLAYLIST = "spotify:playlist:p"
        const val ALBUM = "spotify:album:a"
        const val ARTIST = "spotify:artist:r"
    }
}
