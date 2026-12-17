// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** S7: Smart Shuffle, Mix, the Jam (parsing and stages), the DJ. */
class SoloistExtrasTest {

    private fun obj(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    // ---------------------------------------------------------- smart shuffle

    @Test
    fun `smart shuffle is Connect's set_options with Spotify's recommendation mode`() {
        val on = obj(SoloistConnectCommands.setShuffleMode(shuffle = true, smart = true))["command"]!!.jsonObject
        assertEquals("set_options", on["endpoint"]!!.jsonPrimitive.content)
        assertTrue(on["shuffling_context"]!!.jsonPrimitive.boolean)
        assertEquals("RECOMMENDATION", on["modes"]!!.jsonObject["context_enhancement"]!!.jsonPrimitive.content)
        val off = obj(SoloistConnectCommands.setShuffleMode(shuffle = false, smart = false))["command"]!!.jsonObject
        assertFalse(off["shuffling_context"]!!.jsonPrimitive.boolean)
        assertEquals("NONE", off["modes"]!!.jsonObject["context_enhancement"]!!.jsonPrimitive.content)
    }

    @Test
    fun `the app's button goes off, shuffle, smart, off on a playlist, and plain elsewhere`() {
        assertEquals(true to false, SoloistContexts.cycle(shuffle = false, smart = false, offered = true))
        assertEquals(true to true, SoloistContexts.cycle(shuffle = true, smart = false, offered = true))
        assertEquals(false to false, SoloistContexts.cycle(shuffle = true, smart = true, offered = true))
        // Elsewhere: plain shuffle.
        assertEquals(false to false, SoloistContexts.cycle(shuffle = true, smart = false, offered = false))
        assertEquals(true to false, SoloistContexts.cycle(shuffle = false, smart = false, offered = false))
        assertTrue(SoloistContexts.smartShuffleOffered("spotify:playlist:abc"))
        assertFalse(SoloistContexts.smartShuffleOffered("spotify:album:abc"))
        assertFalse(SoloistContexts.smartShuffleOffered(null))
        assertFalse(SoloistContexts.smartShuffleOffered(SoloistContexts.DJ_URI))
    }

    @Test
    fun `shuffle from outside (watch, Auto, Bluetooth, notification) is done to the letter`() {
        // «Off» while Smart Shuffle is on is off, never Smart Shuffle first.
        assertEquals(false to false, SoloistContexts.literal(enabled = false, smart = true))
        assertEquals(false to false, SoloistContexts.literal(enabled = false, smart = false))
        assertEquals(true to false, SoloistContexts.literal(enabled = true, smart = false))
        // «On» while Smart Shuffle is on changes nothing.
        assertEquals(true to true, SoloistContexts.literal(enabled = true, smart = true))
    }

    @Test
    fun `the DJ played after a playlist does not offer Smart Shuffle`() {
        val queue = SoloistQueue<String> { it }
        queue.setItems(listOf("spotify:track:1"), 0, 0, "spotify:playlist:p")
        assertTrue(SoloistContexts.smartShuffleOffered(queue.shuffleContext))
        queue.onEvent(SoloistMessages.parse("""{"type":"context_changed","context":{"uri":"${SoloistContexts.DJ_URI}"}}""")!!)
        assertFalse(SoloistContexts.smartShuffleOffered(queue.shuffleContext))
        // A new list starts from its own context again.
        queue.setItems(listOf("spotify:track:2"), 0, 0, "spotify:playlist:q")
        assertEquals("spotify:playlist:q", queue.shuffleContext)
    }

    @Test
    fun `recommended songs are told apart in the queue`() {
        val event = SoloistMessages.parse(
            """{"type":"queue_changed","previous":[],"upcoming":[
              {"uid":"a","source":"context","item":{"uri":"spotify:track:1"}},
              {"uid":"b","source":"enhanced_recommendation","item":{"uri":"spotify:track:2"}},
              {"uid":"c","source":"context","metadata":{"provider":"enhanced_recommendation"},"item":{"uri":"spotify:track:3"}}
            ]}""",
        ) as SoloistEvent.QueueChanged
        assertEquals(listOf(false, true, true), event.upcoming.map(SoloistContexts::recommended))
    }

    @Test
    fun `with smart shuffle the queue shows Soloist's own, recommendations marked`() {
        val queue = SoloistQueue<String> { it }
        queue.setItems(listOf("spotify:track:1", "spotify:track:2"), 0, 0, "spotify:playlist:p")
        queue.setPlayWhenReady(true)
        queue.onEvent(SoloistMessages.parse("""{"type":"track_changed","item":{"uri":"spotify:track:1"}}""")!!)
        assertNotNull(queue.shown().app)
        queue.onEvent(SoloistMessages.parse("""{"type":"options_changed","options":{"shuffle":true,"modes":{"context_enhancement":"RECOMMENDATION"}}}""")!!)
        queue.onEvent(
            SoloistMessages.parse(
                """{"type":"queue_changed","previous":[],"upcoming":[{"uid":"r","source":"enhanced_recommendation","item":{"uri":"spotify:track:9"}}]}""",
            )!!,
        )
        assertTrue(queue.smartShuffle)
        assertNull(queue.shown().app)
        assertTrue(queue.isRecommended("spotify:track:9"))
        assertFalse(queue.isRecommended("spotify:track:1"))
        assertEquals("spotify:playlist:p", queue.contextUri)
        // A new list: the marks of the last one go.
        queue.setItems(listOf("spotify:track:9"), 0, 0, null)
        assertFalse(queue.isRecommended("spotify:track:9"))
    }

    @Test
    fun `back to librespot from Smart Shuffle takes the app's list, not Soloist's window`() {
        val queue = SoloistQueue<String> { it }
        queue.setItems(listOf("spotify:track:1", "spotify:track:2", "spotify:track:3"), 0, 0, "spotify:playlist:p")
        queue.setPlayWhenReady(true)
        queue.onEvent(SoloistMessages.parse("""{"type":"options_changed","options":{"shuffle":true,"modes":{"context_enhancement":"RECOMMENDATION"}}}""")!!)
        queue.onEvent(SoloistMessages.parse("""{"type":"track_changed","item":{"uri":"spotify:track:2"}}""")!!)
        assertNull(queue.shown().app)
        val onList = queue.handover(positionMs = 42_000)!!
        assertEquals(3, onList.items.size)
        assertEquals(1, onList.index)
        assertEquals(42_000L, onList.positionMs)
        assertEquals("spotify:playlist:p", onList.contextUri)
        // A recommendation playing: back on the list's last song, from its start; the
        // recommendation does not become a song of the list.
        queue.onEvent(SoloistMessages.parse("""{"type":"track_changed","item":{"uri":"spotify:track:99"}}""")!!)
        val onRecommendation = queue.handover(positionMs = 10_000)!!
        assertFalse(onRecommendation.items.contains("spotify:track:99"))
        assertEquals(1, onRecommendation.index)
        assertEquals(0L, onRecommendation.positionMs)
        assertNull(SoloistQueue<String> { it }.handover(0))
    }

    // -------------------------------------------------------------------- mix

    @Test
    fun `a list is Spotify's context only when every item is that context in its order`() {
        val p = "spotify:playlist:p"
        assertEquals(p, SoloistContexts.contextFor(listOf(p to true, p to true)))
        // Sorted or filtered: not in the context's order.
        assertNull(SoloistContexts.contextFor(listOf(p to true, p to false)))
        // Mixed: songs from two contexts.
        assertNull(SoloistContexts.contextFor(listOf(p to true, "spotify:album:a" to true)))
        assertNull(SoloistContexts.contextFor(listOf(p to true, null to false)))
        assertNull(SoloistContexts.contextFor(emptyList()))
        val liked = "spotify:user:me:collection"
        assertEquals(liked, SoloistContexts.contextFor(listOf(liked to true)))
    }

    @Test
    fun `a list changed by hand goes as tracks linked to the starting song`() {
        for (change in listOf<(SoloistQueue<String>) -> Unit>(
            { it.add(1, listOf("spotify:track:x")) },
            { it.remove(1, 2) },
            { it.move(1, 2, 0) },
        )) {
            val queue = SoloistQueue<String> { it }
            queue.setItems(listOf("spotify:track:1", "spotify:track:2", "spotify:track:3"), 0, 0, "spotify:playlist:p")
            change(queue)
            assertNull(queue.contextUri)
            val play = queue.setPlayWhenReady(true).filterIsInstance<SoloistCommand.Play>().single()
            assertNull(play.request.contextUri)
            val context = obj(SoloistMessages.connectPlay(play.request)).getValue("command").jsonObject
                .getValue("context").jsonObject
            val song = play.request.uris[play.request.index]
            assertEquals(song, context.getValue("uri").jsonPrimitive.content)
            assertEquals("context://$song", context.getValue("url").jsonPrimitive.content)
            assertNotNull(context["pages"])
        }
    }

    @Test
    fun `a playlist, an album or an artist is played as Spotify's own context`() {
        assertEquals("spotify:playlist:p", SoloistContexts.spotifyContext("spotify:playlist:p"))
        assertEquals("spotify:album:a", SoloistContexts.spotifyContext("spotify:album:a"))
        assertEquals("spotify:artist:x", SoloistContexts.spotifyContext("spotify:artist:x"))
        for (uri in listOf("spotify:user:me:collection", "spotify:search:abc")) {
            assertEquals(uri, SoloistContexts.spotifyContext(uri))
        }
        assertNull(SoloistContexts.spotifyContext(null))
        val play = obj(SoloistMessages.connectPlay(SoloistPlayRequest(listOf("spotify:track:1"), 0, 0, false, "spotify:playlist:p")))
        assertEquals("spotify:playlist:p", play["command"]!!.jsonObject["context"]!!.jsonObject["uri"]!!.jsonPrimitive.content)
    }

    // -------------------------------------------------------------------- dj

    @Test
    fun `the DJ is started as Spotify's apps start it, resolved by lexicon`() {
        val command = obj(SoloistConnectCommands.playDj())["command"]!!.jsonObject
        assertEquals("play", command["endpoint"]!!.jsonPrimitive.content)
        val context = command["context"]!!.jsonObject
        assertEquals(SoloistContexts.DJ_URI, context["uri"]!!.jsonPrimitive.content)
        assertTrue(context["url"]!!.jsonPrimitive.content.startsWith("hm://lexicon-session-provider/"))
        assertNull(context["pages"])
        assertEquals("dj", command["play_origin"]!!.jsonObject["feature_identifier"]!!.jsonPrimitive.content)
    }

    // -------------------------------------------------------------------- jam

    private val session = """{
      "session_id":"s1","join_session_token":"AbCdEf123456","session_owner_id":"u1","is_session_owner":true,
      "host_device_info":{"device_name":"S25 · Soloist (Fluidify)"},
      "session_members":[
        {"id":"u1","display_name":"Alessio","is_current_user":true},
        {"id":"u2","username":"friend","image_url":""}
      ]}"""

    @Test
    fun `a Jam session is read from social-connect`() {
        val jam = Jam.parse(session)!!
        assertEquals("s1", jam.id)
        assertTrue(jam.ownedByMe)
        assertEquals("S25 · Soloist (Fluidify)", jam.hostDevice)
        assertEquals(listOf("Alessio", "friend"), jam.members.map { it.name })
        assertTrue(jam.members[0].owner && jam.members[0].me)
        assertNull(jam.members[1].imageUrl)
        assertEquals("https://open.spotify.com/socialsession/AbCdEf123456", jam.link)
        assertNull(Jam.parse("""{"error":"nope"}"""))
        assertNull(Jam.parse("not json"))
        assertNull(Jam.parse(null))
    }

    @Test
    fun `the token is found in a link, a URI or a scanned code`() {
        assertEquals("AbCdEf123456", Jam.tokenIn("https://open.spotify.com/socialsession/AbCdEf123456?si=x"))
        assertEquals("AbCdEf123456", Jam.tokenIn(" https://open.spotify.com/socialsession/AbCdEf123456/ "))
        assertEquals("AbCdEf123456", Jam.tokenIn("spotify:socialsession:AbCdEf123456"))
        assertNull(Jam.tokenIn("https://open.spotify.com/track/123"))
        assertNull(Jam.tokenIn(null))
    }

    @Test
    fun `anything else is not a Jam`() {
        assertNull(Jam.tokenIn("https://open.spotify.com.evil.example/socialsession/AbCdEf123456"))
        assertNull(Jam.tokenIn("https://evil.example/socialsession/AbCdEf123456"))
        assertNull(Jam.tokenIn("http://open.spotify.com/socialsession/AbCdEf123456"))
        assertNull(Jam.tokenIn("https://open.spotify.com/x/socialsession/AbCdEf123456"))
        assertNull(Jam.tokenIn("https://open.spotify.com/socialsession/AbCdEf123456/more"))
        assertNull(Jam.tokenIn("join me: socialsession/AbCdEf123456"))
        assertNull(Jam.tokenIn("spotify:socialsession:AbCdEf123456:extra"))
        assertNull(Jam.tokenIn("https://open.spotify.com/socialsession/short"))
    }

    @Test
    fun `the Jam's log has the label and the outcome, never the path`() {
        assertEquals("jam join: HTTP 403", Jam.logLine("join", 403))
        assertEquals("jam end: SocketTimeoutException", Jam.logLine("end", null, "SocketTimeoutException"))
        assertEquals(5_000L, Jam.refreshEveryMs(inJam = true))
        assertEquals(20_000L, Jam.refreshEveryMs(inJam = false))
    }

    @Test
    fun `a session alone is a Jam only when this phone started it`() {
        val alone = Jam.parse(session)!!.copy(members = Jam.parse(session)!!.members.take(1))
        assertFalse(Jam.worthShowing(alone, startedHere = null))
        assertTrue(Jam.worthShowing(alone, startedHere = "s1"))
        assertTrue(Jam.worthShowing(Jam.parse(session)!!, startedHere = null))
    }

    @Test
    fun `the Jam's stages follow Soloist and the session`() {
        val hosting = Jam.parse(session)!!
        assertEquals(JamStage.UNAVAILABLE, Jam.stage(soloistPlays = false, busy = false, session = null))
        assertEquals(JamStage.IDLE, Jam.stage(soloistPlays = true, busy = false, session = null))
        assertEquals(JamStage.BUSY, Jam.stage(soloistPlays = true, busy = true, session = null))
        assertEquals(JamStage.HOSTING, Jam.stage(soloistPlays = true, busy = false, session = hosting))
        assertEquals(JamStage.GUEST, Jam.stage(soloistPlays = true, busy = false, session = hosting.copy(ownedByMe = false)))
        // In a Jam with Soloist gone: only the way out (no QR, no invitation).
        assertEquals(JamStage.WITHOUT_SOLOIST, Jam.stage(soloistPlays = false, busy = false, session = hosting))
        assertEquals(JamStage.WITHOUT_SOLOIST, Jam.stage(soloistPlays = false, busy = false, session = hosting.copy(ownedByMe = false)))
    }

    @Test
    fun `the Jam's paths escape what they carry`() {
        assertEquals(
            "/social-connect/v2/sessions/join/AbC?playback_control=listen_and_control&join_type=deeplinking&local_device_id=dev%201",
            Jam.Paths.join("AbC", "dev 1"),
        )
        assertEquals("/social-connect/v3/sessions/s1/leave", Jam.Paths.leave("s1"))
    }
}
