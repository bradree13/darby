package com.skullcreak.darby.data.network

import com.skullcreak.darby.data.local.SecurePreferences
import com.skullcreak.darby.data.model.CommandApprovalResponse
import com.skullcreak.darby.data.model.DarbyJson
import com.skullcreak.darby.data.model.SecurityApprovalResponse
import com.skullcreak.darby.data.model.WsRequest
import com.skullcreak.darby.data.model.WsResponse
import com.skullcreak.darby.data.model.WsResponseParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min

sealed interface WsConnectionStatus {
    data object Disconnected : WsConnectionStatus
    data object Connecting : WsConnectionStatus
    data object Connected : WsConnectionStatus
    data class Reconnecting(val attempt: Int) : WsConnectionStatus
    data class Error(val message: String) : WsConnectionStatus
}

class MeetingWebSocketClient(
    private val okHttpClient: OkHttpClient,
    private val preferences: SecurePreferences
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _status = MutableStateFlow<WsConnectionStatus>(WsConnectionStatus.Disconnected)
    val status: StateFlow<WsConnectionStatus> = _status.asStateFlow()

    private val _incomingFrames = MutableSharedFlow<WsResponse>(
        replay = 0,
        extraBufferCapacity = 128
    )
    val incomingFrames: SharedFlow<WsResponse> = _incomingFrames.asSharedFlow()

    private val _reconnectedEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val reconnectedEvents: SharedFlow<Unit> = _reconnectedEvents.asSharedFlow()

    private var activeSocket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var reconnectAttempt = 0
    private var hasConnectedOnce = false
    private val shouldStayConnected = AtomicBoolean(false)

    @Synchronized
    fun connect() {
        shouldStayConnected.set(true)
        if (_status.value is WsConnectionStatus.Connected || _status.value is WsConnectionStatus.Connecting) {
            return
        }
        reconnectJob?.cancel()
        openSocket(isReconnect = false)
    }

    @Synchronized
    fun reconnectNow() {
        shouldStayConnected.set(true)
        reconnectJob?.cancel()
        activeSocket?.cancel()
        activeSocket = null
        reconnectAttempt = 0
        openSocket(isReconnect = hasConnectedOnce)
    }

    @Synchronized
    fun disconnect() {
        shouldStayConnected.set(false)
        reconnectJob?.cancel()
        reconnectJob = null
        reconnectAttempt = 0
        hasConnectedOnce = false
        activeSocket?.close(1000, "Client disconnected")
        activeSocket = null
        _status.value = WsConnectionStatus.Disconnected
    }

    fun sendChatPrompt(request: WsRequest): Boolean {
        val payload = DarbyJson.encodeToString(request)
        return sendRaw(payload)
    }

    fun sendCommandApproval(response: CommandApprovalResponse): Boolean {
        val payload = DarbyJson.encodeToString(response)
        return sendRaw(payload)
    }

    fun sendSecurityApproval(response: SecurityApprovalResponse): Boolean {
        val payload = DarbyJson.encodeToString(response)
        return sendRaw(payload)
    }

    @Synchronized
    private fun sendRaw(payload: String): Boolean {
        val socket = activeSocket ?: return false
        return socket.send(payload)
    }

    @Synchronized
    private fun openSocket(isReconnect: Boolean) {
        val baseUrl = preferences.getServerUrl()?.trimEnd('/')
        if (baseUrl.isNullOrBlank()) {
            _status.value = WsConnectionStatus.Error("Server URL not configured")
            return
        }

        val httpUrl = baseUrl.toHttpUrlOrNull()
        if (httpUrl == null || !httpUrl.isHttps) {
            _status.value = WsConnectionStatus.Error("Invalid HTTPS server URL")
            return
        }

        val wsUrl = httpUrl.newBuilder()
            .addPathSegments("api/meetings/ws")
            .build()
            .toString()
            .replaceFirst("https://", "wss://")

        _status.value = if (isReconnect) {
            WsConnectionStatus.Reconnecting(reconnectAttempt)
        } else {
            WsConnectionStatus.Connecting
        }

        val request = Request.Builder()
            .url(wsUrl)
            .header(DynamicBaseUrlInterceptor.HEADER_DIRECT_URL, "true")
            .build()

        activeSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                synchronized(this@MeetingWebSocketClient) {
                    if (activeSocket !== webSocket) return
                    val wasReconnect = hasConnectedOnce
                    hasConnectedOnce = true
                    reconnectAttempt = 0
                    _status.value = WsConnectionStatus.Connected
                    if (wasReconnect) {
                        _reconnectedEvents.tryEmit(Unit)
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = WsResponseParser.parse(text, DarbyJson)
                _incomingFrames.tryEmit(frame)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                handleDisconnect(webSocket, error = null)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val msg = when {
                    response?.code == 401 -> "Authentication required (401)"
                    t.findTlsPinException() != null -> "TLS certificate verification failed"
                    else -> t.localizedMessage ?: "Connection lost"
                }
                handleDisconnect(webSocket, error = msg)
            }
        })
    }

    private fun handleDisconnect(socket: WebSocket, error: String?) {
        synchronized(this) {
            if (activeSocket !== socket) return
            activeSocket = null

            if (!shouldStayConnected.get()) {
                _status.value = WsConnectionStatus.Disconnected
                return
            }

            reconnectAttempt += 1
            val delaySeconds = min(1L shl min(reconnectAttempt - 1, 4), 15L)
            _status.value = if (error != null && reconnectAttempt >= 5) {
                WsConnectionStatus.Error(error)
            } else {
                WsConnectionStatus.Reconnecting(reconnectAttempt)
            }

            reconnectJob?.cancel()
            reconnectJob = scope.launch {
                delay(delaySeconds * 1000L)
                if (shouldStayConnected.get()) {
                    openSocket(isReconnect = true)
                }
            }
        }
    }
}
