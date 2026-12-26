package dev.pampa.fluidify.wear.link

import androidx.test.core.app.ApplicationProvider
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.downloads.WatchDownloadAuthority
import dev.pampa.fluidify.wear.protocol.AccountState
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** A real sign-out, or another account, still closes the watch's own; from a phone of now and from an old one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = WearApp::class)
class UscitaVeraTest {
    private val app get() = ApplicationProvider.getApplicationContext<WearApp>()
    private fun signedIn(oldPhone: Boolean = false) {
        File(app.filesDir, "librespot/reusable/credentials.json").apply { parentFile!!.mkdirs() }
            .writeText("""{"auth_type":1,"username":"alba","auth_data":"AQID"}""")
        app.standalone.prefs.username = "alba"
        app.link.accountSessions.phoneSays(if (oldPhone) 24 else 40)
        app.onPhoneAccount(if (oldPhone) AccountState(true, "alba", 50) else AccountState(true, "alba", 50, "s", WatchDownloadAuthority.namespace("alba")))
        assertNotNull(app.downloads.authority.capture()); assertTrue(app.standalone.auth.hasCredential)
    }
    private fun closes(oldPhone: Boolean, news: AccountState) { signedIn(oldPhone); leaves(news) }
    private fun leaves(news: AccountState) {
        app.onPhoneAccount(news)
        assertNull("the downloads close at once", app.downloads.authority.access.value)
        val end = System.currentTimeMillis() + 5_000
        while (app.standalone.auth.hasCredential && System.currentTimeMillis() < end) { ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        assertFalse(app.standalone.auth.hasCredential)
    }
    @Test fun signedOut() = closes(false, AccountState(false, null, 100))
    @Test fun signedOutOnAnOldPhone() = closes(true, AccountState(false, null, 100))
    private val bruno get() = AccountState(true, "bruno", 100, "s2", WatchDownloadAuthority.namespace("bruno"))
    @Test fun anotherAccount() = closes(false, bruno)
    @Test fun anotherAccountOnAnOldPhone() = closes(true, AccountState(true, "bruno", 100))

    /** The phone has said whose it is now, and "Continue on the watch" comes before the watch has signed out. */
    @Test fun theMusicOfTheNextAccountDoesNotStartOnTheWatchOfTheLastOne() {
        File(app.filesDir, "librespot/reusable/credentials.json").apply { parentFile!!.mkdirs() }
            .writeText("""{"auth_type":1,"username":"alba","auth_data":"AQID"}""")
        app.link.accountSessions.accept(AccountState(true, "bruno", 100, "s2", WatchDownloadAuthority.namespace("bruno")))
        val output = dev.pampa.fluidify.wear.standalone.LocalOutput(1, "Speaker", dev.pampa.fluidify.wear.standalone.LocalOutput.Kind.SPEAKER)
        app.playback.moveToWatch(output, fromPhone = true)
        ShadowLooper.idleMainLooper()
        assertEquals(dev.pampa.fluidify.wear.playback.PlaybackMode.PHONE, app.playback.mode.value)
        assertFalse(app.local.isConnected)
    }

    /** Set on the watch's own player by who has gone: it stopped the music of who came after. */
    @Test fun theSleepTimerGoesWithTheAccount() {
        fun <T> of(owner: Any, name: String): T {
            @Suppress("UNCHECKED_CAST")
            return owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(owner) as T
        }
        // Before the player is made: made first, it writes down that the watch is nobody's, and that stands.
        signedIn()
        val own = of<Lazy<dev.pampa.fluidify.wear.standalone.LocalControls>>(app.playback, "local\$delegate").value
        own.sleep(minutes = 20)
        val timer = of<kotlinx.coroutines.Job>(own, "sleepJob")
        assertTrue(timer.isActive)
        leaves(bruno)
        assertFalse(timer.isActive)
        assertNull(of<Any?>(own, "sleepInfo"))
    }
}
