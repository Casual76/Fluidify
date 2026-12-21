package dev.pampa.fluidify.wear.ui.sheets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.pampa.fluidify.wear.ui.common.WatchRow
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.playback.PlaybackControls
import dev.pampa.fluidify.wear.protocol.SleepInfo
import dev.pampa.fluidify.wear.ui.theme.WearDimens
import dev.pampa.fluidify.wear.ui.common.WatchList
import java.text.DateFormat
import java.util.Date

/** When the timer stops the music: "at 23:40", "at the end of the song". Null when it does not say. */
@Composable
internal fun sleepSummary(sleep: SleepInfo): String? = when {
    sleep.atTrackEnd -> stringResource(R.string.sleep_at_track_end)
    else -> sleep.endsAtEpochMs?.let { at ->
        stringResource(R.string.sleep_ends_at, DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(at)))
    }
}

/** The phone's sleep timer, from the wrist: stop in N minutes, at the end of the song, or not. */
@Composable
fun SleepScreen(controls: PlaybackControls, onSet: () -> Unit) {
    val now by controls.nowPlaying.collectAsStateWithLifecycle()
    val sleep = now.snapshot?.sleep
    WatchList(title = stringResource(R.string.orologio_name_sleep_timer)) {
        if (sleep != null) {
            item {
                WatchRow(
                    title = stringResource(R.string.orologio_name_sleep_cancel),
                    subtitle = sleepSummary(sleep),
                    subtitleMaxLines = WearDimens.ExplanationLines,
                    onClick = {
                        controls.sleep(cancel = true)
                        onSet()
                    },
                )
            }
        }
        listOf(5, 15, 30, 45, 60).forEach { minutes ->
            item(key = "m$minutes") {
                WatchRow(
                    title = stringResource(R.string.sleep_minutes, minutes),
                    onClick = {
                        controls.sleep(minutes = minutes)
                        onSet()
                    },
                )
            }
        }
        item {
            WatchRow(
                title = stringResource(R.string.sleep_at_track_end),
                onClick = {
                    controls.sleep(atTrackEnd = true)
                    onSet()
                },
            )
        }
    }
}
