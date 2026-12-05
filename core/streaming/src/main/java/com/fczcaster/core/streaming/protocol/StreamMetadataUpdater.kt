package com.fczcaster.core.streaming.protocol

import android.util.Base64
import com.fczcaster.core.common.AppLogger
import com.fczcaster.core.model.ServerType
import com.fczcaster.core.model.StreamConfig
import com.fczcaster.core.streaming.protocol.ShoutcastClient.Companion.sidOrDefault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * "Now playing" metadata. FCZCaster sent none, so listeners only ever saw the station name.
 *
 * Note on the protocol: a SOURCE client does not inject inline ICY `StreamTitle='...'` blocks
 * into the audio. Byte-interval (icy-metaint) injection happens server -> listener and is done
 * by Icecast/SHOUTcast. A source pushes titles out-of-band:
 *   Icecast        GET /admin/metadata?mount=/m&mode=updinfo&song=...&charset=UTF-8 (Basic auth;
 *                  the mount's source credentials are accepted)
 *   SHOUTcast v1   GET /admin.cgi?mode=updinfo&song=...&pass=...  (needs a "Mozilla" User-Agent)
 *   SHOUTcast v2   same, plus sid=N for multi-stream servers
 * So corrupt audio frames from metadata are not a risk in this design.
 *
 * Call from the track-change callback (MusicPlayerEngine.onQueueIndexChanged); rate-limit to
 * roughly one update per 5 s. Ogg streams carry titles in-stream (Vorbis comments); that only
 * matters if Ogg/Opus is added.
 */
object StreamMetadataUpdater {
    private const val TAG = "StreamMetadata"
    private const val TIMEOUT_MS = 8_000

    suspend fun update(config: StreamConfig, title: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val c = config.sanitized()
            val song = encode(title.trim().take(255))
            val url = when (c.serverType) {
                ServerType.ICECAST -> {
                    val scheme = if (c.useTls) "https" else "http"
                    "$scheme://${c.host}:${c.port}/admin/metadata?mount=${encode(c.mountPoint)}" +
                        "&mode=updinfo&charset=UTF-8&song=$song"
                }
                ServerType.SHOUTCAST -> {
                    val sid = sidOrDefault(c.shoutcastStreamId)
                    val pass = c.password.substringAfterLast(':') // "user:pass" logins -> admin pass part
                    "http://${c.host}:${c.port}/admin.cgi?" +
                        (if (sid != "1") "sid=$sid&" else "") +
                        "mode=updinfo&song=$song&pass=${encode(pass)}"
                }
            }
            val conn = URL(url).openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = TIMEOUT_MS
                conn.readTimeout = TIMEOUT_MS
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (compatible; FCZCaster/2.0)")
                if (c.serverType == ServerType.ICECAST) {
                    val auth = Base64.encodeToString(
                        "${c.username}:${c.password}".toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP
                    )
                    conn.setRequestProperty("Authorization", "Basic $auth")
                }
                val code = conn.responseCode
                check(code in 200..299) { "Metadata update rejected: HTTP $code" }
                AppLogger.i(TAG, "Now playing -> ${title.take(80)}")
            } finally {
                conn.disconnect()
            }
        }.onFailure { AppLogger.w(TAG, "Metadata update failed: ${it.message}") }
    }

    /** RFC 3986 encoding (space -> %20, not '+'); some servers display '+' literally. */
    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
