package com.hisaabkitaab.app.data.remote

import com.hisaabkitaab.app.data.model.WsEventDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

enum class WsConnectionState {
    CONNECTING, CONNECTED, RECONNECTING
}

class GroupWebSocketClient(
    private val api: ApiClient,
    private val scope: CoroutineScope,
    private val groupId: String,
    private val onStateChange: (WsConnectionState) -> Unit,
    private val onEvent: (WsEventDto) -> Unit,
) {
    private var activeSocket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var closed = false
    private var attempt = 0

    fun start() {
        closed = false
        connect()
    }

    private fun connect() {
        if (closed) return
        onStateChange(if (attempt == 0) WsConnectionState.CONNECTING else WsConnectionState.RECONNECTING)

        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            try {
                val ticketRes = api.getWsTicket(groupId)
                if (closed) return@launch
                val wsUrl = api.buildWebSocketUrl(groupId, ticketRes.ticket)
                val req = Request.Builder().url(wsUrl).build()

                activeSocket?.close(1000, "Replacing socket")
                activeSocket = api.httpClient.newWebSocket(
                    req,
                    object : WebSocketListener() {
                        override fun onOpen(webSocket: WebSocket, response: Response) {
                            attempt = 0
                            onStateChange(WsConnectionState.CONNECTED)
                        }

                        override fun onMessage(webSocket: WebSocket, text: String) {
                            val ev = runCatching {
                                api.json.decodeFromString(WsEventDto.serializer(), text)
                            }.getOrNull()
                            if (ev != null) onEvent(ev)
                        }

                        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                            scheduleReconnect()
                        }

                        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                            scheduleReconnect()
                        }
                    },
                )
            } catch (_: Throwable) {
                scheduleReconnect()
            }
        }
    }

    private fun scheduleReconnect() {
        if (closed) return
        attempt++
        onStateChange(WsConnectionState.RECONNECTING)
        val backoffMs = (1000L * (1L shl minOf(attempt, 4))).coerceAtMost(15_000L)
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(backoffMs)
            connect()
        }
    }

    fun close() {
        closed = true
        reconnectJob?.cancel()
        activeSocket?.close(1000, "Leaving group")
        activeSocket = null
    }
}
