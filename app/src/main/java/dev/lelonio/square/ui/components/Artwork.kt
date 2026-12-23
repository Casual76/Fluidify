package dev.lelonio.square.ui.components

import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.fill.ArrowCircleDown
import com.adamglin.phosphoricons.regular.FolderSimple
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import com.adamglin.phosphoricons.regular.MusicNotes
import com.adamglin.phosphoricons.regular.User
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Scale
import dev.lelonio.square.data.CatalogPlaylist
import kotlin.math.roundToInt

/**
 * Square artwork, falling back to a generated cover.
 *
 * The fallback is derived from the title rather than one grey placeholder: a
 * wall of identical squares makes a list unreadable, while a stable per-title
 * colour gives each row something to recognise.
 */
@Composable
fun Artwork(
    url: String?,
    title: String,
    modifier: Modifier = Modifier,
    corner: Dp = 10.dp,
    /**
     * Decode size. Covers arrive at up to 640px; decoding one of those into a
     * 48dp row costs both memory and time on the scrolling frame, and a hundred
     * rows of it is what makes a list stutter.
     */
    decodeSize: Dp = 0.dp,
    profile: Boolean = false,
) {
    val shape = coverShape(corner)
    val context = LocalContext.current
    val density = LocalDensity.current

    Box(modifier.clip(shape), contentAlignment = Alignment.Center) {
        if (url == dev.lelonio.square.data.LocalLibrary.COVER) {
            LocalFilesCover()
        } else if (url == DOWNLOADS_COVER) {
            DownloadsCover()
        } else if (url != null) {
            // A cover addressed by its file on the phone is asked for again whenever the covers on
            // the disk change: one that was missing (a download still on its way, a file being
            // put back under its name) shows up as soon as it is there.
            val revision by dev.lelonio.square.download.DownloadExtras.artRevision.collectAsState()
            val fileRevision = if (url.startsWith("file:")) revision else 0
            val request = remember(url, decodeSize, fileRevision) {
                ImageRequest.Builder(context)
                    // The copy kept beside a download, when there is one. Not a
                    // fallback but a preference: the URL names the image, so the
                    // bytes cannot have changed, and reading them off the phone
                    // is right whether or not there is a connection.
                    .data(
                        dev.lelonio.square.download.DownloadExtras.fileOf(url, "art") ?: url,
                    )
                    .scale(Scale.FILL)
                    .apply {
                        if (decodeSize > 0.dp) {
                            val px = with(density) { decodeSize.toPx() }.roundToInt()
                            size(px, px)
                        }
                    }
                    // No crossfade: it animates every row that scrolls into view,
                    // which is exactly when frames are scarcest.
                    .crossfade(false)
                    .build()
            }

            // Keep a cover while loading and if the stored URL is unavailable (including
            // offline history). A failed image must not leave an empty square in the recap.
            var coverLoaded by remember(request) { mutableStateOf(false) }
            if (!coverLoaded) GeneratedCover(title, profile)
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onLoading = { coverLoaded = false },
                onSuccess = { coverLoaded = true },
                onError = { coverLoaded = false },
            )
        } else {
            GeneratedCover(title, profile)
        }
    }
}

/**
 * A playlist's cover, computed when it has none of its own.
 *
 * The order of preference: the artwork the service gave it; a 2×2 mosaic of
 * its own tracks' covers, the way every shelf of playlists learns to be told
 * apart; a single track's cover full-bleed when there are fewer than four to
 * tile with; and the music symbol only when there is nothing at all to build
 * from. The tracks come from the same snapshot that fills the playlist page,
 * so a list that has been opened once has its mosaic for free.
 */
@Composable
fun PlaylistCover(
    playlist: CatalogPlaylist,
    modifier: Modifier = Modifier,
    corner: Dp = 10.dp,
    decodeSize: Dp = 0.dp,
) {
    val url = playlist.artworkUrl
    if (url != null) {
        Artwork(url, playlist.name, modifier, corner, decodeSize)
        return
    }

    val context = LocalContext.current
    val cache = remember(context) {
        (context.applicationContext as dev.lelonio.square.SquareApplication).contextCache
    }
    // Null while the snapshot is being read, so the symbol never flashes up
    // for a playlist that is about to show its mosaic.
    val arts by produceState<List<String>?>(initialValue = null, playlist.uri) {
        value = cache.read(playlist.uri)?.tracks
            ?.mapNotNull { it.artworkUrl }
            ?.distinct()
            ?.take(4)
            .orEmpty()
    }

    val shape = coverShape(corner)
    Box(modifier.clip(shape), contentAlignment = Alignment.Center) {
        val list = arts
        when {
            list == null -> Unit
            list.size >= 4 -> Mosaic(list, decodeSize)
            list.isNotEmpty() ->
                Artwork(list.first(), playlist.name, Modifier.fillMaxSize(), 0.dp, decodeSize)
            else -> GeneratedCover(playlist.name)
        }
    }
}

/**
 * The corner of a picture that is a circle: an artist, a face.
 *
 * Never half of its side written in dp: at some densities (420, the S25's, and 340, the Tab S9's) that falls a hair
 * short of half the pixels, and the engine's corner, which tightens every radius that is not a semicircle, drew the
 * face as a square with soft corners (P3).
 */
internal val Round = Dp.Infinity

@Composable
private fun coverShape(corner: Dp): Shape = if (corner == Round) CircleShape else remember(corner) { ContinuousCornerShape(corner) }

/** Four covers as one, seam to seam — the tiles are the artwork. */
@Composable
private fun Mosaic(urls: List<String>, decodeSize: Dp) {
    val cell = if (decodeSize > 0.dp) decodeSize / 2 else 0.dp
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.weight(1f).fillMaxWidth()) {
            MosaicCell(urls[0], cell, Modifier.weight(1f))
            MosaicCell(urls[1], cell, Modifier.weight(1f))
        }
        Row(Modifier.weight(1f).fillMaxWidth()) {
            MosaicCell(urls[2], cell, Modifier.weight(1f))
            MosaicCell(urls[3], cell, Modifier.weight(1f))
        }
    }
}

@Composable
private fun MosaicCell(url: String, decodeSize: Dp, modifier: Modifier) =
    // A cover like any other: from the phone when it is there, and drawn until it has arrived. On its own request the
    // four of them were holes without a connection, though the songs had been downloaded with their covers (G1-31).
    Artwork(url = url, title = url, modifier = modifier.fillMaxSize(), corner = 0.dp, decodeSize = decodeSize)

/**
 * The tile for the phone's own music.
 *
 * Drawn rather than shipped as a picture: this is the one shelf in the library
 * with no artwork behind it, and it is asked for at every size from a row's
 * thumbnail to the top of a page, where a bitmap would either be soft or be
 * three bitmaps. A folder because that is what it is.
 */
@Composable
private fun LocalFilesCover() {
    Box(
        Modifier
            .fillMaxSize()
            .background(LocalFilesTile),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            PhosphorIcons.Regular.FolderSimple,
            contentDescription = null,
            tint = tileInk(),
            modifier = Modifier.fillMaxSize(0.44f),
        )
    }
}

/** The tile's ground, deep enough to sit in a grid of covers. */
private val LocalFilesTile = Color(0xFF2B2144)

/**
 * What the shelf of songs downloaded on their own is drawn with.
 *
 * A sentinel rather than a picture, like the local files tile beside it: there
 * is no cover for a shelf this phone invented, and a generated initial would
 * put a letter where every neighbour has album art.
 */
const val DOWNLOADS_COVER = "square:downloads-cover"

@Composable
private fun DownloadsCover() {
    Box(
        Modifier
            .fillMaxSize()
            .background(LocalFilesTile),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            PhosphorIcons.Fill.ArrowCircleDown,
            contentDescription = null,
            tint = tileInk(),
            modifier = Modifier.fillMaxSize(0.44f),
        )
    }
}

/**
 * The app's accent rather than a colour of its own: these two are the covers the app draws for itself, so they wear the
 * app's colour. As it reads on their ground, which is dark on both sides: by day the accent is a deep one, made for
 * paper, and here it was a purple sign on a purple tile (G1-15).
 */
@Composable
private fun tileInk(): Color {
    val accent = androidx.compose.material3.MaterialTheme.colorScheme.primary
    return remember(accent) { dev.lelonio.square.ui.theme.readableColor(accent, listOf(LocalFilesTile)) }
}

@Composable
private fun GeneratedCover(title: String, profile: Boolean = false) {
    val seed = remember(title) { title.hashCode() and Int.MAX_VALUE }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            // Four fixed diagonals rather than a free angle: a gradient that can
            // land at any rotation makes a grid of these look accidental.
            val direction = seed % 4
            val start = when (direction) {
                0 -> Offset(0f, 0f)
                1 -> Offset(size.width, 0f)
                2 -> Offset(0f, size.height)
                else -> Offset(size.width, size.height)
            }
            val end = Offset(size.width - start.x, size.height - start.y)

            // Narrow range: these have to sit together in a row without one
            // looking like a hole and the next like a light box.
            val lightness = 0.16f + (seed / 4 % 5) * 0.035f

            drawRect(
                Brush.linearGradient(
                    listOf(
                        Color.hsl(220f, 0.06f, lightness + 0.07f),
                        Color.hsl(230f, 0.08f, lightness),
                    ),
                    start = start,
                    end = end,
                ),
            )

            // A single diffuse highlight, placed off centre so the square does
            // not read as flat fill.
            drawRect(
                Brush.radialGradient(
                    listOf(Color.White.copy(alpha = 0.10f), Color.Transparent),
                    center = Offset(
                        size.width * (0.25f + (seed / 20 % 4) * 0.17f),
                        size.height * 0.22f,
                    ),
                    radius = size.minDimension * 0.85f,
                ),
            )
        }

        // A corner radius says nothing about the space available. An "I" on a
        // large tile looked like a broken image, and a 23 dp radius generated
        // a 60 dp letter inside the 46 dp account avatar.
        Icon(
            imageVector = if (profile) PhosphorIcons.Regular.User else PhosphorIcons.Regular.MusicNotes,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.78f),
            modifier = Modifier.fillMaxSize(if (profile) 0.54f else 0.40f),
        )
    }
}
