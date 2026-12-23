// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

import android.content.Context
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The last Home and the last Library of an account, as they are drawn: names, addresses, covers by their address.
 *
 * Nothing that opens a door is in here: no token, no key, no account name. Whose a playlist is, is only «mine or not».
 */
@Serializable
internal data class KeptPages(
    val version: Int,
    /** [AccountLocalDataCoordinator.Access.namespace], a hash: checked again inside the file, not only in its name. */
    val account: String,
    val playlists: List<Row>,
    /** Null when nobody had read them, which is not the same as having none (CA-3). */
    val albums: List<Row>? = null,
    val artists: List<Row>? = null,
    val shelves: List<Shelf> = emptyList(),
    val feed: Feed = Feed(),
) {
    @Serializable
    data class Row(val uri: String, val name: String, val art: String? = null, val sub: String = "", val mine: Boolean? = null)

    @Serializable
    data class Shelf(val title: String, val items: List<Row>)

    /** The rows Home builds itself, when Spotify's own shelves are not there. */
    @Serializable
    data class Feed(
        val releases: List<Row> = emptyList(),
        val artists: List<Row> = emptyList(),
        val tracks: List<CatalogTrack> = emptyList(),
        val allTime: List<CatalogTrack> = emptyList(),
        val fromArtists: List<Row> = emptyList(),
        val back: List<Row> = emptyList(),
    )

    companion object {
        /** Another number and the files of before are thrown away: they are a copy, never the only one. */
        const val VERSION = 1

        fun row(item: SearchItem) = Row(item.uri, item.title, item.artworkUrl, item.subtitle)
        fun row(item: CatalogPlaylist, accountId: String) = Row(item.uri, item.name, item.artworkUrl,
            mine = item.owner?.takeIf { it.isNotBlank() }?.let { it == accountId })
    }
}

internal fun KeptPages.Row.toItem() = SearchItem(uri, name, sub, art)

/** [accountId] is of whoever is in now, the only one these pages are ever opened for. */
internal fun KeptPages.Row.toPlaylist(accountId: String) =
    CatalogPlaylist(uri, name, art, owner = when (mine) { true -> accountId; false -> SOMEBODY_ELSE; null -> null })

/** «Not mine» is all that was kept of whose it is. No account is called this. */
private const val SOMEBODY_ELSE = "\u0000"

/**
 * [KeptPages] on the phone, one file per account, for opening the app without a network.
 *
 * In `noBackupFilesDir`: Android does not take it for space, as it may the cache, and it never leaves for a backup.
 * The covers are not here: they are in the image cache, which has its own limit, under the addresses these rows hold.
 *
 * A file that cannot be read (cut short, of another version, of somebody else) is deleted and is as if it had never
 * been. A write goes beside the file and takes its place in one move, so an app killed half way and a full disk leave
 * the pages of before.
 */
internal class KeptPagesStore(context: Context) {
    private val dir = File(context.applicationContext.noBackupFilesDir, DIR_NAME)
    private val json = Json { ignoreUnknownKeys = true }
    private val writing = Mutex()

    suspend fun read(account: String): KeptPages? = withContext(Dispatchers.IO) {
        val file = fileOf(account)
        if (!file.isFile) return@withContext null
        val pages = try {
            check(file.length() in 1..MAX_BYTES)
            json.decodeFromString(KeptPages.serializer(), file.readText())
                .takeIf { it.version == KeptPages.VERSION && it.account == account }
        } catch (_: Exception) {
            null
        }
        if (pages == null) file.delete()
        pages
    }

    /**
     * True when [pages] are on the phone now.
     *
     * [access] has to be the account still in at the very moment the file takes its place, under the same lock that
     * signs it out: a slow write never brings back what signing out has deleted.
     */
    suspend fun write(accounts: AccountLocalDataCoordinator, access: AccountLocalDataCoordinator.Access, pages: KeptPages): Boolean =
        withContext(Dispatchers.IO) {
            writing.withLock {
                try {
                    dir.mkdirs()
                    val text = json.encodeToString(KeptPages.serializer(), pages)
                    if (text.length > MAX_BYTES) return@withLock false
                    writeDownloadIndexAtomically(fileOf(access.namespace), text) { staged, target ->
                        accounts.locked {
                            if (accounts.capture()?.binding != access.binding) throw CancellationException("Another account")
                            Files.move(staged.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
                        }
                    }
                    true
                } catch (_: Exception) {
                    // No room, or no longer this account: whatever was there stays as it was.
                    false
                }
            }
        }

    /** Signed out, or another account: at once, on the caller's thread. A handful of files at the most. */
    fun forget(except: String? = null) {
        dir.listFiles().orEmpty().filter { except == null || it.name != fileOf(except).name }.forEach { it.delete() }
    }

    private fun fileOf(account: String) = File(dir, "$account.json")

    internal companion object {
        const val DIR_NAME = "kept-pages"

        /** Some ten thousand rows. More than that is not a library but a file gone wrong. */
        const val MAX_BYTES = 4L * 1024 * 1024
    }
}
