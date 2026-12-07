package io.luoijin.ruo.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.luoijin.ruo.core.rustbridge.ConversationSummary
import io.luoijin.ruo.core.rustbridge.HistorySyncConfig
import io.luoijin.ruo.data.RuoSessionCoordinator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HistoryUiState(
    val query: String = "",
    val conversations: List<ConversationSummary> = emptyList(),
)

class HistoryViewModel(
    private val sessionCoordinator: RuoSessionCoordinator,
) : ViewModel() {
    private val _uiState = MutableStateFlow(HistoryUiState())
    val uiState: StateFlow<HistoryUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun onQueryChanged(query: String) {
        _uiState.update { it.copy(query = query) }
        viewModelScope.launch {
            val client = runCatching { sessionCoordinator.getClient() }.getOrNull() ?: return@launch
            val items = runCatching {
                client.listConversations(query = query.takeIf { it.isNotBlank() }, limit = 50u)
            }.getOrDefault(emptyList())
            _uiState.update { it.copy(conversations = items) }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val client = runCatching { sessionCoordinator.getClient() }.getOrNull() ?: return@launch
            sessionCoordinator.runWithSessionRetry { it.syncHistory(HistorySyncConfig()) }
            loadLocalConversations()
        }
    }

    fun renameConversation(conversationId: String, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            sessionCoordinator.runWithSessionRetry { client ->
                client.updateConversation(
                    conversationId = conversationId,
                    title = trimmed,
                    activeLanguage = null,
                    studyModeDefault = null,
                )
            }
            loadLocalConversations()
        }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            sessionCoordinator.runWithSessionRetry { client ->
                client.deleteConversation(conversationId)
            }
            loadLocalConversations()
        }
    }

    private suspend fun loadLocalConversations() {
        val client = runCatching { sessionCoordinator.getClient() }.getOrNull() ?: return
        val query = _uiState.value.query.takeIf { it.isNotBlank() }
        val items = runCatching { client.listConversations(query = query, limit = 50u) }
            .getOrDefault(emptyList())
        _uiState.update { it.copy(conversations = items) }
    }
}
