package dev.lelonio.square.ui.theme

import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.ThemeMode as EngineThemeMode
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSurfaceSide
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.ui.components.AppComponentLabels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.lelonio.square.data.AppThemeMode

/**
 * Which side the app is on, said plainly.
 *
 * Not read off the scheme. `surface` used to be a translucent *film* here, and
 * `surface.luminance()` was 1.0 in both settings — alpha is not part of
 * luminance — so anything keyed on that test called the dark theme light. The
 * scheme files a solid colour there now (see [solidSurface]), but a side is
 * still something to be told and not something to guess.
 */
val LocalLightTheme = staticCompositionLocalOf { false }

/**
 * True when the dark side is standing on true black rather than on near-black.
 *
 * Only [pageFloor] and the backdrop's own veil ask: everything else is glass, and glass does not
 * care what is under it — which is exactly why this is one local and four colours rather than a
 * second theme. See [dev.lelonio.square.data.AppThemeMode.Amoled].
 */
val LocalAmoledTheme = staticCompositionLocalOf { false }

/**
 * A colour the page imposes on everything written on it.
 *
 * A record's page does not follow the phone. The artwork files a colour, the
 * page is drawn in it, and the ink is decided by *that* colour rather than by
 * the system setting — dark brown with white letters whichever way the phone is
 * set. Null means "follow the theme", which is what every ordinary page does.
 */
val LocalInkOverride = compositionLocalOf<Color?> { null }

/**
 * Glass over the album art.
 *
 * The page *is* the artwork, and what the system's setting decides is which way
 * it is taken: dark puts it down towards the floor with light ink and a sparse
 * white film on it, light takes it up towards paper with dark ink and a film
 * dense enough to read on. One design, read in two directions, rather than two
 * designs.
 *
 * The engine's [FluidTheme] provides the ladder — accent scale, continuous
 * shapes, the motion scheme, the typography — and what this adds on top is the
 * one thing this app's design insists on: the side the ink is on, the page's
 * opaque floor as `background` ([pageFloor]) — the colour the engine's veils fade
 * towards, not a paint any page lays down over the backdrop — and the films every
 * screen here is drawn with, by name ([glassFilm]) and never as `surface`, which
 * is read as a colour and is one.
 *
 * The playing cover supplies the accent. With no artwork, the theme uses the
 * shared Pampa Store accent and falls back to Iris.
 */
@Composable
fun SquareTheme(
    /** Dominant colour of the content on screen, or null to use the fallback accent. */
    seed: Color? = null,
    /**
     * Forces a side. Left alone it is the setting, and the setting is read
     * straight from the preferences rather than collected from a flow: the very
     * first composition has to be on the right side, or a cold start shows a
     * frame of the other one.
     */
    darkTheme: Boolean = rememberThemeIsDark(),
    /** True for the dark side standing on true black. See [LocalAmoledTheme]. */
    amoled: Boolean = rememberThemeIsAmoled(),
    /**
     * Whether this theme also claims the status and navigation bars.
     *
     * True for a theme that *is* the page. False for one applied to a patch of it — a header
     * standing on a cover, say, which is a dark page for the purpose of the controls on it and has
     * no business deciding what the clock looks like. Left true the innermost theme on screen wins
     * the window's glyphs, which for a patch is whichever patch happened to recompose last.
     */
    systemBars: Boolean = true,
    /** What the page is painted with, when it is not the app's own page. See [SelfPaintedPage]. */
    ground: Color? = null,
    content: @Composable () -> Unit,
) {
    val app = LocalContext.current.applicationContext as? SquareApplication
    val accentSettings = if (seed == null && app != null) {
        app.fallbackAccent.collectAsStateWithLifecycle().value
    } else {
        FluidifyDefaultAccentSettings
    }
    val brand = remember(seed) { seed?.let(::artworkAccentPreset) ?: FluidifyDefaultBrand }
    // VETRO: the glass slider the Pampa apps share through Pampa Store (or this app's own exception
    // to it), whatever the accent is made of. Null leaves the engine's default, as before.
    val glassPreference = app?.glassPreference?.collectAsStateWithLifecycle()?.value
    FluidTheme(
        systemBars = systemBars,
        settings = accentSettings.copy(
            themeMode = when {
                !darkTheme -> EngineThemeMode.LIGHT
                amoled -> EngineThemeMode.AMOLED
                else -> EngineThemeMode.DARK
            },
            glassPreference = glassPreference,
        ),
        brand = brand,
    ) {
        val engine = MaterialTheme.colorScheme
        // The ink and the film are the two things that change side, and both are
        // read back out of the scheme everywhere else in the app — `Ink` is the
        // scheme's own onSurface. So this is the only place that knows which way
        // round the app is.
        val ink = if (darkTheme) DarkInk else LightInk
        val filmStrong = if (darkTheme) DarkFilmStrong else LightFilmStrong
        // Keyed on all of it: rebuilding a ColorScheme allocates dozens of
        // colours and invalidates every composable that reads MaterialTheme.
        val scheme = remember(engine, ink, filmStrong, darkTheme, amoled) {
            engine.copy(
                surfaceContainerLow = groupFill(darkTheme, amoled),
                onPrimary = if (darkTheme) Color(0xFF0B0D10) else Color.White,
                // The accent as a tint, laid on the page: the fill of the engine's secondary
                // button. It was the film as well, white on white, and by day a secondary button
                // had no shape at all, only its word (G3b-05). Follows the cover with the accent;
                // see [ArtworkAccentTheme].
                primaryContainer = tintedFill(engine.primary, darkTheme, appGrounds(darkTheme, amoled)),
                onPrimaryContainer = ink,
                // A solid colour like the two above: nothing in the app writes with it, and the
                // engine reads it as one.
                secondary = ink.copy(alpha = QuietInk).compositeOver(schemeBackground(darkTheme, amoled)),
                // The page's own opaque floor, never a see-through colour. The
                // backdrop does not show through *this*: the hosts are handed
                // `pageFloor` explicitly, and a `FluidScreen` paints `background`
                // only when no canvas is inherited — inside the app there always
                // is one (`LocalFluidCanvasBackdrop`, the artwork ground), so the
                // cover stays visible. Without a canvas (a bare test host) the
                // floor is exactly what such a page should stand on.
                //
                // What does read it is the engine, as the colour a veil fades
                // *towards*: the scroll-edge strip under a bar, a sheet's rim, the
                // accent ink sums. `Color.Transparent` is 0x00000000, which in RGB
                // is pure black, so on the light side those veils went towards
                // black and drew a grey band across the top bar (FY-56). Opaque
                // `pageFloor`, worked out from the same arguments here, is the
                // honest answer to "what is under this page".
                background = schemeBackground(darkTheme, amoled),
                onBackground = ink,
                // The film, already laid on the page: a solid colour (G2-1, G2-2, G2-3).
                //
                // It used to be the film itself, white at ten per cent, and nothing in the
                // app ever drew with it. The engine does, and it reads this role as what
                // it says it is: the colour under a bar's fill, the glass where there is
                // no blur to be had (below Android 12), the page a sheet turns into at
                // full height. A white at ten per cent read without its alpha is white,
                // so the dark theme had black progress bars, white glass under white
                // letters on Android 8 to 11, and a sheet that flashed white at the top.
                surface = solidSurface(darkTheme, amoled),
                onSurface = ink,
                // The stronger film, by the same rule and for the same reason.
                surfaceVariant = filmStrong.compositeOver(schemeBackground(darkTheme, amoled)),
                onSurfaceVariant = ink.copy(alpha = QuietInk),
                outlineVariant = if (darkTheme) {
                    Color.White.copy(alpha = 0.16f)
                } else {
                    Color.Black.copy(alpha = 0.14f)
                },
            )
        }

        MaterialTheme(colorScheme = scheme) {
            CompositionLocalProvider(
                LocalLightTheme provides !darkTheme,
                LocalAmoledTheme provides (darkTheme && amoled),
                // Said out loud rather than guessed: left alone the engine asks
                // `colorScheme.surface.luminance()`, and a page that paints itself
                // (a record, a story) is on the side of what it painted.
                LocalFluidSurfaceSide provides darkTheme,
            ) {
                // A theme with no cover of its own has the app's accent for its bars too.
                CompositionLocalProvider(LocalAccentShape provides Color.Unspecified, LocalAccentGrounds provides null,
                    LocalAccentSeed provides null) {
                    AppComponentLabels { ArtworkAccentTheme(seed, ground, content) }
                }
            }
        }
    }
}

/**
 * The theme inside the app's modals: the same, standing on the sheet instead of on the page.
 *
 * A sheet at full height is a page painted in `surface`, and what the engine fades towards in there (the last
 * line of a page that goes on, the strip under a bar) is `background`. The two were one colour as long as both
 * read as white or as black by mistake; now the sheet is the raised grey it was meant to be, and by night the
 * fade at the foot of the Soloist guide would be a near-black band across it. Around the host, because a
 * modal is composed there and not where it is asked for.
 */
@Composable
internal fun ModalGround(content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val onSheet = remember(scheme) { scheme.copy(background = scheme.surface) }
    MaterialTheme(colorScheme = onSheet, content = content)
}

/**
 * The setting, resolved to a side.
 *
 * Read once through [dev.lelonio.square.data.PreferencesStore.readThemeMode] and
 * then followed as a flow: the straight read is what makes the first frame right,
 * the flow is what makes the setting take effect without leaving the screen.
 */
@Composable
fun rememberThemeIsAmoled(): Boolean {
    val context = LocalContext.current
    val store = remember(context) {
        (context.applicationContext as SquareApplication).preferences
    }
    val mode by store.themeMode.collectAsStateWithLifecycle(
        initialValue = remember(store) { store.readThemeMode() },
    )
    return mode == AppThemeMode.Amoled
}

@Composable
fun rememberThemeIsDark(): Boolean {
    val context = LocalContext.current
    val store = remember(context) {
        (context.applicationContext as SquareApplication).preferences
    }
    val mode by store.themeMode.collectAsStateWithLifecycle(
        initialValue = remember(store) { store.readThemeMode() },
    )
    val systemDark = isSystemInDarkTheme()
    return when (mode) {
        AppThemeMode.Light -> false
        AppThemeMode.Dark, AppThemeMode.Amoled -> true
        AppThemeMode.System -> systemDark
    }
}

/**
 * The playing artwork's colour, where the artwork itself is on screen.
 *
 * A wrapper rather than a different theme: everything but `primary` stays what
 * [SquareTheme] built, so the player and the detail pages keep the app's glass
 * and type while their accent follows the cover — animated, so a track change
 * slides the colour across instead of snapping, which otherwise reads as a
 * glitch when artwork loads a beat late.
 */
@Composable
fun ArtworkAccentTheme(
    /** Null while there is no artwork colour, using the surrounding theme. */
    seed: Color?,
    /** The page's own paint, for a page that has one; null for the app's page. */
    ground: Color? = null,
    content: @Composable () -> Unit,
) {
    // Pushed toward legibility rather than used raw: a cover's dominant colour
    // is as likely to be near-black as near-white, and either one vanishes
    // against the wrong background. Pushed until it reads on what it will really
    // stand on, and not by a step of a fixed size: see [readableColor].
    val light = LocalLightTheme.current
    val amoled = LocalAmoledTheme.current
    val pane = dev.antigravity.fluidengine.ui.fluid.GlassDefaults.floatingTint().overlay
    val rows = dev.antigravity.fluidengine.ui.fluid.GlassDefaults.contentTint().overlay
    val control = dev.antigravity.fluidengine.ui.fluid.GlassDefaults.controlTint().overlay.alpha
    // The cover the page stands on, which is the playing one: on a record's own page the accent is the record's
    // and the wash behind it is not. Until it is read, a cover all of the accent's colour.
    val tone = LocalPageTone.current
    val lights = LocalPageLights.current
    val accents = remember(seed, tone, ground, light, amoled, pane, rows, control, lights) {
        seed?.let { coverAccents(it, tone ?: PictureTone(it, it), !light, amoled, listOf(pane, rows), control, ground, lights) }
    }
    val accent = accents?.word ?: MaterialTheme.colorScheme.primary
    val shape = accents?.shape ?: accentShape
    val animatedAccent by animateColorAsState(accent, FluidMotion.color(600), label = "accent")
    val animatedShape by animateColorAsState(shape, FluidMotion.color(600), label = "accent-shape")

    val base = MaterialTheme.colorScheme
    val preference = dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassPreference.current
    val quiet = remember(base.onSurfaceVariant, ground, light, amoled, tone, preference) {
        if (ground != null || tone == null) base.onSurfaceVariant else quietInk(tone, !light, amoled, preference)
    }
    val scheme = remember(base, animatedAccent, ground, light, amoled, tone, quiet) {
        if (base.primary == animatedAccent && ground == null && tone == null) return@remember base
        val fill = if (ground != null) tintedFill(animatedAccent, !light, listOf(ground.copy(alpha = 1f)))
            else tintedFill(animatedAccent, !light, appGrounds(!light, amoled),
                page = tone?.let { coverPages(it, !light, amoled) }.orEmpty())
        base.copy(
            primary = animatedAccent,
            primaryContainer = fill,
            onPrimaryContainer = readableColor(if (light) LightInk else DarkInk, listOf(fill)),
            onSurfaceVariant = quiet,
        )
    }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalAccentShape provides animatedShape,
            LocalAccentGrounds provides (accents?.grounds ?: LocalAccentGrounds.current),
            LocalAccentSeed provides (seed ?: LocalAccentSeed.current),
            content = content,
        )
    }
}

/**
 * The same accents, for a place where [lights] move over the page: made again for those too, from the colour they
 * were made of. Only the player has any. The page under the lists has none, and keeps the truer colours.
 */
@Composable
internal fun OverLights(lights: List<Color>, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalPageLights provides lights) { ArtworkAccentTheme(LocalAccentSeed.current, content = content) }

private val LocalPageLights = androidx.compose.runtime.compositionLocalOf { emptyList<Color>() }

/** The colour the accents in force were made of; null where the theme is not a cover's. */
private val LocalAccentSeed = androidx.compose.runtime.compositionLocalOf<Color?> { null }

/** The cover the app's page is made of, measured. Provided once, at the root, beside the wash itself. */
internal val LocalPageTone = androidx.compose.runtime.compositionLocalOf<PictureTone?> { null }

/** The accent for what is seen and not read; see [accentShape]. */
internal val LocalAccentShape = androidx.compose.runtime.compositionLocalOf { Color.Unspecified }

/** What [ArtworkAccentTheme] made its accent for, so that another colour can be made for the same places. */
internal val LocalAccentGrounds = androidx.compose.runtime.compositionLocalOf<AccentGrounds?> { null }

/**
 * The accent of a bar, an icon, a fill: as near to the cover as 3:1 lets it be. `colorScheme.primary` is the
 * other one, for words, which have to reach 4.5 and go further from the cover for it.
 */
internal val accentShape: Color
    @Composable @androidx.compose.runtime.ReadOnlyComposable
    get() = LocalAccentShape.current.takeIf { it != Color.Unspecified } ?: MaterialTheme.colorScheme.primary

/** Round a bar or a slider of the engine's, which reads `primary` and is not a word. */
@Composable
internal fun AccentShapes(content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = accentShape
    val shaped = remember(scheme, shape) { if (scheme.primary == shape) scheme else scheme.copy(primary = shape) }
    MaterialTheme(colorScheme = shaped, content = content)
}

/**
 * The film every glass surface is tinted with.
 *
 * White both times, and what changes is how much of the page is left showing
 * through: a tenth over a dark page, better than half over a light one. The
 * material is the same material — a bright, reflective film — and a light page
 * simply needs more of it before text stops competing with the artwork behind.
 */
private val DarkFilm = Color.White.copy(alpha = 0.10f)
private val DarkFilmStrong = Color.White.copy(alpha = 0.16f)
private val LightFilm = Color.White.copy(alpha = 0.55f)
private val LightFilmStrong = Color.White.copy(alpha = 0.72f)

/**
 * `surface`: the app's film on the app's page, as the one colour the two make together.
 *
 * Opaque, always. It is the role the engine reads whenever it needs to know what a thing stands on, and
 * it does not look at the alpha of the answer; nobody who is asked "what colour is this" expects to be.
 */
internal fun solidSurface(darkTheme: Boolean, amoled: Boolean): Color =
    (if (darkTheme) DarkFilm else LightFilm).compositeOver(schemeBackground(darkTheme, amoled))

/**
 * `surfaceContainerLow`: the grey the app's groups and cards have always been, the ink at seven per cent
 * over the page. Handed over as an opaque colour, not a translucent one, because the engine reads it for
 * contrast sums (a progress fill against its track) and a see-through value there would be measured
 * against nothing. The page is the soft wash, which is close enough to a single tone for that.
 *
 * Laid over the page as a film is, and not mixed with it by `lerp`: that one mixes in OKLab, where seven
 * per cent of the way out of black is one part in 255, and on the black theme every solid group was a
 * black block on a black page (G3-45).
 */
internal fun groupFill(darkTheme: Boolean, amoled: Boolean): Color =
    (if (darkTheme) DarkInk else LightInk).copy(alpha = 0.07f).compositeOver(
        if (darkTheme) (if (amoled) Color.Black else DarkPageTone) else LightPageTone,
    )

/**
 * What a thing of the app's page can stand on: the page first, a sheet or a card, a group. And with a cover
 * under it the page is not that floor but the cover through its veil: see [coverPages] (A-6).
 */
internal fun appGrounds(darkTheme: Boolean, amoled: Boolean): List<Color> = listOf(
    schemeBackground(darkTheme, amoled),
    solidSurface(darkTheme, amoled),
    groupFill(darkTheme, amoled),
)

/**
 * `primaryContainer`: [accent] as a tint over the first of [grounds], solid.
 *
 * At the engine's own weights, seventeen per cent by day and twenty-eight by night, and more only if that
 * is not enough to be told from every one of [grounds]: the shape is all a secondary button has to say it is
 * a button, and it says it on the page, on a sheet and in a group alike.
 *
 * And on the [page], which is not one colour but all those between the ends of the cover (A-6): a tint in the middle
 * of them is told from both ends and is the very colour of some patch between. So there it has to be past the last.
 */
internal fun tintedFill(accent: Color, darkTheme: Boolean, grounds: List<Color>, page: List<Color> = emptyList()): Color {
    val base = grounds.first()
    val low = page.minOfOrNull(dev.lelonio.square.ui.Oklch::luminance)
    val high = page.maxOfOrNull(dev.lelonio.square.ui.Oklch::luminance)
    fun apart(tint: Color): Float {
        val solid = grounds.minOf { dev.lelonio.square.ui.Oklch.contrast(tint, it) }
        if (low == null || high == null) return solid
        val own = dev.lelonio.square.ui.Oklch.luminance(tint)
        return minOf(solid, maxOf((own + 0.05f) / (high + 0.05f), (low + 0.05f) / (own + 0.05f)))
    }
    var weight = if (darkTheme) 0.28f else 0.17f
    var best = accent.copy(alpha = weight).compositeOver(base)
    var most = apart(best)
    // The lightest tint that does, or the best there is.
    while (most < TintedFillContrast && weight < 0.9f) {
        weight += 0.02f
        val fill = accent.copy(alpha = weight).compositeOver(base)
        val now = apart(fill)
        if (now > most) { most = now; best = fill }
    }
    return best
}

/** The least a tint stands off what it is laid on. Not a contrast for reading: a shape to be seen. */
internal const val TintedFillContrast = 1.2f

/**
 * A film of this app's material, at the weight the dark side asks for.
 *
 * There are a dozen films scattered through the screens — a chip, a sheet, a
 * menu, the selected row of a list — each written out as a white at some small
 * alpha. They are all the same material at different weights, and every one of
 * them disappears on a light page, because a white at eight percent over paper
 * is paper.
 *
 * So the weight is kept and a floor is added under it. That is not a fudge: on a
 * dark page the film's whole job is to *lift* a surface off the floor, and a
 * little goes a long way; on a light page it has to hold ink against a
 * photograph, and it cannot start from nothing. The order survives — a heavier
 * film is still heavier than a lighter one — which is the part the screens
 * actually depend on.
 */
@Composable
fun glassFilm(darkAlpha: Float): Color = if (onDarkPage) {
    Color.White.copy(alpha = darkAlpha)
} else {
    Color.White.copy(alpha = (LightFilmFloor + darkAlpha).coerceAtMost(0.92f))
}

/**
 * The hairline that ends a pane.
 *
 * Not the same trick as [glassFilm], and it cannot be: an edge works by being
 * *unlike* the page. A white rim catches the light on a dark page and vanishes
 * on a light one, so on the light side it turns over and becomes a dark line —
 * quieter than its white twin, because a dark line on paper is read at a lower
 * contrast than a light line in the dark.
 *
 * Asks the ink and not the theme, for [InkInverse]'s reason: a record's page
 * paints itself and imposes its own ink, so a phone set to light can be showing
 * a pane that stands on a dark cover. The rim has to turn over with the page it
 * is drawn on, not with the setting.
 */
@Composable
fun glassEdge(darkAlpha: Float): Color = if (onDarkPage) {
    Color.White.copy(alpha = darkAlpha)
} else {
    Color.Black.copy(alpha = darkAlpha * 0.55f)
}

/**
 * The top bar of a page that is a picture, on whichever side that page is.
 *
 * Both arms are scrims now, and the second one is new. The first version of this
 * picked the engine's dark scrim on a dark page and the *family* tint on a light
 * one, on the argument that the family's film already lightens and so is already
 * pointing the right way on paper. That argument is true and insufficient: the
 * family film is built for a flat page, and a bar over a cover has two failures
 * it does not cover.
 *
 * Over a bright cover it lands within a percent of the page and the bar is gone.
 * Over a dark one it lands at a middling grey and the dark letters on it are the
 * hardest thing in the app to read — which is most of what made the light theme
 * impractical, and it is visible in one frame on the bench under `Mosaico`,
 * beside a dark column whose scrim holds its text across a white tile and a
 * black one.
 *
 * So the light arm is a scrim too, only a white one: see `lightBarTint`. Not a
 * darkening of paper — that really would be a grey slab — but more white than
 * the family lays down, which is what dark ink needs before a photograph stops
 * swallowing it.
 *
 * Asks the ink rather than the theme, for [glassEdge]'s reason, and that is also
 * why it picks the arms by hand instead of calling the engine's own
 * `barTintOnPhoto()`: that one asks the theme, which is the right question for
 * an app without a page that paints itself, and the wrong one here.
 *
 * Sibling of `rememberPillMorphTint`, which does the same for the floating
 * family. The two move together or the morph builds its own seam.
 */
@Composable
fun pageBarTint(): dev.antigravity.fluidengine.ui.fluid.GlassTint =
    if (onDarkPage) {
        dev.antigravity.fluidengine.ui.fluid.GlassDefaults.darkBarTint()
    } else {
        dev.antigravity.fluidengine.ui.fluid.GlassDefaults.lightBarTint()
    }

/**
 * A wash laid over a picture, at the weight the side it is on asks for.
 *
 * [darkAlpha] is how much black the dark side wants. The light side gets white
 * instead, and more of it, for the reason the app's own backdrop veil gives:
 * the bright parts of a photograph are far brighter than a dark wash ever lets
 * them be, so dark ink needs more of the cover taken away than light ink does.
 *
 * Not the same thing as the scrim behind a dialog, which darkens on both sides
 * because its job is to push a page away rather than to carry ink.
 */
@Composable
fun pageWash(darkAlpha: Float): Color = if (onDarkPage) {
    Color.Black.copy(alpha = darkAlpha)
} else {
    Color.White.copy(alpha = (darkAlpha * 1.35f).coerceAtMost(0.92f))
}

/**
 * Which side the page under your finger is on.
 *
 * Derived from the ink rather than from the theme setting, and that is the whole
 * point of it — the same argument [InkInverse] makes. A record's page paints
 * itself and imposes its own ink, so a phone set to light can be showing a page
 * that is, for every purpose a surface has, a dark one. Ask the setting and half
 * the answers are wrong exactly where it matters most.
 *
 * It is the predicate behind [glassEdge], [pageWash] and [pageBarTint], and it
 * is spelled out once so that those three cannot drift apart.
 */
val onDarkPage: Boolean
    @Composable get() = Ink.luminance() > 0.5f

/** How much white a film starts from before its own weight is added. See [glassFilm]. */
private const val LightFilmFloor = 0.45f

/** Text and icons, on whichever side of the page they have to be read from. */
internal val DarkInk = Color(0xFFF7F8FA)
internal val LightInk = Color(0xFF15161A)

/**
 * The colour text and icons are drawn in.
 *
 * A composable getter rather than a constant, so the hundred-odd places that
 * name it did not have to learn about the theme: it is the scheme's own
 * `onSurface`, unless the page has imposed a colour of its own — see
 * [LocalInkOverride], which is how a record's page keeps its letters white on a
 * phone set to light.
 */
val Ink: Color
    @Composable get() = LocalInkOverride.current ?: MaterialTheme.colorScheme.onSurface

/**
 * How much room at the end of a page is already spoken for.
 *
 * The now-playing panel, on a window wide enough to have one. It is handed to
 * the *rows* — the carousels, the grids, the lists — rather than to the page,
 * and that distinction is the whole reason it exists as a local instead of as a
 * margin on the page's container.
 *
 * A margin on the container is what the first tablet build used, and it grew a
 * stripe of unveiled backdrop down the side with a visible step where the
 * header's veil ran out: that veil is a rectangle drawn *inside* the page, so a
 * page narrower than the window leaves the window's edges bare. The page has to
 * go on being the width of the window and carry on under the panel, the way it
 * already carries on under the bar. Only what you are meant to reach stops
 * short.
 *
 * Tracked, not static: on a wide window the panel grows and the number moves
 * with a finger. A static local recomposes the whole subtree it is provided
 * to — every screen of the app, sixty times a second — where this one wakes
 * only the rows that read it.
 */
val LocalPageEndInset = compositionLocalOf { 0.dp }

/** Whether the panel behind [LocalPageEndInset] is moving, under a finger or by itself. */
val LocalPagePanelMoving = staticCompositionLocalOf<() -> Boolean> { { false } }

/**
 * The colour a page ends on, where nothing else has been painted.
 *
 * Near-black one way and paper the other. It is what shows through wherever the
 * artwork does not reach, so it has to be the page's own floor and not a
 * neutral: a black border round a light page is the one thing that would give
 * the whole arrangement away as a dark design wearing light colours.
 *
 * One definition, because it was three — in the app's backdrop, in a record's
 * page, and (as a single dark constant) in the first-run tutorial, which is how
 * the tutorial ended up being the one page that ignored the theme setting it was
 * about to offer.
 */
val pageFloor: Color
    @Composable get() = schemeBackground(
        darkTheme = !LocalLightTheme.current,
        amoled = LocalAmoledTheme.current,
    )

private val PageFloorDark = Color(0xFF0A0A0C)
private val PageFloorLight = Color(0xFFF1F2F6)

/**
 * The scheme's `background`: [pageFloor], from the arguments [SquareTheme] was given rather than
 * from the locals it is about to provide. Always opaque — see the note where it is used.
 */
internal fun schemeBackground(darkTheme: Boolean, amoled: Boolean): Color = when {
    !darkTheme -> PageFloorLight
    amoled -> Color.Black
    else -> PageFloorDark
}

/**
 * The ink a given colour can be read against.
 *
 * For the pages that carry a colour of their own — a record, an artist — where
 * the question is not what the phone was set to but what this page happens to be
 * painted. Feed it to [LocalInkOverride] and everything written on the page
 * follows, including the hundred places that only ever say [Ink].
 *
 * The threshold is deliberately below the middle: a mid-tone reads better under
 * white letters than under black ones, because white on colour keeps its weight
 * and black on colour loses it.
 */
fun inkOn(background: Color): Color =
    if (background.luminance() > 0.42f) LightInk else DarkInk

/**
 * The wash behind a sheet, and the one wash in the app that does *not* turn over.
 *
 * [pageWash] exists to carry ink over a picture, so it follows the side. This one exists to push a
 * page away — to say "what you were reading is behind this now" — and pushing away is darkening on
 * both sides. A light page washed lighter does not recede, it merely goes flat.
 *
 * Written out by hand at four call sites, all agreeing, which is three opportunities for the next
 * person to notice the inconsistency and "fix" it. The decision belongs somewhere it can be read.
 */
fun sheetScrim(alpha: Float): Color = Color.Black.copy(alpha = alpha)

/**
 * A page that paints its own ground, and therefore has to say so.
 *
 * A record's header is the case: a cover is full-bleed and unveiled behind it, so the side that
 * page is on is decided by the cover and not by the phone. [inkOn] has always answered that for the
 * *letters*, through [LocalInkOverride] — and that was only ever half an answer, because this app
 * draws its glass with two renderers and only one of them was being told.
 *
 * The app's own helpers all descend from [onDarkPage], which reads the ink and therefore followed.
 * Everything the engine draws — a `GlassButton`, a `FluidSwitch`, the rim and the tint inside
 * `glassSurface` — asks `LocalFluidSurfaceSide`, which SquareTheme sets from the *setting*. So with
 * a phone on the light side and a dark cover on screen, two controls a finger apart were on
 * opposite sides: one with a white rim over the cover, the other with a black one, in the same
 * header.
 *
 * Hence one door for both. Taking the ground rather than the ink is deliberate — a caller says what
 * it painted, which it knows, instead of working out a consequence it can get backwards — and the
 * side is then derived from the ink, so the two are the same answer by construction.
 */
@Composable
fun SelfPaintedPage(
    ground: Color,
    /** What that ground is at its brightest and at its darkest, when it is a picture at full strength. */
    picture: PictureTone? = null,
    content: @Composable () -> Unit,
) {
    val ink = inkOn(ground)
    // Read off the ink rather than off `ground`, so this cannot disagree with `onDarkPage`, which
    // is the predicate every app-side helper below is about to ask.
    val dark = ink.luminance() > 0.5f
    // The whole side, and the first version of this gave two thirds of it.
    //
    // Providing the ink and `LocalFluidSurfaceSide` looks like enough and is not. That local flips
    // which *branch* the engine's tints take; the colours those branches mix from come out of the
    // ColorScheme, which was still the phone's. So `controlTint()` took its dark branch and stirred
    // it into a light palette, and the back arrow on a dark cover came out a pale disc with a white
    // glyph on it — the one arrangement worse than the bug being fixed.
    //
    // Hence the theme, which is the one thing in this app that knows how to build a side. Seeded
    // with the ground because an accent is derived for the side it will be read on, and this page's
    // ground *is* its accent. Never AMOLED: true black is a page with the light off, and this one
    // has a photograph on it. And it does not touch the window's bars — see `systemBars`.
    SquareTheme(seed = ground, darkTheme = dark, amoled = false, systemBars = false, ground = ground) {
        CompositionLocalProvider(
            LocalInkOverride provides ink,
            LocalOnPicture provides true,
            LocalPictureBehind provides picture,
            content = content,
        )
    }
}

/**
 * True for the controls standing directly on a picture.
 *
 * The side is not the whole question. A control's own film is *almost nothing* by design — a
 * button is a lens sitting on a surface that is already glass, and a second opaque wash there is
 * what made the old ones read as grey pills stuck onto a bar. That reasoning holds on a bar and
 * collapses on a cover: there the ground is the loudest thing on screen and a third of a film does
 * not stand between it and a label. A back arrow on a full-bleed sleeve came out a pale disc with
 * a white glyph on it, at a contrast of two to one, *after* the side had been correctly turned
 * over — which is how it became clear that the side was not the only thing being asked wrongly.
 *
 * So the ground says what it is, once, and the controls on it take the tint meant for a
 * photograph. Set by [SelfPaintedPage] and by nothing else: a page that has not said it is a
 * picture is a page with a quiet ground, which is what the default is for.
 */
val LocalOnPicture = staticCompositionLocalOf { false }

/**
 * Ink's opposite, for the one control that inverts.
 *
 * A "following" chip, a filled play button: the background becomes the ink and
 * the letters have to become the page. Written as a pair of constants at each
 * site it was a guess about which side the app was on, and half of those
 * guesses are wrong the moment there are two sides.
 *
 * Derived from [Ink] rather than from the theme, and that is the whole point of
 * it: inside a page that has imposed its own ink — a record's header, where the
 * letters are white because the cover is dark — the opposite has to be the
 * opposite of *that*. Asking the theme instead produced a white button with
 * white letters on it, which is exactly the shape of the bug this is here to
 * prevent.
 */
val InkInverse: Color
    @Composable get() = if (onDarkPage) LightInk else DarkInk

/** The same, for what is said quietly. */
val InkDim: Color
    @Composable get() = LocalInkOverride.current?.copy(alpha = QuietInk) ?: MaterialTheme.colorScheme.onSurfaceVariant

/**
 * The wide, soft, low-opacity drop shadow this design leans on.
 *
 * Elevation is the only depth cue left once colour is gone, so it does the work
 * that an accent used to: cards, covers and the mini player read as separate
 * layers rather than as regions of one flat sheet. Kept very diffuse — a tight
 * shadow at this size looks like a border and flattens the effect.
 *
 * Lighter on a light page. The same black at the same alpha that reads as a soft
 * lift over a near-black floor reads as dirt under a card on paper, because
 * there the shadow is the darkest thing on the screen instead of one of the
 * lightest.
 */
@Composable
fun Modifier.softShadow(
    shape: Shape,
    elevation: Dp = 18.dp,
    ambient: Float = 0.10f,
    spot: Float = 0.13f,
): Modifier {
    val light = LocalLightTheme.current
    val scale = if (light) 0.55f else 1f
    return shadow(
        elevation = elevation,
        shape = shape,
        clip = false,
        ambientColor = Color.Black.copy(alpha = ambient * scale),
        spotColor = Color.Black.copy(alpha = spot * scale),
    )
}

/** The page under the groups on the light side: the wash's own lavender, as a single tone. */
private val LightPageTone = Color(0xFFF2EFF7)

/** And on the dark side, before the artwork darkens it further. */
private val DarkPageTone = Color(0xFF18161C)
