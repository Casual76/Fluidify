package dev.lelonio.square.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.ArrowClockwise
import com.adamglin.phosphoricons.regular.Desktop
import com.adamglin.phosphoricons.regular.DeviceMobile
import com.adamglin.phosphoricons.regular.SpeakerHifi
import com.adamglin.phosphoricons.regular.SpeakerHigh
import com.adamglin.phosphoricons.regular.SpeakerSimpleLow
import com.adamglin.phosphoricons.regular.Television
import com.adamglin.phosphoricons.regular.Watch
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidLoadingBlock
import dev.antigravity.fluidengine.ui.fluid.FluidSlider
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.lelonio.square.R
import dev.lelonio.square.ui.MainViewModel
import androidx.compose.runtime.LaunchedEffect
import dev.lelonio.square.ui.theme.AccentShapes

/**
 * The Spotify Connect device list.
 *
 * The list comes from the engine's cluster rather than from the Web API:
 * Spotify pushes an update to every device whenever anything changes, so a list
 * left open while playback moved corrects itself, where one that was fetched
 * goes on naming the device it was fetched about. The Web API is the fallback
 * for an account whose application can answer when the cluster has not arrived.
 *
 * Switching device is a real transfer, not a local mute: the audio moves, and
 * this app stops decoding. That is the whole point of Connect, and it is why
 * the active device is marked rather than assumed to be this one.
 *
 * Drawn without any glass of its own. It is shown inside the player's panel,
 * which is already a glass surface, and a pane of glass on each row would be
 * refracting the pane behind it.
 */
@Composable
fun DeviceList(
    state: MainViewModel.DevicesState,
    onSelect: (String) -> Unit,
    onRefresh: () -> Unit,
    onSetVolume: (String, Int) -> Unit = { _, _ -> },
    /**
     * Moves the music to the watch, which then plays it on its own. Offered while
     * the watch is not yet a Connect device in this list: once its engine runs it
     * shows up as one, and choosing it there is the same thing.
     */
    onContinueOnWatch: (() -> Unit)? = null,
) {
    Column(Modifier.padding(vertical = 12.dp)) {
        // No title. The player's own bar is already saying "Play on" over this
        // panel, and a panel that repeats its own heading reads as two panels.
        Box(
            Modifier
                .fillMaxWidth()
                .padding(end = 14.dp, bottom = 4.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            FluidGlassIconButton(
                onClick = onRefresh,
                size = 44.dp,
                backdrop = LocalFluidCanvasBackdrop.current ?: currentGlassBackdrop(),
            ) {
                Icon(
                    PhosphorIcons.Regular.ArrowClockwise,
                    contentDescription = stringResource(R.string.refresh),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        // A failed fallback refresh must not hide an addressable cluster device.
        if (state.error != null && state.devices.isNotEmpty()) {
            FluidInlineMessage(
                message = state.error,
                tone = FluidTone.Danger,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
            )
        }
        when {
            state.loading && state.devices.isEmpty() -> FluidLoadingBlock(minHeight = 96.dp)

            state.error != null && state.devices.isEmpty() -> FluidInlineMessage(
                message = state.error,
                tone = FluidTone.Danger,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
            )

            // One quiet line in the list's place, as it was: a heading in bold
            // would outweigh the sheet's own title for what is a non-event.
            state.devices.isEmpty() -> androidx.compose.material3.Text(
                stringResource(R.string.no_devices),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
            )

            else -> Column(
                Modifier
                    .heightIn(max = 340.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                // This phone at the top, always.
                //
                // Not because it is more important than a speaker, but because
                // it is the one row whose meaning depends on where it is: a
                // list that reorders itself as playback moves makes "bring it
                // back here" a different tap every time, and that tap is the
                // one made in a hurry.
                val ordered = remember(state.devices) {
                    state.devices.sortedWith(
                        compareByDescending<MainViewModel.SpotifyDevice> { it.isThisPhone }
                            .thenByDescending { it.isActive }
                            .thenBy { it.name.lowercase() },
                    )
                }
                // Whether the music is on some other device, which is what
                // makes "play here" an offer rather than a description of where
                // you already are. A phone holding a paused queue is not
                // somewhere else, and saying so sent people looking for music
                // that was under their thumb.
                val away = ordered.any { it.isActive && !it.isThisPhone }
                ordered.forEach { device ->
                    // A row is a device and not a place in the list: the one playing is always the second, and
                    // music that went to another speaker with a finger on the volume gave the finger to that one,
                    // with the level meant for the first (B-8).
                    androidx.compose.runtime.key(device.id) {
                        DeviceRow(
                            device = device,
                            switching = state.switchingTo == device.id,
                            playingAway = away,
                            volumeRefusals = state.volumeRefusals,
                            onClick = { onSelect(device.id) },
                            onSetVolume = { onSetVolume(device.id, it) },
                        )
                    }
                }
            }
        }
        if (onContinueOnWatch != null && state.devices.none { it.type.equals("smartwatch", ignoreCase = true) }) {
            FluidListRow(
                title = stringResource(R.string.continue_on_watch),
                subtitle = stringResource(R.string.continue_on_watch_note),
                leading = {
                    Icon(
                        PhosphorIcons.Regular.Watch,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                },
                leadingTile = false,
                disclosure = false,
                onClick = onContinueOnWatch,
            )
        }
        // S7: the Jam, only while Soloist plays here or the account is in one (JamSection.kt).
        JamSection()
    }
}

@Composable
private fun DeviceRow(
    device: MainViewModel.SpotifyDevice,
    /** Whether this is the row the playback is moving to right now. */
    switching: Boolean,
    /** Whether the account is playing on a device that is not this phone. */
    playingAway: Boolean,
    volumeRefusals: Int,
    onClick: () -> Unit,
    onSetVolume: (Int) -> Unit,
) {
    // For the icon of the device that is playing. Never the grey a black or a white sleeve gives: it looked switched off
    // among the others (A-11). Not for its name: that stands on the player's bare page, which is as light as the cover,
    // and written in the cover's colour it came to 2.1 to 1 (LETTORE-21-12.md).
    val accent = dev.lelonio.square.ui.actionAccent(word = true)
    val inkDim = MaterialTheme.colorScheme.onSurfaceVariant
    val subtitleText = when {
        switching -> stringResource(R.string.switching)
        device.isActive && device.isThisPhone -> stringResource(R.string.playing_here)
        device.isActive -> stringResource(R.string.now_playing)
        // The one row whose subtitle is an offer rather than a
        // description: the music is somewhere else, and this is
        // the phone in your hand.
        device.isThisPhone && playingAway -> stringResource(R.string.play_here)
        device.isThisPhone -> stringResource(R.string.this_device)
        else -> stringResource(deviceKindName(device.type))
    }

    Column {
        FluidListRow(
            title = AnnotatedString(device.name),
            subtitle = if (playingAway && device.isThisPhone) {
                AnnotatedString(subtitleText, SpanStyle(color = GlassInk))
            } else {
                AnnotatedString(subtitleText)
            },
            titleMaxLines = 1,
            subtitleMaxLines = 1,
            leading = {
                Icon(
                    iconFor(device.type),
                    contentDescription = null,
                    // The playing device is the accent's one job on this sheet:
                    // every other row has to stay legible over whatever is behind
                    // the glass.
                    tint = if (device.isActive) accent else inkDim,
                    modifier = Modifier.size(22.dp),
                )
            },
            leadingTile = false,
            disclosure = false,
            // The one piece of feedback a handover has. Moving playback takes a
            // moment, and without this the row simply sat there, so it was
            // pressed again and again.
            badge = if (switching) ({ FluidSpinner(size = 18.dp, color = inkDim) }) else null,
            onClick = if (!device.isActive && !switching) onClick else null,
        )

        // Volume, and only for the device that is playing.
        //
        // A slider under every row would be four ways to change a number that
        // only means anything on one of them: the others are speakers standing
        // silent, and turning one of those up does nothing you can hear until
        // the music arrives, by which point you have forgotten you did it.
        if (device.isActive && device.volume >= 0 && !switching) {
            DeviceVolume(device.volume, volumeRefusals, onSetVolume)
        }
    }
}

/**
 * The active device's volume.
 *
 * Held locally while the finger is down, sent once when it lifts, and kept where it was left until the
 * device says so. The cluster answers a beat after each change: the slider used to go back to the old level
 * in the meantime, and then jump to the one asked for; and every point it passed through was a request of
 * its own over the network (G2-33). An answer that never comes puts it back to what the device last said, and
 * a refusal at once.
 *
 * @param refusals how many times a level was refused so far.
 */
@Composable
internal fun DeviceVolume(raw: Int, refusals: Int = 0, onSetVolume: (Int) -> Unit) {
    /** Under the finger. */
    var held by remember { mutableStateOf<Float?>(null) }
    /** Asked for, and not answered yet. */
    var asked by remember { mutableStateOf<Int?>(null) }
    // The answer to this level, and not to the one asked before it: turned up and at once back down, the first
    // answer comes after the second was asked. To the nearest step, since not every device has sixty-five thousand.
    LaunchedEffect(raw) { asked?.let { if (kotlin.math.abs(it - raw) <= VOLUME_STEP) asked = null } }
    LaunchedEffect(refusals) { asked = null }
    LaunchedEffect(asked) {
        if (asked == null) return@LaunchedEffect
        kotlinx.coroutines.delay(VOLUME_ANSWER_MS)
        asked = null
    }
    val fraction = held ?: ((asked ?: raw) / MAX_VOLUME.toFloat())

    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 22.dp, end = 22.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            PhosphorIcons.Regular.SpeakerSimpleLow,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(10.dp))
        AccentShapes {
            FluidSlider(
                value = fraction.coerceIn(0f, 1f),
                onValueChange = { held = it },
                onValueChangeFinished = {
                    held?.let { level ->
                        val wanted = (level * MAX_VOLUME).toInt()
                        // Than what was asked last, which may not have been answered yet: against what the device had
                    // said, going back to where it was a moment ago was no change, and was never sent (B-9).
                    if (wanted != (asked ?: raw)) {
                            asked = wanted
                            onSetVolume(wanted)
                        }
                    }
                    held = null
                },
                modifier = Modifier.weight(1f),
                contentDescription = stringResource(R.string.volume),
            )
        }
        Spacer(Modifier.width(10.dp))
        Icon(
            PhosphorIcons.Regular.SpeakerHigh,
            contentDescription = stringResource(R.string.volume),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
    }
}

/** How long a level waits for the device to confirm it. */
private const val VOLUME_ANSWER_MS = 5_000L

/** librespot's volume scale, which is the one the cluster speaks. */
private const val MAX_VOLUME = 65_535

/** The coarsest a device's own scale is: sixteen steps, as a phone has. */
private const val VOLUME_STEP = MAX_VOLUME / 32

/** What Spotify calls the device («CastVideo», «AVR»), in the listener's words (F-22). */
@androidx.annotation.StringRes
internal fun deviceKindName(type: String): Int = when (deviceKind(type)) {
    "computer", "chromebook" -> R.string.device_kind_computer
    "smartphone" -> R.string.device_kind_phone
    "tablet" -> R.string.device_kind_tablet
    "speaker", "avr", "audiodongle", "castaudio", "homething" -> R.string.device_kind_speaker
    // STB is the box under the television.
    "tv", "castvideo", "stb" -> R.string.device_kind_tv
    "automobile", "carthing" -> R.string.device_kind_car
    "smartwatch" -> R.string.device_kind_watch
    "gameconsole" -> R.string.device_kind_console
    else -> R.string.device_kind_other
}

/** The engine spells it CAST_VIDEO, the Web API CastVideo. */
private fun deviceKind(type: String) = type.lowercase().replace("_", "")

/** Spotify's device types, as far as they map onto icons worth telling apart. */
internal fun iconFor(type: String): androidx.compose.ui.graphics.vector.ImageVector =
    when (deviceKind(type)) {
        "computer" -> PhosphorIcons.Regular.Desktop
        "smartphone", "tablet" -> PhosphorIcons.Regular.DeviceMobile
        "tv", "castvideo", "stb" -> PhosphorIcons.Regular.Television
        else -> PhosphorIcons.Regular.SpeakerHifi
    }
