package dev.pampa.fluidify.wear.link

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.downloads.WatchDownloadAuthority
import dev.pampa.fluidify.wear.library.PhoneLibrary
import dev.pampa.fluidify.wear.playback.PhoneRemote
import dev.pampa.fluidify.wear.protocol.*
import dev.pampa.fluidify.wear.ui.common.ErrorMessages
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** This watch app with a phone of 2.0.1, of the beta and of now, each speaking its own real protocol. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class OrologioNuovoTelefonoVecchioTest {
    private val everyCommand = listOf(Command.Play, Command.Pause, Command.Next, Command.SetLiked("spotify:track:x", true),
        Command.PlayContext("spotify:playlist:x"), Command.AddToQueue("spotify:track:x"), Command.Transfer("casa"),
        Command.AddToPlaylist("spotify:playlist:x", "spotify:track:x"), Command.SetPinned("spotify:playlist:x", true))

    /** A watch over the same disk each time it is started. */
    private class Watch(private val scope: CoroutineScope, val phone: FakePhone) {
        private val base = ApplicationProvider.getApplicationContext<Context>()
        private val suffix = UUID.randomUUID().toString()
        private val folder = Files.createTempDirectory(base.cacheDir.toPath(), "orologio-").toFile()
        private var starts = 0
        lateinit var link: PhoneLink; private set
        lateinit var context: Context; private set
        lateinit var library: PhoneLibrary; private set
        init { start() }
        fun start() {
            starts++
            context = object : ContextWrapper(base) {
                // Another path is another process: PhoneAccountSession keeps one for each.
                private val files = File(folder, "$starts/files").apply { mkdirs() }
                override fun getApplicationContext(): Context = this
                override fun getFilesDir() = files
                override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences("$name-$suffix", mode)
            }
            link = PhoneLink(context, scope, WatchState(File(folder, "state.json")), ArtStore(context),
                connectedNodes = { listOf(phone) }, capabilityNodes = { setOf(phone) },
                sendMessage = { _, path, bytes -> phone.receive(path, bytes) })
            library = PhoneLibrary(context, link)
            phone.link = link
        }
        /** The screen comes up: hello, and what the Data Layer holds. */
        fun TestScope.open() {
            link.connect()
            runCurrent()
            phone.item?.takeIf { phone.near }?.let(link::onHeldAccount)
            phone.deliver()
            runCurrent()
        }
    }
    private fun TestScope.open(watch: Watch) = with(watch) { open() }

    @Test fun everyPairDoesWhatTheOldOneDid() = runTest {
        for (version in PhoneVersion.entries) {
            val phone = FakePhone(version, "alba")
            val watch = Watch(backgroundScope, phone)
            phone.publish()
            open(watch)
            for (command in everyCommand) assertEquals("$version $command", true, watch.link.send(command)?.ok)
            assertEquals(everyCommand.map { "alba" to it::class.simpleName!! }, phone.applied)
            assertEquals("$version", "alba", watch.library.home().getOrThrow().shelves.single().title)
            assertTrue("$version", watch.library.section(LibrarySection.PLAYLISTS).isSuccess)
            assertTrue("$version", watch.library.search("corsa").isSuccess)
            assertEquals("$version", LinkStatus.CONNECTED, watch.link.status.value)
            assertEquals(0, phone.refused)
        }
    }

    /** 2.0.1 publishes the account once: the watch updated since is not told again, and has to look. */
    @Test fun theAccountSaidToTheVersionBeforeIsReadAgain() = runTest {
        val phone = FakePhone(PhoneVersion.V201, "alba")
        val watch = Watch(backgroundScope, phone)
        phone.publish()
        phone.link = PhoneLink(ApplicationProvider.getApplicationContext(), backgroundScope,
            WatchState(File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "prima.json")), ArtStore(ApplicationProvider.getApplicationContext()),
            connectedNodes = { emptyList() }, capabilityNodes = { emptySet() })
        phone.deliver() // to the 2.0.1 that was on the watch
        phone.link = watch.link
        open(watch)
        assertEquals(true, watch.link.send(Command.Play)?.ok)
    }

    @Test fun aWatchStartedColdStillKnowsItsOldPhone() = runTest {
        val phone = FakePhone(PhoneVersion.V201, "alba")
        val watch = Watch(backgroundScope, phone)
        phone.publish()
        open(watch)
        watch.start() // woken by the tile: no screen, no hello
        assertEquals(true, watch.link.send(Command.Next)?.ok)
    }

    /** A 2.0.1 woken in the background has no engine, and says "signed in" with no name. */
    @Test fun anOldPhoneThatDoesNotSayTheNameIsStillObeyed() = runTest {
        val phone = FakePhone(PhoneVersion.V201, "alba").apply { named = false }
        val watch = Watch(backgroundScope, phone)
        phone.publish()
        open(watch)
        assertEquals(false, watch.link.accountSessions.capture()!!.known)
        assertEquals(true, watch.link.send(Command.SetLiked("spotify:track:x", true))?.ok)
        assertTrue(watch.library.home().isSuccess)
        phone.named = true; phone.publish(); phone.deliver()
        assertEquals(WatchDownloadAuthority.namespace("alba"), watch.link.accountSessions.capture()!!.namespace)
        assertNull("nothing kept under no name", watch.library.cachedHome())
        phone.named = false; phone.publish(); phone.deliver()
        assertEquals("the name it said before", WatchDownloadAuthority.namespace("alba"), watch.link.accountSessions.capture()!!.namespace)
    }

    @Test fun onlyAPhoneThatSaysItIsOldGoesWithoutASession() = runTest {
        val phone = FakePhone(PhoneVersion.V3, "alba")
        val watch = Watch(backgroundScope, phone)
        val sessionless = AccountState(true, "alba", 5)
        watch.link.onAccount(sessionless)
        assertNull("a version nobody has said yet", watch.link.accountSessions.capture())
        for (code in listOf(0L, ACCOUNT_SESSION_SINCE, 31L, 40L)) {
            watch.link.accountSessions.phoneSays(code)
            assertNull("$code", watch.link.accountSessions.capture())
        }
        // A new phone that has said hello and not yet its session: nothing goes, and it is not called old.
        phone.hello()
        assertNull(watch.link.send(Command.Play))
        assertTrue(phone.applied.isEmpty())
        assertFalse(watch.link.accountSessions.outdated.value)
        phone.publish(); phone.deliver()
        assertNotNull(watch.link.accountSessions.capture()!!.session)
        assertEquals(true, watch.link.send(Command.Play)?.ok)
    }

    @Test fun thePhoneUpdatedWithTheWatchOnStopsBeingOldAtItsFirstWord() = runTest {
        for (to in listOf(PhoneVersion.BETA7, PhoneVersion.V3)) for (hello in listOf(true, false)) {
            val phone = FakePhone(PhoneVersion.V201, "alba")
            val watch = Watch(backgroundScope, phone)
            phone.publish(); open(watch)
            val before = watch.link.accountSessions.capture()!!
            assertNull(before.session)
            phone.update(to)
            if (hello) {
                phone.hello(wantsReply = true)
                assertNull("$to: its session has not come", watch.link.accountSessions.capture())
                runCurrent()
            } else {
                // Not a word yet: the heart is refused by the phone, for want of a session, and that is a word.
                assertNull(watch.link.send(Command.SetLiked("spotify:track:x", true)))
                assertNull(watch.link.accountSessions.capture())
                assertEquals(1, phone.refused)
            }
            assertFalse(watch.link.accountSessions.isCurrent(before))
            phone.deliver()
            val after = watch.link.accountSessions.capture()!!
            assertNotNull("$to", after.session)
            assertEquals("its pages stay its own", before.namespace, after.namespace)
            assertEquals(true, watch.link.send(Command.SetLiked("spotify:track:x", true))?.ok)
            assertTrue(watch.library.search("x").isSuccess)
        }
    }

    /**
     * «Continue here», asked of a phone updated a moment ago that may be of somebody else by now. Its refusal retires the
     * account it was asked under, and was lost with it: the watch went on by itself, as whoever was there before.
     */
    @Test fun theRefusalThatRetiresTheOldAccountIsStillHeard() = runTest {
        val phone = FakePhone(PhoneVersion.V201, "alba")
        val watch = Watch(backgroundScope, phone)
        phone.publish(); open(watch)
        phone.update(PhoneVersion.V3)
        val transfer = watch.link.prepare(Command.Transfer("watch"), 11_000)
        assertNull("not an answer for the account of now", transfer.await())
        assertNull(watch.link.accountSessions.capture())
        assertTrue(transfer.accountRefused)
    }

    @Test fun aRefusedQuestionAlsoSaysThatThePhoneIsNew() = runTest {
        val phone = FakePhone(PhoneVersion.V201, "alba")
        val watch = Watch(backgroundScope, phone)
        phone.publish(); open(watch)
        phone.update(PhoneVersion.V3)
        assertTrue(watch.library.search("x").isFailure)
        assertNull(watch.link.accountSessions.capture())
        phone.deliver()
        assertTrue(watch.library.search("x").isSuccess)
    }

    @Test fun whatAnOldPhoneCannotDoSaysToUpdateItAndNeverUnreachable() = runTest {
        val phone = FakePhone(PhoneVersion.V201, null)
        val watch = Watch(backgroundScope, phone)
        phone.publish(); open(watch)
        val remote = PhoneRemote(backgroundScope, WatchState(File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "s.json")), watch.link)
        val said = mutableListOf<String>()
        backgroundScope.launch { remote.errors.collect { said += it } }
        runCurrent()
        remote.setPlaying(true); remote.next()
        advanceTimeBy(4_000) // greeted, and given a moment to say that somebody is in again
        runCurrent()
        assertEquals(listOf(R.string.phone_outdated, R.string.phone_outdated), said.map(ErrorMessages::textFor))
        assertFalse(remote.addToQueue("spotify:track:x"))
        assertEquals(AckErrors.PHONE_OUTDATED, (watch.library.search("x").exceptionOrNull() as RpcFailure).reason)
        assertTrue(watch.link.accountSessions.outdated.value)
        phone.signIn("alba"); phone.deliver()
        assertFalse(watch.link.accountSessions.outdated.value)
        assertEquals(true, watch.link.send(Command.Play)?.ok)
    }

    /** 2.0.1 says who came in again only to a watch that greets it: the tile's first tap does, and is not lost. */
    @Test fun signedInAgainOnAnOldPhoneTheFirstTapGoesByItselfAndOnce() = runTest {
        for (command in listOf(Command.Play, Command.SetLiked("spotify:track:x", true))) {
            val phone = FakePhone(PhoneVersion.V201, "alba")
            val watch = Watch(backgroundScope, phone)
            phone.publish(); open(watch)
            phone.signIn(null); phone.deliver(); watch.link.accountSessions.clear()
            phone.account = "alba"
            phone.prompt = true
            assertEquals("$command", true, watch.link.send(command)?.ok)
            runCurrent()
            assertEquals(listOf<Pair<String?, String>>("alba" to command::class.simpleName!!), phone.applied)
            assertEquals(true, watch.link.send(Command.Next)?.ok)
            assertEquals(2, phone.applied.size)
            assertTrue(watch.library.search("x").isSuccess)
        }
    }

    @Test fun aHelloThatGotLostIsSaidAgainAtTheNextTap() = runTest {
        for (version in PhoneVersion.entries) for (asked in listOf(true, false)) {
            val phone = FakePhone(version, "alba").apply { mute = true }
            val watch = Watch(backgroundScope, phone)
            if (version == PhoneVersion.V201) phone.publish()
            open(watch)
            assertNull("$version", watch.link.accountSessions.capture())
            phone.mute = false; phone.prompt = true
            if (asked) assertTrue("$version", watch.library.search("x").isSuccess)
            else assertEquals("$version", true, watch.link.send(Command.Play)?.ok)
        }
    }

    /** Asked while the phone was silent, it is not done when the phone speaks a minute later. */
    @Test fun aTapNobodyAnsweredIsSaidAndNeverDoneLater() = runTest {
        val phone = FakePhone(PhoneVersion.V201, "alba").apply { mute = true }
        val watch = Watch(backgroundScope, phone)
        phone.publish(); open(watch)
        val remote = PhoneRemote(backgroundScope, WatchState(File(watch.context.filesDir, "s.json")), watch.link)
        val said = mutableListOf<String>()
        backgroundScope.launch { remote.errors.collect { said += it } }
        runCurrent()
        remote.next()
        advanceTimeBy(4_000); runCurrent()
        assertEquals(listOf(R.string.error_unreachable), said.map(ErrorMessages::textFor))
        phone.mute = false; phone.hello(); phone.publish(); phone.deliver()
        advanceTimeBy(60_000); runCurrent()
        assertNotNull(watch.link.accountSessions.capture())
        assertTrue(phone.applied.isEmpty())
    }

    /** Updated with the watch on, its hello heard and its session on the way: the tap waits for it, and goes with it. */
    @Test fun aTapBetweenThePhonesUpdateAndItsSessionGoesWithTheSession() = runTest {
        val phone = FakePhone(PhoneVersion.V201, "alba")
        val watch = Watch(backgroundScope, phone)
        phone.publish(); open(watch)
        phone.update(PhoneVersion.V3); phone.hello()
        assertNull(watch.link.accountSessions.capture())
        phone.prompt = true
        assertEquals(true, watch.link.send(Command.SetLiked("spotify:track:x", true))?.ok)
        assertEquals("never without it", 0, phone.refused)
        assertEquals(1, phone.applied.size)
    }

    @Test fun aPhoneWithNobodySignedInSaysToOpenItAndNotThatItIsAway() = runTest {
        val phone = FakePhone(PhoneVersion.V3, null)
        val watch = Watch(backgroundScope, phone)
        phone.publish(); open(watch)
        val remote = PhoneRemote(backgroundScope, WatchState(File(watch.context.filesDir, "s.json")), watch.link)
        val said = mutableListOf<String>()
        backgroundScope.launch { remote.errors.collect { said += it } }
        runCurrent()
        remote.setPlaying(true)
        runCurrent()
        assertEquals(listOf(R.string.engine_needs_phone), said.map(ErrorMessages::textFor))
    }

    /** "Signed in" and no name, after another account was: whose pages they are is a guess, and a guess is not kept. */
    @Test fun pagesOfAPhoneThatDoesNotSayTheNameAreNotKept() = runTest {
        val phone = FakePhone(PhoneVersion.V201, "alba")
        val watch = Watch(backgroundScope, phone)
        watch.context.getSharedPreferences("standalone", 0).edit().putString("username", "alba").commit()
        phone.publish(); open(watch)
        assertEquals("alba", watch.library.home().getOrThrow().shelves.single().title)
        phone.signIn(null); phone.deliver()
        phone.named = false; phone.signIn("bruno"); phone.deliver()
        assertEquals("bruno", watch.library.section(LibrarySection.PLAYLISTS).getOrThrow().shelves.single().title)
        val next = PhoneLibrary(watch.context, watch.link)
        assertNull(next.cachedSection(LibrarySection.PLAYLISTS))
        assertEquals("what had a name is", "alba", next.cachedHome()!!.shelves.single().title)
    }

    @Test fun anAnswerForAnotherSessionIsNotShown() = runTest {
        val phone = FakePhone(PhoneVersion.V3, "alba")
        val watch = Watch(backgroundScope, phone)
        phone.publish(); open(watch)
        phone.answersForAnother = true
        assertTrue(watch.library.search("x").isFailure)
        phone.answersForAnother = false
        assertTrue(watch.library.search("x").isSuccess)
    }

    @Test fun aSignOutIsNotUndoneByTheItemItOvertook() = runTest {
        for (version in PhoneVersion.entries) {
            val phone = FakePhone(version, "alba")
            val watch = Watch(backgroundScope, phone)
            phone.publish(); open(watch)
            val stale = WearCodec.decode(AccountState.serializer(), phone.item!!)
            watch.link.accountSessions.clear()
            watch.link.onAccount(stale)
            assertNull("$version", watch.link.accountSessions.capture())
            phone.hello()
            assertNull("$version", watch.link.accountSessions.capture())
        }
    }

    @Test fun preferencesOfTheBetaKeepTheirSession() {
        val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("beta-${UUID.randomUUID()}", 0)
        vecchia.beta7.PhoneAccountSession(prefs).accept(vecchia.beta7.AccountState(true, "alba", 7, "s", "n"))
        assertEquals(PhoneAccountSession.Scope("n", "s"), PhoneAccountSession(prefs).capture())
    }

    /** Taps, questions, updates, restarts, the phone coming and going, accounts changing, in any order. */
    @Test fun inAnyOrderTheRightAccountIsServedAndNobodyIsLeftOut() = runTest {
        repeat(300) { seed ->
            val random = Random(seed)
            val phone = FakePhone(PhoneVersion.V201, "alba")
            val watch = Watch(backgroundScope, phone)
            phone.prompt = random.nextBoolean()
            phone.publish(); open(watch)
            val done = StringBuilder()
            repeat(40) {
                val step = random.nextInt(11)
                done.append(step).append(' ')
                val before = watch.link.accountSessions.capture()
                val served = phone.applied.size
                when (step) {
                    0, 1, 2 -> watch.link.send(everyCommand.random(random), 500)
                    3 -> watch.library.search("x")
                    4 -> phone.near = !phone.near
                    5 -> phone.signIn(listOf("alba", "bruno", null).random(random))
                    6 -> phone.deliver()
                    7 -> open(watch)
                    8 -> watch.start()
                    9 -> if (phone.version != PhoneVersion.V3) phone.update(if (random.nextBoolean()) PhoneVersion.V3 else PhoneVersion.BETA7)
                    10 -> { phone.named = random.nextBoolean(); if (phone.near) phone.hello(wantsReply = true) }
                }
                runCurrent()
                // A phone that knows sessions serves an account's things only to that account's session.
                if (phone.applied.size > served) {
                    val (forWhom, what) = phone.applied.last()
                    val transport = what in setOf("Play", "Pause", "Next")
                    // The account it had, or the one the phone said in the moment it waited.
                    val spoken = before ?: watch.link.accountSessions.capture()
                    if (phone.version.hasSessions && !transport) assertEquals("seed $seed: $done",
                        WatchDownloadAuthority.namespace(forWhom!!), spoken!!.namespace)
                    assertNotNull("seed $seed: nothing goes without an account", spoken)
                    assertEquals("seed $seed: once", served + 1, phone.applied.size)
                }
            }
            // Quiet again, the phone near and signed in: everything works, whatever happened before.
            phone.near = true; phone.named = true
            if (phone.account == null) phone.signIn("alba")
            phone.publish()
            open(watch)
            assertEquals("seed $seed: $done", !phone.version.hasSessions, watch.link.accountSessions.capture()!!.session == null)
            assertEquals("seed $seed: $done", WatchDownloadAuthority.namespace(phone.account!!), watch.link.accountSessions.capture()!!.namespace)
            assertEquals("seed $seed: $done", true, watch.link.send(Command.SetLiked("spotify:track:x", true))?.ok)
            assertEquals("seed $seed: $done", phone.account, watch.library.search("x").getOrThrow().shelves.single().title)
        }
    }
}

/** The same phone, met by the whole app: what the watch keeps for itself must outlive it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = WearApp::class)
class TelefonoVecchioEDownloadTest {
    private val app get() = ApplicationProvider.getApplicationContext<WearApp>()

    @Test fun anOldPhoneDoesNotTakeTheWatchsOwnMusicAway() {
        val credential = File(app.filesDir, "librespot/reusable/credentials.json").apply { parentFile!!.mkdirs() }
        credential.writeText("""{"auth_type":1,"username":"alba","auth_data":"AQID"}""")
        val access = app.downloads.authority.capture()!!
        val phone = FakePhone(PhoneVersion.V201, "alba").also { it.link = app.link }
        // The account may come before the hello that says how old the phone is.
        phone.publish(); phone.deliver()
        assertTrue(app.downloads.authority.isCurrent(access))
        phone.hello()
        assertNotNull(app.link.accountSessions.capture())
        assertTrue(app.downloads.authority.isCurrent(access))
        phone.update(PhoneVersion.V3); phone.hello(); phone.publish(); phone.deliver()
        assertNotNull(app.link.accountSessions.capture()!!.session)
        assertTrue(app.downloads.authority.isCurrent(access))

        // "Tieni sull'orologio" chosen on an old phone is taken as 2.0.1 took it; from a new one it needs its session.
        val asked = WearCodec.decode(DownloadRequest.serializer(), vecchia.v201.WearCodec.encode(vecchia.v201.DownloadRequest.serializer(),
            vecchia.v201.DownloadRequest("spotify:playlist:corsa", "Corsa")))
        assertFalse(app.downloads.onRequest(asked))
        phone.update(PhoneVersion.V201); phone.hello(); phone.publish(); phone.deliver()
        assertTrue(app.downloads.onRequest(asked))
        assertEquals("Corsa", app.downloads.store.owners.value.single().title)
    }
}
