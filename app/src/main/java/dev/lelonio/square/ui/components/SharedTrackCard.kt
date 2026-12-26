package dev.lelonio.square.ui.components

import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.MultiContentMeasurePolicy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.fill.Play
import com.adamglin.phosphoricons.regular.Plus
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.ui.theme.rememberArtworkPalette
import dev.lelonio.square.ui.theme.softShadow
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.compositeOver
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.lelonio.square.ui.theme.ReadableContrast
import dev.lelonio.square.ui.theme.artworkPageReference
import dev.lelonio.square.ui.theme.quietInkOver
import androidx.compose.ui.platform.LocalConfiguration

/**
 * One song, arriving from outside the app.
 *
 * The track menu would have done the job and was the wrong thing to reach for:
 * a link from a friend is not a row somebody long-pressed, and answering it with
 * the same list of chores made the app look like it had not noticed. What a
 * shared song wants is to be looked at first. The cover is the card, at the size
 * a record deserves; its own colours are what the panel glows with; and the two
 * things anybody does with a song someone sent them — hear it, or keep it — are
 * the only buttons.
 *
 * Drawn at app level, by `RootSharedTrack` in `RootMenus.kt`: it belongs over the tab
 * bar and the now-playing bar, not inside a screen.
 */
@Composable
fun SharedTrackCard(
    visible: Boolean,
    track: CatalogTrack?,
    onPlay: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDismiss: () -> Unit,
    /** The song may be on this phone and Spotify out of reach: it is heard all the same, and put in no playlist. */
    canAdd: Boolean = true,
) {
    val palette by rememberArtworkPalette(track?.artworkUrl)
    // The engine's pop-up (3.0): the modal host draws the scrim, the panel is
    // the glass every floating pane in the family is made of, and back closes
    // it. The app's own panel stood over a 28 dp blur of the page in its own
    // glass, and with no BackHandler a back used to pop the page underneath.
    dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal(
        visible = visible,
        onDismissRequest = onDismiss,
        paneTitle = track?.name,
    ) {
        val low = lowWindow
        val ink = dev.lelonio.square.ui.theme.Ink
        // What the card stands on: the page as the engine's scrim leaves it, under the glass of its panes.
        val pane = GlassDefaults.floatingTint().overlay
            .compositeOver(Color.Black.copy(alpha = 0.12f).compositeOver(artworkPageReference()))
        val light = remember(palette, ink, pane) { palette.firstOrNull()?.let { sharedLight(it, ink, pane) } ?: 0f }
        // The theme's quiet ink, and more of it only over a light it is not read on.
        val dark = dev.lelonio.square.ui.theme.onDarkPage
        val quiet = remember(palette, light, ink, pane, low, dark) {
            val lit = palette.firstOrNull()?.copy(alpha = light * if (low) 0.65f else 0.33f)?.compositeOver(pane)
            ink.copy(alpha = quietInkOver(ink, listOfNotNull(pane, lit), dark))
        }
        // A box, as the panel was: the record's light sits behind the card.
        Box {
            // The record's own light, thrown on the panel behind it. Blurred
            // past any shape of its own, so what is left is colour: the card of
            // a red cover is warm and the card of a blue one is cold, without
            // either being drawn as anything.
            if (palette.isNotEmpty()) {
                Box(
                    Modifier
                        .matchParentSize()
                        .blur(60.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    palette.first().copy(alpha = light),
                                    palette.getOrElse(1) { palette.first() }.copy(alpha = light * 0.33f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )
            }

            // On a phone on its side the cover and the two answers left no room for the name: there they stand side by
            // side, the cover with the words and one answer with the other (G1-02).
            val words = if (low) TextAlign.Start else TextAlign.Center
            CardLayout(
                low,
                Modifier.padding(horizontal = 24.dp, vertical = if (low) 20.dp else 26.dp),
                over = {
                    Text(
                        stringResource(R.string.pagine_shared_song),
                        style = MaterialTheme.typography.labelSmall,
                        // The full ink, and quiet for its size: it stands where the record's light is strongest, and in
                        // the paler one it was at 2.6:1 under a black sleeve on paper (G1-35).
                        color = ink,
                        modifier = Modifier.padding(bottom = if (low) 6.dp else 18.dp),
                    )
                },
                cover = {
                    Artwork(
                        url = track?.artworkUrl,
                        title = track?.name.orEmpty(),
                        modifier = Modifier
                            .testTag("shared-cover")
                            .softShadow(ContinuousCornerShape(22.dp), elevation = 24.dp, spot = 0.45f),
                        corner = 22.dp,
                    )
                },
                under = {
                    Text(
                        track?.name.orEmpty(),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = ink,
                        textAlign = words,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = if (low) 0.dp else 22.dp),
                    )
                    Text(
                        track?.artist.orEmpty(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = quiet,
                        textAlign = words,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    // The album, quietly. It is what tells two versions of the same
                    // song apart, which is exactly the doubt a link raises.
                    track?.album?.takeIf { it.isNotEmpty() && it != track.name }?.let { album ->
                        Text(
                            album,
                            style = MaterialTheme.typography.bodySmall,
                            color = quiet,
                            textAlign = words,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                },
                // One over the other: «Add to a playlist» does not fit in half a card in every language.
                answers = { each ->
                    CardButton(
                        label = stringResource(R.string.play),
                        icon = PhosphorIcons.Fill.Play,
                        filled = true,
                        onClick = onPlay,
                        modifier = each,
                    )
                    CardButton(
                        label = stringResource(R.string.add_to_playlist),
                        icon = PhosphorIcons.Regular.Plus,
                        filled = false,
                        onClick = onAddToPlaylist,
                        modifier = each,
                        enabled = canAdd,
                    )
                },
            )
        }
    }
}

/**
 * How much of the record's [light] is thrown on the top of the card: [FullLight], and less only for a cover the [ink]
 * would not be read under there, a black one on paper or a white one by night.
 */
internal fun sharedLight(light: Color, ink: Color, pane: Color): Float =
    (20 downTo 1).map { FullLight * it / 20f }.firstOrNull { share ->
        dev.lelonio.square.ui.Oklch.contrast(ink, light.copy(alpha = share).compositeOver(pane)) >= ReadableContrast
    } ?: 0f

private const val FullLight = 0.55f

/**
 * The card, in whatever height the window has. The two answers are always there, whole: the cover is what gives
 * way, down to [SmallestCover], and past that the cover and the words scroll above the answers (D-1). On a phone of
 * 780 dp the second answer was not on the screen at all, and lying down or on a tablet neither was.
 */
@Composable
private fun CardLayout(
    /** In a window lower than the card is tall: see [LyingCard]. */
    low: Boolean,
    modifier: Modifier,
    over: @Composable () -> Unit,
    cover: @Composable () -> Unit,
    under: @Composable () -> Unit,
    /** Handed what each of them is to be measured with. */
    answers: @Composable (each: Modifier) -> Unit,
) = if (low) LyingCard(modifier, over, cover, under, answers) else StandingCard(modifier, over, cover, under) { answers(Modifier) }

/** The cover at the start with the words beside it, and the two answers side by side; the words scroll if they must. */
@Composable
private fun LyingCard(
    modifier: Modifier,
    over: @Composable () -> Unit,
    cover: @Composable () -> Unit,
    under: @Composable () -> Unit,
    answers: @Composable (each: Modifier) -> Unit,
) = Column(modifier) {
    Row(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(SmallestCover), propagateMinConstraints = true) { cover() }
        Column(Modifier.weight(1f).padding(start = 18.dp)) { over(); under() }
    }
    // Side by side where there is the width of a phone on its side. Half of a split screen is as low and not as wide:
    // there the longer of the two went one letter to a line, and took the room of the song's name (A3).
    if (LocalConfiguration.current.screenWidthDp >= 560) Row(
        Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) { answers(Modifier.weight(1f)) }
    else Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { answers(Modifier) }
}

@Composable
private fun StandingCard(
    modifier: Modifier,
    over: @Composable () -> Unit,
    cover: @Composable () -> Unit,
    under: @Composable () -> Unit,
    answers: @Composable () -> Unit,
) = Layout(
    content = {
        Layout(
            contents = listOf<@Composable () -> Unit>(
                { Column(horizontalAlignment = Alignment.CenterHorizontally) { over() } },
                cover,
                { Column(horizontalAlignment = Alignment.CenterHorizontally) { under() } },
            ),
            modifier = Modifier.verticalScroll(rememberScrollState()),
            measurePolicy = CoverGivesWay,
        )
        Column(Modifier.padding(top = 26.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { answers() }
    },
    modifier = modifier,
) { (face, buttons), constraints ->
    val width = constraints.maxWidth
    val below = buttons.measure(Constraints.fixedWidth(width))
    val whole = face.maxIntrinsicHeight(width)
    val room = if (constraints.hasBoundedHeight) (constraints.maxHeight - below.height).coerceAtLeast(0) else whole
    // The least height is how the face hears of the room it has: a scroll hands that on, and not the most.
    val above = face.measure(Constraints(width, width, minOf(whole, room), room))
    layout(width, above.height + below.height) {
        above.place(0, 0)
        below.place(0, above.height)
    }
}

/** What is over the cover, the cover, and the words under it. As tall as it is given at least, by the cover. */
private object CoverGivesWay : MultiContentMeasurePolicy {
    override fun MeasureScope.measure(measurables: List<List<Measurable>>, constraints: Constraints): MeasureResult {
        val width = constraints.maxWidth
        val (over, cover, under) = measurables.map { it.single() }
        val words = Constraints(maxWidth = width)
        val top = over.measure(words)
        val bottom = under.measure(words)
        val left = constraints.minHeight - top.height - bottom.height
        val side = left.coerceIn(minOf(SmallestCover.roundToPx(), width), width)
        val art = cover.measure(Constraints.fixed(side, side))
        return layout(width, maxOf(constraints.minHeight, top.height + side + bottom.height)) {
            top.place((width - top.width) / 2, 0)
            art.place((width - side) / 2, top.height)
            bottom.place((width - bottom.width) / 2, top.height + side)
        }
    }

    /** With all the room there is the cover is as wide as the card. */
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<List<IntrinsicMeasurable>>, width: Int): Int =
        measurables[0].single().maxIntrinsicHeight(width) + width + measurables[2].single().maxIntrinsicHeight(width)
}

private val SmallestCover = 96.dp

/**
 * One of the two answers.
 *
 * Filled for the one most people want and clear for the other, which is the
 * whole of the hierarchy: two buttons of equal weight would make a card that
 * asks a question rather than one that offers a song.
 */
@Composable
private fun CardButton(
    label: String,
    icon: ImageVector,
    filled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    FluidButton(
        text = label,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        style = if (filled) FluidButtonStyle.Filled else FluidButtonStyle.Tinted,
        fillWidth = true,
        leading = {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        },
    )
}
