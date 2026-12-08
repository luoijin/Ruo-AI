package io.luoijin.ruo.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import io.luoijin.ruo.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

data class StoredTokens(
    val accessToken: String,
    val refreshToken: String,
)

@Singleton
class SessionPreferences @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private val _themeMode = MutableStateFlow(
        ThemeMode.fromStorageKey(prefs.getString(KEY_THEME_MODE, null)),
    )
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _preferredAiLang = MutableStateFlow(
        AiLanguageOption.fromCode(prefs.getString(KEY_PREFERRED_AI_LANG, null)),
    )
    val preferredAiLang: StateFlow<AiLanguageOption> = _preferredAiLang.asStateFlow()

    private val _uiLang = MutableStateFlow(
        UiLanguageOption.fromCode(prefs.getString(KEY_UI_LANG, null)),
    )
    val uiLang: StateFlow<UiLanguageOption> = _uiLang.asStateFlow()

    private val _studyModeDefault = MutableStateFlow(
        prefs.getBoolean(KEY_STUDY_MODE_DEFAULT, false),
    )
    val studyModeDefault: StateFlow<Boolean> = _studyModeDefault.asStateFlow()

    private val _privacyNoticeAccepted = MutableStateFlow(
        prefs.getBoolean(KEY_PRIVACY_NOTICE_ACCEPTED, false),
    )
    val privacyNoticeAccepted: StateFlow<Boolean> = _privacyNoticeAccepted.asStateFlow()

    private val _userEmail = MutableStateFlow(prefs.getString(KEY_USER_EMAIL, null))
    val userEmail: StateFlow<String?> = _userEmail.asStateFlow()

    private val _hasSession = MutableStateFlow(readTokens() != null)
    val hasSession: StateFlow<Boolean> = _hasSession.asStateFlow()

    val baseUrl: String
        get() {
            val saved = prefs.getString(KEY_BASE_URL, null)?.trim().orEmpty()
            return if (saved.isNotEmpty() && (saved.startsWith("https://") || BuildConfig.DEBUG)) {
                saved
            } else if (BuildConfig.DEBUG) {
                DEFAULT_DEBUG_BASE_URL
            } else {
                DEFAULT_RELEASE_BASE_URL
            }
        }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.storageKey).apply()
        _themeMode.value = mode
    }

    fun setPreferredAiLang(option: AiLanguageOption) {
        prefs.edit().putString(KEY_PREFERRED_AI_LANG, option.code).apply()
        _preferredAiLang.value = option
    }

    fun setUiLang(option: UiLanguageOption) {
        prefs.edit().putString(KEY_UI_LANG, option.code).commit()
        _uiLang.value = option
    }

    fun setStudyModeDefault(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_STUDY_MODE_DEFAULT, enabled).apply()
        _studyModeDefault.value = enabled
    }

    fun acceptPrivacyNotice() {
        prefs.edit().putBoolean(KEY_PRIVACY_NOTICE_ACCEPTED, true).apply()
        _privacyNoticeAccepted.value = true
    }

    fun saveSession(userId: String, email: String, tokens: StoredTokens) {
        val encryptedAccess = encryptSecret(tokens.accessToken)
        val encryptedRefresh = encryptSecret(tokens.refreshToken)
        prefs.edit()
            .putString(KEY_USER_ID, userId)
            .putString(KEY_USER_EMAIL, email)
            .putString(KEY_ACCESS_TOKEN, encryptedAccess)
            .putString(KEY_REFRESH_TOKEN, encryptedRefresh)
            .commit()
        _userEmail.value = email
        _hasSession.value = true
    }

    fun updateTokens(tokens: StoredTokens) {
        val encryptedAccess = encryptSecret(tokens.accessToken)
        val encryptedRefresh = encryptSecret(tokens.refreshToken)
        prefs.edit()
            .putString(KEY_ACCESS_TOKEN, encryptedAccess)
            .putString(KEY_REFRESH_TOKEN, encryptedRefresh)
            .commit()
        _hasSession.value = true
    }

    fun readTokens(): StoredTokens? {
        val accessEnc = prefs.getString(KEY_ACCESS_TOKEN, null) ?: return null
        val refreshEnc = prefs.getString(KEY_REFRESH_TOKEN, null) ?: return null
        val access = decryptSecret(accessEnc) ?: return null
        val refresh = decryptSecret(refreshEnc) ?: return null
        if (access.isBlank() || refresh.isBlank()) return null
        return StoredTokens(accessToken = access, refreshToken = refresh)
    }

    fun currentUserId(): String? = prefs.getString(KEY_USER_ID, null)

    @Synchronized
    fun recordPendingAttachmentDeletion(userId: String, attachmentId: String) {
        if (userId.isBlank() || !attachmentId.matches(ATTACHMENT_ID_PATTERN)) return
        val queue = prefs.getStringSet(KEY_PENDING_ATTACHMENT_DELETIONS, emptySet()).orEmpty().toMutableSet()
        if (queue.add("$userId$ATTACHMENT_DELETE_SEPARATOR$attachmentId")) {
            prefs.edit().putStringSet(KEY_PENDING_ATTACHMENT_DELETIONS, queue).commit()
        }
    }

    fun pendingAttachmentDeletionsForCurrentUser(): List<String> {
        val userId = currentUserId() ?: return emptyList()
        return prefs.getStringSet(KEY_PENDING_ATTACHMENT_DELETIONS, emptySet())
            .orEmpty()
            .mapNotNull { item ->
                val parts = item.split(ATTACHMENT_DELETE_SEPARATOR, limit = 2)
                parts.getOrNull(1)?.takeIf {
                    parts.firstOrNull() == userId && it.matches(ATTACHMENT_ID_PATTERN)
                }
            }
    }

    @Synchronized
    fun clearPendingAttachmentDeletion(userId: String, attachmentId: String) {
        val queue = prefs.getStringSet(KEY_PENDING_ATTACHMENT_DELETIONS, emptySet()).orEmpty().toMutableSet()
        if (queue.remove("$userId$ATTACHMENT_DELETE_SEPARATOR$attachmentId")) {
            prefs.edit().putStringSet(KEY_PENDING_ATTACHMENT_DELETIONS, queue).commit()
        }
    }

    fun clearSession() {
        prefs.edit()
            .remove(KEY_USER_ID)
            .remove(KEY_USER_EMAIL)
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_PREFERRED_AI_LANG)
            .remove(KEY_STUDY_MODE_DEFAULT)
            .commit()
        _userEmail.value = null
        _preferredAiLang.value = AiLanguageOption.AUTO
        _studyModeDefault.value = false
        _hasSession.value = false
    }

    private fun encryptSecret(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val ct = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
        val ivB64 = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val ctB64 = Base64.encodeToString(ct, Base64.NO_WRAP)
        return "$ivB64:$ctB64"
    }

    private fun decryptSecret(stored: String): String? {
        val parts = stored.split(':', limit = 2)
        if (parts.size != 2) return null
        val key = keyStore.getKey(WRAPPING_KEY_ALIAS, null) as? SecretKey ?: return null
        return try {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ct = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(ct), StandardCharsets.UTF_8)
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun getOrCreateKey(): SecretKey {
        (keyStore.getKey(WRAPPING_KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                WRAPPING_KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val WRAPPING_KEY_ALIAS = "ruo-session-wrapping-key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128

        private const val PREFS_NAME = "ruo_session_prefs"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_PREFERRED_AI_LANG = "preferred_ai_lang"
        private const val KEY_UI_LANG = "ui_lang"
        private const val KEY_STUDY_MODE_DEFAULT = "study_mode_default"
        private const val KEY_PRIVACY_NOTICE_ACCEPTED = "privacy_notice_accepted_account_storage_v2"
        private const val KEY_BASE_URL = "base_url"

        fun readStoredUiLang(context: Context): String =
            UiLanguageOption.fromCode(
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(KEY_UI_LANG, null),
            ).code
        private const val KEY_USER_ID = "user_id"
        private const val KEY_USER_EMAIL = "user_email"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_PENDING_ATTACHMENT_DELETIONS = "pending_attachment_deletions"
        private const val ATTACHMENT_DELETE_SEPARATOR = "|"
        private val ATTACHMENT_ID_PATTERN = Regex("[A-Za-z0-9_-]+")

        const val DEFAULT_DEBUG_BASE_URL = "http://localhost:8000"
        const val DEFAULT_RELEASE_BASE_URL = "https://api.ruo.ai"
    }
}
