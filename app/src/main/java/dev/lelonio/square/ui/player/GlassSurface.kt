package dev.lelonio.square.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import dev.antigravity.fluidengine.ui.fluid.glassSurface
import androidx.compose.runtime.getValue
import dev.lelonio.square.ui.components.towards
import androidx.compose.ui.graphics.compositeOver

/**
 * Whether panes refresh what they are reflecting, or hold the last look at it.
 *
 * False while the player is in motion. A pane's blur and lens are RuntimeShaders
 * sampling a recorded layer, and during the expansion that layer changes every
 * frame — several full-screen shader passes per frame, which is most of what
 * made the animation stutter.
 *
 * It used to mean "no glass at all", and the pane fell back to a plain film for
 * the length of the travel. That saved the same work and cost a visible one:
 * this is the only surface in the player that answers the flag, so the title
 * capsule alone arrived as a flat grey patch among panes of glass and turned
 * into glass a frame after the player stopped. Holding the recording gets the
 * saving without the change of material — what is behind the player barely
 * moves anyway, being the artwork it is opening over.
 */
val LocalGlassEnabled = androidx.compose.runtime.staticCompositionLocalOf { true }

/**
 * A pane of glass over [backdrop]: the notice that drops from the top when the
 * Web API session has expired.
 *
 * It was the one call for every pane outside the bottom bar -- sheets, menus,
 * cards -- in the app's own glass. Those are the engine's modals now, and this
 * is the engine's panel material for the one pane the app still places itself.
 */
@Composable
fun GlassSurface(
    shape: Shape,
    modifier: Modifier = Modifier,
    /** What the pane refracts; the page under it unless told otherwise. */
    backdrop: dev.antigravity.fluidengine.ui.fluid.GlassBackdropState =
        dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop(),
    content: @Composable () -> Unit,
) {
    // The engine's floating panel, and nothing of its own: the material every
    // pop-up, sheet, notice and menu in the family is made of (panelOptics /
    // panelTint), with the frost for a pane that stands over a page nothing has
    // blurred. Until 3.0 this deferred to the app's own renderer, the bar's
    // vendored recipe; that renderer is gone and the app has one glass.
    Box(
        modifier.glassSurface(
            state = backdrop,
            tint = dev.antigravity.fluidengine.ui.fluid.GlassDefaults.panelTint(),
            shape = shape,
            role = dev.antigravity.fluidengine.ui.fluid.GlassRole.Floating,
            optics = dev.antigravity.fluidengine.ui.fluid.GlassDefaults.panelOptics(overSharpPage = true),
        ),
    ) {
        content()
    }
}

/**
 * A pane of the player's chrome, cut from the engine's glass.
 *
 * Why this exists rather than another set of numbers on [GlassSurface]: the
 * player had two materials in it and they were a centimetre apart. The discs,
 * the small round actions and the button that offers the video are the engine's
 * -- they came over when the bar did -- and the capsule carrying the title, the
 * one carrying the line being sung and the badge under the words were still the
 * vendored renderer's. Side by side in the same row the difference is not
 * subtle: the engine's controls have an edge that bends what is behind them and
 * a rim that catches the light, and the vendored panes beside them were a milky
 * film with a faint line along the top.
 *
 * No numbers of its own, deliberately. It asks the engine for the floating
 * family -- the one the bar, the pill and the window already wear -- and the one
 * thing it decides is the film, because a pane standing on a clip is on a dark
 * floor whatever side the phone is on. Everything else about the material comes
 * from one place, which is the whole point of having moved.
 *
 * It samples what the controls sample. That is not a detail either: a pane and a
 * button on it that refract two different pictures are two materials again, in a
 * subtler way.
 */
@Composable
fun PlayerPane(
    shape: androidx.compose.ui.graphics.Shape,
    modifier: Modifier = Modifier,
    /**
     * Whether this pane is standing on a picture rather than on a page.
     *
     * A lambda, and read *here* rather than at the call site, for the reason
     * [GlassSurface] gives: a pane deep inside the player sits in a scope that
     * has already settled by the time a Canvas renders its first frame.
     */
    onPicture: (() -> Boolean)? = null,
    /**
     * False where the shadow would be cut across: a column that scrolls lets nothing out past its own ends, and on a
     * page alive with light the cut was a line round the slab of a tablet (aura C).
     */
    shadow: Boolean = true,
    content: @Composable () -> Unit,
) {
    val canvas = dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop.current
        ?: dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop()
    // From one film to the other on the clip's own fade: the picture takes half a second to go, and the pane
    // over it had gone back to the page's film in the first frame of it (A-4).
    val overPicture by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (onPicture?.invoke() == true) 1f else 0f,
        animationSpec = dev.antigravity.fluidengine.ui.fluid.FluidMotion.crossFade(420),
        label = "pane-picture",
    )
    val page = dev.antigravity.fluidengine.ui.fluid.GlassDefaults.floatingTint()
    // The new glass has no film on a page: it measures what is behind it. Over a picture it is given one all the
    // same, for the small words, which over a white clip it leaves at 2.6:1. So the way there begins from the film
    // that looks like what it was doing by itself, and not from the old glass's, which it has never worn: that was
    // twelve levels darker, in the first frame of the way there and in the last of the way back (N-8).
    val fresh = android.os.Build.VERSION.SDK_INT >= 33 && dev.lelonio.square.ui.theme.onDarkPage &&
        dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModel.current == dev.antigravity.fluidengine.ui.fluid.FluidGlassModel.Liquid
    val tint = if (overPicture <= 0f) page
        else (if (fresh) page.copy(overlay = LiquidPaneVeil) else page)
            .towards(dev.lelonio.square.ui.components.paneTintOnPhoto(), overPicture)
    Box(
        modifier.then(
            Modifier.glassSurface(
                state = canvas,
                tint = tint,
                shape = shape,
                role = dev.antigravity.fluidengine.ui.fluid.GlassRole.Floating,
                optics = dev.antigravity.fluidengine.ui.fluid.GlassDefaults
                    .optics(dev.antigravity.fluidengine.ui.fluid.GlassRole.Floating)
                    .let { family -> if (shadow) family else family.copy(shadowAlpha = 0f) },
            ),
        ),
    ) {
        content()
    }
}

/** What the new glass adds to a dark page under a floating pane. Measured, over pages from black to white. */
private val LiquidPaneVeil = androidx.compose.ui.graphics.Color(0xFF4F4F55).copy(alpha = 0.545f)

/**
 * Round the panes of the player with words in them and the page's lights behind them: what their glass refracts is
 * the page as dark as it is where the words are, and nothing else sees it (aura C).
 *
 * The glass and not the page, which stays alive right up to it, and not its film either, which the new glass has none
 * of: it goes on being the glass it was. A little more than that where the pane itself would leave its small words
 * short, and by day the same the other way round.
 *
 * @param lamps what the aura paints with; see [auraLamps].
 * @param covered how much of the lights is out because something is open over the whole page. Then the page itself
 *   is dark, and what the glass adds goes as that comes.
 */
@Composable
internal fun WordsGround(
    lamps: List<androidx.compose.ui.graphics.Color>,
    covered: () -> Float,
    content: @Composable () -> Unit,
) {
    val dark = dev.lelonio.square.ui.theme.onDarkPage
    val amoled = dev.lelonio.square.ui.theme.LocalAmoledTheme.current
    val ink = dev.lelonio.square.ui.theme.Ink
    val film = dev.antigravity.fluidengine.ui.fluid.GlassDefaults.floatingTint().overlay
    val preference = dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassPreference.current
    val tone = dev.lelonio.square.ui.theme.LocalPageTone.current
    // Over a clip the pane has a film of its own, and that is measured on the clip.
    val picture = dev.lelonio.square.ui.theme.LocalPictureBehind.current != null
    val wanted = androidx.compose.runtime.remember(dark, amoled, ink, film, preference, tone, picture, lamps) {
        if (tone == null || picture) return@remember 0f to 0f
        // Half way down, which is as high as a pane comes on any window; and there the veil is thinner than under it.
        val still = dev.lelonio.square.ui.theme.coverPages(tone, dark, amoled)[if (dark) 3 else 2]
        val alive = livePage(tone, lamps, dark, amoled)
        fun reads(page: androidx.compose.ui.graphics.Color) = listOf(film.compositeOver(page),
            dev.lelonio.square.ui.theme.LiquidLook.Pane.over(page, dark, preference)).all { pane ->
            dev.lelonio.square.ui.Oklch.contrast(ink.copy(alpha = dev.lelonio.square.ui.theme.QuietInk).compositeOver(pane), pane) >=
                dev.lelonio.square.ui.theme.ReadableContrast
        }
        val least = wordsShade(still, dark, ::reads)
        val asDark = dev.lelonio.square.ui.Oklch.luminance(still)
        wordsShade(alive, dark) { page ->
            val here = dev.lelonio.square.ui.Oklch.luminance(page)
            (if (dark) here <= asDark + 0.002f else here >= asDark - 0.002f) && reads(page)
        } to least
    }
    val spec = dev.antigravity.fluidengine.ui.fluid.FluidMotion.crossFade<Float>(dev.lelonio.square.ui.BACKDROP_FADE_MS)
    val alive = androidx.compose.animation.core.animateFloatAsState(wanted.first, spec, label = "words-shade")
    val still = androidx.compose.animation.core.animateFloatAsState(wanted.second, spec, label = "words-shade-still")
    ShadedGround(
        colour = if (dark) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White,
        amount = { alive.value + (still.value - alive.value) * covered() },
        content = content,
    )
}

/** The worst there can be behind a pane half way down the live page of a cover: its loudest patch with a lamp on it. */
internal fun livePage(
    tone: dev.lelonio.square.ui.theme.PictureTone,
    lamps: List<androidx.compose.ui.graphics.Color>,
    dark: Boolean,
    amoled: Boolean,
): androidx.compose.ui.graphics.Color {
    val page = dev.lelonio.square.ui.theme.coverPages(tone, dark, amoled, floor = 0f)[if (dark) 3 else 2]
    val all = listOf(page) + lamps.map { androidx.compose.ui.graphics.lerp(page, it, LampsMost) }
    return if (dark) all.maxBy(dev.lelonio.square.ui.Oklch::luminance) else all.minBy(dev.lelonio.square.ui.Oklch::luminance)
}

/** The least shade over [page] that makes it one that [holds]. */
internal fun wordsShade(
    page: androidx.compose.ui.graphics.Color,
    dark: Boolean,
    holds: (androidx.compose.ui.graphics.Color) -> Boolean,
): Float {
    val veil = if (dark) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White
    return (0..40).map { it / 40f }.firstOrNull { holds(veil.copy(alpha = it).compositeOver(page.copy(alpha = 1f))) } ?: 1f
}

/** How much of the page the lamps can take between them where a pane is, with the round of them measured. */
private const val LampsMost = 0.6f

/**
 * A control of the player's, cut from the same glass as its buttons.
 *
 * The sibling of [PlayerPane], for the two round controls that stand beside the
 * words -- the karaoke dial and the translation toggle. They were the vendored
 * renderer's while the discs an inch away were the engine's, which is the same
 * mismatch and the same fix.
 *
 * The control family rather than the floating one: a button is a lens and its
 * film is almost nothing by design, which is what lets a label sit on it without
 * the control turning into a pill stuck onto the page.
 */
@Composable
fun Modifier.playerControlGlass(
    shape: androidx.compose.ui.graphics.Shape,
): Modifier {
    val canvas = dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop.current
        ?: dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop()
    return this.then(
        Modifier.glassSurface(
            state = canvas,
            tint = dev.lelonio.square.ui.components.controlTintHere(),
            shape = shape,
            role = dev.antigravity.fluidengine.ui.fluid.GlassRole.Interactive,
        ),
    )
}
