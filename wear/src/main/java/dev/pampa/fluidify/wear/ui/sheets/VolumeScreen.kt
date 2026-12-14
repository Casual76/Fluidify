package dev.pampa.fluidify.wear.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import kotlin.math.roundToInt

/** The volume on its own screen: the bezel turns it, and so do the two buttons. */
@Composable
fun VolumeScreen(controls: PlaybackControls, volume: VolumeControl) {
    val now by controls.nowPlaying.collectAsStateWithLifecycle()
    val level by volume.level.collectAsStateWithLifecycle()
    val backdrop = rememberEmptyGlassBackdrop()
    val percent = stringResource(R.string.volume_percent, (level * 100).roundToInt())

    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).fluidRotarySteps(onSteps = volume::turn),
        contentAlignment = Alignment.Center,
    ) {
        FluidEdgeLevelArc(level = level, startAngle = 135f, sweepAngle = 270f)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.volume), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text((level * 100).roundToInt().toString(), style = MaterialTheme.typography.numeralMedium,
                modifier = Modifier.semantics {
                    liveRegion = LiveRegionMode.Polite
                    stateDescription = percent
                })
            Text(now.snapshot?.device?.name.orEmpty(), style = MaterialTheme.typography.bodyExtraSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 28.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                FluidGlassDisc(onClick = { volume.turn(-2) }, backdrop = backdrop, contentDescription = stringResource(R.string.volume_down), size = FluidWearDimens.MinTouchTarget) {
                    Icon(PhosphorIcons.Regular.SpeakerSimpleLow, contentDescription = null, modifier = Modifier.size(FluidWearDimens.IconSmall))
                }
                FluidGlassDisc(onClick = { volume.turn(2) }, backdrop = backdrop, contentDescription = stringResource(R.string.volume_up), size = FluidWearDimens.MinTouchTarget) {
                    Icon(PhosphorIcons.Regular.SpeakerSimpleHigh, contentDescription = null, modifier = Modifier.size(FluidWearDimens.IconSmall))
                }
            }
        }
    }
}
