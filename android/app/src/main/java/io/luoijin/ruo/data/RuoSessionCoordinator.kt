package io.luoijin.ruo.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.luoijin.ruo.BuildConfig
import io.luoijin.ruo.core.rustbridge.CoreFailureCode
import io.luoijin.ruo.core.rustbridge.RuoClient
import io.luoijin.ruo.core.rustbridge.SafeCoreError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

    private val _isOffline = MutableStateFlow(false)
    val isOffline: StateFlow<Boolean> = _isOffline.asStateFlow()

    fun reportNetworkStatus(offline: Boolean) {
        _isOffline.value = offline
    }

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
        if (firstError == null) {
            _isOffline.value = false
            return null
        }
        if (firstError.code == CoreFailureCode.NETWORK) {
            _isOffline.value = true
            return firstError
        }
        if (firstError.code != CoreFailureCode.UNAUTHENTICATED) {
            return firstError
        }
        if (!refreshSession()) {
            return firstError
        }
        val refreshedClient = getClient()
        val retryError = action(refreshedClient)
        if (retryError == null) {
            _isOffline.value = false
        } else if (retryError.code == CoreFailureCode.NETWORK) {
            _isOffline.value = true
        }
        return retryError
    }

    suspend fun completeSignIn(authSuccess: AuthSuccess) {
        sessionPreferences.saveSession(
            userId = authSuccess.user.id,
            email = authSuccess.user.email,
            tokens = authSuccess.tokens,
        )
        applyProfilePreferences(authSuccess.user)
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

    suspend fun syncProfile(): AuthResult<AuthUser>? = runAuthRequest { accessToken ->
        authApiClient.getMe(sessionPreferences.baseUrl, accessToken)
    }

    suspend fun updateProfilePreferences(
        uiLang: String? = null,
        preferredAiLang: String? = null,
    ): AuthResult<AuthUser>? = runAuthRequest { accessToken ->
        authApiClient.updateMe(
            baseUrl = sessionPreferences.baseUrl,
            accessToken = accessToken,
            uiLang = uiLang,
            preferredAiLang = preferredAiLang,
        )
    }

    private suspend fun runAuthRequest(
        call: suspend (accessToken: String) -> AuthResult<AuthUser>,
    ): AuthResult<AuthUser>? {
        val tokens = sessionPreferences.readTokens() ?: return null
        val first = call(tokens.accessToken)
        val result = if (first is AuthResult.Error && first.failure.code == AuthFailureCode.UNAUTHENTICATED) {
            if (!refreshSession()) {
                return first
            }
            val refreshed = sessionPreferences.readTokens() ?: return first
            call(refreshed.accessToken)
        } else {
            first
        }
        if (result is AuthResult.Success) {
            applyProfilePreferences(result.value)
        }
        return result
    }

    private fun applyProfilePreferences(user: AuthUser) {
        sessionPreferences.setUiLang(UiLanguageOption.fromCode(user.uiLang))
        sessionPreferences.setPreferredAiLang(AiLanguageOption.fromCode(user.preferredAiLang))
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
