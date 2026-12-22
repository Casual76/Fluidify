package dev.pampa.fluidify.wear.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import dev.antigravity.fluidengine.wear.components.FluidWearConfirmDialog
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.playback.PlaybackControls
import dev.pampa.fluidify.wear.protocol.TrackInfo

/**
 * What the heart does, wherever it is — the player, the cover page, the tile.
 *
 * Putting a song in Liked Songs is one tap and done: it is what the heart is for, and easily
 * undone. Taking it out asks first ([UnlikeDialog]): on a watch a heart is a thumb's width from the
 * queue and the output, and a song dropped from the library by a stray tap is a song the listener
 * may not notice is gone until they look for it.
 */
class LikeActions(
    private val controls: PlaybackControls,
    /** Asks the listener to confirm taking the like back: shows [UnlikeDialog]. */
    private val confirmUnlike: () -> Unit,
) {
    /** The heart pressed while the song is [liked] or not. */
    fun toggle(liked: Boolean) {
        if (liked) confirmUnlike() else controls.setLiked(true)
    }
}

/** Only songs are liked: an episode or a file on the phone has no place in Liked Songs. */
fun TrackInfo?.likeable(): Boolean = this?.uri?.startsWith("spotify:track:") == true

/**
 * "Remove the like?", with the song's name under it on one line.
 *
 * Short on purpose, and with no picture: on a 192 dp watch the full name of the playlist took three
 * lines, and the two answers, which are the point of the question, were cut by the bottom edge.
 */
@Composable
fun UnlikeDialog(
    visible: Boolean,
    title: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    FluidWearConfirmDialog(
        show = visible,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.orologio_unlike_question),
        onConfirm = onConfirm,
        text = title?.takeIf { it.isNotEmpty() }?.let { oneLine(it) },
    )
}

/** [text] as much as fits one line of the dialog, which wraps what it is given and has no limit. */
@Composable
private fun oneLine(text: String): String {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodySmall
    val width = with(LocalDensity.current) { (LocalConfiguration.current.screenWidthDp.dp - DialogSides).roundToPx() }
    return remember(text, style, width, measurer) {
        fun fits(line: String) = measurer.measure(line, style, softWrap = false, maxLines = 1).size.width <= width
        if (fits(text)) text else (text.length - 1 downTo 1).asSequence()
            .map { text.take(it).trimEnd() + "\u2026" }.firstOrNull(::fits) ?: text
    }
}

/** What the engine's dialog keeps free on its two sides together. */
private val DialogSides = 48.dp
