package io.luoijin.ruo.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import io.luoijin.ruo.data.AuthApiClient
import io.luoijin.ruo.data.RuoSessionCoordinator
import io.luoijin.ruo.data.SessionPreferences
import io.luoijin.ruo.ui.auth.AuthViewModel
import io.luoijin.ruo.ui.chat.ChatViewModel
import io.luoijin.ruo.ui.history.HistoryViewModel
import io.luoijin.ruo.ui.settings.SettingsViewModel
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RuoAppViewModelFactory @Inject constructor(
    private val authApiClient: AuthApiClient,
    private val sessionPreferences: SessionPreferences,
    private val sessionCoordinator: RuoSessionCoordinator,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(AuthViewModel::class.java) ->
            AuthViewModel(authApiClient, sessionPreferences, sessionCoordinator) as T
        modelClass.isAssignableFrom(ChatViewModel::class.java) ->
            ChatViewModel(sessionCoordinator, sessionPreferences) as T
        modelClass.isAssignableFrom(HistoryViewModel::class.java) ->
            HistoryViewModel(sessionCoordinator) as T
        modelClass.isAssignableFrom(SettingsViewModel::class.java) ->
            SettingsViewModel(sessionPreferences, sessionCoordinator) as T
        else -> error("Unsupported ViewModel class: ${modelClass.name}")
    }
}
