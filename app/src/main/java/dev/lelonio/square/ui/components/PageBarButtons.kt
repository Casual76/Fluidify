package dev.lelonio.square.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidCollapseScroll
import dev.antigravity.fluidengine.ui.fluid.FluidCollapsingTopBar
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidTitleCollapse
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarScope
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.lelonio.square.ui.theme.LocalPageEndInset
import dev.lelonio.square.ui.theme.LocalPagePanelMoving
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/*
 * The buttons at the top of a page, as the engine's one bar wants them: declared, not drawn.
 *
 * The rule behind it (Alessio, 17/12/2026, docs/piano-4.0/MORPH-TASTI.md): a button never turns up out of nowhere.
 * Every page hands its buttons to the same bar, the one of the page host, and the bar turns the buttons of one page, or
 * of one state, into those of the next: what both have stays where it is, what is new comes out of its neighbour
 * through a neck of glass, and what goes is taken back in. For that to happen a button needs the same id wherever it is
 * the same button, and a neighbour to be born from.
 */

/** Who a button is, from one page to the next. The same button has the same id on every page that shows it. */
internal object PageBarIds {
    const val Account = "app.account"
    const val Friends = "app.friends"
    const val NewPlaylist = "library.new-playlist"
    const val Layout = "library.layout"
    const val Share = "record.share"
    const val More = "record.more"
    const val Search = "record.search"
    const val Shuffle = "record.shuffle"
    const val Download = "record.download"
    const val Play = "record.play"
    const val PanelRoom = "app.panel-room"
}

/**
 * The buttons of a page that draws its own title: the home's mark, a record's cover and name.
 *
 * The engine's collapsing bar with its title and its band of glass left out. The band follows the scroll it is given,
 * and the one given here never moves: these two pages already have a top of their own, and a second veil over it would
 * blur the very thing the page put there. What is kept is everything about the buttons: their glass, what it samples
 * ([backdrop]), the side it takes over a light or a dark picture, and the way they become the next page's.
 *
 * @param backdrop what is under the buttons, recorded without them.
 * @param onTapTop a tap on the bar between the buttons: the top of the page, as on every other page.
 */
@Composable
internal fun PageBarButtons(
    backdrop: GlassBackdropState,
    onTapTop: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    buttons: FluidToolbarScope.() -> Unit,
) {
    val room = rememberPanelRoom()
    val tapTop by rememberUpdatedState(onTapTop)
    FluidCollapsingTopBar(
        title = "",
        collapse = rememberFluidTitleCollapse(title = "", scroll = remember { StillScroll() }),
        backdrop = backdrop,
        modifier = modifier,
        onBack = onBack,
        onTapTitle = { tapTop() },
        toolbar = {
            title(FluidToolbarTitleMode.None)
            buttons()
            panelRoom(room)
        },
    )
}

/** A page whose bar has no band of glass of its own: nothing ever scrolls under it, as far as the bar knows. */
private class StillScroll : FluidCollapseScroll {
    override val firstVisibleItemIndex: Int get() = 0
    override val firstVisibleItemScrollOffset: Int get() = 0
    override val hasItems: Boolean get() = true
    override suspend fun scrollToTop() = Unit
}

/**
 * The account's picture, the way into the settings, fixed at the end of the bar.
 *
 * On the home and in the library alike, which is what makes it the neighbour the library's own buttons are born from.
 */
internal fun FluidToolbarScope.accountButton(name: String, avatarUrl: String?, label: String, onClick: () -> Unit) {
    item(
        id = PageBarIds.Account,
        label = label,
        placement = FluidToolbarPlacement.PinnedTrailing,
        onClick = onClick,
    ) {
        Artwork(
            url = avatarUrl,
            title = name,
            profile = true,
            modifier = Modifier.size(AccountPicture),
            corner = AccountPicture / 2,
            decodeSize = AccountPicture,
        )
    }
}

/**
 * How much of the bar's end the now-playing panel takes, once it has stopped moving.
 *
 * To the bar this room is a change of state like any other, and every change is a journey: followed
 * step by step under a finger, the journeys started over at every frame, and the buttons came apart
 * from their glass and ran into each other. So it waits for the number to stand still. The panel
 * is drawn over the bar and covers what it reaches in the meantime.
 */
@Composable
internal fun rememberPanelRoom(): Dp {
    val now = LocalPageEndInset.current
    val moving by rememberUpdatedState(LocalPagePanelMoving.current)
    var settled by remember { mutableStateOf(now) }
    LaunchedEffect(now) {
        if (now == settled) return@LaunchedEffect
        // However slowly: a finger that barely moves is not a panel standing still.
        snapshotFlow { moving() }.first { !it }
        delay(PanelStillMs)
        settled = now
    }
    return settled
}

/** How long the panel's width has to hold before the bar makes room for it. */
private const val PanelStillMs = 140L

/**
 * The room the now-playing panel takes at the end of a wide window, kept clear by the bar.
 *
 * The bar belongs to the host and runs the width of the window, so a button at its end would be under the panel with no
 * way to reach it. The engine drops a space that has no button after it, so the space is an element: nothing to see
 * (no glass), nothing to press, and pinned outside everything else. Nothing at all where there is no panel.
 */
internal fun FluidToolbarScope.panelRoom(room: Dp) {
    if (room <= BarGroupGap) return
    group(PageBarIds.PanelRoom, placement = FluidToolbarPlacement.PinnedTrailing, sharedBackground = false) {
        item(id = "${PageBarIds.PanelRoom}.space", width = room - BarGroupGap) { Box(Modifier.fillMaxSize()) }
    }
}

/** The engine bar's own measures (`FluidMetrics`, toolbar.md): the edge, one round button, the gap between two. */
internal val BarEdge = 16.dp
internal val BarLens = 46.dp
internal val BarGroupGap = 12.dp

/** The picture inside its button: a thin ring of glass is left around it. */
private val AccountPicture = 38.dp
