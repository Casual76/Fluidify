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
            override fun createSocket(): java.net.Socket = UnixSocket(address)
            override fun createSocket(host: String, port: Int): java.net.Socket = error("Unexpected DNS socket")
            override fun createSocket(host: String, port: Int, local: java.net.InetAddress, localPort: Int): java.net.Socket =
                error("Unexpected DNS socket")
            override fun createSocket(host: java.net.InetAddress, port: Int): java.net.Socket = error("Unexpected IP socket")
            override fun createSocket(host: java.net.InetAddress, port: Int, local: java.net.InetAddress, localPort: Int): java.net.Socket =
                error("Unexpected IP socket")
        })
        .connectTimeout(5, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    override fun connect(port: Int, onText: (String) -> Unit, onClosed: (Throwable?) -> Unit): SoloistChannel {
        val request = Request.Builder().url("ws://127.0.0.1:$port").build()
        val socket = client.newWebSocket(request, object : WebSocketListener() {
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

    private class UnixSocket(private val address: android.net.LocalSocketAddress) : java.net.Socket() {
        private val socket = android.net.LocalSocket()
        @Volatile private var closed = false
        private var readTimeout = 0

        override fun connect(endpoint: java.net.SocketAddress?, timeout: Int) {
            socket.connect(address)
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
}
