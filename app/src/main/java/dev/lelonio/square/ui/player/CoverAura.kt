package dev.lelonio.square.ui.player

import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.cos
import kotlin.math.sin
import dev.lelonio.square.ui.Oklch
import dev.lelonio.square.ui.theme.LocalLightTheme
import dev.lelonio.square.ui.theme.PictureTone
import dev.lelonio.square.ui.theme.auraLight

/**
 * Light in the cover's own colours, moving, for a track with no Canvas.
 *
 * Most of the catalogue has no clip, and those tracks got a still blurred cover
 * where the rest of the app has something alive. This invents nothing about the
 * song: it is the artwork's own palette drifting behind the glass.
 *
 * Built for the glass rather than for itself. A pane of liquid glass shows what
 * is behind it bent at its edges, and bending an even wash of colour produces an
 * even wash of colour — the first version was three soft blobs and the panels
 * above it barely registered that anything had changed. What a lens has
 * something to do with is an *edge*, so this draws edges: beams with a hard
 * flank sweeping across the screen, and small bright caustics travelling with
 * them. Under glass those read as the refraction moving.
 *
 * Slow, all the same. The periods are not multiples of one another, so nothing
 * on screen ever pulses in time with anything else, and a screen you look at for
 * the length of an album must not be doing anything you can count.
 */
@Composable
fun CoverAura(
    colors: List<Color>,
    /** The cover they come from, measured: the page they are painted on is made of it. */
    tone: dev.lelonio.square.ui.theme.PictureTone?,
    /** Stilled with the music: a paused track should not be dancing. */
    playing: Boolean,
    modifier: Modifier = Modifier,
    suppress: () -> Boolean = { false },
    /** How far round the lamps have got, 0 to 1. Kept by who shows them, to find them there when they come back. */
    pose: FloatArray = remember { floatArrayOf(0f) },
) {
    if (colors.isEmpty()) return

    // The cover's own colours, at their own strength (Alessio's choice, see [LivePage]). But never the page's own
    // colour, or there is nothing moving: see [auraLight].
    val light = dev.lelonio.square.ui.theme.LocalLightTheme.current
    val lamps = auraLamps(colors, tone)
    val pages = auraPages(tone)

    // The colours cross over rather than cut.
    //
    // A track change replaces the whole palette at once, and the light behind
    // the player jumped from one record's colours to the next's in a single
    // frame — the one moment on this screen where nothing was moving smoothly.
    // Each lamp is animated to its new colour on its own, so the whole thing
    // turns rather than switches.
    //
    // As many as are painted with, however many colours the cover has: one per
    // colour, a record of three after a record of one had two lamps with
    // nothing to come from, and they were the new colour from one frame to the
    // next.
    val blended = (0..4).map { index ->
        androidx.compose.animation.animateColorAsState(
            targetValue = lamps[index % lamps.size],
            animationSpec = FluidMotion.color(700),
            label = "aura$index",
        ).value
    }

    // An unread InfiniteTransition still schedules a frame. Remove the clock
    // entirely while paused or obscured and resume at the last drawn phase.
    val held = pose
    val hidden = suppress()
    val moving = playing && !hidden &&
        dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy.current.allowDecorativeMotion
    val phase = if (moving) {
        val start = remember { held[0] }
        rememberInfiniteTransition(label = "aura").animateFloat(
            initialValue = start,
            targetValue = start + 1f,
            animationSpec = FluidMotion.loop(CYCLE_MS),
            label = "phase",
        )
    } else null

    // Read here rather than in the draw pass: the accent is the theme's to
    // give, and a draw lambda has no composition to ask.
    val accent = dev.lelonio.square.ui.theme.accentShape
    val glow = remember(accent, light, pages) { auraLight(light, accent, pages) }

    // Hands over to the music's light and takes back from it by fading, not cutting. The music
    // light goes on and off with every pause and play, and the aura used to reappear at full
    // strength in a single frame each time. Read in composition, which is fine here: the caller
    // derives it, so it changes only when the light does.
    val presence = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (hidden) 0f else 1f,
        animationSpec = FluidMotion.crossFade(HANDOVER_MS),
        label = "auraPresence",
    )
    Canvas(
        modifier
            .fillMaxSize()
            .fadedInTheDrawing { presence.value }
            // Blurred as one picture rather than drawn soft.
            //
            // Soft shapes and a blurred hard shape are not the same thing: a
            // gradient fades evenly, while a blurred edge keeps a bright ridge
            // where the edge was, and that ridge is what the glass above has
            // something to bend. So the beams and the caustics are drawn crisp
            // and the whole thing is put out of focus afterwards.
            .graphicsLayer {
                clip = true
                if (blurs) renderEffect = BlurEffect(AuraBlur.toPx(), AuraBlur.toPx(), TileMode.Clamp)
            },
    ) {
        if (presence.value == 0f) return@Canvas
        // Retain the last visible pose without writing observable state during draw.
        if (phase != null) held[0] = phase.value % 1f
        val turn = held[0] * TAU

        // The bed: wide, soft, and the only part meant to be looked at
        // directly. Everything after this is for the glass.
        repeat(3) { index ->
            val color = blended[index]
            val angle = turn * DRIFT[index] + index * (TAU / 3f)
            val centre = Offset(
                x = size.width * (0.5f + 0.34f * cos(angle)),
                y = size.height * (0.42f + 0.30f * sin(angle * 2f)),
            )
            val radius = size.maxDimension * 0.62f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color.copy(alpha = 0.5f), Color.Transparent),
                    center = centre,
                    radius = radius,
                ),
                radius = radius,
                center = centre,
            )
        }

        // The beams. Each is a band with one soft side and one abrupt one, and
        // the abrupt side is the whole point: that is the edge the panes bend.
        //
        // Not where nothing can put them out of focus, which is below Android 12: there they are bands with a sharp
        // side and round spots, in plain sight (N-10). The bed is as soft as it is drawn.
        if (blurs) repeat(2) { index ->
            val color = blended[index + 1]
            val angle = turn * BEAM[index] + index * 1.7f
            rotate(degrees = 20f * sin(angle) + index * 40f - 20f) {
                beam(
                    color = color,
                    // Swung rather than wrapped. A band that travels and starts
                    // again jumps at the moment it wraps, and the whole loop was
                    // built so there is no such moment.
                    offset = beamOffset(index, turn),
                )
            }
        }

        // Caustics: the bright knots light makes through moving water. Small
        // and few — under a lens each one throws a highlight far larger than
        // itself, and a dozen would be glitter.
        if (blurs) repeat(3) { index ->
            val color = blended[index + 2]
            val angle = turn * CAUSTIC[index] + index * 2.1f
            val centre = Offset(
                x = size.width * (0.5f + 0.40f * sin(angle)),
                y = size.height * (0.45f + 0.34f * cos(angle * 2f)),
            )
            val radius = size.minDimension * 0.10f
            drawCircle(
                brush = Brush.radialGradient(
                    // The accent at the core rather than white: the light that
                    // reaches through from behind is the app's own.
                    colors = listOf(
                        glow.copy(alpha = 0.30f),
                        color.copy(alpha = 0.40f),
                        Color.Transparent,
                    ),
                    center = centre,
                    radius = radius,
                ),
                radius = radius,
                center = centre,
            )
        }
    }
}

/**
 * The top and the middle of the page, where the lamps go round; and by night those of the dark side and of the black
 * one, whichever this is, so that the lamps are the same on both.
 */
@Composable
private fun auraPages(tone: dev.lelonio.square.ui.theme.PictureTone?): List<List<Color>> {
    val light = dev.lelonio.square.ui.theme.LocalLightTheme.current
    return remember(tone, light) {
        if (tone == null) emptyList()
        else (if (light) listOf(false) else listOf(false, true)).map { amoled ->
            dev.lelonio.square.ui.theme.coverPages(tone, !light, amoled, floor = 0f).take(4)
        }
    }
}

/** What the aura paints with: the cover's [colors], as they may be on its page. See [auraLight]. */
@Composable
internal fun auraLamps(colors: List<Color>, tone: dev.lelonio.square.ui.theme.PictureTone?): List<Color> {
    val light = dev.lelonio.square.ui.theme.LocalLightTheme.current
    val pages = auraPages(tone)
    return remember(colors, light, pages) { colors.map { auraLight(light, it, pages) } }
}

/**
 * One band of light across the whole canvas, at whatever rotation is in force.
 *
 * Drawn well outside the bounds so that turning it never brings an end of the
 * band into view: a beam has to arrive from off screen or it reads as a shape
 * rather than as light.
 */
private fun DrawScope.beam(color: Color, offset: Float) {
    val span = size.maxDimension * 2f
    val x = -span / 4f + span * offset
    val width = size.minDimension * 0.42f
    drawRect(
        brush = Brush.horizontalGradient(
            // The stops are the shape: a long fade in, full colour, then a
            // cliff. Symmetrical stops gave a soft band with nothing for the
            // glass to catch.
            colorStops = arrayOf(
                0f to Color.Transparent,
                0.62f to color.copy(alpha = 0.26f),
                0.88f to color.copy(alpha = 0.44f),
                0.92f to color.copy(alpha = 0.06f),
                1f to Color.Transparent,
            ),
            startX = x,
            endX = x + width,
        ),
        topLeft = Offset(x, -span / 2f),
        size = Size(width, span * 1.5f),
    )
}

/**
 * How far out of focus.
 *
 * Wide enough that no shape can be named, narrow enough that the ridges survive
 * -- and the second half of that is what this whole file is for. Everything
 * after the bed is drawn for the glass above it: a band with one abrupt flank,
 * and knots of light small enough that a lens throws a highlight far larger than
 * they are. Blurred forty-eight deep, those flanks were gone. What the panes
 * above found was an even wash, an even wash bends to an even wash, and what is
 * left of a pane with nothing to bend is its film -- a painted lozenge with a
 * title on it. It is the whole of why the player read as glass on a track with a
 * clip and as flat colour on a track without one.
 *
 * The bed needs none of it. It is three radial gradients the width of the
 * screen, already softer than any blur could make it. What the radius is for is
 * the beams, and a beam three hundred points wide with twenty of blur on its
 * flank is still light rather than a shape.
 */
internal val AuraBlur = 20.dp

/** Whether there is any blur to be had. */
private val blurs get() = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S

/** A full turn of the slowest element. Minutes, not seconds. */
private const val CYCLE_MS = 60_000

/** How long the aura takes to give way to the music light, and to come back. */
private const val HANDOVER_MS = 320

/**
 * Whole turns per cycle, and whole numbers on purpose.
 *
 * Everything here is a sine or a cosine of the phase times one of these, so at
 * the end of a cycle every element is exactly where it began and the loop has
 * no seam: there is no moment where the animation can be seen restarting.
 * Fractions would have looked freer and shown a jump every forty seconds.
 *
 * They are different from one another, and paired with the doubled vertical
 * terms above, so the paths are lissajous curves rather than circles and the
 * three never trace the same shape.
 */
private val DRIFT = floatArrayOf(1f, 2f, 3f)
private val BEAM = floatArrayOf(2f, 3f)

/**
 * And how many times each beam swings across in a cycle: whole numbers, for the same reason. It was half
 * of [BEAM], which for the second one is a turn and a half, so once a minute that beam came back from the
 * other side of the screen (G2-47).
 */
private val BEAM_SWING = floatArrayOf(1f, 2f)

/** Where the beam [index] is, as a share of the width, at [turn] radians into the cycle. */
internal fun beamOffset(index: Int, turn: Float): Float =
    0.5f + 0.42f * sin(turn * BEAM_SWING[index] + index * 1.85f)

private val CAUSTIC = floatArrayOf(3f, 2f, 4f)

private const val TAU = (2 * Math.PI).toFloat()

/**
 * The player's page: one ground from the top to the bottom, as alive as its cover, over `AppBackdrop` with no words on it.
 *
 * **As light as it is by choice.** With the page darker under the words, so that they read at 4.5 on every cover, what
 * was seen was the bands: «si vede troppo e dà fastidio, deve essere estremamente più leggero» (Alessio, 22/12, on
 * `scelte-alessio/leggera-*.png`, where this is column 1 for the page and column 2 with a panel over it). So the words
 * are read by their own ink ([PlayerInks]), and the ground helps them by no more than nobody notices: nothing half way
 * down, [VeilEnds] at the two ends, and half the height to get there. Over a yellow or a white sleeve the name at the
 * top is under 3:1, and that is known: not a number to be put right by making the page darker again.
 */
@Composable
internal fun LivePage(
    colors: List<Color>,
    tone: PictureTone?,
    /** How much of it has something open over it, 0 to 1: with a list there, the words are everywhere. */
    covered: State<Float>,
    /** How much of the controls is there, 0 to 1: what is laid at the two ends is for them, and comes and goes with them. */
    controls: State<Float>,
    playing: Boolean,
    pose: FloatArray = remember { floatArrayOf(0f) },
    /** False under a clip that hides all of it. */
    lamps: Boolean = true,
    suppress: () -> Boolean = { false },
) {
    if (lamps) CoverAura(colors, tone, playing, suppress = suppress, pose = pose)
    val veil = if (LocalLightTheme.current) Color.White else Color.Black
    val ends = remember(veil) { veilOfTheEnds(veil) }
    // Over the lamps, on the dark side as on the black: so the dark one is nowhere the darker of the two (N-5).
    Canvas(Modifier.fillMaxSize()) {
        val open = covered.value
        val here = VeilEnds * controls.value * (1f - open)
        if (here > 0f) drawRect(ends, alpha = here)
        if (open > 0f) drawRect(veil, alpha = VeilOpen * open)
    }
}

/** [colour] at the top and at the bottom, none of it half way, and in between a curve with no place where it begins. */
internal fun veilOfTheEnds(colour: Color): Brush = Brush.verticalGradient(
    *Array(VeilSteps + 1) { step ->
        val at = step / VeilSteps.toFloat()
        at to colour.copy(alpha = 0.5f + 0.5f * cos(at * TAU))
    },
)

private const val VeilSteps = 32

/** The page: at its two ends, and all of it with a panel open. Alessio's, «1» and «2» on `scelte-alessio/leggera-*.png`. */
private const val VeilEnds = 0.05f
private const val VeilOpen = 0.16f

/** And a Canvas that is white all over, at its two ends: «1» on `leggera-4-canvas.png`. */
internal const val ClipVeilEnds = 0.09f

/**
 * How white a clip is, 0 to 1: from edge to edge and not in one place. Any other is left as it was made, a bright sky or
 * a sun over the times included.
 */
internal fun whiteAllOver(clip: PictureTone?): Float {
    if (clip == null) return 0f
    val light = (Oklch.of(clip.darkest).l + Oklch.of(clip.lightest).l) / 2f
    return ((light - 0.86f) / 0.06f).coerceIn(0f, 1f)
}
