package com.fczcaster.guestcall

import android.util.Log
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GuestCallApi @Inject constructor() {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()
    private val gson = Gson()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun create(baseUrl: String): ApiResult = post(baseUrl, mapOf("action" to "create"))

    suspend fun join(baseUrl: String, code: String): ApiResult =
        post(baseUrl, mapOf("action" to "join", "code" to code))

    /** Host poll. With [hostKey] the server also keeps the invite alive past its TTL (long shows). */
    suspend fun status(baseUrl: String, code: String, hostKey: String = ""): ApiResult =
        post(baseUrl, mapOf("action" to "status", "code" to code, "hostKey" to hostKey))

    suspend fun end(baseUrl: String, code: String, hostKey: String = ""): ApiResult =
        post(baseUrl, mapOf("action" to "end", "code" to code, "hostKey" to hostKey))

    /** Remove one guest from the room (host only). Their slot is freed and they are told to leave. */
    suspend fun kick(baseUrl: String, code: String, hostKey: String, uid: Int): ApiResult =
        post(baseUrl, mapOf("action" to "kick", "code" to code, "hostKey" to hostKey, "uid" to uid.toString()))

    /** Fresh Agora token for the host before the current one expires (onTokenPrivilegeWillExpire). */
    suspend fun renew(baseUrl: String, code: String, hostKey: String): ApiResult =
        post(baseUrl, mapOf("action" to "renew", "code" to code, "hostKey" to hostKey))

    private suspend fun post(baseUrl: String, body: Map<String, String>): ApiResult =
        withContext(Dispatchers.IO) {
            val endpoint = normalizeApiUrl(baseUrl)
            try {
                val request = Request.Builder()
                    .url(endpoint)
                    .post(gson.toJson(body).toRequestBody(jsonType))
                    .header("Accept", "application/json")
                    .build()
                client.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    val parsed = runCatching { gson.fromJson(raw, ApiResult::class.java) }.getOrNull()
                    when {
                        parsed != null && (parsed.ok || !parsed.error.isNullOrBlank()) -> parsed
                        parsed != null -> parsed.copy(
                            ok = false,
                            error = parsed.error ?: "Create failed (empty token/fields) HTTP ${response.code}"
                        )
                        else -> {
                            Log.e(TAG, "Bad JSON from $endpoint code=${response.code} body=${raw.take(240)}")
                            ApiResult(
                                ok = false,
                                error = if (raw.isBlank()) {
                                    "HTTP ${response.code} from server"
                                } else {
                                    "Bad server response (${response.code})"
                                }
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "GuestCall API failed endpoint=$endpoint", e)
                ApiResult(ok = false, error = e.message ?: "Network error")
            }
        }

    companion object {
        private const val TAG = "GuestCallApi"

        fun normalizeApiUrl(baseUrl: String): String {
            val trimmed = baseUrl.trim().trimEnd('/')
            return when {
                trimmed.isEmpty() -> trimmed
                trimmed.endsWith("/api.php", ignoreCase = true) -> trimmed
                else -> "$trimmed/api.php"
            }
        }
    }
}

/** Must keep field names for Gson in release (see proguard-rules). */
data class ApiResult(
    @SerializedName("ok") val ok: Boolean = false,
    @SerializedName("error") val error: String? = null,
    @SerializedName("code") val code: String? = null,
    @SerializedName("roomId") val roomId: String? = null,
    @SerializedName("appId") val appId: String? = null,
    @SerializedName("uid") val uid: Int? = null,
    @SerializedName("token") val token: String? = null,
    @SerializedName("role") val role: String? = null,
    @SerializedName("inviteUrl") val inviteUrl: String? = null,
    @SerializedName("status") val status: String? = null,
    @SerializedName("expiresAt") val expiresAt: Long? = null,
    @SerializedName("guestCount") val guestCount: Int? = null,
    @SerializedName("maxGuests") val maxGuests: Int? = null,
    /** Secret proving we are the host (required by end / renew / keep-alive). */
    @SerializedName("hostKey") val hostKey: String? = null,
    /** Host status only (server v3+): who is in the room. Null on older servers. */
    @SerializedName("participants") val participants: List<ApiParticipant>? = null
)

data class ApiParticipant(
    @SerializedName("uid") val uid: Int? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("joinedAt") val joinedAt: Long? = null
)
