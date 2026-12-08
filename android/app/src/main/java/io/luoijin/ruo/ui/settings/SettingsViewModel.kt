package io.luoijin.ruo.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.luoijin.ruo.R
import io.luoijin.ruo.data.AuthFailureCode
import io.luoijin.ruo.data.AuthResult
import io.luoijin.ruo.data.RuoSessionCoordinator
import io.luoijin.ruo.data.SessionPreferences
import io.luoijin.ruo.data.ThemeMode
import io.luoijin.ruo.data.UiLanguageOption
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val themeMode: ThemeMode = ThemeMode.AUTOMATIC,
    val uiLang: UiLanguageOption = UiLanguageOption.EN,
    val studyModeDefault: Boolean = false,
    val userEmail: String? = null,
    val showSignOutDialog: Boolean = false,
    val showDeleteAccountDialog: Boolean = false,
    val isDeletingAccount: Boolean = false,
    val accountErrorRes: Int? = null,
)

sealed interface SettingsEffect {
    data object SignedOut : SettingsEffect
    data object AccountDeleted : SettingsEffect
}

class SettingsViewModel(
    private val sessionPreferences: SessionPreferences,
    private val sessionCoordinator: RuoSessionCoordinator,
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        SettingsUiState(
            themeMode = sessionPreferences.themeMode.value,
            uiLang = sessionPreferences.uiLang.value,
            studyModeDefault = sessionPreferences.studyModeDefault.value,
            userEmail = sessionPreferences.userEmail.value,
        ),
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<SettingsEffect>()
    val effects: SharedFlow<SettingsEffect> = _effects.asSharedFlow()

    init {
        viewModelScope.launch {
            sessionPreferences.themeMode.collect { mode ->
                _uiState.update { it.copy(themeMode = mode) }
            }
        }
        viewModelScope.launch {
            sessionPreferences.uiLang.collect { lang ->
                _uiState.update { it.copy(uiLang = lang) }
            }
        }
        viewModelScope.launch {
            sessionPreferences.studyModeDefault.collect { enabled ->
                _uiState.update { it.copy(studyModeDefault = enabled) }
            }
        }
        viewModelScope.launch {
            sessionPreferences.userEmail.collect { email ->
                _uiState.update { it.copy(userEmail = email) }
            }
        }
        viewModelScope.launch {
            sessionCoordinator.syncProfile()
        }
    }

    fun selectTheme(mode: ThemeMode) {
        sessionPreferences.setThemeMode(mode)
    }

    fun selectUiLang(option: UiLanguageOption) {
        sessionPreferences.setUiLang(option)
        viewModelScope.launch {
            sessionCoordinator.updateProfilePreferences(uiLang = option.code)
        }
    }

    fun setStudyModeDefault(enabled: Boolean) {
        sessionPreferences.setStudyModeDefault(enabled)
    }

    fun setSignOutDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showSignOutDialog = visible) }
    }

    fun confirmSignOut() {
        _uiState.update { it.copy(showSignOutDialog = false) }
        viewModelScope.launch {
            sessionCoordinator.signOut()
            _effects.emit(SettingsEffect.SignedOut)
        }
    }

    fun setDeleteAccountDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showDeleteAccountDialog = visible, accountErrorRes = null) }
    }

    fun confirmDeleteAccount() {
        _uiState.update { it.copy(showDeleteAccountDialog = false, isDeletingAccount = true, accountErrorRes = null) }
        viewModelScope.launch {
            when (val result = sessionCoordinator.deleteAccount()) {
                is AuthResult.Success -> _effects.emit(SettingsEffect.AccountDeleted)
                is AuthResult.Error -> {
                    val message = if (result.failure.code == AuthFailureCode.NETWORK) {
                        R.string.account_delete_network_error
                    } else {
                        R.string.account_delete_failed
                    }
                    _uiState.update { it.copy(isDeletingAccount = false, accountErrorRes = message) }
                }
            }
        }
    }
}
