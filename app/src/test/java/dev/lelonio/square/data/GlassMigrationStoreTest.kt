package dev.lelonio.square.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.account.AccountTransport
import dev.antigravity.fluidengine.account.CallResult
import dev.antigravity.fluidengine.account.PampaAccountClient
import dev.antigravity.fluidengine.account.StoreHost
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.storage.EngineAppearanceLayer
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.antigravity.fluidengine.storage.EngineSharedAppearance
import dev.lelonio.square.data.GlassMigration.StoreAnswer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * PRESTAZIONI, revisione (grave 2) and ricontrollo (medio): the glass migration with the engine's real settings
 * store, the app's real ledger ([GlassStore]) and a Pampa Store whose layer the test controls.
 *
 * The real source (`PampaAccount`) first answers from its local copy: on the first launch after the update
 * that copy is empty, so the layer is «no Store» (null) until the Store has been read. A move written against
 * «no Store» lands under the Store, not as Fluidify's own exception, and the Store's glass wins as soon as it is
 * read. The rules checked here:
 * - a Store read (late or not) makes the old glass this app's exception;
 * - a Store that is installed and says nothing gets the old glass on screen at once, the move ends on that
 *   launch, and the glass becomes the exception the moment the Store's layer shows up, in the same session or
 *   a later one;
 * - a choice made by hand in Settings (the slider, or «Follow Pampa Store again») is never written over;
 * - what the app asks the Store ([GlassMigration.askStore]) is decided on the engine's real account client.
 *
 * The engine's DataStore is one per process and outlives a Robolectric test, so every test starts and ends
 * with the defaults and no exceptions (as the engine's own F8.78 tests do).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class GlassMigrationStoreTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    /** Pampa Store as the engine sees it: a layer that the test sets, null while the Store is not known. */
    private class LateStore : EngineSharedAppearance {
        val layer = MutableStateFlow<EngineAppearanceLayer?>(null)
        override fun layer(context: Context): Flow<EngineAppearanceLayer?> = layer
        override suspend fun setException(context: Context, followShared: Boolean, exception: EngineAppearanceLayer?) = Unit
    }

    /** What Pampa Store says about the glass: its default, frostier than what the user had chosen here. */
    private val storeGlass = EngineAppearanceLayer(glassPreference = 0.5f)

    /** The ledger as the app has it, with the user's old frost: 0, «transparent» on the engine's slider. */
    private fun ledger(frost: Float? = 0f): GlassStore {
        val prefs = app.getSharedPreferences("square_glass", Context.MODE_PRIVATE).edit().clear()
        if (frost != null) prefs.putFloat("blur", frost)
        prefs.commit()
        return GlassStore(app)
    }

    private fun clean() = runBlocking {
        val store = EngineSettingsStore(app, null)
        store.followShared()
        store.update { EngineSettings() }
    }

    @Before fun before() = clean()

    @After fun after() {
        clean()
        EngineSharedAppearance.reset()
    }

    private suspend fun EngineSettingsStore.glassIsLocal() =
        appearanceOrigin.first()?.isLocal(EngineAppearanceItem.Glass) == true

    @Test fun aValueToCarryWaitsForTheStoreThatArrivesLate() = runBlocking {
        val source = LateStore()
        val store = EngineSettingsStore(app, source)
        val glass = ledger()
        // The Store is read a moment after the app started.
        val read = launch { delay(300); source.layer.value = storeGlass }
        GlassMigration.run(glass, store, askStore = {
            withTimeout(5_000) { source.layer.first { it != null } }
            StoreAnswer.Read
        })
        read.join()
        assertEquals("the user's clearer glass, not the Store's", 0f, store.settings.first().glassPreference)
        assertTrue("an exception of this app", store.glassIsLocal())
        assertNull("done", glass.legacy())
        assertNull(glass.underStore())
    }

    @Test fun withoutTheStoreTheValueIsTheAppsOwn() = runBlocking {
        val store = EngineSettingsStore(app, LateStore())
        val glass = ledger()
        GlassMigration.run(glass, store, askStore = { StoreAnswer.Absent })
        assertEquals(0f, store.settings.first().glassPreference)
        assertNull(glass.legacy())
        assertNull("nothing to wait for without a Store", glass.underStore())
    }

    /**
     * Installed and silent on this launch, answering later in the same session (ricontrollo, medio): the old glass
     * is on screen at once, and becomes the exception as soon as the Store answers, without waiting for a restart.
     */
    @Test fun aStoreThatAnswersLaterInTheSessionGetsTheExceptionAtOnce() = runBlocking {
        val source = LateStore()
        val store = EngineSettingsStore(app, source)
        val glass = ledger()
        val move = launch(Dispatchers.Default) { GlassMigration.run(glass, store, askStore = { StoreAnswer.Silent }) }
        withTimeout(5_000) { while (glass.legacy() != null) delay(10) }
        assertEquals("the old glass on screen while the Store says nothing", 0f, store.settings.first().glassPreference)
        assertEquals("kept, to be made the exception", 0f, glass.underStore())
        // The Store answers, with a glass of its own.
        source.layer.value = storeGlass
        withTimeout(5_000) { move.join() }
        assertEquals("the Store's glass took the user's place", 0f, store.settings.first().glassPreference)
        assertTrue(store.glassIsLocal())
        assertNull(glass.underStore())
    }

    /**
     * Installed and never answering (`Failed` or `unavailable` on every launch, ricontrollo, medio): the move still
     * ends on the first launch, with the old glass on screen; the next launch asks nothing, and the day the Store
     * answers the glass is made the exception.
     */
    @Test fun aStoreThatNeverAnswersStillEndsTheMoveWithoutLosingTheGlass() = runBlocking {
        val source = LateStore()
        val store = EngineSettingsStore(app, source)
        val glass = ledger()
        // First launch: the session ends with the Store still silent.
        val first = launch(Dispatchers.Default) { GlassMigration.run(glass, store, askStore = { StoreAnswer.Silent }) }
        withTimeout(5_000) { while (glass.legacy() != null) delay(10) }
        first.cancel()
        assertNull("the move ended on the first launch", glass.legacy())
        assertEquals(0f, store.settings.first().glassPreference)
        // Later launches: nothing is asked again, the glass waits for the Store.
        val again = launch(Dispatchers.Default) {
            GlassMigration.run(glass, store, askStore = { error("the Store was asked again") })
        }
        delay(200)
        assertEquals(0f, store.settings.first().glassPreference)
        source.layer.value = storeGlass
        withTimeout(5_000) { again.join() }
        assertEquals("the user's glass, not the Store's", 0f, store.settings.first().glassPreference)
        assertTrue(store.glassIsLocal())
        assertNull(glass.underStore())
    }

    /** The slider moved by hand while the move waits for the Store: the move ends, and writes nothing over it. */
    @Test fun aSliderMovedWhileTheMoveWaitsIsNeverWrittenOver() = runBlocking {
        val source = LateStore()
        val store = EngineSettingsStore(app, source)
        val glass = ledger()
        source.layer.value = storeGlass
        val asked = CompletableDeferred<Unit>()
        val answer = CompletableDeferred<StoreAnswer>()
        val move = launch(Dispatchers.Default) {
            GlassMigration.run(glass, store, askStore = { asked.complete(Unit); answer.await() })
        }
        asked.await()
        // What the slider does (SharedGlassWriter): the choice first, then the write.
        glass.choseByHand()
        store.updateFromApp { it.copy(glassPreference = 0.35f) }
        answer.complete(StoreAnswer.Read)
        withTimeout(5_000) { move.join() }
        assertEquals("the old glass was written over the user's choice", 0.35f, store.settings.first().glassPreference)
        assertNull(glass.legacy())
        assertNull(glass.underStore())
    }

    /** «Follow Pampa Store again» while the old glass waits to become the exception: the Store's glass stays. */
    @Test fun followingTheStoreByHandIsNeverUndone() = runBlocking {
        val source = LateStore()
        val store = EngineSettingsStore(app, source)
        val glass = ledger()
        val move = launch(Dispatchers.Default) { GlassMigration.run(glass, store, askStore = { StoreAnswer.Silent }) }
        withTimeout(5_000) { while (glass.underStore() == null) delay(10) }
        glass.choseByHand()
        store.followShared(setOf(EngineAppearanceItem.Glass))
        source.layer.value = storeGlass
        withTimeout(5_000) { move.join() }
        assertEquals("the user asked for the Store's glass", 0.5f, store.settings.first().glassPreference)
        assertFalse(store.glassIsLocal())
        assertNull(glass.underStore())
    }

    /** A glass already chosen in 4.0 (before this was marked): the move ends and asks nothing. */
    @Test fun aGlassAlreadyChosenEndsTheMoveWithoutWriting() = runBlocking {
        val store = EngineSettingsStore(app, LateStore())
        store.update { it.copy(glassPreference = 0.35f) }
        val glass = ledger()
        GlassMigration.run(glass, store, askStore = { error("asked the Store over a choice already made") })
        assertEquals(0.35f, store.ownSettings.first().glassPreference)
        assertNull(glass.legacy())
    }

    @Test fun nothingToCarryDoesNotWaitForTheStore() = runBlocking {
        val store = EngineSettingsStore(app, LateStore())
        val glass = ledger(frost = null)
        GlassMigration.run(glass, store, askStore = { error("a move with nothing to carry asked the Store") })
        assertNull(store.ownSettings.first().glassPreference)
        assertNull(glass.legacy())
    }

    /** The slider's own hook: a drag calls it on every frame, and after the first it only reads. */
    @Test fun aChoiceByHandEndsTheMove() {
        val glass = ledger()
        assertNotNull(glass.legacy())
        glass.choseByHand()
        glass.choseByHand()
        assertNull(glass.legacy())
        assertFalse("ended by hand: nothing kept", glass.finish(underStore = 0f))
        assertNull(glass.underStore())
    }

    // What the app asks Pampa Store, on the engine's real account client (ricontrollo: the old test passed a lambda
    // and never exercised what SquareApplication asked).

    private val host = StoreHost("com.pampa.store", "com.pampa.store.account", "1.0")

    private fun client(store: StoreHost?, transport: AccountTransport) = PampaAccountClient({ store }, transport)

    private fun ask(client: PampaAccountClient, timeout: Long = 5_000) = runBlocking {
        try { GlassMigration.askStore(client, timeout) } finally { client.close() }
    }

    @Test fun noStoreIsAbsent() {
        assertEquals(StoreAnswer.Absent, ask(client(null) { _, _, _ -> error("no Store to call") }))
    }

    @Test fun aStoreThatFailsIsSilent() {
        assertEquals(StoreAnswer.Silent, ask(client(host) { _, _, _ -> CallResult.Failed("nessuna risposta") }))
    }

    @Test fun aStoreThatSaysUnavailableIsSilent() {
        val unavailable = buildJsonObject { put("ok", false); put("reason", "unavailable") }
        assertEquals(StoreAnswer.Silent, ask(client(host) { _, _, _ -> CallResult.Ok(unavailable) }))
    }

    @Test fun aStoreTooSlowIsSilent() {
        assertEquals(StoreAnswer.Silent, ask(client(host) { _, _, _ -> Thread.sleep(400); CallResult.Failed("tardi") }, timeout = 50))
    }

    @Test fun aStoreThatAnswersIsRead() {
        val transport = AccountTransport { _, method, _ ->
            when (method) {
                "negotiate" -> CallResult.Ok(buildJsonObject { put("capabilities", JsonArray(listOf(JsonPrimitive("state")))) })
                "state" -> CallResult.Ok(buildJsonObject { put("signedIn", false) })
                else -> CallResult.Failed("?")
            }
        }
        assertEquals(StoreAnswer.Read, ask(client(host, transport)))
    }
}
