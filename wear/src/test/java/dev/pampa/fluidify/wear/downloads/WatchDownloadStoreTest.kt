package dev.pampa.fluidify.wear.downloads

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.protocol.ContextPage
import dev.pampa.fluidify.wear.protocol.LibraryItem
import dev.pampa.fluidify.wear.protocol.LibraryKind
import dev.pampa.fluidify.wear.protocol.WearCodec
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/** The watch's download store, read and written the way the native store lays it out. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class WatchDownloadStoreTest {

    private lateinit var store: WatchDownloadFiles
    private lateinit var authority: WatchDownloadAuthority
    private fun reopen() = WatchDownloadStore(ApplicationProvider.getApplicationContext<WearApp>(), authority).forAccount(authority.capture()!!)
    private val track = "spotify:track:5sWHDYs0csV6RS48xBl0tH"
    private val other = "spotify:track:0000000000000000000001"

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<WearApp>()
        File(app.filesDir, "downloads").deleteRecursively()
        app.getSharedPreferences("watch_download_failures", 0).edit().clear().commit()
        val receipt = File(app.cacheDir, "download-test-receipt.json").apply { delete() }
        val credential = File(app.cacheDir, "download-test-credential.json").apply {
            writeText("""{"auth_type":1,"username":"synthetic-A","auth_data":"AQ=="}""")
        }
        authority = WatchDownloadAuthority(receipt, credential)
        store = reopen()
    }

    private fun sidecar(uri: String) =
        """{"v":1,"uri":"$uri","trackId":"x","format":"OGG_VORBIS_160","name":"Song","durationMs":200000,""" +
            """"artists":[{"name":"Artist","uri":"spotify:artist:a"}],"album":"Album","coverUrl":"https://i.scdn.co/image/ab"}"""

    private fun arrive(uri: String) {
        val part = store.partFile(uri)!!
        part.parentFile!!.mkdirs()
        part.writeBytes(ByteArray(10))
        assertTrue(store.adopt(uri, sidecar(uri)))
    }

    @Test
    fun pathsAreTheNativeStoresShards() {
        // native/src/downloads.rs: <root>/audio/<xx>/<rest>, <root>/meta/<xx>/<rest>.json
        assertTrue(store.audioFile(track)!!.path.replace('\\', '/').endsWith("audio/b3/9fe8081e1f4c54be38e8d6f9f12bb9"))
        assertTrue(store.metaFile(track)!!.path.replace('\\', '/').endsWith("meta/b3/9fe8081e1f4c54be38e8d6f9f12bb9.json"))
        assertNull(store.audioFile("spotify:album:5sWHDYs0csV6RS48xBl0tH"))
    }

    @Test
    fun aTrackIsThereOnlyOnceItsSidecarIs() {
        store.keep("spotify:playlist:p", "Run")
        store.setTracks("spotify:playlist:p", listOf(track, other), whole = true)
        assertEquals(listOf(track, other), store.pending())
        store.partFile(track)!!.apply { parentFile!!.mkdirs(); writeBytes(ByteArray(10)) }
        assertFalse("a .part is not a download", store.has(track))
        assertTrue(store.adopt(track, sidecar(track)))
        assertTrue(store.has(track))
        assertEquals(listOf(other), store.pending())
        assertEquals(160, store.kbpsOf(store.sidecar(track)))
    }

    @Test
    fun whatTheStoreHasSeenIsRememberedUntilItIsToldTheFilesMoved() {
        assertFalse(store.has(track))
        // The engine writes its own downloads, behind the store's back.
        store.audioFile(track)!!.apply { parentFile!!.mkdirs(); writeBytes(ByteArray(1)) }
        store.metaFile(track)!!.apply { parentFile!!.mkdirs(); writeText("{}") }
        assertFalse("remembered, not looked at again", store.has(track))
        store.invalidate(track)
        assertTrue(store.has(track))
        store.delete(track)
        assertFalse(store.has(track))
    }

    @Test
    fun invalidatingEverythingLooksAtEveryTrackAgain() {
        assertFalse(store.has(track))
        assertFalse(store.has(other))
        store.audioFile(other)!!.apply { parentFile!!.mkdirs(); writeBytes(ByteArray(1)) }
        store.metaFile(other)!!.apply { parentFile!!.mkdirs(); writeText("{}") }
        store.invalidateAll()
        assertTrue(store.has(other))
        assertFalse(store.has(track))
    }

    @Test
    fun droppingAPlaylistKeepsTracksAnotherOneStillWants() {
        store.keep("spotify:playlist:a", "A")
        store.keep("spotify:album:b", "B")
        store.setTracks("spotify:playlist:a", listOf(track, other), whole = true)
        store.setTracks("spotify:album:b", listOf(track), whole = true)
        arrive(track)
        arrive(other)
        store.drop("spotify:playlist:a")
        assertTrue("still in B", store.has(track))
        assertFalse("only A had it", store.has(other))
    }

    @Test
    fun removingAPlaylistWithAPartialAlbumFromEachOlderPhoneOnlyKeepsKnownSharedSongs() = runTest {
        val album = "spotify:album:b"
        val playlist = "spotify:playlist:a"
        val from201 = vecchia.v201.ContextPage(album, "B", tracks = listOf(
            vecchia.v201.LibraryItem(track, "Song", kind = vecchia.v201.LibraryKind.TRACK)))
        val fromBeta = vecchia.beta7.ContextPage(album, "B", tracks = listOf(
            vecchia.beta7.LibraryItem(track, "Song", kind = vecchia.beta7.LibraryKind.TRACK)))
        // The 3.0.0 codec is unchanged. WearLibrarySource.page sends rows and, for an
        // album it cannot vouch for, a larger total for older watches.
        val from300 = ContextPage(album, "B", tracks = listOf(LibraryItem(track, "Song", kind = LibraryKind.TRACK)),
            rows = 1, total = 2, whole = false)
        val pages = listOf(
            "2.0.1" to vecchia.v201.WearCodec.encode(vecchia.v201.ContextPage.serializer(), from201),
            "2.1 beta 7" to vecchia.beta7.WearCodec.encode(vecchia.beta7.ContextPage.serializer(), fromBeta),
            "3.0.0" to WearCodec.encode(ContextPage.serializer(), from300),
        )
        for ((phone, bytes) in pages) {
            val page = WearCodec.decode(ContextPage.serializer(), bytes)
            val read = CompleteTrackList.read(2_000, 200) { _, _ -> page }!!
            assertFalse(phone, read.whole)
            store.keep(album, "B")
            store.follow(album, read)
            store.keep(playlist, "A")
            store.setTracks(playlist, listOf(track, other), whole = true)
            arrive(track)
            arrive(other)
            store.drop(playlist)
            assertTrue(phone, store.has(track))
            assertFalse(phone, store.audioFile(other)!!.exists())
            store.drop(album)
        }
    }

    @Test
    fun anEmptyListAndADamagedAsideDoNotVetoExplicitEdits() {
        val playlist = "spotify:playlist:a"
        store.keep(playlist, "A")
        store.keep("spotify:album:b", "B")
        store.setTracks(playlist, listOf(track, other), whole = true)
        arrive(track)
        arrive(other)
        store.setTracks(playlist, listOf(track), whole = true)
        assertFalse(store.has(other))
        store.drop("spotify:album:b")
        File(store.root, "owners.json.damaged").writeText("[{")
        store.drop(playlist)
        assertFalse(store.has(track))
    }

    @Test
    fun removingTheLastListAlsoRemovesAnInterruptedSidecarWrite() {
        store.keep("spotify:playlist:a", "A")
        store.setTracks("spotify:playlist:a", listOf(track), whole = true)
        val tmp = File(store.metaFile(track)!!.path + ".tmp").apply { parentFile!!.mkdirs(); writeText("{") }
        val part = store.partFile(track)!!.apply { parentFile!!.mkdirs(); writeText("partial") }
        val identity = store.partIdentityFile(track)!!.apply { writeText("file") }
        store.drop("spotify:playlist:a")
        for (file in listOf(tmp, part, identity)) assertFalse(file.name, file.exists())
    }

    @Test
    fun aTrackTakenOutOfThePlaylistLeavesTheDisk() {
        store.keep("spotify:playlist:a", "A")
        store.setTracks("spotify:playlist:a", listOf(track, other), whole = true)
        arrive(track)
        arrive(other)
        store.setTracks("spotify:playlist:a", listOf(track), whole = true)
        assertFalse(store.has(other))
    }

    @Test
    fun offlineTracksComeFromTheSidecars() {
        store.keep("spotify:playlist:a", "A")
        store.setTracks("spotify:playlist:a", listOf(track, other), whole = true)
        arrive(track)
        val tracks = store.offlineTracks("spotify:playlist:a")
        assertEquals(1, tracks.size)
        assertEquals("Song", tracks[0].name)
        assertEquals("Artist", tracks[0].artist)
        assertEquals("spotify:artist:a", tracks[0].artistUri)
        assertEquals(200_000L, tracks[0].durationMs)
    }

    @Test
    fun theListSurvivesARestart() {
        store.keep("spotify:playlist:a", "A")
        store.setTracks("spotify:playlist:a", listOf(track), whole = true)
        val again = reopen()
        assertEquals(listOf(track), again.owners.value.single().tracks)
    }

    @Test
    fun formatNamesToKbps() {
        assertEquals(320, WatchDownloadStore.formatKbps("OGG_VORBIS_320"))
        assertEquals(96, WatchDownloadStore.formatKbps("OGG_VORBIS_96"))
        assertNull(WatchDownloadStore.formatKbps("MP3_160_ENC"))
        assertNull(WatchDownloadStore.formatKbps(null))
    }

    @Test fun unavailableTracksStopRetryingAfterThreePassesAndSurviveRestart() {
        store.clearFailure(track)
        store.keep("spotify:playlist:a", "A")
        store.setTracks("spotify:playlist:a", listOf(track), whole = true)
        repeat(2) { store.recordFailure(track) }
        assertEquals(listOf(track), store.pending())
        store.recordFailure(track)
        assertTrue(store.pending().isEmpty())
        assertEquals(1, store.unavailableCount())
        val again = reopen()
        assertEquals(1, again.unavailableCount())
        again.delete(track)
        assertEquals(listOf(track), again.pending())
    }
}
