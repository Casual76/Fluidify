package dev.lelonio.square.wear

import dev.pampa.fluidify.wear.protocol.DownloadRequest
import dev.pampa.fluidify.wear.protocol.WearCodec
import java.util.UUID
import kotlinx.serialization.builtins.ListSerializer

/**
 * What 2.0.1 left in its queue for the watch, which had one for everybody: 3.0.0 looked only in the account's, and it
 * stayed there. Only for whoever was in when 2.0.1 was replaced ([dev.lelonio.square.data.AccountLocalDataCoordinator.wasThere]):
 * 2.0.1 itself would have sent it as theirs. Anybody else's word for it is a guess, and it is left alone.
 */
internal object OldWatchRequests {
    private val serializer = ListSerializer(DownloadRequest.serializer())

    /** @param left what stays under no name; null when nothing does. */
    class Taken(val queue: String, val left: String?)

    /**
     * [old] before what is in [queue], the account's own since 3.0; null when it is not to be touched.
     *
     * An old removal never goes. What is asked on the wrist leaves no trace here: the collection may have been kept again
     * there since, and its songs would be deleted. Whoever still wants it gone says so again with one touch. So of each
     * collection only its last word is moved, and only when that is to keep it.
     *
     * With no [queue] nothing was asked on this phone in 3.0, and the settings of the downloads go too. With one, even
     * empty, more was asked since, and what has gone is not written anywhere: only what is to be kept is moved, and only
     * where nothing newer waits. Asked once: later the newer word would have gone, and the old one would seem the last.
     */
    fun take(old: String, queue: String?, account: String): Taken? {
        val requests = read(old) ?: return null
        // Somebody else's Liked Songs in it: 2.0.1 had more than one person, and whose the rest is nobody can say.
        val hearts = "spotify:user:$account:collection"
        if (requests.any { it.owner?.endsWith(":collection") == true && it.owner != hearts }) return null
        val since = if (queue == null) null else read(queue) ?: return null
        val asked = since.orEmpty().mapNotNull { it.owner }.toSet()
        val last = requests.filter { it.owner != null }.associateBy { it.owner }
        val (mine, left) = requests.partition {
            if (it.owner == null) since == null else it.keep && last[it.owner] === it && it.owner !in asked
        }
        // 3.0 sends nothing that has no name of its own.
        val named = mine.map { it.copy(requestId = it.requestId ?: UUID.randomUUID().toString()) }
        return Taken(write(named + since.orEmpty()), left.takeIf { it.isNotEmpty() }?.let(::write))
    }

    private fun read(text: String) = runCatching { WearCodec.json.decodeFromString(serializer, text) }.getOrNull()
    private fun write(requests: List<DownloadRequest>) = WearCodec.json.encodeToString(serializer, requests)
}
