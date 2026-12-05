package dev.lelonio.square.auth

import android.app.Application
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ServiceInfo
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SpotifyLoginKeepAliveTest {
    @Test fun promotesBeforeOpeningBrowserAndStopsAfterCompletion() = runBlocking {
        val context = LoginContext()
        val result = SpotifyLoginKeepAlive.whileSigningIn(context) {
            assertNotNull(shadowOf(context.service).lastForegroundNotification)
            assertEquals(0, context.stops)
            42
        }
        assertEquals(42, result)
        assertEquals(1, context.stops)
    }

    @Test fun cancellationReleasesForegroundService() = runBlocking {
        val context = LoginContext()
        val attempt = launch(start = CoroutineStart.UNDISPATCHED) {
            SpotifyLoginKeepAlive.whileSigningIn(context) { awaitCancellation() }
        }
        assertNotNull(shadowOf(context.service).lastForegroundNotification)
        attempt.cancelAndJoin()
        assertEquals(1, context.stops)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun closingAuthTabReleasesForegroundServiceAndLoopbackPort() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            runBlocking {
                val context = LoginContext()
                OAuthLoopbackReceiver(0, "Done").use { receiver ->
                    val attempt = async(start = CoroutineStart.UNDISPATCHED) {
                        runCatching {
                            SpotifyLoginKeepAlive.whileSigningIn(context) {
                                receiver.awaitRequest(expectedState = "expected")
                            }
                        }
                    }
                    assertNotNull(shadowOf(context.service).lastForegroundNotification)
                    receiver.dismissBrowser()
                    assertTrue(withTimeout(2_000) { attempt.await().exceptionOrNull() } is SpotifyOAuth.BrowserDismissed)
                    assertEquals(1, context.stops)
                    OAuthLoopbackReceiver(receiver.boundPort, "Next").use {
                        assertEquals(receiver.boundPort, it.boundPort)
                    }
                }
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test fun systemDataSyncTimeoutStopsTheServiceAndRemovesItsNotification() = runBlocking {
        val context = LoginContext()
        SpotifyLoginKeepAlive.whileSigningIn(context) {
            context.service.onTimeout(1, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            assertEquals(1, shadowOf(context.service).stopSelfId)
            assertTrue(shadowOf(context.service).isForegroundStopped)
        }
    }

    private class LoginContext : ContextWrapper(RuntimeEnvironment.getApplication()) {
        val service = Robolectric.buildService(SpotifyLoginKeepAlive::class.java).create().get()
        var stops = 0
            private set

        override fun startService(service: Intent): ComponentName {
            this.service.onStartCommand(service, 0, 1)
            return checkNotNull(service.component)
        }

        override fun stopService(service: Intent): Boolean {
            stops++
            return true
        }
    }
}
