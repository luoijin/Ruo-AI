package io.luoijin.ruo.core.rustbridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeCoreErrorMappingTest {
    @Test
    fun unknownThrowableFallsBackToRetryableInternal() {
        val mapped = IllegalStateException("unexpected").toSafeCoreError()

        assertEquals(CoreFailureCode.INTERNAL, mapped.code)
        assertTrue(mapped.retryable)
        assertNull(mapped.retryAfterSec)
    }
}
