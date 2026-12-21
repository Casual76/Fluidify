package dev.pampa.fluidify.wear.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.playback.PlaybackControls
import kotlinx.coroutines.launch

/**
 * Puts a song, by its uri, after the one playing: from the song's options and from a long press on
 * a song's row. Provided at the root, so the answer is still heard when the screen that asked has
 * been swiped away. Null where nothing provides it: the rows then have no long press.
 */
val LocalAddToQueue = staticCompositionLocalOf<((uri: String) -> Unit)?> { null }

/**
 * What [LocalAddToQueue] does: asks [controls], and says "added" on [notice] only once the player
 * has said it took the song. A failure says itself, through [PlaybackControls.errors]. The same
 * song asked for again before the answer is the same request.
 */
@Composable
fun rememberAddToQueue(controls: PlaybackControls, notice: NoticeSink): (uri: String) -> Unit {
    val scope = rememberCoroutineScope()
    val haptics = LocalFluidHaptics.current
    val added by rememberUpdatedState(stringResource(R.string.orologio_added_to_queue))
    return remember(controls, notice, haptics) {
        val asked = mutableSetOf<String>()
        val add: (String) -> Unit = { uri ->
            if (asked.add(uri)) scope.launch {
                try {
                    if (controls.addToQueue(uri)) {
                        haptics.play(FluidHapticEvent.Confirm)
                        notice.show(added, failure = false)
                    }
                } finally {
                    asked -= uri
                }
            }
        }
        add
    }
}

/** Only songs: the phone looks them up in Spotify's catalogue before queueing them. */
fun canQueue(uri: String?): Boolean = uri?.startsWith("spotify:track:") == true

/** The long press of a row about the song [uri], or null when it has none. */
class SongRowActions(val modifier: Modifier, val onLongClick: (() -> Unit)?)

/** "Add to queue" for a song's row: the long press, and the same thing by name for TalkBack. */
@Composable
fun songRowActions(uri: String): SongRowActions {
    val add = LocalAddToQueue.current?.takeIf { canQueue(uri) } ?: return SongRowActions(Modifier, null)
    val label = stringResource(R.string.orologio_add_to_queue)
    return SongRowActions(
        modifier = Modifier.semantics {
            customActions = listOf(CustomAccessibilityAction(label) { add(uri); true })
        },
        onLongClick = { add(uri) },
    )
}
