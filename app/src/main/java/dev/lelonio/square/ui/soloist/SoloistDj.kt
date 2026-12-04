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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

    /** Sends [body] to this phone's Soloist; [done] is told whether it went (on the main thread). */
    fun send(context: Context, body: String, done: (Boolean) -> Unit = {}) {
        val device = Soloist.get(context).engine.status.value.deviceId
        if (device == null) {
            done(false)
            return
        }
        scope.launch {
            val sent = runCatching { SpotifyNetworkPolicy.capture().dispatch { NativeBridge.remoteCommand(device, body) } }.isSuccess
            kotlinx.coroutines.withContext(Dispatchers.Main) { done(sent) }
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
    var failed by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fluidRowPressable(onClick = {
                failed = false
                SoloistRemote.send(context, SoloistConnectCommands.playDj()) { sent -> failed = !sent }
            })
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(PhosphorIcons.Regular.Microphone, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.soloist_dj_title), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(if (failed) R.string.soloist_dj_failed else R.string.soloist_dj_note),
                style = MaterialTheme.typography.bodySmall,
                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
