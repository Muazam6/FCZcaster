package com.fczcaster.core.streaming.protocol

import java.io.BufferedReader
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

internal object StreamSocketHelper {
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val HANDSHAKE_TIMEOUT_MS = 15_000
    /**
     * Kernel send buffer. A smaller buffer surfaces stalls to the app sooner (the watchdog can
     * react) instead of hiding many seconds of audio in the kernel on a congested link.
     * About 2 s at 128 kbps.
     */
    private const val SEND_BUFFER_BYTES = 32 * 1024

    fun openSocket(
        host: String,
        port: Int,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        handshakeTimeoutMs: Int = HANDSHAKE_TIMEOUT_MS,
        useTls: Boolean = false
    ): Socket {
        val address = resolvePreferIpv4(host)
        val plain = Socket()
        plain.sendBufferSize = SEND_BUFFER_BYTES
        plain.connect(InetSocketAddress(address, port), connectTimeoutMs.coerceAtLeast(1_000))
        plain.tcpNoDelay = true
        plain.keepAlive = true
        plain.soTimeout = handshakeTimeoutMs.coerceAtLeast(1_000)
        if (!useTls) return plain
        return wrapTls(plain, host, port)
    }

    /** TLS over an already-connected socket, with SNI and hostname verification. */
    private fun wrapTls(plain: Socket, host: String, port: Int): Socket {
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        val tls = factory.createSocket(plain, host, port, true) as SSLSocket
        tls.soTimeout = plain.soTimeout
        tls.startHandshake()
        val verified = HttpsURLConnection.getDefaultHostnameVerifier().verify(host, tls.session)
        if (!verified) {
            tls.close()
            error("TLS certificate does not match host $host")
        }
        return tls
    }

    fun finishHandshake(sock: Socket) {
        sock.soTimeout = 0
    }

    /** Read status line + headers until blank line (Icecast/Shoutcast handshake). */
    fun readHttpStatus(reader: BufferedReader): String {
        val status = reader.readLine() ?: error("Server closed connection (no response)")
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
        }
        return status
    }

    /** Strip CR/LF so user-entered names cannot inject extra HTTP headers. */
    fun headerSafe(value: String): String =
        value.replace("\r", " ").replace("\n", " ").trim()

    private fun resolvePreferIpv4(host: String): InetAddress {
        val all = InetAddress.getAllByName(host)
        return all.firstOrNull { it is Inet4Address } ?: all.firstOrNull()
            ?: error("Cannot resolve host: $host")
    }
}
