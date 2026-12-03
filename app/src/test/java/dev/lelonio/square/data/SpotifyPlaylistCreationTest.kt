package dev.lelonio.square.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Making a playlist with the engine, and when the Web API may make it instead. */
class SpotifyPlaylistCreationTest {

    private class Roads(
        val ready: Boolean = true,
        val create: (String) -> String = { "spotify:playlist:new" },
        val keepFailures: Int = 0,
        val nameFailures: Int = 0,
    ) {
        val steps = mutableListOf<String>()
        private var keeps = 0
        private var names = 0
        val creation = SpotifyPlaylistCreation(
            engineReady = { ready },
            engineCreate = { steps += "create $it"; create(it) },
            engineKeep = { steps += "keep $it"; if (++keeps <= keepFailures) error("keep refused") },
            engineName = { uri, name -> steps += "name $uri $name"; if (++names <= nameFailures) error("name refused") },
            webCreate = { steps += "web $it"; CatalogPlaylist("spotify:playlist:web", it, null, owner = "me", editable = true) },
            accountId = "me",
        )
    }

    @Test fun theEngineMakesKeepsAndNamesIt() = runBlocking {
        val roads = Roads()
        val made = roads.creation.create("  Nuova  ")
        assertEquals(CatalogPlaylist("spotify:playlist:new", "Nuova", null, owner = "me", editable = true), made)
        assertEquals(listOf("create Nuova", "keep spotify:playlist:new", "name spotify:playlist:new Nuova"), roads.steps)
    }

    @Test fun withoutAnEngineTheWebApiMakesIt() = runBlocking {
        val roads = Roads(ready = false)
        assertEquals("spotify:playlist:web", roads.creation.create("Nuova").uri)
        assertEquals(listOf("web Nuova"), roads.steps)
    }

    @Test fun onlyAFailureBeforeSendingLetsTheWebApiMakeIt() = runBlocking {
        val unsent = Roads(create = { throw IllegalStateException("unsent: revoked JNI network scope") })
        assertEquals("spotify:playlist:web", unsent.creation.create("Nuova").uri)
        assertEquals(listOf("create Nuova", "web Nuova"), unsent.steps)
    }

    @Test fun aTimeoutOrARefusalIsNeverAnsweredWithASecondPlaylist() = runBlocking {
        for (message in listOf("the new playlist took longer than 30 s", "playlist not created: Service unavailable")) {
            val roads = Roads(create = { throw IllegalStateException(message) })
            try {
                roads.creation.create("Nuova")
                fail("the playlist may exist")
            } catch (failure: IllegalStateException) {
                assertEquals(message, failure.message)
            }
            assertEquals(listOf("create Nuova"), roads.steps)
        }
    }

    @Test fun laterStepsAreRetriedOnTheSamePlaylistNeverByMakingAnother() = runBlocking {
        val roads = Roads(keepFailures = 1, nameFailures = 2)
        assertEquals("spotify:playlist:new", roads.creation.create("Nuova").uri)
        assertEquals(1, roads.steps.count { it.startsWith("create") })
        assertEquals(2, roads.steps.count { it.startsWith("keep") })
        assertEquals(2, roads.steps.count { it.startsWith("name") })
        assertTrue(roads.steps.none { it.startsWith("web") })
    }

    @Test fun aPlaylistThatCannotBeKeptIsReportedWithItsAddress() = runBlocking {
        val roads = Roads(keepFailures = 2)
        try {
            roads.creation.create("Nuova")
            fail("not in the library")
        } catch (failure: SpotifyPlaylistCreation.NotKept) {
            assertEquals("spotify:playlist:new", failure.uri)
        }
        assertTrue(roads.steps.none { it.startsWith("web") || it.startsWith("name") })
    }
}
