package io.luoijin.ruo.ui.chat

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.luoijin.ruo.R
import io.luoijin.ruo.core.rustbridge.ConversationSummary
import io.luoijin.ruo.core.rustbridge.CoreFailureCode
import io.luoijin.ruo.core.rustbridge.HistorySyncConfig
import io.luoijin.ruo.core.rustbridge.LocalMessage
import io.luoijin.ruo.core.rustbridge.LocalMessageStatus
import io.luoijin.ruo.core.rustbridge.MessageRole
import io.luoijin.ruo.core.rustbridge.OutboundRequest
import io.luoijin.ruo.core.rustbridge.SafeCoreError
import io.luoijin.ruo.core.rustbridge.StreamEvent
import io.luoijin.ruo.data.RuoSessionCoordinator
import io.luoijin.ruo.data.SessionPreferences
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

data class ChatMessageUi(
    val stableKey: String,
    val clientMsgId: String,
    val serverId: String? = null,
    val role: MessageRole,
    val contentMd: String,
    val status: LocalMessageStatus,
    val studyStep: Int? = null,
    val isWaiting: Boolean = false,
    val isStreaming: Boolean = false,
    @StringRes val errorRes: Int? = null,
    val errorRetryAfterSec: Long? = null,
    val canRetry: Boolean = false,
)

data class ChatUiState(
    val conversationId: String? = null,
    val conversationTitle: String? = null,
    val composerText: String = "",
    val messages: List<ChatMessageUi> = emptyList(),
    val conversations: List<ConversationSummary> = emptyList(),
    val drawerSearchQuery: String = "",
    val isStreaming: Boolean = false,
    val isOffline: Boolean = false,
    val showPrivacyNoticeSheet: Boolean = false,
    val isEditingMessage: Boolean = false,
    val editingParentMessageId: String? = null,
    val studyModeEnabled: Boolean = false,
    val userEmail: String? = null,
)

sealed interface ChatIntent {
    data class OpenConversation(val conversationId: String?) : ChatIntent
    data class ComposerTextChanged(val text: String) : ChatIntent
    data class DrawerSearchChanged(val query: String) : ChatIntent
    data object SendMessage : ChatIntent
    data object StopStreaming : ChatIntent
    data object NewChat : ChatIntent
    data class RetryMessage(val clientMsgId: String) : ChatIntent
    data object RefreshConversations : ChatIntent
    data object ToggleStudyMode : ChatIntent
    data class RequestFullSolution(val promptText: String) : ChatIntent
    data class RenameConversation(val conversationId: String, val newTitle: String) : ChatIntent
    data class DeleteConversation(val conversationId: String) : ChatIntent
    data class RegenerateReply(val assistantClientMsgId: String) : ChatIntent
    data class StartEditMessage(val message: ChatMessageUi) : ChatIntent
    data object CancelEditMessage : ChatIntent
    data object AcceptPrivacyNotice : ChatIntent
    data object DismissPrivacyNotice : ChatIntent
}

sealed interface ChatEffect {
    data object ScrollToBottom : ChatEffect
    data object SignedOut : ChatEffect
    data class ShowMessage(@StringRes val messageRes: Int) : ChatEffect
}

class ChatViewModel(
    private val sessionCoordinator: RuoSessionCoordinator,
    private val sessionPreferences: SessionPreferences,
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        ChatUiState(
            studyModeEnabled = sessionPreferences.studyModeDefault.value,
            userEmail = sessionPreferences.userEmail.value,
        ),
    )
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<ChatEffect>()
    val effects: SharedFlow<ChatEffect> = _effects.asSharedFlow()

    private var activeStreamJob: Job? = null
    private var activeClientMsgId: String? = null
    private var draftSaveJob: Job? = null

    init {
        viewModelScope.launch {
            sessionPreferences.userEmail.collect { email ->
                _uiState.update { it.copy(userEmail = email) }
            }
        }
        viewModelScope.launch {
            sessionCoordinator.isOffline.collect { offline ->
                _uiState.update { it.copy(isOffline = offline) }
            }
        }
        viewModelScope.launch {
            sessionPreferences.studyModeDefault.collect { enabled ->
                _uiState.update { state ->
                    if (state.conversationId == null && state.messages.isEmpty()) {
                        state.copy(studyModeEnabled = enabled)
                    } else {
                        state
                    }
                }
            }
        }
        viewModelScope.launch {
            sessionCoordinator.syncProfile()
            refreshConversations(syncFirst = true)
        }
    }

    fun onIntent(intent: ChatIntent) {
        when (intent) {
            is ChatIntent.OpenConversation -> openConversation(intent.conversationId)
            is ChatIntent.ComposerTextChanged -> {
                _uiState.update { it.copy(composerText = intent.text) }
                scheduleDraftSave(intent.text)
            }
            is ChatIntent.DrawerSearchChanged -> _uiState.update { it.copy(drawerSearchQuery = intent.query) }
            ChatIntent.SendMessage -> sendCurrentMessage()
            ChatIntent.StopStreaming -> stopStreaming()
            ChatIntent.NewChat -> startNewChat()
            is ChatIntent.RetryMessage -> retryMessage(intent.clientMsgId)
            ChatIntent.RefreshConversations -> viewModelScope.launch { refreshConversations(syncFirst = true) }
            ChatIntent.ToggleStudyMode -> toggleStudyMode()
            is ChatIntent.RequestFullSolution -> requestFullSolution(intent.promptText)
            is ChatIntent.RenameConversation -> renameConversation(intent.conversationId, intent.newTitle)
            is ChatIntent.DeleteConversation -> deleteConversation(intent.conversationId)
            is ChatIntent.RegenerateReply -> regenerateReply(intent.assistantClientMsgId)
            is ChatIntent.StartEditMessage -> _uiState.update {
                it.copy(
                    composerText = intent.message.contentMd,
                    isEditingMessage = true,
                    editingParentMessageId = intent.message.serverId,
                )
            }
            ChatIntent.CancelEditMessage -> _uiState.update {
                it.copy(
                    composerText = "",
                    isEditingMessage = false,
                    editingParentMessageId = null,
                )
            }
            ChatIntent.AcceptPrivacyNotice -> {
                sessionPreferences.acceptPrivacyNotice()
                _uiState.update { it.copy(showPrivacyNoticeSheet = false) }
                if (_uiState.value.composerText.isNotBlank()) {
                    sendCurrentMessage()
                }
            }
            ChatIntent.DismissPrivacyNotice -> _uiState.update { it.copy(showPrivacyNoticeSheet = false) }
        }
    }

    private fun startNewChat() {
        stopStreaming()
        _uiState.update {
            it.copy(
                conversationId = null,
                conversationTitle = null,
                messages = emptyList(),
                composerText = "",
                isStreaming = false,
                isEditingMessage = false,
                editingParentMessageId = null,
                studyModeEnabled = sessionPreferences.studyModeDefault.value,
            )
        }
    }

    private fun openConversation(conversationId: String?) {
        if (conversationId == null) {
            startNewChat()
            return
        }
        if (conversationId == _uiState.value.conversationId && _uiState.value.messages.isNotEmpty()) {
            return
        }
        stopStreaming()
        viewModelScope.launch {
            val client = runCatching { sessionCoordinator.getClient() }.getOrNull() ?: return@launch
            val conversations = runCatching { client.listConversations(limit = 50u) }.getOrDefault(emptyList())
            val selected = conversations.firstOrNull { it.id == conversationId }
            val messages = runCatching { client.listMessages(conversationId, limit = 100u) }
                .getOrDefault(emptyList())
                .reversed()
                .map { it.toUi() }
            val draft = runCatching { client.getDraft(conversationId) }.getOrNull().orEmpty()
            _uiState.update {
                it.copy(
                    conversationId = conversationId,
                    conversationTitle = selected?.title,
                    conversations = conversations,
                    messages = messages,
                    composerText = draft,
                    isStreaming = false,
                    studyModeEnabled = selected?.studyModeDefault ?: sessionPreferences.studyModeDefault.value,
                )
            }
        }
    }

    private fun toggleStudyMode() {
        val next = !_uiState.value.studyModeEnabled
        _uiState.update { it.copy(studyModeEnabled = next) }
        val convId = _uiState.value.conversationId ?: return
        viewModelScope.launch {
            sessionCoordinator.runWithSessionRetry { client ->
                client.updateConversation(
                    conversationId = convId,
                    title = null,
                    activeLanguage = null,
                    studyModeDefault = next,
                )
            }
            refreshConversations(syncFirst = false)
        }
    }

    private fun scheduleDraftSave(text: String) {
        val convId = _uiState.value.conversationId ?: return
        draftSaveJob?.cancel()
        draftSaveJob = viewModelScope.launch {
            delay(450)
            runCatching {
                sessionCoordinator.getClient().saveDraft(convId, text)
            }
        }
    }

    private fun renameConversation(conversationId: String, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val err = sessionCoordinator.runWithSessionRetry { client ->
                client.updateConversation(
                    conversationId = conversationId,
                    title = trimmed,
                    activeLanguage = null,
                    studyModeDefault = null,
                )
            }
            if (err == null) {
                if (_uiState.value.conversationId == conversationId) {
                    _uiState.update { it.copy(conversationTitle = trimmed) }
                }
                refreshConversations(syncFirst = false)
            }
        }
    }

    private fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            val err = sessionCoordinator.runWithSessionRetry { client ->
                client.deleteConversation(conversationId)
            }
            if (err == null) {
                if (_uiState.value.conversationId == conversationId) {
                    startNewChat()
                }
                refreshConversations(syncFirst = false)
            }
        }
    }

    private fun regenerateReply(assistantClientMsgId: String) {
        if (_uiState.value.isStreaming) return
        val messages = _uiState.value.messages
        val assistantIdx = messages.indexOfFirst {
            it.clientMsgId == assistantClientMsgId && it.role == MessageRole.ASSISTANT
        }
        if (assistantIdx < 0) return
        val assistantMsg = messages[assistantIdx]
        val userMsg = messages.subList(0, assistantIdx).lastOrNull { it.role == MessageRole.USER } ?: return
        dispatchUserMessage(
            text = userMsg.contentMd,
            intent = null,
            studyMode = _uiState.value.studyModeEnabled,
            clearComposer = false,
            parentMessageId = assistantMsg.serverId ?: userMsg.serverId,
        )
    }

    private fun sendCurrentMessage() {
        val text = _uiState.value.composerText.trim()
        if (text.isEmpty() || _uiState.value.isStreaming) return
        if (!sessionPreferences.privacyNoticeAccepted.value) {
            _uiState.update { it.copy(showPrivacyNoticeSheet = true) }
            return
        }
        val parentId = _uiState.value.editingParentMessageId
        dispatchUserMessage(
            text = text,
            intent = null,
            studyMode = _uiState.value.studyModeEnabled,
            clearComposer = true,
            parentMessageId = parentId,
        )
    }

    private fun requestFullSolution(promptText: String) {
        val trimmed = promptText.trim()
        if (trimmed.isEmpty() || _uiState.value.isStreaming) return
        dispatchUserMessage(
            text = trimmed,
            intent = "solve",
            studyMode = true,
            clearComposer = false,
            parentMessageId = null,
        )
    }

    private fun dispatchUserMessage(
        text: String,
        intent: String?,
        studyMode: Boolean,
        clearComposer: Boolean,
        parentMessageId: String? = null,
    ) {
        val clientMsgId = UUID.randomUUID().toString()
        val currentState = _uiState.value
        val existingConvId = currentState.conversationId
        val convId = existingConvId ?: UUID.randomUUID().toString()
        val title = if (existingConvId == null) deriveTitle(text) else currentState.conversationTitle

        _uiState.update { state ->
            val userItem = ChatMessageUi(
                stableKey = "user:$clientMsgId",
                clientMsgId = clientMsgId,
                role = MessageRole.USER,
                contentMd = text,
                status = LocalMessageStatus.SENT,
            )
            val assistantItem = ChatMessageUi(
                stableKey = "assistant:$clientMsgId",
                clientMsgId = clientMsgId,
                role = MessageRole.ASSISTANT,
                contentMd = "",
                status = LocalMessageStatus.STREAMING,
                isWaiting = true,
                isStreaming = true,
            )
            state.copy(
                conversationId = convId,
                conversationTitle = title,
                composerText = if (clearComposer) "" else state.composerText,
                isEditingMessage = if (clearComposer) false else state.isEditingMessage,
                editingParentMessageId = if (clearComposer) null else state.editingParentMessageId,
                isStreaming = true,
                messages = state.messages + userItem + assistantItem,
            )
        }

        viewModelScope.launch {
            _effects.emit(ChatEffect.ScrollToBottom)
            if (existingConvId != null && clearComposer) {
                runCatching { sessionCoordinator.getClient().saveDraft(existingConvId, "") }
            }
            if (existingConvId == null) {
                val createErr = sessionCoordinator.runWithSessionRetry { client ->
                    client.createConversation(
                        conversationId = convId,
                        title = title ?: deriveTitle(text),
                        activeLanguage = "auto",
                        studyModeDefault = studyMode,
                    )
                }
                if (createErr != null) {
                    if (createErr.code == CoreFailureCode.UNAUTHENTICATED) {
                        sessionCoordinator.signOut()
                        _effects.emit(ChatEffect.SignedOut)
                        return@launch
                    }
                    markAssistantError(clientMsgId, createErr)
                    return@launch
                }
                refreshConversations(syncFirst = false)
            }
            launchStream(
                OutboundRequest(
                    clientMsgId = clientMsgId,
                    conversationId = convId,
                    content = text,
                    parentMessageId = parentMessageId,
                    intent = intent,
                    studyMode = studyMode,
                ),
            )
        }
    }

    private fun retryMessage(clientMsgId: String) {
        if (_uiState.value.isStreaming) return
        val convId = _uiState.value.conversationId ?: return
        val userMsg = _uiState.value.messages.firstOrNull {
            it.clientMsgId == clientMsgId && it.role == MessageRole.USER
        } ?: return

        _uiState.update { state ->
            state.copy(
                isStreaming = true,
                messages = state.messages.map { msg ->
                    if (msg.clientMsgId == clientMsgId && msg.role == MessageRole.ASSISTANT) {
                        msg.copy(
                            contentMd = "",
                            status = LocalMessageStatus.STREAMING,
                            isWaiting = true,
                            isStreaming = true,
                            errorRes = null,
                            errorRetryAfterSec = null,
                            canRetry = false,
                        )
                    } else {
                        msg
                    }
                },
            )
        }

        val studyMode = _uiState.value.studyModeEnabled
        viewModelScope.launch {
            launchStream(
                OutboundRequest(
                    clientMsgId = clientMsgId,
                    conversationId = convId,
                    content = userMsg.contentMd,
                    studyMode = studyMode,
                ),
            )
        }
    }

    private fun launchStream(request: OutboundRequest, retriedAuth: Boolean = false) {
        activeStreamJob?.cancel()
        activeClientMsgId = request.clientMsgId
        activeStreamJob = viewModelScope.launch {
            val client = runCatching { sessionCoordinator.getClient() }.getOrElse {
                markAssistantError(
                    request.clientMsgId,
                    SafeCoreError(CoreFailureCode.INTERNAL, retryable = false, retryAfterSec = null),
                )
                return@launch
            }

            val deltaBuffer = StringBuilder()
            var dirty = false
            var isReplayStream = false
            var firstReplayDeltaPending = false

            fun flushBuffer() {
                if (!dirty) return
                val snapshot = deltaBuffer.toString()
                dirty = false
                _uiState.update { state ->
                    state.copy(
                        messages = state.messages.map { msg ->
                            if (msg.clientMsgId == request.clientMsgId && msg.role == MessageRole.ASSISTANT) {
                                msg.copy(
                                    contentMd = snapshot,
                                    isWaiting = false,
                                    isStreaming = true,
                                    status = LocalMessageStatus.STREAMING,
                                )
                            } else {
                                msg
                            }
                        },
                    )
                }
            }

            // Batch token deltas so the message list recomposes at most ~25 times/sec.
            val tickerJob = launch {
                while (isActive) {
                    delay(40)
                    flushBuffer()
                }
            }

            try {
                client.streamMessage(request).collect { event ->
                    when (event) {
                        is StreamEvent.Meta -> {
                            sessionCoordinator.reportNetworkStatus(false)
                            isReplayStream = event.value.replayed
                            firstReplayDeltaPending = isReplayStream
                            val metaStep = event.value.studyStep
                            val userServerId = event.value.userServerId
                            val assistantServerId = event.value.assistantServerId
                            _uiState.update { state ->
                                state.copy(
                                    messages = state.messages.map { msg ->
                                        when {
                                            msg.clientMsgId == request.clientMsgId &&
                                                msg.role == MessageRole.USER ->
                                                msg.copy(serverId = userServerId)
                                            msg.clientMsgId == request.clientMsgId &&
                                                msg.role == MessageRole.ASSISTANT ->
                                                msg.copy(serverId = assistantServerId, studyStep = metaStep)
                                            else -> msg
                                        }
                                    },
                                )
                            }
                        }
                        is StreamEvent.Delta -> {
                            if (firstReplayDeltaPending) {
                                deltaBuffer.clear()
                                firstReplayDeltaPending = false
                            }
                            deltaBuffer.append(event.text)
                            dirty = true
                        }
                        is StreamEvent.Done -> {
                            tickerJob.cancel()
                            flushBuffer()
                            val finalContent = deltaBuffer.toString()
                            _uiState.update { state ->
                                state.copy(
                                    isStreaming = false,
                                    messages = state.messages.map { msg ->
                                        if (msg.clientMsgId == request.clientMsgId && msg.role == MessageRole.ASSISTANT) {
                                            msg.copy(
                                                contentMd = finalContent,
                                                status = LocalMessageStatus.SENT,
                                                isWaiting = false,
                                                isStreaming = false,
                                                errorRes = null,
                                                canRetry = false,
                                            )
                                        } else {
                                            msg
                                        }
                                    },
                                )
                            }
                            activeClientMsgId = null
                            refreshConversations(syncFirst = false)
                        }
                        is StreamEvent.Error -> {
                            tickerJob.cancel()
                            flushBuffer()
                            if (event.failure.code == CoreFailureCode.UNAUTHENTICATED && !retriedAuth) {
                                val refreshed = sessionCoordinator.refreshSession()
                                if (refreshed) {
                                    launchStream(request, retriedAuth = true)
                                    return@collect
                                } else {
                                    sessionCoordinator.signOut()
                                    _effects.emit(ChatEffect.SignedOut)
                                    return@collect
                                }
                            }
                            if (event.failure.code == CoreFailureCode.CANCELLED) {
                                markAssistantStopped(request.clientMsgId, deltaBuffer.toString())
                            } else {
                                markAssistantError(request.clientMsgId, event.failure)
                            }
                            activeClientMsgId = null
                        }
                    }
                }
            } finally {
                tickerJob.cancel()
            }
        }
    }

    private fun stopStreaming() {
        val msgId = activeClientMsgId ?: return
        activeClientMsgId = null
        viewModelScope.launch {
            runCatching { sessionCoordinator.getClient().cancelStream(msgId) }
        }
    }

    private fun markAssistantStopped(clientMsgId: String, partialText: String) {
        _uiState.update { state ->
            state.copy(
                isStreaming = false,
                messages = state.messages.map { msg ->
                    if (msg.clientMsgId == clientMsgId && msg.role == MessageRole.ASSISTANT) {
                        msg.copy(
                            contentMd = partialText,
                            status = LocalMessageStatus.CANCELLED,
                            isWaiting = false,
                            isStreaming = false,
                            canRetry = partialText.isEmpty(),
                        )
                    } else {
                        msg
                    }
                },
            )
        }
    }

    private fun markAssistantError(clientMsgId: String, error: SafeCoreError) {
        Log.w("RuoChat", "Assistant stream error: code=${error.code} retryable=${error.retryable} retryAfter=${error.retryAfterSec}")
        if (error.code == CoreFailureCode.NETWORK) {
            sessionCoordinator.reportNetworkStatus(true)
        }
        val errRes = mapCoreError(error.code, error.retryAfterSec)
        val canRetry = error.retryable || error.code in setOf(
            CoreFailureCode.NETWORK,
            CoreFailureCode.RATE_LIMITED,
            CoreFailureCode.STREAM_BUSY,
            CoreFailureCode.INTERNAL,
        )
        _uiState.update { state ->
            state.copy(
                isStreaming = false,
                messages = state.messages.map { msg ->
                    if (msg.clientMsgId == clientMsgId && msg.role == MessageRole.ASSISTANT) {
                        msg.copy(
                            status = LocalMessageStatus.FAILED,
                            isWaiting = false,
                            isStreaming = false,
                            errorRes = errRes,
                            errorRetryAfterSec = error.retryAfterSec,
                            canRetry = canRetry,
                        )
                    } else {
                        msg
                    }
                },
            )
        }
    }

    private suspend fun refreshConversations(syncFirst: Boolean) {
        val client = runCatching { sessionCoordinator.getClient() }.getOrNull() ?: return
        if (syncFirst) {
            val syncErr = sessionCoordinator.runWithSessionRetry {
                it.syncHistory(HistorySyncConfig())
            }
            if (syncErr?.code == CoreFailureCode.UNAUTHENTICATED) {
                sessionCoordinator.signOut()
                _effects.emit(ChatEffect.SignedOut)
                return
            }
        }
        val list = runCatching { client.listConversations(limit = 50u) }.getOrDefault(emptyList())
        _uiState.update { it.copy(conversations = list) }
    }

    private fun deriveTitle(prompt: String): String {
        val singleLine = prompt.replace('\n', ' ').trim()
        return if (singleLine.length <= 44) singleLine else singleLine.take(44).trimEnd() + "…"
    }

    @StringRes
    private fun mapCoreError(code: CoreFailureCode, retryAfterSec: Long?): Int = when (code) {
        CoreFailureCode.NETWORK -> R.string.err_network
        CoreFailureCode.RATE_LIMITED ->
            if (retryAfterSec != null) R.string.err_rate_limited_retry else R.string.err_rate_limited
        CoreFailureCode.QUOTA_EXCEEDED ->
            if (retryAfterSec != null) R.string.err_quota_exceeded_retry else R.string.err_quota_exceeded
        CoreFailureCode.STREAM_BUSY -> R.string.err_stream_busy
        CoreFailureCode.UNAUTHENTICATED -> R.string.err_unauthenticated
        else -> R.string.err_generic
    }

    private fun LocalMessage.toUi(): ChatMessageUi {
        val keyPrefix = if (role == MessageRole.USER) "user" else "assistant"
        return ChatMessageUi(
            stableKey = "$keyPrefix:${clientMsgId ?: id}",
            clientMsgId = clientMsgId ?: id,
            serverId = serverId,
            role = role,
            contentMd = contentMd,
            status = status,
            canRetry = role == MessageRole.ASSISTANT && status == LocalMessageStatus.FAILED,
        )
    }
}
