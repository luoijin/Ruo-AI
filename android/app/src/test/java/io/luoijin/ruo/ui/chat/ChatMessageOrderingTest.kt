package io.luoijin.ruo.ui.chat

import io.luoijin.ruo.core.rustbridge.LocalMessageStatus
import io.luoijin.ruo.core.rustbridge.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatMessageOrderingTest {
    @Test
    fun historyKeepsEachPromptBeforeItsReplyWhenTimestampsMatch() {
        val newestFirst = listOf(
            message("new-user", "new-turn", MessageRole.USER, 200),
            message("new-assistant", "new-turn", MessageRole.ASSISTANT, 200),
            message("old-user", "old-turn", MessageRole.USER, 100),
            message("old-assistant", "old-turn", MessageRole.ASSISTANT, 100),
        )

        val ordered = orderLoadedConversationMessages(newestFirst)

        assertEquals(
            listOf("old-user", "old-assistant", "new-user", "new-assistant"),
            ordered.map { it.stableKey },
        )
    }

    private fun message(
        stableKey: String,
        clientMsgId: String,
        role: MessageRole,
        createdAtUs: Long,
    ) = ChatMessageUi(
        stableKey = stableKey,
        clientMsgId = clientMsgId,
        role = role,
        contentMd = stableKey,
        status = LocalMessageStatus.SENT,
        createdAtUs = createdAtUs,
    )
}
