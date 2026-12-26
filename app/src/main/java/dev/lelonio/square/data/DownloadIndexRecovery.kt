// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

import android.content.Context
import android.util.JsonReader
import android.util.JsonToken
import dev.pampa.fluidify.wear.protocol.SpotifyIds
import java.io.File
import java.io.IOException
import java.io.StringReader
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest

/** File.exists/isFile and listFiles turn permission and I/O errors into absence. Only ENOENT means absence here. */
private fun File.attributesOrNull(): BasicFileAttributes? = try {
    Files.readAttributes(toPath(), BasicFileAttributes::class.java, NOFOLLOW_LINKS)
} catch (_: NoSuchFileException) {
    null
}

internal fun File.downloadSize(): Long? {
    val attributes = attributesOrNull() ?: return null
    if (!attributes.isRegularFile) throw IOException("Expected a download file")
    return attributes.size()
}

internal fun File.downloadBytes(): ByteArray? {
    val expected = downloadSize() ?: return null
    return Files.readAllBytes(toPath()).also {
        if (it.size.toLong() != expected) throw IOException("Incomplete read")
    }
}

internal fun File.downloadChildren(required: Boolean = false): Array<File> {
    val attributes = attributesOrNull()
    if (attributes == null && !required) return emptyArray()
    if (attributes?.isDirectory != true) throw IOException("Expected a download directory")
    return listFiles() ?: throw IOException("Could not list downloads")
}

/** A second read on the next ready() must start from scratch if even one shard was unavailable. */
internal fun downloadedAudio(root: File): Map<String, Long> = buildMap {
    for (shard in File(root, "audio").downloadChildren()) {
        if (shard.name.length != 2) continue
        for (audio in shard.downloadChildren(required = true)) {
            if ('.' in audio.name) continue // .part and its identity are not songs
            val size = audio.downloadSize() ?: throw IOException("Audio disappeared during recovery")
            put(shard.name + audio.name, size)
        }
    }
}

/** Only account namespaces, never names or track metadata. The audience is frozen at repair time. */
internal data class RecoveryRecipients(val restored: Set<String>, val informed: Set<String> = emptySet())

/**
 * Never rename the live index out of the way. A missing index would mean "import 2.0" to an older app.
 * The copy is synced before publication. Retry after process death or a full disk reuses the same copy.
 * The pending suffix survives a crash between index publication and recording who needs a notice.
 */
internal class DamagedDownloadIndexes(context: Context, index: File) {
    private val directory = File(index.parentFile, index.name + ".damaged")
    private val notices by lazy { context.getSharedPreferences("download_index_notices", Context.MODE_PRIVATE) }

    fun present(): Boolean = directory.attributesOrNull() != null

    fun save(bytes: ByteArray) {
        Files.createDirectories(directory.toPath())
        val name = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val pending = File(directory, "$name.pending")
        if (pending.downloadBytes()?.contentEquals(bytes) != true) writeIndexBytes(pending, bytes)
    }

    /** Snapshot the recipients before later downloads can make a previously empty account look affected. */
    fun recipients(restored: () -> Set<String>): RecoveryRecipients {
        val copies = directory.downloadChildren().filter { it.extension == "pending" }
        if (copies.isEmpty()) return RecoveryRecipients(
            notices.getStringSet("restored", null).orEmpty(), notices.getStringSet("informed", null).orEmpty())
        val recipients = RecoveryRecipients(restored())
        if (remember(recipients)) try {
            for (copy in copies) {
                val saved = File(directory, copy.nameWithoutExtension + ".json")
                Files.move(copy.toPath(), saved.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            }
        } catch (_: IOException) {
            android.util.Log.w("DownloadStore", "recovery notice may be repeated")
        }
        return recipients
    }

    fun remember(recipients: RecoveryRecipients): Boolean = notices.edit()
        .putStringSet("restored", recipients.restored).putStringSet("informed", recipients.informed).commit()
}

/**
 * Read only the intact prefix, with a JSON reader tracking nesting and escapes. Never search for an id
 * in arbitrary text. Neither assets, old lists, staged writes nor the current login prove ownership.
 * A completed accounts[namespace].files[uri] must identify exactly the same song as its path and card.
 * The input is already in memory. An IOException here is a malformed token or end of text, never disk I/O.
 */
internal fun survivingDownloadClaims(text: String): Map<String, Set<String>> {
    val claims = mutableMapOf<String, MutableSet<String>>()
    val reader = JsonReader(StringReader(text))
    var supported = true
    try {
        reader.fields { field ->
            when (field) {
                "version" -> if (reader.nextLong() != 1L) supported = false
                "legacy" -> reader.fields { part ->
                    if (part != "version") reader.skipValue()
                    else if (reader.nextLong() !in 1L..2L) supported = false
                }
                "accounts" -> reader.fields { namespace ->
                    if (!namespace.matches(ACCOUNT_KEY)) reader.skipValue()
                    else reader.fields { part ->
                        when (part) {
                            "version" -> if (reader.nextLong() !in 1L..2L) supported = false
                            "files" -> reader.fields { uri ->
                                var id: String? = null
                                reader.fields { key ->
                                    if (key == "trackId" && reader.peek() == JsonToken.STRING) id = reader.nextString()
                                    else reader.skipValue()
                                }
                                if (id != null && id == SpotifyIds.trackHex(uri)) {
                                    claims.getOrPut(namespace) { mutableSetOf() }.add(uri)
                                }
                            }
                            else -> reader.skipValue()
                        }
                    }
                }
                else -> reader.skipValue()
            }
        }
    } catch (_: IOException) {
        // The last value was torn. Only records closed before it count.
    } catch (_: IllegalStateException) {
        // A token of the wrong kind. Do not try to resynchronise at a later brace.
    } catch (_: NumberFormatException) {
        // A non-numeric version.
    }
    check(supported) { "Unsupported account download index" }
    return claims
}

private inline fun JsonReader.fields(read: (String) -> Unit) {
    // A later writer may have changed a field's type and put its version *after* that field.
    // Skip a well-delimited value in full, but never scan past broken JSON syntax.
    if (peek() != JsonToken.BEGIN_OBJECT) {
        skipValue()
        return
    }
    beginObject()
    while (hasNext()) read(nextName())
    endObject()
}

private val ACCOUNT_KEY = Regex("[0-9a-f]{64}")
