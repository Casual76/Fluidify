package dev.lelonio.square.data

import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.lang.reflect.Proxy

/**
 * The order of the roads for following and saving (C2, C3): Spotify's own
 * first, then `me/library`, then the address from before March 2026.
 */
class SpotifyLibraryWritesTest {

    /** Every Web API call made, by name and first argument; [refuse] decides what answers an error. */
    private class FakeApi(val refuse: (String) -> Int? = { null }) {
        val calls = mutableListOf<String>()
        val api: SpotifyApi = Proxy.newProxyInstance(
            SpotifyApi::class.java.classLoader, arrayOf(SpotifyApi::class.java),
        ) { _, method, args ->
            val first = args?.firstOrNull { it !is kotlin.coroutines.Continuation<*> }
            val call = "${method.name}($first)"
            calls += call
            refuse(method.name)?.let { code ->
                throw HttpException(Response.error<Any>(code, "{}".toResponseBody(null)))
            }
            Unit
        } as SpotifyApi
    }

    private fun writes(
        api: FakeApi,
        own: Boolean = false,
        roads: MutableList<String> = mutableListOf(),
        scopes: MutableList<String> = mutableListOf(),
        inRootlist: Boolean? = null,
    ) = SpotifyLibraryWrites(
        gatewayKeep = { uri, keep -> roads += "gateway $uri $keep"; own },
        gatewayFollowUser = { name, follow -> roads += "friend $name $follow"; own },
        rootlist = { uri, keep -> roads += "rootlist $uri $keep"; own },
        writer = { scope -> scopes += scope; api.api },
        rootlistHas = { roads += "has $it"; inRootlist },
    )

    @Test fun aPlaylistAlreadyKeptIsNotAddedAgainAnywhere() = runBlocking {
        val api = FakeApi()
        val roads = mutableListOf<String>()
        writes(api, own = true, roads = roads, inRootlist = true).set("spotify:playlist:p", keep = true)
        writes(api, own = true, roads = roads, inRootlist = false).set("spotify:playlist:q", keep = false)
        assertEquals(listOf("has spotify:playlist:p", "has spotify:playlist:q"), roads)
        assertTrue(api.calls.isEmpty())
    }

    @Test fun aPlaylistNotYetKeptIsAddedOnce() = runBlocking {
        val api = FakeApi()
        val roads = mutableListOf<String>()
        writes(api, own = true, roads = roads, inRootlist = false).set("spotify:playlist:p", keep = true)
        // An unreadable rootlist does not stop the change; the engine reads it again before it writes.
        writes(api, own = true, roads = roads, inRootlist = null).set("spotify:playlist:q", keep = true)
        assertEquals(
            listOf("has spotify:playlist:p", "rootlist spotify:playlist:p true",
                "has spotify:playlist:q", "rootlist spotify:playlist:q true"),
            roads,
        )
    }

    @Test fun spotifysOwnRoadIsEnoughWhenItTakes() = runBlocking {
        val api = FakeApi()
        val roads = mutableListOf<String>()
        writes(api, own = true, roads = roads).set("spotify:artist:a", keep = true)
        writes(api, own = true, roads = roads).set("spotify:playlist:p", keep = false)
        writes(api, own = true, roads = roads).set("spotify:user:someone", keep = true)
        writes(api, own = true, roads = roads).set("spotify:album:b", keep = true)
        assertEquals(
            listOf("gateway spotify:artist:a true", "has spotify:playlist:p", "rootlist spotify:playlist:p false",
                "friend someone true", "gateway spotify:album:b true"),
            roads,
        )
        assertTrue(api.calls.isEmpty())
    }

    @Test fun theLibraryAddressComesNextWithTheKindsOwnScope() = runBlocking {
        val api = FakeApi()
        val scopes = mutableListOf<String>()
        writes(api, scopes = scopes).set("spotify:album:b", keep = true)
        writes(api, scopes = scopes).set("spotify:artist:a", keep = false)
        writes(api, scopes = scopes).set("spotify:playlist:p", keep = true)
        assertEquals(
            listOf("saveToLibrary(spotify:album:b)", "removeFromLibrary(spotify:artist:a)",
                "saveToLibrary(spotify:playlist:p)"),
            api.calls,
        )
        assertEquals(listOf("user-library-modify", "user-follow-modify", PLAYLIST_EDIT_SCOPES), scopes)
    }

    @Test fun theOldAddressOnlyWhenTheLibraryRefusesAsARemovedAddressDoes() = runBlocking {
        val api = FakeApi { name -> if (name == "saveToLibrary") 403 else null }
        writes(api).set("spotify:artist:a", keep = true)
        writes(api).set("spotify:album:b", keep = true)
        writes(api).set("spotify:playlist:p", keep = true)
        assertEquals(
            listOf("saveToLibrary(spotify:artist:a)", "followArtists(artist)",
                "saveToLibrary(spotify:album:b)", "saveAlbums(b)",
                "saveToLibrary(spotify:playlist:p)", "followPlaylist(p)"),
            api.calls,
        )
    }

    @Test fun whenEverythingRefusesTheLibrarysOwnErrorIsReported() = runBlocking {
        val api = FakeApi { name -> if (name == "saveToLibrary") 403 else 404 }
        try {
            writes(api).set("spotify:artist:a", keep = true)
            fail("nothing took it")
        } catch (refused: HttpException) {
            assertEquals(403, refused.code())
        }
    }

    @Test fun aRealErrorIsNotRetriedElsewhere() = runBlocking {
        val api = FakeApi { name -> if (name == "removeFromLibrary") 429 else null }
        try {
            writes(api).set("spotify:album:b", keep = false)
            fail("a 429 is the answer")
        } catch (refused: HttpException) {
            assertEquals(429, refused.code())
        }
        assertEquals(listOf("removeFromLibrary(spotify:album:b)"), api.calls)
    }

    @Test fun kindsAndScopes() {
        assertEquals("playlist", SpotifyLibraryWrites.kindOf("spotify:playlist:x"))
        assertEquals(null, SpotifyLibraryWrites.kindOf("downloads:liked"))
        assertEquals(null, SpotifyLibraryWrites.kindOf("spotify:user:someone:playlist:x"))
        assertEquals(null, SpotifyLibraryWrites.kindOf("spotify:artist:"))
        assertSame(PLAYLIST_EDIT_SCOPES, SpotifyLibraryWrites.scopesFor("playlist"))
        assertEquals("user-library-modify", SpotifyLibraryWrites.scopesFor("track"))
    }
}
