package dev.lelonio.square.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The shapes of the Web API after Spotify's migration of March 2026, as the
 * app's own converters read and write them (C8, C9).
 */
class WebApiMigrationTest {

    /** The same settings as ApiFactory and playlistWriteApi. */
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    @Test fun aPrivatePlaylistSaysSoOutLoud() {
        val created = json.encodeToJsonElement(PlaylistDetailsDto.serializer(), PlaylistDetailsDto("Nuova", isPublic = false))
        assertEquals("false", created.jsonObject["public"].toString())
    }

    @Test fun aRenameLeavesVisibilityAlone() {
        val renamed = json.encodeToJsonElement(PlaylistDetailsDto.serializer(), PlaylistDetailsDto("Nome"))
        assertFalse(renamed.jsonObject.containsKey("public"))
    }

    @Test fun aPlaylistPageReadsItsSongsFromItem() {
        val page = json.decodeFromString(
            PageDto.serializer(PlaylistTrackDto.serializer()),
            """{"items":[
                {"added_at":"2026-03-10T00:00:00Z","track":true,
                 "item":{"uri":"spotify:track:a","name":"Uno","duration_ms":1000}},
                {"track":false,"item":null}
            ],"total":2,"next":null}""",
        )
        assertEquals("spotify:track:a", page.items[0].track?.uri)
        assertEquals("2026-03-10T00:00:00Z", page.items[0].addedAt)
        assertNull(page.items[1].track)
    }

    @Test fun takingSongsOutSendsItems() {
        val body = json.encodeToJsonElement(
            RemoveTracksRequestDto.serializer(), RemoveTracksRequestDto(listOf(TrackUriDto("spotify:track:a"))),
        )
        assertEquals(setOf("items"), body.jsonObject.keys)
    }

    @Test fun theSnapshotCountUnderEitherName() {
        val now = json.decodeFromString(PlaylistSnapshotDto.serializer(), """{"snapshot_id":"s","items":{"total":3}}""")
        val before = json.decodeFromString(PlaylistSnapshotDto.serializer(), """{"snapshot_id":"s","tracks":{"total":4}}""")
        assertEquals(3, now.tracks?.total)
        assertEquals(4, before.tracks?.total)
    }
}
