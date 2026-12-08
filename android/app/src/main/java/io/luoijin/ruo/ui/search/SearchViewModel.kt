package io.luoijin.ruo.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.luoijin.ruo.core.rustbridge.ConversationSummary
import io.luoijin.ruo.data.RuoSessionCoordinator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val conversations: List<ConversationSummary> = emptyList(),
)

class SearchViewModel(
    private val sessionCoordinator: RuoSessionCoordinator,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    init {
        onQueryChanged("")
    }

    fun onQueryChanged(query: String) {
        _uiState.update { it.copy(query = query) }
        viewModelScope.launch {
            val client = runCatching { sessionCoordinator.getClient() }.getOrNull() ?: return@launch
            val items = runCatching {
                client.listAllConversations(query = query.takeIf { it.isNotBlank() })
            }.getOrDefault(emptyList())
            _uiState.update { it.copy(conversations = items) }
        }
    }
}
