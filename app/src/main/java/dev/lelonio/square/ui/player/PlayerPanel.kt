package dev.lelonio.square.ui.player

import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import com.adamglin.phosphoricons.regular.Queue
import com.adamglin.phosphoricons.regular.Sparkle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.lelonio.square.R
import dev.lelonio.square.data.Lyrics
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.fillMaxSize
import dev.antigravity.fluidengine.ui.fluid.glassSurface
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.TextAlignLeft
import com.adamglin.phosphoricons.fill.TextAlignLeft
import com.adamglin.phosphoricons.fill.VinylRecord
import com.adamglin.phosphoricons.regular.VinylRecord
import com.adamglin.phosphoricons.fill.Info
import com.adamglin.phosphoricons.regular.Info
import com.adamglin.phosphoricons.regular.X
import androidx.compose.runtime.mutableStateOf
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import androidx.compose.ui.platform.LocalDensity
import com.adamglin.phosphoricons.regular.DotsSixVertical
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.animation.togetherWith
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.core.animateFloatAsState
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import dev.antigravity.fluidengine.ui.fluid.fluidReorderable
import dev.antigravity.fluidengine.ui.fluid.FluidGlassTabsDefaults as TabsMetrics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassTabsSize as TabsSize
import dev.antigravity.fluidengine.ui.fluid.fluidReorderHandle
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import dev.lelonio.square.ui.components.LensAwake
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.compositeOver
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import androidx.compose.ui.graphics.Color

/** Which panel is open below the transport controls. */
enum class PlayerPanel {
    NONE,
    QUEUE,
    LYRICS,

    /** Who made the track: performers, writers, producers, and the label. */
    INFO,

    /**
     * The Connect device list and the playlist picker.
     *
     * Both used to open as modals over the transport. The player already has one
     * place where a second thing is shown — the slot the cover lives in — and
     * two mechanisms for the same job meant the screen sometimes dimmed itself
     * and sometimes did not, depending on which button had been pressed.
     */
    DEVICES,
    ADD_TO_PLAYLIST,
}

@Composable
fun PlayerPanelSection(
    panel: PlayerPanel,
    onSelect: (PlayerPanel) -> Unit,
    queue: List<QueueEntry>,
    lyrics: Lyrics?,
    lyricsLoading: Boolean,
    positionMs: androidx.compose.runtime.State<Long>,
    onPlayQueueItem: (Int) -> Unit,
    onSeek: (Long) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 14.dp), contentAlignment = Alignment.Center) {
        val karaoke by dev.lelonio.square.playback.AudioEffects.karaoke
            .collectAsStateWithLifecycle()
        // With Soloist in front the karaoke does not apply, and is not marked (S6).
        val soloistFront by dev.lelonio.square.playback.SoloistFront.active.collectAsStateWithLifecycle()
        val karaokeOn = karaoke > 0f && SoloistPlayerEffects.available(soloistFront)

        val views = remember { listOf(PlayerPanel.NONE, PlayerPanel.LYRICS, PlayerPanel.INFO) }
        val coverLabel = stringResource(R.string.cover)
        val lyricsLabel = stringResource(R.string.lyrics)

        val infoLabel = stringResource(R.string.info_panel)
        val label: (PlayerPanel) -> String = { when (it) {
            PlayerPanel.LYRICS -> lyricsLabel
            PlayerPanel.INFO -> infoLabel
            else -> coverLabel
        } }
        val glyph: @Composable (PlayerPanel, Boolean) -> Unit = { option, isSelected ->
            if (option == PlayerPanel.LYRICS) {
                PanelTab(
                    icon = PhosphorIcons.Regular.TextAlignLeft,
                    activeIcon = PhosphorIcons.Fill.TextAlignLeft,
                    selected = isSelected,
                    // The karaoke lives in this view and keeps working with
                    // the panel shut, so the halo says so from outside it.
                    marked = karaokeOn,
                )
            } else if (option == PlayerPanel.INFO) {
                PanelTab(PhosphorIcons.Regular.Info, PhosphorIcons.Fill.Info, isSelected)
            } else {
                PanelTab(
                    icon = PhosphorIcons.Regular.VinylRecord,
                    activeIcon = PhosphorIcons.Fill.VinylRecord,
                    selected = isSelected,
                )
            }
        }
        // The largest of the engine's two sizes the three words fit in, and the glyphs alone, larger, where
        // they fit in neither: the row used to run past the edge of a narrow phone at ordinary letters, and
        // of any phone at large ones, with the last word cut (G2-42). Measured and not guessed from the font
        // scale: «Copertina» and «Cover» are not as long as each other. The words stay the glyphs' names for
        // TalkBack.
        val worded = tabsThatFit(views.map(label), maxWidth)
        val size = worded ?: TabsSize.Large
        val glyphAlone: (@Composable (PlayerPanel, Boolean) -> Unit)? = if (worded != null) null else { option, isSelected ->
            Box(Modifier.padding(vertical = 8.dp).size(24.dp)) { glyph(option, isSelected) }
        }

        // The queue, the devices and the playlists are not views of this row. While one of them has the
        // middle of the screen none of these three is what is being shown, and none of them is lit (G2-41):
        // with «Cover» lit over a list of devices the row was telling something false, and a press on it did
        // nothing, since it was already the one chosen. The engine's tabs always light a slot, so for as
        // long as nothing is there to light the same row is drawn at rest, one dissolving into the other.
        var lit by remember { mutableStateOf(panel.takeIf { it in views } ?: PlayerPanel.NONE) }
        if (panel in views) lit = panel
        TabsGround {
            androidx.compose.animation.AnimatedContent(
                targetState = panel in views,
                transitionSpec = {
                    androidx.compose.animation.fadeIn(dev.antigravity.fluidengine.ui.fluid.FluidMotion.fadeIn(180)) togetherWith
                        androidx.compose.animation.fadeOut(dev.antigravity.fluidengine.ui.fluid.FluidMotion.fadeOut(180)) using null
                },
                label = "player-tabs",
                modifier = Modifier.testTag("player-panel-tabs"),
            ) { choosing ->
                if (choosing) {
                    LensAwake {
                        dev.antigravity.fluidengine.ui.fluid.FluidGlassTabs(
                            options = views,
                            selected = lit,
                            onSelect = onSelect,
                            size = size,
                            icon = glyph,
                            content = glyphAlone,
                            label = label,
                        )
                    }
                } else {
                    TabsAtRest(views, onSelect, label, size, glyph, glyphAlone)
                }
            }
        }
    }
}

/**
 * What the engine's glass tabs refract, darker right behind them where it has to be (A-3, A-9).
 *
 * The face of the chosen one is a fixed grey of the engine's, and by night the glass around it comes out that very
 * grey over a white sleeve, now that the page under one is as dark as its words ask: the choice was left to a
 * shade in a word. And over a white Canvas the other words were at 3:1. The page is not the engine's to change and
 * the glass is not the app's: what is between the two is this shade, seen by the tabs and by nothing else, and as
 * light as it can be. To be taken away when the engine keeps the two apart by itself (asked for in the report).
 */
@Composable
internal fun TabsGround(content: @Composable () -> Unit) {
    val defaults = dev.antigravity.fluidengine.ui.fluid.GlassDefaults
    val dark = defaults.isDarkSurface()
    val amoled = dev.lelonio.square.ui.theme.LocalAmoledTheme.current
    val stacked = dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasIsGlass.current
    val film = (if (stacked) defaults.stackedContentTint() else defaults.contentTint()).overlay
    val ink = MaterialTheme.colorScheme.onSurface
    val picture = dev.lelonio.square.ui.theme.LocalPictureBehind.current
    val cover = dev.lelonio.square.ui.theme.LocalPageTone.current
    val wanted = remember(dark, amoled, film, ink, picture, cover) {
        // The light end of what is there: the clip under its veil, or the cover under the middle of the page's.
        val page = picture?.lightest ?: cover?.let { dev.lelonio.square.ui.theme.coverPages(it, dark, amoled)[3] }
        if (dark && page != null) tabsShade(page, film, ink) else 0f
    }
    val amount = androidx.compose.animation.core.animateFloatAsState(wanted,
        dev.antigravity.fluidengine.ui.fluid.FluidMotion.crossFade(420), label = "tabs-shade")
    ShadedGround(Color.Black, { amount.value }, content)
}

/** The glass in [content] refracts what is behind it with [amount] of [colour] over it, seen by it and by nothing else. */
@Composable
internal fun ShadedGround(colour: Color, amount: () -> Float, content: @Composable () -> Unit) {
    val ground = dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop.current
        ?: dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop()
    val shade = dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop(blurRadius = 0.dp)
    val shaded = dev.antigravity.fluidengine.ui.fluid.rememberCombinedGlassBackdrop(ground, shade, ground.blurRadius)
    Box {
        Box(
            Modifier
                .matchParentSize()
                // Past the edge by as far as the lens at the rim reaches out for something to bend.
                .layout { measurable, constraints ->
                    val out = 28.dp.roundToPx()
                    val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(
                        constraints.maxWidth + out * 2, constraints.maxHeight + out * 2))
                    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(-out, -out) }
                }
                .alpha(0f)
                .glassBackdropSource(shade)
                .drawBehind { drawRect(colour, alpha = amount().coerceIn(0f, 1f)) },
        )
        androidx.compose.runtime.CompositionLocalProvider(
            dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop provides shaded, content = content)
    }
}

/**
 * The least shade over [page] with which the chosen tab stands out of the track and the others are read on it.
 *
 * For either glass: [film] is what the classic one paints, and the new one has a veil of its own, twice as light,
 * which is only to be known by looking at it.
 */
internal fun tabsShade(page: Color, film: Color, ink: Color): Float {
    fun holds(shade: Float): Boolean = listOf(film, TabsLiquidVeil).all { over ->
        val track = ink.copy(alpha = TabsWell).compositeOver(
            over.compositeOver(Color.Black.copy(alpha = shade).compositeOver(page.copy(alpha = 1f))))
        dev.lelonio.square.ui.Oklch.contrast(TabsFace, track) >= TabsFaceContrast &&
            dev.lelonio.square.ui.Oklch.contrast(ink.copy(alpha = 0.86f).compositeOver(track), track) >= 4.5f
    }
    return (0..TabsShadeSteps).map { it / 20f }.firstOrNull(::holds) ?: (TabsShadeSteps / 20f)
}

/** The engine's own, by night: the face of the chosen tab, and what its track adds over the glass. */
private val TabsFace = Color(0xFF636366)
private const val TabsWell = 0.09f
private const val TabsFaceContrast = 1.25f

/** Measured on the player's own tabs, over covers from black to white. */
private val TabsLiquidVeil = Color(0xFF626266).copy(alpha = 0.47f)
private const val TabsShadeSteps = 18

/** What the engine writes the words of a tab in, at each size. */
@Composable
private fun tabStyle(size: TabsSize): TextStyle = when (size) {
    TabsSize.Compact -> MaterialTheme.typography.labelMedium
    TabsSize.Regular -> MaterialTheme.typography.bodySmall
    TabsSize.Large -> MaterialTheme.typography.bodyMedium
}.copy(fontWeight = FontWeight.SemiBold)

/** The larger of the two sizes in which [words], each beside its glyph, are whole in [room]; null when neither will do. */
@Composable
private fun tabsThatFit(words: List<String>, room: Dp): TabsSize? {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val sizes = listOf(TabsSize.Large, TabsSize.Regular).map { it to tabStyle(it) }
    return remember(words, room, density, sizes) {
        sizes.firstOrNull { (size, style) ->
            val letters = words.sumOf { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width }
            val around = (size.horizontalPadding * 2 + size.iconSize + size.iconSpacing) * words.size +
                TabsMetrics.TrackPadding * 2 + TabsMetrics.ItemSpacing * (words.size - 1)
            with(density) { letters + around.toPx() <= room.toPx() }
        }?.first
    }
}

/**
 * The engine's glass tabs with nothing chosen: the same capsule, the same measures, no lens.
 *
 * Only until the engine's own can be told «none of these» (asked for in the report); see the use of it.
 */
@Composable
private fun TabsAtRest(
    options: List<PlayerPanel>,
    onSelect: (PlayerPanel) -> Unit,
    label: (PlayerPanel) -> String,
    size: TabsSize,
    glyph: @Composable (PlayerPanel, Boolean) -> Unit,
    glyphAlone: (@Composable (PlayerPanel, Boolean) -> Unit)?,
) {
    val metrics = TabsMetrics
    val ink = MaterialTheme.colorScheme.onSurface
    val resting = ink.copy(alpha = 0.86f)
    val dark = dev.antigravity.fluidengine.ui.fluid.GlassDefaults.isDarkSurface()
    Row(
        Modifier
            .horizontalScroll(rememberScrollState())
            .contentGlass(FluidCapsuleShape)
            .background(ink.copy(alpha = if (dark) 0.09f else 0.06f), FluidCapsuleShape)
            .padding(metrics.TrackPadding)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(metrics.ItemSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            val name = label(option)
            Row(
                Modifier
                    .semantics {
                        role = androidx.compose.ui.semantics.Role.Tab
                        selected = false
                        if (glyphAlone != null) contentDescription = name
                    }
                    .clip(FluidCapsuleShape)
                    .fluidPressable(
                        onClick = { onSelect(option) },
                        pressedScale = 1f,
                        haptic = dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent.Tick,
                        focusShape = FluidCapsuleShape,
                    )
                    .heightIn(min = size.minItemHeight)
                    .padding(horizontal = size.horizontalPadding),
                horizontalArrangement = Arrangement.spacedBy(size.iconSpacing),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.material3.LocalContentColor provides resting,
                ) {
                    if (glyphAlone != null) {
                        glyphAlone(option, false)
                    } else {
                        Box(Modifier.size(size.iconSize), contentAlignment = Alignment.Center) { glyph(option, false) }
                        Text(
                            name,
                            style = tabStyle(size),
                            color = resting,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

/** The engine's content glass on whatever canvas is in scope, and nothing without one. */
@Composable
private fun Modifier.contentGlass(shape: androidx.compose.ui.graphics.Shape): Modifier {
    val canvas = dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop.current ?: return this
    val stacked = dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasIsGlass.current
    val defaults = dev.antigravity.fluidengine.ui.fluid.GlassDefaults
    val content = dev.antigravity.fluidengine.ui.fluid.GlassRole.Content
    return this.then(
        Modifier.glassSurface(
            state = canvas,
            tint = if (stacked) defaults.stackedContentTint() else defaults.contentTint(),
            shape = shape,
            role = content,
            optics = if (stacked) defaults.stackedContentOptics() else defaults.optics(content),
        ),
    )
}

/**
 * The glyph beside a tab's word in the glass tabs.
 *
 * Inked with the colour the tabs hand down ([LocalContentColor]) rather than a fixed one: the
 * tabs draw each face more than once — at rest, through the lens, and in the accent under it —
 * and a glyph painted its own colour would stay grey inside the lens while the word beside it
 * changed. Filled for the view being shown, so the state does not rest on a shade alone.
 */
@Composable
private fun PanelTab(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    /** The filled cut of the same glyph, for the view being shown. */
    activeIcon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    /**
     * A light on the tab: what is behind it is doing something right now.
     *
     * Used by the karaoke, which goes on working after the lyrics are closed — a song with the
     * voice taken out looks, from this row, exactly like a song playing normally.
     */
    marked: Boolean = false,
) {
    val ink = androidx.compose.material3.LocalContentColor.current
    Icon(
        imageVector = if (selected) activeIcon else icon,
        // The tab's own word is its name; the glyph would only say it twice.
        contentDescription = null,
        tint = ink,
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (marked) {
                    // A halo rather than a badge stuck to the corner, drawn past the glyph's
                    // small box so it reads as light rather than as a spot on the capsule.
                    Modifier.drawBehind {
                        val radius = 15.dp.toPx()
                        drawCircle(
                            brush = androidx.compose.ui.graphics.Brush.radialGradient(
                                listOf(ink.copy(alpha = 0.28f), androidx.compose.ui.graphics.Color.Transparent),
                                center = center,
                                radius = radius,
                            ),
                            radius = radius,
                        )
                    }
                } else {
                    Modifier
                },
            ),
    )
}

/** One row of the upcoming-tracks list. */
data class QueueEntry(
    val index: Int,
    /** What the row is, so a list that loses one can animate the rest. */
    val uri: String,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    /** Put here by hand with "add to queue", rather than by the list. */
    val queued: Boolean,
    val isCurrent: Boolean,
    /** Put here by Spotify's Smart Shuffle (Soloist, S7). */
    val recommended: Boolean = false,
    /** Zero when the queue does not know it yet. */
    val durationMs: Long = 0L,
    val explicit: Boolean = false,
)

/** Which of the queue's songs are on the phone, by their uri. Told by the app, where the downloads are read. */
internal val LocalQueueDownloads =
    androidx.compose.runtime.compositionLocalOf<(String) -> dev.lelonio.square.data.DownloadState> {
        { dev.lelonio.square.data.DownloadState.None }
    }

/** Whether only what is on the phone can be played. Told by the app, beside [LocalQueueDownloads]. */
internal val LocalQueueOffline = androidx.compose.runtime.compositionLocalOf { false }

/** The menu of a song of the queue. Told by the app, where every list's is made (F-9); none until it is. */
internal val LocalQueueActions =
    androidx.compose.runtime.compositionLocalOf<((QueueEntry) -> List<dev.antigravity.fluidengine.ui.fluid.FluidContextAction>)?> { null }

@Composable
internal fun QueueList(
    queue: List<QueueEntry>,
    onPlay: (Int) -> Unit,
    /** Takes a track out of the queue; absent for the one playing. */
    onRemove: (Int) -> Unit,
    /** Moves a track to another place in the queue: once, when the row is put down. See [QueueOrder]. */
    onMove: (from: Int, to: Int) -> Unit = { _, _ -> },
    /** Hoisted where the caller reacts to the scroll; see [PanelExtension]. */
    listState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
    /**
     * True while a row is in somebody's hand.
     *
     * Told to the caller because a drag is the one thing that has to stop the
     * extension putting the list back at the top by itself: a list that scrolls
     * home under a finger holding a row is the list fighting the hand.
     */
    onReorderingChange: (Boolean) -> Unit = {},
    /** The music is going: the playing row's wave. */
    playing: Boolean = false,
    /** Whether a song can be taken out or moved now: not while Soloist is reconnecting (R-7). */
    takesEdits: Boolean = dev.lelonio.square.playback.queueTakesEdits(),
    /** The room at the sides, for a list standing in a pane with no margins of its own. */
    inset: androidx.compose.ui.unit.Dp = 0.dp,
    /** The menu of a song, on the long press of its row: asked for when it opens. */
    actions: ((QueueEntry) -> List<dev.antigravity.fluidengine.ui.fluid.FluidContextAction>)? = LocalQueueActions.current,
) {
    if (queue.isEmpty()) {
        EmptyPanel(stringResource(R.string.queue_empty))
        return
    }

    // Keyed on the track, not on where it sits.
    //
    // With the index as the key, taking one out renumbered every row below
    // it — as far as the list is concerned each of those became a different
    // item, so nothing could be animated and the queue jumped. Keyed on the
    // track itself, the row that went is the only one that changes and the
    // rest slide up into the gap.
    //
    // Copies of one track are told apart by counting them, which a move does
    // not change unless one copy is dragged past another.
    val keys = remember(queue) {
        val seen = HashMap<String, Int>()
        queue.map { entry ->
            val nth = seen.getOrDefault(entry.uri, 0)
            seen[entry.uri] = nth + 1
            "${entry.uri}#$nth"
        }
    }
    val currentQueue by rememberUpdatedState(queue)
    val currentKeys by rememberUpdatedState(keys)
    val moveQueueItem by rememberUpdatedState(onMove)
    val editable by rememberUpdatedState(takesEdits)

    // What is on screen while a row is in the hand, and until the queue answers; see [QueueOrder].
    val order = remember { QueueOrder() }
    order.fixed = if (queue.first().isCurrent) 1 else 0
    SideEffect { order.follow(keys) }
    val shown = order.shown(keys)
    // A lazy list holds on to the first row on screen, by its key. When that row is one of the two that change
    // places the list goes after it, and the row in the hand leaves the screen with the finger still down
    // (B-2). It is told to stay where it is instead, and told here, between the new order and its first
    // measure: asked for when the engine moves the row, the request was spent on the next step of the
    // scrolling, which still measures the old order. To be taken away when the engine does it by itself.
    //
    // Under a finger only (N-3). TalkBack moves a row with no finger on it, and there the list has to go after it:
    // held still, the first row on screen went up out of it, and the voice was left on nothing.
    val lastMove = remember { intArrayOf(0) }
    val byKey = remember(keys, queue) { keys.zip(queue).toMap() }

    // The engine's reordering (G2-21): the row lifts over its neighbours, they make room at half a row, the
    // list scrolls near its ends, and the row settles into place. The queue hears of it once, at the end.
    val reorder = dev.antigravity.fluidengine.ui.fluid.rememberFluidReorderState(
        listState = listState,
        onMove = { from, to -> order.move(currentKeys, from, to) },
        onDragEnd = {
            order.drop(currentKeys)?.let { (from, to) ->
                val rows = currentQueue
                // Soloist went away with the row in the hand: nobody will answer, and the row goes back at once.
                if (editable) moveQueueItem(rows[from].index, rows[to].index) else order.forget()
            }
        },
        canMoveTo = { it >= order.fixed },
    )
    SideEffect {
        if (lastMove[0] == order.moves) return@SideEffect
        lastMove[0] = order.moves
        if (order.pending && reorder.isDragging) {
            listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        }
    }
    LaunchedEffect(reorder.isDragging) { onReorderingChange(reorder.isDragging) }
    LaunchedEffect(reorder.isDragging, order.pending) {
        if (reorder.isDragging || !order.pending) return@LaunchedEffect
        // A move nobody carried out (another device that did not listen, a queue that changed under it).
        kotlinx.coroutines.delay(QueueAnswerMs)
        order.forget()
    }
    val moveUpLabel = stringResource(R.string.wf_i13_move_up)
    val moveDownLabel = stringResource(R.string.wf_i13_move_down)
    val handleLabel = stringResource(R.string.reorder)
    val words = remember(moveUpLabel, moveDownLabel, handleLabel) {
        dev.antigravity.fluidengine.ui.fluid.FluidReorderStrings(moveUpLabel, moveDownLabel, handleLabel)
    }
    val downloads = LocalQueueDownloads.current
    val offline = LocalQueueOffline.current

    Column {
        // Outside the lazy items: the extension's scroll-to-top contract stays at row zero.
        QueueDurationLabel(Modifier.padding(horizontal = inset + QueueRowInset, vertical = 6.dp))
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp),
        ) {
            itemsIndexed(shown, key = { _, key -> key }) { at, key ->
                val entry = byKey[key] ?: return@itemsIndexed
                val movable = !entry.isCurrent
                val up = takesEdits && movable && at > order.fixed
                val down = takesEdits && movable && at < shown.lastIndex
                val download = downloads(entry.uri)
                QueueRow(
                    entry = entry,
                    playing = playing,
                    download = download,
                    // As in a playlist: the phone's own files were never coming over the network. And the one that
                    // is playing is there, wherever it came from.
                    unavailable = offline && !entry.isCurrent && !entry.uri.startsWith("local:") &&
                        download != dev.lelonio.square.data.DownloadState.Done,
                    state = stringResource(R.string.wf_i13_queue_position, at + 1, shown.size),
                    modifier = Modifier
                        .padding(horizontal = inset, vertical = 2.dp)
                        // Only the ways there are: the engine offers both at the ends of the list too. Before
                        // its own on the same node, which is where an outer word wins over an inner one.
                        .semantics {
                            customActions = buildList {
                                if (up) add(CustomAccessibilityAction(moveUpLabel) { reorder.moveBy(key, -1) })
                                if (down) add(CustomAccessibilityAction(moveDownLabel) { reorder.moveBy(key, 1) })
                            }
                        }
                        .then(
                            fluidReorderable(
                                state = reorder,
                                key = key,
                                enabled = movable && takesEdits,
                                shape = dev.lelonio.square.ui.components.TrackRowDefaults.Shape,
                                strings = words,
                                // The row is a button and its hold is the song's menu: only the handle lifts.
                                longPressToLift = false,
                            ),
                        ),
                    onPlay = { onPlay(entry.index) },
                    onRemove = { onRemove(entry.index) },
                    takesEdits = takesEdits,
                    actions = actions?.let { menu -> { menu(entry) } },
                    handle = {
                        QueueHandle(
                            if (takesEdits) Modifier.fluidReorderHandle(reorder, key, strings = words)
                            else Modifier.outOfUse(handleLabel),
                            takesEdits,
                        )
                    },
                )
            }
        }
    }
}

/**
 * One row of the queue: the row every list of songs is made of ([dev.lelonio.square.ui.components.TrackRow]),
 * and the two things you can do to a song that is waiting.
 *
 * On its own so that the still the morph carries — see PanelExtensionStill —
 * is a picture of *this* row and not a second drawing of it. Given [onRemove]
 * and a [handle] it is the live row; given neither it is the picture.
 */
@Composable
internal fun QueueRow(
    entry: QueueEntry,
    modifier: Modifier = Modifier,
    playing: Boolean = false,
    download: dev.lelonio.square.data.DownloadState = dev.lelonio.square.data.DownloadState.None,
    /** Offline, and not on the phone. */
    unavailable: Boolean = false,
    /** Its place in the queue, for TalkBack. */
    state: String? = null,
    onPlay: (() -> Unit)? = null,
    /** Takes the track out; null on a still. Absent for the one playing either way. */
    onRemove: (() -> Unit)? = null,
    /** False while neither that nor a move can be asked for: both look it, and say why. */
    takesEdits: Boolean = true,
    actions: (() -> List<dev.antigravity.fluidengine.ui.fluid.FluidContextAction>)? = null,
    /** The grip at the end, with whatever the list has hung on it. */
    handle: @Composable () -> Unit = { QueueHandle(takesEdits = takesEdits) },
) {
    val waiting: @Composable RowScope.((() -> Unit)?) -> Unit = { _ ->
        Box(
            Modifier
                .size(QueueTouchTarget)
                .clip(FluidCapsuleShape)
                .then(
                    when {
                        onRemove == null -> Modifier
                        takesEdits -> Modifier.fluidPressable(onClick = onRemove, pressedScale = 0.86f)
                        else -> Modifier.outOfUse()
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                PhosphorIcons.Regular.X,
                contentDescription = stringResource(R.string.remove_from_queue),
                tint = editInk(takesEdits),
                modifier = Modifier.size(16.dp),
            )
        }
        handle()
    }
    dev.lelonio.square.ui.components.TrackRow(
        title = entry.title,
        artist = entry.artist,
        artworkUrl = entry.artworkUrl,
        onClick = onPlay,
        modifier = modifier,
        durationMs = entry.durationMs,
        explicit = entry.explicit,
        download = download,
        unavailable = unavailable,
        isCurrent = entry.isCurrent,
        playing = playing,
        actions = actions,
        state = state,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = QueueRowInset,
            // The targets at the end bring their own air with them.
            end = if (entry.isCurrent) QueueRowInset else 0.dp,
            top = 11.dp,
            bottom = 11.dp,
        ),
        marks = {
            // The mark for a track somebody asked for by hand, the way every
            // queue that has one draws it: a small glyph before the name, so the
            // difference between "next in the list" and "next because I said so"
            // is visible without reading anything.
            if (entry.queued) QueueMark(PhosphorIcons.Regular.Queue, stringResource(R.string.queued))
            // Smart Shuffle's recommendation, marked as Spotify marks it (S7).
            if (entry.recommended) QueueMark(PhosphorIcons.Regular.Sparkle, stringResource(R.string.soloist_recommended))
        },
        // Not on the track being played: taking that one out is a
        // different act — it is a skip — and it already has a button.
        trailing = waiting.takeUnless { entry.isCurrent },
    )
}

@Composable
private fun QueueMark(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String) {
    Icon(
        icon,
        contentDescription = name,
        tint = dev.lelonio.square.ui.theme.accentShape,
        modifier = Modifier.padding(end = 5.dp).size(13.dp),
    )
}

/**
 * The grip: six dots drawn small, inside a target the size of a finger.
 *
 * A drag starts on the grip alone, because the row itself is a button and a list that
 * reorders when you meant to play something is worse than one that does not reorder at all.
 * Lifted at the first touch, with no wait: this list is inside a panel that is itself dragged
 * open and shut, and half a second of holding still is half a second of the panel wondering
 * whether it is being closed.
 */
@Composable
internal fun QueueHandle(modifier: Modifier = Modifier, takesEdits: Boolean = true) {
    Box(
        modifier.size(QueueTouchTarget),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            PhosphorIcons.Regular.DotsSixVertical,
            // Named by the engine's handle; in the still there is nobody to hear it.
            contentDescription = null,
            tint = editInk(takesEdits),
            modifier = Modifier.size(QueueHandleGlyph),
        )
    }
}

/** The ink of the two things at the end of a row, and of the same two while they cannot be used. */
@Composable
private fun editInk(takesEdits: Boolean): Color {
    val ink = GlassInkDim
    val share by animateFloatAsState(if (takesEdits) 1f else OutOfUse, FluidMotion.crossFade(200), label = "queue-edits")
    return ink.copy(alpha = ink.alpha * share)
}

/**
 * A button of a row that cannot be used now. TalkBack finds it where it was, off, with the reason the player gives over
 * the cover as well; and a finger on it is not a finger on the row, which would play the song.
 */
@Composable
private fun Modifier.outOfUse(name: String? = null): Modifier {
    val why = stringResource(R.string.soloist_controls_reconnecting)
    return this
        .semantics(mergeDescendants = true) {
            if (name != null) contentDescription = name
            role = androidx.compose.ui.semantics.Role.Button
            stateDescription = why
            disabled()
        }
        .pointerInput(Unit) { detectTapGestures { } }
}

/** How much is left of the ink of something out of use, as everywhere in the app. */
private const val OutOfUse = 0.38f

/** From the row's edge to its cover, and to whatever has to line up with it. */
private val QueueRowInset = 12.dp

/** The glyph on the grip. What a finger presses is [QueueTouchTarget]. */
private val QueueHandleGlyph = 22.dp

/** What a finger is given for the two things at the end of a row. */
private val QueueTouchTarget = 48.dp

/** How long a row put down waits for the queue to say so before going back to what the queue says. */
private const val QueueAnswerMs = 2_500L

@Composable
internal fun EmptyPanel(message: String) {
    // A quiet line in the middle of the glass, as it was. `FluidEmptyState` without an
    // illustration sets a single line as a bold title flush left, over a cover (see the
    // components report, «Ritocchi dopo la revisione»).
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = GlassInkDim,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
    }
}
