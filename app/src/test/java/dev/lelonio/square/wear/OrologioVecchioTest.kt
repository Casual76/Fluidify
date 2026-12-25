package dev.lelonio.square.wear

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.foundation.AvailableAppUpdate
import dev.lelonio.square.BuildConfig
import dev.lelonio.square.data.AccountLocalDataCoordinator.Access
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.pampa.fluidify.wear.protocol.*
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import vecchia.v201.Command as Command201
import vecchia.v201.CommandEnvelope as Envelope201
import vecchia.v201.RpcMethod as Method201
import vecchia.v201.RpcRequest as Request201
import vecchia.v201.WearCodec as Codec201

/** This phone app with a watch still on 2.0.1 (what it sends is written by its own protocol), on the beta, and on this version. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = Application::class)
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class OrologioVecchioTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs get() = context.getSharedPreferences("square_watch", Context.MODE_PRIVATE)
    @Before fun clean() { prefs.edit().clear().commit() }

    private fun helloOf201() = WearCodec.decode(Hello.serializer(), Codec201.encode(vecchia.v201.Hello.serializer(),
        vecchia.v201.Hello(vecchia.v201.Role.WATCH, "2.0.1", 24)))
    private fun helloOfBeta7() = WearCodec.decode(Hello.serializer(), vecchia.beta7.WearCodec.encode(vecchia.beta7.Hello.serializer(),
        vecchia.beta7.Hello(vecchia.beta7.Role.WATCH, "2.1.0-beta.7", 31)))
    private fun helloOfThis() = Hello(Role.WATCH, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toLong())
    private fun coordinator(scope: CoroutineScope, asked: MutableList<String>, answer: () -> Result<AvailableAppUpdate?> = { Result.success(null) }) =
        WatchUpdateCoordinator(context, WearLink(context), scope, newerThan = { version, _ -> asked += version; answer() }, nameOf = { "Orologio" })
    private suspend fun WatchUpdateCoordinator.hears(hello: Hello) { onWatchHello("orologio", hello); helloWork!!.join() }

    private val asks = listOf(Command201.Play, Command201.Next, Command201.SetLiked("spotify:track:x", true),
        Command201.PlayContext("spotify:playlist:x"), Command201.AddToQueue("spotify:track:x"), Command201.Transfer("casa"),
        Command201.SetVolume(.5f, "casa"), Command201.SetPinned("spotify:playlist:x", true),
        Command201.AddToPlaylist("spotify:playlist:x", "spotify:track:x"))
    private fun read(command: Command201) = WearCodec.decode(CommandEnvelope.serializer(),
        Codec201.encode(Envelope201.serializer(), Envelope201(1, command)))
    private fun read(method: Method201) = WearCodec.decode(RpcRequest.serializer(),
        Codec201.encode(Request201.serializer(), Request201(1, method)))

    @Test fun aWatchOf201IsAnsweredWhileItWaitsForItsUpdate() = runBlocking {
        val phone = TelefonoVero(context)
        val fixture = phone.account
        val access = fixture.connect("alba")
        val answers = phone.bridge::answersWithoutSession
        phone.bridge.updates.onWatchHello("orologio", helloOf201())
        phone.bridge.auth.publishAccount()
        for (command in asks) assertSame("$command", access, WearCommandAccess.capture(fixture.accounts, read(command), answers("orologio")))
        for (method in listOf(Method201.Home, Method201.Library(vecchia.v201.LibrarySection.PLAYLISTS), Method201.Search("x"),
            Method201.Context("spotify:playlist:x"), Method201.Liked(listOf("spotify:track:x")), Method201.Queue(), Method201.Devices))
            assertSame("$method", access, WearCommandAccess.capture(fixture.accounts, read(method), answers("orologio")))
        // The keys of the downloads, no; another watch, no.
        assertNull(WearCommandAccess.capture(fixture.accounts, read(Method201.Downloads(listOf("spotify:track:x"))), answers("orologio")))
        assertNull(WearCommandAccess.capture(fixture.accounts, read(Method201.Home), answers("altro")))
        // Another account here, and the watch has not been told: its heart is for the one before.
        phone.reaches = false
        val other = fixture.connect("bruno")
        assertNull(WearCommandAccess.capture(fixture.accounts, read(asks[2]), answers("orologio")))
        assertNull(WearCommandAccess.capture(fixture.accounts, read(Method201.Home), answers("orologio")))
        phone.reaches = true
        phone.bridge.auth.publishAccount()
        assertSame(other, WearCommandAccess.capture(fixture.accounts, read(Method201.Home), answers("orologio")))
        fixture.logout()
        assertNull(WearCommandAccess.capture(fixture.accounts, read(Method201.Home), answers("orologio")))
    }

    @Test fun aWatchThatKnowsSessionsNeedsOne() = runBlocking {
        for (hello in listOf(helloOfBeta7(), helloOfThis())) {
            val phone = TelefonoVero(context)
            val fixture = phone.account
            val access = fixture.connect("alba")
            val updates = phone.bridge.updates
            phone.bridge.auth.publishAccount()
            val answers = phone.bridge.answersWithoutSession("orologio")
            updates.onWatchHello("orologio", helloOf201())
            assertTrue(answers(access))
            updates.onWatchHello("orologio", hello) // updated: from this word on
            assertNull(WearCommandAccess.capture(fixture.accounts, read(Method201.Home), answers))
            assertNull(WearCommandAccess.capture(fixture.accounts, read(asks[2]), answers))
            assertSame(access, WearCommandAccess.capture(fixture.accounts, RpcRequest(1, RpcMethod.Home, access.requestSession), answers))
            // Another process remembers which one it is.
            assertFalse(TelefonoVero(context).bridge.updates.predatesAccountSession("orologio"))
        }
        prefs.edit().remove("watch_node").commit()
        assertFalse("never heard", TelefonoVero(context).bridge.updates.predatesAccountSession("orologio"))
    }

    @Test fun anOlderWatchIsCheckedForAtOnceAndNotSixHoursLater() = runTest(UnconfinedTestDispatcher()) {
        // What the version before found an hour ago.
        prefs.edit().putLong("checked_at", System.currentTimeMillis() - 3_600_000L).commit()
        val asked = mutableListOf<String>()
        var updates = coordinator(backgroundScope, asked) { Result.failure(java.io.IOException("no network")) }
        updates.hears(helloOf201())
        assertEquals(listOf("2.0.1"), asked)
        updates = coordinator(backgroundScope, asked)
        assertTrue(updates.greetedByThisVersion)
        updates.hears(helloOf201())
        assertEquals("the network was not there: again at the next hello", 2, asked.size)
        updates.hears(helloOf201())
        assertEquals("found, and then every six hours as before", 2, asked.size)
    }

    /** Nobody asked for it: with no network there is nothing to tell, at any hello, and nothing is given up. */
    @Test fun anAutomaticCheckWithNoNetworkSaysNothing() = runTest(UnconfinedTestDispatcher()) {
        val asked = mutableListOf<String>()
        val updates = coordinator(backgroundScope, asked) { Result.failure(java.io.IOException("no network")) }
        val shade = org.robolectric.Shadows.shadowOf(context.getSystemService(android.app.NotificationManager::class.java))
        repeat(3) { updates.hears(helloOf201()); delay(1) } // the shade follows the state, a step behind
        assertEquals("still looked for", 3, asked.size)
        assertTrue(shade.allNotifications.isEmpty())
        assertEquals(WatchUpdateCoordinator.State.Idle, updates.state.value)
        // Pressed by the person, it says that it did not work; and the next automatic one does not say it again.
        updates.checkAndPushAndWait()
        delay(1)
        assertTrue(updates.state.value is WatchUpdateCoordinator.State.Failed)
        assertEquals(1, shade.allNotifications.size)
        context.getSystemService(android.app.NotificationManager::class.java).cancelAll()
        updates.hears(helloOf201())
        delay(1)
        assertTrue(shade.allNotifications.isEmpty())
    }

    /** Twenty megabytes that nobody asked for wait for a network that costs nothing. */
    @Test fun theAutomaticUpdateWaitsForAnUnmeteredNetwork() = runTest(UnconfinedTestDispatcher()) {
        runCatching { androidx.work.WorkManager.initialize(context, androidx.work.Configuration.Builder().build()) }
        val update = AvailableAppUpdate("9.0.0", "", "", "orologio.apk", "https://example.invalid/orologio.apk", 1, "a".repeat(64))
        coordinator(backgroundScope, mutableListOf()) { Result.success(update) }.hears(helloOf201())
        val work = androidx.work.WorkManager.getInstance(context).getWorkInfosForUniqueWork("watch-update-download").get().single()
        assertEquals(androidx.work.NetworkType.UNMETERED, work.constraints.requiredNetworkType)
    }

    /** A closed channel is a broken one for 2.0.1, which tries four times for each song: it is told no, in its own words. */
    @Test fun aWatchOf201IsToldNoWhenItAsksForAFile() {
        val asked = WearCodec.decode(FileRequest.serializer(), Codec201.encode(vecchia.v201.FileRequest.serializer(),
            vecchia.v201.FileRequest("spotify:track:x", stageKbps = 160)))
        val said = Codec201.decode(vecchia.v201.FileHeader.serializer(),
            WearCodec.encode(FileHeader.serializer(), WatchFileServer.refusal(asked)!!))
        assertFalse(said.ok)
        assertNull("nothing of any account", WatchFileServer.refusal(asked)!!.accountSession)
        assertNull("one that knows sessions is closed, as before", WatchFileServer.refusal(asked.copy(accountSession = "di prima")))
    }

    @Test fun theChoiceNotToUpdateIsStillKept() = runTest(UnconfinedTestDispatcher()) {
        val asked = mutableListOf<String>()
        val updates = coordinator(backgroundScope, asked)
        prefs.edit().putBoolean("auto_update", false).commit()
        updates.hears(helloOf201())
        assertTrue(asked.isEmpty())
    }

    /** The phone's own number is no news for the watch: only what the watch's manifest has is offered, and nothing is while it has nothing. */
    @Test fun aNewerPhonePromisesNothingThatIsNotOut() = runTest(UnconfinedTestDispatcher()) {
        for (hello in listOf(helloOf201(), Hello(Role.WATCH, "3.0.0", 41))) {
            prefs.edit().clear().commit()
            val asked = mutableListOf<String>()
            val updates = coordinator(backgroundScope, asked)
            updates.hears(hello)
            assertEquals("asked for what is newer than the watch's", listOf(hello.versionName), asked)
            val state = updates.state.value
            assertTrue("$state", state is WatchUpdateCoordinator.State.UpToDate && state.version == hello.versionName || state == WatchUpdateCoordinator.State.Idle)
        }
    }

    @Test fun aWatchOfThisVersionWaitsItsSixHours() = runTest(UnconfinedTestDispatcher()) {
        prefs.edit().putLong("checked_at", System.currentTimeMillis() - 3_600_000L).commit()
        val asked = mutableListOf<String>()
        coordinator(backgroundScope, asked).hears(helloOfThis())
        assertTrue(asked.isEmpty())
    }

    /** Hellos of any version, accounts, sign-outs, restarts: without a session only an old watch, only for the account it was told of. */
    @Test fun inAnyOrderNoAccountIsServedToTheWrongWatch() = runBlocking {
        repeat(100) { seed ->
            val random = Random(seed)
            prefs.edit().clear().commit()
            var phone = TelefonoVero(context).apply { reaches = false }
            val fixture = phone.account
            var current: Access? = fixture.connect("alba")
            var told: String? = null
            var old = false
            repeat(30) {
                when (random.nextInt(6)) {
                    0 -> { phone.bridge.updates.onWatchHello("orologio", helloOf201()); old = true }
                    1 -> { phone.bridge.updates.onWatchHello("orologio", if (random.nextBoolean()) helloOfBeta7() else helloOfThis()); old = false }
                    2 -> current = fixture.connect(listOf("alba", "bruno").random(random))
                    3 -> { fixture.logout(); current = null }
                    4 -> { phone.reaches = true; phone.bridge.auth.publishAccount(); phone.reaches = false; told = current?.requestSession }
                    // Another process: it has told the watch of nobody yet.
                    5 -> { phone = TelefonoVero(context, fixture, reaches = false); told = null }
                }
                val answers = phone.bridge.answersWithoutSession("orologio")
                val expected = current.takeIf { old && it != null && told == it.requestSession }
                assertSame("seed $seed", expected, WearCommandAccess.capture(fixture.accounts, read(Method201.Home), answers))
                assertSame("seed $seed", expected, WearCommandAccess.capture(fixture.accounts, read(asks[2]), answers))
                assertSame("transport, as before", current, WearCommandAccess.capture(fixture.accounts, read(asks[0]), answers))
            }
        }
    }
}
