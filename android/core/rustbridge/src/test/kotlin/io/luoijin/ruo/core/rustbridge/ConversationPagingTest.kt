package io.luoijin.ruo.core.rustbridge

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class ConversationPagingTest {
    private fun conversation(id: String, updatedAtUs: Long) = ConversationSummary(
        id = id,
        title = id,
        activeLanguage = "en",
        studyModeDefault = false,
        createdAtMs = 0L,
        updatedAtMs = 0L,
        updatedAtUs = updatedAtUs,
        deletedAtMs = null,
    )

    @Test
    fun pagesUntilAShortPageAndAdvancesTheKeysetCursor() = runBlocking {
        val calls = mutableListOf<Pair<Long?, String?>>()
        val pages = listOf(
            listOf(conversation("a", 300), conversation("b", 200)),
            listOf(conversation("c", 100)),
        )

        val result = pageThroughConversations(pageSize = 2) { beforeUpdatedAtUs, beforeId ->
            calls += beforeUpdatedAtUs to beforeId
            pages[calls.size - 1]
        }

        assertEquals(listOf("a", "b", "c"), result.map { it.id })
        assertEquals(
            listOf<Pair<Long?, String?>>(null to null, 200L to "b"),
            calls,
        )
    }

    @Test
    fun stopsOnAnEmptyPageWhenTotalIsAnExactPageMultiple() = runBlocking {
        var calls = 0

        val result = pageThroughConversations(pageSize = 2) { _, _ ->
            calls++
            if (calls == 1) listOf(conversation("a", 2), conversation("b", 1)) else emptyList()
        }

        assertEquals(listOf("a", "b"), result.map { it.id })
        assertEquals(2, calls)
    }
}
