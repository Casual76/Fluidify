package dev.lelonio.square.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The tick on the plus and on the follow button (C2, C3). A playlist is asked
 * of the rootlist and never of the gateway, which says no for every playlist.
 */
class SpotifyLibraryReadsTest {

    private class Roads(
        val rootlist: List<String>? = emptyList(),
        val gateway: List<Boolean>? = null,
        val webReady: Boolean = true,
        val web: List<Boolean>? = null,
        val old: Boolean? = null,
    ) {
        val asked = mutableListOf<String>()
        val reads = SpotifyLibraryReads(
            rootlist = { asked += "rootlist"; rootlist },
            gatewayLookup = { asked += "gateway"; gateway },
            webApiReady = { webReady },
            webContains = { asked += "web"; web ?: error("refused") },
            legacy = { kind, _ -> asked += "old $kind"; old ?: error("refused") },
        )
    }

    @Test fun aPlaylistInTheRootlistIsKeptWhateverTheGatewayWouldSay() = runBlocking {
        val roads = Roads(rootlist = listOf("spotify:playlist:mine", "spotify:playlist:followed"), gateway = listOf(false))
        assertEquals(true, roads.reads.kept("spotify:playlist:mine"))
        assertEquals(true, roads.reads.kept("spotify:playlist:followed"))
        assertEquals(listOf("rootlist", "rootlist"), roads.asked)
    }

    @Test fun aPlaylistNotInTheRootlistIsNotKeptAndNothingElseIsAsked() = runBlocking {
        val roads = Roads(rootlist = listOf("spotify:playlist:other"), web = listOf(true))
        assertEquals(false, roads.reads.kept("spotify:playlist:mine"))
        assertEquals(listOf("rootlist"), roads.asked)
    }

    @Test fun anUnreadableRootlistGoesToTheWebApiNeverToTheGateway() = runBlocking {
        val roads = Roads(rootlist = null, gateway = listOf(false), web = listOf(true))
        assertEquals(true, roads.reads.kept("spotify:playlist:mine"))
        assertEquals(listOf("rootlist", "web"), roads.asked)
    }

    @Test fun anAlbumAsksTheGatewayFirst() = runBlocking {
        val roads = Roads(gateway = listOf(true))
        assertEquals(true, roads.reads.kept("spotify:album:a"))
        assertEquals(listOf("gateway"), roads.asked)
    }

    @Test fun aGatewayWithoutAnAnswerFallsThroughToTheLibraryAndThenTheOldQuestion() = runBlocking {
        val library = Roads(gateway = null, web = listOf(false))
        assertEquals(false, library.reads.kept("spotify:artist:a"))
        assertEquals(listOf("gateway", "web"), library.asked)

        val old = Roads(gateway = null, web = null, old = true)
        assertEquals(true, old.reads.kept("spotify:artist:a"))
        assertEquals(listOf("gateway", "web", "old artist"), old.asked)
    }

    @Test fun withoutAWebApiAnUnknownStaysUnknown() = runBlocking {
        val roads = Roads(rootlist = null, gateway = null, webReady = false)
        assertNull(roads.reads.kept("spotify:playlist:mine"))
        assertNull(roads.reads.kept("spotify:album:a"))
        assertEquals(listOf("rootlist", "gateway"), roads.asked)
    }

    @Test fun peopleAreNotAskedOfTheGatewayAndOddUrisOfNobody() = runBlocking {
        val roads = Roads(gateway = listOf(true), web = listOf(true))
        assertEquals(true, roads.reads.kept("spotify:user:someone"))
        assertNull(roads.reads.kept("spotify:user:someone:playlist:x"))
        assertEquals(listOf("web"), roads.asked)
    }
}
