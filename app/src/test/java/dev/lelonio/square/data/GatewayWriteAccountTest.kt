// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.nativecore.NativeBridge
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/** A «Follow» or a record saved while the day's keys are still being read: the one who asked may have gone by then. */
@RunWith(RobolectricTestRunner::class)
// 31, where no other test has a stand-in for the engine: Robolectric keeps one for each version of Android.
@Config(sdk = [31], application = Application::class,
    shadows = [GatewayWriteAccountTest.SlowKeys::class, GatewayWriteAccountTest.Taken::class])
class GatewayWriteAccountTest {
    @Implements(PathfinderKeys::class)
    internal class SlowKeys {
        @Implementation suspend fun refresh() = read.await()
        companion object { var read = CompletableDeferred<Unit>() }
    }

    /** What reaches Spotify, whoever is in. */
    @Implements(NativeBridge::class)
    internal class Taken {
        @Implementation fun gatewayQuery(operation: String, hash: String, variables: String, language: String, appVersion: String): String {
            asked += operation
            return "{}"
        }
        companion object { val asked = CopyOnWriteArrayList<String>() }
    }

    private val account = AccountLocalDataFixture()
    private val gateway = Gateway(PathfinderKeys(ApplicationProvider.getApplicationContext()))

    @Before fun prepare() { SlowKeys.read = CompletableDeferred(); Taken.asked.clear(); SpotifyNetworkPolicy.setManual(false) }
    @After fun clear() { Taken.asked.clear() }

    /** As MainViewModel.libraryWrites asks. */
    private fun of(access: AccountLocalDataCoordinator.Access): (() -> Unit) -> Unit = { enter ->
        account.accounts.use(access) { account.accounts.requireOnline(access); enter() }
    }

    private fun sent(change: suspend ((() -> Unit) -> Unit) -> Boolean, meanwhile: suspend () -> Unit): Throwable? = runBlocking {
        val access = account.connect("alba")
        supervisorScope {
            val asked = async(start = CoroutineStart.UNDISPATCHED) { change(of(access)) }
            meanwhile()
            SlowKeys.read.complete(Unit)
            runCatching { asked.await() }.exceptionOrNull()
        }
    }

    @Test fun aChangeOfWhoeverHasGoneIsNotMadeInTheLibraryOfTheNext() {
        for (change in listOf<suspend ((() -> Unit) -> Unit) -> Boolean>(
            { gateway.setInLibrary(listOf("spotify:artist:one"), keep = true, admission = it) },
            { gateway.followUsers(listOf("somebody"), follow = true, admission = it) },
        )) {
            SlowKeys.read = CompletableDeferred()
            val failure = sent(change) { account.logout(); account.connect("bruno") }
            assertTrue("$failure", failure is CancellationException)
            assertEquals(emptyList<String>(), Taken.asked)
        }
    }

    @Test fun whoeverIsStillThereIsNotKeptFromIt() {
        sent({ gateway.setInLibrary(listOf("spotify:artist:one"), keep = true, admission = it) }) {}
        assertEquals(listOf("addToLibrary"), Taken.asked)
    }
}
