package dev.lelonio.square.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem
import dev.antigravity.fluidengine.foundation.EngineAppearanceOrigin
import dev.antigravity.fluidengine.ui.fluid.FluidGlassPreference
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull

/**
 * The glass, as far as it is still this app's to set.
 *
 * Until 4.0 this page had the bar's frost and the wash under the chosen tab, two numbers of the app's
 * own glass. The glass is the engine's, and so is its setting now (VETRO): the slider the Pampa apps
 * share through Pampa Store sits in the Appearance section above this one ([rememberSharedGlass]), with
 * «From Pampa Store» or «Only in this app» over it. What is left here is what the engine does not cover:
 *
 * - whether the player's Canvas plays behind its glass;
 * - whether the bar folds away as you scroll.
 */
@Composable
fun GlassSection() {
    val context = LocalContext.current
    val store = remember(context) {
        (context.applicationContext as SquareApplication).glass
    }
    val playerEnabled by store.playerEnabled.collectAsStateWithLifecycle()
    val folds by store.barFolds.collectAsStateWithLifecycle()

    Section(stringResource(R.string.glass)) {
        FluidToggleRow(
            title = stringResource(R.string.glass_where_player),
            checked = playerEnabled,
            onCheckedChange = store::setPlayerEnabled,
        )
        FluidListDivider()
        FluidToggleRow(
            title = stringResource(R.string.bar_folds),
            subtitle = stringResource(R.string.bar_folds_note),
            checked = folds,
            onCheckedChange = store::setBarFolds,
        )
    }
}

/**
 * VETRO · The engine's shared glass slider, as the Appearance section ([fluidAppearanceSection]) wants it.
 *
 * The value is what the theme paints with (the Store's, or this app's exception to it); a move of the
 * slider becomes this app's exception (`EngineSettingsStore.updateFromApp`), and «Follow Pampa Store
 * again» takes it away. Only the glass is reported to the section: Fluidify's light and dark are its own
 * setting and do not follow the Store, so the section must not say «From Pampa Store» under them.
 */
@Stable
internal class SharedGlassControl(
    val value: Float,
    val origin: EngineAppearanceOrigin?,
    val onChange: (Float) -> Unit,
    val onFollowShared: () -> Unit,
)

@Composable
internal fun rememberSharedGlass(): SharedGlassControl {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as SquareApplication }
    val store = app.engineSettingsStore
    val stored by app.glassPreference.collectAsStateWithLifecycle()
    val origin by remember(store) { store.appearanceOrigin }.collectAsStateWithLifecycle(initialValue = null)
    // The slider's own value while a finger is on it: the store answers a moment later, and a
    // slider that waited for it would jump back under the finger.
    var draft by remember { mutableStateOf<Float?>(null) }
    // One write at a time, the latest one: a drag sends a value a frame. A null value is «follow
    // Pampa Store again», in the same line, so it can never be overtaken by a write that came before.
    val writes = remember { MutableStateFlow<GlassWrite?>(null) }
    LaunchedEffect(store) {
        writes.filterNotNull().collectLatest { write ->
            val value = write.value
            if (value == null) store.followShared(GlassOnly)
            else store.updateFromApp { shown -> shown.copy(glassPreference = value) }
        }
    }
    return SharedGlassControl(
        value = draft ?: stored ?: FluidGlassPreference.Default,
        origin = origin?.let { EngineAppearanceOrigin(shared = it.shared intersect GlassOnly, local = it.local intersect GlassOnly) },
        onChange = { value ->
            draft = value
            writes.value = GlassWrite(value)
        },
        onFollowShared = {
            draft = null
            writes.value = GlassWrite(null)
        },
    )
}

/** A write of the glass slider; a new object each time, so two «follow the Store» in a row are two. */
private class GlassWrite(val value: Float?)

private val GlassOnly = setOf(EngineAppearanceItem.Glass)
