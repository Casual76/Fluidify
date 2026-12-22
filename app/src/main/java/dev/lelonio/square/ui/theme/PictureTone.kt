package dev.lelonio.square.ui.theme

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import dev.lelonio.square.ui.Oklch

/**
 * The two ends of a picture: its darkest and its brightest patch, once it is blurred as the page blurs it.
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

/**
 * How far the page's own blur reaches, as a share of the picture: `BackdropBlur`, fourteen points of the hundred and
 * twenty-eight a cover is read at. The glass over a photograph blurs less, and is never told less than there is.
 */
private const val WashReach = 14f / 128f
private const val WashPasses = 2

/** How big a picture has to be read to be measured: past this there is nothing more to see once it is blurred. */
private const val ToneSide = 48

/**
 * Reads [PictureTone] off a picture that is already in memory. Never decodes anything of its own.
 *
 * Blurred as the page blurs it, and then the two ends of that. It was the averages of a grid of sixteen, and a mark
 * in the middle of a white sleeve fell on the corners of four of them, a frame round a photograph was a sixth of
 * each: the measure said neither was there, and the words on that very spot were chosen for another page (A-1).
 */
internal fun pictureToneOf(bitmap: Bitmap): PictureTone {
    if (bitmap.width <= 0 || bitmap.height <= 0) return PictureTone(Color.Black, Color.Black)
    val small = if (maxOf(bitmap.width, bitmap.height) <= ToneSide) bitmap
        else Bitmap.createScaledBitmap(bitmap, ToneSide, ToneSide, true)
    val width = small.width
    val height = small.height
    val pixels = IntArray(width * height)
    small.getPixels(pixels, 0, width, 0, 0, width, height)
    if (small !== bitmap) small.recycle()
    dev.lelonio.square.ui.components.BlurTransformation.blur(pixels, width, height,
        radius = kotlin.math.round(maxOf(width, height) * WashReach).toInt().coerceAtLeast(1), passes = WashPasses)
    val colours = pixels.map { Color(it).copy(alpha = 1f) }
    return PictureTone(colours.minBy(Oklch::luminance), colours.maxBy(Oklch::luminance))
}

/** How much of the ink the page's quiet words are written with: `onSurfaceVariant`, [InkDim]. */
internal const val QuietInk = 0.66f

/**
 * How well the page's quiet words read over the loudest cover there is, and so how dark a white sleeve's page is by
 * night and how light a black one's by day. **The one number to change for a page nearer to its cover**, at the cost
 * of those words: at 4.6 a white sleeve is a page of #4d4d4d, at 3.4 one of #656565. Alessio's to choose, on
 * `scelte-alessio/pagina-bianca.png` (LETTORE-21-12.md).
 */
private const val PageWordsContrast = ReadableContrast

/** The quiet ink of a side reads on [ground]; by the hair a rounding and a small letter's soft edge take. */
private fun quietInkReads(light: Boolean, ground: Color): Boolean =
    Oklch.contrast((if (light) LightInk else DarkInk).copy(alpha = QuietInk).compositeOver(ground), ground) >= PageWordsContrast

/**
 * How much darker a clip this bright has to be for a word written straight on it, at the most [most]; nothing for a
 * clip that already lets one be read. [tone] is the clip under its own veil.
 */
internal fun clipDim(tone: PictureTone?, most: Float): Float {
    if (tone == null || most <= 0f) return 0f
    return (0..20).map { most * it / 20f }.firstOrNull { shade ->
        Oklch.contrast(DarkInk, Color.Black.copy(alpha = shade).compositeOver(tone.lightest)) >= 4.5f
    } ?: most
}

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
 * What the aura paints in [colour], over a page made of these [pages] ([coverPages]).
 *
 * The cover's own light where it can be told from the page, which is [quietLight]. And where it cannot, the
 * other way: a shadow by night, a light by day. A sleeve all of one colour makes a page and a light that are the
 * same colour once both have been taken to where the small words read, and what moved behind the player was not
 * there any more (A-5). Away from the words there is all the room there is: a darker patch under white letters
 * only makes them easier to read, and so does a lighter one under dark letters.
 *
 * Unless the page is at that end already, white by day or black by night: then a little towards the words, no
 * more than it takes to be seen, and never past where they read.
 */
internal fun auraLight(light: Boolean, colour: Color, pages: List<Color>): Color {
    val lamp = quietLight(light, colour)
    fun seen(it: Color) = pages.isEmpty() || pages.any { page -> Oklch.distance(it, page) >= AuraSeen }
    if (seen(lamp)) return lamp
    val own = Oklch.of(lamp)
    val away = own.copy(l = if (light) own.l + (1f - own.l) * 0.9f else own.l * 0.35f).toSrgbInGamut()
    if (seen(away)) return away
    return quietLight(light, own.copy(l = own.l + if (light) -AuraStep else AuraStep).toSrgbInGamut())
}

/**
 * How far a lamp has to be from the page to be seen moving on it, at the half strength it is painted at. OKLab.
 *
 * **The one number to change for an aura that stays still** behind a sleeve all of one colour, as it did: zero.
 * Alessio's to choose, on `scelte-alessio/aura.png` (LETTORE-21-12.md).
 */
internal const val AuraSeen = 0.10f
private const val AuraStep = 0.16f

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
