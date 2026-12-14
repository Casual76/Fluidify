package dev.lelonio.square.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.storage.EngineAppearanceLayer
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.antigravity.fluidengine.storage.EngineSharedAppearance
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * PRESTAZIONI, revisione (grave 2): the glass migration with the engine's real settings store and a Pampa
 * Store whose layer arrives late, as it does at a cold start.
 *
 * The real source (`PampaAccount`) first answers from its local copy: on the first launch after the update
 * that copy is empty, so the layer is «no Store» (null) until the Store has been read. A move written in
 * that moment lands under the Store, not as Fluidify's own exception, and the Store's glass wins as soon as
 * it is read: the user who had made the glass clearer gets the Store's back.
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

    /** The user had made the bar's frost 0: «transparent» on the engine's slider. */
    private val clearer = GlassMigration.Legacy(frost = 0f, profile = null)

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

    @Test fun aValueToCarryWaitsForTheStoreThatArrivesLate() = runBlocking {
        val source = LateStore()
        val store = EngineSettingsStore(app, source)
        var migrated = false
        // The Store is read a moment after the app started.
        val read = launch { delay(300); source.layer.value = storeGlass }
        GlassMigration.run(
            legacy = { clearer },
            markMigrated = { migrated = true },
            store = store,
            // What the app asks: «has Pampa Store been read?», answered once the read is done.
            storeSettled = { withTimeout(5_000) { source.layer.first { it != null } }; true },
        )
        read.join()
        val shown = store.settings.first()
        assertEquals("the user's clearer glass, not the Store's", 0f, shown.glassPreference)
        assertTrue("an exception of this app", store.appearanceOrigin.first()!!.isLocal(EngineAppearanceItem.Glass))
        assertTrue(migrated)
    }

    @Test fun withoutTheStoreTheValueIsTheAppsOwn() = runBlocking {
        val source = LateStore()
        val store = EngineSettingsStore(app, source)
        var migrated = false
        GlassMigration.run({ clearer }, { migrated = true }, store, storeSettled = { true })
        assertEquals(0f, store.settings.first().glassPreference)
        assertTrue(migrated)
    }

    @Test fun aStoreThatCouldNotBeReadLeavesTheMoveForTheNextLaunch() = runBlocking {
        val source = LateStore()
        val store = EngineSettingsStore(app, source)
        var migrated = false
        GlassMigration.run({ clearer }, { migrated = true }, store, storeSettled = { false })
        assertNull("nothing written while the Store is unknown", store.ownSettings.first().glassPreference)
        assertFalse("asked again at the next launch", migrated)
    }

    @Test fun nothingToCarryDoesNotWaitForTheStore() = runBlocking {
        val store = EngineSettingsStore(app, LateStore())
        var migrated = false
        GlassMigration.run(
            { GlassMigration.Legacy(frost = null, profile = "quality") },
            { migrated = true },
            store,
            storeSettled = { error("a move with nothing to carry asked the Store") },
        )
        assertNull(store.ownSettings.first().glassPreference)
        assertTrue(migrated)
    }
}
