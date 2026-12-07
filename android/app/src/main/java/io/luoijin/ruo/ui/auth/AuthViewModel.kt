package io.luoijin.ruo.ui.auth

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.luoijin.ruo.R
import io.luoijin.ruo.data.AuthApiClient
import io.luoijin.ruo.data.AuthFailure
import io.luoijin.ruo.data.AuthFailureCode
import io.luoijin.ruo.data.AuthResult
import io.luoijin.ruo.data.RuoSessionCoordinator
import io.luoijin.ruo.data.SessionPreferences
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
    val email: String = "",
    val inviteCode: String = "",
    val showInviteField: Boolean = false,
    val code: String = "",
    val isLoading: Boolean = false,
    @StringRes val emailErrorRes: Int? = null,
    @StringRes val codeErrorRes: Int? = null,
    @StringRes val bannerErrorRes: Int? = null,
)

sealed interface AuthIntent {
    data class EmailChanged(val value: String) : AuthIntent
    data class InviteCodeChanged(val value: String) : AuthIntent
    data object ToggleInviteField : AuthIntent
    data class CodeChanged(val value: String) : AuthIntent
    data object RequestCode : AuthIntent
    data object VerifyCode : AuthIntent
    data object ResendCode : AuthIntent
}

sealed interface AuthEffect {
    data class NavigateToVerify(val email: String) : AuthEffect
    data object NavigateToChat : AuthEffect
}

class AuthViewModel(
    private val authApiClient: AuthApiClient,
    private val sessionPreferences: SessionPreferences,
    private val sessionCoordinator: RuoSessionCoordinator,
) : ViewModel() {
    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<AuthEffect>()
    val effects: SharedFlow<AuthEffect> = _effects.asSharedFlow()

    fun onIntent(intent: AuthIntent) {
        when (intent) {
            is AuthIntent.EmailChanged -> _uiState.update {
                it.copy(email = intent.value, emailErrorRes = null, bannerErrorRes = null)
            }
            is AuthIntent.InviteCodeChanged -> _uiState.update {
                it.copy(inviteCode = intent.value, bannerErrorRes = null)
            }
            AuthIntent.ToggleInviteField -> _uiState.update {
                it.copy(showInviteField = !it.showInviteField)
            }
            is AuthIntent.CodeChanged -> {
                val filtered = intent.value.filter(Char::isDigit).take(6)
                _uiState.update {
                    it.copy(code = filtered, codeErrorRes = null, bannerErrorRes = null)
                }
            }
            AuthIntent.RequestCode -> submitEmailOtp(navigateOnSuccess = true)
            AuthIntent.ResendCode -> submitEmailOtp(navigateOnSuccess = false)
            AuthIntent.VerifyCode -> submitVerifyCode()
        }
    }

    fun setPendingEmail(email: String) {
        _uiState.update { it.copy(email = email, code = "", codeErrorRes = null, bannerErrorRes = null) }
    }

    private fun submitEmailOtp(navigateOnSuccess: Boolean) {
        val current = _uiState.value
        val emailTrimmed = current.email.trim()
        if (!emailTrimmed.contains('@') || !emailTrimmed.contains('.')) {
            _uiState.update { it.copy(emailErrorRes = R.string.validation_email_required) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, emailErrorRes = null, bannerErrorRes = null) }
            when (
                val result = authApiClient.requestEmailOtp(
                    baseUrl = sessionPreferences.baseUrl,
                    email = emailTrimmed,
                    inviteCode = current.inviteCode.takeIf { it.isNotBlank() },
                )
            ) {
                is AuthResult.Success -> {
                    _uiState.update { it.copy(isLoading = false) }
                    if (navigateOnSuccess) {
                        _effects.emit(AuthEffect.NavigateToVerify(emailTrimmed))
                    }
                }
                is AuthResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            showInviteField = it.showInviteField ||
                                result.failure.code == AuthFailureCode.INVITE_REQUIRED,
                            bannerErrorRes = mapAuthError(result.failure),
                        )
                    }
                }
            }
        }
    }

    private fun submitVerifyCode() {
        val current = _uiState.value
        val emailTrimmed = current.email.trim()
        val codeTrimmed = current.code.trim()
        if (codeTrimmed.length != 6) {
            _uiState.update { it.copy(codeErrorRes = R.string.validation_code_required) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, codeErrorRes = null, bannerErrorRes = null) }
            when (
                val result = authApiClient.verifyEmailOtp(
                    baseUrl = sessionPreferences.baseUrl,
                    email = emailTrimmed,
                    code = codeTrimmed,
                )
            ) {
                is AuthResult.Success -> {
                    sessionCoordinator.completeSignIn(result.value)
                    _uiState.update { it.copy(isLoading = false) }
                    _effects.emit(AuthEffect.NavigateToChat)
                }
                is AuthResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            codeErrorRes = mapAuthError(result.failure),
                        )
                    }
                }
            }
        }
    }

    @StringRes
    private fun mapAuthError(failure: AuthFailure): Int = when (failure.code) {
        AuthFailureCode.INVITE_REQUIRED -> R.string.auth_error_invite_required
        AuthFailureCode.INVALID_INVITE -> R.string.auth_error_invalid_invite
        AuthFailureCode.INVITE_EXPIRED -> R.string.auth_error_invite_expired
        AuthFailureCode.INVALID_OTP -> R.string.auth_error_invalid_otp
        AuthFailureCode.EXPIRED_OTP -> R.string.auth_error_expired_otp
        AuthFailureCode.TOO_MANY_ATTEMPTS -> R.string.auth_error_too_many_attempts
        AuthFailureCode.RATE_LIMITED -> R.string.auth_error_rate_limited
        AuthFailureCode.NETWORK -> R.string.auth_error_network
        else -> R.string.auth_error_generic
    }
}
