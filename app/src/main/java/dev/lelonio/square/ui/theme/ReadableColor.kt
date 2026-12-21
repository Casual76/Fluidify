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
): Color {
    if (grounds.isEmpty()) return preferred
    fun weakest(ink: Color) = grounds.minOf { Oklch.contrast(ink, it) }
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
 * Everything the accent of a cover is written on, on a page that stands on that same cover: the page's
 * floor, a group, a solid surface, the cover itself under the app's veil, and a pane of glass over it.
 *
 * The veil is the middle one of [dev.lelonio.square.ui.veilStops], where the lists are.
 *
 * @param film the glass film the engine lays over the page ([GlassTint.overlay][dev.antigravity.fluidengine.ui.fluid.GlassTint]).
 */
internal fun accentGrounds(cover: Color, dark: Boolean, amoled: Boolean, film: Color? = null): List<Color> {
    val tone = PictureTone(cover, cover)
    val veil = dev.lelonio.square.ui.veilStops(!dark, amoled, veilFloor(!dark, tone))[1].second
    val page = veil.compositeOver(cover.copy(alpha = 1f))
    return listOfNotNull(
        schemeBackground(dark, amoled),
        groupFill(dark, amoled),
        solidSurface(dark, amoled),
        page,
        film?.compositeOver(page),
    )
}
