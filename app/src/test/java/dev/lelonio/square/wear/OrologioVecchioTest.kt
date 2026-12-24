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

    @Test fun aWatchOf201IsAnsweredWhileItWaitsForItsUpdate() = runTest(UnconfinedTestDispatcher()) {
        val fixture = AccountLocalDataFixture()
        val access = fixture.connect("alba")
        val updates = coordinator(backgroundScope, mutableListOf())
        updates.onWatchHello("orologio", helloOf201())
        var told: String? = access.requestSession
        val answers = { node: String -> { a: Access -> updates.predatesAccountSession(node) && told == a.requestSession } }
        for (command in asks) assertSame("$command", access, WearCommandAccess.capture(fixture.accounts, read(command), answers("orologio")))
        for (method in listOf(Method201.Home, Method201.Library(vecchia.v201.LibrarySection.PLAYLISTS), Method201.Search("x"),
            Method201.Context("spotify:playlist:x"), Method201.Liked(listOf("spotify:track:x")), Method201.Queue(), Method201.Devices))
            assertSame("$method", access, WearCommandAccess.capture(fixture.accounts, read(method), answers("orologio")))
        // The keys of the downloads, no; another watch, no.
        assertNull(WearCommandAccess.capture(fixture.accounts, read(Method201.Downloads(listOf("spotify:track:x"))), answers("orologio")))
        assertNull(WearCommandAccess.capture(fixture.accounts, read(Method201.Home), answers("altro")))
        // Another account here, and the watch has not been told: its heart is for the one before.
        val other = fixture.connect("bruno")
        assertNull(WearCommandAccess.capture(fixture.accounts, read(asks[2]), answers("orologio")))
        assertNull(WearCommandAccess.capture(fixture.accounts, read(Method201.Home), answers("orologio")))
        told = other.requestSession
        assertSame(other, WearCommandAccess.capture(fixture.accounts, read(Method201.Home), answers("orologio")))
        fixture.logout()
        assertNull(WearCommandAccess.capture(fixture.accounts, read(Method201.Home), answers("orologio")))
    }

    @Test fun aWatchThatKnowsSessionsNeedsOne() = runTest(UnconfinedTestDispatcher()) {
        val fixture = AccountLocalDataFixture()
        val access = fixture.connect("alba")
        for (hello in listOf(helloOfBeta7(), helloOfThis())) {
            val updates = coordinator(backgroundScope, mutableListOf())
            val answers = { _: Access -> updates.predatesAccountSession("orologio") }
            updates.onWatchHello("orologio", helloOf201())
            assertTrue(answers(access))
            updates.onWatchHello("orologio", hello) // updated: from this word on
            assertNull(WearCommandAccess.capture(fixture.accounts, read(Method201.Home), answers))
            assertNull(WearCommandAccess.capture(fixture.accounts, read(asks[2]), answers))
            assertSame(access, WearCommandAccess.capture(fixture.accounts, RpcRequest(1, RpcMethod.Home, access.requestSession), answers))
            // Another process remembers which one it is.
            assertFalse(coordinator(backgroundScope, mutableListOf()).predatesAccountSession("orologio"))
        }
        prefs.edit().clear().commit()
        assertFalse("never heard", coordinator(backgroundScope, mutableListOf()).predatesAccountSession("orologio"))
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

    @Test fun theChoiceNotToUpdateIsStillKept() = runTest(UnconfinedTestDispatcher()) {
        val asked = mutableListOf<String>()
        val updates = coordinator(backgroundScope, asked)
        prefs.edit().putBoolean("auto_update", false).commit()
        updates.hears(helloOf201())
        assertTrue(asked.isEmpty())
    }

    @Test fun aWatchOfThisVersionWaitsItsSixHours() = runTest(UnconfinedTestDispatcher()) {
        prefs.edit().putLong("checked_at", System.currentTimeMillis() - 3_600_000L).commit()
        val asked = mutableListOf<String>()
        coordinator(backgroundScope, asked).hears(helloOfThis())
        assertTrue(asked.isEmpty())
    }

    /** Hellos of any version, accounts, sign-outs, restarts: without a session only an old watch, only for the account it was told of. */
    @Test fun inAnyOrderNoAccountIsServedToTheWrongWatch() = runTest(UnconfinedTestDispatcher()) {
        repeat(200) { seed ->
            val random = Random(seed)
            prefs.edit().clear().commit()
            val fixture = AccountLocalDataFixture()
            var current: Access? = fixture.connect("alba")
            var told: String? = null
            var old = false
            var updates = coordinator(backgroundScope, mutableListOf())
            repeat(30) {
                when (random.nextInt(6)) {
                    0 -> { updates.onWatchHello("orologio", helloOf201()); old = true; told = current?.requestSession }
                    1 -> { updates.onWatchHello("orologio", if (random.nextBoolean()) helloOfBeta7() else helloOfThis()); old = false }
                    2 -> current = fixture.connect(listOf("alba", "bruno").random(random))
                    3 -> { fixture.logout(); current = null }
                    4 -> told = current?.requestSession
                    5 -> updates = coordinator(backgroundScope, mutableListOf())
                }
                val answers = { a: Access -> updates.predatesAccountSession("orologio") && told == a.requestSession }
                val expected = current.takeIf { old && it != null && told == it.requestSession }
                assertSame("seed $seed", expected, WearCommandAccess.capture(fixture.accounts, read(Method201.Home), answers))
                assertSame("seed $seed", expected, WearCommandAccess.capture(fixture.accounts, read(asks[2]), answers))
                assertSame("transport, as before", current, WearCommandAccess.capture(fixture.accounts, read(asks[0]), answers))
            }
        }
    }
}
