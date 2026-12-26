package dev.pampa.fluidify.wear.ui.common

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.material3.Icon
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.ArrowClockwise
import dev.antigravity.fluidengine.wear.components.FluidWearList
import dev.antigravity.fluidengine.wear.components.FluidWearListRow
import dev.antigravity.fluidengine.wear.components.FluidWearListScope
import dev.antigravity.fluidengine.wear.components.FluidWearToggleRow
import dev.antigravity.fluidengine.wear.components.noticeItem
import dev.antigravity.fluidengine.wear.components.rememberFluidWearListState
import dev.antigravity.fluidengine.wear.theme.FluidWearDimens
import dev.pampa.fluidify.wear.ui.theme.WearDimens

/*
 * The engine's list and rows, with what a round watch still needs of them. Every list of the app
 * goes through here, and no screen adds any of it by itself: when the engine has its own answer
 * (asked for: room at the end of a list, rows of 48 dp) this file is all there is to take away.
 */

/**
 * A list whose last row can be read: past it there is room to scroll it up to where the circle is
 * wide enough for a row that begins at the very edge of the column. Without, the rows with no icon
 * lost their first letters there ("Not now" read "ot now") with nowhere left to scroll to.
 *
 * It also opens on its title. What was kept on the watch shows first, and "not updated" comes in
 * over it when the phone does not answer: the list, holding on to the rows it had, was found
 * already scrolled by a row nobody had seen. Unless a hand has left it further down, it goes back
 * to the top: a pull to refresh, or a finger that only touched it, leaves it there.
 */
@Composable
fun WatchList(
    title: String?,
    modifier: Modifier = Modifier,
    onRefresh: (() -> Unit)? = null,
    refreshing: Boolean = false,
    titleMaxLines: Int = 2,
    state: TransformingLazyColumnState = rememberFluidWearListState(),
    content: FluidWearListScope.() -> Unit,
) {
    KeepOnTitle(state)
    val room = LocalConfiguration.current.screenHeightDp.dp * EndRoomFraction
    FluidWearList(title = title, modifier = modifier, state = state, onRefresh = onRefresh, refreshing = refreshing, titleMaxLines = titleMaxLines) {
        content()
        item(key = "end-room") { Spacer(Modifier.height(room)) }
    }
}

@Composable
private fun KeepOnTitle(state: TransformingLazyColumnState) {
    var moved by rememberSaveable { mutableStateOf(false) }
    // The list's own return to the top is a scroll too, and is not a hand.
    var returning by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        var byHand = false
        snapshotFlow { state.isScrollInProgress && !returning }.collect { scrolling ->
            // Moved for as long as the hand is on it, and then by where it was left.
            if (scrolling) moved = true else if (byHand) moved = state.canScrollBackward
            byHand = scrolling
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { !moved && !returning && state.canScrollBackward }.collect { slipped ->
            if (!slipped) return@collect
            returning = true
            try {
                state.scrollToItem(0)
            } finally {
                returning = false
            }
        }
    }
}

/** The engine's row, never less than a thumb high: two bare lines of text were 35 dp apart. */
@Composable
fun WatchRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    selected: Boolean? = null,
    subtitleMaxLines: Int = 1,
    titleMaxLines: Int = 2,
) = FluidWearListRow(
    title = title,
    modifier = modifier.heightIn(min = FluidWearDimens.MinTouchTarget),
    subtitle = subtitle,
    onClick = onClick,
    onLongClick = onLongClick,
    leading = leading,
    trailing = trailing,
    selected = selected,
    subtitleMaxLines = subtitleMaxLines,
    titleMaxLines = titleMaxLines,
)

/**
 * Why nothing came, and a way to ask again. The engine's `failedItem` and `staleItem` with a
 * [WatchRow] under them: at large text its row loses the icon, and "Retry" alone was not a thumb high.
 */
fun FluidWearListScope.failedRow(text: String, retryText: String, onRetry: () -> Unit) {
    noticeItem(text)
    item { RetryRow(retryText, subtitle = null, onRetry) }
}

/** Over a list kept from before, when asking again did not work. */
fun FluidWearListScope.staleRow(text: String, retryText: String, onRetry: () -> Unit) {
    item { RetryRow(text, subtitle = retryText, onRetry) }
}

@Composable
private fun RetryRow(title: String, subtitle: String?, onRetry: () -> Unit) = WatchRow(
    title = title,
    subtitle = subtitle,
    onClick = onRetry,
    leading = { Icon(PhosphorIcons.Regular.ArrowClockwise, contentDescription = null, modifier = Modifier.size(WearDimens.ListIcon)) },
)

/** The engine's switch, kept clear of the bar that says how far the list has scrolled. */
@Composable
fun WatchToggle(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    secondaryLabel: String? = null,
    labelMaxLines: Int = 2,
    secondaryLabelMaxLines: Int = 2,
) = FluidWearToggleRow(
    label = label,
    checked = checked,
    onCheckedChange = onCheckedChange,
    modifier = Modifier.fillMaxWidth().padding(end = ScrollBarRoom),
    secondaryLabel = secondaryLabel,
    labelMaxLines = labelMaxLines,
    secondaryLabelMaxLines = secondaryLabelMaxLines,
)

/**
 * On top of the tenth of the screen every Wear list ends with. At 192 dp the last line then stops
 * 38 dp under the middle, where the circle begins 8 dp in and the column 10; at 240, 10 and 12.
 */
private const val EndRoomFraction = 0.2f
private val ScrollBarRoom = 4.dp
