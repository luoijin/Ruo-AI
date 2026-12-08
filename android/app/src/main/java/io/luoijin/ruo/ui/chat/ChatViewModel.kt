package io.luoijin.ruo.ui.chat

import android.net.Uri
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
import io.luoijin.ruo.data.AttachmentCacheStoreResult
import io.luoijin.ruo.data.CachedAttachment
import io.luoijin.ruo.data.ConversationAttachment
import io.luoijin.ruo.data.MediaFailureCode
import io.luoijin.ruo.data.MediaResult
import io.luoijin.ruo.data.RuoSessionCoordinator
import io.luoijin.ruo.data.SessionPreferences
import kotlinx.coroutines.CancellationException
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
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.UUID

data class ChatMessageUi(
    val stableKey: String,
    val clientMsgId: String,
    val serverId: String? = null,
    val createdAtUs: Long? = null,
    val role: MessageRole,
    val contentMd: String,
    val status: LocalMessageStatus,
    val studyStep: Int? = null,
    val isWaiting: Boolean = false,
    val isStreaming: Boolean = false,
    @StringRes val errorRes: Int? = null,
    val errorRetryAfterSec: Long? = null,
    val canRetry: Boolean = false,
    val attachments: List<ChatAttachmentUi> = emptyList(),
)

internal fun orderLoadedConversationMessages(
    newestFirst: List<ChatMessageUi>,
): List<ChatMessageUi> {
    // User and assistant rows from one stream share a timestamp; the DB ID tie-breaker can reverse them.
    return newestFirst.asReversed()
        .groupBy { it.createdAtUs }
        .entries
        .sortedBy { it.key ?: Long.MIN_VALUE }
        .flatMap { (_, sameTimestampMessages) ->
            sameTimestampMessages
                .groupBy { it.clientMsgId }
                .values
                .flatMap { exchange ->
                    exchange.sortedBy { message ->
                        if (message.role == MessageRole.USER) 0 else 1
                    }
                }
        }
}

data class ChatAttachmentUi(
    val name: String,
    val attachmentId: String,
    val cacheId: String? = null,
    val mimeType: String = "application/octet-stream",
    val originalAvailable: Boolean = true,
)

enum class AttachmentUploadStatus {
    UPLOADING,
    READY,
    FAILED,
}

data class PendingAttachmentUi(
    val localId: String,
    val filename: String,
    val attachmentId: String? = null,
    val cacheId: String? = null,
    val mimeType: String = "application/octet-stream",
    val status: AttachmentUploadStatus = AttachmentUploadStatus.UPLOADING,
)

data class ChatUiState(
    val conversationId: String? = null,
    val conversationTitle: String? = null,
    val composerText: String = "",
    val pendingAttachments: List<PendingAttachmentUi> = emptyList(),
    val isRecordingAudio: Boolean = false,
    val isTranscribingAudio: Boolean = false,
    val messages: List<ChatMessageUi> = emptyList(),
    val conversations: List<ConversationSummary> = emptyList(),
    val isStreaming: Boolean = false,
    val isLoadingConversation: Boolean = false,
    val isOffline: Boolean = false,
    val showPrivacyNoticeSheet: Boolean = false,
    val privacyNoticeAccepted: Boolean = false,
    val isEditingMessage: Boolean = false,
    val editingParentMessageId: String? = null,
    val studyModeEnabled: Boolean = false,
    val userEmail: String? = null,
)

sealed interface ChatIntent {
    data class OpenConversation(val conversationId: String?) : ChatIntent
    data class ComposerTextChanged(val text: String) : ChatIntent
    data class AttachMedia(val uri: Uri, val isImage: Boolean) : ChatIntent
    data class RemoveAttachment(val localId: String) : ChatIntent
    data class SetRecordingAudio(val recording: Boolean) : ChatIntent
    data class TranscribeAudio(val audioFile: File, val mimeType: String = "audio/mp4") : ChatIntent
    data class ShowErrorMessage(@StringRes val messageRes: Int) : ChatIntent
    data class ExportAttachment(val attachmentId: String, val format: String) : ChatIntent
    data class DownloadAttachment(
        val attachmentId: String,
        val cacheId: String?,
        val filename: String,
        val mimeType: String,
    ) : ChatIntent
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
    data object RequestPrivacyNotice : ChatIntent
    data object AcceptPrivacyNotice : ChatIntent
    data object DismissPrivacyNotice : ChatIntent
}

sealed interface ChatEffect {
    data object ScrollToBottom : ChatEffect
    data object SignedOut : ChatEffect
    data class ShowMessage(@StringRes val messageRes: Int) : ChatEffect
    data class CopyText(val text: String) : ChatEffect
    data class SaveDocument(val filename: String, val mimeType: String, val bytes: ByteArray) : ChatEffect
}

class ChatViewModel(
    private val sessionCoordinator: RuoSessionCoordinator,
    private val sessionPreferences: SessionPreferences,
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        ChatUiState(
            studyModeEnabled = sessionPreferences.studyModeDefault.value,
            privacyNoticeAccepted = sessionPreferences.privacyNoticeAccepted.value,
            userEmail = sessionPreferences.userEmail.value,
        ),
    )
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<ChatEffect>()
    val effects: SharedFlow<ChatEffect> = _effects.asSharedFlow()

    private var activeStreamJob: Job? = null
    private var activeClientMsgId: String? = null
    private var draftSaveJob: Job? = null
    private var conversationLoadJob: Job? = null
    private var conversationLoadGeneration = 0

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
            when (val cleanup = sessionCoordinator.cleanupPendingAttachmentDeletions()) {
                is MediaResult.Success -> Unit
                is MediaResult.Error -> {
                    Log.w("RuoChat", "Pending attachment cleanup failed: ${cleanup.failure.code}")
                    if (cleanup.failure.code == MediaFailureCode.UNAUTHENTICATED) {
                        sessionCoordinator.signOut()
                        _effects.emit(ChatEffect.SignedOut)
                        return@launch
                    }
                    _effects.emit(ChatEffect.ShowMessage(R.string.attachment_status_failed))
                }
            }
            try {
                val unlinked = sessionCoordinator.removeUnlinkedCachedAttachments()
                if (!unlinked.complete) {
                    _effects.emit(ChatEffect.ShowMessage(R.string.attachment_cache_failed))
                }
                unlinked.attachmentIds.forEach { deleteRemoteAttachment(it) }
            } catch (error: IOException) {
                Log.e("RuoChat", "Could not remove attachments left by an interrupted upload", error)
                _effects.emit(ChatEffect.ShowMessage(R.string.attachment_cache_failed))
            }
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
            is ChatIntent.AttachMedia -> attachMedia(intent.uri, intent.isImage)
            is ChatIntent.RemoveAttachment -> removeAttachment(intent.localId)
            is ChatIntent.SetRecordingAudio -> _uiState.update { it.copy(isRecordingAudio = intent.recording) }
            is ChatIntent.TranscribeAudio -> transcribeAudio(intent.audioFile, intent.mimeType)
            is ChatIntent.ShowErrorMessage -> viewModelScope.launch {
                _effects.emit(ChatEffect.ShowMessage(intent.messageRes))
            }
            is ChatIntent.ExportAttachment -> exportAttachment(intent.attachmentId, intent.format)
            is ChatIntent.DownloadAttachment ->
                downloadAttachment(intent.attachmentId, intent.cacheId, intent.filename, intent.mimeType)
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
            ChatIntent.RequestPrivacyNotice -> requestPrivacyNotice()
            ChatIntent.AcceptPrivacyNotice -> {
                sessionPreferences.acceptPrivacyNotice()
                _uiState.update { it.copy(showPrivacyNoticeSheet = false, privacyNoticeAccepted = true) }
                if (_uiState.value.composerText.isNotBlank() ||
                    _uiState.value.pendingAttachments.any { it.status == AttachmentUploadStatus.READY }
                ) {
                    sendCurrentMessage()
                }
            }
            ChatIntent.DismissPrivacyNotice -> _uiState.update { it.copy(showPrivacyNoticeSheet = false) }
        }
    }

    private fun startNewChat() {
        conversationLoadJob?.cancel()
        conversationLoadGeneration += 1
        discardPendingAttachments()
        stopStreaming()
        _uiState.update {
            it.copy(
                conversationId = null,
                conversationTitle = null,
                messages = emptyList(),
                composerText = "",
                pendingAttachments = emptyList(),
                isRecordingAudio = false,
                isTranscribingAudio = false,
                isStreaming = false,
                isLoadingConversation = false,
                isEditingMessage = false,
                editingParentMessageId = null,
                studyModeEnabled = sessionPreferences.studyModeDefault.value,
            )
        }
    }

    private fun attachMedia(uri: Uri, isImage: Boolean) {
        if (!sessionPreferences.privacyNoticeAccepted.value) {
            requestPrivacyNotice()
            return
        }
        val localId = UUID.randomUUID().toString()
        val placeholder = PendingAttachmentUi(
            localId = localId,
            filename = "…",
            status = AttachmentUploadStatus.UPLOADING,
        )
        _uiState.update { state ->
            state.copy(pendingAttachments = state.pendingAttachments + placeholder)
        }
        viewModelScope.launch {
            val prepared = try {
                if (isImage) {
                    sessionCoordinator.prepareImage(uri)
                } else {
                    sessionCoordinator.readFile(uri)
                }
            } catch (e: IllegalArgumentException) {
                Log.w("RuoChat", "Attachment rejected: ${e.message}", e)
                _uiState.update { state ->
                    state.copy(pendingAttachments = state.pendingAttachments.filterNot { it.localId == localId })
                }
                _effects.emit(ChatEffect.ShowMessage(R.string.attachment_too_large))
                return@launch
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Log.w("RuoChat", "Attachment prepare/upload failed", e)
                _uiState.update { state ->
                    state.copy(pendingAttachments = state.pendingAttachments.filterNot { it.localId == localId })
                }
                _effects.emit(ChatEffect.ShowMessage(R.string.attachment_status_failed))
                return@launch
            }

            if (_uiState.value.pendingAttachments.none { it.localId == localId }) {
                return@launch
            }

            val cacheResult = try {
                sessionCoordinator.cacheAttachment(prepared.filename, prepared.mimeType, prepared.bytes)
            } catch (error: IOException) {
                Log.e("RuoChat", "Could not cache attachment securely", error)
                _uiState.update { state ->
                    state.copy(pendingAttachments = state.pendingAttachments.filterNot { it.localId == localId })
                }
                _effects.emit(ChatEffect.ShowMessage(R.string.attachment_cache_failed))
                return@launch
            }
            if (cacheResult is AttachmentCacheStoreResult.Full) {
                _uiState.update { state ->
                    state.copy(pendingAttachments = state.pendingAttachments.filterNot { it.localId == localId })
                }
                _effects.emit(ChatEffect.ShowMessage(R.string.attachment_cache_full))
                return@launch
            }
            val cached = (cacheResult as AttachmentCacheStoreResult.Stored).attachment
            if (_uiState.value.pendingAttachments.none { it.localId == localId }) {
                val removed = try {
                    sessionCoordinator.removeCachedAttachment(cached.cacheId)
                } catch (error: IOException) {
                    Log.e("RuoChat", "Could not remove a cancelled cached attachment", error)
                    null
                }
                if (removed?.complete != true) {
                    _effects.emit(ChatEffect.ShowMessage(R.string.attachment_cache_failed))
                }
                return@launch
            }

            _uiState.update { state ->
                state.copy(
                    pendingAttachments = state.pendingAttachments.map { item ->
                        if (item.localId == localId) {
                            item.copy(
                                filename = prepared.filename,
                                cacheId = cached.cacheId,
                                mimeType = prepared.mimeType,
                            )
                        } else {
                            item
                        }
                    },
                )
            }

            when (val result = sessionCoordinator.uploadAttachment(prepared.filename, prepared.mimeType, prepared.bytes)) {
                is MediaResult.Success -> {
                    val cacheLinked = try {
                        sessionCoordinator.setCachedAttachmentId(cached.cacheId, result.value.id)
                    } catch (error: IOException) {
                        Log.e("RuoChat", "Could not link uploaded attachment to its encrypted cache", error)
                        false
                    }
                    if (!cacheLinked) {
                        deleteRemoteAttachment(result.value.id)
                        if (_uiState.value.pendingAttachments.any { it.localId == localId }) {
                            _effects.emit(ChatEffect.ShowMessage(R.string.attachment_cache_failed))
                        }
                        return@launch
                    }
                    if (_uiState.value.pendingAttachments.none { it.localId == localId }) {
                        deleteRemoteAttachment(result.value.id)
                    } else {
                        _uiState.update { state ->
                            state.copy(
                                pendingAttachments = state.pendingAttachments.map { item ->
                                    if (item.localId == localId) {
                                        item.copy(
                                            attachmentId = result.value.id,
                                            status = AttachmentUploadStatus.READY,
                                        )
                                    } else {
                                        item
                                    }
                                },
                            )
                        }
                    }
                }
                is MediaResult.Error -> {
                    Log.w("RuoChat", "Attachment upload error: ${result.failure.code}")
                    val orphanedAttachmentId = result.failure.attachmentIdToDelete
                    if (orphanedAttachmentId != null && !deleteRemoteAttachment(orphanedAttachmentId)) {
                        try {
                            sessionCoordinator.setCachedAttachmentId(cached.cacheId, orphanedAttachmentId)
                        } catch (error: IOException) {
                            Log.e("RuoChat", "Could not link orphaned attachment to its encrypted cache", error)
                        }
                        _uiState.update { state ->
                            state.copy(
                                pendingAttachments = state.pendingAttachments.map { item ->
                                    if (item.localId == localId) {
                                        item.copy(
                                            attachmentId = orphanedAttachmentId,
                                            status = AttachmentUploadStatus.FAILED,
                                        )
                                    } else {
                                        item
                                    }
                                },
                            )
                        }
                        return@launch
                    }
                    if (result.failure.code == MediaFailureCode.UNAUTHENTICATED) {
                        sessionCoordinator.signOut()
                        _effects.emit(ChatEffect.SignedOut)
                        return@launch
                    }
                    _uiState.update { state ->
                        state.copy(
                            pendingAttachments = state.pendingAttachments.map { item ->
                                if (item.localId == localId) item.copy(status = AttachmentUploadStatus.FAILED) else item
                            },
                        )
                    }
                    val errRes = when (result.failure.code) {
                        MediaFailureCode.PAYLOAD_TOO_LARGE -> R.string.attachment_too_large
                        MediaFailureCode.STORAGE_QUOTA_EXCEEDED -> R.string.attachment_storage_full
                        else -> R.string.attachment_status_failed
                    }
                    _effects.emit(ChatEffect.ShowMessage(errRes))
                }
            }
        }
    }

    private fun removeAttachment(localId: String) {
        val attachment = _uiState.value.pendingAttachments.firstOrNull { it.localId == localId } ?: return
        _uiState.update { state ->
            state.copy(pendingAttachments = state.pendingAttachments.filterNot { it.localId == localId })
        }
        viewModelScope.launch { discardAttachment(attachment) }
    }

    private fun discardPendingAttachments() {
        val attachments = _uiState.value.pendingAttachments
        _uiState.update { it.copy(pendingAttachments = emptyList()) }
        if (attachments.isNotEmpty()) {
            viewModelScope.launch {
                attachments.forEach { discardAttachment(it) }
            }
        }
    }

    private suspend fun discardAttachment(attachment: PendingAttachmentUi) {
        val cachedRemoval = attachment.cacheId?.let { cacheId ->
            try {
                sessionCoordinator.removeCachedAttachment(cacheId)
            } catch (error: IOException) {
                Log.e("RuoChat", "Could not remove cached attachment", error)
                null
            }
        }
        if (cachedRemoval?.complete == false || (attachment.cacheId != null && cachedRemoval == null)) {
            _effects.emit(ChatEffect.ShowMessage(R.string.attachment_cache_failed))
        }
        (cachedRemoval?.attachmentIds.orEmpty() + listOfNotNull(attachment.attachmentId))
            .distinct()
            .forEach { deleteRemoteAttachment(it) }
    }

    private suspend fun deleteRemoteAttachment(attachmentId: String): Boolean {
        when (val result = sessionCoordinator.deleteAttachment(attachmentId)) {
            is MediaResult.Success -> return true
            is MediaResult.Error -> {
                Log.w("RuoChat", "Attachment delete error: ${result.failure.code}")
                if (result.failure.code == MediaFailureCode.UNAUTHENTICATED) {
                    sessionCoordinator.signOut()
                    _effects.emit(ChatEffect.SignedOut)
                } else {
                    _effects.emit(ChatEffect.ShowMessage(R.string.attachment_status_failed))
                }
            }
        }
        return false
    }

    private fun requestPrivacyNotice() {
        _uiState.update { it.copy(showPrivacyNoticeSheet = true) }
    }

    private fun transcribeAudio(audioFile: File, mimeType: String) {
        if (!sessionPreferences.privacyNoticeAccepted.value) {
            requestPrivacyNotice()
            if (audioFile.exists() && !audioFile.delete()) {
                Log.w("RuoChat", "Could not delete audio recorded before privacy notice acceptance")
            }
            return
        }
        _uiState.update { it.copy(isRecordingAudio = false, isTranscribingAudio = true) }
        viewModelScope.launch {
            try {
                when (val result = sessionCoordinator.transcribeAudio(audioFile = audioFile, mimeType = mimeType)) {
                    is MediaResult.Success -> {
                        val transcript = result.value.transcript.trim()
                        if (transcript.isNotEmpty()) {
                            _uiState.update { state ->
                                val combined = if (state.composerText.isBlank()) {
                                    transcript
                                } else {
                                    state.composerText.trimEnd() + " " + transcript
                                }
                                state.copy(composerText = combined)
                            }
                            scheduleDraftSave(_uiState.value.composerText)
                        }
                    }
                    is MediaResult.Error -> {
                        if (result.failure.code == MediaFailureCode.UNAUTHENTICATED) {
                            sessionCoordinator.signOut()
                            _effects.emit(ChatEffect.SignedOut)
                        } else {
                            _effects.emit(ChatEffect.ShowMessage(R.string.transcribe_failed))
                        }
                    }
                }
            } finally {
                _uiState.update { it.copy(isTranscribingAudio = false) }
                runCatching { audioFile.delete() }
            }
        }
    }

    private fun exportAttachment(attachmentId: String, format: String) {
        viewModelScope.launch {
            when (val result = sessionCoordinator.exportAttachment(attachmentId, format)) {
                is MediaResult.Success -> {
                    if (format.equals("txt", ignoreCase = true)) {
                        _effects.emit(
                            ChatEffect.CopyText(String(result.value.bytes, StandardCharsets.UTF_8)),
                        )
                    } else {
                        _effects.emit(
                            ChatEffect.SaveDocument(
                                filename = result.value.filename,
                                mimeType = result.value.mimeType,
                                bytes = result.value.bytes,
                            ),
                        )
                    }
                }
                is MediaResult.Error -> {
                    if (result.failure.code == MediaFailureCode.UNAUTHENTICATED) {
                        sessionCoordinator.signOut()
                        _effects.emit(ChatEffect.SignedOut)
                    } else {
                        _effects.emit(ChatEffect.ShowMessage(R.string.export_failed))
                    }
                }
            }
        }
    }

    private fun downloadAttachment(
        attachmentId: String,
        cacheId: String?,
        filename: String,
        mimeType: String,
    ) {
        viewModelScope.launch {
            val bytes = loadAttachment(attachmentId, cacheId)
            if (bytes == null) {
                _effects.emit(ChatEffect.ShowMessage(R.string.attachment_preview_failed))
            } else {
                _effects.emit(ChatEffect.SaveDocument(filename, mimeType, bytes))
            }
        }
    }

    suspend fun loadAttachment(attachmentId: String, cacheId: String?): ByteArray? {
        if (!cacheId.isNullOrBlank()) {
            try {
                sessionCoordinator.readCachedAttachment(cacheId)?.let { return it }
            } catch (error: IOException) {
                Log.w("RuoChat", "Could not read local attachment cache; trying the account copy", error)
            }
        }
        return when (val result = sessionCoordinator.getAttachmentOriginal(attachmentId)) {
            is MediaResult.Success -> result.value.bytes
            is MediaResult.Error -> {
                if (result.failure.code == MediaFailureCode.UNAUTHENTICATED) {
                    sessionCoordinator.signOut()
                    _effects.emit(ChatEffect.SignedOut)
                }
                null
            }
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
        conversationLoadJob?.cancel()
        val generation = ++conversationLoadGeneration
        discardPendingAttachments()
        stopStreaming()
        _uiState.update {
            it.copy(
                conversationId = conversationId,
                conversationTitle = it.conversations.firstOrNull { conversation ->
                    conversation.id == conversationId
                }?.title,
                messages = emptyList(),
                composerText = "",
                isStreaming = false,
                isLoadingConversation = true,
                isEditingMessage = false,
                editingParentMessageId = null,
            )
        }
        conversationLoadJob = viewModelScope.launch {
            try {
                val client = sessionCoordinator.getClient()
                val conversations = client.listAllConversations()
                val selected = conversations.firstOrNull { it.id == conversationId }
                val newestFirst = client.listMessages(conversationId, limit = 100u)
                    .map { it.toUi() }
                val localAttachmentRecords = sessionCoordinator.cachedAttachmentsForConversation(conversationId)
                val localAttachmentsByMessage = localAttachmentRecords
                    .filter { it.attachmentId != null && it.messageClientMsgId != null }
                    .groupBy { requireNotNull(it.messageClientMsgId) }
                    .mapValues { (_, attachments) -> attachments.map { it.toUi() } }
                val remoteAttachments = when (
                    val result = sessionCoordinator.listConversationAttachments(conversationId)
                ) {
                    is MediaResult.Success -> result.value
                    is MediaResult.Error -> emptyList()
                }
                val remoteAttachmentsByMessage = remoteAttachments
                    .groupBy { it.clientMsgId }
                    .mapValues { (_, attachments) -> attachments.map { it.toUi() } }
                val messages = orderLoadedConversationMessages(newestFirst).map { message ->
                    if (message.role == MessageRole.USER) {
                        val attachments = (
                            remoteAttachmentsByMessage[message.clientMsgId].orEmpty() +
                                localAttachmentsByMessage[message.clientMsgId].orEmpty()
                            ).distinctBy { it.attachmentId }
                        message.copy(attachments = attachments)
                    } else {
                        message
                    }
                }
                val draft = client.getDraft(conversationId).orEmpty()
                if (generation != conversationLoadGeneration) return@launch
                _uiState.update {
                    it.copy(
                        conversationTitle = selected?.title,
                        conversations = conversations,
                        messages = messages,
                        composerText = draft,
                        isStreaming = false,
                        isLoadingConversation = false,
                        studyModeEnabled = selected?.studyModeDefault ?: sessionPreferences.studyModeDefault.value,
                    )
                }
                _effects.emit(ChatEffect.ScrollToBottom)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("RuoChat", "Could not load conversation history", error)
                if (generation == conversationLoadGeneration) {
                    _uiState.update { it.copy(isLoadingConversation = false) }
                    _effects.emit(ChatEffect.ShowMessage(R.string.conversation_load_failed))
                }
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
                try {
                    val removed = sessionCoordinator.removeCachedConversationAttachments(conversationId)
                    if (!removed.complete) {
                        _effects.emit(ChatEffect.ShowMessage(R.string.attachment_cache_failed))
                    }
                    removed.attachmentIds.forEach { deleteRemoteAttachment(it) }
                } catch (error: IOException) {
                    Log.e("RuoChat", "Could not remove conversation attachment cache", error)
                    _effects.emit(ChatEffect.ShowMessage(R.string.attachment_cache_failed))
                }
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
        val state = _uiState.value
        val text = state.composerText.trim()
        val hasUploading = state.pendingAttachments.any { it.status == AttachmentUploadStatus.UPLOADING }
        val readyAttachments = state.pendingAttachments
            .filter { it.status == AttachmentUploadStatus.READY && !it.attachmentId.isNullOrBlank() }
        val readyAttachmentIds = readyAttachments.mapNotNull { it.attachmentId }
        if ((text.isEmpty() && readyAttachmentIds.isEmpty()) || state.isStreaming || hasUploading) return
        if (!sessionPreferences.privacyNoticeAccepted.value) {
            _uiState.update { it.copy(showPrivacyNoticeSheet = true) }
            return
        }
        val parentId = state.editingParentMessageId
        val fallbackTitle = readyAttachments.firstOrNull()?.filename
        val attachmentUi = readyAttachments.mapNotNull { item ->
            item.attachmentId?.let {
                ChatAttachmentUi(
                    name = item.filename,
                    attachmentId = it,
                    cacheId = item.cacheId,
                    mimeType = item.mimeType,
                )
            }
        }
        dispatchUserMessage(
            text = text,
            intent = null,
            studyMode = state.studyModeEnabled,
            clearComposer = true,
            parentMessageId = parentId,
            attachmentIds = readyAttachmentIds,
            fallbackTitle = fallbackTitle,
            attachments = attachmentUi,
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
        attachmentIds: List<String> = emptyList(),
        fallbackTitle: String? = null,
        attachments: List<ChatAttachmentUi> = emptyList(),
    ) {
        val clientMsgId = UUID.randomUUID().toString()
        val currentState = _uiState.value
        val existingConvId = currentState.conversationId
        val convId = existingConvId ?: UUID.randomUUID().toString()
        val title = if (existingConvId == null) {
            deriveTitle(text.ifBlank { fallbackTitle ?: "" })
        } else {
            currentState.conversationTitle
        }

        _uiState.update { state ->
            val userItem = ChatMessageUi(
                stableKey = "user:$clientMsgId",
                clientMsgId = clientMsgId,
                role = MessageRole.USER,
                contentMd = text,
                status = LocalMessageStatus.SENT,
                attachments = attachments,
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
                pendingAttachments = if (clearComposer) emptyList() else state.pendingAttachments,
                isEditingMessage = if (clearComposer) false else state.isEditingMessage,
                editingParentMessageId = if (clearComposer) null else state.editingParentMessageId,
                isStreaming = true,
                messages = state.messages + userItem + assistantItem,
            )
        }

        viewModelScope.launch {
            _effects.emit(ChatEffect.ScrollToBottom)
            val cacheIds = attachments.mapNotNull { it.cacheId }
            if (cacheIds.isNotEmpty()) {
                try {
                    sessionCoordinator.linkCachedAttachments(cacheIds, convId, clientMsgId)
                } catch (error: IOException) {
                    Log.e("RuoChat", "Could not link attachment cache to sent message", error)
                    markAssistantError(
                        clientMsgId,
                        SafeCoreError(CoreFailureCode.INTERNAL, retryable = false, retryAfterSec = null),
                    )
                    _effects.emit(ChatEffect.ShowMessage(R.string.attachment_cache_failed))
                    return@launch
                }
            }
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
                    attachmentIds = attachmentIds,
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
                            request.attachmentIds.forEach(sessionCoordinator::acknowledgeUploadedAttachment)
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
        val list = runCatching { client.listAllConversations() }.getOrDefault(emptyList())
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
            createdAtUs = createdAtUs,
            canRetry = role == MessageRole.ASSISTANT && status == LocalMessageStatus.FAILED,
        )
    }

    private fun CachedAttachment.toUi(): ChatAttachmentUi = ChatAttachmentUi(
        name = filename,
        attachmentId = requireNotNull(attachmentId),
        cacheId = cacheId,
        mimeType = mimeType,
    )

    private fun ConversationAttachment.toUi(): ChatAttachmentUi = ChatAttachmentUi(
        name = filename,
        attachmentId = attachmentId,
        mimeType = mimeType,
        originalAvailable = originalAvailable,
    )
}
