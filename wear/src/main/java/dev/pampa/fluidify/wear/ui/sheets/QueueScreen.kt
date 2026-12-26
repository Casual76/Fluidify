package dev.pampa.fluidify.wear.ui.sheets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.Text
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.MusicNote
import dev.pampa.fluidify.wear.ui.common.WatchRow
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.link.ArtStore
import dev.pampa.fluidify.wear.playback.PlaybackControls
import dev.pampa.fluidify.wear.protocol.QueueWindow
import dev.pampa.fluidify.wear.ui.common.Thumb
import dev.pampa.fluidify.wear.ui.common.WatchList
import dev.pampa.fluidify.wear.ui.common.failedRow
import dev.pampa.fluidify.wear.ui.common.staleRow
import dev.antigravity.fluidengine.wear.components.loadingItem
import dev.antigravity.fluidengine.wear.components.noticeItem
import kotlinx.coroutines.delay

/** How many times more the queue is asked for while it is not that of the song playing, and how far apart. */
private const val Rereads = 4
private const val RereadMs = 500L

/**
 * What plays next, asked of the phone when the screen opens and at every song. A tap jumps there.
 *
 * Read-only on purpose: reordering a queue with a finger on a 200 dp circle is
 * the kind of thing that works in a demo and nowhere else, and the phone does it
 * well.
 */
@Composable
fun QueueScreen(
    controls: PlaybackControls,
    art: ArtStore,
    load: suspend () -> Result<QueueWindow>,
    onPlayed: () -> Unit,
) {
    var window by remember { mutableStateOf<QueueWindow?>(null) }
    /** It could not be read, or it is not that of the song playing, however many times it is asked for. */
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    // The song and whose player it is on, not the snapshot a second that carries them. Read once, the window went on
    // calling «now playing» a song that was over, and the one that had begun was still among the next. The row as well,
    // which only the watch's own player says: between two copies of a song in a row nothing else changes.
    val nowState = controls.nowPlaying.collectAsStateWithLifecycle()
    val playingNow by remember(controls) { derivedStateOf { nowState.value.run { snapshot?.let { Triple(it.source, it.track?.uri, queueIndex) } } } }
    LaunchedEffect(attempt, playingNow) {
        failed = false
        // A skip shows the next song at the press, before the phone has made it (PhoneRemote.next): asked that soon, the
        // phone still answers with the queue of the song before, and its word that the song is the new one changes
        // nothing here. So the two have to agree, or it is asked again; an empty one too, with a song playing. For a moment
        // only, because a phone that shows another device may never say the same: what there is is then said to be old.
        for (attemptsLeft in Rereads downTo 0) {
            val answer = load().getOrElse {
                failed = true
                return@LaunchedEffect
            }
            window = answer
            val playing = playingNow?.second
            if (playing == null || answer.items.any { it.index == answer.currentIndex && it.uri == playing }) return@LaunchedEffect
            if (attemptsLeft > 0) delay(RereadMs)
        }
        failed = true
    }
    val loadingText = stringResource(R.string.loading)
    val failedText = dev.pampa.fluidify.wear.ui.browse.phoneFailedText()
    val retryText = stringResource(R.string.retry)
    val emptyText = stringResource(R.string.queue_empty)
    val staleText = stringResource(R.string.not_updated)
    WatchList(title = stringResource(R.string.queue)) {
        val current = window
        when {
            current == null && failed -> failedRow(failedText, retryText) { attempt++ }
            current == null -> loadingItem(loadingText)
            // Said to be empty only with nothing playing: with a song on, it is asked again, and then nobody knows.
            current.items.isEmpty() -> when {
                failed -> staleRow(staleText, retryText) { attempt++ }
                playingNow?.second != null -> loadingItem(loadingText)
                else -> noticeItem(emptyText)
            }
            else -> {
                // What is playing, then what comes after it. The songs already played stay out:
                // the window carries a few for the phone's sake, and on a watch they are only
                // rows to scroll past before reaching the point of the screen.
                val playing = current.items.firstOrNull { it.index == current.currentIndex }
                // After the current one in the order given, which is the order of play: with
                // shuffle on, that is not the order of the list.
                val upcoming = current.items.dropWhile { it.index != current.currentIndex }.drop(1)
                    .ifEmpty { current.items.filter { it.index > current.currentIndex && playing == null } }
                if (failed) staleRow(staleText, retryText) { attempt++ }
                if (playing != null) {
                    item { ListSubHeader { Text(stringResource(R.string.now_playing)) } }
                    item(key = "q${playing.index}") {
                        WatchRow(
                            title = playing.title,
                            subtitle = playing.artist,
                            selected = true,
                            onClick = onPlayed,
                            leading = { Thumb(playing.artKey, playing.artUrl, art, PhosphorIcons.Regular.MusicNote) },
                        )
                    }
                }
                if (upcoming.isNotEmpty()) {
                    item { ListSubHeader { Text(stringResource(R.string.up_next)) } }
                    upcoming.forEach { entry ->
                        item(key = "q${entry.index}") {
                            WatchRow(
                                title = entry.title,
                                subtitle = entry.artist,
                                onClick = {
                                    controls.playQueueIndex(entry.index, entry.uri)
                                    onPlayed()
                                },
                                leading = { Thumb(entry.artKey, entry.artUrl, art, PhosphorIcons.Regular.MusicNote) },
                            )
                        }
                    }
                }
            }
        }
    }
}
