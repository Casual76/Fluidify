// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.testing

import dev.lelonio.square.nativecore.NativeBridge
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/**
 * The engine's side of an account, without the engine: what a test says when a song is put in Liked Songs or in a
 * playlist, and what a song is called. Everything else native answers nothing.
 */
@Implements(NativeBridge::class)
internal class NativeAccount {
    @Implementation fun isConnected(): Boolean = connected()
    @Implementation fun setLiked(trackUri: String, liked: Boolean) = write(trackUri, liked)
    @Implementation fun addToPlaylist(playlistUri: String, trackUri: String) = add(playlistUri, listOf(trackUri))
    @Implementation fun addTracksToPlaylist(playlistUri: String, uris: List<String>, mark: String?): Int = uris.size.also { addMany(playlistUri, uris, mark) }
    @Implementation fun tracksMetadata(urisJson: String): String = metadata(urisJson)

    companion object {
        var connected: () -> Boolean = { true }
        var write: (String, Boolean) -> Unit = { _, _ -> }
        var add: (String, List<String>) -> Unit = { _, _ -> }
        /** A whole chunk, with the mark of one nobody answered for; as [add] unless a test says otherwise. */
        var addMany: (String, List<String>, String?) -> Unit = { list, songs, _ -> add(list, songs) }
        var metadata: (String) -> String = { "[]" }
    }
}
