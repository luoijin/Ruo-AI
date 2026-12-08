package io.luoijin.ruo.data

import io.luoijin.ruo.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton

enum class AuthFailureCode {
    INVITE_REQUIRED,
    INVALID_INVITE,
    INVITE_EXPIRED,
    INVALID_OTP,
    EXPIRED_OTP,
    TOO_MANY_ATTEMPTS,
    VALIDATION_ERROR,
    UNAUTHENTICATED,
    RATE_LIMITED,
    NETWORK,
    INTERNAL,
}

data class AuthFailure(
    val code: AuthFailureCode,
    val retryAfterSec: Long? = null,
)

sealed interface AuthResult<out T> {
    data class Success<T>(val value: T) : AuthResult<T>
    data class Error(val failure: AuthFailure) : AuthResult<Nothing>
}

data class AuthUser(
    val id: String,
    val email: String,
    val uiLang: String,
    val preferredAiLang: String,
)

data class AuthSuccess(
    val tokens: StoredTokens,
    val user: AuthUser,
)

@Singleton
class AuthApiClient @Inject constructor() {
    suspend fun requestEmailOtp(
        baseUrl: String,
        email: String,
        inviteCode: String?,
    ): AuthResult<Unit> {
        val payload = JSONObject().put("email", email.trim())
        if (!inviteCode.isNullOrBlank()) {
            payload.put("invite_code", inviteCode.trim())
        }
        return postJson(baseUrl, "/v1/auth/email/request", payload) {}
    }

    suspend fun verifyEmailOtp(
        baseUrl: String,
        email: String,
        code: String,
    ): AuthResult<AuthSuccess> {
        val payload = JSONObject()
            .put("email", email.trim())
            .put("code", code.trim())
        return postJson(baseUrl, "/v1/auth/email/verify", payload) { json ->
            val tokensJson = json.getJSONObject("tokens")
            val userJson = json.getJSONObject("user")
            AuthSuccess(
                tokens = StoredTokens(
                    accessToken = tokensJson.getString("access_token"),
                    refreshToken = tokensJson.getString("refresh_token"),
                ),
                user = AuthUser(
                    id = userJson.getString("id"),
                    email = userJson.getString("email"),
                    uiLang = userJson.optString("ui_lang", "en"),
                    preferredAiLang = userJson.optString("preferred_ai_lang", "en"),
                ),
            )
        }
    }

    suspend fun refreshTokens(
        baseUrl: String,
        refreshToken: String,
    ): AuthResult<StoredTokens> {
        val payload = JSONObject().put("refresh_token", refreshToken)
        return postJson(baseUrl, "/v1/auth/refresh", payload) { json ->
            StoredTokens(
                accessToken = json.getString("access_token"),
                refreshToken = json.getString("refresh_token"),
            )
        }
    }

    suspend fun getMe(
        baseUrl: String,
        accessToken: String,
    ): AuthResult<AuthUser> = requestJson(
        baseUrl = baseUrl,
        method = "GET",
        path = "/v1/me",
        accessToken = accessToken,
        payload = null,
        parse = ::parseAuthUser,
    )

    suspend fun updateMe(
        baseUrl: String,
        accessToken: String,
        uiLang: String? = null,
        preferredAiLang: String? = null,
    ): AuthResult<AuthUser> {
        val payload = JSONObject().apply {
            if (uiLang != null) put("ui_lang", uiLang)
            if (preferredAiLang != null) put("preferred_ai_lang", preferredAiLang)
        }
        return requestJson(
            baseUrl = baseUrl,
            method = "PATCH",
            path = "/v1/me",
            accessToken = accessToken,
            payload = payload,
            parse = ::parseAuthUser,
        )
    }

    suspend fun deleteMe(
        baseUrl: String,
        accessToken: String,
    ): AuthResult<Unit> = requestJson(
        baseUrl = baseUrl,
        method = "DELETE",
        path = "/v1/me",
        accessToken = accessToken,
        payload = null,
        parse = {},
    )

    private fun parseAuthUser(json: JSONObject): AuthUser = AuthUser(
        id = json.getString("id"),
        email = json.getString("email"),
        uiLang = json.optString("ui_lang", "en"),
        preferredAiLang = json.optString("preferred_ai_lang", "auto"),
    )

    private suspend fun <T> postJson(
        baseUrl: String,
        path: String,
        payload: JSONObject,
        parse: (JSONObject) -> T,
    ): AuthResult<T> = requestJson(
        baseUrl = baseUrl,
        method = "POST",
        path = path,
        accessToken = null,
        payload = payload,
        parse = parse,
    )

    private suspend fun <T> requestJson(
        baseUrl: String,
        method: String,
        path: String,
        accessToken: String?,
        payload: JSONObject?,
        parse: (JSONObject) -> T,
    ): AuthResult<T> = withContext(Dispatchers.IO) {
        if (!isTransportAllowed(baseUrl)) {
            return@withContext AuthResult.Error(AuthFailure(AuthFailureCode.VALIDATION_ERROR))
        }
        val targetUrl = URL(baseUrl.trimEnd('/') + path)
        var conn: HttpURLConnection? = null
        try {
            conn = (targetUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
                if (accessToken != null) {
                    setRequestProperty("Authorization", "Bearer $accessToken")
                }
                if (payload != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }
            if (payload != null) {
                val bytes = payload.toString().toByteArray(StandardCharsets.UTF_8)
                conn.outputStream.use { it.write(bytes) }
            }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status in 200..299) {
                AuthResult.Success(parse(JSONObject(body)))
            } else {
                AuthResult.Error(mapErrorResponse(status, body))
            }
        } catch (_: IOException) {
            AuthResult.Error(AuthFailure(AuthFailureCode.NETWORK))
        } catch (_: JSONException) {
            AuthResult.Error(AuthFailure(AuthFailureCode.INTERNAL))
        } finally {
            conn?.disconnect()
        }
    }

    companion object {
        internal fun isTransportAllowed(baseUrl: String): Boolean {
            val uri = runCatching { URI(baseUrl.trim()) }.getOrNull() ?: return false
            if (uri.scheme == "https") return true
            return BuildConfig.DEBUG &&
                uri.scheme == "http" &&
                uri.host in setOf("localhost", "127.0.0.1", "[::1]")
        }

        private val CODE_REGEX = Regex("\"code\"\\s*:\\s*\"([^\"]+)\"")
        private val RETRY_AFTER_REGEX = Regex("\"retry_after_sec\"\\s*:\\s*(\\d+)")

        internal fun mapErrorResponse(status: Int, body: String): AuthFailure {
            val codeStr = CODE_REGEX.find(body)?.groupValues?.get(1).orEmpty()
            val retryAfter = RETRY_AFTER_REGEX.find(body)?.groupValues?.get(1)?.toLongOrNull()
            val code = when (codeStr) {
                "INVITE_REQUIRED" -> AuthFailureCode.INVITE_REQUIRED
                "INVALID_INVITE" -> AuthFailureCode.INVALID_INVITE
                "INVITE_EXPIRED" -> AuthFailureCode.INVITE_EXPIRED
                "INVALID_OTP" -> AuthFailureCode.INVALID_OTP
                "EXPIRED_OTP" -> AuthFailureCode.EXPIRED_OTP
                "TOO_MANY_ATTEMPTS" -> AuthFailureCode.TOO_MANY_ATTEMPTS
                "VALIDATION_ERROR" -> AuthFailureCode.VALIDATION_ERROR
                "RATE_LIMIT_EXCEEDED" -> AuthFailureCode.RATE_LIMITED
                "UNAUTHORIZED", "INVALID_TOKEN", "INVALID_REFRESH_TOKEN", "TOKEN_EXPIRED", "TOKEN_REVOKED" ->
                    AuthFailureCode.UNAUTHENTICATED
                else -> when (status) {
                    401 -> AuthFailureCode.UNAUTHENTICATED
                    422 -> AuthFailureCode.VALIDATION_ERROR
                    429 -> AuthFailureCode.RATE_LIMITED
                    else -> AuthFailureCode.INTERNAL
                }
            }
            return AuthFailure(code, retryAfter)
        }
    }
}
