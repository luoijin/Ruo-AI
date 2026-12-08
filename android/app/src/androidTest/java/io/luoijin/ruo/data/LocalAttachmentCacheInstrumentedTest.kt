package io.luoijin.ruo.data

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class LocalAttachmentCacheInstrumentedTest {
    @Test
    fun encryptsAttachmentAndManifestWithAndroidKeystoreKey() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val cacheDirectory = File(context.cacheDir, "attachment-cache-test-${UUID.randomUUID()}")
        val cipher = AndroidKeystoreAttachmentCipher("ruo_attachment_cache_test_${UUID.randomUUID()}")
        val cache = LocalAttachmentCache(cacheDirectory, cipher, LocalAttachmentCache.MAX_CACHE_BYTES)
        assertTrue(cache.clearAll())

        try {
            val plaintext = "private attachment bytes".toByteArray()
            val stored = cache.storePending("private-name.txt", "text/plain", plaintext)
            assertTrue(stored is AttachmentCacheStoreResult.Stored)
            val attachment = (stored as AttachmentCacheStoreResult.Stored).attachment
            val ciphertext = File(cacheDirectory, "${attachment.cacheId}.bin").readBytes()
            val manifestCiphertext = File(cacheDirectory, "manifest.enc").readBytes()

            assertFalse(ciphertext.toString(Charsets.UTF_8).contains("private attachment bytes"))
            assertFalse(manifestCiphertext.toString(Charsets.UTF_8).contains("private-name.txt"))
            assertArrayEquals(plaintext, cache.readBytes(attachment.cacheId))
        } finally {
            assertTrue(cache.clearAll())
        }
    }
}
