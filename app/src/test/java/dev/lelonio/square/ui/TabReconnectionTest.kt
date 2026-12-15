package dev.lelonio.square.ui

import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class TabReconnectionTest {
    @Test fun aQuickNewSessionCancelsTheOldFailureButARealFailureRemainsReachable() = runTest {
        val states = mutableListOf<String>()
        fun connect() = launch {
            waitForProfileConnection(true, false, false) { states += "connecting" }
            states += "retry"
        }
        val old = connect()
        advanceTimeBy(800)
        old.cancel()
        advanceUntilIdle()
        assertEquals(listOf("connecting"), states)
        connect()
        advanceUntilIdle()
        assertEquals(listOf("connecting", "connecting", "retry"), states)
        val now = currentTime
        waitForProfileConnection(true, true, false) { fail("manual offline") }
        waitForProfileConnection(true, false, true) { fail("confirmed offline") }
        assertEquals(now, currentTime)
    }
}
