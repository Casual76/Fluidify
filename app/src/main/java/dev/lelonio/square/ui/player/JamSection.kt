// SPDX-License-Identifier: GPL-3.0-or-later
// The Jam in the devices panel (S7), as Square put it in its Connect menu
// (7ae478f6, ui/player/JamSection.kt), redone with the engine 4.0: the QR is
// engine-qr's, the link goes out through the engine's share sheet, and a Jam
// is joined by scanning with Google's code scanner (no camera permission, as
// in Square).
package dev.lelonio.square.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.QrCode
import com.adamglin.phosphoricons.regular.ShareNetwork
import com.adamglin.phosphoricons.regular.SignOut
import com.adamglin.phosphoricons.regular.UsersThree
import dev.antigravity.fluidengine.qr.FluidZxingQr
import dev.antigravity.fluidengine.qr.ProvideFluidQr
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import dev.antigravity.fluidengine.ui.fluid.fluidRowPressable
import dev.antigravity.fluidengine.ui.fluid.share.FluidQrCode
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheet
import dev.lelonio.square.R
import dev.lelonio.square.data.SpotifyJam
import dev.lelonio.square.playback.SoloistFront
import dev.lelonio.square.playback.soloist.Jam
import dev.lelonio.square.playback.soloist.JamStage
import dev.lelonio.square.playback.soloist.Soloist
import kotlinx.coroutines.launch

/**
 * The Jam, under the devices: only while Soloist plays on this phone
 * (librespot does not follow a Jam), or while the account is in one.
 */
@Composable
internal fun JamSection() {
    val front by SoloistFront.active.collectAsStateWithLifecycle()
    val session by SpotifyJam.session.collectAsStateWithLifecycle()
    val busy by SpotifyJam.busy.collectAsStateWithLifecycle()
    val failed by SpotifyJam.failed.collectAsStateWithLifecycle()
    val stage = Jam.stage(soloistPlays = front, busy = busy, session = session)
    if (stage == JamStage.UNAVAILABLE) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Asked once when the panel opens: the Jam of the account, made here or elsewhere.
    LaunchedEffect(Unit) { SpotifyJam.refresh() }
    val device = { if (front) Soloist.get(context).engine.status.value.deviceId else null }
    var share by remember { mutableStateOf<FluidShareItem?>(null) }
    var scanFailed by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(
            stringResource(R.string.jam_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp),
        )
        when (stage) {
            JamStage.BUSY -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                FluidSpinner(size = 24.dp)
            }
            JamStage.IDLE -> {
                JamRow(PhosphorIcons.Regular.UsersThree, stringResource(R.string.jam_start), stringResource(R.string.jam_start_note)) {
                    val id = device() ?: return@JamRow
                    scope.launch { SpotifyJam.start(id) }
                }
                JamRow(PhosphorIcons.Regular.QrCode, stringResource(R.string.jam_join), stringResource(R.string.jam_join_note)) {
                    scanFailed = false
                    JamScanner.scan(context, onToken = { token ->
                        val id = device()
                        if (id != null) scope.launch { SpotifyJam.join(token, id) }
                    }, onNoJam = { scanFailed = true })
                }
            }
            JamStage.HOSTING, JamStage.GUEST -> {
                val now = session ?: return@Column
                if (stage == JamStage.HOSTING) {
                    // FluidQrCode draws its own white quiet zone, dark on light: never inverted.
                    val matrix = remember(now.link) { FluidZxingQr.encode(now.link) }
                    if (matrix != null) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            FluidQrCode(
                                matrix,
                                contentDescription = stringResource(R.string.jam_qr),
                                modifier = Modifier.size(176.dp),
                            )
                        }
                    }
                    JamRow(PhosphorIcons.Regular.ShareNetwork, stringResource(R.string.jam_share), null) {
                        share = FluidShareItem.link(now.link, title = context.getString(R.string.jam_title))
                    }
                } else {
                    val owner = now.members.firstOrNull { it.owner }?.name
                    Text(
                        if (owner != null) stringResource(R.string.jam_guest_of, owner) else stringResource(R.string.jam_guest),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp),
                    )
                }
                Text(
                    pluralStringResource(R.plurals.jam_members, now.members.size, now.members.size) +
                        now.members.joinToString(prefix = ": ") { it.name }.takeIf { now.members.isNotEmpty() }.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp),
                )
                JamRow(
                    PhosphorIcons.Regular.SignOut,
                    stringResource(if (stage == JamStage.HOSTING) R.string.jam_end else R.string.jam_leave),
                    null,
                ) {
                    scope.launch { if (stage == JamStage.HOSTING) SpotifyJam.end() else SpotifyJam.leave() }
                }
            }
            JamStage.UNAVAILABLE -> Unit
        }
        if (failed || scanFailed) {
            Text(
                stringResource(if (scanFailed) R.string.jam_scan_not_jam else R.string.jam_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp),
            )
        }
    }
    // The engine's share sheet, with «Show as QR» (engine-qr).
    ProvideFluidQr {
        FluidShareSheet(item = share, onDismissRequest = { share = null })
    }
}

@Composable
private fun JamRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, note: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().fluidRowPressable(onClick = onClick).padding(horizontal = 22.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (note != null) {
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * Google's code scanner (Play services): it scans in a screen of its own and
 * hands back only the code, so Fluidify needs no camera permission (as in
 * Square). Without Play services, or cancelled, nothing happens.
 */
internal object JamScanner {
    fun scan(context: android.content.Context, onToken: (String) -> Unit, onNoJam: () -> Unit) {
        val options = com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(com.google.mlkit.vision.barcode.common.Barcode.FORMAT_QR_CODE)
            .build()
        runCatching {
            com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(context, options).startScan()
                .addOnSuccessListener { barcode ->
                    val token = Jam.tokenIn(barcode.rawValue)
                    if (token != null) onToken(token) else onNoJam()
                }
        }
    }
}
