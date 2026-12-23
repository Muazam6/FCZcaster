package com.fczcaster.core.streaming.protocol

import com.fczcaster.core.common.AppLogger
import com.fczcaster.core.model.StreamConfig
import com.fczcaster.core.streaming.encoder.AudioEncoder
import com.fczcaster.core.streaming.protocol.StreamSocketHelper.headerSafe
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets

/**
 * SHOUTcast v1 source protocol (Winamp DSP / BUTT / MediaCast / SAM Broadcaster).
 *
 * Handshake:
 * 1. Try the port the user entered, then port+1 (classic DNAS source = listener+1)
 *    First attempt uses a short OK2 wait so a wrong listener port fails fast.
 * 2. Send login line only: password\r\n
 *    MediaCast/SAM style login is often "Username:Password" (e.g. Parizaad:123456)
 * 3. Wait for OK2
 * 4. Send icy-* headers
 * 5. Send MP3
 */
class ShoutcastClient(
    private val encoder: AudioEncoder
) : StreamClient {
    @Volatile private var socket: Socket? = null
    @Volatile private var output: OutputStream? = null
    @Volatile private var bytesSent: Long = 0
    @Volatile private var connectedPort: Int = 0

    override fun connect(config: StreamConfig): Result<Unit> = runCatching {
        disconnect()
        val sanitized = config.sanitized()
        val login = loginFor(sanitized)
        require(login.isNotBlank()) { "Password is empty" }

        // Many hosts give the public/listener port; source is often +1.
        val ports = linkedSetOf(sanitized.port, sanitized.port + 1)
        var lastError: Throwable? = null
        for ((index, port) in ports.withIndex()) {
            val hasFallback = index == 0 && ports.size > 1
            try {
                connectOnPort(
                    config = sanitized,
                    login = login,
                    port = port,
                    // Fail fast on the first port so reconnect loops don't sit 15s on listener port.
                    connectTimeoutMs = if (hasFallback) 6_000 else 15_000,
                    handshakeTimeoutMs = if (hasFallback) 4_000 else 15_000
                )
                return@runCatching
            } catch (e: Throwable) {
                lastError = e
                AppLogger.w(TAG, "Shoutcast port $port failed: ${e.message}")
                if (isAuthRejected(e)) throw e
            }
        }
        throw lastError ?: Exception("Connection failed")
    }.recoverCatching { error ->
        disconnect()
        throw enrichNetworkError(error)
    }

    private fun connectOnPort(
        config: StreamConfig,
        login: String,
        port: Int,
        connectTimeoutMs: Int = 15_000,
        handshakeTimeoutMs: Int = 15_000
    ) {
        val sock = StreamSocketHelper.openSocket(
            host = config.host,
            port = port,
            connectTimeoutMs = connectTimeoutMs,
            handshakeTimeoutMs = handshakeTimeoutMs
        )
        try {
            handshake(sock, config, login, port)
        } catch (e: Throwable) {
            runCatching { sock.close() } // never leak the socket on a failed login
            throw e
        }
    }

    private fun handshake(sock: Socket, config: StreamConfig, login: String, port: Int) {
        val out = BufferedOutputStream(sock.getOutputStream())
        val reader = BufferedReader(InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8))

        // Phase 1 — password / Username:Password only
        out.write("$login\r\n".toByteArray(StandardCharsets.UTF_8))
        out.flush()

        val authLine = try {
            reader.readLine()
        } catch (e: SocketTimeoutException) {
            sock.close()
            throw Exception("Timed out on port $port waiting for OK2", e)
        } ?: run {
            sock.close()
            error("Server closed connection on port $port (no login response)")
        }

        if (!authLine.contains("OK", ignoreCase = true)) {
            sock.close()
            error(friendlyShoutcastError(authLine))
        }
        drainOptionalAuthHeaders(reader, sock)

        // Phase 2 — headers after OK2
        val stationName = headerSafe(config.streamName).ifBlank { "FCZCaster Live" }
        val headers = buildString {
            append("icy-name:$stationName\r\n")
            append("icy-genre:${headerSafe(config.streamGenre).ifBlank { "Various" }}\r\n")
            append("icy-url:${headerSafe(config.streamUrl).ifBlank { "https://www.friendchatzone.com" }}\r\n")
            append("icy-pub:${if (config.shoutcastPublic) 1 else 0}\r\n")
            append("icy-br:${config.bitrate.kbps}\r\n")
            append("icy-irc:#shoutcast\r\n")
            append("icy-icq:0\r\n")
            append("icy-aim:N/A\r\n")
            append("content-type:${encoder.mimeType}\r\n")
            append("\r\n")
        }
        out.write(headers.toByteArray(StandardCharsets.UTF_8))
        out.flush()

        StreamSocketHelper.finishHandshake(sock)
        socket = sock
        output = out
        connectedPort = port
        bytesSent = 0
        AppLogger.i(TAG, "Connected to Shoutcast ${config.host}:$port (login=${login.substringBefore(':')}:****)")
    }

    override fun write(data: ByteArray) {
        val out = output ?: throw IllegalStateException("Not connected")
        out.write(data)
        bytesSent += data.size
    }

    /** Close without flushing (a flush can block forever on a dead link). Safe from any thread. */
    override fun abort() {
        val s = socket
        socket = null
        output = null
        connectedPort = 0
        runCatching { s?.close() }
    }

    override fun flush() {
        output?.flush()
    }

    override fun isConnected(): Boolean = socket?.isConnected == true && socket?.isClosed == false

    override fun bytesSent(): Long = bytesSent

    override fun port(): Int = connectedPort

    override fun disconnect() {
        try {
            output?.flush()
            output?.close()
            socket?.close()
        } catch (e: Exception) {
            AppLogger.e(TAG, "Error disconnecting Shoutcast", e)
        }
        output = null
        socket = null
        connectedPort = 0
    }

    private fun drainOptionalAuthHeaders(reader: BufferedReader, sock: Socket) {
        val previousTimeout = sock.soTimeout
        try {
            sock.soTimeout = 250
            while (true) {
                val line = try {
                    reader.readLine()
                } catch (_: Exception) {
                    break
                } ?: break
                if (line.isEmpty()) break
            }
        } finally {
            sock.soTimeout = previousTimeout
        }
    }

    private fun friendlyShoutcastError(response: String): String {
        val lower = response.lowercase()
        return when {
            "invalid" in lower || "password" in lower || "denied" in lower || "hacked" in lower ->
                "Invalid password — for Shoutcast use Username:Password (e.g. Parizaad:123456). Server: $response"
            else ->
                "Shoutcast login failed: $response"
        }
    }

    private fun isAuthRejected(error: Throwable): Boolean {
        val m = error.message.orEmpty().lowercase()
        return "invalid password" in m || "login rejected" in m || "denied" in m
    }

    private fun enrichNetworkError(error: Throwable): Throwable {
        val message = error.message.orEmpty()
        val lower = message.lowercase()
        val friendly = when {
            "timeout" in lower || "timed out" in lower ->
                "Timed out — tried your port and port+1. Check host/port, and password as Username:Password"
            "unable to resolve" in lower || "unknownhost" in lower || "cannot resolve" in lower ->
                "Cannot resolve host — check Server host / IP"
            "econnrefused" in lower || "connection refused" in lower ->
                "Connection refused — check Port (or try listener port + 1)"
            "network is unreachable" in lower ->
                "Network unreachable — check Wi‑Fi / mobile data"
            else -> message.ifBlank { "Connection failed" }
        }
        return Exception(friendly, error)
    }

    companion object {
        private const val TAG = "ShoutcastClient"

        /** The exact login the audio connection uses. Song titles must use the same one. */
        fun loginFor(c: StreamConfig): String = buildSourcePassword(
            password = c.password,
            streamId = c.shoutcastStreamId,
            // The Shoutcast form only shows "DJ name". The hidden Icecast username defaults to
            // "source", which used to win and turned a plain password into "source:password".
            username = c.shoutcastDjName.ifBlank {
                c.username.takeUnless { it.equals("source", ignoreCase = true) }.orEmpty()
            }
        )

        /**
         * MediaCast / SAM Broadcaster style:
         * - Password field often is "Username:Password" (Parizaad:123456)
         * - Or separate username + password → we join as user:pass
         */
        fun buildSourcePassword(password: String, streamId: String, username: String): String {
            val pass = password.trim()
            val user = username.trim()

            // Already MediaCast form: user:pass or user:pass:#sid or pass:#sid
            if (pass.contains(':')) {
                return pass
            }

            val sid = sidOrDefault(streamId)
            val base = if (user.isNotEmpty()) "$user:$pass" else pass
            return if (sid != "1") "$base:#$sid" else base
        }

        fun sidOrDefault(streamId: String): String {
            val trimmed = streamId.trim()
            val n = trimmed.toIntOrNull()
            return when {
                n != null && n > 0 -> n.toString()
                trimmed.isNotEmpty() -> trimmed
                else -> "1"
            }
        }
    }
}
