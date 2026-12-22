package dev.lelonio.square.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import dev.lelonio.square.ui.Oklch

/**
 * What a colour chosen by a picture has to reach before anything is written in it: WCAG's 4.5:1 for
 * words, with a hair over it because the eight bits of a pixel round either way. The same number the
 * tab bar's chosen tab is built to (see [dev.lelonio.square.ui.TabSelectionAccent]).
 */
internal const val ReadableContrast = 4.6f

/**
 * And for what is seen and not read: a bar, an icon, a fill. WCAG's 3:1, with a wider hair: the shadow of the button or
 * the pane beside it takes a twentieth of a light page away, and the bar of the player was at 2.99.
 *
 * Two of the cover's colour and no more: the words want so much light on a dark page that a red ends up a pink,
 * and a bar or a heart has no need to. Which of the two a thing takes is said where it is drawn, see
 * [AccentShapes] and `actionAccent`.
 */
internal const val ShapeContrast = 3.2f

/**
 * What a word in the cover's colour is taken to. **The one number to change for words truer to their cover**, and
 * harder to read: at [ShapeContrast] they are of the colour of the bars, and a red is a red and not a pink. Chosen
 * by Alessio as it is, on `scelte-alessio/colore.png` (LETTORE-21-12.md). A hair wider than [ReadableContrast], since
 * the page is drawn from many pixels and this colour from two: at 4.6 a word on the lamps was read at 4.497.
 */
internal const val CoverWordContrast = 4.65f

/**
 * [preferred], taken only as far as it has to go to be read on every one of [grounds].
 *
 * The one rule for a colour that comes out of a cover (G1-13, G2-7). The accent used to be lightened or
 * darkened by a fixed step, once, and nobody looked at the result: over the 4096 colours a cover can
 * have, one in two came out under 4.5:1 on the light side and one in three on the dark one, and the
 * song playing was the least legible title of its own queue.
 *
 * The hue is the cover's and stays; what moves is the lightness (OKLab's, so that a yellow and a blue
 * asked for the same step take the same step), towards white on a dark ground and towards black on a
 * light one. A colour that already reads comes back untouched, and one that no lightness can save (a
 * ground in the very middle) comes back at the end of the road, which is the best there is.
 */
internal fun readableColor(
    preferred: Color,
    grounds: List<Color>,
    contrast: Float = ReadableContrast,
    /** How much of the colour itself lies under it as a disc, for what says that it is on with one. */
    disc: Float = 0f,
): Color {
    if (grounds.isEmpty()) return preferred
    fun weakest(ink: Color) = grounds.minOf { Oklch.contrast(ink, if (disc == 0f) it else ink.copy(alpha = disc).compositeOver(it)) }
    val start = preferred.copy(alpha = 1f)
    if (weakest(start) >= contrast) return start

    val base = Oklch.of(start)
    // Which way there is room to go: the side the grounds leave open.
    val up = grounds.minOf { Oklch.contrast(Color.White, it) } >=
        grounds.minOf { Oklch.contrast(Color.Black, it) }
    fun at(step: Float): Color {
        val lightness = if (up) base.l + (1f - base.l) * step else base.l * (1f - step)
        return base.copy(l = lightness).toSrgbInGamut()
    }
    if (weakest(at(1f)) < contrast) return if (up) Color.White else Color.Black
    var low = 0f
    var high = 1f
    repeat(14) {
        val middle = (low + high) / 2f
        if (weakest(at(middle)) >= contrast) high = middle else low = middle
    }
    return at(high)
}

/**
 * [preferred] as it has to be to read on [ground]. See [readableColor].
 *
 * It was Wrapped's own, and gave up on the colour at the first one that did not read: black or white. Now
 * the stories keep Spotify's hue as the rest of the app keeps the cover's.
 */
internal fun readableOn(ground: Color, preferred: Color): Color =
    readableColor(preferred.compositeOver(ground), listOf(ground.copy(alpha = 1f)))

/**
 * The page a cover really makes: its two ends, each under the three stops of the veil laid on it.
 *
 * The two ends and not the colour the accent was taken from (A-1): a white sleeve with a red mark on it has a
 * red accent and a white page, and a rule that imagined a red page chose a red nobody could read. All three
 * stops, because the veil is thinnest at the top, where the titles are.
 */
internal fun coverPages(
    tone: PictureTone,
    dark: Boolean,
    amoled: Boolean,
    /** The least of the veil: what the words ask for, and nothing in the player's page where it has none. */
    floor: Float = veilFloor(!dark, tone),
): List<Color> =
    dev.lelonio.square.ui.veilStops(!dark, amoled, floor).flatMap { (_, veil) ->
        listOf(veil.compositeOver(tone.darkest), veil.compositeOver(tone.lightest))
    }

/** What the accent of a cover is put on: its words on [words], and its bars, icons and fills on [shapes] too. */
@androidx.compose.runtime.Immutable
internal data class AccentGrounds(val words: List<Color>, val shapes: List<Color>)

/** The two accents of a cover, and what they were made for. See [ReadableContrast] and [ShapeContrast]. */
@androidx.compose.runtime.Immutable
internal data class CoverAccents(val word: Color, val shape: Color, val grounds: AccentGrounds)

/**
 * The accents of [seed] on a page that stands on a cover measured [tone], or on a page painted [ground].
 *
 * The words go on the page's floor, a group, a solid surface, the cover itself under the app's veil, and the
 * glass over it: a floating pane and a group of rows ([panes]). An icon goes on a button of glass as well (A-10),
 * and that film is the first of the panes with a fifth of the words' accent in it: so it comes second. It is
 * [controlAlpha] dense.
 *
 * True in the player as well, where the page is otherwise much more alive than this: wherever it has a word, a bar or
 * an icon it is this page and nothing moves over it, and the glass on the live part of it is given the difference
 * (N-3, [dev.lelonio.square.ui.player.WordShade]).
 */
internal fun coverAccents(
    seed: Color,
    tone: PictureTone,
    dark: Boolean,
    amoled: Boolean,
    panes: List<Color>,
    controlAlpha: Float,
    ground: Color? = null,
): CoverAccents {
    val pages = if (ground != null) listOf(ground.copy(alpha = 1f)) else coverPages(tone, dark, amoled)
    val floors = if (ground != null) emptyList()
        else listOf(schemeBackground(dark, amoled), groupFill(dark, amoled), solidSurface(dark, amoled))
    val words = floors + pages + panes.flatMap { pane -> pages.map(pane::compositeOver) }
    val word = readableColor(seed, words, CoverWordContrast)
    val control = androidx.compose.ui.graphics.lerp(panes.first().copy(alpha = 1f), word, 0.20f).copy(alpha = controlAlpha)
    val shapes = words + pages.map(control::compositeOver)
    return CoverAccents(word, readableColor(seed, shapes, ShapeContrast), AccentGrounds(words, shapes))
}

/**
 * How much of [ink] the quiet words of these [grounds] are written with: [QuietInk], and by night as much more as the
 * smallest of them ask for where the page or the glass on it is as light as it may get (N-12).
 *
 * A light letter on a dark ground loses more of itself at the edges than a dark one on paper: over the lightest covers
 * a colour that reads at 4.6 was drawn, in the smallest line there is, at 4.3. One ink for the whole of a page, and the
 * same on every page.
 */
internal fun quietInkOver(ink: Color, grounds: List<Color>, dark: Boolean): Float {
    val least = if (dark) SmallLightLetters else ReadableContrast
    fun reads(share: Float) = grounds.all { Oklch.contrast(ink.copy(alpha = share).compositeOver(it), it) >= least }
    return (0..20).map { QuietInk + (MostQuietInk - QuietInk) * it / 20f }.firstOrNull(::reads) ?: MostQuietInk
}

/** The quiet ink of a page that stands on a cover, for its loudest patch and for the rows of glass over that. */
internal fun quietInk(tone: PictureTone, dark: Boolean, amoled: Boolean, glass: Float): Color {
    val ink = if (dark) DarkInk else LightInk
    val page = coverPages(tone, dark, amoled)[if (dark) 1 else 0]
    return ink.copy(alpha = quietInkOver(ink, listOf(page, LiquidLook.Rows.over(page, dark, glass)), dark))
}

/** What the smallest light letters have to be written at to be drawn at 4.5. Measured on the settings' rows. */
private const val SmallLightLetters = 4.95f

/** Still a step below the title: the engine's own for a second line over a busy ground. */
private const val MostQuietInk = 0.85f
