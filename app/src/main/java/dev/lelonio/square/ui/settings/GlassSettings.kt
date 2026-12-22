package dev.lelonio.square.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.antigravity.fluidengine.account.AccountClientConfig
import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.StoreLocator
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem
import dev.antigravity.fluidengine.foundation.EngineAppearanceOrigin
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.antigravity.fluidengine.ui.fluid.FluidAppearance
import dev.antigravity.fluidengine.ui.fluid.FluidAppearanceStrings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassPreference
import dev.antigravity.fluidengine.ui.fluid.FluidSliderRow
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.ui.Oklch
import dev.lelonio.square.ui.actionAccent
import dev.lelonio.square.ui.theme.artworkGroupColors
import dev.lelonio.square.ui.theme.artworkGroupReference
import dev.lelonio.square.ui.theme.artworkPageReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * At the top of a dark page even white text can fall below 4.5:1 on a white sleeve. Fade the
 * engine's photo scrim down the page only in this case. Glass keeps sampling the original ground.
 */
@Composable
internal fun Modifier.settingsPageWash(): Modifier {
    if (LocalFluidCanvasBackdrop.current == null) return this
    val page = artworkPageReference()
    if (Oklch.contrast(MaterialTheme.colorScheme.onSurface, page) >= 4.5f) return this
    val scrim = GlassDefaults.barTintOnPhoto().overlay
    return background(remember(scrim) { Brush.verticalGradient(listOf(scrim, Color.Transparent)) })
}

/** Keep the artwork hue on actions and switches, including the brand fallback on a grey cover. */
@Composable
internal fun settingsColors(): ColorScheme {
    // Engine sections share one secondary ink for their page captions and their group rows.
    // A denser glass film at high system contrast only helps the rows.
    val page = artworkPageReference()
    val panel = artworkGroupReference(page)
    val colors = artworkGroupColors(panel, page)
    val accent = actionAccent(word = true)
    return remember(colors, accent, panel) {
        val ink = colors.onSurface
        // Both the accent and the destructive colour are also used for small text; on the glass of a group, and on
        // the solid it falls back to where there is none.
        fun weakest(color: Color) = minOf(Oklch.contrast(color, panel), Oklch.contrast(color, colors.surfaceContainerLow))
        fun readable(color: Color): Color {
            if (weakest(color) >= 4.5f) return color
            var low = 0f
            var high = 1f
            repeat(8) {
                val mid = (low + high) / 2f
                if (weakest(lerp(color, ink, mid)) >= 4.5f) high = mid else low = mid
            }
            return lerp(color, ink, high)
        }
        val primary = readable(accent)
        val error = readable(colors.error)
        colors.copy(
            primary = primary,
            onPrimary = settingsInk(primary),
            error = error,
            onError = if (error == colors.error) colors.onError else settingsInk(error),
        )
    }
}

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
            // With what is playing in a panel beside the page the bar has nothing to fold into (F-23).
            subtitle = if (LocalConfiguration.current.screenWidthDp.dp >= dev.lelonio.square.ui.player.NowPlayingPanelMinWindow)
                stringResource(R.string.bar_folds_wide) else "",
            checked = folds,
            onCheckedChange = store::setBarFolds,
        )
    }
}

/**
 * VETRO · The engine's shared glass slider, shown just below the theme.
 *
 * The value is what the theme paints with (the Store's, or this app's exception to it); a move of the
 * slider becomes this app's exception (`EngineSettingsStore.updateFromApp`), and «Follow Pampa Store
 * again» takes it away. Only the glass is reported to the section: Fluidify's light and dark are its own
 * setting and do not follow the Store, so the section must not say «From Pampa Store» under them.
 *
 * After the review (medio): [value] and [origin] are read where the slider is drawn, inside the list's
 * builder, never in the body of the settings screen, so a move of the slider wakes the list's rows and not
 * the whole of Settings. The writes are the app's ([SharedGlassWriter]), not the screen's.
 */
@Stable
internal class SharedGlassControl(
    private val writer: SharedGlassWriter,
    private val stored: State<Float?>,
    private val shared: State<EngineAppearanceOrigin?>,
    private val draft: State<Float?>,
) {
    val value: Float get() = draft.value ?: stored.value ?: FluidGlassPreference.Default
    val origin: EngineAppearanceOrigin?
        get() = shared.value?.let { EngineAppearanceOrigin(shared = it.shared intersect GlassOnly, local = it.local intersect GlassOnly) }
    val onChange: (Float) -> Unit = writer::set
    val onFollowShared: () -> Unit = writer::followShared
}

/** The slider's control, for the App page only: nothing here is collected while another page is open. */
@Composable
internal fun rememberSharedGlass(): SharedGlassControl {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as SquareApplication }
    val store = app.engineSettingsStore
    val stored = app.glassPreference.collectAsStateWithLifecycle()
    val origin = remember(store) { store.appearanceOrigin }.collectAsStateWithLifecycle(initialValue = null)
    val draft = app.sharedGlass.draft.collectAsStateWithLifecycle()
    return remember(app, stored, origin, draft) { SharedGlassControl(app.sharedGlass, stored, origin, draft) }
}

/**
 * VETRO · The writes of the shared glass slider, for the whole process (revisione, medio).
 *
 * They used to run in the settings screen's effect: a slider moved and the page left at once lost the move,
 * cancelled with the screen. Here they run in the app's scope, one at a time and the latest one (a drag sends
 * a value a frame); a null value is «follow Pampa Store again», in the same line, so it can never be
 * overtaken by a write that came before.
 *
 * [draft] is what the slider shows while a finger is on it: the store answers a moment later, and a slider
 * that waited for it would jump back under the finger. It used to stay for the life of the screen, so a
 * change made in Pampa Store afterwards never showed: now it goes as soon as the theme has the value written
 * ([shown] equal to it), or when the write fails.
 */
internal class SharedGlassWriter(
    /** Makes [Float] this app's own glass (`EngineSettingsStore.updateFromApp`). */
    private val write: suspend (Float) -> Unit,
    /** «Follow Pampa Store again» for the glass (`EngineSettingsStore.followShared`). */
    private val follow: suspend () -> Unit,
    private val shown: StateFlow<Float?>,
    scope: CoroutineScope,
    /**
     * A choice made by hand (ricontrollo, medio): the old glass's move is done and is never written over it
     * (`GlassStore.choseByHand`). Called before the write is queued, so the move sees it inside its own edit.
     */
    private val choseByHand: () -> Unit = {},
) {
    constructor(
        store: EngineSettingsStore,
        shown: StateFlow<Float?>,
        scope: CoroutineScope,
        choseByHand: () -> Unit,
    ) : this(
        write = { value -> store.updateFromApp { visible -> visible.copy(glassPreference = value) } },
        follow = { store.followShared(GlassOnly) },
        shown = shown,
        scope = scope,
        choseByHand = choseByHand,
    )

    private val writes = MutableStateFlow<GlassWrite?>(null)
    private val drafts = MutableStateFlow<Float?>(null)
    val draft: StateFlow<Float?> = drafts.asStateFlow()

    fun set(value: Float) {
        choseByHand()
        drafts.value = value
        writes.value = GlassWrite(value)
    }

    fun followShared() {
        choseByHand()
        drafts.value = null
        writes.value = GlassWrite(null)
    }

    init {
        scope.launch {
            writes.filterNotNull().collectLatest { write ->
                val value = write.value
                try {
                    if (value == null) follow()
                    else {
                        write(value)
                        withTimeoutOrNull(SettleMillis) { shown.first { it == value } }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failed: Exception) {
                    // Not saved: the slider goes back to what the store has.
                    runCatching { android.util.Log.w("FluidifyGlass", "glass not saved: ${failed.javaClass.simpleName}") }
                }
                if (value != null) drafts.compareAndSet(value, null)
            }
        }
    }

    private companion object {
        /** How long the slider keeps the finger's value after the write, waiting for the theme to have it. */
        const val SettleMillis = 2_000L
    }
}

/** A write of the glass slider; a new object each time, so two «follow the Store» in a row are two. */
private class GlassWrite(val value: Float?)

private val GlassOnly = setOf(EngineAppearanceItem.Glass)

/** Presence explains an absent layer. The engine alone decides whether to trust and use it. */
internal enum class GlassStoreAvailability { Unknown, Absent, NoProvider, DifferentSignature, Installed }

internal fun glassStoreAvailability(locator: StoreLocator, probe: StoreLocator.Probe): GlassStoreAvailability {
    var installed = false
    var incompatible = false
    for (pkg in locator.candidates()) {
        val meta = probe.provider(pkg, pkg + AccountProtocol.AUTHORITY_SUFFIX)
        if (meta?.getInt(AccountProtocol.META_HOST) == 1) {
            if (probe.sameSignature(pkg)) return GlassStoreAvailability.Installed
            incompatible = true
        }
        if (probe.versionName(pkg) != null) installed = true
    }
    if (incompatible) return GlassStoreAvailability.DifferentSignature
    return if (installed) GlassStoreAvailability.NoProvider else GlassStoreAvailability.Absent
}

@Composable
internal fun rememberStoreAvailability(): GlassStoreAvailability {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val availability by produceState(GlassStoreAvailability.Unknown, context, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val probe = StoreLocator.systemProbe(context)
            val locator = StoreLocator(AccountClientConfig(), StoreLocator.isDebuggable(context), probe)
            value = withContext(Dispatchers.IO) { glassStoreAvailability(locator, probe) }
        }
    }
    return availability
}

@Composable
internal fun SharedGlassRow(control: SharedGlassControl, modifier: Modifier = Modifier) {
    GlassPreferenceRow(control, rememberStoreAvailability(), modifier)
}

@Composable
internal fun GlassPreferenceRow(
    control: SharedGlassControl,
    availability: GlassStoreAvailability,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val words = remember(context, LocalConfiguration.current) {
        FluidAppearanceStrings.fromResources(context.resources)
    }
    val resolved = control.origin
    val origin = resolved?.takeIf { EngineAppearanceItem.Glass in it.shared }
    val label = FluidAppearance.originLabel(EngineAppearanceItem.Glass, origin, words)
        ?: when (availability) {
            GlassStoreAvailability.Unknown, GlassStoreAvailability.Absent -> null
            GlassStoreAvailability.NoProvider -> stringResource(R.string.glass_store_update)
            GlassStoreAvailability.DifferentSignature -> stringResource(R.string.glass_store_unavailable)
            GlassStoreAvailability.Installed ->
                if (resolved == null) null else stringResource(R.string.glass_store_unavailable)
        }
    Column(modifier) {
        FluidListGroup(glass = true) {
            FluidSliderRow(
                title = words.glassPreference,
                subtitle = label.orEmpty(),
                value = FluidGlassPreference.effective(control.value),
                valueLabel = FluidAppearance.glassPreferenceLabel(control.value, words),
                valueRange = FluidGlassPreference.Transparent..FluidGlassPreference.Default,
                snapValues = listOf(FluidGlassPreference.Default),
                onValueChange = control.onChange,
            )
            if (FluidAppearance.showsFollowShared(origin, hasCallback = true)) {
                FluidListDivider()
                FluidListRow(title = words.followShared, subtitle = "",
                    onClick = control.onFollowShared, disclosure = false)
            }
        }
    }
}
