package com.fczcaster.core.streaming.protocol

import android.util.Base64
import com.fczcaster.core.common.AppLogger
import com.fczcaster.core.model.IcecastProtocol
import com.fczcaster.core.model.StreamConfig
import com.fczcaster.core.streaming.encoder.AudioEncoder
import com.fczcaster.core.streaming.protocol.StreamSocketHelper.headerSafe
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Socket
import java.nio.charset.StandardCharsets

/**
 * Icecast source client.
 *
 * Changes vs. the original:
 *  - HTTP/1.1 PUT with "Expect: 100-continue" (the Icecast >= 2.4 source method; SOURCE is
 *    deprecated there). In AUTO mode it falls back to legacy SOURCE when the server rejects PUT
 *    with anything other than an auth error, so Icecast 2.3 and KH forks keep working.
 *  - TLS (useTls, or an https:// host) with SNI and hostname verification.
 *  - CR/LF stripped from every user-supplied header value.
 *  - [abort] closes the socket without flushing, so the stall watchdog can break a write that
 *    is blocked on a dead link.
 *  - bytesSent is @Volatile so the telemetry thread reads a coherent value.
 */
class IcecastClient(
    private val encoder: AudioEncoder
) : StreamClient {
    @Volatile private var socket: Socket? = null
    @Volatile private var output: OutputStream? = null
    @Volatile private var bytesSent: Long = 0

    override fun connect(config: StreamConfig): Result<Unit> = runCatching {
        disconnect()
        val c = config.sanitized()
        when (c.icecastProtocol) {
            IcecastProtocol.SOURCE -> handshake(c, usePut = false)
            IcecastProtocol.PUT -> handshake(c, usePut = true)
            IcecastProtocol.AUTO -> try {
                handshake(c, usePut = true)
            } catch (e: AuthRejected) {
                throw e
            } catch (e: Exception) {
                AppLogger.w(TAG, "PUT handshake failed (${e.message}); retrying with SOURCE")
                handshake(c, usePut = false)
            }
        }
    }.recoverCatching { error ->
        disconnect()
        throw enrichNetworkError(error)
    }

    private fun handshake(c: StreamConfig, usePut: Boolean) {
        val sock = StreamSocketHelper.openSocket(c.host, c.port, useTls = c.useTls)
        try {
            val mount = c.mountPoint
            val auth = Base64.encodeToString(
                "${c.username}:${c.password}".toByteArray(StandardCharsets.UTF_8),
                Base64.NO_WRAP
            )
            val headers = buildString {
                if (usePut) {
                    append("PUT $mount HTTP/1.1\r\n")
                    append("Host: ${c.host}:${c.port}\r\n")
                    append("Expect: 100-continue\r\n")
                } else {
                    append("SOURCE $mount HTTP/1.0\r\n")
                }
                append("Authorization: Basic $auth\r\n")
                append("User-Agent: FCZCaster/2.0.2\r\n")
                append("Content-Type: ${encoder.mimeType}\r\n")
                append("Ice-Public: 0\r\n")
                append("Ice-Name: ${headerSafe(c.streamName)}\r\n")
                append("Ice-Description: ${headerSafe(c.streamDescription)}\r\n")
                append("Ice-Genre: ${headerSafe(c.streamGenre)}\r\n")
                append("Ice-Url: ${headerSafe(c.streamUrl)}\r\n")
                append(
                    "Ice-Audio-Info: ice-samplerate=${c.sampleRate.hz};" +
                        "ice-bitrate=${c.bitrate.kbps};ice-channels=${c.channels.count}\r\n"
                )
                append("\r\n")
            }
            val out = BufferedOutputStream(sock.getOutputStream(), 8 * 1024)
            out.write(headers.toByteArray(StandardCharsets.UTF_8))
            out.flush()

            val reader = BufferedReader(InputStreamReader(sock.getInputStream(), StandardCharsets.US_ASCII))
            val status = StreamSocketHelper.readHttpStatus(reader)
            val code = status.split(' ').getOrNull(1)?.toIntOrNull() ?: -1
            when {
                code == 100 || code == 200 -> Unit
                // Icecast answers "403 Mountpoint in use", so test this before the login check.
                code == 409 || status.contains("in use", ignoreCase = true) ->
                    throw IllegalStateException("Mount point already in use by another source. Server: $status")
                code == 401 || code == 403 -> throw AuthRejected(
                    "Login rejected (check username / password / mount). Server: $status"
                )
                code == 404 -> throw IllegalStateException("Mount not found (check mount point). Server: $status")
                else -> throw IllegalStateException("Icecast rejected connection: $status")
            }
            StreamSocketHelper.finishHandshake(sock)
            socket = sock
            output = out
            bytesSent = 0
            AppLogger.i(
                TAG,
                "Connected to Icecast ${if (c.useTls) "https" else "http"}://${c.host}:${c.port}$mount " +
                    "via ${if (usePut) "PUT" else "SOURCE"}"
            )
        } catch (e: Exception) {
            runCatching { sock.close() }
            throw e
        }
    }

    override fun write(data: ByteArray) {
        val out = output ?: throw IllegalStateException("Not connected")
        out.write(data)
        bytesSent += data.size
    }

    override fun flush() {
        output?.flush()
    }

    override fun isConnected(): Boolean {
        val s = socket ?: return false
        return s.isConnected && !s.isClosed
    }

    override fun bytesSent(): Long = bytesSent

    override fun disconnect() {
        try {
            output?.flush()
        } catch (_: Exception) {
        }
        abort()
    }

    override fun abort() {
        val s = socket
        socket = null
        output = null
        if (s != null) {
            try {
                s.close()
            } catch (e: Exception) {
                AppLogger.e(TAG, "Error closing Icecast socket", e)
            }
        }
    }

    private class AuthRejected(message: String) : Exception(message)

    private fun enrichNetworkError(error: Throwable): Throwable {
        if (error is AuthRejected) return Exception(error.message, error)
        val message = error.message.orEmpty()
        val lower = message.lowercase()
        val friendly = when {
            "timeout" in lower || "timed out" in lower ->
                "Server timed out — check host, port, and internet"
            "unable to resolve" in lower || "unknownhost" in lower || "cannot resolve" in lower ->
                "Cannot resolve host — check Host / IP"
            "econnrefused" in lower || "connection refused" in lower ->
                "Connection refused — check port and that the server is running"
            "network is unreachable" in lower || "enotfound" in lower ->
                "Network unreachable — check Wi‑Fi / mobile data"
            "certificate" in lower || "handshake" in lower || "ssl" in lower ->
                "TLS failed — check the server's HTTPS port and certificate ($message)"
            else -> message.ifBlank { "Connection failed" }
        }
        return Exception(friendly, error)
    }

    companion object {
        private const val TAG = "IcecastClient"
    }
}
