package dev.lelonio.square.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.lelonio.square.data.Lyrics
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.lelonio.square.ui.theme.Ink
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import kotlin.math.roundToInt
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.unit.Dp
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The line being sung, on the player rather than in the lyrics.
 *
 * The whole lyric is a place you go to; this is the one line you get without
 * going anywhere — the same thing the official client puts over the artwork, and
 * the reason a listener who is not reading along still catches the words. It is
 * a signpost as well as a reading: it says what the lyrics panel holds, on a
 * screen where that panel is otherwise a word in a segmented control.
 *
 * Only for timed lyrics. A plain document knows the words and not the moment,
 * and "the line being sung" is a question it cannot answer — the whole of it is
 * the answer, which is what the panel is for.
 */

/** How long a line takes to hand over to the next one. */
private const val LINE_IN_MS = 260
private const val LINE_OUT_MS = 190

/** The glass above and below the words of the capsule, and the gap under the ones of the panel. */
private val VerseAir = 11.dp
private val LabelAir = 6.dp

/** How long after a verse its place is given back, in a song that has stopped singing (A-13). */
private const val VERSE_REST_MS = 1_400L

/** And how long the line itself takes to arrive on the player, or leave it. */
private const val LINE_ENTER_MS = 320
private const val LINE_EXIT_MS = 200

/**
 * Whether the player keeps a place for the line being sung: for the whole of a song with timed words (G2-10).
 *
 * And across the change of one, while the words of the next are on their way (A-12): between two songs that both
 * have them the place used to close and open again, and the cover breathed twice for nothing. If the next one has
 * none it closes then, which is once.
 */
@Composable
internal fun rememberVersePlace(lyrics: Lyrics?, loading: Boolean): Boolean {
    val timed = lyrics?.synced == true
    // A plain array for the reason `held` is one, below.
    val kept = remember { booleanArrayOf(false) }
    if (!loading) kept[0] = timed
    return timed || (loading && kept[0])
}

/**
 * Which line of [lyrics] is being sung, or null when there is nothing to say.
 *
 * Derived, so whatever reads it is invalidated once a line rather than once a
 * frame: the clock underneath moves every frame on purpose — see
 * [rememberSmoothPosition] — and the answer being asked of it changes every few
 * seconds.
 */
@Composable
private fun rememberSungLine(
    lyrics: Lyrics?,
    positionMs: State<Long>,
    isPlaying: Boolean,
): State<String?> {
    // That frame loop is worth running for a highlight that sweeps across words.
    // With nothing to highlight it is sixty wake-ups a second for a question
    // nobody is asking, so the clock is told the song is not playing.
    val timed = lyrics != null && lyrics.synced
    val position = rememberSmoothPosition(positionMs, isPlaying && timed)

    return remember(lyrics) {
        derivedStateOf {
            if (lyrics == null || !lyrics.synced) return@derivedStateOf null
            val index = lyrics.lines.indexOfLast { (it.startTimeMs ?: 0L) <= position.value }
            lyrics.lines.getOrNull(index)?.text?.takeIf { it.isNotBlank() }
        }
    }
}

/** Cross-fade in place so the old and new lines never slide through the capsule rim. */
@Composable
private fun SungLineText(
    line: String?,
    style: TextStyle,
    color: Color,
    /** The glass left under the text, by whoever places it. */
    air: Dp,
    modifier: Modifier = Modifier,
) {
    val reduced = LocalFluidMotionPolicy.current.reducedMotion
    val room = remember { mutableIntStateOf(Int.MAX_VALUE) }
    // The last thing there was to say, kept for the length of the removal.
    //
    // What is drawn here goes on being drawn while the container animates it
    // away, and by then the answer is already null: without this the line
    // empties itself first and what leaves is a blank. A plain array rather than
    // snapshot state, as in LyricsView: nothing on screen depends on it
    // changing, and making it observable would recompose this to record a fact
    // that is read on the same frame it is written.
    val held = remember { arrayOf("") }
    val text = line?.takeIf { it.isNotBlank() }
    if (text != null) held[0] = text
    // A verse of three rows left a hole of three rows for the whole of the solo after it (A-13). Once it is gone,
    // and a next one has not come at once, the place goes back to the one row it is for the rest of the song.
    var resting by remember { mutableStateOf(false) }
    LaunchedEffect(text == null) {
        resting = false
        if (text != null) return@LaunchedEffect
        kotlinx.coroutines.delay(VERSE_REST_MS)
        resting = true
    }

    AnimatedContent(
        targetState = text ?: if (resting) "" else held[0],
        transitionSpec = {
            fadeIn(FluidMotion.fadeIn(LINE_IN_MS))
                .togetherWith(fadeOut(FluidMotion.fadeOut(LINE_OUT_MS)))
                // The height is part of the change, not something that happens
                // to the layout around it.
                //
                // A wrapped line and a short one are different heights, so this
                // grows and shrinks as the song moves through them — which is
                // fine while it is a movement and awful while it is a jump: the
                // seek bar and the transport sit directly under it. Critically
                // damped and on the family's own sheet spring, like every other
                // surface in the app that changes size.
                .using(
                    SizeTransform(clip = false) { _, _ ->
                        if (reduced) return@SizeTransform snap()
                        // The engine's own, typed: a generic spring over IntSize
                        // carries Float's visibility threshold and goes on
                        // ticking for fractions of a pixel after the movement is
                        // over. See FluidMotion.
                        FluidMotion.intSize(
                            dampingRatio = FluidMotion.DampingChrome,
                            stiffness = FluidMotion.ResponseSmooth,
                        )
                    },
                )
        },
        label = "sung-line",
        // Given its width by the caller rather than measured to the words: sized
        // to its contents, the box would animate between the width of one line
        // and the width of the next, and a line changing shape while it travels
        // reads as a wobble. Its *height* is its own, which is the point above.
        modifier = modifier.onSizeChanged { room.intValue = it.height },
    ) { shown ->
        Text(
            text = shown,
            style = style,
            color = color,
            // Lit by the room there is for it (B-13).
            //
            // A line of three rows arrives at its full height while the glass is still as tall as the
            // one row it held, and for a few frames its last row stood outside, on the picture. The
            // glass goes first: the words come up as it reaches them, and the ones that are leaving are
            // gone before it closes over them. The air under the text is the measure, because letters
            // that hang into it are still on the glass.
            modifier = Modifier.graphicsLayer {
                val over = size.height - room.intValue
                alpha = if (over <= 0f) 1f else (1f - over / air.toPx()).coerceIn(0f, 1f)
            },
            // Wrapped rather than cut off. A lyric is a sentence, and half of
            // one with a full stop made of dots says less than nothing — the
            // line is here to be read, and on a phone, or in the panel, plenty
            // of them do not fit across.
            //
            // Bounded all the same: three is past anything a lyric document
            // actually writes on one line, and it is what stops a badly timed
            // source — a whole verse filed as a single line, which LrcLib has —
            // from taking the screen off the transport.
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The line being sung, on its own capsule above the title.
 *
 * The same pane as the title's, at the same width and with the same answer about
 * standing on a picture: over a Canvas those two are the only surfaces the words
 * have, and a lyric in bare ink on a clip graded near-white is a line that
 * disappears for a verse at a time.
 *
 * It is a way into the lyrics as well as a reading of them: a listener who wants
 * the rest of the song presses the words, not the label in the bar below.
 */
@Composable
internal fun SungLineCapsule(
    lyrics: Lyrics?,
    positionMs: State<Long>,
    isPlaying: Boolean,
    /** False while a panel is open: the whole lyric, or a list that needs the room. */
    wanted: Boolean,
    /** The words of this song are on their way; see [rememberVersePlace]. */
    loading: Boolean = false,
    /** Whether the capsule stands on a clip; see GlassSurface. */
    onPicture: () -> Boolean,
    onOpenLyrics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Out of sight behind a panel, its clock has nobody to count for (A-21).
    val sung by rememberSungLine(lyrics, positionMs, isPlaying && wanted)

    // The room is the song's, and not the line's (G2-10).
    //
    // The capsule used to come and go with the words: at the first verse and at every pause of the text
    // fifty-six points appeared under the cover, or went, in a single frame, and the cover jumped. A song
    // with timed lyrics now keeps the place for the whole of it; what comes and goes is only the capsule, in
    // a fade, holding the size of the last thing it said. The place itself opens and closes on a spring, with
    // nothing cut by its edge: when the lyrics arrive, and when the whole of them is on the stage instead.
    val timed = rememberVersePlace(lyrics, loading) && wanted
    val room = rememberShare(timed)
    val present by remember(room) { derivedStateOf { room.value > 0f } }
    if (!timed && !present) return
    val lit = rememberLit(timed && sung != null)
    PlayerPane(
        onPicture = onPicture,
        // A capsule while it holds one row, and the corners of a sheet from there up (B-07, as
        // G2-17 for the title): with three rows, or with large letters, the ends of a capsule
        // are two half-moons and the first letters of the verse stood on the curve.
        shape = ContinuousCornerShape(FluidRadius.Sheet),
        // The gap to the title lives inside the room, so it
        // closes with the capsule instead of leaving a hole where one was.
        modifier = modifier
            .roomFor { room.value }
            .padding(bottom = 10.dp)
            .fillMaxWidth()
            .graphicsLayer { alpha = lit.value * room.value.coerceIn(0f, 1f) }
            // Between two verses there is nothing to press and nothing to read.
            .then(if (sung != null) Modifier.fluidPressable(onClick = onOpenLyrics, pressedScale = 0.98f)
                else Modifier.clearAndSetSemantics {}),
    ) {
        SungLineText(
            line = sung,
            // Under the title in size and over it in nothing else: this is
            // the song talking, so it carries weight, and it is still not
            // the name of the thing being played.
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = FontWeight.SemiBold,
            ),
            color = GlassInk,
            air = VerseAir,
            // Lined up with the title below it, which is what makes the two
            // read as one block rather than as two floating capsules.
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = VerseAir),
        )
    }
}

/** 0 to 1 and back, on the spring every surface of the player changes size with. */
@Composable
private fun rememberShare(open: Boolean): State<Float> {
    val reduced = LocalFluidMotionPolicy.current.reducedMotion
    return animateFloatAsState(
        targetValue = if (open) 1f else 0f,
        animationSpec = if (reduced) snap() else FluidMotion.tuned(FluidMotion.DampingChrome, FluidMotion.ResponseSmooth),
        label = "sung-line-room",
    )
}

@Composable
private fun rememberLit(on: Boolean): State<Float> {
    val reduced = LocalFluidMotionPolicy.current.reducedMotion
    return animateFloatAsState(
        targetValue = if (on) 1f else 0f,
        animationSpec = when {
            reduced -> snap()
            on -> FluidMotion.fadeIn(LINE_ENTER_MS)
            else -> FluidMotion.fadeOut(LINE_EXIT_MS)
        },
        label = "sung-line-lit",
    )
}

/** As tall as [share] of its content, which is drawn whole: nothing is cut on the way in or out. */
private fun Modifier.roomFor(share: () -> Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, (placeable.height * share().coerceIn(0f, 1f)).roundToInt()) { placeable.place(0, 0) }
}

/**
 * The same line, at the panel's scale.
 *
 * Bare rather than on a capsule of its own: in the panel it goes inside the pane
 * the title already stands on, so it is covered by the same glass for the same
 * reason and one surface does the work of two.
 */
@Composable
internal fun SungLineLabel(
    lyrics: Lyrics?,
    positionMs: State<Long>,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    /** The words of this song are on their way; see [rememberVersePlace]. */
    loading: Boolean = false,
    /** Told whether there is a verse, for whoever makes a button of it. */
    onSinging: (Boolean) -> Unit = {},
) {
    val sung by rememberSungLine(lyrics, positionMs, isPlaying)
    androidx.compose.runtime.SideEffect { onSinging(sung != null) }
    // A place of its own for as long as the song has timed words, like the capsule's: see there.
    val timed = rememberVersePlace(lyrics, loading)
    val room = rememberShare(timed)
    val present by remember(room) { derivedStateOf { room.value > 0f } }
    if (!timed && !present) return
    val lit = rememberLit(timed && sung != null)
    SungLineText(
        line = sung,
        style = MaterialTheme.typography.bodyMedium.copy(
            fontWeight = FontWeight.SemiBold,
        ),
        color = Ink,
        air = LabelAir,
        modifier = modifier
            .roomFor { room.value }
            .fillMaxWidth()
            .graphicsLayer { alpha = lit.value * room.value.coerceIn(0f, 1f) }
            .then(if (sung == null) Modifier.clearAndSetSemantics {} else Modifier)
            .padding(bottom = LabelAir),
    )
}
