package io.luoijin.ruo.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.luoijin.ruo.data.AiLanguageOption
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
    val preferredAiLang: AiLanguageOption = AiLanguageOption.AUTO,
    val uiLang: UiLanguageOption = UiLanguageOption.EN,
    val studyModeDefault: Boolean = false,
    val userEmail: String? = null,
    val showSignOutDialog: Boolean = false,
)

sealed interface SettingsEffect {
    data object SignedOut : SettingsEffect
}

class SettingsViewModel(
    private val sessionPreferences: SessionPreferences,
    private val sessionCoordinator: RuoSessionCoordinator,
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        SettingsUiState(
            themeMode = sessionPreferences.themeMode.value,
            preferredAiLang = sessionPreferences.preferredAiLang.value,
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
            sessionPreferences.preferredAiLang.collect { lang ->
                _uiState.update { it.copy(preferredAiLang = lang) }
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

    fun selectPreferredAiLang(option: AiLanguageOption) {
        sessionPreferences.setPreferredAiLang(option)
        viewModelScope.launch {
            sessionCoordinator.updateProfilePreferences(preferredAiLang = option.code)
        }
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
}
