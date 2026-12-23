package dev.lelonio.square.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CloudSlash
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.lelonio.square.R
import dev.lelonio.square.playback.NetworkWait
import dev.lelonio.square.playback.OfflineMode
import dev.lelonio.square.ui.MainViewModel
import kotlinx.coroutines.delay

/**
 * A line saying the app is offline, and why.
 *
 * Present rather than modal on purpose. Offline is a state the listener browses
 * in for as long as it lasts, not an error to acknowledge, and a dialog in the
 * way of a library that still works would be the wrong shape entirely.
 *
 * Saying *why* is the whole point of it. "No connection", "the connection is
 * worse than your downloads" and "you turned this on" call for three different
 * things from the person reading, and an app that only says "offline" leaves
 * them to guess which one they are in.
 */
@Composable
fun OfflineNotice(modifier: Modifier = Modifier, onTurnOff: () -> Unit = {}) {
    val reason by OfflineMode.reason.collectAsStateWithLifecycle()
    // The song on now waits for the network and starts again by itself: said first, it is what is
    // happening to the music the listener is not hearing. In the words, and at the moment, of the player.
    val said by NetworkWait.line.collectAsStateWithLifecycle()
    val waiting = said == NetworkWait.Line.NETWORK

    AnimatedVisibility(
        visible = reason != null || waiting,
        enter = fadeIn(FluidMotion.fadeIn()) + expandVertically(FluidMotion.intSize()),
        exit = fadeOut(FluidMotion.fadeOut()) + shrinkVertically(FluidMotion.intSize()),
        modifier = modifier,
    ) {
        val manual = reason == OfflineMode.Reason.MANUAL
        // The engine's inline message. Only touchable when there is something a tap can do:
        // offline because the network is gone is not something to be talked out of.
        FluidInlineMessage(
            glass = true,
            message = stringResource(
                when {
                    manual -> R.string.offline_banner_manual
                    waiting -> NetworkWait.Line.NETWORK.words
                    reason == OfflineMode.Reason.SLOW -> R.string.offline_banner_slow
                    else -> R.string.offline_banner_no_network
                },
            ),
            tone = FluidTone.Neutral,
            // How to undo it is said, and not only possible: the notice took the tap and nobody knew.
            action = if (manual) stringResource(R.string.senza_rete_torna_online) else null,
            onClick = if (manual) onTurnOff else null,
            leading = {
                Icon(PhosphorIcons.Regular.CloudSlash, contentDescription = null, modifier = Modifier.size(16.dp))
            },
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
        )
    }
}

/**
 * What Home and the Library say above their rows while Spotify cannot be asked. One line, never in their place.
 *
 * «Waiting for the network» is never one of them: those are the music's words ([NetworkWait.line]), and the music may
 * well be playing, from the phone, while the pages are old.
 */
enum class PagesLine(@StringRes val words: Int, @StringRes val action: Int? = null) {
    /** The listener's own switch, and the way back from it. */
    MANUAL(R.string.offline_banner_manual, R.string.senza_rete_torna_online),
    SLOW(R.string.offline_banner_slow),
    /** The rows are all here and up to date: it is only that nothing new will come. */
    NO_NETWORK(R.string.offline_banner_no_network),
    LAST_SEEN(R.string.senza_rete_ultima),
    /** There is a network, and Spotify is not at the other end of it. */
    SILENT(R.string.senza_rete_non_risponde, R.string.retry),
    /** Nothing was kept of the library: the downloads stand in for it. */
    DOWNLOADS(R.string.library_offline, R.string.library_offline_action),
    ;

    /** A doorway is over before there is anything to say; «Spotify is not answering» needs longer to be true. */
    internal val graceMs: Long get() = when (this) {
        MANUAL, SLOW, DOWNLOADS -> 0L
        NO_NETWORK, LAST_SEEN -> 2_000L
        SILENT -> 8_000L
    }
}

internal fun pagesLine(
    state: MainViewModel.UiState,
    reason: OfflineMode.Reason? = null,
    /** Android's word; see `networkPresence`. */
    network: Boolean = true,
): PagesLine? {
    val ready = state as? MainViewModel.UiState.Ready ?: return null
    return when {
        reason == OfflineMode.Reason.MANUAL -> PagesLine.MANUAL
        ready.offline -> PagesLine.DOWNLOADS
        reason == OfflineMode.Reason.SLOW -> PagesLine.SLOW
        !network -> if (ready.stale) PagesLine.LAST_SEEN else PagesLine.NO_NETWORK
        ready.stale -> PagesLine.SILENT
        else -> null
    }
}

/** [pagesLine], once it has been true for long enough to be worth saying. */
@Composable
internal fun rememberPagesLine(state: MainViewModel.UiState, reason: OfflineMode.Reason?, network: Boolean): PagesLine? {
    val line = pagesLine(state, reason, network)
    var said by remember { mutableStateOf(line?.takeIf { it.graceMs == 0L }) }
    LaunchedEffect(line) {
        // One line giving way to another does not leave a gap between them.
        if (line != null && said == null) delay(line.graceMs)
        said = line
    }
    return said.takeIf { line != null }
}

/** The line itself, part of the page: it scrolls with it and covers nothing. */
@Composable
internal fun PagesNotice(line: PagesLine?, onRetry: () -> Unit, onLeaveOffline: () -> Unit, modifier: Modifier = Modifier) {
    // What is on its way out keeps its words while it goes.
    var last by remember { mutableStateOf(line) }
    if (line != null) last = line
    AnimatedVisibility(
        visible = line != null,
        enter = fadeIn(FluidMotion.fadeIn()) + expandVertically(FluidMotion.intSize()),
        exit = fadeOut(FluidMotion.fadeOut()) + shrinkVertically(FluidMotion.intSize()),
        modifier = modifier,
    ) {
        val shown = last ?: return@AnimatedVisibility
        FluidInlineMessage(
            glass = true,
            message = stringResource(shown.words),
            action = shown.action?.let { stringResource(it) },
            tone = FluidTone.Neutral,
            onClick = when (shown) {
                PagesLine.MANUAL -> onLeaveOffline
                PagesLine.SILENT, PagesLine.DOWNLOADS -> onRetry
                else -> null
            },
            leading = {
                Icon(PhosphorIcons.Regular.CloudSlash, contentDescription = null, modifier = Modifier.size(18.dp))
            },
            modifier = Modifier.padding(bottom = 10.dp),
        )
    }
}
