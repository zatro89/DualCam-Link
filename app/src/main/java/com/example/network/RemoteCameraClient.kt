package com.example.network

import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.util.concurrent.TimeUnit

enum class LinkStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    LINK_LOST
}

data class DecodedPreviewFrame(
    val bitmap: ImageBitmap,
    val width: Int,
    val height: Int,
    val orientation: ActiveOrientation
)

data class FocusFeedbackEvent(
    val normX: Float,
    val normY: Float,
    val locked: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Controller Phone network client:
 * - OkHttp WebSocket for bi-directional control commands & telemetry
 * - Low-latency MJPEG multipart reader for live preview frames
 */
class RemoteCameraClient {

    companion object {
        private const val TAG = "RemoteCameraClient"
    }

    private val wsHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(5, TimeUnit.SECONDS)
        .build()

    private val streamHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private var scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var webSocket: WebSocket? = null
    private var streamJob: Job? = null
    private var lastHost: String = ""
    private var lastPort: Int = LocalCameraServer.DEFAULT_PORT
    private var lastCode: String = ""
    private var intentionalDisconnect = false

    private val _linkStatus = MutableStateFlow(LinkStatus.DISCONNECTED)
    val linkStatus: StateFlow<LinkStatus> = _linkStatus.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _telemetry = MutableStateFlow(CameraTelemetry())
    val telemetry: StateFlow<CameraTelemetry> = _telemetry.asStateFlow()

    private val _latestFrame = MutableStateFlow<DecodedPreviewFrame?>(null)
    val latestFrame: StateFlow<DecodedPreviewFrame?> = _latestFrame.asStateFlow()

    private val _savedNotifications = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val savedNotifications: SharedFlow<String> = _savedNotifications.asSharedFlow()

    private val _focusFeedback = MutableSharedFlow<FocusFeedbackEvent>(extraBufferCapacity = 4)
    val focusFeedback: SharedFlow<FocusFeedbackEvent> = _focusFeedback.asSharedFlow()

    private val _errorNotices = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val errorNotices: SharedFlow<String> = _errorNotices.asSharedFlow()

    fun connect(host: String, port: Int, pairingCode: String) {
        disconnect(resetState = false)
        intentionalDisconnect = false
        lastHost = host.trim()
        lastPort = port
        lastCode = pairingCode.trim()
        _authError.value = null
        _linkStatus.value = LinkStatus.CONNECTING

        val url = "ws://$lastHost:$lastPort/ws"
        val request = Request.Builder().url(url).build()

        webSocket = wsHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(RemoteCommand.Auth(lastCode).toJsonString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                when (val event = ServerEvent.fromJsonString(text)) {
                    is ServerEvent.AuthResult -> {
                        if (event.accepted) {
                            _authError.value = null
                            _linkStatus.value = LinkStatus.CONNECTED
                            startMjpegStream(lastHost, lastPort, event.sessionToken)
                        } else {
                            intentionalDisconnect = true
                            _authError.value = event.reason.ifBlank { "Invalid pairing code" }
                            _linkStatus.value = LinkStatus.DISCONNECTED
                            webSocket.close(1000, "Auth failed")
                        }
                    }
                    is ServerEvent.Telemetry -> {
                        _telemetry.value = event.state
                    }
                    is ServerEvent.RecordingSaved -> {
                        _savedNotifications.tryEmit(event.message)
                    }
                    is ServerEvent.FocusAck -> {
                        _focusFeedback.tryEmit(
                            FocusFeedbackEvent(event.normX, event.normY, event.locked)
                        )
                    }
                    is ServerEvent.ErrorNotice -> {
                        _errorNotices.tryEmit(event.message)
                    }
                    ServerEvent.Pong, null -> Unit
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                stopMjpegStream()
                if (!intentionalDisconnect) {
                    _linkStatus.value = LinkStatus.LINK_LOST
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.w(TAG, "WebSocket failure: ${t.message}")
                stopMjpegStream()
                if (!intentionalDisconnect) {
                    if (_linkStatus.value == LinkStatus.CONNECTING) {
                        _authError.value = "Could not reach camera at $lastHost:$lastPort. Verify both phones share Wi-Fi."
                        _linkStatus.value = LinkStatus.DISCONNECTED
                    } else {
                        _linkStatus.value = LinkStatus.LINK_LOST
                    }
                }
            }
        })
    }

    fun reconnect() {
        if (lastHost.isNotBlank() && lastCode.isNotBlank()) {
            connect(lastHost, lastPort, lastCode)
        }
    }

    fun sendCommand(command: RemoteCommand) {
        if (_linkStatus.value != LinkStatus.CONNECTED) return
        webSocket?.send(command.toJsonString())
    }

    fun clearAuthError() {
        _authError.value = null
    }

    fun disconnect(resetState: Boolean = true) {
        intentionalDisconnect = true
        stopMjpegStream()
        runCatching { webSocket?.close(1000, "Client disconnected") }
        webSocket = null
        if (resetState) {
            _linkStatus.value = LinkStatus.DISCONNECTED
            _latestFrame.value = null
            _authError.value = null
        }
    }

    fun release() {
        disconnect()
        scope.cancel()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    private fun startMjpegStream(host: String, port: Int, sessionToken: String) {
        stopMjpegStream()
        streamJob = scope.launch(Dispatchers.IO) {
            val streamUrl = "http://$host:$port/stream?token=$sessionToken"
            while (isActive && _linkStatus.value == LinkStatus.CONNECTED) {
                try {
                    val request = Request.Builder().url(streamUrl).build()
                    val response = streamHttpClient.newCall(request).execute()
                    response.use { res ->
                        if (!res.isSuccessful) {
                            delay(500)
                            return@use
                        }
                        val bodyStream = res.body?.byteStream() ?: return@use
                        val input = BufferedInputStream(bodyStream, 64 * 1024)
                        readMjpegLoop(input)
                    }
                } catch (e: Exception) {
                    if (isActive && _linkStatus.value == LinkStatus.CONNECTED) {
                        Log.d(TAG, "MJPEG stream interrupted, retrying: ${e.message}")
                        delay(400)
                    }
                }
            }
        }
    }

    private fun stopMjpegStream() {
        streamJob?.cancel()
        streamJob = null
    }

    private fun readMjpegLoop(input: BufferedInputStream) {
        while (_linkStatus.value == LinkStatus.CONNECTED) {
            // Find boundary line
            var line = readAsciiLine(input) ?: break
            while (!line.startsWith("--")) {
                line = readAsciiLine(input) ?: return
            }
            var contentLength = -1
            var frameWidth = 640
            var frameHeight = 360
            var orientation = _telemetry.value.activeOrientation

            while (true) {
                val headerLine = readAsciiLine(input) ?: return
                if (headerLine.isEmpty()) break
                val colon = headerLine.indexOf(':')
                if (colon > 0) {
                    val name = headerLine.substring(0, colon).trim().lowercase()
                    val value = headerLine.substring(colon + 1).trim()
                    when (name) {
                        "content-length" -> contentLength = value.toIntOrNull() ?: -1
                        "x-frame-width" -> frameWidth = value.toIntOrNull() ?: frameWidth
                        "x-frame-height" -> frameHeight = value.toIntOrNull() ?: frameHeight
                        "x-frame-orientation" -> orientation = ActiveOrientation.fromWire(value)
                    }
                }
            }

            if (contentLength <= 0 || contentLength > 4_000_000) continue
            val jpegBytes = readExact(input, contentLength)
            val bitmap = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
            if (bitmap != null) {
                _latestFrame.value = DecodedPreviewFrame(
                    bitmap = bitmap.asImageBitmap(),
                    width = bitmap.width,
                    height = bitmap.height,
                    orientation = orientation
                )
            }
        }
    }

    private fun readAsciiLine(input: InputStream): String? {
        val out = ByteArrayOutputStream()
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) return if (out.size() == 0) null else out.toString("UTF-8")
            if (b == '\n'.code) {
                val arr = out.toByteArray()
                val len = if (prev == '\r'.code && arr.isNotEmpty()) arr.size - 1 else arr.size
                return String(arr, 0, len, Charsets.UTF_8)
            }
            out.write(b)
            prev = b
        }
    }

    private fun readExact(input: InputStream, count: Int): ByteArray {
        val buf = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val n = input.read(buf, offset, count - offset)
            if (n == -1) throw EOFException()
            offset += n
        }
        return buf
    }
}
