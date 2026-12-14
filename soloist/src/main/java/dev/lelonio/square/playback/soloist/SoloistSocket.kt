// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/** A connection to Soloist's local WebSocket. */
interface SoloistChannel {
    fun send(text: String): Boolean
    fun close()
}

/** Opens [SoloistChannel]s; the engine is given a fake one in tests. */
fun interface SoloistConnector {
    fun connect(port: Int, onText: (String) -> Unit, onClosed: (Throwable?) -> Unit): SoloistChannel

    /**
     * As [connect], with [onOpen] once Soloist has answered the WebSocket
     * handshake: an attempt and an open channel are two different lines in the
     * log (14/12: on the S25 every attempt was logged as «opened», though none
     * was). A connector that opens at once says so as soon as it returns.
     */
    fun connect(port: Int, onOpen: () -> Unit, onText: (String) -> Unit, onClosed: (Throwable?) -> Unit): SoloistChannel =
        connect(port, onText, onClosed).also { onOpen() }

    /** An earlier connect still waits ([BoundedConnect]): a new one now would only fail at once. */
    val busy: Boolean get() = false
}

/**
 * A blocking connect given a deadline, one at a time. Android's LocalSocket
 * has no connect timeout: to a listener that is alive and never served (its
 * queue full) it waits for ever, and on 14/12 that is how the app stopped
 * even trying. Here the connect runs on a thread of its own; past [timeoutMs]
 * the caller gets a [java.net.SocketTimeoutException] and [abandon] closes
 * the socket. While an abandoned connect still waits no other is started, so
 * at most one thread is ever left waiting (it ends with Soloist's listener).
 */
class BoundedConnect(private val timeoutMs: Long) {
    private val pending = java.util.concurrent.atomic.AtomicBoolean(false)

    /** A connect is still waiting, its own or an abandoned one. */
    val busy: Boolean get() = pending.get()

    fun run(connect: () -> Unit, abandon: () -> Unit) {
        if (!pending.compareAndSet(false, true)) throw java.io.IOException("an earlier connection to Soloist is still waiting")
        val done = java.util.concurrent.CountDownLatch(1)
        val failure = java.util.concurrent.atomic.AtomicReference<Throwable?>()
        val worker = Thread({
            try {
                connect()
            } catch (t: Throwable) {
                failure.set(t)
            } finally {
                pending.set(false)
                done.countDown()
            }
        }, "soloist-control-connect").apply { isDaemon = true }
        worker.start()
        val finished = try {
            done.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (interrupted: InterruptedException) {
            // The caller gives up (OkHttp's call cancelled): the socket goes, so the worker ends too.
            runCatching(abandon)
            Thread.currentThread().interrupt()
            throw java.io.InterruptedIOException("the control connection was interrupted").apply { initCause(interrupted) }
        }
        if (!finished) {
            runCatching(abandon)
            throw java.net.SocketTimeoutException("Soloist did not take the control connection in $timeoutMs ms")
        }
        failure.get()?.let { throw it as? java.io.IOException ?: java.io.IOException(it) }
    }
}

/**
 * OkHttp does the WebSocket framing over an Android Unix-domain socket.
 * The URL is only used to construct the HTTP handshake. No TCP socket or proxy is used.
 */
class PrivateSocketConnector(home: java.io.File) : SoloistConnector {
    private val address = android.net.LocalSocketAddress(
        java.io.File(home, SoloistArgs.CONTROL_SOCKET).path,
        android.net.LocalSocketAddress.Namespace.FILESYSTEM,
    )
    private val client = OkHttpClient.Builder()
        .proxy(java.net.Proxy.NO_PROXY)
        .socketFactory(object : javax.net.SocketFactory() {
            override fun createSocket(): java.net.Socket = UnixSocket(address, bounded)
            override fun createSocket(host: String, port: Int): java.net.Socket = error("Unexpected DNS socket")
            override fun createSocket(host: String, port: Int, local: java.net.InetAddress, localPort: Int): java.net.Socket =
                error("Unexpected DNS socket")
            override fun createSocket(host: java.net.InetAddress, port: Int): java.net.Socket = error("Unexpected IP socket")
            override fun createSocket(host: java.net.InetAddress, port: Int, local: java.net.InetAddress, localPort: Int): java.net.Socket =
                error("Unexpected IP socket")
        })
        .connectTimeout(CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
        // The handshake's answer: OkHttp sets no read timeout on the WebSocket once it is open.
        .readTimeout(HANDSHAKE_TIMEOUT_S, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()
    private val bounded = BoundedConnect(CONNECT_TIMEOUT_S * 1000)

    override val busy: Boolean get() = bounded.busy

    override fun connect(port: Int, onText: (String) -> Unit, onClosed: (Throwable?) -> Unit): SoloistChannel =
        connect(port, {}, onText, onClosed)

    override fun connect(port: Int, onOpen: () -> Unit, onText: (String) -> Unit, onClosed: (Throwable?) -> Unit): SoloistChannel {
        val request = Request.Builder().url("ws://127.0.0.1:$port").build()
        val socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) = onOpen()
            override fun onMessage(webSocket: WebSocket, text: String) = onText(text)
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                onClosed(null)
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = onClosed(null)
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = onClosed(t)
        })
        return object : SoloistChannel {
            override fun send(text: String) = socket.send(text)
            override fun close() = socket.cancel()
        }
    }

    private class UnixSocket(
        private val address: android.net.LocalSocketAddress,
        private val bounded: BoundedConnect,
    ) : java.net.Socket() {
        private val socket = android.net.LocalSocket()
        @Volatile private var closed = false
        private var readTimeout = 0

        override fun connect(endpoint: java.net.SocketAddress?, timeout: Int) {
            bounded.run(connect = { socket.connect(address) }, abandon = { close() })
            if (socket.peerCredentials.uid != android.os.Process.myUid()) {
                close()
                throw java.io.IOException("unexpected Soloist socket owner")
            }
            socket.soTimeout = readTimeout
        }
        override fun getInputStream(): java.io.InputStream = socket.inputStream
        override fun getOutputStream(): java.io.OutputStream = socket.outputStream
        override fun setSoTimeout(timeout: Int) {
            readTimeout = timeout
            if (socket.isConnected) socket.soTimeout = timeout
        }
        override fun getSoTimeout(): Int = readTimeout
        override fun isConnected(): Boolean = socket.isConnected
        override fun isClosed(): Boolean = closed
        override fun close() {
            closed = true
            socket.close()
        }
    }

    companion object {
        const val CONNECT_TIMEOUT_S = 5L
        const val HANDSHAKE_TIMEOUT_S = 10L
    }
}
