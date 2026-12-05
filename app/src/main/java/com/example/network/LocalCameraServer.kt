package com.example.network

import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight zero-dependency embedded HTTP + RFC 6455 WebSocket + MJPEG server
 * running locally on the Camera Phone over Wi-Fi.
 */
class LocalCameraServer(
    private val onCommand: (RemoteCommand) -> Unit,
    private val getCurrentTelemetry: () -> CameraTelemetry,
    private val onClientCountChanged: (Int) -> Unit
) {
    companion object {
        private const val TAG = "LocalCameraServer"
        private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        private const val MJPEG_BOUNDARY = "dualcamframe"
        const val DEFAULT_PORT = 8765

        fun generatePairingCode(): String {
            val num = SecureRandom().nextInt(9000) + 1000
            return num.toString()
        }

        fun getLocalIpv4Address(): String {
            return runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                val candidates = mutableListOf<Pair<Int, String>>()
                for (ni in interfaces) {
                    if (!ni.isUp || ni.isLoopback || ni.isVirtual) continue
                    val name = ni.name.lowercase()
                    val priority = when {
                        name.startsWith("wlan") -> 1
                        name.startsWith("ap") || name.startsWith("swlan") -> 2
                        name.startsWith("eth") -> 3
                        else -> 4
                    }
                    for (addr in ni.inetAddresses.toList()) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            val host = addr.hostAddress ?: continue
                            if (addr.isSiteLocalAddress || host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("172.")) {
                                candidates.add(priority to host)
                            }
                        }
                    }
                }
                candidates.minByOrNull { it.first }?.second ?: "0.0.0.0"
            }.getOrDefault("0.0.0.0")
        }
    }

    val pairingCode: String = generatePairingCode()
    private val sessionToken: String = UUID.randomUUID().toString().replace("-", "").take(16)

    private var scope: CoroutineScope? = null
    private var serverSocket: ServerSocket? = null
    private val running = AtomicBoolean(false)

    private val _boundPort = MutableStateFlow(0)
    val boundPort: StateFlow<Int> = _boundPort.asStateFlow()

    private val _latestFrame = MutableStateFlow<PreviewFrame?>(null)

    private val wsClients = CopyOnWriteArrayList<WebSocketClientSession>()

    fun start(preferredPort: Int = DEFAULT_PORT): Int {
        if (running.getAndSet(true)) return _boundPort.value
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = newScope

        val socket = try {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(preferredPort))
            }
        } catch (_: Exception) {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(0))
            }
        }
        serverSocket = socket
        _boundPort.value = socket.localPort

        newScope.launch {
            while (isActive && running.get()) {
                try {
                    val client = socket.accept()
                    client.tcpNoDelay = true
                    launch { handleConnection(client) }
                } catch (e: Exception) {
                    if (running.get()) {
                        Log.w(TAG, "Accept error: ${e.message}")
                    }
                }
            }
        }
        return socket.localPort
    }

    fun updatePreviewFrame(frame: PreviewFrame) {
        _latestFrame.value = frame
    }

    fun broadcastEvent(event: ServerEvent) {
        val payload = event.toJsonString()
        val activeClients = wsClients.toList()
        for (client in activeClients) {
            if (!client.authenticated && event !is ServerEvent.AuthResult) continue
            client.sendTextAsync(payload)
        }
    }

    fun stop() {
        if (!running.getAndSet(false)) return
        wsClients.forEach { it.close() }
        wsClients.clear()
        runCatching { serverSocket?.close() }
        serverSocket = null
        scope?.cancel()
        scope = null
        _boundPort.value = 0
        onClientCountChanged(0)
    }

    private suspend fun handleConnection(socket: Socket) {
        try {
            socket.soTimeout = 15_000
            val input = BufferedInputStream(socket.getInputStream())
            val output = socket.getOutputStream()

            val requestLine = readHttpLine(input) ?: run {
                socket.close()
                return
            }
            val parts = requestLine.split(" ")
            if (parts.size < 2) {
                socket.close()
                return
            }
            val pathWithQuery = parts[1]
            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readHttpLine(input) ?: break
                if (line.isEmpty()) break
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val key = line.substring(0, idx).trim().lowercase()
                    val value = line.substring(idx + 1).trim()
                    headers[key] = value
                }
            }

            val path = pathWithQuery.substringBefore('?')
            val queryParams = parseQueryParams(pathWithQuery.substringAfter('?', ""))

            when {
                path == "/ws" && headers["upgrade"]?.equals("websocket", ignoreCase = true) == true -> {
                    val wsKey = headers["sec-websocket-key"]
                    if (wsKey.isNullOrBlank()) {
                        writeHttpSimple(output, 400, "Bad Request", "Missing WebSocket key")
                        socket.close()
                    } else {
                        handleWebSocket(socket, input, output, wsKey)
                    }
                }
                path == "/stream" -> {
                    val providedToken = queryParams["token"]
                    val providedCode = queryParams["code"]
                    if (providedToken != sessionToken && providedCode != pairingCode) {
                        writeHttpSimple(output, 401, "Unauthorized", "Invalid pairing token")
                        socket.close()
                    } else {
                        handleMjpegStream(socket, output)
                    }
                }
                path == "/ping" -> {
                    writeHttpSimple(output, 200, "OK", """{"status":"ok","port":${_boundPort.value}}""", "application/json")
                    socket.close()
                }
                else -> {
                    writeHttpSimple(output, 404, "Not Found", "Not Found")
                    socket.close()
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Connection closed: ${e.message}")
            runCatching { socket.close() }
        }
    }

    private fun handleWebSocket(
        socket: Socket,
        input: BufferedInputStream,
        output: OutputStream,
        wsKey: String
    ) {
        val acceptHash = Base64.encodeToString(
            MessageDigest.getInstance("SHA-1").digest((wsKey + WS_GUID).toByteArray(Charsets.UTF_8)),
            Base64.NO_WRAP
        )
        val handshake = buildString {
            append("HTTP/1.1 101 Switching Protocols\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Accept: $acceptHash\r\n\r\n")
        }
        output.write(handshake.toByteArray(Charsets.UTF_8))
        output.flush()

        socket.soTimeout = 0 // Keep open for long-lived WebSocket
        val session = WebSocketClientSession(socket, output)
        wsClients.add(session)

        try {
            while (running.get() && !socket.isClosed) {
                val frame = readWebSocketFrame(input) ?: break
                when (frame.opcode) {
                    0x1 -> { // Text frame
                        val text = String(frame.payload, Charsets.UTF_8)
                        val cmd = RemoteCommand.fromJsonString(text) ?: continue
                        when (cmd) {
                            is RemoteCommand.Auth -> {
                                if (cmd.code.trim() == pairingCode) {
                                    if (!session.authenticated) {
                                        session.authenticated = true
                                        notifyClientCount()
                                    }
                                    session.sendText(
                                        ServerEvent.AuthResult(
                                            accepted = true,
                                            sessionToken = sessionToken
                                        ).toJsonString()
                                    )
                                    session.sendText(
                                        ServerEvent.Telemetry(getCurrentTelemetry()).toJsonString()
                                    )
                                } else {
                                    session.sendText(
                                        ServerEvent.AuthResult(
                                            accepted = false,
                                            reason = "Incorrect 4-digit pairing code"
                                        ).toJsonString()
                                    )
                                }
                            }
                            RemoteCommand.Ping -> {
                                session.sendText(ServerEvent.Pong.toJsonString())
                            }
                            else -> {
                                if (session.authenticated) {
                                    onCommand(cmd)
                                } else {
                                    session.sendText(
                                        ServerEvent.ErrorNotice("Authenticate with 4-digit pairing code first")
                                            .toJsonString()
                                    )
                                }
                            }
                        }
                    }
                    0x8 -> { // Close
                        session.sendControlFrame(0x8, ByteArray(0))
                        break
                    }
                    0x9 -> { // Ping -> Pong
                        session.sendControlFrame(0xA, frame.payload)
                    }
                    0xA -> { // Pong
                        // Ignore
                    }
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "WebSocket client disconnected: ${e.message}")
        } finally {
            wsClients.remove(session)
            session.close()
            notifyClientCount()
        }
    }

    private suspend fun handleMjpegStream(socket: Socket, output: OutputStream) {
        socket.soTimeout = 0
        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Connection: close\r\n")
            append("Cache-Control: no-store, no-cache, must-revalidate\r\n")
            append("Pragma: no-cache\r\n")
            append("Content-Type: multipart/x-mixed-replace; boundary=$MJPEG_BOUNDARY\r\n\r\n")
        }
        output.write(header.toByteArray(Charsets.UTF_8))
        output.flush()

        var lastSentTs = 0L
        try {
            while (running.get() && !socket.isClosed) {
                val frame = _latestFrame.value
                if (frame != null && frame.timestampMs != lastSentTs) {
                    lastSentTs = frame.timestampMs
                    val partHeader = buildString {
                        append("--$MJPEG_BOUNDARY\r\n")
                        append("Content-Type: image/jpeg\r\n")
                        append("Content-Length: ${frame.jpegBytes.size}\r\n")
                        append("X-Frame-Width: ${frame.width}\r\n")
                        append("X-Frame-Height: ${frame.height}\r\n")
                        append("X-Frame-Orientation: ${frame.orientation.wireValue}\r\n\r\n")
                    }
                    output.write(partHeader.toByteArray(Charsets.UTF_8))
                    output.write(frame.jpegBytes)
                    output.write("\r\n".toByteArray(Charsets.UTF_8))
                    output.flush()
                } else {
                    delay(20)
                }
            }
        } catch (_: Exception) {
            // Stream consumer disconnected
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun notifyClientCount() {
        val authenticatedCount = wsClients.count { it.authenticated }
        onClientCountChanged(authenticatedCount)
    }

    private fun writeHttpSimple(
        output: OutputStream,
        code: Int,
        status: String,
        body: String,
        contentType: String = "text/plain"
    ) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val response = buildString {
            append("HTTP/1.1 $code $status\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(response.toByteArray(Charsets.UTF_8))
        output.write(bytes)
        output.flush()
    }

    private fun readHttpLine(input: InputStream): String? {
        val out = ByteArrayOutputStream()
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (out.size() == 0) null else out.toString("UTF-8")
            }
            if (b == '\n'.code) {
                val bytes = out.toByteArray()
                val len = if (prev == '\r'.code && bytes.isNotEmpty()) bytes.size - 1 else bytes.size
                return String(bytes, 0, len, Charsets.UTF_8)
            }
            out.write(b)
            prev = b
        }
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split("&").mapNotNull { pair ->
            val parts = pair.split("=", limit = 2)
            if (parts.size == 2) parts[0] to parts[1] else null
        }.toMap()
    }

    private data class WsFrame(val opcode: Int, val payload: ByteArray)

    private fun readWebSocketFrame(input: InputStream): WsFrame? {
        val b0 = input.read()
        if (b0 == -1) return null
        val b1 = input.read()
        if (b1 == -1) return null

        val opcode = b0 and 0x0F
        val masked = (b1 and 0x80) != 0
        var payloadLen = (b1 and 0x7F).toLong()

        if (payloadLen == 126L) {
            val hi = input.read()
            val lo = input.read()
            if (hi == -1 || lo == -1) throw EOFException()
            payloadLen = ((hi shl 8) or lo).toLong()
        } else if (payloadLen == 127L) {
            payloadLen = 0L
            for (i in 0 until 8) {
                val next = input.read()
                if (next == -1) throw EOFException()
                payloadLen = (payloadLen shl 8) or (next.toLong() and 0xFF)
            }
        }
        if (payloadLen > 2_000_000L) throw IllegalStateException("Frame too large")

        val maskKey = if (masked) readExact(input, 4) else null
        val payload = readExact(input, payloadLen.toInt())
        if (maskKey != null) {
            for (i in payload.indices) {
                payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
            }
        }
        return WsFrame(opcode, payload)
    }

    private fun readExact(input: InputStream, count: Int): ByteArray {
        val buf = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(buf, offset, count - offset)
            if (read == -1) throw EOFException()
            offset += read
        }
        return buf
    }

    private inner class WebSocketClientSession(
        private val socket: Socket,
        private val output: OutputStream
    ) {
        @Volatile
        var authenticated: Boolean = false
        private val writeLock = Any()

        fun sendTextAsync(text: String): Job? {
            return scope?.launch(Dispatchers.IO) {
                sendText(text)
            }
        }

        fun sendText(text: String) {
            sendControlFrame(0x1, text.toByteArray(Charsets.UTF_8))
        }

        fun sendControlFrame(opcode: Int, payload: ByteArray) {
            synchronized(writeLock) {
                if (socket.isClosed) return
                try {
                    val header = ByteArrayOutputStream()
                    header.write(0x80 or (opcode and 0x0F))
                    val len = payload.size
                    when {
                        len <= 125 -> header.write(len)
                        len <= 65535 -> {
                            header.write(126)
                            header.write((len shr 8) and 0xFF)
                            header.write(len and 0xFF)
                        }
                        else -> {
                            header.write(127)
                            val longLen = len.toLong()
                            for (shift in 56 downTo 0 step 8) {
                                header.write(((longLen shr shift) and 0xFF).toInt())
                            }
                        }
                    }
                    output.write(header.toByteArray())
                    if (payload.isNotEmpty()) {
                        output.write(payload)
                    }
                    output.flush()
                } catch (_: Exception) {
                    close()
                }
            }
        }

        fun close() {
            runCatching { socket.close() }
        }
    }
}
