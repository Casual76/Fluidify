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
}
