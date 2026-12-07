package io.luoijin.ruo.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.luoijin.ruo.BuildConfig
import io.luoijin.ruo.core.rustbridge.CoreFailureCode
import io.luoijin.ruo.core.rustbridge.RuoClient
import io.luoijin.ruo.core.rustbridge.SafeCoreError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RuoSessionCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionPreferences: SessionPreferences,
    private val authApiClient: AuthApiClient,
) {
    private val clientMutex = Mutex()
    private val refreshMutex = Mutex()
    @Volatile
    private var client: RuoClient? = null

    suspend fun getClient(): RuoClient = clientMutex.withLock {
        val existing = client
        if (existing != null) {
            applyCurrentSession(existing)
            return existing
        }
        val opened = withContext(Dispatchers.IO) {
            RuoClient.open(context, Dispatchers.Main.immediate)
        }
        applyCurrentSession(opened)
        client = opened
        opened
    }

    private fun applyCurrentSession(ruoClient: RuoClient) {
        val tokens = sessionPreferences.readTokens() ?: return
        ruoClient.setSession(
            accessToken = tokens.accessToken,
            baseUrl = sessionPreferences.baseUrl,
            allowCleartextDebug = BuildConfig.DEBUG,
        )
    }

    suspend fun refreshSession(): Boolean = refreshMutex.withLock {
        val currentTokens = sessionPreferences.readTokens() ?: return false
        return when (val res = authApiClient.refreshTokens(sessionPreferences.baseUrl, currentTokens.refreshToken)) {
            is AuthResult.Success -> {
                sessionPreferences.updateTokens(res.value)
                clientMutex.withLock {
                    client?.setSession(
                        accessToken = res.value.accessToken,
                        baseUrl = sessionPreferences.baseUrl,
                        allowCleartextDebug = BuildConfig.DEBUG,
                    )
                }
                true
            }
            is AuthResult.Error -> {
                if (res.failure.code == AuthFailureCode.UNAUTHENTICATED) {
                    signOut()
                }
                false
            }
        }
    }

    suspend fun runWithSessionRetry(action: suspend (RuoClient) -> SafeCoreError?): SafeCoreError? {
        val firstClient = getClient()
        val firstError = action(firstClient)
        if (firstError?.code != CoreFailureCode.UNAUTHENTICATED) {
            return firstError
        }
        if (!refreshSession()) {
            return firstError
        }
        val refreshedClient = getClient()
        return action(refreshedClient)
    }

    suspend fun completeSignIn(authSuccess: AuthSuccess) {
        sessionPreferences.saveSession(
            userId = authSuccess.user.id,
            email = authSuccess.user.email,
            tokens = authSuccess.tokens,
        )
        clientMutex.withLock {
            val active = client ?: withContext(Dispatchers.IO) {
                RuoClient.open(context, Dispatchers.Main.immediate)
            }.also { client = it }
            active.setSession(
                accessToken = authSuccess.tokens.accessToken,
                baseUrl = sessionPreferences.baseUrl,
                allowCleartextDebug = BuildConfig.DEBUG,
            )
        }
    }

    suspend fun signOut() {
        clientMutex.withLock {
            val active = client
            client = null
            if (active != null) {
                active.signOutAndWipeLocalData()
            } else {
                // Ensure any persisted DB files/keys are wiped even if client was not opened yet.
                withContext(Dispatchers.IO) {
                    val temp = runCatching { RuoClient.open(context, Dispatchers.Main.immediate) }.getOrNull()
                    temp?.signOutAndWipeLocalData()
                }
            }
        }
        sessionPreferences.clearSession()
    }
}
