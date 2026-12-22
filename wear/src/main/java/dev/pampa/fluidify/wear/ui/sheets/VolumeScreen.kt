package dev.pampa.fluidify.wear.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.SpeakerSimpleHigh
import com.adamglin.phosphoricons.regular.SpeakerSimpleLow
import dev.antigravity.fluidengine.ui.fluid.rememberEmptyGlassBackdrop
import dev.antigravity.fluidengine.wear.components.FluidEdgeLevelArc
import dev.antigravity.fluidengine.wear.components.fluidRotarySteps
import dev.antigravity.fluidengine.wear.glass.FluidGlassDisc
import dev.antigravity.fluidengine.wear.theme.FluidWearDimens
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.playback.PlaybackControls
import dev.pampa.fluidify.wear.playback.VolumeControl
import dev.pampa.fluidify.wear.playback.canTurnVolume
import dev.pampa.fluidify.wear.playback.volumeIsFixed
import dev.pampa.fluidify.wear.ui.common.TextNoLargerThan
import dev.pampa.fluidify.wear.ui.player.playerNotice
import kotlin.math.roundToInt

/**
 * The volume on its own screen: the bezel turns it, and so do the two buttons.
 *
 * Where it cannot be turned — a speaker that keeps it to itself, the phone away — the buttons are
 * off and the reason takes the place of the number, which would be the number of nothing. It is
 * read whole, whatever it says: what does not fit is scrolled to, with the bezel too.
 */
@Composable
fun VolumeScreen(controls: PlaybackControls, volume: VolumeControl) {
    val now by controls.nowPlaying.collectAsStateWithLifecycle()
    val level by volume.level.collectAsStateWithLifecycle()
    val known by volume.isKnown.collectAsStateWithLifecycle()
    val blocked = if (now.volumeIsFixed) stringResource(R.string.orologio_no_volume) else playerNotice(status = null, now.link)
    val works = known && blocked == null && now.canTurnVolume
    val scroll = rememberScrollState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(works) { if (!works) focus.requestFocus() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .then(
                if (works) Modifier.fluidRotarySteps(onSteps = volume::turn)
                else Modifier.rotaryScrollable(RotaryScrollableDefaults.behavior(scroll), focus),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (works) FluidEdgeLevelArc(level = level, startAngle = 135f, sweepAngle = 270f)
        // At work nothing scrolls, the bezel being the volume's: the words keep to the room there is.
        TextNoLargerThan(if (works) LocalConfiguration.current.screenWidthDp * WorkingTextScalePerDp else Float.MAX_VALUE) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                // Clear of the round edge above and below, once there is something to scroll.
                modifier = if (works) Modifier else Modifier.verticalScroll(scroll).padding(vertical = EdgeRoom),
            ) {
                Text(stringResource(R.string.volume), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (blocked == null) {
                    Text(
                        if (known) stringResource(R.string.volume_percent, (level * 100).roundToInt()) else stringResource(R.string.orologio_unknown_short),
                        style = MaterialTheme.typography.numeralMedium,
                        maxLines = 1,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    Text(
                        now.snapshot?.device?.name.orEmpty(),
                        style = MaterialTheme.typography.bodyExtraSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 28.dp),
                    )
                } else {
                    Text(
                        blocked,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                VolumeButtons(volume, enabled = works)
            }
        }
    }
}

@Composable
private fun VolumeButtons(volume: VolumeControl, enabled: Boolean) {
    val backdrop = rememberEmptyGlassBackdrop()
    Row(modifier = Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        FluidGlassDisc(onClick = { volume.turn(-2) }, backdrop = backdrop, contentDescription = stringResource(R.string.volume_down), size = FluidWearDimens.MinTouchTarget, enabled = enabled) {
            Icon(PhosphorIcons.Regular.SpeakerSimpleLow, contentDescription = null, modifier = Modifier.size(FluidWearDimens.IconSmall))
        }
        FluidGlassDisc(onClick = { volume.turn(2) }, backdrop = backdrop, contentDescription = stringResource(R.string.volume_up), size = FluidWearDimens.MinTouchTarget, enabled = enabled) {
            Icon(PhosphorIcons.Regular.SpeakerSimpleHigh, contentDescription = null, modifier = Modifier.size(FluidWearDimens.IconSmall))
        }
    }
}

/** Two discs side by side end where the circle of the smallest watch is still wide enough for them. */
private val EdgeRoom = 28.dp

/** The largest text beside the arc: 1.3 times the plain one on 192 dp, more where the circle is wider. */
private const val WorkingTextScalePerDp = 1.3f / 192
