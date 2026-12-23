package com.evertrail.gymcoach.llm

import com.evertrail.gymcoach.data.CoachBackendConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Client for the generic multi-app LLM backend (see
 * ~/workspace/projects/llm-backend): POST {baseUrl}/v1/chat with a
 * per-app Bearer key. The coach persona lives server-side, so this
 * client never sends a system message — [ChatRole] has no SYSTEM value
 * by construction.
 *
 * The API key is user-entered, stored only on device (see
 * SettingsRepository's separate coach-backend store), and is never
 * logged here. Nothing is baked into the APK.
 */

enum class ChatRole(val wireName: String) { USER("user"), ASSISTANT("assistant") }

data class ChatMessage(val role: ChatRole, val content: String)

data class BackendChatReply(
    val reply: String,
    val sessionId: String?,
    val totalTokens: Int?
)

/** Typed failures so the UI can be honest about what actually happened. */
sealed interface BackendChatError {
    /** No base URL and/or API key saved yet. */
    data object NotConfigured : BackendChatError

    /** Saved base URL does not pass [validateCoachBackendUrl]. */
    data class InvalidUrl(val reason: String) : BackendChatError

    /** Network-level failure (DNS, connect, timeout, cleartext block). */
    data class Unreachable(val detail: String) : BackendChatError

    /** 401 unauthorized — key missing/invalid/revoked. */
    data object Auth : BackendChatError

    /** 429 rate_limited. */
    data object RateLimited : BackendChatError

    /** 402 budget_exceeded — not transient. */
    data object BudgetExceeded : BackendChatError

    /** Any other structured backend error, or an unparsable response. */
    data class Server(
        val code: String?,
        val message: String,
        val httpStatus: Int?
    ) : BackendChatError
}

sealed interface BackendChatResult {
    data class Success(val reply: BackendChatReply) : BackendChatResult
    data class Failure(val error: BackendChatError) : BackendChatResult
}

// ---------------------------------------------------------------------------
// Base-URL validation (pure; unit-tested)
// ---------------------------------------------------------------------------

sealed interface CoachBackendUrlResult {
    /**
     * @property normalized scheme://host[:port][/path] with no trailing
     * slash, ready to append "/v1/chat".
     * @property cleartextDev true for http:// to localhost/LAN — allowed
     * for development only; the UI must warn that traffic (including the
     * API key) is unencrypted.
     */
    data class Valid(val normalized: String, val cleartextDev: Boolean) :
        CoachBackendUrlResult

    data class Invalid(val reason: String) : CoachBackendUrlResult
}

private fun isPrivateOrLocalHost(host: String): Boolean {
    val h = host.lowercase().removeSurrounding("[", "]")
    if (h == "localhost" || h == "::1" || h.endsWith(".local")) return true
    val parts = h.split('.').map { it.toIntOrNull() }
    if (parts.size != 4 || parts.any { it == null || it !in 0..255 }) return false
    val (a, b) = parts[0]!! to parts[1]!!
    return a == 127 || a == 10 ||
        (a == 172 && b in 16..31) ||
        (a == 192 && b == 168)
}

/**
 * https anywhere; http only for localhost / private-LAN development
 * hosts. No credentials, query, or fragment in the base URL (the key
 * goes in the Authorization header, never the URL).
 */
fun validateCoachBackendUrl(raw: String): CoachBackendUrlResult {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return CoachBackendUrlResult.Invalid("Enter a backend URL.")
    if (trimmed.any { it.isWhitespace() }) {
        return CoachBackendUrlResult.Invalid("URL must not contain spaces.")
    }
    val uri = try {
        URI(trimmed)
    } catch (e: Exception) {
        return CoachBackendUrlResult.Invalid("That doesn't look like a valid URL.")
    }
    val scheme = uri.scheme?.lowercase()
        ?: return CoachBackendUrlResult.Invalid("URL must start with https://")
    if (scheme != "https" && scheme != "http") {
        return CoachBackendUrlResult.Invalid("URL must start with https://")
    }
    if (uri.userInfo != null) {
        return CoachBackendUrlResult.Invalid(
            "Don't put credentials in the URL — use the API key field."
        )
    }
    if (uri.rawQuery != null || uri.rawFragment != null) {
        return CoachBackendUrlResult.Invalid("Base URL must not contain a query or fragment.")
    }
    val host = uri.host
        ?: return CoachBackendUrlResult.Invalid("URL is missing a valid host name.")
    if (uri.port != -1 && uri.port !in 1..65535) {
        return CoachBackendUrlResult.Invalid("Port must be between 1 and 65535.")
    }
    val cleartextDev = scheme == "http"
    if (cleartextDev && !isPrivateOrLocalHost(host)) {
        return CoachBackendUrlResult.Invalid(
            "http:// is only allowed for localhost or a LAN address in " +
                "development. Use https:// for a real backend."
        )
    }
    val path = (uri.rawPath ?: "").trimEnd('/')
    val hostForUrl = if (host.contains(':')) "[$host]" else host.lowercase()
    val portPart = if (uri.port != -1) ":${uri.port}" else ""
    return CoachBackendUrlResult.Valid(
        normalized = "$scheme://$hostForUrl$portPart$path",
        cleartextDev = cleartextDev
    )
}

// ---------------------------------------------------------------------------
// Wire format (pure; unit-tested)
// ---------------------------------------------------------------------------

/**
 * Request body for POST /v1/chat. With a [sessionId] the caller sends
 * only the new message(s); the server prepends persona + stored history.
 */
internal fun buildChatRequestBody(messages: List<ChatMessage>, sessionId: String?): String {
    val arr = JSONArray()
    for (m in messages) {
        arr.put(JSONObject().put("role", m.role.wireName).put("content", m.content))
    }
    val obj = JSONObject()
        .put("messages", arr)
        .put("stream", false)
    if (!sessionId.isNullOrBlank()) obj.put("session_id", sessionId)
    return obj.toString()
}

/** Maps an HTTP response to a typed result. Never throws. */
internal fun parseChatResponse(httpStatus: Int, body: String): BackendChatResult {
    val obj = try {
        if (body.isBlank()) null else JSONObject(body)
    } catch (e: Exception) {
        null
    }
    if (httpStatus in 200..299) {
        val reply = obj?.optString("reply")?.takeIf { it.isNotBlank() }
            ?: return BackendChatResult.Failure(
                BackendChatError.Server(
                    code = null,
                    message = "Backend returned an empty or unreadable reply.",
                    httpStatus = httpStatus
                )
            )
        return BackendChatResult.Success(
            BackendChatReply(
                reply = reply,
                sessionId = obj.optString("session_id").takeIf { it.isNotBlank() },
                totalTokens = obj.optJSONObject("usage")
                    ?.takeIf { it.has("total_tokens") && !it.isNull("total_tokens") }
                    ?.optInt("total_tokens")
            )
        )
    }
    val errorObj = obj?.optJSONObject("error")
    val code = errorObj?.optString("code")?.takeIf { it.isNotBlank() }
    val message = errorObj?.optString("message")?.takeIf { it.isNotBlank() }
    val error: BackendChatError = when {
        code == "unauthorized" || httpStatus == 401 -> BackendChatError.Auth
        code == "rate_limited" || httpStatus == 429 -> BackendChatError.RateLimited
        code == "budget_exceeded" || httpStatus == 402 -> BackendChatError.BudgetExceeded
        else -> BackendChatError.Server(
            code = code,
            message = message ?: "Backend error (HTTP $httpStatus).",
            httpStatus = httpStatus
        )
    }
    return BackendChatResult.Failure(error)
}

// ---------------------------------------------------------------------------
// Client
// ---------------------------------------------------------------------------

class BackendChatClient(
    private val http: OkHttpClient = defaultHttpClient()
) {
    /**
     * One chat turn. Retries exactly once on a network-level failure
     * (never on an HTTP error — auth/rate-limit/budget answers would
     * not change, and retrying them is how retry storms start).
     */
    suspend fun chat(
        config: CoachBackendConfig,
        messages: List<ChatMessage>,
        sessionId: String?,
        userId: String?
    ): BackendChatResult {
        if (config.baseUrl.isBlank() || config.apiKey.isBlank()) {
            return BackendChatResult.Failure(BackendChatError.NotConfigured)
        }
        val url = when (val v = validateCoachBackendUrl(config.baseUrl)) {
            is CoachBackendUrlResult.Invalid ->
                return BackendChatResult.Failure(BackendChatError.InvalidUrl(v.reason))
            is CoachBackendUrlResult.Valid -> v.normalized + "/v1/chat"
        }
        if (messages.isEmpty() || messages.any { it.content.isBlank() }) {
            return BackendChatResult.Failure(
                BackendChatError.Server(null, "Nothing to send.", null)
            )
        }
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${config.apiKey.trim()}")
            .header("Content-Type", "application/json")
            .apply {
                if (!userId.isNullOrBlank()) header("X-User-Id", userId)
            }
            .post(
                buildChatRequestBody(messages, sessionId)
                    .toRequestBody("application/json".toMediaType())
            )
            .build()

        var lastIo: IOException? = null
        for (attempt in 0..1) {
            try {
                return withContext(Dispatchers.IO) {
                    http.newCall(request).execute().use { resp ->
                        parseChatResponse(resp.code, resp.body?.string() ?: "")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastIo = e
                if (attempt == 0) delay(RETRY_DELAY_MS)
            }
        }
        val detail = lastIo?.message ?: "network error"
        val friendly = if (detail.contains("Cleartext", ignoreCase = true)) {
            "Android blocked cleartext http:// to this host. Use https://, " +
                "or http://localhost for local development."
        } else {
            "Could not reach the backend ($detail)."
        }
        return BackendChatResult.Failure(BackendChatError.Unreachable(friendly))
    }

    companion object {
        private const val RETRY_DELAY_MS = 400L

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            // LLM replies are slow; read/call budgets reflect that.
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(75, TimeUnit.SECONDS)
            .build()
    }
}
