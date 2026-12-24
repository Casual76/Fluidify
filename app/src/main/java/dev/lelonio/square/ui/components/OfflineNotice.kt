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
 * A line saying the app is offline, and why, on the page of a playlist, an album or an artist: in the same words, and
 * at the same moment, as Home and the Library ([PagesLine]).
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
internal fun OfflineNotice(
    modifier: Modifier = Modifier,
    /** Android's word; see `networkPresence`. */
    network: Boolean = true,
    /** There are songs of Spotify's on the page: with none, it says by itself why. */
    kept: Boolean = true,
    /** The songs are the first ones and not all of them. */
    incomplete: Boolean = false,
    onTurnOff: () -> Unit = {},
    onRetry: () -> Unit = {},
) {
    val reason by OfflineMode.reason.collectAsStateWithLifecycle()
    val line = rememberPagesLine(when {
        reason == OfflineMode.Reason.MANUAL -> PagesLine.MANUAL
        incomplete -> PagesLine.INCOMPLETE
        reason == OfflineMode.Reason.SLOW -> PagesLine.SLOW
        reason == null || !kept -> null
        else -> if (network) PagesLine.SILENT else PagesLine.LAST_SEEN
    })
    // The song on now waits for the network and starts again by itself: said first, it is what is
    // happening to the music the listener is not hearing. In the words, and at the moment, of the player.
    val said by NetworkWait.line.collectAsStateWithLifecycle()
    val waiting = said == NetworkWait.Line.NETWORK

    val shown = line?.takeIf { it == PagesLine.MANUAL || !waiting }
    // What is on its way out keeps its words while it goes.
    var last by remember { mutableStateOf(shown) }
    if (shown != null || waiting) last = shown
    AnimatedVisibility(
        visible = shown != null || waiting,
        enter = fadeIn(FluidMotion.fadeIn()) + expandVertically(FluidMotion.intSize()),
        exit = fadeOut(FluidMotion.fadeOut()) + shrinkVertically(FluidMotion.intSize()),
        modifier = modifier,
    ) {
        val now = last
        // The engine's inline message. Only touchable when there is something a tap can do:
        // offline because the network is gone is not something to be talked out of.
        FluidInlineMessage(
            glass = true,
            message = stringResource(now?.words ?: NetworkWait.Line.NETWORK.words),
            tone = FluidTone.Neutral,
            // How to undo it is said, and not only possible: the notice took the tap and nobody knew.
            action = now?.action?.let { stringResource(it) },
            onClick = now?.tap(onRetry, onTurnOff),
            leading = {
                Icon(PhosphorIcons.Regular.CloudSlash, contentDescription = null, modifier = Modifier.size(16.dp))
            },
            modifier = Modifier.padding(horizontal = PageMargin, vertical = 6.dp),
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
    LAST_SEEN(R.string.senza_rete_ultima),
    /** There is a network, and Spotify is not at the other end of it. */
    SILENT(R.string.senza_rete_non_risponde, R.string.retry),
    /** Nothing was kept of the library: the downloads stand in for it. */
    DOWNLOADS(R.string.library_offline, R.string.library_offline_action),
    /** Only of an open playlist: the reading stopped half way, and starts again by itself when it can. */
    INCOMPLETE(R.string.senza_rete_incompleto),
    ;

    /** A doorway is over before there is anything to say; «Spotify is not answering» needs longer to be true. */
    internal val graceMs: Long get() = when (this) {
        MANUAL, SLOW, DOWNLOADS, INCOMPLETE -> 0L
        LAST_SEEN -> 2_000L
        SILENT -> 8_000L
    }

    internal fun tap(onRetry: () -> Unit, onLeaveOffline: () -> Unit): (() -> Unit)? = when (this) {
        MANUAL -> onLeaveOffline
        SILENT, DOWNLOADS -> onRetry
        else -> null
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
        // With rows as Spotify has them there is nothing to say, whatever Android thinks of the network.
        !ready.stale -> null
        network -> PagesLine.SILENT
        else -> PagesLine.LAST_SEEN
    }
}

/** [pagesLine], once it has been true for long enough to be worth saying. */
@Composable
internal fun rememberPagesLine(state: MainViewModel.UiState, reason: OfflineMode.Reason?, network: Boolean): PagesLine? =
    rememberPagesLine(pagesLine(state, reason, network))

@Composable
private fun rememberPagesLine(line: PagesLine?): PagesLine? {
    var said by remember { mutableStateOf(line?.takeIf { it.graceMs == 0L }) }
    LaunchedEffect(line) {
        // One line giving way to another does not leave a gap between them; «Spotify is not answering» does. Android's
        // word comes back seconds before the engine has its session again: «no network» is over by then, and that
        // Spotify is silent is not true yet.
        if (line == PagesLine.SILENT) said = null
        if (line != null && said == null) delay(line.graceMs)
        said = line
    }
    return said.takeIf { line != null && (it == line || line != PagesLine.SILENT) }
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
            onClick = shown.tap(onRetry, onLeaveOffline),
            leading = {
                Icon(PhosphorIcons.Regular.CloudSlash, contentDescription = null, modifier = Modifier.size(18.dp))
            },
            modifier = Modifier.padding(bottom = 10.dp),
        )
    }
}
