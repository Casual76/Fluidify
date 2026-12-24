package dev.lelonio.square.wear

import dev.pampa.fluidify.wear.protocol.*
import org.junit.Assert.*
import org.junit.Test

class WatchDownloadStatusBoundaryTest {
    @Test fun statusIngressRejectsLegacyAndLateAAndRestoresOnlyAuthorizedOfflineInventory() {
        var account: PendingWatchDownloads.Scope? = PendingWatchDownloads.Scope("a", "a-1")
        val disk = mutableMapOf<String, String>()
        fun boundary() = WatchDownloadStatusBoundary({ account }, { captured, block -> if (captured == account) block() },
            { disk[it] }, { key, value -> disk[key] = value })
        val remote = boundary()
        fun send(namespace: String?, session: String?, title: String) = remote.onStatus(WearCodec.encode(
            WatchDownloads.serializer(), WatchDownloads(owners = listOf(WatchDownloadOwner("spotify:playlist:p", title)),
                accountSession = session, accountNamespace = namespace)))
        send(null, null, "legacy")
        assertNull(remote.status.value)
        send("a", "a-1", "A")
        assertEquals("A", remote.status.value!!.owners.single().title)
        account = PendingWatchDownloads.Scope("b", "b-1")
        remote.accountChanged()
        assertNull(remote.status.value)
        send("a", "a-1", "late A")
        assertNull(remote.status.value)
        send("b", "b-1", "B")
        account = PendingWatchDownloads.Scope("a", "a-2")
        val restarted = boundary()
        restarted.accountChanged() // Local authority, no online lookup or transport.
        assertEquals("A", restarted.status.value!!.owners.single().title)
        assertEquals("a-2", restarted.status.value!!.accountSession)
        account = null
        restarted.accountChanged()
        assertNull(restarted.status.value)
        assertEquals(setOf("a", "b"), disk.keys)
    }

    /** What a list may be cut by: the word of a watch, of this account, since it is in; and 2.0's, which does not say whose. */
    @Test fun theLastWordIsOfThisAccountAndOfNow() {
        var account: PendingWatchDownloads.Scope? = PendingWatchDownloads.Scope("a", "a-1")
        val remote = WatchDownloadStatusBoundary({ account }, { captured, block -> if (captured == account) block() }, { null }, { _, _ -> })
        fun say(session: String?, tracks: Int, at: Long) = remote.onStatus(WearCodec.encode(WatchDownloads.serializer(), WatchDownloads(
            owners = listOf(WatchDownloadOwner("spotify:playlist:p", "P", tracks = tracks)), accountSession = session, accountNamespace = "a", updatedAtEpochMs = at)))
        fun said() = remote.reported?.owners?.single()?.tracks
        say("b-1", 9, 1); assertNull("another session's", said())
        say(null, 5, 2); assertEquals(5, said())
        say("a-1", 7, 3); assertEquals(7, said())
        say("a-1", 0, 1); assertEquals("late", 7, said())
        account = PendingWatchDownloads.Scope("a", "a-2")
        remote.accountChanged()
        assertNull("of before", said())
    }
}
