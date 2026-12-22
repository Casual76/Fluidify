package dev.lelonio.square.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.lelonio.square.ui.theme.ToneRows
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Where the player has words with nothing under them but its page: the row at the top, and from the bar with the times
 * down. The others stand on glass, and it is the glass that is made for them: see [WordsGround].
 *
 * Read off the layout and not written down. A tablet and a phone on its side have the bar on a slab of glass, and no
 * foot at all; with the controls hidden there is no row at the top. Written once a layout and read in the draw.
 */
@Stable
internal class WordPlaces {
    var top by mutableStateOf(Rect.Zero)
    var foot by mutableStateOf(Rect.Zero)
    private var window: LayoutCoordinates? = null
    private var size by mutableStateOf(IntSize.Zero)

    /** On what holds the picture and the words alike; placed before either of them. */
    fun window(): Modifier = Modifier.onPlaced { window = it; size = it.size }

    /**
     * Which rows of a picture lie under the words at the top, or under those from the bar down; see
     * [dev.lelonio.square.ui.theme.PictureTone.rows]. The picture is [aspect] as wide as it is high, and fills the
     * window: a clip is the shape of a phone, and on a tablet only the middle of it is there.
     */
    fun rowsUnder(foot: Boolean, aspect: Float): IntRange {
        if (size.width == 0 || size.height == 0) return 0 until ToneRows
        val from = if (foot) this.foot.top else top.top
        val to = if (foot) size.height.toFloat() else top.bottom
        val shown = (aspect * size.height / size.width).coerceIn(0.01f, 1f)
        fun row(y: Float) = ((1f - shown) / 2f + shown * y / size.height) * ToneRows
        return floor(row(from)).toInt().coerceIn(0, ToneRows - 1)..(ceil(row(to)).toInt() - 1).coerceIn(0, ToneRows - 1)
    }

    /**
     * Says where what it is on is, and nowhere again once that is off the screen. Measured against the window and not
     * against the screen: while the player opens the two are not the same size.
     */
    @Composable
    fun here(to: (Rect) -> Unit): Modifier {
        DisposableEffect(Unit) { onDispose { to(Rect.Zero) } }
        return Modifier.onGloballyPositioned { here ->
            window?.takeIf { it.isAttached }?.let { to(it.localBoundingBoxOf(here, clipBounds = false)) }
        }
    }

    /** From edge to edge both of them, one up out of the window and the other down. */
    fun bands(scope: DrawScope): List<WordBand> = with(scope) {
        listOfNotNull(
            top.takeIf { it.height > 0f }?.let { WordBand(Float.NEGATIVE_INFINITY, it.bottom, TopFade.toPx(), small = false) },
            foot.takeIf { it.height > 0f }?.let { WordBand(it.top, Float.POSITIVE_INFINITY, FootFade.toPx(), small = true) },
        )
    }

    private companion object {
        val TopFade = 72.dp
        val FootFade = 90.dp
    }
}

/** A band of the window with words in it, how far past it the shade under them takes to go, and whether some are small. */
internal data class WordBand(val from: Float, val to: Float, val fade: Float, val small: Boolean) {
    /** All of it inside, none past [fade], and no corner in between: 0 to 1. */
    fun at(y: Float): Float {
        val away = maxOf(from - y, y - to, 0f) / fade
        return if (away >= 1f) 0f else 1f - away * away * (3f - 2f * away)
    }
}

/**
 * What has to lie under the words of the player and nowhere else, over a picture that is otherwise left alive.
 *
 * One gradient for all of the window, so that where two bands meet the shade is that of the darker and not of both.
 * Made again only when one of its numbers changes, and that is for as long as something is on its way.
 */
internal class WordShade {
    private data class Key(
        val height: Float, val bands: List<WordBand>, val open: Float, val floor: List<Float>, val openFloor: Float,
        val veil: List<Float>, val colour: Color, val soft: Float,
    )

    private var key: Key? = null
    private var shade: Brush? = null
    private var clearing: Brush? = null

    /**
     * Measures it for a window as high as this scope.
     *
     * @param open how much of the window is one band from edge to edge: a panel over all of it. 0 to 1.
     * @param floor the least veil each of [bands] asks for, and [openFloor] the whole window when it is one.
     * @param veil what lies there already, at the top, half way down and at the foot: only what is missing is added.
     * @param soft how far what [clear] is for is put out of focus after it: kept that much further from the words.
     */
    fun DrawScope.measure(
        bands: List<WordBand>, open: Float, floor: List<Float>, openFloor: Float, veil: List<Float>, colour: Color,
        soft: Float = 0f,
    ) {
        val wanted = Key(size.height, bands, open, floor, openFloor, veil, colour, soft)
        if (wanted == key || size.height <= 0f) return
        key = wanted
        // Every sixteenth of the height for the veil, and eight steps down each side of a band.
        val heights = (0..16).map { size.height * it / 16f } + bands.flatMap { band ->
            (0..8).flatMap { listOf(band.from - band.fade * it / 8f, band.to + band.fade * it / 8f) }
                .flatMap { edge -> if (edge < band.from + 1f) listOf(edge, edge - soft) else listOf(edge, edge + soft) }
        }
        val at = heights.filter { it in 0f..size.height }.distinct().sorted()
        fun gradient(alpha: (Float) -> Float, colour: Color) = Brush.verticalGradient(
            *Array(at.size) { at[it] / size.height to colour.copy(alpha = alpha(at[it]).coerceIn(0f, 1f)) },
            startY = 0f, endY = size.height,
        )
        fun dark(y: Float): Float {
            val share = y / size.height
            val laid = if (share < 0.5f) veil[0] + (veil[1] - veil[0]) * share * 2f else veil[1] + (veil[2] - veil[1]) * (share * 2f - 1f)
            fun missing(floor: Float) = if (floor <= laid) 0f else (floor - laid) / (1f - laid)
            val here = bands.indices.maxOfOrNull { bands[it].at(y) * missing(floor[it]) } ?: 0f
            return here + (missing(openFloor) - here) * open
        }
        // Most pictures ask for nothing: then there is nothing to draw either, over all of the window at every frame.
        shade = if (at.all { dark(it) < 0.002f }) null else gradient(::dark, colour)
        clearing = gradient({ y ->
            val most = bands.maxOfOrNull { it.copy(from = it.from - soft, to = it.to + soft).at(y) } ?: 0f
            most + (1f - most) * open
        }, Color.Black)
    }

    /** The shade itself. */
    fun DrawScope.lay(blendMode: BlendMode = BlendMode.SrcOver) { shade?.let { drawRect(it, blendMode = blendMode) } }

    /** Takes what was drawn before it away from where the words are. In a layer of its own, or the page goes too. */
    fun DrawScope.clear() { clearing?.let { drawRect(it, blendMode = BlendMode.DstOut) } }
}
