// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.offline

import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.auth.SpotifyOAuth
import dev.lelonio.square.data.KeptPagesStore
import dev.lelonio.square.data.SpotifyApi
import dev.lelonio.square.data.UserDto
import dev.lelonio.square.testing.EnginePages
import dev.lelonio.square.testing.GatewayPages
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.testing.StillKeys
import java.io.File
import java.io.IOException
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The personal key connected with 2.0.1, on the day of the update: it goes on by itself, or that is said once. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = SquareApplication::class,
    shadows = [SignedInApp::class, EnginePages::class, GatewayPages::class, StillKeys::class])
class KeptKeyPhoneTest {
    private lateinit var phone: PagesPhone
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()
    private val key get() = phone.model.webApi.value
    private val asked = AtomicInteger()
    private val read = AtomicInteger()
    private fun name() = phone.ready?.displayName

    @Before fun prepare() {
        File(app.noBackupFilesDir, KeptPagesStore.DIR_NAME).deleteRecursively()
        phone = PagesPhone(app)
        // As 2.0.1 left it: the application, its token, the name it read with it. And nothing that says whose.
        app.getSharedPreferences("web", 0).edit().clear().putString("client_id", "client").commit()
        app.getSharedPreferences("empty-web", 0).edit().clear().putString("access_token", "kept").putString("refresh_token", "kept")
            .putLong("expires_at", 1_000_000).putString("scope", SpotifyOAuth.WEB_API_SCOPES.joinToString(" ")).commit()
        app.preferences.setLastProfile("The name the key had read", null)
        SignedInApp.webAnswers = Proxy.newProxyInstance(SpotifyApi::class.java.classLoader, arrayOf(SpotifyApi::class.java)) { _, method, _ ->
            read.incrementAndGet()
            if (method.name == "me") UserDto(id = "alba", displayName = "Alba Rossi") else error("no ${method.name} in this test")
        } as SpotifyApi
    }
    @After fun clear() {
        phone.dispose()
        SignedInApp.webAnswers = null
        SignedInApp.whoseIs = { throw IOException("no Spotify in this test") }
    }
    private fun spotifySays(answer: () -> String) { SignedInApp.whoseIs = { asked.incrementAndGet(); answer() } }
    private fun start() { phone.signIn("alba"); phone.open(); phone.settle(30) }

    @Test fun oursGoesOnByItselfWithTheNameToo() {
        spotifySays { assertEquals("nothing read before the answer", 0, read.get()); "alba" }
        phone.signIn("alba"); phone.drop(); phone.open(); phone.settle(20)
        assertFalse(key.connected)
        assertEquals("not a word of what the key had read, until it is known whose it is", "", name().orEmpty())
        phone.connect()
        phone.until("the key") { key.connected && name() == "Alba Rossi" }
        assertNull(key.error); assertFalse(key.expired || key.incomplete)
        phone.close(); phone.connect(); phone.open(); phone.settle(30)
        assertTrue(key.connected)
        assertEquals("asked once", 1, asked.get())
    }

    @Test fun anotherOnesIsNotUsedAndSaidOnce() {
        spotifySays { "bruno" }
        start()
        phone.until("said") { key.expired }
        assertFalse(key.connected)
        assertEquals(app.getString(R.string.wf_i10_identity_mismatch), key.error)
        phone.model.dismissWebApiExpiry()
        repeat(3) { phone.drop(); phone.settle(6); phone.connect(); phone.settle(10) }
        assertFalse(key.expired)
        phone.close(); phone.connect(); phone.open(); phone.settle(30)
        assertFalse("not at every start", key.expired || key.connected)
        assertEquals(1, asked.get())
        assertEquals("nothing was ever read with it", 0, read.get())
        assertEquals("", name().orEmpty())
    }

    @Test fun aNetworkThatFailsSaysNothingAndIsAskedAgain() {
        spotifySays { if (asked.get() == 1) throw IOException("no answer") else "alba" }
        start()
        phone.until("the first time") { asked.get() == 1 }
        phone.settle(10)
        assertFalse(key.connected || key.expired)
        phone.model.refresh(); phone.until("the second") { key.connected }
    }

    @Test fun refusedIsSaidOnce() {
        spotifySays { throw SpotifyOAuth.IdentityRefused(403) }
        start()
        phone.until("said") { key.expired }
        phone.model.dismissWebApiExpiry()
        phone.close(); phone.connect(); phone.open(); phone.settle(30)
        phone.until("asked again, and nothing said") { asked.get() == 2 }
        phone.settle(10)
        assertFalse(key.expired || key.connected)
        assertEquals(app.getString(R.string.wf_i10_identity_verify), key.error)
        assertEquals(0, read.get())
    }
}
