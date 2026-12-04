// SPDX-License-Identifier: GPL-3.0-or-later
// Spotify's DJ, light (S7; Alessio: «non invasivo… integrato, ma senza
// metterci risorse infinite»): one discreet row in the Home while Soloist
// plays, which starts the DJ as Spotify's apps start it (Square 8e847e28).
// Soloist does the rest (the songs, the voice); nothing in the Rust core.
package dev.lelonio.square.ui.soloist

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Microphone
import dev.antigravity.fluidengine.ui.fluid.fluidRowPressable
import dev.lelonio.square.R
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.nativecore.NativeBridge
import dev.lelonio.square.playback.SoloistFront
import dev.lelonio.square.playback.soloist.Soloist
import dev.lelonio.square.playback.soloist.SoloistConnectCommands
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Connect commands to this phone's Soloist, through librespot's session and the app's network policy. */
internal object SoloistRemote {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun send(context: Context, body: String) {
        val device = Soloist.get(context).engine.status.value.deviceId ?: return
        scope.launch {
            runCatching { SpotifyNetworkPolicy.capture().dispatch { NativeBridge.remoteCommand(device, body) } }
        }
    }
}

/**
 * The DJ's row: shown only while Soloist plays on this phone (librespot
 * cannot play the DJ: Fluidify filters it out of the Home, SpotifyHome).
 */
@Composable
internal fun SoloistDjRow() {
    val front by SoloistFront.active.collectAsStateWithLifecycle()
    if (!front) return
    val context = LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fluidRowPressable(onClick = { SoloistRemote.send(context, SoloistConnectCommands.playDj()) })
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(PhosphorIcons.Regular.Microphone, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.soloist_dj_title), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.soloist_dj_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
