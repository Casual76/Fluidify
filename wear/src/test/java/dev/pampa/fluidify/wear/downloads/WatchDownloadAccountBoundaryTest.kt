package dev.pampa.fluidify.wear.downloads

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import dev.pampa.fluidify.wear.link.PhoneAccountSession
import dev.pampa.fluidify.wear.protocol.*
import dev.pampa.fluidify.wear.protocol.logic.TransferPreference
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Prepared only. Production plan/status/storage/dispatch entrances; all identity, transport and audio are synthetic. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class WatchDownloadAccountBoundaryTest {
    private val track = "spotify:track:5sWHDYs0csV6RS48xBl0tH"
    private val owner = "spotify:playlist:p"
    private class Fixture(scope: CoroutineScope) {
        private val base = ApplicationProvider.getApplicationContext<Context>()
        val dir = Files.createTempDirectory(base.cacheDir.toPath(), "download-boundary-").toFile()
        private val unique = UUID.randomUUID().toString()
        val context = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir() = File(dir, "files").apply { mkdirs() }
            override fun getCacheDir() = File(dir, "cache").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(dir, "private").apply { mkdirs() }
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences("$unique-$name", mode)
        }
        val credential = File(context.filesDir, "librespot/reusable/credentials.json")
        val receipt = File(context.noBackupFilesDir, "receipt.json")
        val authority = WatchDownloadAuthority(receipt, credential)
        val sessions = PhoneAccountSession(context.getSharedPreferences("phone", 0))
        val queued = mutableListOf<Pair<String, String?>>()
        val sent = mutableListOf<WatchDownloadsStatus>()
        val downloads = WatchDownloads(context, authority, sessions, scope,
            enqueue = { namespace, session -> queued += namespace to session }, publishTransport = { sent += it })
        private var at = 0L
        fun phone(canonical: String, session: String): PhoneAccountSession.Scope {
            sessions.accept(AccountState(true, canonical, ++at, session, WatchDownloadAuthority.namespace(canonical)))
            downloads.onPhoneAccount(explicit = true)
            return sessions.capture()!!
        }
        fun native(canonical: String): WatchDownloadAuthority.Access {
            credential.parentFile!!.mkdirs()
            credential.writeText("""{"auth_type":1,"username":"$canonical","auth_data":"AQID"}""")
            assertTrue(authority.confirm(canonical, authority.startTicket()))
            return authority.capture()!!
        }
        fun files() = downloads.store.forAccount(authority.capture()!!)
    }
    @org.junit.After fun theDiskAnswers() { WatchDownloadFiles.readLists = { it.readText() } }
    private fun sidecar() = """{"uri":"$track","format":"OGG_VORBIS_160","name":"Synthetic song","artists":[]}"""
    private fun arrive(files: WatchDownloadFiles) {
        files.partFile(track)!!.apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) }
        assertTrue(files.adopt(track, sidecar()))
    }

    @Test fun phonePlanIsNotALocalWatchIdentityAndLegacyOrStalePlansAreDenied() = runTest {
        val f = Fixture(backgroundScope)
        val phone = f.phone("synthetic-A", "a-1")
        assertFalse(f.downloads.onRequest(DownloadRequest(owner, "legacy")))
        assertFalse("the session before, of the same account",
            f.downloads.onRequest(DownloadRequest(owner, "A", accountSession = "a-0", accountNamespace = phone.namespace)))
        assertTrue(f.downloads.onRequest(DownloadRequest(owner, "A", accountSession = phone.session, accountNamespace = phone.namespace)))
        assertNull(f.authority.capture())
        assertTrue(f.downloads.store.owners.value.isEmpty())
        assertEquals(phone.namespace, f.queued.single().first)
        val access = f.native("synthetic-A")
        assertEquals("A", f.downloads.store.owners.value.single().title)
        f.phone("synthetic-B", "b-1")
        assertTrue(f.downloads.store.owners.value.isEmpty())
        assertFalse(f.downloads.onRequest(DownloadRequest(owner, "late A", accountSession = phone.session, accountNamespace = phone.namespace)))
        assertFalse(f.authority.isCurrent(access))
    }

    /** The disk does not give the lists: a removal said to be done would come back with them, and the phone would not ask again. */
    @Test fun aRemovalIsNotConfirmedWhileTheListsCannotBeRead() = runTest {
        val f = Fixture(backgroundScope)
        val phone = f.phone("synthetic-A", "a-1")
        fun asks(keep: Boolean, id: String) = f.downloads.onRequest(DownloadRequest(owner, "A", keep = keep, requestId = id,
            accountSession = phone.session, accountNamespace = phone.namespace))
        assertTrue(asks(keep = true, id = "keep"))
        f.native("synthetic-A")
        val list = File(f.context.filesDir, "downloads/accounts/${phone.namespace}/owners.json")
        val before = list.readBytes()
        WatchDownloadFiles.readLists = { throw java.io.IOException("the disk does not answer") }
        assertFalse("not done", asks(keep = false, id = "drop"))
        WatchDownloadFiles.readLists = { it.readText() }
        assertArrayEquals(before, list.readBytes())
        assertTrue("the same request, asked again", asks(keep = false, id = "drop"))
        assertTrue(f.downloads.store.owners.value.isEmpty())
        assertFalse(owner in list.readText())
    }

    @Test fun aToBToARetainsFilesAndDatesAndOfflineRestartNeedsNoPhoneCorrelation() = runTest {
        val f = Fixture(backgroundScope)
        f.phone("synthetic-A", "a-1")
        val a = f.native("synthetic-A")
        f.downloads.keep(a, owner, "A")
        val old = f.files()
        old.setTracks(owner, listOf(track), whole = true)
        arrive(old)
        val bytes = old.audioFile(track)!!.readBytes()
        val date = old.owners.value.single().addedAtEpochMs
        f.phone("synthetic-B", "b-1")
        val b = f.native("synthetic-B")
        assertTrue(f.downloads.store.offlineTracks(owner).isEmpty())
        f.downloads.keep(b, owner, "B")
        f.files().setTracks(owner, listOf(track), whole = true)
        assertFalse(f.files().has(track))
        try { old.setTracks(owner, emptyList(), whole = true); fail("Stale response admitted") } catch (_: CancellationException) { }
        f.phone("synthetic-A", "a-2")
        f.native("synthetic-A")
        assertEquals("A", f.downloads.store.owners.value.single().title)
        assertEquals(date, f.downloads.store.owners.value.single().addedAtEpochMs)
        assertArrayEquals(bytes, f.files().audioFile(track)!!.readBytes())
        f.sessions.clear() // Losing phone correlation does not invent or revoke local watch identity.
        val restarted = WatchDownloadAuthority(f.receipt, f.credential)
        val offline = WatchDownloadStore(f.context, restarted)
        assertEquals("Synthetic song", offline.offlineTracks(owner).single().name)
        assertEquals(a.namespace, restarted.capture()!!.namespace)
        assertTrue(File(f.context.filesDir, "downloads/accounts/${b.namespace}/owners.json").isFile)
    }

    /** The older folder goes to the account signed in on the watch, moved whole, and to no other after it. */
    @Test fun legacyMovesToTheOnlyAccountAndIsNeverReassigned() = runTest {
        val f = Fixture(backgroundScope)
        val legacy = File(f.context.filesDir, "downloads").apply { mkdirs() }
        File(legacy, "owners.json").writeText(WearCodec.json.encodeToString(ListSerializer(KeptOwner.serializer()),
            listOf(KeptOwner(owner, "Unknown", tracks = listOf(track), addedAtEpochMs = 42))))
        val hex = SpotifyIds.trackHex(track)!!
        val legacyAudio = File(legacy, "audio/${hex.take(2)}/${hex.drop(2)}").apply {
            parentFile!!.mkdirs(); writeBytes(byteArrayOf(8, 9))
        }
        File(legacy, "meta/${hex.take(2)}/${hex.drop(2)}.json").apply { parentFile!!.mkdirs(); writeText(sidecar()) }
        val bytes = legacyAudio.readBytes()
        f.phone("synthetic-A", "a-1")
        assertTrue("a phone's account is not the watch's", f.downloads.store.owners.value.isEmpty())
        assertTrue(legacyAudio.isFile)
        f.native("synthetic-A")
        assertFalse(f.downloads.store.hasLegacy())
        assertEquals(42L, f.downloads.store.owners.value.single().addedAtEpochMs)
        assertFalse("moved, not copied", legacyAudio.exists())
        assertTrue(f.files().has(track))
        assertArrayEquals(bytes, f.files().audioFile(track)!!.readBytes())
        f.phone("synthetic-B", "b-1")
        val b = f.native("synthetic-B")
        assertTrue(f.downloads.store.owners.value.isEmpty())
        assertFalse(f.downloads.store.hasLegacy())
        try { f.downloads.store.claimLegacy(b); fail("Legacy reassigned") } catch (_: IllegalStateException) { }
    }

    /** 2.0.1 wrote one number for the whole watch, under this very name; it came back as 160 after the update. */
    @Test fun theQualityChosenIn201IsKeptUntilTheAccountChoosesItsOwn() = runTest {
        val f = Fixture(backgroundScope)
        val prefs = f.context.getSharedPreferences("watch_downloads", 0)
        val phone = f.phone("synthetic-A", "a-1")
        f.native("synthetic-A")
        assertEquals("nothing was ever chosen", 160, f.downloads.qualityKbps)
        for (chosen in WatchDownloads.QUALITY_STEPS) {
            prefs.edit().putInt("quality_kbps", chosen).commit()
            assertEquals(chosen, f.downloads.qualityKbps)
            f.downloads.changed(schedule = false)
            assertEquals("what the screen and the phone are told", chosen, f.downloads.status.value.qualityKbps)
        }
        prefs.edit().putInt("quality_kbps", 7).commit()
        assertEquals("not a quality there is", 160, f.downloads.qualityKbps)
        prefs.edit().putInt("quality_kbps", 320).commit()
        // Chosen now, on the watch and then on the phone: 160 included, which is also the default.
        f.downloads.qualityKbps = 160
        assertEquals(160, f.downloads.qualityKbps)
        assertTrue(f.downloads.onRequest(DownloadRequest(qualityKbps = 96, accountSession = phone.session, accountNamespace = phone.namespace)))
        assertEquals(96, f.downloads.qualityKbps)
    }

    @Test fun theWayToDownloadChosenIn201IsKeptUntilTheAccountChoosesItsOwn() = runTest {
        val f = Fixture(backgroundScope)
        val prefs = f.context.getSharedPreferences("watch_downloads", 0)
        val phone = f.phone("synthetic-A", "a-1")
        f.native("synthetic-A")
        assertEquals("nothing was ever chosen", TransferPreference.BLUETOOTH_FIRST, f.downloads.preference)
        prefs.edit().putString("preference", vecchia.v201.TransferPreference.WIFI_FIRST.name).commit()
        assertEquals(TransferPreference.WIFI_FIRST, f.downloads.preference)
        f.downloads.changed(schedule = false)
        assertEquals("what the phone is told", TransferPreference.WIFI_FIRST, f.downloads.status.value.preference)
        // Chosen now, on the watch and then on the phone: the default is a choice too.
        f.downloads.preference = TransferPreference.BLUETOOTH_FIRST
        assertEquals(TransferPreference.BLUETOOTH_FIRST, f.downloads.preference)
        assertTrue(f.downloads.onRequest(DownloadRequest(preference = TransferPreference.WIFI_FIRST,
            accountSession = phone.session, accountNamespace = phone.namespace)))
        assertEquals(TransferPreference.WIFI_FIRST, f.downloads.preference)
        prefs.edit().clear().putString("preference", "CARRIER_PIGEON").commit()
        assertEquals("not a way there is", TransferPreference.BLUETOOTH_FIRST, f.downloads.preference)
    }

    @Test fun revokedReceiptAndLateNativeVerificationCannotRestoreFromKeptCredential() = runTest {
        val f = Fixture(backgroundScope)
        f.phone("synthetic-A", "a-1")
        f.native("synthetic-A")
        val ticket = f.authority.startTicket()
        f.authority.revoke()
        assertFalse(f.authority.confirm("synthetic-A", ticket))
        assertNull(WatchDownloadAuthority(f.receipt, f.credential).capture())
        f.receipt.writeText("corrupted")
        assertNull(WatchDownloadAuthority(f.receipt, f.credential).capture())
    }

    @Test fun nativeDispatchDeniesLocalOnlyOrWrongNativeAccountAndChecksRealReturn() = runTest {
        val f = Fixture(backgroundScope)
        f.phone("synthetic-A", "a-1")
        val a = f.native("synthetic-A")
        var ready = false
        var canonical = "synthetic-A"
        var calls = 0
        var root = ""
        val dispatch = WatchDownloadDispatch(f.authority, { ready }, { canonical }, { root = it }, f.context.filesDir)
        try { dispatch.run(a) { calls++ }; fail("Offline dispatch") } catch (_: IllegalStateException) { }
        ready = true; canonical = "synthetic-B"
        try { dispatch.run(a) { calls++ }; fail("Wrong native account") } catch (_: IllegalStateException) { }
        assertEquals(0, calls)
        canonical = "synthetic-A"
        try { dispatch.run(a) { calls++; f.authority.revoke() }; fail("Revoked return published") } catch (_: CancellationException) { }
        assertEquals(1, calls)
        assertTrue(root.replace('\\', '/').endsWith("downloads/accounts/${a.namespace}"))
    }

    @Test fun finalFileIngressRefusesLatePhoneHeaderAndRevokedLocalHandle() = runTest {
        val f = Fixture(backgroundScope)
        val phone = f.phone("synthetic-A", "a-1")
        val a = f.native("synthetic-A")
        val files = f.files()
        files.partFile(track)!!.apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) }
        val commit = WatchPhoneFileCommit(f.sessions, phone, f.authority, a, files)
        assertFalse(commit.adopt(track, FileHeader(true, sidecar(), 3, accountSession = "wrong")))
        f.phone("synthetic-B", "b-1")
        assertFalse(commit.adopt(track, FileHeader(true, sidecar(), 3, accountSession = "a-1")))
        f.phone("synthetic-A", "a-2")
        f.native("synthetic-A")
        assertFalse(files.root.resolve("meta").exists())
    }

    @Test fun aLatePhoneFileCannotBeFiledAfterTheLastListLetItGo() = runTest {
        val f = Fixture(backgroundScope)
        val phone = f.phone("synthetic-A", "a-1")
        val access = f.native("synthetic-A")
        val files = f.files()
        val commit = WatchPhoneFileCommit(f.sessions, phone, f.authority, access, files)
        val header = FileHeader(true, sidecar(), 3, accountSession = phone.session)
        f.downloads.keep(access, owner, "A")
        files.setTracks(owner, listOf(track), whole = true)
        assertTrue(f.downloads.onRequest(DownloadRequest(owner, keep = false,
            accountSession = phone.session, accountNamespace = phone.namespace)))
        f.downloads.drop(access, owner) // the same removal from the wrist
        files.partFile(track)!!.apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) }
        assertFalse(commit.adopt(track, header))
        assertFalse(files.has(track))
        assertFalse(files.partFile(track)!!.exists())
    }

    @Test fun simultaneousPhoneAndWristRemovalsLeaveTheSharedSongUntilTheLastOwnerGoes() = runTest {
        val f = Fixture(backgroundScope)
        val phone = f.phone("synthetic-A", "a-1")
        val a = f.native("synthetic-A")
        val files = f.files()
        val album = "spotify:album:b"
        for (list in listOf(owner, album)) {
            files.keep(list, list)
            files.setTracks(list, listOf(track), whole = true)
        }
        arrive(files)
        val start = CompletableDeferred<Unit>()
        val wrist = async(Dispatchers.IO) { start.await(); f.downloads.drop(a, owner) }
        val handset = async(Dispatchers.IO) {
            start.await()
            f.downloads.onRequest(DownloadRequest(owner, keep = false,
                accountSession = phone.session, accountNamespace = phone.namespace))
        }
        start.complete(Unit)
        wrist.await()
        assertTrue(handset.await())
        assertEquals(album, files.owners.value.single().uri)
        assertTrue(files.isComplete(album))
        f.downloads.drop(a, album)
        assertFalse(files.has(track))
    }

    @Test fun droppingDuringTheFirstTrackStopsItCleansALateWriteAndSkipsTheRest() = runTest {
        val f = Fixture(backgroundScope)
        val phone = f.phone("synthetic-A", "a-1")
        val a = f.native("synthetic-A")
        val files = f.files()
        val next = "spotify:track:0000000000000000000001"
        f.downloads.keep(a, owner, "A")
        files.setTracks(owner, listOf(track, next), whole = true)
        val stopped = CompletableDeferred<Unit>()
        val started = mutableListOf<String>()
        for (uri in files.pending()) {
            files.transferWhileWanted(uri, f.authority, a, { stopped.complete(Unit) }) {
                started += uri
                assertTrue(f.downloads.onRequest(DownloadRequest(owner, keep = false,
                    accountSession = phone.session, accountNamespace = phone.namespace)))
                stopped.await()
                // Native returns after the edit, having already committed the file.
                files.audioFile(uri)!!.apply { parentFile!!.mkdirs(); writeText("late") }
                files.metaFile(uri)!!.apply { parentFile!!.mkdirs(); writeText(sidecar()) }
            }
        }
        assertEquals(listOf(track), started)
        assertFalse(files.audioFile(track)!!.exists())
        assertFalse(files.metaFile(track)!!.exists())
    }

    @Test fun aSharedTransferContinuesAndAnOldReadingCannotFillANewKeep() = runTest {
        val f = Fixture(backgroundScope)
        val a = f.native("synthetic-A")
        val files = f.files()
        val album = "spotify:album:b"
        for (list in listOf(owner, album)) {
            f.downloads.keep(a, list, list)
            files.setTracks(list, listOf(track), whole = true)
        }
        val old = files.owners.value.first()
        var stopped = false
        files.transferWhileWanted(track, f.authority, a, { stopped = true }) {
            f.downloads.drop(a, owner)
            f.downloads.keep(a, owner, owner)
            files.follow(old, CompleteTrackList.Read("Old", listOf(track), whole = true))
            kotlinx.coroutines.delay(100)
            arrive(files)
        }
        assertFalse(stopped)
        assertTrue(files.isComplete(album))
        assertTrue(files.owners.value.single { it.uri == owner }.tracks.isEmpty())
    }

    @Test fun revokingTheWriterStopsItWithoutTouchingEitherAccountsFiles() = runTest {
        val f = Fixture(backgroundScope)
        val a = f.native("synthetic-A")
        val files = f.files()
        f.downloads.keep(a, owner, "A")
        files.setTracks(owner, listOf(track), whole = true)
        val part = files.partFile(track)!!.apply { parentFile!!.mkdirs(); writeText("A") }
        val stopped = CompletableDeferred<Unit>()
        files.transferWhileWanted(track, f.authority, a, { stopped.complete(Unit) }) {
            val b = f.native("synthetic-B")
            f.downloads.keep(b, owner, "B")
            f.files().setTracks(owner, listOf(track), whole = true)
            arrive(f.files())
            stopped.await()
        }
        assertEquals("A", part.readText())
        assertTrue(f.files().has(track))
    }

    @Test fun aFailedRemovalKeepsItsBytesAndIsRetriedEvenWithNoListsAfterRestart() = runTest {
        val f = Fixture(backgroundScope)
        f.phone("synthetic-A", "a-1")
        val a = f.native("synthetic-A")
        val files = f.files()
        val next = "spotify:track:0000000000000000000001"
        f.downloads.keep(a, owner, "A")
        files.setTracks(owner, listOf(track, next), whole = true)
        arrive(files)
        val audio = files.audioFile(track)!!
        val other = files.audioFile(next)!!.apply { parentFile!!.mkdirs(); writeText("other") }
        files.removeFile = { if (it == audio) throw java.io.IOException("busy") else it.delete() }
        f.downloads.drop(a, owner)
        assertTrue(f.downloads.store.cleanupFailed.value)
        assertFalse(other.exists())
        assertTrue(files.has(track))
        assertEquals(files.bytesUsed(), f.downloads.status.value.bytesUsed)
        f.downloads.publish(final = true)
        assertEquals(files.bytesUsed(), f.sent.last().bytesUsed)
        val authority = WatchDownloadAuthority(f.receipt, f.credential)
        val restarted = WatchDownloadStore(f.context, authority)
        assertTrue(restarted.owners.value.isEmpty())
        assertTrue("looking is not cleaning", restarted.has(track))
        restarted.removeOrphans(authority.capture()!!)
        assertFalse(audio.exists())
        assertFalse(files.metaFile(track)!!.exists())
        assertFalse(restarted.cleanupFailed.value)
    }

    @Test fun aNewKeepBeforeTheRetryCanStillUseTheSong() = runTest {
        val f = Fixture(backgroundScope)
        val a = f.native("synthetic-A")
        val files = f.files()
        files.keep(owner, "A")
        files.setTracks(owner, listOf(track), whole = true)
        arrive(files)
        files.removeFile = { false }
        files.drop(owner)
        files.removeFile = File::delete
        files.keep(owner, "A again")
        f.downloads.store.removeOrphans(a)
        assertTrue("the new list has not been read", files.has(track))
        files.setTracks(owner, listOf(track), whole = true)
        f.downloads.store.removeOrphans(a)
        assertTrue(files.isComplete(owner))
        assertFalse(f.downloads.store.cleanupFailed.value)
    }

    @Test fun aDifferentPartialCollectionCanClaimASongBeforeTheRetry() = runTest {
        val f = Fixture(backgroundScope)
        val a = f.native("synthetic-A")
        val files = f.files()
        files.keep(owner, "A")
        files.setTracks(owner, listOf(track), whole = true)
        arrive(files)
        files.removeFile = { false }
        files.drop(owner)
        assertTrue(f.downloads.store.cleanupFailed.value)
        val album = "spotify:album:other"
        files.keep(album, "Other")
        files.setTracks(album, listOf(track), whole = false)
        files.removeFile = File::delete
        f.downloads.store.removeOrphans(a)
        assertTrue(files.isComplete(album))
        assertFalse("nothing is owed any more", f.downloads.store.cleanupFailed.value)
    }

    @Test fun aDeletionFailureDoesNotHoldUpTheNextDownloadOrNeedWholeListsToRetry() = runTest {
        val f = Fixture(backgroundScope)
        val a = f.native("synthetic-A")
        val files = f.files()
        val next = "spotify:track:0000000000000000000001"
        val album = "spotify:album:next"
        files.keep(owner, "A")
        files.setTracks(owner, listOf(track), whole = true)
        arrive(files)
        val stuck = files.audioFile(track)!!
        files.removeFile = { it != stuck && it.delete() }
        f.downloads.drop(a, owner)
        assertTrue(f.downloads.store.cleanupFailed.value)
        val success = androidx.work.ListenableWorker.Result.success()
        assertEquals(success, f.downloads.finishPass(a, files.pending()))
        val queued = f.queued.size
        f.downloads.keep(a, album, "Next")
        assertEquals(queued + 1, f.queued.size)
        files.setTracks(album, listOf(next), whole = false)
        f.downloads.store.removeOrphans(a)
        assertTrue(stuck.exists())
        assertEquals(listOf(next), files.pending())
        files.transferWhileWanted(next, f.authority, a, null) {
            files.partFile(next)!!.apply { parentFile!!.mkdirs(); writeText("next") }
            assertTrue(files.adopt(next, """{"uri":"$next"}"""))
        }
        assertTrue(files.isComplete(album))
        assertEquals(success, f.downloads.finishPass(a, files.pending()))
        assertTrue(f.downloads.store.cleanupFailed.value)
        files.removeFile = File::delete
        WatchDownloadFiles.readLists = { throw java.io.IOException("no answer") }
        f.downloads.syncOnCharger()
        assertTrue("unread", stuck.exists())
        WatchDownloadFiles.readLists = { it.readText() }
        f.downloads.syncOnCharger()
        assertFalse("explicit retry despite partial album", stuck.exists())
        assertFalse(f.downloads.store.cleanupFailed.value)
        assertTrue(files.isComplete(album))
    }

    @Test fun lostPowerAfterThePlanCommitLeavesOnlyRecognisableUnwantedFilesToRemove() = runTest {
        val f = Fixture(backgroundScope)
        val a = f.native("synthetic-A")
        val files = f.files()
        val album = "spotify:album:other"
        val other = "spotify:track:0000000000000000000001"
        files.keep(owner, "A")
        files.setTracks(owner, listOf(track, other), whole = true)
        files.keep(album, "B")
        files.setTracks(album, listOf(other), whole = false)
        arrive(files)
        val audio = files.audioFile(track)!!
        val tmp = File(files.metaFile(track)!!.path + ".tmp").apply { writeText("{") }
        val part = files.partFile(track)!!.apply { writeText("partial") }
        val id = files.partIdentityFile(track)!!.apply { writeText("id") }
        val unknown = File(audio.path + ".other").apply { writeText("unrelated") }
        val kept = files.partFile(other)!!.apply { parentFile!!.mkdirs(); writeText("kept") }
        class Off : Error()
        files.removeFile = { throw Off() }
        assertThrows(Off::class.java) { files.drop(owner) }
        val restarted = WatchDownloadStore(f.context, f.authority)
        assertEquals(album, restarted.owners.value.single().uri)
        assertTrue(restarted.has(track))
        restarted.removeOrphans(a)
        for (file in listOf(audio, files.metaFile(track)!!, tmp, part, id)) assertFalse(file.name, file.exists())
        assertTrue(unknown.exists())
        assertTrue(kept.exists())
    }

    @Test fun aPartialPhoneReadingIsStillPartialAfterRestart() = runTest {
        val f = Fixture(backgroundScope)
        f.native("synthetic-A")
        val files = f.files()
        val other = "spotify:track:0000000000000000000001"
        val part = files.partFile(track)!!.apply { parentFile!!.mkdirs(); writeText("partial") }
        files.keep(owner, "A")
        files.setTracks(owner, listOf(other), whole = false)
        val restarted = WatchDownloadStore(f.context, WatchDownloadAuthority(f.receipt, f.credential))
        val access = restarted.authority.capture()!!
        restarted.removeOrphans(access)
        assertTrue(part.isFile)
        restarted.forAccount(access).setTracks(owner, listOf(other), whole = true)
        restarted.removeOrphans(access)
        assertFalse(part.exists())
    }

    @Test fun anAbsentUnreadableDamagedOrUnconfirmedListNeverAuthorisesASweep() = runTest {
        val f = Fixture(backgroundScope)
        val a = f.native("synthetic-A")
        val files = f.files()
        val list = File(files.root, "owners.json")
        val part = files.partFile(track)!!.apply { parentFile!!.mkdirs(); writeText("partial") }
        fun stays() {
            f.downloads.store.removeOrphans(a)
            assertEquals("partial", part.readText())
        }
        stays()
        list.writeText("[]")
        WatchDownloadFiles.readLists = { throw java.io.IOException("no answer") }
        stays()
        WatchDownloadFiles.readLists = { it.readText() }
        list.writeText("[{")
        stays()
        list.writeText("[]")
        val aside = File(files.root, "owners.json.damaged-2").apply { writeText("[{") }
        stays()
        assertTrue(aside.delete())
        f.native("synthetic-B")
        assertThrows(CancellationException::class.java) { f.downloads.store.removeOrphans(a) }
        f.downloads.store.removeOrphans(f.authority.capture()!!)
        assertEquals("partial", part.readText())
    }

    @Test fun publishedInventoryUsesOnlyMatchingLocalIdentityAndCurrentPhoneSession() = runTest {
        val f = Fixture(backgroundScope)
        f.phone("synthetic-A", "a-1")
        val a = f.native("synthetic-A")
        f.downloads.keep(a, owner, "A")
        f.downloads.publish(final = true)
        assertEquals("A", f.sent.last().owners.single().title)
        assertEquals("a-1", f.sent.last().accountSession)
        f.phone("synthetic-B", "b-1")
        f.sent.clear()
        f.downloads.publish(final = true)
        assertTrue(f.sent.isEmpty())
        f.native("synthetic-B")
        f.downloads.publish(final = true)
        assertTrue(f.sent.last().owners.isEmpty())
        assertEquals("b-1", f.sent.last().accountSession)
        assertEquals(WatchDownloadAuthority.namespace("synthetic-B"), f.sent.last().accountNamespace)
    }

    @Test fun duplicatePlanIdCannotReapplyAnOlderKeepAfterANewerDrop() = runTest {
        val f = Fixture(backgroundScope)
        val phone = f.phone("synthetic-A", "a-1")
        f.native("synthetic-A")
        val keep = DownloadRequest(owner, "A", accountSession = phone.session, accountNamespace = phone.namespace, requestId = "keep")
        val drop = keep.copy(keep = false, requestId = "drop")
        assertTrue(f.downloads.onRequest(keep))
        assertTrue(f.downloads.onRequest(drop))
        assertTrue(f.downloads.onRequest(keep))
        assertTrue(f.downloads.store.owners.value.isEmpty())
    }

    @Test fun failedManifestCommitIsNotAcknowledgedOrPublishedAsKept() = runTest {
        val f = Fixture(backgroundScope)
        val phone = f.phone("synthetic-A", "a-1")
        f.native("synthetic-A")
        File(f.files().root, "owners.json").apply {
            assertTrue(mkdirs())
            resolve("synthetic-blocker").writeText("occupied")
        } // A nonempty directory cannot be replaced by a manifest on the host filesystem.
        assertFalse(f.downloads.onRequest(DownloadRequest(owner, "A", accountSession = phone.session,
            accountNamespace = phone.namespace, requestId = "failed")))
        assertTrue(f.downloads.store.owners.value.isEmpty())
        assertEquals(WatchDownloads.PAUSED_STORAGE, f.downloads.status.value.paused)
    }

    @Test fun interruptedLegacyMoveReservesItsOwnerAndCanResumeOnlyThere() = runTest {
        val f = Fixture(backgroundScope)
        val legacy = File(f.context.filesDir, "downloads").apply { mkdirs() }
        File(legacy, "owners.json").writeText(WearCodec.json.encodeToString(ListSerializer(KeptOwner.serializer()), listOf(KeptOwner(owner, "Legacy"))))
        val song = File(legacy, "audio/ab/track").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(5)) }
        val blocker = File(legacy, "accounts/${WatchDownloadAuthority.namespace("synthetic-A")}/audio")
            .apply { parentFile!!.mkdirs(); writeText("synthetic-conflict") }
        f.phone("synthetic-A", "a-1")
        f.native("synthetic-A")
        assertArrayEquals("what would not move is still there", byteArrayOf(5), song.readBytes())
        assertEquals("Legacy", f.downloads.store.owners.value.single().title)
        assertTrue(f.downloads.store.hasLegacy())
        f.phone("synthetic-B", "b-1")
        val b = f.native("synthetic-B")
        assertFalse(f.downloads.store.hasLegacy())
        try { f.downloads.store.claimLegacy(b); fail("Interrupted claim reassigned") } catch (_: IllegalStateException) { }
        f.phone("synthetic-A", "a-2")
        val again = f.native("synthetic-A")
        assertTrue(blocker.delete())
        f.downloads.claimLegacy(again)
        assertFalse(f.downloads.store.hasLegacy())
        assertArrayEquals(byteArrayOf(5), File(f.files().root, "audio/ab/track").readBytes())
    }
}

private typealias WatchDownloadsStatus = dev.pampa.fluidify.wear.protocol.WatchDownloads
