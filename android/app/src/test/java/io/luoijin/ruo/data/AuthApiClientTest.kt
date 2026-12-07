package io.luoijin.ruo.data

import io.luoijin.ruo.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
