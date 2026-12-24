// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.requests

import dev.lelonio.square.data.AccountLocalDataFixture
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The heart of what stays on screen and what goes: «is it the same person?». */
class SameSignInTest {
    private val account = AccountLocalDataFixture()
    private val same = SameSignIn()

    @Test fun theNetworkGoingAndComingBackIsTheSamePerson() = runTest {
        val online = account.connect("a")
        assertFalse("nobody was there before", same.still(online))
        account.nativeReady = false
        val local = account.accounts.capture()!!
        assertNotSame(online, local)
        assertTrue(same.still(local))
        assertTrue(same.holds(online))
        account.nativeReady = true
        check(account.accounts.verifyNativeAccount())
        assertTrue(same.still(account.accounts.capture()))
    }

    /** With nobody in between: whoever compares only «is there somebody» would show A's pages to B. */
    @Test fun anotherAccountIsNotEvenWithNobodyInBetween() = runTest {
        val a = account.connect("a")
        same.still(a)
        val b = account.connect("b")
        assertFalse(same.still(b))
        assertFalse(same.holds(a))
        assertTrue(same.holds(b))
        assertFalse("nor the first again", same.still(a))
    }

    @Test fun theSameAccountSignedInAgainIsAnotherSignIn() = runTest {
        same.still(account.connect("a"))
        assertFalse(same.still(account.connect("a")))
    }

    @Test fun nobodyIsNeverTheSame() = runTest {
        val a = account.connect("a")
        assertEquals(listOf(false, false, false, false, false, true), listOf(null, null, a, null, a, a).map { same.still(it) })
    }
}
