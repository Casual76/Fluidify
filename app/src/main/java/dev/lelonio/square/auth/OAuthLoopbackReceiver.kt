package dev.lelonio.square.auth

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// Playback and Web API OAuth share one registered port. A replacement must wait
// for the previous owner's finally/close, including cancellation before accept.
private val oauthListenerOwner = Mutex()

internal suspend fun <T> withOAuthLoopbackReceiver(
    port: Int,
    doneMessage: String,
    block: suspend (OAuthLoopbackReceiver) -> T,
): T = oauthListenerOwner.withLock {
    withContext(Dispatchers.IO) {
        OAuthLoopbackReceiver(port, doneMessage).use { block(it) }
    }
}

/**
 * Waits for the one request that matters, IPv4 loopback only. Cancellation
 * closes both accept and peer reads.
 *
 * C12, from Square 1ba78d02: browsers often open a spare connection ahead of
 * the real one and send nothing on it, and ask for `/favicon.ico` beside the
 * page. Taking the first connection as the redirect left this reading a socket
 * that would never speak while the real request waited behind it, and the
 * browser stood still on 127.0.0.1. Each connection now has a few seconds to
 * say something, anything but `/login` is answered and closed, and only the
 * redirect ends the wait.
 */
internal class OAuthLoopbackReceiver(
    port: Int,
    doneMessage: String,
    private val onAccept: () -> Unit = {},
    private val requestTimeoutMs: Int = REQUEST_TIMEOUT_MS,
    /** The whole wait, however many connections come and go in it. */
    private val redirectTimeoutMs: Int = REDIRECT_TIMEOUT_MS,
) : AutoCloseable {
    private val lock = Any()
    private var closed = false
    private var browserDismissed = false
    private var redirectReceived = false
    private var peer: Socket? = null
    private val server = ServerSocket().also {
        try {
            it.reuseAddress = true
            // A backlog of several, so a browser's spare connections queue
            // rather than being refused.
            it.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), BACKLOG)
        } catch (error: Exception) {
            runCatching { it.close() }
            throw error
        }
    }
    val boundPort: Int = server.localPort
    val redirectUri = "http://127.0.0.1:$boundPort/login"
    private val response = buildString {
        // Readable on a phone, and dark when the phone is: it was a line of tiny black letters on white (G3-33).
        val page = "<!DOCTYPE html><html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
            "<meta name=\"color-scheme\" content=\"light dark\"><title>Fluidify</title></head>" +
            "<body style=\"margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;" +
            "text-align:center;font:600 22px/1.4 system-ui,sans-serif\"><p style=\"margin:24px\">$doneMessage</p></body></html>"
        append("HTTP/1.1 200 OK\r\n")
        append("Content-Type: text/html; charset=utf-8\r\n")
        append("Content-Length: ${page.toByteArray(Charsets.UTF_8).size}\r\n")
        append("Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n")
        append(page)
    }

    /**
     * The target of the redirect to `/login`. With [expectedState], one whose
     * `state` is not that one is answered 404 and the wait goes on: another
     * app on the phone reaching this port cannot end the sign-in.
     */
    suspend fun awaitRequest(expectedState: String? = null, returnScheme: String? = null): String = withContext(Dispatchers.IO) {
        // This second redirect signals Auth Tab to close. Spotify only sees the HTTP URI.
        val answer = if (returnScheme == null) response else
            "HTTP/1.1 302 Found\r\nLocation: $returnScheme://complete\r\n" +
                "Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        suspendCancellableCoroutine { continuation ->
            // Registered before any blocking I/O. The cancelling caller closes
            // sockets directly; it need not wait for an IO dispatcher thread.
            continuation.invokeOnCancellation { close() }
            try {
                continuation.resume(readRequest(expectedState, answer))
            } catch (error: Exception) {
                continuation.resumeWithException(
                    if (synchronized(lock) { browserDismissed }) SpotifyOAuth.BrowserDismissed() else error,
                )
            }
        }
    }

    fun dismissBrowser() {
        synchronized(lock) {
            if (closed || redirectReceived) return
            browserDismissed = true
        }
        close()
    }

    /** The redirect's target, however many other connections come first; see the class. */
    private fun readRequest(expectedState: String?, answer: String): String {
        // One deadline for the whole wait. Given afresh to every accept, a
        // stream of connections (a browser retrying, anything else on the
        // phone) kept the port open and the sign-in waiting for ever.
        val deadline = elapsedMillis() + redirectTimeoutMs
        while (true) {
            val left = deadline - elapsedMillis()
            if (left <= 0) throw java.net.SocketTimeoutException("OAuth redirect did not arrive")
            server.soTimeout = left.toInt()
            val socket = server.accept()
            val accepted = synchronized(lock) {
                if (closed) false else { peer = socket; true }
            }
            if (!accepted) {
                socket.close()
                throw SocketException("OAuth receiver closed")
            }
            try {
                serve(socket, deadline, expectedState, answer)?.let { return it }
            } finally {
                synchronized(lock) { if (peer === socket) peer = null }
                socket.close()
            }
        }
    }

    /** The target if [socket] carried the redirect; null for anything else, answered or let go. */
    private fun serve(socket: Socket, deadline: Long, expectedState: String?, answer: String): String? {
        val requestDeadline = minOf(deadline, elapsedMillis() + requestTimeoutMs)
        onAccept()
        val line = try {
            readRequestLine(socket, requestDeadline)
        } catch (error: java.io.IOException) {
            // Closed by cancellation: that is the answer. A silent or broken
            // spare connection is not; the next one may be the redirect.
            if (synchronized(lock) { closed }) throw error
            null
        } ?: return null
        // "GET /login?code=...&state=... HTTP/1.1"
        val target = line.split(' ').getOrNull(1) ?: return null
        val path = target.substringBefore('?')
        if (!line.startsWith("GET ") || path != "/login" ||
            (expectedState != null && queryParameter(target, "state") != expectedState)
        ) {
            socket.getOutputStream().writer(Charsets.UTF_8).apply { write(NOT_FOUND); flush() }
            return null
        }
        synchronized(lock) {
            if (closed || browserDismissed) throw SocketException("OAuth receiver closed")
            redirectReceived = true
        }
        // Spotify already delivered the callback. A browser leaving before reading
        // the response must not prevent the code exchange.
        runCatching { socket.getOutputStream().writer(Charsets.UTF_8).apply { write(answer); flush() } }
        return target
    }

    /**
     * The first line of a request, at most [MAX_REQUEST_LINE] bytes; null when
     * it is longer, or the peer closed before ending it. `readLine()` had no
     * limit: anything on the phone could feed it an endless line.
     */
    private fun readRequestLine(socket: Socket, deadline: Long): String? {
        val input = socket.getInputStream()
        val bytes = java.io.ByteArrayOutputStream()
        while (true) {
            val left = deadline - elapsedMillis()
            if (left <= 0) return null
            socket.soTimeout = left.toInt()
            val b = input.read()
            if (b == -1) return null
            if (b == '\n'.code) break
            if (bytes.size() >= MAX_REQUEST_LINE) return null
            bytes.write(b)
        }
        return bytes.toString(Charsets.UTF_8.name()).removeSuffix("\r")
    }

    private fun elapsedMillis(): Long = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime())

    /** Null when absent or malformed (a bad `%` escape is not a reason to fail the wait). */
    private fun queryParameter(target: String, name: String): String? = runCatching {
        target.substringAfter('?', "").split('&').firstNotNullOfOrNull { pair ->
            val key = pair.substringBefore('=')
            if (java.net.URLDecoder.decode(key, "UTF-8") != name) null
            else java.net.URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8")
        }
    }.getOrNull()

    override fun close() {
        val active = synchronized(lock) {
            if (closed) return
            closed = true
            peer.also { peer = null }
        }
        runCatching { server.close() }
        runCatching { active?.close() }
    }

    private companion object {
        const val REDIRECT_TIMEOUT_MS = 5 * 60 * 1000

        /** How long a connection may stay silent before it is let go. */
        const val REQUEST_TIMEOUT_MS = 5_000

        const val BACKLOG = 8

        /** A redirect's request line is a few hundred bytes; this is room and to spare. */
        const val MAX_REQUEST_LINE = 8 * 1024

        const val NOT_FOUND = "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
    }
}
