package io.luoijin.ruo.core.rustbridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SafeCoreErrorMappingTest {
    @Test
    fun unknownThrowableFallsBackToNonRetryableInternal() {
        val mapped = IllegalStateException("unexpected").toSafeCoreError()

        assertEquals(CoreFailureCode.INTERNAL, mapped.code)
        assertFalse(mapped.retryable)
        assertNull(mapped.retryAfterSec)
    }
}
