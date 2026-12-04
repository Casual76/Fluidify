// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What SoloistPlayer shows and sends (review of S4–S5: points 1, 2 and 9). */
class SoloistQueueTest {
    private val queue = SoloistQueue<String> { it }
    private fun track(n: Int) = "spotify:track:$n"
    private val list = (0 until 200).map(::track)
    private fun entity(uri: String) = SoloistEntity(uri, "track", null, null, null, emptyList(), null)
    private fun entity(n: Int) = entity(track(n))
    private fun entry(n: Int) = SoloistQueueEntry(uid = "u$n", source = "context", item = entity(n))

    private fun Iterable<SoloistCommand>.plays() = filterIsInstance<SoloistCommand.Play>().map { it.request }

    @Test
    fun `a new list waits for play and goes once, playing`() {
        assertTrue(queue.setItems(list, 3, 0, "spotify:playlist:p").isEmpty())
        assertTrue(queue.hasPending)
        val sent = queue.setPlayWhenReady(true)
        assertEquals(1, sent.size)
        val request = sent.plays().single()
        assertFalse(request.paused)
        assertEquals(3, request.index)
        assertEquals(200, request.uris.size)
        assertEquals("spotify:playlist:p", request.contextUri)
        // No second play over the WebSocket racing it.
        assertTrue(sent.none { it is SoloistCommand.Socket })
        assertFalse(queue.hasPending)
    }

    @Test
    fun `asked to play before the list, the list goes at once and playing`() {
        val first = queue.setPlayWhenReady(true)
        assertEquals(listOf(SoloistCommand.Socket(SoloistMessages.play())), first)
        val sent = queue.setItems(list, 0, 12_000, null)
        assertFalse(sent.plays().single().paused)
        assertEquals(12_000, sent.plays().single().positionMs)
    }

    @Test
    fun `a list asked while paused stays here until play, and a pause sends nothing`() {
        queue.setItems(list, 0, 0, null)
        assertTrue(queue.setPlayWhenReady(false).isEmpty())
        assertTrue(queue.seek(5, 1_000).isEmpty())
        val request = queue.setPlayWhenReady(true).plays().single()
        assertEquals(5, request.index)
        assertEquals(1_000, request.positionMs)
    }

    @Test
    fun `the app's whole list is the queue shown, Soloist's ten only say where the music is`() {
        queue.setItems(list, 0, 0, null)
        queue.setPlayWhenReady(true)
        queue.onEvent(SoloistEvent.TrackChanged(entity(0)))
        queue.onEvent(SoloistEvent.QueueChanged(emptyList(), (1..10).map(::entry)))
        assertEquals(200, queue.shown().size)
        assertEquals(list, queue.shown().app)
        queue.onEvent(SoloistEvent.TrackChanged(entity(1)))
        assertEquals(1, queue.shown().index)
        // Music outside the list (sent from a PC): Soloist's own window.
        queue.onEvent(SoloistEvent.TrackChanged(entity("spotify:track:pc")))
        assertNull(queue.shown().app)
        // Back in the list: the list again.
        queue.onEvent(SoloistEvent.TrackChanged(entity(7)))
        assertEquals(7, queue.shown().index)
        assertEquals(200, queue.shown().size)
    }

    @Test
    fun `added songs go to Soloist's queue and into the list`() {
        queue.setItems(list.take(5), 0, 0, null)
        queue.setPlayWhenReady(true)
        queue.onEvent(SoloistEvent.TrackChanged(entity(0)))
        val sent = queue.add(1, listOf("spotify:track:new", "spotify:local:x"))
        assertEquals(listOf(SoloistCommand.Socket(SoloistMessages.addToQueue("spotify:track:new"))), sent)
        assertEquals("spotify:track:new", queue.shown().app!![1])
        assertEquals(0, queue.shown().index)
    }

    @Test
    fun `removing and moving what is to come edits Soloist's queue by uid`() {
        queue.setItems(list.take(6), 0, 0, null)
        queue.setPlayWhenReady(true)
        queue.onEvent(SoloistEvent.TrackChanged(entity(0)))
        queue.onEvent(SoloistEvent.QueueChanged(emptyList(), (1..5).map(::entry)))
        assertEquals(listOf(SoloistCommand.Edit("remove", "u2", null)), queue.remove(2, 3))
        assertEquals(listOf(track(0), track(1), track(3), track(4), track(5)), queue.shown().app)
        // Track 5 (index 4) in front of track 1 (index 1).
        assertEquals(listOf(SoloistCommand.Edit("move", "u5", "u1")), queue.move(4, 5, 1))
        assertEquals(listOf(track(0), track(5), track(1), track(3), track(4)), queue.shown().app)
        // To the end: no song after it.
        assertEquals(listOf(SoloistCommand.Edit("move", "u5", null)), queue.move(1, 2, 4))
    }

    @Test
    fun `emptying the player as it is let go sends nothing, nor does stop`() {
        queue.setItems(list.take(4), 1, 0, null)
        queue.setPlayWhenReady(true)
        queue.onEvent(SoloistEvent.TrackChanged(entity(1)))
        queue.stop()
        assertFalse(queue.playWhenReady)
        assertTrue(queue.remove(0, 4).isEmpty())
        assertNull(queue.shown().app)
        // History and the playing song are Soloist's: nothing sent for them.
        queue.setItems(list.take(4), 2, 0, null)
        queue.setPlayWhenReady(true)
        queue.onEvent(SoloistEvent.TrackChanged(entity(2)))
        assertTrue(queue.remove(0, 2).isEmpty())
        assertEquals(0, queue.shown().index)
    }

    @Test
    fun `skips and seeks in the shown list go as the quick commands`() {
        queue.setItems(list.take(10), 2, 0, null)
        queue.setPlayWhenReady(true)
        queue.onEvent(SoloistEvent.TrackChanged(entity(2)))
        assertEquals(listOf(SoloistCommand.Socket(SoloistMessages.seek(30_000))), queue.seek(2, 30_000))
        assertEquals(listOf(SoloistCommand.Socket(SoloistMessages.skipNext())), queue.seek(3, 0))
        assertEquals(listOf(SoloistCommand.Socket(SoloistMessages.skipPrevious())), queue.seek(1, 0))
        val jump = queue.seek(8, 0).plays().single()
        assertEquals(8, jump.index)
        assertEquals(10, jump.uris.size)
    }
    @Test
    fun `songs added to an empty player are a new list that starts with play`() {
        assertTrue(queue.add(0, listOf(track(1), track(2))).isEmpty())
        assertEquals(listOf(track(1), track(2)), queue.shown().app)
        val request = queue.setPlayWhenReady(true).plays().single()
        assertEquals(listOf(track(1), track(2)), request.uris)
        assertFalse(request.paused)
    }
}
