// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

import android.app.Application
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** S7 review, points 2 and 7: the Jam's requests, bound to the account, with fixed labels. Never contacts Spotify. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SpotifyJamTest {
    private val fixture = AccountLocalDataFixture()
    private val asked = mutableListOf<String>()

    private val session = """{"session_id":"s1","join_session_token":"AbCdEf123456","session_owner_id":"u1",
        "is_session_owner":true,"session_members":[{"id":"u1","display_name":"A"},{"id":"u2","display_name":"B"}]}"""

    private val realDeviceCheck = SpotifyJam.confirmedDevice

    @Before
    fun setup() {
        SpotifyJam.reset()
        SpotifyJam.confirmedDevice = { true }
    }

    @After
    fun tearDown() {
        SpotifyJam.reset()
        SpotifyJam.transport = null
        SpotifyJam.confirmedDevice = realDeviceCheck
    }

    private fun answer(body: String?, during: suspend () -> Unit = {}) {
        SpotifyJam.transport = SpotifyJam.Transport { _, _, label, method, _, _ ->
            asked += "$label $method"
            during()
            body
        }
    }

    @Test
    fun `each request goes with its fixed label, never the token or the session`() = runTest {
        fixture.connect()
        answer(session)
        assertTrue(SpotifyJam.join(fixture.accounts, "AbCdEf123456", "device-1"))
        assertTrue(SpotifyJam.leave(fixture.accounts))
        assertEquals(listOf("join POST", "leave POST"), asked)
        assertFalse(asked.any { "AbCdEf123456" in it || "s1" in it })
    }

    @Test
    fun `an answer that arrives for an account that changed meanwhile is dropped`() = runTest {
        fixture.connect("account-a")
        answer(session) { fixture.connect("account-b") }
        assertFalse(SpotifyJam.start(fixture.accounts, "device-1"))
        assertNull(SpotifyJam.session.value)
        assertFalse(SpotifyJam.failed.value)
    }

    @Test
    fun `a Jam of another account is forgotten at the next request`() = runTest {
        fixture.connect("account-a")
        answer(session)
        assertTrue(SpotifyJam.start(fixture.accounts, "device-1"))
        assertEquals("s1", SpotifyJam.session.value?.id)
        fixture.connect("account-b")
        answer(null)
        SpotifyJam.refresh(fixture.accounts)
        assertNull(SpotifyJam.session.value)
    }

    @Test
    fun `signed out or offline nothing is asked and Jam stays clear`() = runTest {
        fixture.connect()
        fixture.logout()
        answer(session)
        assertFalse(SpotifyJam.start(fixture.accounts, "device-1"))
        assertTrue(asked.isEmpty())
        assertFalse(SpotifyJam.failed.value)
        assertFalse(SpotifyJam.busy.value)
    }

    @Test
    fun `a request that fails leaves no Jam, «no Jam» is an answer`() = runTest {
        fixture.connect()
        answer(null)
        assertFalse(SpotifyJam.start(fixture.accounts, "device-1"))
        assertNull(SpotifyJam.session.value)
        answer("")
        SpotifyJam.refresh(fixture.accounts)
        assertNull(SpotifyJam.session.value)
        assertEquals("current GET", asked.last())
    }

    @Test fun reconnectingTheSameLoginKeepsBothWaysOutEvenWithoutSoloist() = runTest {
        fixture.connect()
        for (host in listOf(true, false)) {
            SpotifyJam.confirmedDevice = { true }
            answer(if (host) session else session.replace("true", "false"))
            if (host) assertTrue(SpotifyJam.start(fixture.accounts, "device-1"))
            else assertTrue(SpotifyJam.join(fixture.accounts, "AbCdEf123456", "device-1"))
            val before = checkNotNull(fixture.accounts.captureOnline())
            fixture.nativeReady = false
            assertNull(fixture.accounts.captureOnline())
            fixture.nativeReady = true
            assertTrue(fixture.accounts.verifyNativeAccount())
            val after = checkNotNull(fixture.accounts.captureOnline())
            assertTrue(before !== after && before.binding == after.binding)
            SpotifyJam.confirmedDevice = { false }
            answer(null)
            SpotifyJam.refresh(fixture.accounts)
            assertEquals(host, SpotifyJam.session.value?.ownedByMe)
            answer("")
            if (host) assertTrue(SpotifyJam.end(fixture.accounts)) else assertTrue(SpotifyJam.leave(fixture.accounts))
            assertEquals(if (host) "end DELETE" else "leave POST", asked.last())
        }
    }

    @Test fun anIncompleteRefreshKeepsTheWayOutAfterPlaybackMovesAway() = runTest {
        fixture.connect()
        answer(session)
        assertTrue(SpotifyJam.start(fixture.accounts, "device-1"))
        SpotifyJam.confirmedDevice = { false }
        for (partial in listOf("""{"session_id":"s1"}""", """{"session_id":"s1","join_session_token":"abc"}""")) {
            answer(partial)
            SpotifyJam.refresh(fixture.accounts)
            assertEquals(true, SpotifyJam.session.value?.ownedByMe)
        }
        answer("")
        assertTrue(SpotifyJam.end(fixture.accounts))
        assertEquals("end DELETE", asked.last())
        assertNull(SpotifyJam.session.value)
    }

    @Test fun aGuestCanStillLeaveAfterBadJsonButAnExplicitAbsenceClearsTheJam() = runTest {
        fixture.connect()
        val guest = session.replace("true", "false")
        answer(guest)
        assertTrue(SpotifyJam.join(fixture.accounts, "AbCdEf123456", "device-1"))
        answer("{")
        SpotifyJam.refresh(fixture.accounts)
        answer("")
        assertTrue(SpotifyJam.leave(fixture.accounts))
        assertEquals("leave POST", asked.last())
        answer(guest)
        SpotifyJam.refresh(fixture.accounts)
        assertEquals("s1", SpotifyJam.session.value?.id)
        answer("")
        SpotifyJam.refresh(fixture.accounts)
        assertNull(SpotifyJam.session.value)
    }

    @Test
    fun `reset forgets the Jam`() = runTest {
        fixture.connect()
        answer(session)
        SpotifyJam.start(fixture.accounts, "device-1")
        SpotifyJam.reset()
        assertNull(SpotifyJam.session.value)
    }
    @Test
    fun lateLeaveCannotClearTheNextAccountsJam() = runTest {
        fixture.connect("account-a")
        answer(session)
        assertTrue(SpotifyJam.start(fixture.accounts, "device-1"))
        answer("") {
            fixture.connect("account-b")
            SpotifyJam.reset()
            answer(session.replace("s1", "s2"))
            assertTrue(SpotifyJam.start(fixture.accounts, "device-2"))
        }
        assertFalse(SpotifyJam.leave(fixture.accounts))
        assertEquals("s2", SpotifyJam.session.value?.id)
        assertFalse(SpotifyJam.failed.value)
    }

    @Test
    fun staleQrAndUnknownSoloistDoNotSend() = runTest {
        fixture.connect("account-a")
        val scannedFor = requireNotNull(fixture.accounts.captureOnline())
        fixture.connect("account-b")
        answer(session)
        assertFalse(SpotifyJam.join(fixture.accounts, "AbCdEf123456", "device-1", scannedFor))
        SpotifyJam.confirmedDevice = { false }
        assertFalse(SpotifyJam.start(fixture.accounts, "device-1"))
        assertTrue(asked.isEmpty())
    }

}
