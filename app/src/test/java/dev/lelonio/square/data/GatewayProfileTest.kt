package dev.lelonio.square.data

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The home without an application of the listener's own: the most played
 * artists and songs and the recent list, as the gateway answers them.
 * Invented data, in the shapes Square 2.12 reads.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
class GatewayProfileTest {

    @Test fun readsTheMostPlayedArtistsAndSongs() {
        val top = GatewayProfile.parseTopContent(
            """{"data":{"me":{"profile":{
              "topArtists":{"items":[
                {"data":{"__typename":"Artist","uri":"spotify:artist:a","profile":{"name":"Primo"},
                  "visuals":{"avatarImage":{"sources":[{"url":"https://i.scdn.co/image/a1","width":160},{"url":"https://i.scdn.co/image/a2","width":640}]}}}},
                {"data":{"__typename":"NotFound"}},
                {"data":{"__typename":"Artist","uri":"spotify:artist:b","profile":{"name":"Secondo"}}}
              ]},
              "topTracks":{"items":[
                {"data":{"__typename":"Track","uri":"spotify:track:t","name":"Canzone",
                  "artists":{"items":[{"uri":"spotify:artist:a","profile":{"name":"Primo"}}]},
                  "albumOfTrack":{"name":"Disco","coverArt":{"sources":[{"url":"https://i.scdn.co/image/c","width":300}]}},
                  "duration":{"totalMilliseconds":200000},"contentRating":{"label":"EXPLICIT"}}},
                {"data":{"__typename":"Episode","uri":"spotify:episode:e"}}
              ]}}}}}""",
        )!!
        assertEquals(listOf("Primo", "Secondo"), top.artists.map { it.title })
        assertEquals("https://i.scdn.co/image/a2", top.artists[0].artworkUrl)
        assertEquals(listOf("spotify:track:t"), top.tracks.map { it.uri })
        assertEquals("Primo", top.tracks.single().artist)
        assertEquals(200000L, top.tracks.single().durationMs)
        assertNull(GatewayProfile.parseTopContent("""{"errors":[{"message":"PersistedQueryNotFound"}]}"""))
    }

    @Test fun readsTheRecentListOfThingsTheHomeCanOpen() {
        val recent = GatewayProfile.parseRecents(
            """{"data":{"lists":[{"__typename":"List","items":{"items":[
              {"entity":{"_uri":"spotify:album:x","data":{"identityTrait":{"name":"Un Disco",
                "contributors":[{"name":"Primo"},{"name":"Secondo"}]},
                "visualIdentityTrait":{"squareCoverImage":{"image":{"data":{"sources":[
                  {"url":"https://i.scdn.co/image/s","width":64},{"url":"https://i.scdn.co/image/l","width":640}]}}}}}}},
              {"entity":{"_uri":"spotify:playlist:p","data":{"identityTrait":{"name":"Una Lista"}}}},
              {"entity":{"_uri":"spotify:show:s","data":{"identityTrait":{"name":"Un Podcast"}}}},
              {"entity":{"_uri":"spotify:artist:a","data":{"identityTrait":{"name":""}}}}
            ]}}]}}""",
        )!!
        assertEquals(listOf("spotify:album:x", "spotify:playlist:p"), recent.map { it.uri })
        assertEquals("Primo, Secondo", recent[0].subtitle)
        assertEquals("https://i.scdn.co/image/l", recent[0].artworkUrl)
        assertNull(GatewayProfile.parseRecents("""{"data":{"lists":[{"__typename":"GenericError"}]}}"""))
    }
}
