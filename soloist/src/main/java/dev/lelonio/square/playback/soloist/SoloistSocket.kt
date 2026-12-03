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
 * The real connector: OkHttp to `ws://127.0.0.1:<port>`, loopback only.
 *
 * Soloist's API has no authentication (Spotify's documentation says so): any
 * app on the phone could connect to the port. The port is random, nothing
 * secret passes on it, and that is all that can be done without Spotify
 * (risk R5 of the plan).
 */
class OkHttpConnector(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build(),
) : SoloistConnector {
    override fun connect(port: Int, onText: (String) -> Unit, onClosed: (Throwable?) -> Unit): SoloistChannel {
        require(port in 1..65535)
        val request = Request.Builder().url("ws://127.0.0.1:$port").build()
        val socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) = onText(text)
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = onClosed(null)
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = onClosed(t)
        })
        return object : SoloistChannel {
            override fun send(text: String) = socket.send(text)
            override fun close() {
                socket.close(1000, null)
            }
        }
    }
}
