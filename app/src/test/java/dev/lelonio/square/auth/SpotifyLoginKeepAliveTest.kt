package dev.lelonio.square.auth

import android.app.Application
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
