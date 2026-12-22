package dev.pampa.fluidify.wear.ui.browse

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.pampa.fluidify.wear.ui.common.WatchRow
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.protocol.LibraryKind
import dev.pampa.fluidify.wear.protocol.LibrarySection
import dev.pampa.fluidify.wear.ui.common.Thumb
import dev.pampa.fluidify.wear.ui.common.songRowActions
import dev.pampa.fluidify.wear.ui.common.WatchList
import dev.antigravity.fluidengine.wear.components.noticeItem

/** One library section: playlists, albums, artists, downloads or recent tracks. */
@Composable
fun SectionScreen(
    app: WearApp,
    section: LibrarySection,
    title: String,
    onOpen: (uri: String, title: String) -> Unit,
    onPlayTrack: (uri: String) -> Unit,
) {
    val data = rememberPhoneData(section, { app.library.cachedSection(section) }, { app.library.peekSection(section) }) { app.library.section(section) }
    val texts = rememberPhoneDataTexts()
    val nothingHere = stringResource(R.string.nothing_here)
    val pull = rememberPullToRefresh(data)
    WatchList(title = title, onRefresh = pull.refresh, refreshing = pull.refreshing) {
        val page = phoneDataNotices(data, texts)
        when {
            page == null -> Unit
            page.unavailableReason != null -> unavailableItem(page.unavailableReason!!, data, texts)
            page.shelves.all { it.items.isEmpty() } -> noticeItem(nothingHere)
            // All the shelves in one list: the same uri can be on two of them.
            else -> page.shelves.flatMap { it.items }.forEachIndexed { index, entry ->
                item(key = "$index:${entry.uri}") {
                    val song = songRowActions(entry.uri, entry.title)
                    WatchRow(
                        title = entry.title,
                        modifier = song.modifier,
                        onLongClick = song.onLongClick,
                        subtitle = entry.subtitle.ifEmpty { null },
                        onClick = {
                            if (entry.kind == LibraryKind.TRACK) onPlayTrack(entry.uri) else onOpen(entry.uri, entry.title)
                        },
                        leading = { Thumb(entry.artKey, entry.artUrl, app.art, kindIcon(entry.kind)) },
                    )
                }
            }
        }
    }
}
