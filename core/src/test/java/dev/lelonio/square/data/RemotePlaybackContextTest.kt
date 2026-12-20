// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

import org.junit.Assert.assertEquals
import org.junit.Test

class RemotePlaybackContextTest {
    private fun context(uri: String) = RemotePlayback(
        deviceId = "pc", deviceName = "PC", uri = "spotify:track:song", title = "", artist = "", album = "",
        coverUri = "", contextUri = uri, positionMs = 0, durationMs = 0, playing = true, shuffle = false,
        repeatContext = false, repeatTrack = false,
    ).realContext

    /** Spotify can't open a name a player made up for a bare list of songs: asked for, the resume fails. */
    @Test fun aMadeUpContextIsNone() {
        for (uri in listOf("", "spotify:web-api", "spotify:internal:fluidify", "spotify:internal:other", "spotify:unknown"))
            assertEquals(uri, null, context(uri))
    }

    @Test fun spotifysOwnContextsStay() {
        for (uri in listOf("spotify:playlist:mine", "spotify:album:one", "spotify:station:track:two", "spotify:user:me:collection",
            "spotify:search:unknown", "spotify:artist:three", "spotify:episode:four", "spotify:track:five"))
            assertEquals(uri, context(uri))
    }
}
