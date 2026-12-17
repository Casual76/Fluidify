// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoloistLogTest {

    private fun one(line: String) = SoloistLog.read(line).single()

    @Test
    fun `the lines Square reads are read, colours and prefixes ignored`() {
        assertEquals(SoloistLogEvent.ZeroConf(43567, "/zc"), one("12:00:01.123 I [zeroconf] ZeroConf service on port 43567 path /zc"))
        assertEquals(SoloistLogEvent.Expires(87), one("\u001B[33m12:00 W [core] client expires in 87 days\u001B[0m"))
        assertEquals(SoloistLogEvent.Expires(-2), one("client expires in -2 days"))
        assertEquals(SoloistLogEvent.LoggedIn("alice_99"), one("I [session] logged in as alice_99"))
        assertEquals(SoloistLogEvent.DeviceId("0a1b2c3d-4e5f"), one("connect device_id=0A1B2C3D-4E5F"))
        assertEquals(SoloistLogEvent.WebSocket(39001), one("websocket server listening on 127.0.0.1:39001"))
        assertEquals(SoloistLogEvent.Codec("flac"), one("player codec: FLAC"))
        assertEquals(SoloistLogEvent.Bitrate(1011), one("FileStreamer file average bitrate: 1011"))
        assertEquals(SoloistLogEvent.NetworkError(6), one("E [http] CURL error: 6 (Could not resolve host)"))
        assertEquals(SoloistLogEvent.Speech(true), one("GainCalculator x is_speech: true"))
        assertEquals(SoloistLogEvent.Speech(false), one("GainCalculator x is_speech: false"))
        assertEquals(SoloistLogEvent.Automix, one("calculateAutoTransition for track YES"))
        assertEquals(SoloistLogEvent.OwnCrossfade(true), one("getAudioTransition: crossfade 6000ms"))
        assertEquals(SoloistLogEvent.OwnCrossfade(false), one("getAudioTransition: gapless"))
        assertEquals(SoloistLogEvent.Seccomp(293), one("SQSECCOMP syscall=293"))
        assertEquals(SoloistLogEvent.Pcm(5, 44100, 2, true), one("SQPCM 5 44100 2"))
        assertEquals(SoloistLogEvent.Pcm(0, 8000, 1, false), one("SQPCM 0 8000 1 unsupported"))
        assertEquals(SoloistLogEvent.LaunchError("memfd_create: Function not implemented"), one("SQLAUNCH memfd_create: Function not implemented"))
    }

    @Test
    fun `a changed wording that still says it is still read, nonsense is not an event`() {
        assertEquals(SoloistLogEvent.Expires(3), one("Client Expires In 3 Days"))
        assertEquals(SoloistLogEvent.Expires(0), one("the client has expired, please update"))
        assertEquals(SoloistLogEvent.WebSocket(7), one("WebSocket server listening on localhost:7"))
        assertTrue(SoloistLog.read("websocket server listening on 127.0.0.1:99999").isEmpty())
        assertTrue(SoloistLog.read("").isEmpty())
        assertTrue(SoloistLog.read("I [core] nothing to see").isEmpty())
        assertTrue(SoloistLog.read("CURL error: 28").isEmpty())
    }

    @Test
    fun `the PipeWire probe is a warning but actual audio failures stay errors`() {
        val probe = "Pipewire initialization failed!!"
        assertEquals(SoloistLogEvent.Problem(false, probe), one("12:00 E [audio] $probe"))
        assertEquals(SoloistLogEvent.Problem(false, "[probe] [linux] $probe"), one("12:00 E [audio] [probe] [linux] $probe"))
        assertEquals(SoloistLogEvent.Problem(true, "PulseAudio failed!!"), one("12:00 E [audio] PulseAudio failed!!"))
        for (suffix in listOf("", "!!")) {
            val write = "PipeWire write failed$suffix"
            assertEquals(SoloistLogEvent.Problem(true, write), one("12:00 E [audio] $write"))
        }
    }

    @Test
    fun `errors and warnings are kept, without their prefix`() {
        assertEquals(SoloistLogEvent.Problem(true, "Audio driver failed"), one("2026-12-03 12:00:00 E [audio] Audio driver failed"))
        assertEquals(SoloistLogEvent.Problem(false, "slow network"), one("12:00 W [net] slow network"))
    }

    @Test
    fun `WebSocket events are parsed as documented`() {
        assertEquals(
            SoloistEvent.AuthState(true, true, "S25 · Soloist (Fluidify)"),
            SoloistMessages.parse("""{"type":"auth_state","logged_in":true,"is_active":true,"device_name":"S25 · Soloist (Fluidify)"}"""),
        )
        val state = SoloistMessages.parse(
            """{"type":"playback_state","status":"playing","volume":42,"is_active":true,
               "item":{"uri":"spotify:track:1","entity_type":"track","decorations":{"identity":{"name":"Song"},
                 "playback":{"duration_ms":201000},"visual_identity":{"cover":[{"url":"s","size":"small"},{"url":"l","size":"large"}]},
                 "creators":[{"identity":{"name":"Artist"}}],"parent":{"entity":{"decorations":{"identity":{"name":"Album"}}}}}},
               "position":{"position_ms":1500,"timestamp_ms":1700000000000,"speed":1.0},
               "options":{"shuffle":true,"repeat":"context","modes":{"context_enhancement":"RECOMMENDATION"}}}""",
        ) as SoloistEvent.PlaybackState
        assertEquals("playing", state.status)
        assertEquals(42, state.volume)
        assertEquals(SoloistEntity("spotify:track:1", "track", "Song", 201000, "l", listOf("Artist"), "Album"), state.item)
        assertEquals(SoloistPosition(1500, 1700000000000, 1.0), state.position)
        assertEquals(SoloistOptions(shuffle = true, repeat = "context", smartShuffle = true), state.options)
        assertEquals(SoloistEvent.VolumeChanged(100), SoloistMessages.parse("""{"type":"volume_changed","volume":250}"""))
        assertEquals(SoloistEvent.Other("something_new"), SoloistMessages.parse("""{"type":"something_new"}"""))
        assertNull(SoloistMessages.parse("not json"))
        assertNull(SoloistMessages.parse("""{"no":"type"}"""))
        // The artists and the record have their links too, where Soloist says them.
        val linked = (SoloistMessages.parse("""{"type":"track_changed","item":{"uri":"spotify:track:1","decorations":{
            "creators":[{"uri":"spotify:artist:a","identity":{"name":"A"}},{"identity":{"name":"B"}}],
            "parent":{"entity":{"uri":"spotify:album:r"}}}}}""") as SoloistEvent.TrackChanged).item!!
        assertEquals(listOf("spotify:artist:a", null), linked.artistUris)
        assertEquals("spotify:album:r", linked.albumUri)
        val queue = SoloistMessages.parse("""{"type":"queue_changed","previous":[],"upcoming":[{"uid":"u","source":"queue","item":{"uri":"spotify:track:2"}}]}""")
        assertEquals("spotify:track:2", (queue as SoloistEvent.QueueChanged).upcoming.single().item?.uri)
    }

    @Test
    fun `commands are the documented envelope`() {
        assertEquals("""{"type":"command","command":"pause"}""", SoloistMessages.pause())
        assertEquals("""{"type":"command","command":"seek","position_ms":30000}""", SoloistMessages.seek(30000))
        assertEquals("""{"type":"command","command":"set_volume","volume":100}""", SoloistMessages.setVolume(140))
        assertEquals("""{"type":"command","command":"play","uri":"spotify:track:1"}""", SoloistMessages.play("spotify:track:1"))
        assertEquals("""{"type":"command","command":"play"}""", SoloistMessages.play())
        assertEquals("""{"type":"command","command":"get_queue","limit":0}""", SoloistMessages.getQueue())
        assertEquals(
            listOf("""{"type":"command","command":"set_repeat_context","enabled":false}""", """{"type":"command","command":"set_repeat_track","enabled":true}"""),
            SoloistMessages.setRepeat("track"),
        )
    }

    @Test
    fun `the key is refused when it cannot be one and masked everywhere`() {
        assertEquals("abc123", SoloistKeys.normalize("  abc123\n"))
        assertNull(SoloistKeys.normalize("   "))
        assertFalse(runCatching { SoloistKeys.normalize("ab c") }.isSuccess)
        assertFalse(runCatching { SoloistKeys.normalize("-n x") }.isSuccess)
        assertFalse(runCatching { SoloistKeys.normalize("x".repeat(513)) }.isSuccess)
        val key = "sk_live${""}_0123456789" // split: a push protection must not take it for a real key
        val masked = SoloistKeys.redact("launch -n Phone -k $key; then $key again; --api-key=other", key)
        assertFalse(key in masked)
        assertFalse("other" in masked)
        assertEquals("-k ${SoloistKeys.MASK} x", SoloistKeys.redact("-k anything x", null))
        // Not "-k" inside a word.
        assertEquals("make-k files", SoloistKeys.redact("make-k files", null))
    }

    @Test
    fun `the diagnostics never hold the key and keep only the last entries`() {
        var t = 0L
        val diagnostics = SoloistDiagnostics(capacity = 3, now = { t++ })
        repeat(5) { diagnostics.add(SoloistDiagnostics.Event.STARTED) }
        assertEquals(listOf(2L, 3L, 4L), diagnostics.entries().map { it.at })
        diagnostics.pcm(9, 123456789, 999, supported = true)
        assertFalse("123456789" in diagnostics.dump())
        assertTrue("unsupported stream format" in diagnostics.dump())
        diagnostics.clear()
        assertTrue(diagnostics.entries().isEmpty())
    }

    @Test
    fun `a queue goes to Soloist as Connect's play, from Fluidify, at the song and place asked`() {
        val body = SoloistMessages.connectPlay(SoloistPlayRequest(listOf("spotify:track:a", "spotify:track:b"), index = 1, positionMs = 1500, paused = true))
        val root = kotlinx.serialization.json.Json.parseToJsonElement(body).let { it as kotlinx.serialization.json.JsonObject }
        val command = root["command"].toString()
        assertTrue(""""endpoint":"play"""" in command)
        assertFalse("spotify:internal:" in command)
        assertTrue(""""feature_identifier":"fluidify"""" in command)
        assertTrue(""""track_index":0""" in command && """"track_uri":"spotify:track:b"""" in command)
        assertTrue(""""seek_to":1500""" in command && """"initially_paused":true""" in command)
        assertTrue(""""uri":"spotify:playlist:x"""" in SoloistMessages.connectPlay(SoloistPlayRequest(listOf("spotify:track:a"), 0, 0, false, "spotify:playlist:x")))
    }
}
