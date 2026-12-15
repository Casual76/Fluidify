// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.res.stringResource
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.lelonio.square.R
import dev.lelonio.square.ui.settings.Section
import kotlinx.coroutines.flow.MutableStateFlow

/** Debug and dev only. Reset to the shipping behaviour on process restart. */
internal object SoloistQueueProbe {
    private val linked = MutableStateFlow(true)
    val linkTrack get() = linked.value

    @Composable
    fun Row() {
        Section(null) {
            FluidToggleRow(
                title = stringResource(R.string.soloist_probe_track_link),
                subtitle = stringResource(R.string.soloist_probe_track_link_note),
                checked = linked.collectAsState().value,
                onCheckedChange = { linked.value = it },
            )
        }
    }
}
