// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.testing

import android.content.Context
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.DownloadStore
import dev.lelonio.square.data.HistoryAccount
import dev.lelonio.square.data.localAccountKey
import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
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
    fun card(n: Int) = File(File(root, "meta"), id(n).take(2)).resolve(id(n).drop(2) + ".json")

    /** A song as the engine puts it down (native/src/downloads.rs of 2.0.1): the audio, and its card. */
    fun song(n: Int, card: Boolean = true) {
        audio(n).apply { parentFile!!.mkdirs(); writeText("song $n") }
        if (card) card(n).apply { parentFile!!.mkdirs(); writeText("""{"v":1,"uri":"${uri(n)}","trackId":"${id(n)}","fileId":"ff$n",
            "format":"OGG_VORBIS_320","bytes":1000,"key":"00112233445566778899aabbccddeeff","name":"Card $n","durationMs":200000,
            "isExplicit":${n % 2 == 0},"artists":[{"name":"One $n","uri":"spotify:artist:a$n"},{"name":"Two","uri":""}],"album":"Album $n",
            "albumArtists":["X"],"number":1,"discNumber":1,"coverUrl":"https://i.scdn.co/image/$n","downloadedAt":${1_000 + n}}""") }
    }

    /** What the engine does when a download is taken away (native/src/downloads.rs, `remove_track`). */
    fun remove(uri: String) { uri.takeLast(19).trimStart('0').toIntOrNull()?.let { card(it).delete(); audio(it).delete() } }

    /** The song is there, and its card is not, or was cut half way. */
    fun loseCard(n: Int, torn: Boolean = false) = card(n).run { if (torn) writeText(readText().take(80)) else delete() }

    /**
     * What two savings close together did to the list of 2.0.1, which put both through one temporary file: it is
     * nowhere, cut half way, only beside its place, cut in both, or the one of before the last songs.
     */
    fun loseList(how: String, later: Set<Int> = emptySet()) {
        val whole = index.readText()
        val beside = File(root, "index.json.tmp")
        when (how) {
            "nowhere" -> index.delete()
            "torn" -> index.writeText(whole.take(whole.length / 2))
            "beside" -> { index.delete(); beside.writeText(whole) }
            "torn, and whole beside" -> { index.writeText(whole.take(whole.length / 2)); beside.writeText(whole) }
            "torn twice" -> { index.writeText(whole.take(whole.length / 2)); beside.writeText(whole.take(whole.length / 3)) }
            "of before" -> Json.parseToJsonElement(whole).jsonObject.let { all ->
                index.writeText(JsonObject(all + ("files" to JsonObject(all.getValue("files").jsonObject - later.map(::uri).toSet()))).toString())
            }
            else -> error(how)
        }
    }

    /** The beta, on a phone whose list 2.0.1 had lost: it wrote that there was nothing to give. */
    fun betaLost(own: Map<String, Map<String, List<Int>>>) {
        for (n in own.values.flatMap { it.values.flatten() }) song(n)
        accounts.writeText(buildJsonObject {
            putJsonObject("accounts") { own.forEach { (who, theirs) -> put(space(who), content(theirs, emptySet(), emptySet(), 2)) } }
            put("assets", files(own.values.flatMap { it.values.flatten() }))
        }.toString())
    }

    fun songs(): Set<String> = File(root, "audio").walk().filter { it.isFile }.map { it.name }.toSet()

    /** «Keep Liked Songs offline», as 2.0 kept it: one for the phone. */
    fun consent(on: Boolean) = context.getSharedPreferences("square_downloads", 0).edit().putBoolean("liked_songs", on).commit()

    /**
     * [missing] were asked for and never arrived; [gone] are in the index, and only their card is on the phone; of
     * [removed] there is neither: they were taken away, and the list that said so was lost.
     */
    fun twoPointZero(lists: Map<String, List<Int>>, missing: Set<Int> = emptySet(), gone: Set<Int> = emptySet(), loose: Set<Int> = emptySet(),
        removed: Set<Int> = emptySet()) {
        root.mkdirs()
        index.writeText(content(lists, missing, loose).toString())
        for (n in lists.values.flatten().toSet() + loose - missing - removed) { song(n); if (n in gone) audio(n).delete() }
    }

    /** The beta, with the question never answered. [own]: what each account has downloaded since. */
    fun betaWaiting(lists: Map<String, List<Int>>, own: Map<String, Map<String, List<Int>>> = emptyMap()) {
        twoPointZero(lists)
        for (n in own.values.flatMap { it.values.flatten() }) song(n)
        accounts.writeText(buildJsonObject {
            putJsonObject("accounts") { own.forEach { (who, theirs) -> put(space(who), content(theirs, emptySet(), emptySet(), 2)) } }
            put("assets", files(lists.values.flatten() + own.values.flatMap { it.values.flatten() }))
            put("legacy", content(lists, emptySet(), emptySet(), 2))
        }.toString())
    }

    /** The beta, with everything given to [who]: second copies, under names of its own. */
    fun betaGiven(who: String, lists: Map<String, List<Int>>, own: Map<String, List<Int>> = emptyMap()) {
        twoPointZero(lists + own)
        lists.values.flatten().forEach { song(it) }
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
