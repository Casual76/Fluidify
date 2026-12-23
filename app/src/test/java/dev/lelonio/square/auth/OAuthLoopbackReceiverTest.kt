package dev.lelonio.square.auth

import java.net.Socket
import java.net.SocketException
import java.net.BindException
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

/** Real loopback sockets: no browser, Spotify, Android runtime or fixed production port. */
class OAuthLoopbackReceiverTest {
    @Test fun cancellationDuringAcceptReleasesPortAndPublishesNothing() = runBlocking {
        val receiver = OAuthLoopbackReceiver(0, "Done")
        val port = receiver.boundPort
        val entered = CompletableDeferred<Unit>()
        var published = false
        val waiter = launch(Dispatchers.IO) {
            entered.complete(Unit)
            receiver.awaitRequest()
            published = true
        }
        try {
            entered.await()
            withTimeout(2_000) { waiter.cancelAndJoin() }
            assertFalse(published)
            OAuthLoopbackReceiver(port, "Next").use { assertEquals(port, it.boundPort) }
        } finally { receiver.close() }
    }

    @Test fun cancellationDuringPartialRequestClosesAcceptedPeerAndReleasesPort() = runBlocking {
        val accepted = CompletableDeferred<Unit>()
        val receiver = OAuthLoopbackReceiver(0, "Done", onAccept = { accepted.complete(Unit) })
        val waiter = launch(Dispatchers.IO) { receiver.awaitRequest(); fail("partial request published") }
        try {
            Socket("127.0.0.1", receiver.boundPort).use { browser ->
                browser.soTimeout = 2_000
                browser.getOutputStream().apply { write("GET /login?code=incomplete".toByteArray()); flush() }
                withTimeout(2_000) { accepted.await(); waiter.cancelAndJoin() }
                val peerClosed = try { browser.getInputStream().read() == -1 } catch (_: SocketException) { true }
                assertTrue("Cancellation must close the accepted socket too", peerClosed)
                OAuthLoopbackReceiver(receiver.boundPort, "Next").use { assertEquals(receiver.boundPort, it.boundPort) }
            }
        } finally { receiver.close() }
    }

    @Test fun replacementWaitsForCancelledOwnerBeforeBindingSamePort() = runBlocking {
        val port = CompletableDeferred<Int>()
        val cleanup = CompletableDeferred<Unit>()
        val releaseCleanup = CompletableDeferred<Unit>()
        val old = launch(Dispatchers.IO) {
            withOAuthLoopbackReceiver(0, "Old") { receiver ->
                port.complete(receiver.boundPort)
                try { awaitCancellation() }
                finally {
                    withContext(NonCancellable) { cleanup.complete(Unit); releaseCleanup.await() }
                }
            }
        }
        val bound = port.await()
        old.cancel()
        cleanup.await()
        val replacement = async(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            withOAuthLoopbackReceiver(bound, "New") { it.boundPort }
        }
        try {
            assertFalse("New bind must wait for the previous receiver's use/close", replacement.isCompleted)
            releaseCleanup.complete(Unit)
            withTimeout(2_000) { old.join(); assertEquals(bound, replacement.await()) }
        } finally { releaseCleanup.complete(Unit); old.cancelAndJoin(); replacement.cancelAndJoin() }
    }

    private fun redirect(port: Int, path: String = "/login?code=ok&state=expected"): String =
        Socket("127.0.0.1", port).use { browser ->
            browser.soTimeout = 3_000
            browser.getOutputStream().apply { write("GET $path HTTP/1.1\r\n\r\n".toByteArray()); flush() }
            browser.getInputStream().bufferedReader(Charsets.UTF_8).readText()
        }

    @Test fun anotherInstallationCannotTakeTheOccupiedPort() {
        val port = OAuthLoopbackReceiver(0, "First").use { first ->
            assertThrows(BindException::class.java) {
                OAuthLoopbackReceiver(first.boundPort, "Second").close()
            }
            first.boundPort
        }
        OAuthLoopbackReceiver(port, "Second").use { assertEquals(port, it.boundPort) }
    }

    @Test fun authTabReturnClosesOnlyTheRequestingCopyAndCarriesNoCallbackData() = runBlocking {
        for (packageName in listOf("dev.pampa.fluidify.e4", "dev.pampa.fluidify")) {
            OAuthLoopbackReceiver(0, "Done").use { receiver ->
                val target = async(Dispatchers.IO) {
                    receiver.awaitRequest(expectedState = "expected", returnScheme = SpotifyLoginBrowser.returnScheme(packageName))
                }
                try {
                    val other = withContext(Dispatchers.IO) {
                        redirect(receiver.boundPort, "/login?code=sample&state=other")
                    }
                    assertTrue(other.startsWith("HTTP/1.1 404"))
                    assertFalse(other.contains("Location:"))
                    assertFalse(target.isCompleted)
                    val response = withContext(Dispatchers.IO) { redirect(receiver.boundPort) }
                    assertTrue(response.startsWith("HTTP/1.1 302 Found\r\n"))
                    assertTrue(response.contains("\r\nLocation: $packageName.oauth://complete\r\n"))
                    assertFalse(response.contains("code="))
                    assertFalse(response.contains("state="))
                    receiver.dismissBrowser()
                    assertEquals("/login?code=ok&state=expected", withTimeout(2_000) { target.await() })
                } finally {
                    receiver.close()
                    target.cancelAndJoin()
                }
            }
        }
    }

    @Test fun partialRequestWithRegularBytesStillStopsAtItsDeadline() = runBlocking {
        OAuthLoopbackReceiver(0, "Done", requestTimeoutMs = 250, redirectTimeoutMs = 2_500).use { receiver ->
            val target = async(Dispatchers.IO) { receiver.awaitRequest(expectedState = "expected") }
            try {
                Socket("127.0.0.1", receiver.boundPort).use { slowPeer ->
                    val trickle = launch(Dispatchers.IO) {
                        while (isActive) {
                            if (runCatching { slowPeer.getOutputStream().write('x'.code) }.isFailure) break
                            delay(50)
                        }
                    }
                    try {
                        val response = withTimeout(2_000) { withContext(Dispatchers.IO) { redirect(receiver.boundPort) } }
                        assertTrue(response.startsWith("HTTP/1.1 200 OK"))
                        assertFalse(response.contains("Location:"))
                        // G3-33: at the phone's width and in the phone's theme, not a line of tiny black letters.
                        assertTrue(response.contains("width=device-width"))
                        assertTrue(response.contains("light dark"))
                    } finally { trickle.cancelAndJoin() }
                }
                assertEquals("/login?code=ok&state=expected", withTimeout(2_000) { target.await() })
            } finally { receiver.close(); target.cancelAndJoin() }
        }
    }

    // C12: a browser's spare connection that never speaks no longer holds the
    // real redirect behind it.
    @Test fun aSilentSpareConnectionDoesNotHoldUpTheRedirect() = runBlocking {
        val receiver = OAuthLoopbackReceiver(0, "Done", requestTimeoutMs = 300)
        val target = async(Dispatchers.IO) { receiver.awaitRequest() }
        try {
            withContext(Dispatchers.IO) {
                Socket("127.0.0.1", receiver.boundPort).use { _ ->
                    val response = redirect(receiver.boundPort)
                    assertTrue(response.startsWith("HTTP/1.1 200 OK\r\n"))
                }
            }
            assertEquals("/login?code=ok&state=expected", withTimeout(3_000) { target.await() })
        } finally { receiver.close(); target.cancelAndJoin() }
    }

    // C12: a spare connection closed without a word is not a failed sign-in.
    @Test fun aSpareConnectionClosedEmptyIsNotAFailure() = runBlocking {
        val receiver = OAuthLoopbackReceiver(0, "Done", requestTimeoutMs = 300)
        val target = async(Dispatchers.IO) { receiver.awaitRequest() }
        try {
            withContext(Dispatchers.IO) {
                Socket("127.0.0.1", receiver.boundPort).close()
                redirect(receiver.boundPort)
            }
            assertEquals("/login?code=ok&state=expected", withTimeout(3_000) { target.await() })
        } finally { receiver.close(); target.cancelAndJoin() }
    }

    // C12: the favicon beside the page is answered and the wait goes on.
    @Test fun anythingButLoginIsAnsweredAndTheWaitGoesOn() = runBlocking {
        val receiver = OAuthLoopbackReceiver(0, "Done")
        val target = async(Dispatchers.IO) { receiver.awaitRequest() }
        try {
            val favicon = withContext(Dispatchers.IO) { redirect(receiver.boundPort, "/favicon.ico") }
            assertTrue(favicon.startsWith("HTTP/1.1 404 Not Found\r\n"))
            assertFalse(target.isCompleted)
            withContext(Dispatchers.IO) { redirect(receiver.boundPort) }
            assertEquals("/login?code=ok&state=expected", withTimeout(3_000) { target.await() })
        } finally { receiver.close(); target.cancelAndJoin() }
    }

    // C12: a redirect with another state (another app on the phone) is
    // answered and ignored; the sign-in goes on waiting for its own.
    @Test fun aRedirectWithAnotherStateDoesNotEndTheWait() = runBlocking {
        val receiver = OAuthLoopbackReceiver(0, "Done")
        val target = async(Dispatchers.IO) { receiver.awaitRequest(expectedState = "expected") }
        try {
            val stranger = withContext(Dispatchers.IO) { redirect(receiver.boundPort, "/login?code=x&state=other") }
            assertTrue(stranger.startsWith("HTTP/1.1 404 Not Found\r\n"))
            val missing = withContext(Dispatchers.IO) { redirect(receiver.boundPort, "/login?code=x") }
            assertTrue(missing.startsWith("HTTP/1.1 404 Not Found\r\n"))
            assertFalse(target.isCompleted)
            withContext(Dispatchers.IO) { redirect(receiver.boundPort) }
            assertEquals("/login?code=ok&state=expected", withTimeout(3_000) { target.await() })
        } finally { receiver.close(); target.cancelAndJoin() }
    }

    // C12: one deadline for the whole wait. A steady trickle of silent
    // connections used to restart it with every accept, for ever.
    @Test fun aStreamOfConnectionsDoesNotStretchTheDeadline() = runBlocking {
        val receiver = OAuthLoopbackReceiver(0, "Done", requestTimeoutMs = 200, redirectTimeoutMs = 600)
        val trickle = launch(Dispatchers.IO) {
            while (isActive) {
                runCatching { Socket("127.0.0.1", receiver.boundPort).close() }
                delay(50)
            }
        }
        try {
            val failure = withTimeout(3_000) {
                runCatching { receiver.awaitRequest() }.exceptionOrNull()
            }
            assertTrue("expected a timeout, got $failure", failure is java.net.SocketTimeoutException)
        } finally { trickle.cancelAndJoin(); receiver.close() }
    }

    // C12: the request line is read up to a limit, not for as long as a peer
    // cares to send; the real redirect still gets through afterwards.
    @Test fun anEndlessRequestLineIsLetGo() = runBlocking {
        val receiver = OAuthLoopbackReceiver(0, "Done", requestTimeoutMs = 2_000)
        val target = async(Dispatchers.IO) { receiver.awaitRequest() }
        try {
            withContext(Dispatchers.IO) {
                runCatching {
                    Socket("127.0.0.1", receiver.boundPort).use { flood ->
                        flood.soTimeout = 2_000
                        flood.getOutputStream().apply { write(("GET /" + "a".repeat(20_000)).toByteArray()); flush() }
                        flood.getInputStream().read()
                    }
                }
                redirect(receiver.boundPort)
            }
            assertEquals("/login?code=ok&state=expected", withTimeout(3_000) { target.await() })
        } finally { receiver.close(); target.cancelAndJoin() }
    }

    @Test fun completedRedirectReturnsTargetAndServesUtf8Response() = runBlocking {
        val receiver = OAuthLoopbackReceiver(0, "Puoi tornare all’app")
        val target = async(Dispatchers.IO) { receiver.awaitRequest() }
        try {
            val response = withContext(Dispatchers.IO) {
                Socket("127.0.0.1", receiver.boundPort).use { browser ->
                    browser.soTimeout = 2_000
                    browser.getOutputStream().apply {
                        write("GET /login?code=ok&state=expected HTTP/1.1\r\n\r\n".toByteArray())
                        flush()
                    }
                    browser.getInputStream().bufferedReader(Charsets.UTF_8).readText()
                }
            }
            assertEquals("/login?code=ok&state=expected", withTimeout(2_000) { target.await() })
            assertTrue(response.startsWith("HTTP/1.1 200 OK\r\n"))
            assertTrue(response.contains("Puoi tornare all’app"))
            val body = response.substringAfter("\r\n\r\n")
            assertTrue(response.contains("Content-Length: ${body.toByteArray(Charsets.UTF_8).size}\r\n"))
        } finally { receiver.close(); target.cancelAndJoin() }
    }
}
