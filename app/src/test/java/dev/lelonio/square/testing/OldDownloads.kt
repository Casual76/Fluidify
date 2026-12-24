// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.testing

import android.content.Context
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.DownloadStore
import dev.lelonio.square.data.HistoryAccount
import dev.lelonio.square.data.localAccountKey
import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * A phone as 2.0.1, or the beta after it, left it: the index of the downloads as their own code writes it, and the
 * songs. Checked against what the two really write (24/12/2026).
 */
internal class OldDownloads(private val context: Context) {
    val root get() = File(context.filesDir, DownloadStore.DIR_NAME)
    val index get() = File(root, "index.json")
    val accounts get() = File(root, "account-index-v1.json")

    fun uri(n: Int) = "spotify:track:${id(n)}"
    fun id(n: Int) = "trk" + n.toString().padStart(19, '0')
    fun track(n: Int) = CatalogTrack(uri(n), "Song $n", "Artist $n")
    fun audio(n: Int) = File(File(root, "audio"), id(n).take(2)).resolve(id(n).drop(2))
    fun songs(): Set<String> = File(root, "audio").walk().filter { it.isFile }.map { it.name }.toSet()

    /** «Keep Liked Songs offline», as 2.0 kept it: one for the phone. */
    fun consent(on: Boolean) = context.getSharedPreferences("square_downloads", 0).edit().putBoolean("liked_songs", on).commit()

    /** [missing] were asked for and never arrived; [gone] are in the index, and not on the phone any more. */
    fun twoPointZero(lists: Map<String, List<Int>>, missing: Set<Int> = emptySet(), gone: Set<Int> = emptySet(), loose: Set<Int> = emptySet()) {
        root.mkdirs()
        index.writeText(content(lists, missing, loose).toString())
        for (n in lists.values.flatten().toSet() + loose - missing - gone) audio(n).apply { parentFile!!.mkdirs(); writeText("song $n") }
    }

    /** The beta, with the question never answered. [own]: what each account has downloaded since. */
    fun betaWaiting(lists: Map<String, List<Int>>, own: Map<String, Map<String, List<Int>>> = emptyMap()) {
        twoPointZero(lists)
        for (n in own.values.flatMap { it.values.flatten() }) audio(n).apply { parentFile!!.mkdirs(); writeText("song $n") }
        accounts.writeText(buildJsonObject {
            putJsonObject("accounts") { own.forEach { (who, theirs) -> put(space(who), content(theirs, emptySet(), emptySet(), 2)) } }
            put("assets", files(lists.values.flatten() + own.values.flatMap { it.values.flatten() }))
            put("legacy", content(lists, emptySet(), emptySet(), 2))
        }.toString())
    }

    /** The beta, with everything given to [who]: second copies, under names of its own. */
    fun betaGiven(who: String, lists: Map<String, List<Int>>, own: Map<String, List<Int>> = emptyMap()) {
        twoPointZero(lists + own)
        val whole = content(lists.mapKeys { "downloads:legacy:" + digest(it.key) } + own, emptySet(), emptySet(), 2)
        accounts.writeText(buildJsonObject {
            putJsonObject("accounts") { put(space(who), JsonObject(whole + ("legacyOwnerUris" to buildJsonObject {
                lists.keys.forEach { put("downloads:legacy:" + digest(it), it) }
            }))) }
            put("assets", files((lists.values + own.values).flatten()))
            put("legacyAssignedTo", space(who))
        }.toString())
    }

    private fun space(who: String) = localAccountKey(HistoryAccount(who))

    private fun files(songs: Collection<Int>) = buildJsonObject {
        songs.toSet().forEach { n -> putJsonObject(uri(n)) {
            put("trackId", id(n)); put("format", "OGG_VORBIS_320"); put("bytes", 1_000); put("kbps", 320); put("downloadedAt", 1)
        } }
    }

    private fun content(lists: Map<String, List<Int>>, missing: Set<Int>, loose: Set<Int>, version: Int? = null) = buildJsonObject {
        val all = lists.values.flatten().toSet() + loose
        version?.let { put("version", it) }
        put("files", files(all - missing))
        putJsonObject("owners") { lists.forEach { (owner, songs) -> putJsonArray(owner) { songs.forEach { add(uri(it)) } } } }
        putJsonObject("tracks") { all.forEach { n -> putJsonObject(uri(n)) {
            put("uri", uri(n)); put("name", "Song $n"); put("artist", "Artist $n"); put("addedAt", "2026-01-01T00:00:00Z")
        } } }
        putJsonObject("labels") { lists.keys.filter { it.startsWith("spotify:") || it.startsWith("downloads:legacy:") }.forEach { owner ->
            putJsonObject(owner) { put("name", "Playlist ${owner.substringAfterLast(':').take(12)}") }
        } }
    }

    companion object {
        fun digest(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
