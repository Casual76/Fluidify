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
) : AutoCloseable {
    private val lock = Any()
    private var closed = false
    private var peer: Socket? = null
    private val server = ServerSocket().also {
        try {
            it.reuseAddress = true
            // A backlog of several, so a browser's spare connections queue
            // rather than being refused.
            it.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), BACKLOG)
            it.soTimeout = REDIRECT_TIMEOUT_MS
        } catch (error: Exception) {
            runCatching { it.close() }
            throw error
        }
    }
    val boundPort: Int = server.localPort
    val redirectUri = "http://127.0.0.1:$boundPort/login"
    private val response = buildString {
        val page = "<html><body><h2>$doneMessage</h2></body></html>"
        append("HTTP/1.1 200 OK\r\n")
        append("Content-Type: text/html; charset=utf-8\r\n")
        append("Content-Length: ${page.toByteArray(Charsets.UTF_8).size}\r\n")
        append("Connection: close\r\n\r\n")
        append(page)
    }

    suspend fun awaitRequest(): String = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { continuation ->
            // Registered before any blocking I/O. The cancelling caller closes
            // sockets directly; it need not wait for an IO dispatcher thread.
            continuation.invokeOnCancellation { close() }
            try {
                continuation.resume(readRequest())
            } catch (error: Exception) {
                continuation.resumeWithException(error)
            }
        }
    }

    /** The redirect's target, however many other connections come first; see the class. */
    private fun readRequest(): String {
        while (true) {
            val socket = server.accept()
            val accepted = synchronized(lock) {
                if (closed) false else { peer = socket; true }
            }
            if (!accepted) {
                socket.close()
                throw SocketException("OAuth receiver closed")
            }
            try {
                serve(socket)?.let { return it }
            } finally {
                synchronized(lock) { if (peer === socket) peer = null }
                socket.close()
            }
        }
    }

    /** The target if [socket] carried the redirect; null for anything else, answered or let go. */
    private fun serve(socket: Socket): String? {
        socket.soTimeout = requestTimeoutMs
        onAccept()
        val line = try {
            socket.getInputStream().bufferedReader(Charsets.UTF_8).readLine()
        } catch (error: java.io.IOException) {
            // Closed by cancellation: that is the answer. A silent or broken
            // spare connection is not; the next one may be the redirect.
            if (synchronized(lock) { closed }) throw error
            null
        } ?: return null
        // "GET /login?code=...&state=... HTTP/1.1"
        val target = line.split(' ').getOrNull(1) ?: return null
        val writer = socket.getOutputStream().writer(Charsets.UTF_8)
        if (!target.startsWith("/login")) {
            writer.apply { write(NOT_FOUND); flush() }
            return null
        }
        writer.apply { write(response); flush() }
        return target
    }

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

        const val NOT_FOUND = "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
    }
}
