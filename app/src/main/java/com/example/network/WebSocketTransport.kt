package com.example.network

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

interface SocketSession {
    fun send(text: String): Boolean
    fun close(code: Int = 1000, reason: String = "Client disconnected")
    fun cancel()
}

interface SocketListener {
    fun onOpen(handshakeRttMs: Long)
    fun onMessage(text: String)
    fun onClosed(code: Int, reason: String)
    fun onFailure(errorMessage: String)
}

interface WebSocketTransport {
    fun connect(url: String, listener: SocketListener): SocketSession
}

class OkHttpWebSocketTransport(
    private val client: OkHttpClient = defaultClient()
) : WebSocketTransport {

    override fun connect(url: String, listener: SocketListener): SocketSession {
        val startMs = System.nanoTime() / 1_000_000L
        val request = Request.Builder().url(url).build()

        val ws = client.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    val elapsed = ((System.nanoTime() / 1_000_000L) - startMs).coerceAtLeast(1L)
                    listener.onOpen(elapsed)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    listener.onMessage(text)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, reason)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    listener.onClosed(code, reason)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    val msg = t.message?.take(120) ?: response?.message ?: "Network error"
                    listener.onFailure(msg)
                }
            }
        )

        return object : SocketSession {
            override fun send(text: String): Boolean = ws.send(text)
            override fun close(code: Int, reason: String) {
                ws.close(code, reason)
            }
            override fun cancel() {
                ws.cancel()
            }
        }
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }
}
