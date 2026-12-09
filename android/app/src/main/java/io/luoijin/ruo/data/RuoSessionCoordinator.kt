package io.luoijin.ruo.data

import android.content.Context
import android.util.Log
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
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RuoSessionCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionPreferences: SessionPreferences,
    private val authApiClient: AuthApiClient,
    private val mediaApiClient: MediaApiClient,
    private val attachmentCache: LocalAttachmentCache,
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

    suspend fun deleteAccount(): AuthResult<Unit> {
        val tokens = sessionPreferences.readTokens()
            ?: return AuthResult.Error(AuthFailure(AuthFailureCode.UNAUTHENTICATED))
        val first = authApiClient.deleteMe(sessionPreferences.baseUrl, tokens.accessToken)
        val result = if (first is AuthResult.Error && first.failure.code == AuthFailureCode.UNAUTHENTICATED) {
            if (!refreshSession()) return first
            val refreshed = sessionPreferences.readTokens() ?: return first
            authApiClient.deleteMe(sessionPreferences.baseUrl, refreshed.accessToken)
        } else {
            first
        }
        if (result is AuthResult.Success) {
            signOut()
        }
        return result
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

    suspend fun prepareImage(uri: android.net.Uri): PreparedMedia =
        mediaApiClient.prepareImageBytes(context, uri)

    suspend fun readFile(uri: android.net.Uri): PreparedMedia =
        mediaApiClient.readFileBytes(context, uri)

    suspend fun cacheAttachment(
        filename: String,
        mimeType: String,
        bytes: ByteArray,
    ): AttachmentCacheStoreResult = attachmentCache.storePending(filename, mimeType, bytes)

    suspend fun setCachedAttachmentId(cacheId: String, attachmentId: String): Boolean =
        attachmentCache.setAttachmentId(cacheId, attachmentId)

    suspend fun linkCachedAttachments(
        cacheIds: List<String>,
        conversationId: String,
        messageClientMsgId: String,
    ) = attachmentCache.linkToMessage(cacheIds, conversationId, messageClientMsgId)

    suspend fun cachedAttachmentsForConversation(conversationId: String): List<CachedAttachment> =
        attachmentCache.listForConversation(conversationId)

    suspend fun readCachedAttachment(cacheId: String): ByteArray? = attachmentCache.readBytes(cacheId)

    suspend fun removeCachedAttachment(cacheId: String): AttachmentCacheRemoval =
        attachmentCache.deleteAttachment(cacheId)

    suspend fun removeCachedConversationAttachments(conversationId: String): AttachmentCacheRemoval =
        attachmentCache.deleteConversation(conversationId)

    suspend fun removeUnlinkedCachedAttachments(): AttachmentCacheRemoval =
        attachmentCache.deleteUnlinked()

    suspend fun uploadAttachment(
        filename: String,
        mimeType: String,
        bytes: ByteArray,
    ): MediaResult<UploadedAttachment> {
        val userId = sessionPreferences.currentUserId()
        val tokens = sessionPreferences.readTokens()
            ?: return MediaResult.Error(MediaFailure(MediaFailureCode.UNAUTHENTICATED))
        var firstCreatedAttachmentId: String? = null
        val first = mediaApiClient.uploadAttachment(
            baseUrl = sessionPreferences.baseUrl,
            accessToken = tokens.accessToken,
            filename = filename,
            mimeType = mimeType,
            bytes = bytes,
            onAttachmentCreated = { attachmentId ->
                firstCreatedAttachmentId = attachmentId
                if (userId != null) {
                    sessionPreferences.recordPendingAttachmentDeletion(userId, attachmentId)
                }
            },
        )
        if (userId != null && first is MediaResult.Error && first.failure.attachmentIdToDelete == null) {
            firstCreatedAttachmentId?.let { sessionPreferences.clearPendingAttachmentDeletion(userId, it) }
        }
        val orphanedAttachmentId = (first as? MediaResult.Error)?.failure?.attachmentIdToDelete
        if (userId != null && orphanedAttachmentId != null) {
            sessionPreferences.recordPendingAttachmentDeletion(userId, orphanedAttachmentId)
        }
        if (first !is MediaResult.Error || first.failure.code != MediaFailureCode.UNAUTHENTICATED) {
            updateMediaStatus(first)
            return first
        }
        if (!refreshSession()) {
            updateMediaStatus(first)
            return first
        }
        val refreshed = sessionPreferences.readTokens() ?: return first
        if (orphanedAttachmentId != null) {
            when (
                val cleanup = mediaApiClient.deleteAttachment(
                    baseUrl = sessionPreferences.baseUrl,
                    accessToken = refreshed.accessToken,
                    attachmentId = orphanedAttachmentId,
                )
            ) {
                is MediaResult.Success -> {
                    if (userId != null) {
                        sessionPreferences.clearPendingAttachmentDeletion(userId, orphanedAttachmentId)
                    }
                }
                is MediaResult.Error -> {
                    if (userId != null) {
                        sessionPreferences.recordPendingAttachmentDeletion(userId, orphanedAttachmentId)
                    }
                    val cleanupResult = MediaResult.Error(
                        cleanup.failure.copy(attachmentIdToDelete = orphanedAttachmentId),
                    )
                    updateMediaStatus(cleanupResult)
                    return cleanupResult
                }
            }
        }
        var retriedCreatedAttachmentId: String? = null
        val retried = mediaApiClient.uploadAttachment(
            baseUrl = sessionPreferences.baseUrl,
            accessToken = refreshed.accessToken,
            filename = filename,
            mimeType = mimeType,
            bytes = bytes,
            onAttachmentCreated = { attachmentId ->
                retriedCreatedAttachmentId = attachmentId
                if (userId != null) {
                    sessionPreferences.recordPendingAttachmentDeletion(userId, attachmentId)
                }
            },
        )
        if (userId != null && retried is MediaResult.Error && retried.failure.attachmentIdToDelete == null) {
            retriedCreatedAttachmentId?.let { sessionPreferences.clearPendingAttachmentDeletion(userId, it) }
        }
        return retried.also(::updateMediaStatus)
    }

    fun acknowledgeUploadedAttachment(attachmentId: String) {
        val userId = sessionPreferences.currentUserId() ?: return
        sessionPreferences.clearPendingAttachmentDeletion(userId, attachmentId)
    }

    suspend fun deleteAttachment(attachmentId: String): MediaResult<Unit> {
        val userId = sessionPreferences.currentUserId()
        val result = runMediaRequest { accessToken ->
            mediaApiClient.deleteAttachment(
                baseUrl = sessionPreferences.baseUrl,
                accessToken = accessToken,
                attachmentId = attachmentId,
            )
        }
        if (userId != null) {
            when (result) {
                is MediaResult.Success -> sessionPreferences.clearPendingAttachmentDeletion(userId, attachmentId)
                is MediaResult.Error -> sessionPreferences.recordPendingAttachmentDeletion(userId, attachmentId)
            }
        }
        return result
    }

    suspend fun listConversationAttachments(conversationId: String): MediaResult<List<ConversationAttachment>> =
        runMediaRequest { accessToken ->
            mediaApiClient.listConversationAttachments(
                baseUrl = sessionPreferences.baseUrl,
                accessToken = accessToken,
                conversationId = conversationId,
            )
        }

    suspend fun getAttachmentOriginal(attachmentId: String): MediaResult<ExportedFile> =
        runMediaRequest { accessToken ->
            mediaApiClient.getAttachmentOriginal(
                baseUrl = sessionPreferences.baseUrl,
                accessToken = accessToken,
                attachmentId = attachmentId,
            )
        }

    suspend fun cleanupPendingAttachmentDeletions(): MediaResult<Unit> {
        for (attachmentId in sessionPreferences.pendingAttachmentDeletionsForCurrentUser()) {
            val result = deleteAttachment(attachmentId)
            if (result is MediaResult.Error) return result
        }
        return MediaResult.Success(Unit)
    }

    suspend fun transcribeAudio(
        audioFile: java.io.File,
        mimeType: String = "audio/mp4",
        languageHint: String? = null,
    ): MediaResult<TranscriptionResponse> = runMediaRequest { accessToken ->
        mediaApiClient.transcribeAudio(
            baseUrl = sessionPreferences.baseUrl,
            accessToken = accessToken,
            audioFile = audioFile,
            mimeType = mimeType,
            languageHint = languageHint,
        )
    }

    suspend fun exportAttachment(
        attachmentId: String,
        format: String,
    ): MediaResult<ExportedFile> = runMediaRequest { accessToken ->
        mediaApiClient.exportAttachment(
            baseUrl = sessionPreferences.baseUrl,
            accessToken = accessToken,
            attachmentId = attachmentId,
            format = format,
        )
    }

    private suspend fun <T> runMediaRequest(
        call: suspend (accessToken: String) -> MediaResult<T>,
    ): MediaResult<T> {
        val tokens = sessionPreferences.readTokens()
            ?: return MediaResult.Error(MediaFailure(MediaFailureCode.UNAUTHENTICATED))
        val first = call(tokens.accessToken)
        val result = if (first is MediaResult.Error && first.failure.code == MediaFailureCode.UNAUTHENTICATED) {
            if (!refreshSession()) {
                return first
            }
            val refreshed = sessionPreferences.readTokens() ?: return first
            call(refreshed.accessToken)
        } else {
            first
        }
        updateMediaStatus(result)
        return result
    }

    private fun updateMediaStatus(result: MediaResult<*>) {
        when (result) {
            is MediaResult.Success -> _isOffline.value = false
            is MediaResult.Error -> if (result.failure.code == MediaFailureCode.NETWORK) {
                _isOffline.value = true
            }
        }
    }

    suspend fun signOut() {
        val attachmentsCleared = try {
            attachmentCache.clearAll()
        } catch (error: IOException) {
            Log.w("RuoSession", "Attachment cache cleanup failed during sign-out", error)
            false
        }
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
        if (!attachmentsCleared) {
            Log.e("RuoSession", "Attachment cache remains encrypted after sign-out cleanup failure")
        }
    }
}
