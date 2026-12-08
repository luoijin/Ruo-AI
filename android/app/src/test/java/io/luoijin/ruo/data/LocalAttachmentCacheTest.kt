package io.luoijin.ruo.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalAttachmentCacheTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun storedAttachmentIsEncryptedLinkedAndRemovedWithConversation() = runBlocking {
        val directory = temporaryFolder.newFolder()
        val cipher = TestAttachmentCipher()
        val cache = LocalAttachmentCache(directory, cipher, maxCacheBytes = 1024, Dispatchers.IO)
        val plaintext = "image bytes".toByteArray()

        val stored = cache.storePending("photo.jpg", "image/jpeg", plaintext) as AttachmentCacheStoreResult.Stored
        val ciphertext = File(directory, "${stored.attachment.cacheId}.bin").readBytes()
        assertFalse(ciphertext.contentEquals(plaintext))
        assertTrue(cache.setAttachmentId(stored.attachment.cacheId, "attachment-1"))
        cache.linkToMessage(listOf(stored.attachment.cacheId), "conversation-1", "message-1")

        val linked = cache.listForConversation("conversation-1").single()
        assertEquals("message-1", linked.messageClientMsgId)
        assertEquals("attachment-1", linked.attachmentId)
        assertArrayEquals(plaintext, cache.readBytes(stored.attachment.cacheId))

        val removed = cache.deleteConversation("conversation-1")
        assertTrue(removed.complete)
        assertEquals(listOf("attachment-1"), removed.attachmentIds)
        assertTrue(cache.listForConversation("conversation-1").isEmpty())
        assertNull(cache.readBytes(stored.attachment.cacheId))
    }

    @Test
    fun fullCacheRejectsNewFileWithoutEvictingExistingFiles() = runBlocking {
        val directory = temporaryFolder.newFolder()
        val cache = LocalAttachmentCache(directory, TestAttachmentCipher(), maxCacheBytes = 9, Dispatchers.IO)

        val first = cache.storePending("one.txt", "text/plain", byteArrayOf(1, 2, 3))
        assertTrue(first is AttachmentCacheStoreResult.Stored)
        val second = cache.storePending("two.txt", "text/plain", byteArrayOf(4, 5, 6))
        assertTrue(second is AttachmentCacheStoreResult.Stored)

        val rejected = cache.storePending("three.txt", "text/plain", byteArrayOf(7, 8, 9))
        assertEquals(AttachmentCacheStoreResult.Full, rejected)
        assertEquals(2, directory.listFiles()!!.count { it.name.endsWith(".bin") })
        assertNotNull(cache.readBytes((first as AttachmentCacheStoreResult.Stored).attachment.cacheId))
        assertNotNull(cache.readBytes((second as AttachmentCacheStoreResult.Stored).attachment.cacheId))
    }

    @Test
    fun deletingUnlinkedCacheEntriesReturnsTheirServerIds() = runBlocking {
        val cache = LocalAttachmentCache(
            temporaryFolder.newFolder(),
            TestAttachmentCipher(),
            maxCacheBytes = 1024,
            Dispatchers.IO,
        )
        val stored = cache.storePending("pending.pdf", "application/pdf", byteArrayOf(1, 2, 3))
            as AttachmentCacheStoreResult.Stored
        cache.setAttachmentId(stored.attachment.cacheId, "attachment-2")

        val removed = cache.deleteUnlinked()

        assertTrue(removed.complete)
        assertEquals(listOf("attachment-2"), removed.attachmentIds)
        assertNull(cache.readBytes(stored.attachment.cacheId))
    }

    private class TestAttachmentCipher : AttachmentCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray = byteArrayOf(0x5A) + plaintext

        override fun decrypt(ciphertext: ByteArray): ByteArray {
            require(ciphertext.firstOrNull() == 0x5A.toByte()) { "invalid test ciphertext" }
            return ciphertext.copyOfRange(1, ciphertext.size)
        }

        override fun clearKey(): Boolean = true
    }
}
