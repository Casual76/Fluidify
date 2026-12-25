// SPDX-License-Identifier: GPL-3.0-or-later
// The Jam in the devices panel (S7), as Square put it in its Connect menu
// (7ae478f6, ui/player/JamSection.kt), redone with the engine 4.0: the QR is
// engine-qr's, the link goes out through the engine's share sheet, and a Jam
// is joined by scanning with Google's code scanner (no camera permission, as
// in Square; only in the builds that ask for it, see JamScanner).
package dev.lelonio.square.ui.player

import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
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
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import dev.antigravity.fluidengine.ui.fluid.share.FluidQrCode
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheet
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.lelonio.square.R
import dev.lelonio.square.data.SpotifyJam
import dev.lelonio.square.playback.SoloistFront
import dev.lelonio.square.playback.soloist.Jam
import dev.lelonio.square.playback.soloist.JamStage
import dev.lelonio.square.playback.soloist.Soloist
import dev.lelonio.square.playback.soloist.SoloistRuntime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction

/** What the code scanner says when it does not hand back a Jam. */
enum class JamScanProblem { NOT_A_JAM, FAILED, CANCELLED, INSTALLING }

/**
 * The Jam, under the devices: only while Soloist plays on this phone
 * (librespot does not follow a Jam), or while the account is in one (to leave it).
 */
@Composable
internal fun JamSection(
    /** False where the build has no Soloist to ask for: the Jam is not mentioned there. */
    soloistInBuild: Boolean = SoloistRuntime.packaged,
) {
    val front by SoloistFront.active.collectAsStateWithLifecycle()
    val session by SpotifyJam.session.collectAsStateWithLifecycle()
    val busy by SpotifyJam.busy.collectAsStateWithLifecycle()
    val failed by SpotifyJam.failed.collectAsStateWithLifecycle()
    val stage = Jam.stage(soloistPlays = front, busy = busy, session = session)
    val context = LocalContext.current
    // Read only when the Jam is in use: the device list draws this section always, Jam or not.
    val accounts by remember(context) { lazy { (context.applicationContext as dev.lelonio.square.SquareApplication).accountLocalData } }
    // While the panel is open, read again: every 5 s in a Jam, else every 20 s (Square).
    val inJam = session != null
    LaunchedEffect(front, inJam) {
        if (!front && !inJam) return@LaunchedEffect
        while (true) {
            SpotifyJam.refresh(accounts)
            delay(Jam.refreshEveryMs(inJam))
        }
    }
    if (stage == JamStage.UNAVAILABLE) {
        // It used to vanish, and nothing said what brings it back (F-32).
        if (soloistInBuild) Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            FluidSectionHeader(
                title = stringResource(R.string.jam_title),
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp),
            )
            FluidInlineMessage(
                message = stringResource(R.string.jam_no_soloist),
                tone = FluidTone.Neutral,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
            )
        }
        return
    }
    val notReady = {
        dev.lelonio.square.ui.AppNotices.say(context, context.getString(R.string.jam_not_ready),
            dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone.Info)
    }
    val scope = rememberCoroutineScope()
    val device = {
        Soloist.existing()?.engine?.let { engine ->
            engine.status.value.deviceId?.takeIf { front && engine.accountConfirmed() }
        }
    }
    var share by remember { mutableStateOf<FluidShareItem?>(null) }
    var scanProblem by remember { mutableStateOf<JamScanProblem?>(null) }
    // Of this Jam: a question left open does not come up again over the next one (B-3).
    var ending by remember(session?.id) { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        FluidSectionHeader(
            title = stringResource(R.string.jam_title),
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp),
        )
        when (stage) {
            JamStage.BUSY -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                FluidSpinner(size = 24.dp)
            }
            JamStage.IDLE -> {
                JamRow(PhosphorIcons.Regular.UsersThree, stringResource(R.string.jam_start), stringResource(R.string.jam_start_note)) {
                    val id = device() ?: return@JamRow notReady()
                    scope.launch { SpotifyJam.start(accounts, id) }
                }
                // Joining takes the scanner, which a build with Soloist can be without.
                if (JamScanner.AVAILABLE) {
                    JamRow(PhosphorIcons.Regular.QrCode, stringResource(R.string.jam_join), stringResource(R.string.jam_join_note)) {
                        val account = accounts.captureOnline() ?: return@JamRow notReady()
                        val id = device() ?: return@JamRow notReady()
                        scanProblem = null
                        JamScanner.scan(
                            context,
                            onToken = { token ->
                                if (accounts.isOnlineCurrent(account) && device() == id) {
                                    scope.launch { SpotifyJam.join(accounts, token, id, scannedFor = account) }
                                }
                            },
                            onProblem = { if (accounts.isOnlineCurrent(account)) scanProblem = it },
                        )
                    }
                }
            }
            JamStage.HOSTING, JamStage.GUEST, JamStage.WITHOUT_SOLOIST -> {
                val now = session ?: return@Column
                if (stage == JamStage.HOSTING) {
                    // FluidQrCode draws its own white quiet zone, dark on light: never inverted.
                    val matrix = remember(now.link) { FluidZxingQr.encode(now.link) }
                    if (matrix != null) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            FluidQrCode(matrix, contentDescription = stringResource(R.string.jam_qr), modifier = Modifier.size(176.dp))
                        }
                    }
                    JamRow(PhosphorIcons.Regular.ShareNetwork, stringResource(R.string.jam_share), null) {
                        share = FluidShareItem.link(now.link, title = context.getString(R.string.jam_title))
                    }
                } else if (stage == JamStage.GUEST) {
                    val owner = now.members.firstOrNull { it.owner }?.name
                    Text(
                        if (owner != null) stringResource(R.string.jam_guest_of, owner) else stringResource(R.string.jam_guest),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp),
                    )
                } else {
                    // Soloist has stopped playing here: no invitation, only the way out (review point 8).
                    Text(
                        stringResource(R.string.jam_no_soloist),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp),
                    )
                }
                if (stage != JamStage.WITHOUT_SOLOIST && now.members.isNotEmpty()) {
                    Text(
                        pluralStringResource(R.plurals.jam_members, now.members.size, now.members.size, now.members.joinToString(", ") { it.name }),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp),
                    )
                }
                JamRow(
                    PhosphorIcons.Regular.SignOut,
                    stringResource(if (now.ownedByMe) R.string.jam_end else R.string.jam_leave),
                    null,
                    danger = now.ownedByMe,
                ) {
                    // Leaving is one's own business; ending it is everybody's, and it was one
                    // press like any other in a list (G2-45).
                    if (now.ownedByMe) ending = true else scope.launch { SpotifyJam.leave(accounts) }
                }
            }
            JamStage.UNAVAILABLE -> Unit
        }
        val problem = when {
            scanProblem == JamScanProblem.NOT_A_JAM -> R.string.jam_scan_not_jam
            scanProblem == JamScanProblem.FAILED -> R.string.jam_scan_failed
            scanProblem == JamScanProblem.INSTALLING -> R.string.jam_scan_installing
            scanProblem == JamScanProblem.CANCELLED -> null
            failed -> R.string.jam_failed
            else -> null
        }
        if (problem != null) {
            Text(
                stringResource(problem),
                style = MaterialTheme.typography.bodySmall,
                color = if (scanProblem == JamScanProblem.INSTALLING) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
    val endTitle = stringResource(R.string.jam_end)
    val endMessage = stringResource(R.string.lettore_jam_end_message)
    val cancel = stringResource(R.string.cancel)
    FluidAlert(
        // Gone with the Jam: somebody else can end it while the question is up. And wherever its button is,
        // which is also with the music gone from Soloist: that stage is there for the way out (B-3).
        item = Unit.takeIf { ending && session?.ownedByMe == true },
        onDismissRequest = { ending = false },
        title = { endTitle },
        message = { endMessage },
        actions = {
            listOf(
                FluidAlertAction(cancel, { ending = false }),
                FluidAlertAction(endTitle, {
                    ending = false
                    scope.launch { SpotifyJam.end(accounts) }
                }, FluidAlertAction.Emphasis.Destructive),
            )
        },
    )
    // Like Wrapped, the sheet reads the app's fluid_label_viewer_share_* resources through
    // LocalFluidLabels.current.viewer.share (F8.119), including the QR actions.
    ProvideFluidQr {
        FluidShareSheet(
            item = share,
            onDismissRequest = { share = null },
        )
    }
}

@Composable
private fun JamRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    note: String?,
    /** Written in the colour of what cannot be undone. */
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val ink = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    FluidListRow(
        title = AnnotatedString(title, SpanStyle(color = ink)),
        subtitle = AnnotatedString(note.orEmpty()),
        leading = {
            Icon(
                icon,
                contentDescription = null,
                tint = ink,
                modifier = Modifier.size(22.dp),
            )
        },
        leadingTile = false,
        disclosure = false,
        onClick = onClick,
    )
}
