package dev.lelonio.square.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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
 * The old numbers are still in the file, untouched: nothing anyone set is deleted, and [legacyGlass]
 * reads the one that is carried over to the engine's slider, once (see [GlassMigration]).
 */
class GlassStore(context: Context) {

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
    internal fun legacyGlass(): GlassMigration.Legacy? {
        if (prefs.getBoolean(KEY_MIGRATED, false)) return null
        return GlassMigration.Legacy(
            frost = if (prefs.contains(KEY_BLUR)) prefs.getFloat(KEY_BLUR, GlassMigration.OldDefaultFrost) else null,
            profile = prefs.getString(KEY_PROFILE, null),
        )
    }

    /** The move is done: [legacyGlass] answers null from now on. The old numbers stay where they are. */
    internal fun markMigrated() {
        prefs.edit().putBoolean(KEY_MIGRATED, true).apply()
    }

    private companion object {
        const val FILE_NAME = "square_glass"
        const val KEY_PROFILE = "profile"
        const val KEY_BLUR = "blur"
        const val KEY_PLAYER = "player"
        const val KEY_BAR_FOLDS = "bar_folds"
        const val KEY_MIGRATED = "migrated_to_engine_glass"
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

    /**
     * The move, once: reads [legacy], carries what is to be carried into [store] as this app's own, and
     * [markMigrated].
     *
     * A value to carry is written only once [storeSettled] says Pampa Store has been read (or is not there)
     * (revisione, grave 2): `updateFromApp` makes it this app's exception only if it sees the Store's layer,
     * and at a cold start the engine's first answer comes from the Store's local copy, empty on the first
     * launch after the update. Written against that, the value went under the Store and the Store's glass won
     * as soon as it was read. A Store that cannot be read now leaves the move, unmarked, for the next launch.
     * Nothing to carry asks nothing.
     */
    suspend fun run(
        legacy: () -> Legacy?,
        markMigrated: () -> Unit,
        store: dev.antigravity.fluidengine.storage.EngineSettingsStore,
        storeSettled: suspend () -> Boolean,
    ) {
        val old = legacy() ?: return
        val carried = carriedPreference(old)
        if (carried != null) {
            if (!storeSettled()) return
            store.updateFromApp { shown -> shown.copy(glassPreference = carried) }
        }
        markMigrated()
    }

    /** The engine glass value to keep as Fluidify's own, or null to follow the shared setting. */
    fun carriedPreference(legacy: Legacy): Float? {
        val frost = legacy.frost ?: return null
        if (frost.isNaN() || frost >= OldDefaultFrost) return null
        return (EngineDefault * frost.coerceAtLeast(0f) / OldDefaultFrost).coerceIn(0f, EngineDefault)
    }
}
