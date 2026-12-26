package dev.pampa.fluidify.wear.downloads

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlin.random.Random
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vecchia.beta7.WatchDownloadAuthority as AuthorityB7
import vecchia.beta7.WatchDownloadStore as StoreB7
import vecchia.v201.WatchDownloadStore as Store201

/**
 * The music a watch already keeps, written by the stores of 2.0.1 and of the beta themselves, found
 * by this version with no phone and no network anywhere.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class VecchiDownloadOrologioTest {
    private val songs = (0..9).map { "spotify:track:" + "0".repeat(21) + it }
    private val run = "spotify:playlist:corsa"
    private val home = "spotify:album:casa"
    /** The watch goes off: nothing of the app may catch it. */
    private class Off : Error()
    private val folders = mutableListOf<File>()
    @After fun tidy() {
        folders.forEach { it.deleteRecursively() }
        WatchDownloadFiles.readLists = { it.readText() }
    }

    private inner class Disk {
        private val base = ApplicationProvider.getApplicationContext<Context>()
        private val unique = UUID.randomUUID().toString()
        private val dir = Files.createTempDirectory(base.cacheDir.toPath(), "vecchi-").toFile().also { folders += it }
        val context: Context = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir() = File(dir, "files").apply { mkdirs() }
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences("$unique-$name", mode)
        }
        val downloads = File(context.filesDir, "downloads")
        val receipt = File(dir, "receipt.json")
        val credential = File(context.filesDir, "librespot/reusable/credentials.json")
        fun signedIn(name: String) = credential.apply { parentFile!!.mkdirs() }
            .writeText("""{"auth_type":1,"username":"$name","auth_data":"AQID"}""")

        /** A new process of this version: [steps] of the move, and then the watch goes off. */
        fun open(steps: Int = Int.MAX_VALUE): WatchDownloadStore {
            var left = steps
            return WatchDownloadStore(context, WatchDownloadAuthority(receipt, credential), onStep = { if (left-- <= 0) throw Off() })
        }
        /** Every song's bytes on the disk, however many times, by content. */
        fun kept(): List<String> = downloads.walkTopDown().filter { it.isFile && "/audio/" in it.invariantSeparatorsPath && !it.name.contains(".part") }
            .map { it.readText() }.sorted().toList()
    }
    private fun song(uri: String) = "suono di $uri " + "x".repeat(200)
    private fun sidecar(uri: String, format: String = "OGG_VORBIS_160") =
        """{"uri":"$uri","fileId":"f","format":"$format","name":"Brano ${uri.last()}","artists":[]}"""

    private fun Disk.from201(): Store201 = Store201(context).also { old ->
        old.keep(run, "Corsa"); old.setTracks(run, songs.take(6))
        old.keep(home, "Casa"); old.setTracks(home, songs.drop(4))
        for (uri in songs) {
            old.partFile(uri)!!.apply { parentFile!!.mkdirs(); writeText(song(uri)) }
            assertTrue(old.adopt(uri, sidecar(uri)))
        }
    }
    private fun WatchDownloadStore.isAllThere(message: String = "") {
        assertEquals(message, listOf("Corsa", "Casa"), owners.value.map { it.title })
        assertTrue(message, isComplete(run) && isComplete(home))
        assertEquals(message, songs.take(6).map { "Brano ${it.last()}" }, offlineTracks(run).map { it.name })
        val files = forAccount(authority.capture()!!)
        for (uri in songs) assertEquals(message, song(uri), files.audioFile(uri)!!.readText())
    }

    @Test fun from201TheMusicIsThereAtTheFirstStart() {
        val disk = Disk(); disk.from201(); disk.signedIn("alba")
        val store = disk.open()
        store.isAllThere()
        assertFalse("nothing to ask", store.hasLegacy())
        assertEquals("moved, not copied", songs.map(::song).sorted(), disk.kept())
        disk.open().isAllThere("the second start")
        // Let go now is let go.
        val again = disk.open()
        again.forAccount(again.authority.capture()!!).drop(run)
        assertEquals(listOf("Casa"), disk.open().owners.value.map { it.title })
    }

    /** The phone could not read all of the list: what comes in comes in, and no file goes. Then it could, and one was taken out. */
    @Test fun aListThatIsNotWholeTakesNoFileAway() {
        val disk = Disk(); disk.from201(); disk.signedIn("alba")
        val store = disk.open()
        val files = store.forAccount(store.authority.capture()!!)
        val new = "spotify:track:" + "0".repeat(20) + "77"
        for (read in listOf(listOf(songs[1], new), listOf(new), emptyList())) {
            files.setTracks(run, read, whole = false)
            assertEquals((songs.take(6) + new).toSet(), files.owners.value.first { it.uri == run }.tracks.toSet())
            assertEquals(songs.map(::song).sorted(), disk.kept())
        }
        files.setTracks(run, emptyList(), whole = true)
        assertEquals("a list with nothing in it says nothing", songs.map(::song).sorted(), disk.kept())
        files.setTracks(run, songs.subList(1, 6) + new, whole = true)
        assertEquals((songs - songs[0]).map(::song).sorted(), disk.kept())
        assertEquals(listOf(new), files.pending())
    }

    /** It went from Spotify before it came to the watch: there is no file to keep, and nothing to go on trying for. */
    @Test fun aSongGoneBeforeItCameIsNotWaitedFor() {
        val disk = Disk(); disk.from201(); disk.signedIn("alba")
        val store = disk.open()
        val files = store.forAccount(store.authority.capture()!!)
        val gone = "spotify:track:" + "0".repeat(20) + "77"
        files.setTracks(run, songs.take(6) + gone, whole = true)
        assertEquals(listOf(gone), files.pending())
        files.follow(run, CompleteTrackList.Read("Corsa", songs.take(6) + gone, whole = true, nameless = setOf(songs[0], gone)))
        assertTrue(files.pending().isEmpty() && files.isComplete(run))
        assertEquals("the one that is here stays, name or no name", songs.map(::song).sorted(), disk.kept())
    }

    /** Gone from Spotify, and on the watch all the same, because another list brought it: it is in this one too, and outlives the other. */
    @Test fun aSongGoneFromSpotifyThatAnotherListBroughtIsInThisOneToo() {
        val disk = Disk(); disk.from201(); disk.signedIn("alba")
        val store = disk.open()
        val files = store.forAccount(store.authority.capture()!!)
        val gone = songs[9] // of «Casa» alone
        files.follow(run, CompleteTrackList.Read("Corsa", songs.take(6) + gone, whole = true, nameless = setOf(gone)))
        assertEquals(songs.take(6) + gone, files.owners.value.first { it.uri == run }.tracks)
        assertTrue(files.pending().isEmpty() && files.isComplete(run))
        files.drop(home)
        assertEquals((songs.take(6) + gone).map(::song).sorted(), disk.kept())
    }

    @Test fun switchedOffAnywhereItIsAllThereAfterwards() {
        for (merging in listOf(false, true)) {
            var steps = 0
            while (true) {
                val disk = Disk(); disk.from201(); disk.signedIn("alba")
                // The account has a folder already: song by song, and not the two folders at a stroke.
                if (merging) File(disk.downloads, "accounts/${WatchDownloadAuthority.namespace("alba")}/audio/00/altro.part")
                    .apply { parentFile!!.mkdirs(); writeText("a") }
                val off = runCatching { disk.open(steps) }.exceptionOrNull()
                if (off == null) break
                assertTrue("$off", off is Off)
                assertEquals("step $steps: nothing lost, nothing twice", songs.map(::song).sorted(), disk.kept())
                disk.open().isAllThere("step $steps")
                assertEquals(songs.map(::song).sorted(), disk.kept())
                steps++
            }
            assertTrue("$steps", steps >= 5)
        }
    }

    /** A marker the watch had no time to write is no marker, and not somebody else's either. */
    @Test fun anEmptyMarkerDoesNotLoseTheMusic() {
        val disk = Disk(); disk.from201(); disk.signedIn("alba")
        File(disk.downloads, "legacy-claim").writeText("")
        disk.open().isAllThere()
    }

    @Test fun aWatchNotSignedInYetFindsItsMusicWhenItIs() {
        val disk = Disk(); disk.from201()
        val store = disk.open()
        assertTrue(store.owners.value.isEmpty())
        disk.signedIn("alba")
        assertTrue(store.authority.confirm("alba", store.authority.startTicket()))
        store.isAllThere()
    }

    @Test fun itIsAQuestionOnlyWhenAnotherAccountKeepsMusicHere() {
        val disk = Disk()
        // The beta, with "bruno" and a list of his own; what 2.0.1 left was never given to anybody.
        disk.signedIn("bruno")
        val before = StoreB7(disk.context, AuthorityB7(disk.receipt, disk.credential))
        before.forAccount(before.authority.capture()!!).keep("spotify:playlist:bruno", "Di Bruno")
        disk.receipt.delete()
        disk.from201(); disk.signedIn("alba")
        val store = disk.open()
        assertTrue(store.hasLegacy())
        assertTrue(store.owners.value.isEmpty())
        assertEquals("not touched", songs.map(::song).sorted(), disk.kept())
        store.claimLegacy(store.authority.capture()!!)
        store.isAllThere()
        assertFalse(store.hasLegacy())
        assertEquals(songs.map(::song).sorted(), disk.kept())
        disk.receipt.delete(); disk.signedIn("bruno")
        assertEquals(listOf("Di Bruno"), disk.open().owners.value.map { it.title })
    }

    private fun Disk.betaStore() = StoreB7(context, AuthorityB7(receipt, credential))
    private fun Disk.assignedByTheBeta(): String {
        from201(); signedIn("alba")
        val beta = betaStore()
        beta.claimLegacy(beta.authority.capture()!!)
        assertEquals("the beta left each song twice", 20, kept().size)
        return beta.authority.capture()!!.namespace
    }

    @Test fun theBetasDuplicatesGoWhenTheCopyIsTheSame() {
        val disk = Disk(); disk.assignedByTheBeta()
        val store = disk.open()
        store.isAllThere()
        store.dropLegacyDuplicates()
        assertEquals(songs.map(::song).sorted(), disk.kept())
        disk.open().isAllThere()
    }

    @Test fun anyDoubtAboutTheCopyKeepsTheOriginal() {
        val disk = Disk(); val account = File(disk.downloads, "accounts/${disk.assignedByTheBeta()}")
        fun audio(root: File, uri: String) = vecchia.v201.SpotifyIds.trackHex(uri)!!.let { File(root, "audio/${it.take(2)}/${it.drop(2)}") }
        fun meta(root: File, uri: String) = File(audio(root, uri).invariantSeparatorsPath.replace("/audio/", "/meta/") + ".json")
        audio(account, songs[0]).writeText(song(songs[0]).dropLast(1)) // cut short
        audio(account, songs[1]).writeText(song(songs[1]).replaceFirst('s', 'z')) // as long, and not the same
        audio(account, songs[2]).delete()
        meta(account, songs[3]).writeText(sidecar(songs[3], "OGG_VORBIS_320"))
        meta(account, songs[4]).delete()
        disk.open().dropLegacyDuplicates()
        for (uri in songs.take(5)) {
            assertEquals(song(uri), audio(disk.downloads, uri).readText())
            assertEquals(sidecar(uri), meta(disk.downloads, uri).readText())
        }
        for (uri in songs.drop(5)) assertFalse(audio(disk.downloads, uri).exists() || meta(disk.downloads, uri).exists())
    }

    @Test fun switchedOffWhileTidyingLosesNothing() {
        for (steps in 0..12) {
            val disk = Disk(); disk.assignedByTheBeta()
            assertTrue(runCatching { disk.open(steps).dropLegacyDuplicates() }.exceptionOrNull().let { it is Off || it == null })
            val store = disk.open()
            store.isAllThere("$steps")
            store.dropLegacyDuplicates()
            store.isAllThere("$steps")
            assertEquals("$steps", songs.map(::song).sorted(), disk.kept())
        }
    }

    /** The beta had been cut short while copying, or its owner downloaded again without assigning. */
    @Test fun whatTheBetaLeftHalfDoneIsFinishedAndTheAccountsOwnCopyWins() {
        val disk = Disk(); val account = File(disk.downloads, "accounts/${disk.assignedByTheBeta()}")
        File(disk.downloads, "legacy-claimed").delete()
        val copies = File(account, "meta").walkTopDown().filter { it.isFile }.sortedBy { it.path }.toList()
        copies.take(4).forEach { it.delete() }
        copies[0].let { File(it.invariantSeparatorsPath.replace("/meta/", "/audio/").removeSuffix(".json")).delete() }
        File(copies[6].invariantSeparatorsPath.replace("/meta/", "/audio/").removeSuffix(".json") + ".legacy.tmp").writeText("mez")
        copies[5].writeText(copies[5].readText().replace("160", "320"))
        val store = disk.open()
        store.isAllThere()
        assertTrue(copies[5].readText().contains("320"))
        store.dropLegacyDuplicates()
        store.isAllThere()
        assertEquals("only the song in two qualities is still twice", 11, disk.kept().size)
    }

    private fun Disk.oldSongs() = File(downloads, "audio").walkTopDown().filter { it.isFile }.map { it.name }.toList()
    private val Disk.own get() = File(downloads, "accounts/${WatchDownloadAuthority.namespace("alba")}")

    /** Assigned in the beta, and then a list let go: its originals were left where nothing leads to them. */
    @Test fun whatNoListOfTheAccountHasAnyMoreGoesAndTheRestStays() {
        for (steps in listOf(Int.MAX_VALUE) + (0..12)) {
            val disk = Disk(); disk.assignedByTheBeta()
            disk.betaStore().let { it.forAccount(it.authority.capture()!!).drop(run) } // songs 0..3 are only there
            runCatching { disk.open(steps).dropLegacyDuplicates() }.onFailure { if (it !is Off) throw it }
            val store = disk.open()
            store.dropLegacyDuplicates()
            assertEquals("$steps", songs.drop(4).map(::song).sorted(), disk.kept())
            assertTrue(store.isComplete(home))
        }
    }

    @Test fun anOriginalAListStillNeedsGoesBackToIt() {
        for (steps in listOf(Int.MAX_VALUE) + (0..12)) {
            val disk = Disk(); disk.assignedByTheBeta()
            // The account's copies are gone, both files: a store that failed, a download begun again.
            for (kind in listOf("audio", "meta")) File(disk.own, kind).deleteRecursively()
            runCatching { disk.open(steps).dropLegacyDuplicates() }.onFailure { if (it !is Off) throw it }
            val store = disk.open()
            store.dropLegacyDuplicates()
            store.isAllThere("$steps")
            assertEquals("$steps", songs.map(::song).sorted(), disk.kept())
        }
    }

    @Test fun anUnreadPlaylistDoesNotKeepTwoIdenticalCopiesFromTheBeta() {
        val disk = Disk(); disk.assignedByTheBeta()
        val store = disk.open()
        store.forAccount(store.authority.capture()!!).keep("spotify:playlist:nuova", "Nuova")
        store.dropLegacyDuplicates()
        assertEquals(songs.map(::song).sorted(), disk.kept())
    }

    @Test fun nightOnTheChargerNeedsPositiveProofEvenForANonemptyListWrittenByTheBeta() = runTest {
        val disk = Disk(); disk.signedIn("alba")
        val beta = disk.betaStore()
        val old = beta.forAccount(beta.authority.capture()!!)
        old.keep(home, "Casa")
        old.setTracks(home, songs.take(1))
        val extra = songs.last()
        old.partFile(extra)!!.apply { parentFile!!.mkdirs(); writeText(song(extra)) }
        assertTrue(old.adopt(extra, sidecar(extra)))
        val downloads = WatchDownloads(disk.context, WatchDownloadAuthority(disk.receipt, disk.credential),
            scope = backgroundScope, enqueue = { _, _ -> }, publishTransport = {})
        val files = downloads.store.forAccount(downloads.capture()!!)
        downloads.syncOnCharger()
        assertTrue("the old list has no proof", files.has(extra))
        files.setTracks(home, songs.take(1), whole = true)
        files.setTracks(home, songs.take(2), whole = false)
        downloads.syncOnCharger()
        assertTrue("a later partial reading revokes proof", files.has(extra))
        files.setTracks(home, songs.take(2), whole = true)
        downloads.syncOnCharger()
        assertFalse(files.has(extra))
    }

    /** A list kept and never read yet may have any song: nothing is thrown away on its account. */
    @Test fun withAListNotReadYetNothingIsThrownAway() {
        val disk = Disk(); disk.assignedByTheBeta()
        disk.betaStore().let { val files = it.forAccount(it.authority.capture()!!); files.drop(run); files.keep(run, "Corsa") }
        val store = disk.open()
        store.dropLegacyDuplicates()
        assertEquals(songs.map(::song).toSet(), disk.kept().toSet())
        // Read at last: what it wants comes back to it, and nothing is fetched again.
        store.forAccount(store.authority.capture()!!).setTracks(run, songs.take(6), whole = true)
        val later = disk.open()
        later.dropLegacyDuplicates()
        assertTrue(later.isComplete(run) && later.isComplete(home))
        assertEquals(songs.map(::song).sorted(), disk.kept())
    }

    @Test fun aListKeptAgainAndNotReadYetHasTheSongsOfTheOlderOne() {
        val disk = Disk(); disk.from201(); disk.signedIn("alba")
        disk.betaStore().let { it.forAccount(it.authority.capture()!!).keep(run, "Corsa") }
        val store = disk.open()
        store.isAllThere()
        assertEquals(6, store.offlineTracks(run).size)
    }

    /** The account's own list, and not the older one: it used to become an empty list, and the next one kept took its place. */
    @Test fun aDamagedListIsPutAsideBeforeAnythingIsWritten() {
        val disk = Disk(); disk.from201(); disk.signedIn("alba")
        disk.open().isAllThere()
        val root = File(disk.downloads, "accounts/${WatchDownloadAuthority.namespace("alba")}")
        val list = File(root, "owners.json")
        fun asides() = root.list().orEmpty().filter { it.startsWith("owners.json.damaged") }.sorted()
        for ((time, broken) in listOf("", "[{\"uri\":", "null").withIndex()) {
            list.writeText(broken)
            val store = disk.open()
            assertTrue("said", store.lostLists() && store.owners.value.isEmpty())
            assertEquals("nothing is moved by only looking", broken, list.readText())
            val files = store.forAccount(store.authority.capture()!!)
            files.keep(run, "Corsa"); files.setTracks(run, songs.take(6), whole = true)
            assertEquals(minOf(time + 1, 2), asides().size)
            assertEquals("the first stays", "", File(root, asides().first()).readText())
            assertEquals("no song has gone", songs.map(::song).sorted(), disk.kept())
            assertTrue("and they are found again", disk.open().isComplete(run))
        }
    }

    /** What nobody wants any more is thrown away, but after a list was damaged nobody knows what was wanted. */
    @Test fun withADamagedListNoOlderSongIsThrownAway() {
        val disk = Disk(); disk.assignedByTheBeta()
        disk.betaStore().let { it.forAccount(it.authority.capture()!!).drop(run) } // songs 0..3 are only there
        File(disk.own, "owners.json").writeText("[{")
        val store = disk.open()
        val files = store.forAccount(store.authority.capture()!!)
        files.keep(home, "Casa"); files.setTracks(home, songs.drop(4), whole = true)
        store.dropLegacyDuplicates()
        assertEquals(songs.map(::song).toSet(), disk.kept().toSet())
    }

    /** The disk did not answer: the list may be whole, so nothing takes its place, and it is there when the disk is. */
    @Test fun aListTheDiskDidNotGiveIsNotWrittenOver() {
        val disk = Disk(); disk.from201(); disk.signedIn("alba")
        disk.open().isAllThere()
        val list = File(disk.downloads, "accounts/${WatchDownloadAuthority.namespace("alba")}/owners.json")
        val before = list.readBytes()
        WatchDownloadFiles.readLists = { throw java.io.IOException("the disk does not answer") }
        val store = disk.open()
        val files = store.forAccount(store.authority.capture()!!)
        assertThrows(java.io.IOException::class.java) { files.keep("spotify:playlist:nuova", "Nuova") }
        assertTrue("and it is said", store.saveFailed.value)
        assertFalse("not as a damaged one", store.lostLists())
        WatchDownloadFiles.readLists = { it.readText() }
        assertArrayEquals(before, list.readBytes())
        store.forAccount(store.authority.capture()!!)
        store.isAllThere("the same process, once the disk is back")
    }

    @Test fun listsThatCannotBeReadAreSaidAndTheirSongsAreFoundAgain() {
        for (broken in listOf("", "[{\"uri\":", "null")) {
            val disk = Disk(); disk.from201(); disk.signedIn("alba")
            File(disk.downloads, "owners.json").writeText(broken)
            val store = disk.open()
            assertFalse("nothing to ask that would fail", store.hasLegacy())
            assertTrue(store.lostLists())
            assertEquals(songs.map(::song).sorted(), disk.kept())
            // What the words on the screen say to do.
            val files = store.forAccount(store.authority.capture()!!)
            files.keep(run, "Corsa"); files.setTracks(run, songs.take(6), whole = true)
            assertTrue(store.isComplete(run))
            assertTrue(store.pending().isEmpty())
            assertTrue(disk.open().isComplete(run))
        }
        val whole = Disk(); whole.from201(); whole.signedIn("alba")
        assertFalse(whole.open().lostLists())
    }

    @Test fun halfASongGoesAlongAndIsTakenUpAgain() {
        for (merging in listOf(false, true)) for (alreadyFetching in listOf(false, true)) {
            if (alreadyFetching && !merging) continue
            val disk = Disk(); val old = disk.from201(); disk.signedIn("alba")
            val half = "spotify:track:" + "0".repeat(20) + "77"
            old.partFile(half)!!.apply { parentFile!!.mkdirs(); writeText("meta brano") }
            old.partIdentityFile(half)!!.writeText("vecchio")
            if (merging) File(disk.own, "audio/00/altro.part").apply { parentFile!!.mkdirs(); writeText("a") }
            val hex = vecchia.v201.SpotifyIds.trackHex(half)!!
            // Begun again by the account, in another file: the two are never mixed.
            if (alreadyFetching) File(disk.own, "audio/${hex.take(2)}/${hex.drop(2)}.part").apply { parentFile!!.mkdirs(); writeText("nuovo") }
            val store = disk.open()
            val files = store.forAccount(store.authority.capture()!!)
            assertEquals(if (alreadyFetching) "nuovo" else "meta brano", files.partFile(half)!!.readText())
            assertEquals(!alreadyFetching, files.partIdentityFile(half)!!.isFile)
            assertTrue("$merging: ${disk.oldSongs()}", disk.oldSongs().isEmpty())
            store.isAllThere()
        }
    }

    /** Something would not move, and meanwhile a list was let go: the next try does not bring it back. */
    @Test fun aListLetGoBeforeTheMoveIsFinishedDoesNotComeBack() {
        val disk = Disk(); disk.from201(); disk.signedIn("alba")
        val blocker = File(disk.own, "audio").apply { parentFile!!.mkdirs(); writeText("non una cartella") }
        val store = disk.open()
        assertTrue("not finished", store.hasLegacy())
        store.forAccount(store.authority.capture()!!).drop(run)
        assertTrue(blocker.delete())
        val again = disk.open()
        assertFalse(again.hasLegacy())
        assertEquals(listOf("Casa"), again.owners.value.map { it.title })
        assertTrue(again.isComplete(home))
    }

    /** Starts, switch-offs, other accounts, lists let go, in any order: no song is ever lost or given away. */
    @Test fun inAnyOrderNoMusicIsLost() {
        repeat(150) { seed ->
            val random = Random(seed)
            val disk = Disk()
            val beta = random.nextBoolean()
            if (beta) disk.assignedByTheBeta() else { disk.from201(); disk.signedIn("alba") }
            if (beta && random.nextBoolean()) File(disk.downloads, "legacy-claimed").delete()
            // The first start of this version is alba's: from there it is hers, whoever comes after.
            runCatching { disk.open(random.nextInt(1, 6)) }.onFailure { if (it !is Off) throw it }
            repeat(6) {
                val who = if (random.nextInt(3) == 0) "bruno" else "alba"
                disk.receipt.delete(); disk.signedIn(who)
                runCatching {
                    val store = disk.open(random.nextInt(0, 25))
                    if (who == "bruno") {
                        assertTrue("seed $seed", store.owners.value.none { it.uri == run || it.uri == home })
                        assertFalse("seed $seed", store.hasLegacy())
                    } else store.isAllThere("seed $seed")
                    if (random.nextBoolean()) store.dropLegacyDuplicates()
                }.onFailure { if (it !is Off) throw it }
                assertEquals("seed $seed", songs.map(::song).toSet(), disk.kept().toSet())
            }
            disk.receipt.delete(); disk.signedIn("alba")
            val store = disk.open()
            store.isAllThere("seed $seed")
            store.dropLegacyDuplicates()
            store.isAllThere("seed $seed")
            assertEquals("seed $seed", songs.map(::song).sorted(), disk.kept())
        }
    }
}
