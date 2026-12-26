package dev.pampa.fluidify.wear.standalone

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.protocol.AccountState
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The watch signs out with the phone, and only then. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class WatchAuthTest {

    private lateinit var app: WearApp
    private lateinit var auth: WatchAuth
    private lateinit var prefs: StandalonePrefs

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        prefs = StandalonePrefs(app)
        auth = WatchAuth(app, app.link, prefs)
        keepCredential()
        prefs.username = "alice"
    }

    private fun keepCredential() {
        val file = auth.credentialsDir.resolve("reusable").resolve("credentials.json")
        file.parentFile!!.mkdirs()
        // Synthetic: a stored credential's shape, no real account or blob.
        file.writeText("""{"auth_type":1,"username":"alice","auth_data":"AQ=="}""")
    }

    @Test
    fun aKeptCredentialMeansSignedIn() {
        assertTrue(auth.hasCredential)
        assertEquals(AuthState.SIGNED_IN, WatchAuth(app, app.link, prefs).state.value)
    }

    @Test
    fun anEmptyCredentialFileIsNoCredential() {
        // C10: what an update killing the process mid-write used to leave behind.
        auth.credentialsDir.resolve("reusable").resolve("credentials.json").writeText("")
        assertFalse(auth.hasCredential)
    }

    @Test
    fun anEmptyObjectIsNoCredential() {
        auth.credentialsDir.resolve("reusable").resolve("credentials.json").writeText("{}")
        assertFalse(auth.hasCredential)
    }

    @Test
    fun thePhoneSigningOutDropsTheCredential() {
        auth.onAccount(AccountState(signedIn = false))
        assertFalse(auth.hasCredential)
        assertEquals(AuthState.SIGNED_OUT, auth.state.value)
        assertEquals(null, prefs.username)
    }

    @Test
    fun anotherAccountOnThePhoneDropsTheCredential() {
        auth.onAccount(AccountState(signedIn = true, username = "bob"))
        assertFalse(auth.hasCredential)
    }

    /** "Listen" on the headphones' prompt opened the last account's playlist. */
    @Test
    fun anotherAccountDoesNotResumeTheLastOnesPlaylist() {
        prefs.lastContext = "spotify:playlist:alice"
        prefs.lastContextLabel = "Corsa"
        auth.onAccount(AccountState(signedIn = true, username = "alice"))
        assertEquals("spotify:playlist:alice", prefs.lastContext)
        auth.onAccount(AccountState(signedIn = true, username = "bob"))
        assertEquals(null, prefs.lastContext)
        assertEquals("", prefs.lastContextLabel)
    }

    @Test
    fun theSameAccountKeepsIt() {
        auth.onAccount(AccountState(signedIn = true, username = "alice"))
        assertTrue(auth.hasCredential)
        assertEquals(AuthState.SIGNED_IN, auth.state.value)
    }

    private fun phoneSays(name: String?, session: String, at: Long) = app.link.accountSessions.accept(
        if (name == null) AccountState(false, null, at)
        else AccountState(true, name, at, session, dev.pampa.fluidify.wear.downloads.WatchDownloadAuthority.namespace(name)))

    /** "Continue on the watch", with the watch's credential still of who was there before. */
    @Test
    fun aPhoneOfAnotherAccountIsKnownForOne() {
        phoneSays("alice", "a-1", 1)
        assertFalse(auth.phoneIsAnothers)
        phoneSays("bob", "b-1", 2)
        assertTrue(auth.phoneIsAnothers)
        phoneSays(null, "", 3)
        assertTrue("nobody is in", auth.phoneIsAnothers)
        auth.credentialsDir.deleteRecursively()
        assertFalse("a watch of nobody's has nothing to compare", auth.phoneIsAnothers)
    }

    /** The phone refuses the account the watch knew it by, and says a moment later whose it is. */
    @Test
    fun afterARefusalOnlyTheSameAccountGoesOn() = kotlinx.coroutines.runBlocking {
        suspend fun ours(name: String, session: String, at: Long): Boolean {
            val refused = app.link.accountSessions.capture()
            val answer = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { auth.phoneIsStillOurs(refused) }
            assertFalse(answer.isCompleted)
            phoneSays(name, session, at)
            return answer.await()
        }
        phoneSays("alice", "a-1", 1)
        assertTrue("its app has started again", ours("alice", "a-2", 2))
        assertFalse(ours("bob", "b-1", 3))
    }

    @Test
    fun theDeviceIdNeverChanges() {
        val first = prefs.deviceId
        assertEquals(first, StandalonePrefs(app).deviceId)
        assertEquals(32, first.length)
    }
}
