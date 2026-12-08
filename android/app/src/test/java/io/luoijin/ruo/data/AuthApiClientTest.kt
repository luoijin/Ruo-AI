package io.luoijin.ruo.data

import io.luoijin.ruo.BuildConfig
import kotlinx.coroutines.runBlocking
import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets

class AuthApiClientTest {
    @Test
    fun transportPolicyAllowsHttpsAndRejectsNonLoopbackCleartext() {
        assertTrue(AuthApiClient.isTransportAllowed("https://api.ruo.ai"))
        assertFalse(AuthApiClient.isTransportAllowed("http://api.ruo.ai"))
        assertEquals(
            BuildConfig.DEBUG,
            AuthApiClient.isTransportAllowed("http://localhost:8000"),
        )
        assertEquals(
            BuildConfig.DEBUG,
            AuthApiClient.isTransportAllowed("http://127.0.0.1:8000"),
        )
    }

    @Test
    fun mapsProblemJsonCodesWithoutEchoingDetail() {
        val inviteErr = AuthApiClient.mapErrorResponse(
            403,
            """{"code":"INVITE_REQUIRED","detail":"secret detail"}""",
        )
        assertEquals(AuthFailureCode.INVITE_REQUIRED, inviteErr.code)

        val rateErr = AuthApiClient.mapErrorResponse(
            429,
            """{"code":"RATE_LIMIT_EXCEEDED","retry_after_sec":42}""",
        )
        assertEquals(AuthFailureCode.RATE_LIMITED, rateErr.code)
        assertEquals(42L, rateErr.retryAfterSec)

        val tokenErr = AuthApiClient.mapErrorResponse(
            401,
            """{"code":"TOKEN_REVOKED"}""",
        )
        assertEquals(AuthFailureCode.UNAUTHENTICATED, tokenErr.code)
    }

    @Test
    fun deleteMeUsesAuthenticatedDeleteRequest() = runBlocking {
        var deleted = false
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/me") { exchange ->
            assertEquals("DELETE", exchange.requestMethod)
            assertEquals("Bearer account-token", exchange.requestHeaders.getFirst("Authorization"))
            deleted = true
            val response = """{"status":"ok"}""".toByteArray(StandardCharsets.UTF_8)
            exchange.sendResponseHeaders(200, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        server.start()
        try {
            val result = AuthApiClient().deleteMe(
                baseUrl = "http://127.0.0.1:${server.address.port}",
                accessToken = "account-token",
            )
            assertTrue(result is AuthResult.Success)
            assertTrue(deleted)
        } finally {
            server.stop(0)
        }
    }
}
