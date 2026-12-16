package dev.lelonio.square.ui.settings

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.plus
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections

/**
 * VETRO, revisione (medio): the glass slider's writes belong to the app, not to the settings screen.
 *
 * The store here is a stand-in (the two writes the app hands the writer: `updateFromApp` and `followShared`
 * of the engine's store, whose own behaviour is in `GlassMigrationStoreTest`): it answers a moment later, as
 * the engine's DataStore does. The writer's own rules are what is checked: the last move of a drag is the one
 * saved, the slider keeps the finger's value until the theme has it and then lets it go (so a later change
 * made in Pampa Store shows), a failed write gives the slider back to the store, and nothing of a screen is
 * needed for any of it.
 */
class SharedGlassWriterTest {
    /** The app's scope: nothing of a screen's. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val shown = MutableStateFlow<Float?>(null)
    private val written = Collections.synchronizedList(mutableListOf<Float>())
    private val followed = Collections.synchronizedList(mutableListOf<Unit>())

    /** What happened, in order: «chosen» is the old glass's move ended by hand (`GlassStore.choseByHand`). */
    private val order = Collections.synchronizedList(mutableListOf<String>())

    private fun writer(
        fail: Boolean = false,
        answer: CompletableDeferred<Unit>? = null,
        writerScope: CoroutineScope = scope,
    ) = SharedGlassWriter(
        write = { value ->
            order += "write"
            answer?.await()
            delay(50)
            if (fail) error("disk full")
            written += value
            shown.value = value
        },
        follow = { order += "follow"; followed += Unit; shown.value = null },
        shown = shown,
        scope = writerScope,
        choseByHand = { order += "chosen" },
    )

    /**
     * A move of the slider, or «Follow Pampa Store again», is a choice made by hand (ricontrollo, medio): the old
     * glass's move is ended before the write is even queued, so it can never be written over it.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun aChoiceByHandEndsTheOldGlassMoveBeforeItsWrite() = runTest {
        // A waiting collector starts the write inline as soon as the choice is queued.
        // Moving choseByHand() below the enqueue would record "write" first.
        val writer = writer(writerScope = backgroundScope + UnconfinedTestDispatcher(testScheduler))
        writer.set(0.35f)
        assertEquals(listOf("chosen", "write"), order.toList())
        withTimeout(5_000) { writer.draft.first { it == null } }
        order.clear()
        writer.followShared()
        assertEquals(listOf("chosen", "follow"), order.toList())
    }

    @After fun stop() = scope.cancel()

    @Test fun theLastMoveIsSavedAndTheDraftGoesOnceTheThemeHasIt() = runBlocking {
        val writer = writer()
        writer.set(0.1f)
        writer.set(0.2f)
        writer.set(0.3f)
        assertEquals("the finger's value, at once", 0.3f, writer.draft.value)
        withTimeout(5_000) { writer.draft.first { it == null } }
        assertEquals(0.3f, shown.value)
        assertEquals("the last move is the last one written", 0.3f, written.last())
    }

    @Test fun theDraftStaysUntilTheStoreAnswers() = runBlocking {
        val answer = CompletableDeferred<Unit>()
        val writer = writer(answer = answer)
        writer.set(0.25f)
        delay(200)
        assertEquals("the slider would jump back under the finger", 0.25f, writer.draft.value)
        answer.complete(Unit)
        withTimeout(5_000) { writer.draft.first { it == null } }
        assertEquals(0.25f, shown.value)
    }

    @Test fun aFailedWriteGivesTheSliderBackToTheStore() = runBlocking {
        val writer = writer(fail = true)
        writer.set(0.1f)
        withTimeout(5_000) { writer.draft.first { it == null } }
        assertNull(shown.value)
        assertTrue(written.isEmpty())
    }

    @Test fun followingTheStoreAgainDropsTheDraftAtOnce() = runBlocking {
        val writer = writer(answer = CompletableDeferred())
        writer.set(0.2f)
        writer.followShared()
        assertNull(writer.draft.value)
        withTimeout(5_000) { while (followed.isEmpty()) delay(10) }
        assertTrue("a move still waiting did not overtake «follow the Store»", written.isEmpty())
    }
}
