// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.nativecore

/**
 * What the engine says of a change to a playlist that it did not confirm, from the word its message starts with: see
 * native/src/playlists.rs. Everything it does not vouch for is [UNKNOWN]: the change may have gone through.
 */
enum class WriteFailure(private val word: String?) {
    /** Nothing left the phone. */
    UNSENT("unsent:"),
    /** Nothing was sent: the song is there, and not as the page shows it. */
    CHANGED("changed:"),
    /** Nothing was sent: the song is nowhere in the playlist. */
    MISSING("missing:"),
    /** It was sent, and Spotify said no. */
    REFUSED("refused:"),
    UNKNOWN(null);

    /** Whether the playlist is certainly as it was: only then can the same thing be asked for again as if it were new. */
    val nothingDone: Boolean get() = this != UNKNOWN

    companion object {
        fun of(failure: Throwable): WriteFailure {
            val message = failure.message.orEmpty()
            return entries.firstOrNull { it.word != null && message.startsWith(it.word) } ?: UNKNOWN
        }
    }
}
