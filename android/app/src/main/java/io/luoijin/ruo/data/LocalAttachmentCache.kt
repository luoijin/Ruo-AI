package io.luoijin.ruo.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

interface AttachmentCipher {
    fun encrypt(plaintext: ByteArray): ByteArray

    fun decrypt(ciphertext: ByteArray): ByteArray

    fun clearKey(): Boolean
}

@Singleton
class AndroidKeystoreAttachmentCipher internal constructor(
    private val keyAlias: String,
) : AttachmentCipher {
    @Inject
    constructor() : this(DEFAULT_KEY_ALIAS)

    override fun encrypt(plaintext: ByteArray): ByteArray = try {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, loadOrCreateKey())
        val encrypted = cipher.doFinal(plaintext)
        cipher.iv + encrypted
    } catch (error: GeneralSecurityException) {
        throw IOException("Could not encrypt cached attachment", error)
    }

    override fun decrypt(ciphertext: ByteArray): ByteArray {
        if (ciphertext.size <= IV_BYTES + GCM_TAG_BYTES) {
            throw IOException("Cached attachment is truncated")
        }
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val iv = ciphertext.copyOfRange(0, IV_BYTES)
            cipher.init(Cipher.DECRYPT_MODE, loadExistingKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(ciphertext, IV_BYTES, ciphertext.size - IV_BYTES)
        } catch (error: GeneralSecurityException) {
            throw IOException("Could not decrypt cached attachment", error)
        }
    }

    override fun clearKey(): Boolean = try {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE)
        keyStore.load(null)
        if (keyStore.containsAlias(keyAlias)) {
            keyStore.deleteEntry(keyAlias)
        }
        !keyStore.containsAlias(keyAlias)
    } catch (error: GeneralSecurityException) {
        throw IOException("Could not clear attachment-cache key", error)
    }

    private fun loadOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE)
        keyStore.load(null)
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_SIZE_BITS)
                .build(),
        )
        return generator.generateKey()
    }

    private fun loadExistingKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE)
        keyStore.load(null)
        return keyStore.getKey(keyAlias, null) as? SecretKey
            ?: throw IOException("Attachment-cache encryption key is missing")
    }

    private companion object {
        const val DEFAULT_KEY_ALIAS = "ruo_attachment_cache_aes_gcm_v1"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_SIZE_BITS = 256
        const val IV_BYTES = 12
        const val GCM_TAG_BITS = 128
        const val GCM_TAG_BYTES = GCM_TAG_BITS / 8
    }
}

data class CachedAttachment(
    val cacheId: String,
    val filename: String,
    val mimeType: String,
    val encryptedSizeBytes: Long,
    val attachmentId: String? = null,
    val conversationId: String? = null,
    val messageClientMsgId: String? = null,
)

sealed interface AttachmentCacheStoreResult {
    data class Stored(val attachment: CachedAttachment) : AttachmentCacheStoreResult
    data object Full : AttachmentCacheStoreResult
}

data class AttachmentCacheRemoval(
    val attachmentIds: List<String>,
    val complete: Boolean,
)

@Singleton
class LocalAttachmentCache internal constructor(
    private val directory: File,
    private val cipher: AttachmentCipher,
    private val maxCacheBytes: Long,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    @Inject
    constructor(
        @ApplicationContext context: android.content.Context,
        cipher: AndroidKeystoreAttachmentCipher,
    ) : this(
        directory = File(context.noBackupFilesDir, CACHE_DIRECTORY),
        cipher = cipher,
        maxCacheBytes = MAX_CACHE_BYTES,
    )

    private val mutex = Mutex()

    suspend fun storePending(
        filename: String,
        mimeType: String,
        bytes: ByteArray,
    ): AttachmentCacheStoreResult = withContext(ioDispatcher) {
        mutex.withLock {
            ensureDirectory()
            val records = readManifest()
            val encryptedBytes = cipher.encrypt(bytes)
            if (usedBytes() + encryptedBytes.size > maxCacheBytes) {
                return@withLock AttachmentCacheStoreResult.Full
            }

            val cacheId = UUID.randomUUID().toString()
            writeAtomically(cacheFilename(cacheId), encryptedBytes)
            val attachment = CachedAttachment(
                cacheId = cacheId,
                filename = filename,
                mimeType = mimeType,
                encryptedSizeBytes = encryptedBytes.size.toLong(),
            )
            try {
                writeManifest(records + attachment)
            } catch (error: IOException) {
                if (!deleteFile(cacheFilename(cacheId))) {
                    error.addSuppressed(IOException("Could not remove incomplete cached attachment"))
                }
                throw error
            }
            AttachmentCacheStoreResult.Stored(attachment)
        }
    }

    suspend fun setAttachmentId(cacheId: String, attachmentId: String) = withContext(ioDispatcher) {
        mutex.withLock {
            val records = readManifest()
            if (records.none { it.cacheId == cacheId }) return@withLock false
            writeManifest(
                records.map { item ->
                    if (item.cacheId == cacheId) item.copy(attachmentId = attachmentId) else item
                },
            )
            true
        }
    }

    suspend fun linkToMessage(
        cacheIds: List<String>,
        conversationId: String,
        messageClientMsgId: String,
    ) = withContext(ioDispatcher) {
        if (cacheIds.isEmpty()) return@withContext
        mutex.withLock {
            val records = readManifest()
            val ids = cacheIds.toSet()
            val foundIds = records.filter { it.cacheId in ids }.map { it.cacheId }.toSet()
            if (foundIds != ids) throw IOException("Some attachment-cache entries are missing")
            writeManifest(
                records.map { item ->
                    if (item.cacheId in ids) {
                        item.copy(
                            conversationId = conversationId,
                            messageClientMsgId = messageClientMsgId,
                        )
                    } else {
                        item
                    }
                },
            )
        }
    }

    suspend fun listForConversation(conversationId: String): List<CachedAttachment> =
        withContext(ioDispatcher) {
            mutex.withLock {
                readManifest().filter { it.conversationId == conversationId }
            }
        }

    suspend fun readBytes(cacheId: String): ByteArray? = withContext(ioDispatcher) {
        mutex.withLock {
            val attachment = readManifest().firstOrNull { it.cacheId == cacheId } ?: return@withLock null
            val encryptedFile = File(directory, cacheFilename(attachment.cacheId))
            if (!encryptedFile.isFile) throw IOException("Cached attachment file is missing")
            cipher.decrypt(encryptedFile.readBytes())
        }
    }

    suspend fun deleteAttachment(cacheId: String): AttachmentCacheRemoval = withContext(ioDispatcher) {
        mutex.withLock {
            val records = readManifest()
            val attachment = records.firstOrNull { it.cacheId == cacheId }
                ?: return@withLock AttachmentCacheRemoval(emptyList(), complete = true)
            writeManifest(records.filterNot { it.cacheId == cacheId })
            AttachmentCacheRemoval(
                attachmentIds = listOfNotNull(attachment.attachmentId),
                complete = deleteFile(cacheFilename(attachment.cacheId)),
            )
        }
    }

    suspend fun deleteConversation(conversationId: String): AttachmentCacheRemoval =
        removeWhere { it.conversationId == conversationId }

    suspend fun deleteUnlinked(): AttachmentCacheRemoval =
        removeWhere { it.conversationId == null }

    suspend fun clearAll(): Boolean = withContext(ioDispatcher) {
        mutex.withLock {
            val directoryDeleted = !directory.exists() || directory.deleteRecursively()
            val keyDeleted = cipher.clearKey()
            directoryDeleted && keyDeleted
        }
    }

    private suspend fun removeWhere(predicate: (CachedAttachment) -> Boolean): AttachmentCacheRemoval =
        withContext(ioDispatcher) {
            mutex.withLock {
                val records = readManifest()
                val removed = records.filter(predicate)
                if (removed.isEmpty()) {
                    return@withLock AttachmentCacheRemoval(emptyList(), complete = true)
                }
                writeManifest(records.filterNot(predicate))
                val filesDeleted = removed.map { deleteFile(cacheFilename(it.cacheId)) }.all { it }
                AttachmentCacheRemoval(
                    attachmentIds = removed.mapNotNull { it.attachmentId },
                    complete = filesDeleted,
                )
            }
        }

    private fun ensureDirectory() {
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create attachment-cache directory")
        }
        if (!directory.isDirectory) throw IOException("Attachment-cache path is not a directory")
    }

    private fun usedBytes(): Long {
        val files = directory.listFiles()
            ?: throw IOException("Could not inspect attachment-cache directory")
        return files.filter { it.isFile && it.name.endsWith(".bin") }
            .sumOf { it.length() }
    }

    private fun readManifest(): List<CachedAttachment> {
        val manifest = File(directory, MANIFEST_FILENAME)
        if (!directory.exists()) return emptyList()
        val records: List<CachedAttachment> = try {
            if (!manifest.isFile) {
                emptyList()
            } else {
                val json = JSONArray(String(cipher.decrypt(manifest.readBytes()), StandardCharsets.UTF_8))
                buildList<CachedAttachment>(json.length()) {
                    for (index in 0 until json.length()) {
                        val item = json.getJSONObject(index)
                        val cacheId = item.getString("cache_id")
                        cacheFilename(cacheId)
                        add(
                            CachedAttachment(
                                cacheId = cacheId,
                                filename = item.getString("filename"),
                                mimeType = item.getString("mime_type"),
                                encryptedSizeBytes = item.getLong("encrypted_size_bytes"),
                                attachmentId = item.nullableString("attachment_id"),
                                conversationId = item.nullableString("conversation_id"),
                                messageClientMsgId = item.nullableString("message_client_msg_id"),
                            ),
                        )
                    }
                }
            }
        } catch (error: JSONException) {
            throw IOException("Attachment-cache manifest is invalid", error)
        }
        cleanupOrphanedFiles(records)
        return records
    }

    private fun cleanupOrphanedFiles(records: List<CachedAttachment>) {
        val expectedFiles = records.mapTo(mutableSetOf()) { cacheFilename(it.cacheId) }
        val files = directory.listFiles()
            ?: throw IOException("Could not inspect attachment-cache directory")
        files.filter { it.isFile && it.name.endsWith(".bin") && it.name !in expectedFiles }
            .forEach { file ->
                if (!file.delete()) throw IOException("Could not remove orphaned attachment-cache file")
            }
        records.forEach { attachment ->
            if (!File(directory, cacheFilename(attachment.cacheId)).isFile) {
                throw IOException("Cached attachment file is missing")
            }
        }
    }

    private fun cacheFilename(cacheId: String): String {
        val validId = try {
            UUID.fromString(cacheId).toString() == cacheId
        } catch (_: IllegalArgumentException) {
            false
        }
        if (!validId) throw IOException("Attachment-cache ID is invalid")
        return "$cacheId.bin"
    }

    private fun writeManifest(records: List<CachedAttachment>) {
        val json = JSONArray()
        records.forEach { attachment ->
            json.put(
                JSONObject()
                    .put("cache_id", attachment.cacheId)
                    .put("filename", attachment.filename)
                    .put("mime_type", attachment.mimeType)
                    .put("encrypted_size_bytes", attachment.encryptedSizeBytes)
                    .put("attachment_id", attachment.attachmentId ?: JSONObject.NULL)
                    .put("conversation_id", attachment.conversationId ?: JSONObject.NULL)
                    .put("message_client_msg_id", attachment.messageClientMsgId ?: JSONObject.NULL),
            )
        }
        ensureDirectory()
        writeAtomically(MANIFEST_FILENAME, cipher.encrypt(json.toString().toByteArray(StandardCharsets.UTF_8)))
    }

    private fun JSONObject.nullableString(key: String): String? =
        if (isNull(key)) null else getString(key)

    private fun deleteFile(filename: String): Boolean {
        val file = File(directory, filename)
        return !file.exists() || file.delete()
    }

    private fun writeAtomically(filename: String, bytes: ByteArray) {
        ensureDirectory()
        val destination = File(directory, filename)
        val temporary = File(directory, "$filename.${UUID.randomUUID()}.tmp")
        try {
            FileOutputStream(temporary).use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            try {
                Files.move(
                    temporary.toPath(),
                    destination.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    temporary.toPath(),
                    destination.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
        } finally {
            if (temporary.exists() && !temporary.delete()) {
                throw IOException("Could not remove temporary attachment-cache file")
            }
        }
    }

    companion object {
        const val MAX_CACHE_BYTES = 250_000_000L
        private const val CACHE_DIRECTORY = "attachment-cache"
        private const val MANIFEST_FILENAME = "manifest.enc"
    }
}
