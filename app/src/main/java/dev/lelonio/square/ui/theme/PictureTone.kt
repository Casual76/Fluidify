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
data class PictureTone(
    val darkest: Color,
    val lightest: Color,
    /** And the lightest patch of each sixteenth of its height, from the top; none where nobody looked that closely. */
    val rows: List<Color> = emptyList(),
) {
    /** The same picture with [veil] over it. */
    fun under(veil: Color): PictureTone =
        PictureTone(veil.compositeOver(darkest), veil.compositeOver(lightest), rows.map(veil::compositeOver))

    /** The lightest there is in the [part] of its rows that something stands on. */
    fun lightestIn(part: IntRange): Color =
        rows.filterIndexed { row, _ -> row in part }.maxByOrNull(Oklch::luminance) ?: lightest

    /** Both ends of the two: a film is as bright as its brightest moment. */
    fun and(other: PictureTone): PictureTone = PictureTone(
        darkest = if (Oklch.luminance(other.darkest) < Oklch.luminance(darkest)) other.darkest else darkest,
        lightest = if (Oklch.luminance(other.lightest) > Oklch.luminance(lightest)) other.lightest else lightest,
        rows = if (rows.size != other.rows.size) emptyList()
            else rows.zip(other.rows) { one, two -> if (Oklch.luminance(two) > Oklch.luminance(one)) two else one },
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

/** How many [PictureTone.rows] a picture is read in. */
internal const val ToneRows = 16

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
    return PictureTone(colours.minBy(Oklch::luminance), colours.maxBy(Oklch::luminance), List(ToneRows) { row ->
        val from = row * height / ToneRows
        val to = maxOf((row + 1) * height / ToneRows, from + 1)
        colours.subList((from * width).coerceAtMost(colours.size - width), (to * width).coerceAtMost(colours.size)).maxBy(Oklch::luminance)
    })
}

/** How much of the ink the page's quiet words are written with: `onSurfaceVariant`, [InkDim]. */
internal const val QuietInk = 0.66f

/**
 * How well the page's quiet words read over the loudest cover there is, and so how dark a white sleeve's page is by
 * night and how light a black one's by day. **The one number to change for a page nearer to its cover**, at the cost
 * of those words: at 4.6 a white sleeve is a page of #4d4d4d, at 3.4 one of #656565. Chosen as it is, on
 * `scelte-alessio/pagina-bianca.png` (LETTORE-21-12.md).
 */
private const val PageWordsContrast = ReadableContrast

/** The ink of a side, [much] of it, reads on [ground]; by the hair a rounding and a small letter's soft edge take. */
private fun inkReads(light: Boolean, ground: Color, much: Float): Boolean =
    Oklch.contrast((if (light) LightInk else DarkInk).copy(alpha = much).compositeOver(ground), ground) >= PageWordsContrast

/**
 * What the aura paints in [colour], over a page made of these colours ([coverPages]); [pages] are those of each side it
 * has to be seen on.
 *
 * The cover's own colour, as it is (Alessio's choice, C on `scelte-alessio/aura.png`): there are no lamps where there
 * are words, so nothing asks them to be quieter. Only where it cannot be told from the page is it moved, by no more
 * than it takes to be seen: a black sleeve makes a black page by night, and a white one a white page by day (A-5).
 */
internal fun auraLight(light: Boolean, colour: Color, pages: List<List<Color>>): Color {
    if (pages.all { side -> side.any { page -> Oklch.distance(colour, page) >= AuraSeen } }) return colour
    val own = Oklch.of(colour)
    return own.copy(l = own.l + if (light) -AuraStep else AuraStep).toSrgbInGamut()
}

/** How far a lamp has to be from the page to be seen moving on it, at the half strength it is painted at. OKLab. */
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
 *
 * @param ink how much of the ink the words are written with, where they are not the quiet ones.
 */
internal fun veilFloor(light: Boolean, tone: PictureTone?, ink: Float = QuietInk): Float {
    val patch = tone?.worst(dark = !light) ?: return 0f
    val veil = if (light) Color.White else Color.Black
    if (inkReads(light, patch, ink)) return 0f
    var low = 0f
    var high = 1f
    repeat(10) {
        val middle = (low + high) / 2f
        if (inkReads(light, veil.copy(alpha = middle).compositeOver(patch), ink)) high = middle else low = middle
    }
    return high
}
