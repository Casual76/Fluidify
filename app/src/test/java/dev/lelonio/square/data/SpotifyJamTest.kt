// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** S7 review, points 2 and 7: the Jam's requests, bound to the account, with fixed labels. Never contacts Spotify. */
@RunWith(RobolectricTestRunner::class)
class SpotifyJamTest {
    private val fixture = AccountLocalDataFixture()
    private val asked = mutableListOf<String>()

    private val session = """{"session_id":"s1","join_session_token":"AbCdEf123456","session_owner_id":"u1",
        "is_session_owner":true,"session_members":[{"id":"u1","display_name":"A"},{"id":"u2","display_name":"B"}]}"""

    @After
    fun tearDown() {
        SpotifyJam.reset()
        SpotifyJam.transport = SpotifyJam.Transport { _, _, _, _, _, _ -> null }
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
        assertTrue(SpotifyJam.failed.value)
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
    fun `signed out or offline, nothing is asked and the button says it failed`() = runTest {
        fixture.connect()
        fixture.logout()
        answer(session)
        assertFalse(SpotifyJam.start(fixture.accounts, "device-1"))
        assertTrue(asked.isEmpty())
        assertTrue(SpotifyJam.failed.value)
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

    @Test
    fun `reset forgets the Jam`() = runTest {
        fixture.connect()
        answer(session)
        SpotifyJam.start(fixture.accounts, "device-1")
        SpotifyJam.reset()
        assertNull(SpotifyJam.session.value)
    }
}
