package com.fczcaster.core.streaming.protocol

import com.fczcaster.core.common.AppLogger
import com.fczcaster.core.model.ServerType
import com.fczcaster.core.model.SongTitleState
import com.fczcaster.core.model.StreamConfig
import com.fczcaster.core.streaming.protocol.ShoutcastClient.Companion.sidOrDefault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Sends the song title to the server ("now playing").
 *
 * A source doesn't put titles into the audio; it tells the server through a separate web request:
 *   Icecast      GET /admin/metadata?mount=/m&mode=updinfo&song=…   (source login)
 *   SHOUTcast    GET /admin.cgi?sid=N&mode=updinfo&song=…&pass=…
 *
 * SHOUTcast hosts differ in two ways, and a wrong guess is refused, often silently:
 *   - Login: DJ accounts ("name:password") need the WHOLE login as pass; plain servers just the password.
 *   - Port: the request belongs on the listener port. The source may be on that port, or one above it.
 * So the likely combinations are tried in order, and the server's own status page is asked which
 * title it shows. The combination that works is remembered for the rest of the show.
 *
 * Raw sockets on purpose: old SHOUTcast servers answer "ICY 200 OK" or simply hang up, which
 * HttpURLConnection reports as a failure even though the title was accepted.
 */
class StreamMetadataUpdater {
    private data class Route(val port: Int, val path: String, val basicAuth: String?, val label: String)

    /** Whether the server's status page showed our title: yes, no (it shows another), or can't tell. */
    private enum class Seen { YES, NO, UNKNOWN }

    private var known: String? = null
    private var fullTries = 0

    /** [sourcePort] is the port the audio connection really uses (SHOUTcast may be port + 1). */
    suspend fun update(config: StreamConfig, sourcePort: Int, title: String): SongTitleState = withContext(Dispatchers.IO) {
        val c = config.sanitized()
        val clean = title.replace(Regex("\\s+"), " ").trim().take(255)
        val all = routes(c, sourcePort, encode(clean))
        val best = all.firstOrNull { it.label == known }
        // After a few songs without any luck, stop knocking on every door (some servers ban for it).
        val order = if (best != null) listOf(best) + (all - best) else if (fullTries < MAX_FULL_TRIES) all else all.take(1)
        if (best == null) fullTries++

        var accepted: Route? = null
        for (route in order) {
            val reply = request(c, route)
            AppLogger.i(TAG, "Title via ${route.label}: ${reply.summary}")
            if (!reply.ok) continue
            when (seen(c, sourcePort, clean)) {
                Seen.YES -> {
                    known = route.label
                    AppLogger.i(TAG, "Server shows: ${clean.take(80)}")
                    return@withContext SongTitleState.SHOWN
                }
                Seen.UNKNOWN -> {
                    // No readable status page: a clear "accepted" is the best proof there is.
                    if (reply.clear) {
                        known = route.label
                        return@withContext SongTitleState.SENT
                    }
                    if (accepted == null) accepted = route
                }
                Seen.NO -> Unit // accepted but not shown: wrong door, try the next
            }
        }
        if (accepted != null) SongTitleState.SENT
        else {
            AppLogger.w(TAG, "The server did not take the song title")
            SongTitleState.REFUSED
        }
    }

    private fun routes(c: StreamConfig, sourcePort: Int, song: String): List<Route> {
        fun basic(user: String, pass: String) =
            Base64.getEncoder().encodeToString("$user:$pass".toByteArray(StandardCharsets.UTF_8))
        if (c.serverType == ServerType.ICECAST) {
            val path = "/admin/metadata?mount=${encode(c.mountPoint)}&mode=updinfo&charset=UTF-8&song=$song"
            return listOf(Route(c.port, path, basic(c.username, c.password), "icecast:${c.port}"))
        }
        val sid = sidOrDefault(c.shoutcastStreamId)
        val login = ShoutcastClient.loginFor(c).replace(Regex(":#\\w+$"), "") // ":#2" only picks the stream at login
        val short = login.substringAfterLast(':')
        val passes = listOf(login, short).distinct()
        val source = if (sourcePort > 0) sourcePort else c.port
        // Connected one above what was typed: the typed port is the listener port. Otherwise it may be either.
        val ports = if (source == c.port + 1) listOf(c.port, source) else listOf(c.port, c.port - 1)
        return buildList {
            for (port in ports) for (pass in passes) {
                add(Route(port, "/admin.cgi?sid=${encode(sid)}&mode=updinfo&song=$song&pass=${encode(pass)}", null,
                    "shoutcast:$port:${if (pass == login && ':' in login) "account" else "password"}"))
            }
            // Radio panels that accept SHOUTcast DJs through an Icecast-style door (AzuraCast and others).
            val user = login.substringBefore(':', "source")
            for (port in ports) add(Route(port, "/admin/metadata?mount=%2F&mode=updinfo&song=$song", basic(user, short), "panel:$port"))
        }
    }

    // ------------------------------------------------------------------ asking the server

    private suspend fun seen(c: StreamConfig, sourcePort: Int, title: String): Seen {
        val wanted = plain(title)
        if (wanted.length < 4) return Seen.UNKNOWN // e.g. an Urdu title: nothing safe to compare
        var readable = false
        for (wait in CHECK_WAITS_MS) {
            delay(wait)
            for (shown in shownTitles(c, sourcePort)) {
                readable = true
                if (plain(shown).contains(wanted) || (plain(shown).length >= 12 && wanted.startsWith(plain(shown)))) return Seen.YES
            }
            if (!readable) return Seen.UNKNOWN
        }
        return Seen.NO
    }

    private fun shownTitles(c: StreamConfig, sourcePort: Int): List<String> {
        fun page(port: Int, path: String): String? =
            request(c, Route(port, path, null, "status")).takeIf { it.clear }?.body
        if (c.serverType == ServerType.ICECAST) {
            val json = page(c.port, "/status-json.xsl") ?: return emptyList()
            // Several mounts share the page; any of them showing our title is fine.
            return TITLE_JSON.findAll(json).map { unescape(it.groupValues[1]) }.toList()
        }
        val sid = sidOrDefault(c.shoutcastStreamId)
        for (port in listOf(c.port, sourcePort - 1, c.port - 1).filter { it > 0 }.distinct()) {
            page(port, "/stats?sid=$sid&json=1")?.let { json ->
                SONG_JSON.find(json)?.let { return listOf(unescape(it.groupValues[1])) }
            }
            // SHOUTcast 1: seven values separated by commas, the title is the rest.
            page(port, "/7.html")?.let { html ->
                val fields = html.replace(Regex("<[^>]*>"), " ").trim().split(",", limit = 7)
                if (fields.size == 7) return listOf(unescape(fields[6]))
            }
        }
        return emptyList()
    }

    // ------------------------------------------------------------------ plumbing

    /** [clear] = a real "200 OK"; [ok] also counts servers that hang up without a word. */
    private class Reply(val ok: Boolean, val clear: Boolean, val body: String, val summary: String)

    private fun request(c: StreamConfig, route: Route): Reply = try {
        StreamSocketHelper.openSocket(c.host, route.port, CONNECT_MS, READ_MS, useTls = c.useTls && c.serverType == ServerType.ICECAST).use { sock ->
            val head = buildString {
                append("GET ${route.path} HTTP/1.0\r\n")
                append("Host: ${c.host}:${route.port}\r\n")
                append("User-Agent: Mozilla/5.0 (compatible; FCZcaster)\r\n") // SHOUTcast 1 insists on "Mozilla"
                route.basicAuth?.let { append("Authorization: Basic $it\r\n") }
                append("Connection: close\r\n\r\n")
            }
            sock.getOutputStream().apply { write(head.toByteArray(StandardCharsets.UTF_8)); flush() }
            val bytes = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            val stopAt = System.nanoTime() + READ_MS * 1_000_000L
            try {
                while (bytes.size() < MAX_BODY && System.nanoTime() < stopAt) {
                    val n = sock.getInputStream().read(buffer)
                    if (n < 0) break
                    bytes.write(buffer, 0, n)
                }
            } catch (_: java.io.IOException) {
                // Slow or rude end of the answer: judge what has arrived.
            }
            val text = String(bytes.toByteArray(), StandardCharsets.UTF_8)
            val status = text.lineSequence().firstOrNull().orEmpty().trim()
            val code = status.split(' ').getOrNull(1)?.toIntOrNull()
            val body = text.substringAfter("\r\n\r\n", text.substringAfter("\n\n", text))
            val refused = REFUSED.containsMatchIn(body.take(1500)) && route.label != "status"
            val good = code != null && code in 200..299 && !refused
            Reply(
                ok = good || text.isBlank(), clear = good, body = body,
                summary = when {
                    text.isBlank() -> "no answer"
                    refused -> "$status, refused"
                    else -> status.take(60)
                }
            )
        }
    } catch (e: Exception) {
        Reply(ok = false, clear = false, body = "", summary = "failed (${e.message?.take(60)})")
    }

    /** RFC 3986 encoding (space -> %20, not '+'); some servers display '+' literally. */
    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    /** Letters and digits only, so quotes, accents and encodings can't fool the comparison. */
    private fun plain(value: String): String = value.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }

    private fun unescape(value: String): String = value
        .replace(Regex("\\\\u([0-9a-fA-F]{4})")) { it.groupValues[1].toInt(16).toChar().toString() }
        .replace(Regex("&#(\\d{1,5});")) { it.groupValues[1].toInt().toChar().toString() }
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">")
        .replace("\\/", "/").replace("\\\"", "\"")

    private companion object {
        const val TAG = "StreamMetadata"
        const val CONNECT_MS = 5_000
        const val READ_MS = 4_000
        const val MAX_BODY = 64 * 1024
        const val MAX_FULL_TRIES = 3
        val CHECK_WAITS_MS = longArrayOf(700, 1_500, 2_500)
        val REFUSED = Regex("invalid|denied|unauthori[sz]ed|incorrect|<return>0</return>|not accept|does not exist", RegexOption.IGNORE_CASE)
        val SONG_JSON = Regex("\"songtitle\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
        val TITLE_JSON = Regex("\"(?:title|yp_currently_playing)\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
    }
}
