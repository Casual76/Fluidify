package dev.lelonio.square.ui.theme

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The dominant colour of an artwork URL, for seeding the theme.
 *
 * Results are memoised per URL: the same cover is asked for by the mini player,
 * the full player and the theme at once, and decoding a bitmap three times per
 * track change is wasteful.
 */
@Composable
fun rememberArtworkColor(artworkUrl: String?): State<Color?> =
    rememberArtworkPart(artworkUrl) { it?.seed }

/**
 * A handful of colours from an artwork, for something that has to move.
 *
 * [rememberArtworkColor] answers with one colour because a theme needs one.
 * An animation needs several or it has nothing to travel between, and they
 * have to come from the same picture or the movement stops being the cover's.
 * Like the theme, keep the previous palette while reading its replacement.
 */
@Composable
fun rememberArtworkPalette(artworkUrl: String?): State<List<Color>> =
    rememberArtworkPart(artworkUrl) { it?.swatches.orEmpty() }

/**
 * How bright and how dark an artwork gets, for whatever has to keep letters readable over it.
 *
 * Off the same small bitmap as the colours, in the same read. See [PictureTone].
 */
@Composable
internal fun rememberArtworkTone(artworkUrl: String?): State<PictureTone?> =
    rememberArtworkPart(artworkUrl) { it?.tone }

private data class ArtworkColors(val seed: Color?, val swatches: List<Color>, val tone: PictureTone?)

private val cached = object : LinkedHashMap<String, ArtworkColors>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: Map.Entry<String, ArtworkColors>?) = size > 64
}

// Main-thread bookkeeping only. Share even the first read, before there is
// a cache hit. The composables own the work: the last one leaving cancels it.
private class CoverRead {
    val lock = Mutex()
    var readers = 0
    var result: ArtworkColors? = null
    var finished = false
}
private val pending = mutableMapOf<String, CoverRead>()

@Composable
private fun <T> rememberArtworkPart(artworkUrl: String?, part: (ArtworkColors?) -> T): State<T> {
    val context = LocalContext.current
    val state = remember(artworkUrl == null) {
        mutableStateOf(part(artworkUrl?.let(cached::get)))
    }

    LaunchedEffect(artworkUrl) {
        if (artworkUrl == null) return@LaunchedEffect
        cached[artworkUrl]?.let {
            state.value = part(it)
            return@LaunchedEffect
        }
        val read = pending.getOrPut(artworkUrl) { CoverRead() }
        read.readers++
        try {
            state.value = part(read.lock.withLock {
                if (!read.finished) {
                    // Cancellation leaves the lock available for a surviving
                    // reader. A failed cover can be retried on a later visit.
                    read.result = extractColors(context, artworkUrl)
                    read.result?.let { cached[artworkUrl] = it }
                    read.finished = true
                }
                read.result
            })
        } finally {
            if (--read.readers == 0) pending.remove(artworkUrl)
        }
    }
    return state
}

private suspend fun extractColors(context: Context, url: String): ArtworkColors? =
    withContext(Dispatchers.IO) {
        try {
            val request = ImageRequest.Builder(context)
                .data(url)
                .size(96)
                .allowHardware(false)
                .build()

            val bitmap = (context.imageLoader.execute(request) as? SuccessResult)
                ?.drawable
                ?.let { (it as? android.graphics.drawable.BitmapDrawable)?.bitmap }
                ?: return@withContext null

            val palette = Palette.from(bitmap).clearFilters().generate()
            // In this order on purpose: the vivid ones lead, the muted ones fill
            // in behind them, and a cover that is all one colour still answers
            // with something rather than nothing.
            val swatches = listOfNotNull(
                palette.vibrantSwatch,
                palette.lightVibrantSwatch,
                palette.darkVibrantSwatch,
                palette.mutedSwatch,
                palette.darkMutedSwatch,
                palette.dominantSwatch,
            )
                .map { Color(it.rgb) }
                .distinct()
                .take(4)
            val rgb = palette.vibrantSwatch?.rgb
                ?: palette.lightVibrantSwatch?.rgb
                ?: palette.mutedSwatch?.rgb
                ?: palette.dominantSwatch?.rgb
            if (swatches.isEmpty()) null
            else ArtworkColors(rgb?.let { Color(it) }, swatches, pictureToneOf(bitmap))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
