// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import android.text.TextDirectionHeuristics
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

/**
 * One line of the player going by, when it has more words than room.
 *
 * Where there is room for two, the second one is the line that is cut, and the only one that goes by: the first stays as
 * it is, and nothing under it is left empty meanwhile. A title that two lines hold does not move at all.
 *
 * Not `basicMarquee`: that one has the words cut off at both ends, starts over whenever its room changes (the buttons
 * beside the title fold away, a panel opens), and says neither when it is done nor where a finger is on the words.
 * Here a line goes by once, the next one waits for it, and the names of two artists stay two places to press.
 */
@Stable
internal class LineSlide {
    /** There is more of it than what is seen. Said by the layout. */
    var cut by mutableStateOf(false)
        private set

    /** At which letter the line that is cut begins: the first one, or that of the second line. */
    internal var from by mutableIntStateOf(0)
        private set

    /** As it stands, with its dots. */
    internal var still: TextLayoutResult? = null
        private set

    /** All that is left of it from there on, on one line. */
    internal var whole: TextLayoutResult? = null

    internal fun laid(layout: TextLayoutResult) {
        still = layout
        cut = layout.hasVisualOverflow
        from = if (cut) layout.getLineStart(layout.lineCount - 1) else 0
    }

    /** How much of what is seen is the line that goes by, and not the still one with its dots: 0 to 1. */
    internal val going = Animatable(0f)

    /** How far it has gone, in pixels. Read by the drawing alone. */
    internal val gone = Animatable(0f)

    private val backwards get() = whole?.getParagraphDirection(0) == ResolvedTextDirection.Rtl

    /** From the start of it to the start of it again. */
    internal fun length(gap: Float) = (whole?.size?.width ?: 0) + gap

    /** Where the two copies of it stand: the one going out, which sets out from under the still one, and the one that
     * comes in after it. */
    internal fun places(gap: Float): Pair<Float, Float> {
        val still = still ?: return 0f to length(gap)
        val line = still.lineCount - 1
        val out = if (backwards) still.getLineRight(line) - (whole?.size?.width ?: 0) + gone.value else still.getLineLeft(line) - gone.value
        return out to if (backwards) out - length(gap) else out + length(gap)
    }

    /** Once from the start to the start, [speed] pixels a second. */
    suspend fun pass(gap: Float, speed: Float) {
        if (whole == null || speed <= 0f) return
        gone.snapTo(0f)
        going.animateTo(1f, FluidMotion.crossFade(SwapMs))
        gone.animateTo(length(gap), tween((length(gap) / speed * 1_000).toInt(), easing = LinearEasing))
        rest()
    }

    /** Back to the still line, from wherever it is. */
    suspend fun rest() {
        if (going.value > 0f) going.animateTo(0f, FluidMotion.crossFade(SwapMs))
        gone.snapTo(0f)
    }

    /** Which letter is under a finger: of the still line, or of the one that is going by. */
    fun letterAt(position: Offset, gap: Float): Int? {
        val still = still ?: return null
        val line = whole
        if (line == null || going.value < 0.5f || position.y < still.getLineTop(still.lineCount - 1)) return still.getOffsetForPosition(position)
        val (first, second) = places(gap)
        val start = if (position.x >= second && position.x < second + line.size.width) second else first
        return from + line.getOffsetForPosition(Offset(position.x - start, line.size.height / 2f))
    }
}

/**
 * Which lines of the song on screen have already gone by. Kept by the player, for as long as it is open: neither a panel
 * nor a phone turned on its side makes them go again, a new song does.
 *
 * @param open whether the player is all there and nothing is over it.
 */
@Stable
internal class LinePasses(val open: () -> Boolean) {
    private var song: String? = null
    private val done = mutableSetOf<Int>()

    /** Lets those of the [lines] of [playing] that do not fit go by, one after the other, and stays there waiting for more. */
    suspend fun run(playing: String?, lines: List<LineSlide>, gap: Float, speed: Float): Nothing {
        if (playing != song) {
            song = playing
            done.clear()
        }
        fun next() = lines.indices.firstOrNull { it !in done && lines[it].cut }
        lines.forEach { it.rest() }
        var wait = FirstWaitMs
        while (true) {
            val line = snapshotFlow(::next).filterNotNull().first()
            delay(wait)
            // The room may have changed meanwhile, or the title turned out to need its turn before the artist.
            if (next() != line) continue
            lines[line].pass(gap, speed)
            done += line
            wait = NextWaitMs
        }
    }
}

/**
 * A text that ends in dots where it does not fit, and that [slide] can make go by. Moved in the drawing: nothing is
 * composed or measured while it goes, and TalkBack has the one text there is, whole.
 */
@Composable
internal fun SlidingText(
    text: String,
    style: TextStyle,
    slide: LineSlide,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    maxLines: Int = 1,
) {
    val ink = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    val measurer = rememberTextMeasurer(cacheSize = 1)
    val page = LocalLayoutDirection.current
    // Which way it is read is up to its own letters and not to the language of the app: an Arabic title in an Italian one
    // went by from its end to its beginning (T-1). All of its letters, also where it is the second line that goes by.
    val direction = remember(text, page) {
        val letters = if (page == LayoutDirection.Rtl) TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR
        if (letters.isRtl(text, 0, text.length)) TextDirection.Rtl else TextDirection.Ltr
    }
    val whole = remember(measurer, text, style, direction, slide.cut, slide.from) {
        if (slide.cut) measurer.measure(text.drop(slide.from).replace('\n', ' '), style.copy(textDirection = direction),
            softWrap = false, maxLines = 1) else null
    }
    slide.whole = whole
    Text(
        text = text,
        style = style,
        color = ink,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = slide::laid,
        modifier = modifier.drawWithContent { if (whole == null || slide.going.value <= 0f) drawContent() else goingBy(slide, whole, ink) },
    )
}

/** The line on its way, over the still one for as long as the one is turning into the other; and what is above it, as it is. */
private fun ContentDrawScope.goingBy(slide: LineSlide, whole: TextLayoutResult, ink: Color) {
    val still = slide.still ?: return drawContent()
    val line = still.lineCount - 1
    // Letters may stand out of their line by a little, above and below, but not into the line above.
    val out = whole.size.height / 4f
    val all = Rect(0f, if (line == 0) -out else still.getLineTop(line), size.width, size.height + out)
    if (line > 0) clipRect(0f, -out, size.width, all.top) { this@goingBy.drawContent() }
    clipRect(all.left, all.top, all.right, all.bottom) {
        this@goingBy.lastLine(slide, whole, ink, all, still.getLineBaseline(line) - whole.getLineBaseline(0))
    }
}

private fun ContentDrawScope.lastLine(slide: LineSlide, whole: TextLayoutResult, ink: Color, all: Rect, top: Float) {
    val share = slide.going.value
    val canvas = drawContext.canvas
    canvas.withSaveLayer(all, Paint()) {
        if (share < 1f) canvas.withSaveLayer(all, Paint().apply { alpha = 1f - share }) { drawContent() }
        // Added to it and not laid over it: where the two have the same letter it is one letter, as dark as before.
        canvas.withSaveLayer(all, Paint().apply { alpha = share; blendMode = BlendMode.Plus }) {
            val gap = LineGap.toPx()
            val (first, second) = slide.places(gap)
            drawText(whole, ink, Offset(first, top))
            drawText(whole, ink, Offset(second, top))
            // Soft at the end the words come in from, always; at the other as long as there are any that have gone out.
            val edge = LineEdge.toPx().coerceAtMost(size.width / 3f)
            val behind = minOf(slide.gone.value, slide.length(gap) - slide.gone.value).coerceIn(0f, edge) / edge
            val rtl = whole.getParagraphDirection(0) == ResolvedTextDirection.Rtl
            val left = if (rtl) 0f else 1f - behind
            val right = if (rtl) 1f - behind else 0f
            drawRect(
                Brush.horizontalGradient(
                    0f to Color.Black.copy(alpha = left), edge / size.width to Color.Black,
                    1f - edge / size.width to Color.Black, 1f to Color.Black.copy(alpha = right),
                ),
                topLeft = all.topLeft, size = Size(all.width, all.height), blendMode = BlendMode.DstIn,
            )
        }
    }
}

/** Between the end of a line and its beginning coming round again. */
internal val LineGap = 48.dp

/** How far in from its ends a line on its way is soft. */
internal val LineEdge = 18.dp

/** A second, for letters of the size they are designed at: slow enough to be read going by. */
internal val LineSpeed = 32.dp

/** Before the first line that does not fit goes by, and between it and the next one. */
internal const val FirstWaitMs = 2_000L
internal const val NextWaitMs = 700L

/** From the dots to the line that goes by, and back. */
private const val SwapMs = 240
