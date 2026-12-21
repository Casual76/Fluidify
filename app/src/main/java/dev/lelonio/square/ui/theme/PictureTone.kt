package dev.lelonio.square.ui.theme

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import dev.lelonio.square.ui.Oklch

/**
 * The two ends of a picture: its darkest and its brightest patch, as wide as a quarter of it.
 *
 * One measure for the two things that have to know what a picture does to the letters over it: the
 * veil of the page ([veilFloor], G2-18) and the film of the glass that stands on a photograph
 * ([dev.lelonio.square.ui.components.controlTintOnPhoto], FY-67). Patches and not pixels, because
 * neither of the two ever has a sharp pixel behind it: the page is blurred, and so is the glass.
 */
@Immutable
data class PictureTone(val darkest: Color, val lightest: Color) {
    /** The same picture with [veil] over it. */
    fun under(veil: Color): PictureTone =
        PictureTone(veil.compositeOver(darkest), veil.compositeOver(lightest))

    /** Both ends of the two: a film is as bright as its brightest moment. */
    fun and(other: PictureTone): PictureTone = PictureTone(
        darkest = if (Oklch.luminance(other.darkest) < Oklch.luminance(darkest)) other.darkest else darkest,
        lightest = if (Oklch.luminance(other.lightest) > Oklch.luminance(lightest)) other.lightest else lightest,
    )

    /** The patch that fights an ink of this [dark] side the most: the brightest one under light ink. */
    fun worst(dark: Boolean): Color = if (dark) lightest else darkest
}

/**
 * The picture right behind the glass here, as it is under whatever veil lies on it: a Canvas, a sleeve at
 * full strength. Null where there is none, which is nearly everywhere: the app's page is a wash and not a
 * picture. Read by the films of the glass on a photograph (FY-67), and by nothing else.
 */
internal val LocalPictureBehind = androidx.compose.runtime.compositionLocalOf<PictureTone?> { null }

/** How many patches a side. */
private const val ToneGrid = 4

/** Reads [PictureTone] off a picture that is already in memory. Never decodes anything of its own. */
internal fun pictureToneOf(bitmap: Bitmap): PictureTone {
    val width = bitmap.width
    val height = bitmap.height
    if (width <= 0 || height <= 0) return PictureTone(Color.Black, Color.Black)
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    var darkest = Color.Unspecified
    var lightest = Color.Unspecified
    var least = Float.MAX_VALUE
    var most = -1f
    for (row in 0 until ToneGrid) for (column in 0 until ToneGrid) {
        val left = column * width / ToneGrid
        val right = maxOf((column + 1) * width / ToneGrid, left + 1).coerceAtMost(width)
        val top = row * height / ToneGrid
        val bottom = maxOf((row + 1) * height / ToneGrid, top + 1).coerceAtMost(height)
        var red = 0L
        var green = 0L
        var blue = 0L
        var count = 0
        for (y in top until bottom) for (x in left until right) {
            val pixel = pixels[y * width + x]
            red += (pixel shr 16) and 0xFF
            green += (pixel shr 8) and 0xFF
            blue += pixel and 0xFF
            count++
        }
        if (count == 0) continue
        val patch = Color((red / count).toInt(), (green / count).toInt(), (blue / count).toInt())
        val luminance = Oklch.luminance(patch)
        if (luminance < least) { least = luminance; darkest = patch }
        if (luminance > most) { most = luminance; lightest = patch }
    }
    return PictureTone(darkest, lightest)
}

/** How much of the ink the page's quiet words are written with: `onSurfaceVariant`, [InkDim]. */
internal const val QuietInk = 0.66f

/** The quiet ink of a side reads on [ground]. */
private fun quietInkReads(light: Boolean, ground: Color): Boolean =
    Oklch.contrast((if (light) LightInk else DarkInk).copy(alpha = QuietInk).compositeOver(ground), ground) >= 4.5f

/**
 * [colour] as a light may be under the page's quiet words: itself when they read on it, else as near to it as
 * they do. For what is painted on the page *over* the veil, in the colours of the cover: a white sleeve's own
 * light, drifting over the page the veil had just made dark enough, brought it back to a mid grey.
 */
internal fun quietLight(light: Boolean, colour: Color): Color {
    val solid = colour.copy(alpha = 1f)
    val veil = if (light) Color.White else Color.Black
    return veil.copy(alpha = veilFloor(light, PictureTone(solid, solid))).compositeOver(solid)
}

/**
 * The least veil under which the page's quiet words are read on the loudest patch of this cover.
 *
 * The app's own veil is right for most covers and is all this ever answers for them: zero, "nothing to
 * add". A white or a cream sleeve on the dark side is the case it was not built for: under a veil of
 * forty-five per cent the top of the page is a mid grey, where the title of the page read at 3.4:1 and
 * the second lines at 2.4 (G2-18). There, and by as much as it takes, the veil is made denser; and the
 * same the other way round for a black sleeve on paper.
 */
internal fun veilFloor(light: Boolean, tone: PictureTone?): Float {
    val patch = tone?.worst(dark = !light) ?: return 0f
    val veil = if (light) Color.White else Color.Black
    if (quietInkReads(light, patch)) return 0f
    var low = 0f
    var high = 1f
    repeat(10) {
        val middle = (low + high) / 2f
        if (quietInkReads(light, veil.copy(alpha = middle).compositeOver(patch))) high = middle else low = middle
    }
    return high
}
