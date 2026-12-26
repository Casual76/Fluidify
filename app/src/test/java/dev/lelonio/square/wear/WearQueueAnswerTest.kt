package dev.lelonio.square.wear

import dev.pampa.fluidify.wear.protocol.AckErrors
import dev.pampa.fluidify.wear.protocol.Command
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the watch is told when the phone runs out of time: true for a song that may still arrive. */
@OptIn(ExperimentalCoroutinesApi::class)
class WearQueueAnswerTest {
    @Test fun aSlowQueueIsNeitherAddedNorRefused() = runTest {
        assertEquals(AckErrors.QUEUE_UNCONFIRMED, i11WearCommandResult(Command.AddToQueue("spotify:track:a"), 8_000) { delay(30_000); null })
        assertEquals(AckErrors.LIKE, i11WearCommandResult(Command.SetLiked("spotify:track:a", true), 8_000) { delay(30_000); null })
        assertEquals(null, i11WearCommandResult(Command.AddToQueue("spotify:track:a"), 8_000) { null })
    }

    /** It went in at 8.3 seconds, and the watch had said «not added» at 8. */
    @Test fun aSlowPlaylistIsNeitherAddedNorRefused() = runTest {
        val add = Command.AddToPlaylist("spotify:playlist:p", "spotify:track:a")
        assertEquals(AckErrors.PLAYLIST_UNCONFIRMED, i11WearCommandResult(add, 8_000) { delay(8_300); null })
        assertEquals(null, i11WearCommandResult(add, 8_000) { delay(7_900); null })
    }

    @Test fun aSongIsSaidNotToBeInThePlaylistOnlyWhenItIsKnown() {
        val lost = IllegalStateException("the playlist change took longer than 30 s")
        assertEquals(AckErrors.PLAYLIST_UNCONFIRMED, PhoneWearBridge.playlistFailure(lost, begun = true))
        assertEquals(AckErrors.PLAYLIST, PhoneWearBridge.playlistFailure(lost, begun = false))
        assertEquals(AckErrors.PLAYLIST, PhoneWearBridge.playlistFailure(IllegalStateException("unsent: no session"), begun = true))
        assertEquals(AckErrors.PLAYLIST, PhoneWearBridge.playlistFailure(IllegalStateException("refused: 403"), begun = true))
    }
}
