// SPDX-License-Identifier: GPL-3.0-or-later
// The player while Soloist plays (S6): the quality badge (Square's FLAC/OGG
// mark, d04a8883), and the effects that do not apply (Alessio, D2: no effects
// with Soloist), said in a word instead of left to look broken.
package dev.lelonio.square.ui.player

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.fill.Waveform
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.lelonio.square.R
import dev.lelonio.square.playback.soloist.Soloist
import dev.lelonio.square.playback.soloist.SoloistBadges

/**
 * Which of the player's effect controls apply. With Soloist in front none
 * does (Alessio, D2: Soloist plays untouched): karaoke is hidden, the lyrics
 * button stops marking it, and the badge says why. Pure, for the tests.
 */
object SoloistPlayerEffects {
    /** The karaoke dial, its badge and its mark on the lyrics button. */
    fun karaoke(soloistFront: Boolean): Boolean = !soloistFront

    /** Fluidify's own crossfade (Soloist's transitions are Spotify's: Mix). */
    fun crossfade(soloistFront: Boolean): Boolean = !soloistFront
}

/**
 * «FLAC 24/44.1 · Bit-perfect», «Lossless», or «Soloist», over the cover
 * while Soloist plays. A tap says what Soloist is and why the effects are gone.
 */
@Composable
internal fun SoloistPlayerBadge() {
    val context = LocalContext.current
    val soloist = remember { Soloist.get(context) }
    val status by soloist.engine.status.collectAsStateWithLifecycle()
    val audio by soloist.audioBridge.state.collectAsStateWithLifecycle()
    val badge = SoloistBadges.of(status, audio, front = true, normalize = soloist.settings.normalize)
    val locale = LocalConfiguration.current.locales[0]
    val flac = badge?.let { SoloistBadges.format(it, locale) }
    val text = when {
        badge == null -> stringResource(R.string.soloist_badge_soloist)
        flac != null && badge.bitPerfect -> stringResource(R.string.soloist_badge_bit_perfect, flac)
        flac != null -> flac
        badge.lossless -> stringResource(R.string.soloist_quality_lossless)
        else -> stringResource(R.string.soloist_badge_soloist)
    }
    // What Soloist does on top (S7): mixing a Mix playlist, Smart Shuffle.
    val smart by dev.lelonio.square.playback.soloist.SoloistShuffle.smart.collectAsStateWithLifecycle()
    val mix = stringResource(R.string.soloist_badge_mix)
    val smartWord = stringResource(R.string.soloist_smart_shuffle)
    val shown = if (status.reconnecting) stringResource(R.string.soloist_controls_reconnecting)
        else listOfNotNull(text, mix.takeIf { status.automix }, smartWord.takeIf { smart }).joinToString(" · ")
    val spoken = stringResource(R.string.soloist_badge_spoken, shown)
    var explain by remember { mutableStateOf(false) }
    Row(
        Modifier
            .padding(top = 4.dp)
            .clip(FluidCapsuleShape)
            .fluidPressable(onClick = { explain = true }, pressedScale = 0.94f)
            .playerControlGlass(FluidCapsuleShape)
            .padding(horizontal = 12.dp, vertical = 5.dp)
            // One node for TalkBack, read once: the texts inside are not read again.
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(PhosphorIcons.Fill.Waveform, contentDescription = null, tint = GlassInk, modifier = Modifier.size(13.dp))
        Text(shown, style = MaterialTheme.typography.labelMedium, color = GlassInk, modifier = Modifier.padding(start = 6.dp))
    }
    val alertTitle = stringResource(R.string.soloist_badge_title)
    val alertMessage = stringResource(R.string.soloist_effects_off)
    val okLabel = stringResource(R.string.soloist_ok)
    FluidAlert(
        item = if (explain) Unit else null,
        onDismissRequest = { explain = false },
        title = { alertTitle },
        message = { alertMessage },
        actions = { listOf(FluidAlertAction(okLabel, onClick = { explain = false })) },
    )
}
