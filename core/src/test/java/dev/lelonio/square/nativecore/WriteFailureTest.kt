// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.nativecore

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Test

/** Only what the engine vouches for did not happen. The words are those of native/src/playlists.rs. */
class WriteFailureTest {
    private fun of(message: String?) = WriteFailure.of(IllegalStateException(message))

    @Test fun whatTheEngineSaysDidNotHappen() {
        assertEquals(WriteFailure.UNSENT, of("unsent: playlist read failed: no network"))
        assertEquals(WriteFailure.CHANGED, of("changed: the playlist is not what the page shows"))
        assertEquals(WriteFailure.MISSING, of("missing: the song is not in the playlist"))
        assertEquals(WriteFailure.REFUSED, of("refused: Response status code: 403 Forbidden"))
    }

    /** What a chunk that stopped says of itself: how many are in, what is known of the others, and where to look for them. */
    @Test fun aChunkThatStoppedKeepsItsMark() {
        val doubt = NativeBridge.PartialAdd.from(IllegalStateException("added:100:doubt:612-00ff:timed out: no route"))!!
        assertEquals(listOf(100, "612-00ff", "timed out: no route"), listOf(doubt.added, doubt.mark, doubt.message))
        assertEquals(WriteFailure.UNKNOWN, WriteFailure.of(doubt))
        val unsent = NativeBridge.PartialAdd.from(IllegalStateException("added:0:unsent: no session"))!!
        assertEquals(null, unsent.mark)
        assertEquals(WriteFailure.UNSENT, WriteFailure.of(unsent))
        assertEquals(null, NativeBridge.PartialAdd.from(IllegalStateException("AddTracksToPlaylist failed")))
    }

    @Test fun anythingElseMayHaveGoneThrough() {
        assertEquals(WriteFailure.UNKNOWN, of("the playlist change took longer than 30 s"))
        assertEquals(WriteFailure.UNKNOWN, of("RemoveFromPlaylist failed"))
        assertEquals(WriteFailure.UNKNOWN, of(null))
        assertEquals(WriteFailure.UNKNOWN, WriteFailure.of(IOException("connection reset: unsent: no")))
    }
}
