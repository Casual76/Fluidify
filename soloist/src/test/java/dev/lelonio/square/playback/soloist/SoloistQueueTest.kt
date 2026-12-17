// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import kotlinx.serialization.json.*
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
    fun `internal queue starts only the selected track and keeps the full comparison page`() {
        val tracks = list.take(30)
        for (context in listOf(null, "", "  ", "spotify:internal:fluidify", "spotify:internal:other", "spotify:web-api")) {
            queue.stageHandover(tracks, 20, 12_345, context, androidx.media3.common.Player.REPEAT_MODE_ALL)
            val request = queue.setPlayWhenReady(true).plays().single()
            val command = Json.parseToJsonElement(SoloistMessages.connectPlay(request)).jsonObject
                .getValue("command").jsonObject
            val page = command.getValue("context").jsonObject
            assertEquals(track(20), page["uri"]?.jsonPrimitive?.content)
            assertEquals("context://${track(20)}", page["url"]?.jsonPrimitive?.content)
            val unlinked = Json.parseToJsonElement(SoloistMessages.connectPlay(request, false)).jsonObject
                .getValue("command").jsonObject
            fun tracksIn(context: JsonObject) = context.getValue("pages").jsonArray.single().jsonObject
                .getValue("tracks").jsonArray.map { it.jsonObject.getValue("uri").jsonPrimitive.content }
            assertEquals(tracks, tracksIn(unlinked.getValue("context").jsonObject))
            assertEquals(20, unlinked.getValue("options").jsonObject.getValue("skip_to").jsonObject
                .getValue("track_index").jsonPrimitive.int)
            assertEquals(listOf(track(20)), tracksIn(page))
            val options = command.getValue("options").jsonObject
            assertEquals(0, options.getValue("skip_to").jsonObject.getValue("track_index").jsonPrimitive.int)
            assertEquals(12_345, options.getValue("seek_to").jsonPrimitive.int)
            assertFalse(options.getValue("initially_paused").jsonPrimitive.boolean)
        }
    }

    @Test
    fun `Connect keeps station collection and podcast contexts`() {
        for (uri in listOf("spotify:station:artist:x", "spotify:user:me:collection", "spotify:show:p", "spotify:episode:e")) {
            queue.stageHandover(list.take(2), 1, 0, uri, androidx.media3.common.Player.REPEAT_MODE_OFF)
            val play = queue.setPlayWhenReady(true).plays().single()
            assertEquals(SoloistMessages.connectPlay(play), SoloistMessages.connectPlay(play, false))
            val context = Json.parseToJsonElement(SoloistMessages.connectPlay(play)).jsonObject
                .getValue("command").jsonObject.getValue("context").jsonObject
            assertEquals(uri, context["uri"]?.jsonPrimitive?.content)
            assertEquals("context://$uri", context["url"]?.jsonPrimitive?.content)
        }
    }

    @Test
    fun `a repeated song retains its local index when starting a single track after an edit`() {
        queue.setItems(list.take(3), 0, 0, "spotify:playlist:p")
        queue.add(2, listOf(track(0)))
        queue.seek(2, 1_234)
        val edited = queue.setPlayWhenReady(true).plays().single()
        assertEquals(listOf(track(0), track(1), track(0), track(2)), edited.uris)
        assertNull(edited.orderedRepeat)
        for (request in listOf(edited, edited.copy(index = 0), edited.copy(index = 3))) {
            val skip = Json.parseToJsonElement(SoloistMessages.connectPlay(request)).jsonObject
                .getValue("command").jsonObject.getValue("options").jsonObject.getValue("skip_to").jsonObject
            assertEquals(0, skip.getValue("track_index").jsonPrimitive.int)
            assertEquals(request.uris[request.index], skip["track_uri"]?.jsonPrimitive?.content)
        }
    }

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
    fun `internal list before the selected track is not in the remote history`() {
        queue.setItems(list.take(10), 2, 0, null)
        queue.setPlayWhenReady(true)
        queue.onEvent(SoloistEvent.TrackChanged(entity(2)))
        assertEquals(1, queue.seek(1, 0).plays().single().index)
    }

    @Test
    fun `skips and seeks in a Spotify playlist go as the quick commands`() {
        queue.setItems(list.take(10), 2, 0, "spotify:playlist:p")
        queue.setPlayWhenReady(true)
        queue.onEvent(SoloistEvent.TrackChanged(entity(2)))
        assertEquals(listOf(SoloistCommand.Socket(SoloistMessages.seek(30_000))), queue.seek(2, 30_000))
        assertEquals(listOf(SoloistCommand.Socket(SoloistMessages.skipNext())), queue.seek(3, 0))
        assertEquals(listOf(SoloistCommand.Socket(SoloistMessages.skipPrevious())), queue.seek(1, 0))
        val jump = queue.seek(8, 0).plays().single()
        assertEquals(8, jump.index)
        assertEquals(10, jump.uris.size)
    }
    // The twin of the librespot defect of 14/12 (AVVIO-ASCOLTO.md, H3): Soloist
    // restarted, or its device taken off the account, holds no song any more.
    private fun idleWithNothing() = SoloistEvent.PlaybackState("idle", null, null, null, null, false, null)

    @Test
    fun `a list Soloist has lost goes again whole with the next play, from where it was`() {
        queue.setItems(list.take(10), 2, 0, "spotify:playlist:p")
        queue.setPlayWhenReady(true)
        queue.onEvent(SoloistEvent.TrackChanged(entity(2)))
        queue.setPlayWhenReady(false)

        assertTrue(queue.onEvent(idleWithNothing(), positionMs = 95_000))
        // Nothing is sent by the loss itself, and nothing is shown as playing.
        assertFalse(queue.playWhenReady)
        assertEquals(95_000L, queue.heldAfterLoss)
        assertEquals(2, queue.shown().index)
        assertEquals(10, queue.shown().size)

        val sent = queue.setPlayWhenReady(true)
        assertTrue("not a bare play to an empty Soloist: $sent", sent.none { it is SoloistCommand.Socket })
        val request = sent.plays().single()
        assertEquals(2, request.index)
        assertEquals(95_000, request.positionMs)
        assertEquals(10, request.uris.size)
        assertEquals("spotify:playlist:p", request.contextUri)
        assertFalse(request.paused)
    }

    @Test
    fun `a step after Soloist lost the list is held and goes as the list at the song chosen`() {
        queue.setItems(list.take(10), 2, 0, null)
        queue.setPlayWhenReady(true)
        queue.onEvent(SoloistEvent.TrackChanged(entity(2)))
        queue.setPlayWhenReady(false)
        queue.onEvent(SoloistEvent.TrackChanged(null), positionMs = 40_000)

        // Forward one, then two, then back one: never skip_next or skip_prev.
        assertTrue(queue.seek(3, 0).isEmpty())
        assertTrue(queue.seek(4, 0).isEmpty())
        assertTrue(queue.seek(3, 0).isEmpty())
        val request = queue.setPlayWhenReady(true).plays().single()
        assertEquals(3, request.index)
        assertEquals(0, request.positionMs)
    }

    @Test
    fun `a step on a list sent but not started yet goes as the whole list, not skip_next`() {
        queue.setItems(list.take(10), 2, 0, null)
        queue.setPlayWhenReady(true)
        // Soloist has not said what it plays yet.
        val jump = queue.seek(3, 0)
        assertTrue(jump.none { it == SoloistCommand.Socket(SoloistMessages.skipNext()) })
        assertEquals(3, jump.plays().single().index)
        assertFalse(jump.plays().single().paused)
    }

    @Test
    fun `Soloist starting a song of its own after the loss wins over the held list`() {
        queue.setItems(list.take(10), 2, 0, null)
        queue.setPlayWhenReady(true)
        queue.onEvent(SoloistEvent.TrackChanged(entity(2)))
        queue.onEvent(idleWithNothing(), positionMs = 10_000)
        queue.seek(5, 0)

        // Another client starts song 7 on Soloist.
        queue.onEvent(SoloistEvent.TrackChanged(entity(7)))
        assertNull(queue.heldAfterLoss)
        assertEquals(7, queue.shown().index)
        assertEquals(listOf(SoloistCommand.Socket(SoloistMessages.play())), queue.setPlayWhenReady(true))
    }

    @Test
    fun `a state while a song loads is not a loss, and a position past the end starts over`() {
        queue.setItems(list.take(10), 2, 0, null)
        queue.setPlayWhenReady(true)
        queue.onEvent(SoloistEvent.PlaybackState("buffering", null, null, null, null, true, null), positionMs = 5_000)
        assertNull(queue.heldAfterLoss)

        val timed = SoloistEntity(track(2), "track", null, 60_000, null, emptyList(), null)
        queue.onEvent(SoloistEvent.TrackChanged(timed))
        queue.onEvent(SoloistEvent.TrackChanged(null), positionMs = 61_000)
        assertEquals(0L, queue.heldAfterLoss)
    }

    // Review of the 14/12 fix (NEON.md): Soloist restarted while it played. The
    // play asked for before the restart is not a play asked for now: a list set
    // while paused afterwards waits for play like any other.
    @Test
    fun `a list set after Soloist lost the music while playing waits for play`() {
        queue.setItems(list.take(10), 2, 0, null)
        queue.setPlayWhenReady(true)
        queue.onEvent(SoloistEvent.TrackChanged(entity(2)))
        queue.onEvent(idleWithNothing(), positionMs = 30_000)

        assertFalse(queue.requested)
        assertTrue("nothing starts by itself", queue.setItems(list.take(5), 0, 0, null).isEmpty())
        assertEquals(0, queue.setPlayWhenReady(true).plays().single().index)
    }

    // With Smart Shuffle the queue shown is Soloist's own: lost, it showed
    // nothing at all (index -1) while play sent the app's list. The list that
    // the next play sends is the one shown.
    @Test
    fun `with Smart Shuffle a list Soloist has lost is shown, and is what play sends`() {
        queue.setItems(list.take(10), 2, 0, "spotify:playlist:p")
        queue.setPlayWhenReady(true)
        val smart = SoloistOptions(shuffle = true, repeat = "off", smartShuffle = true)
        queue.onEvent(SoloistEvent.PlaybackState("playing", entity(2), null, null, null, true, smart))
        queue.onEvent(SoloistEvent.QueueChanged(emptyList(), listOf(entry(50), entry(3))))
        assertTrue(queue.smartShuffle)
        assertNull("Soloist's own queue is shown", queue.shown().app)

        // Soloist restarts; its first word may still carry the old options.
        queue.onEvent(SoloistEvent.PlaybackState("idle", null, null, null, null, false, smart), positionMs = 20_000)

        assertFalse(queue.smartShuffle)
        assertEquals(list.take(10), queue.shown().app)
        assertEquals(2, queue.shown().index)
        val request = queue.setPlayWhenReady(true).plays().single()
        assertEquals(2, request.index)
        assertEquals(20_000, request.positionMs)
    }

    @Test
    fun `songs added to an empty player are a new list that starts with play`() {
        assertTrue(queue.add(0, listOf(track(1), track(2))).isEmpty())
        assertEquals(listOf(track(1), track(2)), queue.shown().app)
        val request = queue.setPlayWhenReady(true).plays().single()
        assertEquals(listOf(track(1), track(2)), request.uris)
        assertFalse(request.paused)
    }

    // Second review (NEON-2.md): Soloist says only that the song went, with no
    // idle before it. What was asked and the last state went with the music:
    // the button goes back to play, and a song Soloist plays afterwards shows
    // playing again.
    @Test
    fun `a loss with no idle before it shows play`() {
        queue.setItems(list.take(10), 2, 0, null)
        queue.setPlayWhenReady(true)
        queue.onEvent(SoloistEvent.PlaybackState("playing", entity(2), null, null, null, true, null))
        assertTrue(queue.playWhenReady)

        queue.onEvent(SoloistEvent.TrackChanged(null), positionMs = 30_000)
        assertFalse("the button goes back to play", queue.playWhenReady)
        assertEquals("idle", queue.status)

        queue.onEvent(SoloistEvent.PlaybackState("playing", entity(4), null, null, null, true, null))
        assertTrue(queue.playWhenReady)
    }

    // The same before Soloist has said a word on the play asked for.
    @Test
    fun `a loss right after a play forgets the play`() {
        queue.setItems(list.take(10), 2, 0, null)
        queue.onEvent(SoloistEvent.TrackChanged(entity(2)))
        queue.setPlayWhenReady(true)
        assertTrue(queue.playWhenReady)

        queue.onEvent(SoloistEvent.TrackChanged(null), positionMs = 30_000)
        assertFalse(queue.playWhenReady)
    }

    @Test
    fun `a socket window confirms a write only when its queued rows are exactly those sent`() {
        fun sent(queued: Int, total: Int) =
            QueueRows((1..total).map { buildJsonObject { put("uri", track(it)) } }, queued)
        fun window(queued: Iterable<Int>, context: Iterable<Int> = emptyList()) =
            queued.map { entry(it).copy(source = "queue") } + context.map(::entry)
        val rows = sent(queued = 3, total = 5)
        assertTrue(rows.shownBy(window(1..3)))
        assertTrue(rows.shownBy(window(1..3, 4..5)))
        assertFalse("one more", rows.shownBy(window(1..4, 5..5)))
        assertFalse("one less", rows.shownBy(window(1..2, 3..5)))
        assertFalse("another order", rows.shownBy(window(listOf(2, 1, 3))))
        assertFalse("the same songs from a context", rows.shownBy(window(emptyList(), 1..5)))
        assertFalse(rows.shownBy(emptyList()))
        // A full window that ends on the last row sent can't say what follows.
        for (full in listOf(10, 80)) {
            assertFalse(sent(full, full).shownBy(window(1..full)))
            assertFalse(sent(full + 2, full + 2).shownBy(window(1..full)))
        }
        assertTrue(sent(10, 12).shownBy(window(1..10, 11..12)))
        // Nothing of ours to find: whatever is queued there should have gone.
        val context = sent(queued = 0, total = 5)
        assertTrue(context.shownBy(window(emptyList(), 1..5)))
        assertFalse(context.shownBy(window(9..9, 1..5)))
        assertFalse(context.shownBy(emptyList()))
        assertTrue(sent(0, 0).shownBy(emptyList()))
        assertFalse(sent(0, 0).shownBy(window(9..9)))
    }
}
