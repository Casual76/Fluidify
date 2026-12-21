package dev.pampa.fluidify.wear.ui.sheets

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.Icon
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Disc
import com.adamglin.phosphoricons.regular.Headphones
import com.adamglin.phosphoricons.regular.ListPlus
import com.adamglin.phosphoricons.regular.Plus
import com.adamglin.phosphoricons.regular.Queue
import com.adamglin.phosphoricons.regular.Radio
import com.adamglin.phosphoricons.regular.Timer
import com.adamglin.phosphoricons.regular.User
import dev.antigravity.fluidengine.wear.components.FluidWearListRow
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.playback.PlaybackControls
import dev.antigravity.fluidengine.wear.components.FluidWearList
import dev.antigravity.fluidengine.wear.components.noticeItem
import dev.pampa.fluidify.wear.ui.common.LocalAddToQueue
import dev.pampa.fluidify.wear.ui.common.canQueue
import dev.pampa.fluidify.wear.ui.player.playerNotice
import dev.pampa.fluidify.wear.ui.player.rememberAirPodsBatteryModel
import dev.pampa.fluidify.wear.ui.theme.WearDimens

/**
 * Spotify's "essentials" for the song on screen: its queue, the sleep timer, a
 * radio from it, and the way to its artist and album. Opened by tapping the
 * title. What is wrong, when something is, comes first and in full.
 */
@Composable
fun EssentialsScreen(
    controls: PlaybackControls,
    onQueue: () -> Unit,
    onSleep: () -> Unit,
    onOpenContext: (uri: String, title: String) -> Unit,
    onRadio: () -> Unit,
    onAddToPlaylist: () -> Unit = {},
    onAirPodsBattery: (() -> Unit)? = null,
    /** What the player says of the watch's own playback: repeated here in full, with the phone's. */
    status: String? = null,
) {
    val now by controls.nowPlaying.collectAsStateWithLifecycle()
    val track = now.snapshot?.track
    val notice = playerNotice(status, now.link)
    val hasBattery = rememberAirPodsBatteryModel(controls).available
    val addToQueue = LocalAddToQueue.current
    FluidWearList(title = track?.title ?: stringResource(R.string.more)) {
        // The player has one short line for it, and a press on that line leads here.
        notice?.let { noticeItem(it) }
        item {
            FluidWearListRow(
                title = stringResource(R.string.queue),
                titleMaxLines = WearDimens.NameLines,
                onClick = onQueue,
                leading = { Icon(PhosphorIcons.Regular.Queue, contentDescription = null, modifier = Modifier.size(WearDimens.ListIcon)) },
            )
        }
        item {
            FluidWearListRow(
                title = stringResource(R.string.sleep_timer),
                titleMaxLines = WearDimens.NameLines,
                onClick = onSleep,
                leading = { Icon(PhosphorIcons.Regular.Timer, contentDescription = null, modifier = Modifier.size(WearDimens.ListIcon)) },
            )
        }
        if (canQueue(track?.uri)) {
            if (addToQueue != null) item(key = "add-to-queue") {
                FluidWearListRow(
                    title = stringResource(R.string.orologio_add_to_queue),
                    titleMaxLines = WearDimens.NameLines,
                    onClick = { track?.uri?.let(addToQueue) },
                    leading = { Icon(PhosphorIcons.Regular.Plus, contentDescription = null, modifier = Modifier.size(WearDimens.ListIcon)) },
                )
            }
            item {
                FluidWearListRow(
                    title = stringResource(R.string.add_to_playlist),
                    titleMaxLines = WearDimens.NameLines,
                    onClick = onAddToPlaylist,
                    leading = { Icon(PhosphorIcons.Regular.ListPlus, contentDescription = null, modifier = Modifier.size(WearDimens.ListIcon)) },
                )
            }
            item {
                FluidWearListRow(
                    title = stringResource(R.string.radio),
                    titleMaxLines = WearDimens.NameLines,
                    onClick = {
                        controls.startRadio()
                        onRadio()
                    },
                    leading = { Icon(PhosphorIcons.Regular.Radio, contentDescription = null, modifier = Modifier.size(WearDimens.ListIcon)) },
                )
            }
        }
        track?.artistUri?.let { artist ->
            item {
                FluidWearListRow(
                    title = stringResource(R.string.go_to_artist),
                    titleMaxLines = WearDimens.NameLines,
                    subtitle = track.artist,
                    onClick = { onOpenContext(artist, track.artist) },
                    leading = { Icon(PhosphorIcons.Regular.User, contentDescription = null, modifier = Modifier.size(WearDimens.ListIcon)) },
                )
            }
        }
        track?.albumUri?.let { album ->
            item {
                FluidWearListRow(
                    title = stringResource(R.string.go_to_album),
                    titleMaxLines = WearDimens.NameLines,
                    subtitle = track.album,
                    onClick = { onOpenContext(album, track.album.orEmpty()) },
                    leading = { Icon(PhosphorIcons.Regular.Disc, contentDescription = null, modifier = Modifier.size(WearDimens.ListIcon)) },
                )
            }
        }
        // Last, and only when the phone has a reading: most people have no AirPods.
        if (onAirPodsBattery != null && hasBattery) {
            item(key = "airpods-battery") {
                FluidWearListRow(
                    title = stringResource(R.string.orologio_battery_airpods),
                    titleMaxLines = WearDimens.NameLines,
                    onClick = onAirPodsBattery,
                    leading = { Icon(PhosphorIcons.Regular.Headphones, contentDescription = null, modifier = Modifier.size(WearDimens.ListIcon)) },
                )
            }
        }
    }
}
