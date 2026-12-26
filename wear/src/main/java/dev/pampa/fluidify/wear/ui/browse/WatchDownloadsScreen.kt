package dev.pampa.fluidify.wear.ui.browse

import android.text.format.Formatter
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.Icon
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Gauge
import com.adamglin.phosphoricons.regular.HardDrives
import dev.pampa.fluidify.wear.ui.common.WatchRow
import dev.pampa.fluidify.wear.ui.common.WatchToggle
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.downloads.WatchDownloads
import dev.pampa.fluidify.wear.link.ArtStore
import dev.pampa.fluidify.wear.protocol.artKeyOf
import dev.pampa.fluidify.wear.ui.common.Thumb
import dev.pampa.fluidify.wear.protocol.logic.TransferPreference
import dev.pampa.fluidify.wear.ui.common.WatchList
import dev.antigravity.fluidengine.wear.components.noticeItem
import dev.pampa.fluidify.wear.ui.theme.WearDimens
import kotlinx.coroutines.launch

/**
 * What the watch keeps, and how it keeps it: the playlists and albums with
 * their progress, the space they take, the quality and the transport rule.
 * Reached from the library ("Download · su questo orologio") and from Altro.
 */
@Composable
fun WatchDownloadsScreen(downloads: WatchDownloads, art: ArtStore, onOpen: (String, String) -> Unit) {
    val context = LocalContext.current
    val status by downloads.status.collectAsStateWithLifecycle()
    val cleanupFailed by downloads.store.cleanupFailed.collectAsStateWithLifecycle()
    val cleanupText = stringResource(R.string.watch_downloads_cleanup_pending)
    val account by downloads.authority.access.collectAsStateWithLifecycle()
    val displayedAccount = account
    val legacyNote = stringResource(R.string.watch_downloads_legacy_note)
    val scope = rememberCoroutineScope()
    var confirmLegacy by remember(account) { mutableStateOf(false) }
    var legacy by remember(account) { mutableStateOf(downloads.store.hasLegacy()) }
    val emptyText = stringResource(R.string.watch_downloads_empty)
    val lostText = stringResource(R.string.watch_downloads_lists_lost)
    val lostLists = remember(account, legacy, status.owners.isEmpty()) { status.owners.isEmpty() && downloads.store.lostLists() }
    val unavailableText = context.resources.getQuantityString(R.plurals.unavailable_tracks, status.unavailable, status.unavailable)
    // A line of its own at the top: at the end of the storage row it was never read.
    val pausedText = when (status.paused) {
        WatchDownloads.PAUSED_STORAGE -> stringResource(R.string.paused_storage)
        WatchDownloads.PAUSED_OFFLINE -> stringResource(R.string.paused_offline)
        else -> null
    }?.replaceFirstChar { it.titlecase() }
    // The covers' addresses are kept with the lists; the status only counts.
    val kept by downloads.store.owners.collectAsStateWithLifecycle()
    val covers = remember(kept) { kept.associate { it.uri to it.artUrl } }
    val waitingText = stringResource(R.string.waiting_tracks, status.waiting)
    val storageUsed = stringResource(
        R.string.storage_used_free,
        Formatter.formatShortFileSize(context, status.bytesUsed),
        Formatter.formatShortFileSize(context, status.bytesFree),
    )
    val storageText = if (pausedText == null && status.waiting > 0) stringResource(R.string.two_parts, storageUsed, waitingText) else storageUsed
    var quality by remember(account) { mutableIntStateOf(downloads.qualityKbps) }
    var bluetoothFirst by remember(account) { mutableStateOf(downloads.preference == TransferPreference.BLUETOOTH_FIRST) }

    WatchList(title = stringResource(R.string.downloads)) {
        if (legacy && account != null) {
            noticeItem(legacyNote)
            item {
                WatchRow(
                    title = if (confirmLegacy) stringResource(R.string.watch_downloads_legacy_confirm, displayedAccount?.canonical.orEmpty())
                        else stringResource(R.string.watch_downloads_legacy_assign),
                    onClick = {
                        if (!confirmLegacy) confirmLegacy = true
                        else displayedAccount?.let { captured -> scope.launch(downloads.edits) {
                            if (downloads.authority.isCurrent(captured)) {
                                downloads.claimLegacy(captured)
                                legacy = downloads.store.hasLegacy()
                            }
                        } }
                    },
                )
            }
            if (confirmLegacy) item {
                WatchRow(title = stringResource(R.string.watch_downloads_legacy_later), onClick = { confirmLegacy = false })
            }
        }
        pausedText?.let { noticeItem(it) }
        if (cleanupFailed) noticeItem(cleanupText)
        if (status.owners.isEmpty() && (lostLists || !cleanupFailed)) noticeItem(if (lostLists) lostText else emptyText)
        if (status.unavailable > 0) noticeItem(unavailableText)
        status.owners.forEach { owner ->
            item(key = owner.uri) {
                WatchRow(
                    title = owner.title.ifBlank { owner.uri },
                    subtitle = keptProgress(owner.done, owner.tracks),
                    onClick = { displayedAccount?.let { if (downloads.authority.isCurrent(it)) onOpen(owner.uri, owner.title) } },
                    leading = {
                        val artUrl = covers[owner.uri]
                        Thumb(artKeyOf(artUrl), artUrl, art, kindIcon(kindOf(owner.uri)))
                    },
                )
            }
        }
        item {
            WatchRow(
                title = stringResource(R.string.storage),
                subtitle = storageText,
                subtitleMaxLines = WearDimens.ExplanationLines,
                leading = { Icon(PhosphorIcons.Regular.HardDrives, contentDescription = null, modifier = Modifier.size(WearDimens.ListIcon)) },
            )
        }
        item {
            WatchRow(
                title = stringResource(R.string.download_quality),
                subtitle = stringResource(R.string.quality_kbps, quality),
                onClick = {
                    val captured = displayedAccount
                    if (captured != null && downloads.authority.isCurrent(captured)) downloads.authority.use(captured) {
                    // Round the three steps, the phone's own choices. Only what is fetched from now on
                    // has the new quality: what is on the watch already is kept as it is, so there is
                    // nothing to confirm.
                    val steps = WatchDownloads.QUALITY_STEPS
                    quality = steps[(steps.indexOf(quality) + 1) % steps.size]
                    downloads.qualityKbps = quality
                    downloads.changed(schedule = true)
                    }
                },
                leading = { Icon(PhosphorIcons.Regular.Gauge, contentDescription = null, modifier = Modifier.size(WearDimens.ListIcon)) },
            )
        }
        item {
            WatchToggle(
                label = stringResource(R.string.bluetooth_first),
                checked = bluetoothFirst,
                onCheckedChange = { on ->
                    val captured = displayedAccount
                    if (captured != null && downloads.authority.isCurrent(captured)) downloads.authority.use(captured) {
                    bluetoothFirst = on
                    downloads.preference = if (on) TransferPreference.BLUETOOTH_FIRST else TransferPreference.WIFI_FIRST
                    downloads.changed(schedule = false)
                    }
                },
                secondaryLabel = stringResource(R.string.bluetooth_first_summary),
                secondaryLabelMaxLines = WearDimens.ExplanationLines,
            )
        }
    }
}
