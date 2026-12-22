// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.download

import dev.lelonio.square.data.AccountLocalDataCoordinator
import dev.lelonio.square.data.DownloadSettingsStore
import dev.lelonio.square.data.DownloadStore
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * «Remove all downloads», the whole of it: the files, and the standing order that would bring them back.
 *
 * «Keep Liked Songs offline» stayed on, and the next sync downloaded every one of them again (F-3). It goes
 * off before the files, which also stops a sync already on its way from putting the shelf back. The lists are
 * emptied before that: switching it off wakes the app's own cleaning, which starts the queue again when it
 * finds something still wanted, and the other playlists were (CB-7). Not cancellable: the
 * page that asked may be gone, and half of this is the bug it replaces.
 */
internal suspend fun removeAllDownloads(
    access: AccountLocalDataCoordinator.Access,
    store: DownloadStore,
    settings: DownloadSettingsStore,
    stopQueue: suspend () -> Unit,
    deleteAudio: (String) -> Unit,
) = withContext(NonCancellable) {
    if (!store.isCurrent(access)) return@withContext
    store.forgetOwners(access)
    settings.setDownloadLikedSongs(false)
    stopQueue()
    store.clearAll(access, deleteAudio)
}
