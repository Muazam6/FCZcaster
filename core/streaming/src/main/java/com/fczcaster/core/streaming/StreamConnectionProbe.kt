package com.fczcaster.core.streaming

import com.fczcaster.core.model.ServerType
import com.fczcaster.core.model.StreamConfig
import com.fczcaster.core.streaming.encoder.Mp3Encoder
import com.fczcaster.core.streaming.protocol.IcecastClient
import com.fczcaster.core.streaming.protocol.ShoutcastClient

/**
 * Dry-run server handshake (connect then disconnect) without starting broadcast/FGS.
 * Used by Broadcast Settings → Test.
 */
object StreamConnectionProbe {
    fun test(config: StreamConfig): Result<String> = runCatching {
        val sanitized = config.sanitized()
        require(sanitized.host.isNotBlank()) { "Host / IP is empty" }
        require(sanitized.port in 1..65535) { "Port is invalid" }
        require(sanitized.password.isNotBlank()) { "Password is empty" }
        if (sanitized.serverType == ServerType.ICECAST) {
            require(sanitized.mountPoint.isNotBlank()) { "Mount point is empty" }
            require(sanitized.username.isNotBlank()) { "Source username is empty" }
        }

        val encoder = Mp3Encoder()
        encoder.configure(
            sanitized.sampleRate,
            sanitized.channels,
            sanitized.bitrate,
            sanitized.encoderType
        )
        val client = when (sanitized.serverType) {
            ServerType.ICECAST -> IcecastClient(encoder)
            ServerType.SHOUTCAST -> ShoutcastClient(encoder)
        }
        try {
            client.connect(sanitized).getOrThrow()
            val target = when (sanitized.serverType) {
                ServerType.ICECAST ->
                    "${sanitized.host}:${sanitized.port}${sanitized.mountPoint}"
                ServerType.SHOUTCAST ->
                    "${sanitized.host}:${sanitized.port}" +
                        if (sanitized.shoutcastStreamId.trim().let { it.isNotEmpty() && it != "1" }) {
                            " (stream ${sanitized.shoutcastStreamId.trim()})"
                        } else {
                            ""
                        }
            }
            "Success — server accepted login: $target"
        } finally {
            try {
                client.disconnect()
            } catch (_: Exception) {
            }
            encoder.release()
        }
    }
}
