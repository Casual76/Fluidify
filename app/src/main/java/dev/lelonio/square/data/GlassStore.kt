package dev.lelonio.square.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What this app still decides about its glass, and nothing more.
 *
 * Until 4.0 this file held the app's own glass: a profile (performance, balanced, quality) and a dozen
 * numbers laid over it, of which only three still moved anything (the bar's frost, the wash under the
 * chosen tab and the player's Canvas). The glass is the engine's now, and so is the setting: the Pampa
 * apps share one glass slider through Pampa Store (`EngineSettings.glassPreference`, read by the theme
 * from `EngineSettingsStore.settings`), and Fluidify follows it like the others (VETRO, docs/piano-4.0/
 * correzioni/PRESTAZIONI.md).
 *
 * What is left is what the engine does not cover:
 * - [playerEnabled]: whether the player's Canvas plays behind its glass and its panes refract it;
 * - [barFolds]: whether the bottom bar folds away as you scroll.
 *
 * The old numbers are still in the file, untouched: nothing anyone set is deleted, and [legacy]
 * reads the one that is carried over to the engine's slider, once (see [GlassMigration]).
 */
internal class GlassStore(context: Context) : GlassMigration.Ledger {

    private val prefs = context.applicationContext
        .getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    private val _playerEnabled = MutableStateFlow(prefs.getBoolean(KEY_PLAYER, true))

    /** Whether the player's Canvas plays behind its glass. The player is the largest glass in the app. */
    val playerEnabled: StateFlow<Boolean> = _playerEnabled.asStateFlow()

    fun setPlayerEnabled(value: Boolean) {
        prefs.edit().putBoolean(KEY_PLAYER, value).apply()
        _playerEnabled.value = value
    }

    private val _barFolds = MutableStateFlow(prefs.getBoolean(KEY_BAR_FOLDS, true))

    /**
     * Whether the bottom bar folds away as you scroll.
     *
     * The fold is the app's most expensive animation — a shared element travelling, a gooey layer, and
     * glass whose bounds change on every frame of it — and switching it off is the largest single thing
     * a phone that struggles can be given back.
     */
    val barFolds: StateFlow<Boolean> = _barFolds.asStateFlow()

    fun setBarFolds(value: Boolean) {
        prefs.edit().putBoolean(KEY_BAR_FOLDS, value).apply()
        _barFolds.value = value
    }

    /**
     * The old glass numbers as they were stored, for the one-time move to the engine's slider: null
     * once it has been done.
     */
    override fun legacy(): GlassMigration.Legacy? {
        if (prefs.getBoolean(KEY_MIGRATED, false)) return null
        return GlassMigration.Legacy(
            frost = if (prefs.contains(KEY_BLUR)) prefs.getFloat(KEY_BLUR, GlassMigration.OldDefaultFrost) else null,
            profile = prefs.getString(KEY_PROFILE, null),
        )
    }

    /**
     * The move is done: [legacy] answers null from now on. The old numbers stay where they are. False, and nothing
     * kept, when a choice made by hand ended it first ([choseByHand]).
     */
    @Synchronized
    override fun finish(underStore: Float?): Boolean {
        if (prefs.getBoolean(KEY_MIGRATED, false)) return false
        prefs.edit().putBoolean(KEY_MIGRATED, true)
            .apply { if (underStore == null) remove(KEY_UNDER_STORE) else putFloat(KEY_UNDER_STORE, underStore) }
            .apply()
        return true
    }

    override fun underStore(): Float? =
        if (prefs.contains(KEY_UNDER_STORE)) prefs.getFloat(KEY_UNDER_STORE, GlassMigration.EngineDefault) else null

    @Synchronized
    override fun promoted(value: Float) {
        if (underStore() == value) prefs.edit().remove(KEY_UNDER_STORE).apply()
    }

    /**
     * The user moved the glass slider, or chose «Follow Pampa Store again», in Settings (ricontrollo, medio): the
     * move is done and nothing of it is left to carry, so the old value can never be written over that choice.
     * Called on every frame of a drag: after the first one it only reads.
     */
    @Synchronized
    override fun choseByHand() {
        if (prefs.getBoolean(KEY_MIGRATED, false) && !prefs.contains(KEY_UNDER_STORE)) return
        prefs.edit().putBoolean(KEY_MIGRATED, true).remove(KEY_UNDER_STORE).apply()
    }

    private companion object {
        const val FILE_NAME = "square_glass"
        const val KEY_PROFILE = "profile"
        const val KEY_BLUR = "blur"
        const val KEY_PLAYER = "player"
        const val KEY_BAR_FOLDS = "bar_folds"
        const val KEY_MIGRATED = "migrated_to_engine_glass"
        /** The carried value written while Pampa Store was there and silent, waiting to become an exception. */
        const val KEY_UNDER_STORE = "glass_written_under_store"
    }
}

/**
 * VETRO · From the app's own glass numbers to the engine's shared slider, once.
 *
 * The old page had one number that changed what glass looked like: the bar's frost, a base radius of
 * 0–8 dp with 2 as the app's default (4 in the «quality» profile). The engine's slider
 * ([dev.antigravity.fluidengine.ui.fluid.FluidGlassPreference]) goes from transparent (0) to its default
 * (0.5), which is also its top: it can make glass clearer than the default, never frostier.
 *
 * So the rule is:
 * - **never moved** (no frost stored): nothing to carry. Fluidify follows Pampa Store, or the engine's
 *   default without the Store;
 * - **moved clearer than the old default** (frost under 2): carried as Fluidify's own choice on the
 *   engine's slider, in proportion (frost 0 is «transparent», 1 is half-way), so the glass does not turn
 *   frosted overnight. With the Store it is an exception «only in this app», and «Follow Pampa Store
 *   again» in Settings › App takes it away;
 * - **moved frostier** (2 or more, «quality» included): the slider has nothing frostier than its
 *   default, so Fluidify follows the Store. The difference was the bar alone, 4 dp against 2.5.
 *
 * The wash under the chosen tab is not carried: the chosen tab is legible on its own now (PILLOLA),
 * and on Android 13 and later the engine's new glass did not draw that wash anyway.
 */
internal object GlassMigration {
    /** The bar's frost the app shipped with («balanced» and «performance»). */
    const val OldDefaultFrost = 2f

    /** The engine slider's default and top ([dev.antigravity.fluidengine.ui.fluid.FluidGlassPreference.Default]). */
    const val EngineDefault = 0.5f

    data class Legacy(val frost: Float?, val profile: String?)

    /** What the move keeps between launches: [GlassStore]. */
    interface Ledger {
        /** The old numbers, or null once the move is done. */
        fun legacy(): Legacy?
        /**
         * Marks the move done, keeping [underStore] (the value written under a Store that did not answer) to be made
         * this app's exception later. Atomic with [choseByHand]: false, and nothing kept, if that came first.
         */
        fun finish(underStore: Float? = null): Boolean
        /** The value kept by [finish], still to become this app's exception once the Store answers. */
        fun underStore(): Float?
        /** [value] has been written against the Store's layer: it is no longer kept (unless something else is). */
        fun promoted(value: Float)
        /** A choice made by hand in Settings: the move is done, and nothing is carried over it. */
        fun choseByHand()
    }

    /** What Pampa Store said when it was asked ([askStore]). */
    enum class StoreAnswer {
        /** It answered: its layer is known, and a value written now becomes this app's exception. */
        Read,
        /** There is no Store (or one signed by others): the value is simply the app's own. */
        Absent,
        /** It is installed and did not answer: `Failed`, `unavailable`, an unreadable state, or too slow. */
        Silent,
    }

    /**
     * The move, once: reads the old numbers, carries what is to be carried into [store] as this app's own, and
     * marks the move done.
     *
     * The value must become this app's **exception** to the Store (revisione, grave 2): `updateFromApp` makes it one
     * only if it sees the Store's layer, and at a cold start the layer is «no Store» until the Store has been read.
     * So the Store is asked first ([askStore]). After the re-check (medio), the move always ends on this launch:
     *
     * - **Read** or **Absent**: written against what is known, and done;
     * - **Silent** (installed, but `Failed`, `unavailable` or too slow, possibly on every launch): written now as the
     *   app's own, so the glass the user had is the one on screen while the Store says nothing, marked done, and
     *   remembered ([Ledger.underStore]) so that the first time the Store's layer shows up, in this session or a later
     *   one, it is made the app's exception ([promote]) before the Store's glass can take its place.
     *
     * Nothing is written over a choice made in Settings: a slider moved by hand, or «Follow Pampa Store again», marks
     * the move done ([Ledger.choseByHand]), and every write here checks, inside the store's own edit, that the move
     * is still to be made. A glass already set in 4.0 (an exception or a value of the app's own) ends the move too.
     */
    suspend fun run(
        ledger: Ledger,
        store: dev.antigravity.fluidengine.storage.EngineSettingsStore,
        askStore: suspend () -> StoreAnswer,
    ) {
        ledger.underStore()?.let { carried -> return promote(ledger, store, carried) }
        val old = ledger.legacy() ?: return
        val carried = carriedPreference(old)
        if (carried == null || store.hasGlassOfItsOwn()) {
            ledger.finish()
            return
        }
        val answer = askStore()
        store.updateFromApp { shown -> if (ledger.legacy() != null) shown.copy(glassPreference = carried) else shown }
        val kept = if (answer == StoreAnswer.Silent) carried else null
        if (ledger.finish(underStore = kept) && kept != null) promote(ledger, store, kept)
    }

    /**
     * Waits (the rest of the session, costing nothing) for Pampa Store's layer, then writes [carried] again against
     * it: where the Store has a glass of its own, that makes it this app's exception and it stays. A choice made in
     * Settings meanwhile has taken the mark away, and nothing is written.
     */
    private suspend fun promote(
        ledger: Ledger,
        store: dev.antigravity.fluidengine.storage.EngineSettingsStore,
        carried: Float,
    ) {
        store.sharedAppearance.first { it != null }
        store.updateFromApp { shown -> if (ledger.underStore() == carried) shown.copy(glassPreference = carried) else shown }
        ledger.promoted(carried)
    }

    /** A glass set in 4.0 already: an exception of this app, or a value of its own. */
    private suspend fun dev.antigravity.fluidengine.storage.EngineSettingsStore.hasGlassOfItsOwn(): Boolean {
        val app = localAppearance.first()
        return dev.antigravity.fluidengine.foundation.EngineAppearanceItem.Glass in app.local || app.own.glassPreference != null
    }

    /**
     * Asks Pampa Store, through the account client the engine's theme reads it with, and says what it answered. A
     * read that does not end within [timeoutMillis] is [StoreAnswer.Silent].
     */
    suspend fun askStore(
        client: dev.antigravity.fluidengine.account.PampaAccountClient,
        timeoutMillis: Long,
    ): StoreAnswer = runCatching {
        withTimeoutOrNull(timeoutMillis) {
            when {
                client.refresh() !is dev.antigravity.fluidengine.account.AccountState.NoStore -> StoreAnswer.Read
                client.store == null -> StoreAnswer.Absent
                else -> StoreAnswer.Silent
            }
        } ?: StoreAnswer.Silent
    }.getOrElse { if (it is CancellationException) throw it else StoreAnswer.Silent }

    /** The engine glass value to keep as Fluidify's own, or null to follow the shared setting. */
    fun carriedPreference(legacy: Legacy): Float? {
        val frost = legacy.frost ?: return null
        if (frost.isNaN() || frost >= OldDefaultFrost) return null
        return (EngineDefault * frost.coerceAtLeast(0f) / OldDefaultFrost).coerceIn(0f, EngineDefault)
    }
}
