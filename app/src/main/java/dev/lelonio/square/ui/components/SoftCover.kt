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
 * What is written on a cover: the ink that is read on it, and the film between the two.
 *
 * The ink first (Alessio, 23/12): dark letters on a light cover and light ones on the rest, and the cover stays what it
 * is. The veil that made white letters readable on every cover turned a white one grey. The film is for the few covers
 * in the very middle, where neither ink reaches 4.5 alone, and it stops at [MostFilm], before it is seen.
 */
@Immutable
internal data class CoverWords(val ink: Color, val film: Color) {
    companion object {
        /** Over the dark ground the app draws until a cover is there, and where there is none. */
        val Waiting = CoverWords(DarkInk, Color.Transparent)

        /** Over [patch], the darkest and the lightest there is behind the words. The light ink where the two are even. */
        fun over(patch: PictureTone): CoverWords {
            val dark = Oklch.contrast(LightInk, patch.darkest) > Oklch.contrast(DarkInk, patch.lightest)
            val ink = if (dark) LightInk else DarkInk
            val film = if (dark) Color.White else Color.Black
            val worst = patch.worst(dark = !dark)
            val share = (0..MostFilm).firstOrNull { percent ->
                Oklch.contrast(ink, film.copy(alpha = percent / 100f).compositeOver(worst)) >= ReadableContrast
            } ?: MostFilm
            return CoverWords(ink, film.copy(alpha = share / 100f))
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
internal class SoftCover(val image: ImageBitmap, private val rows: List<PictureTone>) {
    /**
     * The words that stand between [top] and [bottom] of a [card] this cover fills, in its pixels.
     *
     * For that part of it alone: a sunset is light where the sky is and dark where the words are. As
     * `ContentScale.Crop` lays it, so on a wide card it is another part of the same cover.
     */
    fun wordsAt(card: IntSize, top: Float, bottom: Float): CoverWords {
        if (card.width <= 0 || card.height <= 0) return CoverWords.over(rows.reduce(PictureTone::and))
        val scale = maxOf(card.width / image.width.toFloat(), card.height / image.height.toFloat())
        val hidden = (image.height - card.height / scale) / 2f
        val first = (hidden + top / scale).toInt().coerceIn(0, rows.lastIndex)
        val last = (hidden + bottom / scale).toInt().coerceIn(first, rows.lastIndex)
        return CoverWords.over(rows.subList(first, last + 1).reduce(PictureTone::and))
    }
}

/** [bitmap], blurred already, with its rows measured. Not to the very sides: words stand in the middle of a card. */
internal fun softCoverOf(bitmap: Bitmap): SoftCover {
    val width = bitmap.width
    val height = bitmap.height
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    val side = width / 10
    val rows = List(height) { y ->
        val row = (side until width - side).map { x -> Color(pixels[y * width + x]).copy(alpha = 1f) }
        PictureTone(row.minBy(Oklch::luminance), row.maxBy(Oklch::luminance))
    }
    return SoftCover(bitmap.asImageBitmap(), rows)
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
