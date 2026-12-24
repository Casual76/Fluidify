// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import dev.lelonio.square.ui.Oklch
import dev.lelonio.square.ui.theme.DarkInk
import dev.lelonio.square.ui.theme.LightInk
import dev.lelonio.square.ui.theme.PictureTone
import dev.lelonio.square.ui.theme.ReadableContrast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What is written on a cover: the ink that is read on it, and what is laid on the cover for that, which for nearly
 * every one of them is nothing.
 *
 * The ink first (Alessio, 23/12): dark letters on a light cover and light ones on the rest, and the cover stays what it
 * is. The veil that made white letters readable on every cover turned a white one grey. Where neither ink reaches 4.5
 * alone there are two aids, and neither is seen:
 *
 * - [film], black or white, for a cover in the very middle. It stops at [MostFilm], before it is one;
 * - and past that [calm], the cover's own mean colour: a chessboard, or a white moon on a black sky right behind the
 *   name, has no ink that is read on both. Its colours go towards each other, as if it were further out of focus, and
 *   the card is as light as it was.
 */
@Immutable
internal data class CoverWords(val ink: Color, val film: Color, val calm: Color = Color.Transparent) {
    /** A patch of the cover as it is behind the words. */
    fun ground(patch: Color): Color = film.compositeOver(calm.compositeOver(patch))

    companion object {
        /** Over the dark ground the app draws until a cover is there, and where there is none. */
        val Waiting = CoverWords(DarkInk, Color.Transparent)

        /**
         * Over [patch], the darkest and the lightest there is behind the words, of a cover whose [mean] is that. The
         * light ink where the two are even.
         */
        fun over(patch: PictureTone, mean: Color = patch.darkest): CoverWords {
            var last = CoverWords(DarkInk, Color.Transparent)
            for (share in 0..100 step 2) {
                val calm = mean.copy(alpha = share / 100f)
                val here = PictureTone(calm.compositeOver(patch.darkest), calm.compositeOver(patch.lightest))
                val dark = Oklch.contrast(LightInk, here.darkest) > Oklch.contrast(DarkInk, here.lightest)
                val ink = if (dark) LightInk else DarkInk
                val film = if (dark) Color.White else Color.Black
                val worst = here.worst(dark = !dark)
                val percent = (0..MostFilm).firstOrNull { percent ->
                    Oklch.contrast(ink, film.copy(alpha = percent / 100f).compositeOver(worst)) >= ReadableContrast
                }
                last = CoverWords(ink, film.copy(alpha = (percent ?: MostFilm) / 100f), if (share == 0) Color.Transparent else calm)
                if (percent != null) break
            }
            return last
        }
    }
}

/** In hundredths: at a quarter a yellow was a mustard. */
private const val MostFilm = 14

/**
 * A cover out of focus, and how light it is from its top to its bottom.
 *
 * One thing and not two, so that the words never have the ink of a cover that is not there yet, nor keep that of the
 * dark ground once it is. Made once for each cover: what a redraw or a scroll asks of it is [wordsAt], which looks at
 * numbers and never at the picture.
 */
@Immutable
internal class SoftCover(
    val image: ImageBitmap,
    private val rows: List<PictureTone>,
    /** The colour of all of it together. */
    private val mean: Color,
) {
    /**
     * The words that stand between [top] and [bottom] of a [card] this cover fills, in its pixels.
     *
     * For that part of it alone: a sunset is light where the sky is and dark where the words are. As
     * `ContentScale.Crop` lays it, so on a wide card it is another part of the same cover.
     */
    fun wordsAt(card: IntSize, top: Float, bottom: Float): CoverWords {
        if (card.width <= 0 || card.height <= 0) return CoverWords.over(rows.reduce(PictureTone::and), mean)
        val scale = maxOf(card.width / image.width.toFloat(), card.height / image.height.toFloat())
        val hidden = (image.height - card.height / scale) / 2f
        val first = (hidden + top / scale).toInt().coerceIn(0, rows.lastIndex)
        val last = (hidden + bottom / scale).toInt().coerceIn(first, rows.lastIndex)
        return CoverWords.over(rows.subList(first, last + 1).reduce(PictureTone::and), mean)
    }
}

/** [bitmap], blurred already, with its rows measured. Not to the very sides: words stand 20 dp in, in a card of 320 and more. */
internal fun softCoverOf(bitmap: Bitmap): SoftCover {
    val width = bitmap.width
    val height = bitmap.height
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    val side = width / 20
    val rows = List(height) { y ->
        val row = (side until width - side).map { x -> Color(pixels[y * width + x]).copy(alpha = 1f) }
        PictureTone(row.minBy(Oklch::luminance), row.maxBy(Oklch::luminance))
    }
    fun mean(channel: (Int) -> Int) = (pixels.sumOf { channel(it).toLong() } / pixels.size).toInt()
    return SoftCover(bitmap.asImageBitmap(), rows,
        Color(mean(android.graphics.Color::red), mean(android.graphics.Color::green), mean(android.graphics.Color::blue)))
}

/** Read and written on the main thread only. A card that comes back into sight has its cover, and its ink, at once. */
private val softened = object : LinkedHashMap<String, SoftCover>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: Map.Entry<String, SoftCover>?) = size > 32
}

/**
 * The cover at [url] out of focus, for something to stand on. Null until it is there, and for one that does not come:
 * that is asked for again the next time it is on the page.
 */
@Composable
internal fun rememberSoftCover(url: String?): State<SoftCover?> {
    val context = LocalContext.current
    // A new one with every address: the last cover, and the ink chosen for it, are not lent to the next.
    val cover = remember(url) { mutableStateOf(url?.let(softened::get)) }
    LaunchedEffect(url) {
        if (url == null || cover.value != null) return@LaunchedEffect
        cover.value = soften(context, url)?.also { softened[url] = it }
    }
    return cover
}

private suspend fun soften(context: Context, url: String): SoftCover? = withContext(Dispatchers.IO) {
    val request = ImageRequest.Builder(context)
        // The copy kept beside a download, when there is one: see [Artwork].
        .data(dev.lelonio.square.download.DownloadExtras.fileOf(url, "art") ?: url)
        .size(CoverBlurSide)
        .scale(Scale.FILL)
        // While it is read, and not `Modifier.blur`: that one is redone as the card moves, draws past the corners of
        // the card, and does nothing at all below Android 12.
        .transformations(CoverBlur)
        .allowHardware(false)
        .build()
    ((context.imageLoader.execute(request) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap?.let(::softCoverOf)
}
