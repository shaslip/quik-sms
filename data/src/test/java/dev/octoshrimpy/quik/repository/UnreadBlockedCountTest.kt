package dev.octoshrimpy.quik.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class UnreadBlockedCountTest {

    @Test
    fun computeUnreadBlockedMessageCount_countsUnreadRegexBlockedMessagesAndIgnoresNormalThreads() {
        val blockedStates = mapOf(
            10L to true,
            20L to true,
            30L to false
        )
        val unreadMessages = listOf(
            10L to false,
            20L to false,
            20L to false,
            99L to false // unread message in normal inbox thread
        )

        assertEquals(
            3,
            ConversationRepositoryImpl.computeUnreadBlockedMessageCount(
                blockedConversationUnreadStates = blockedStates,
                unreadMessages = unreadMessages
            )
        )
    }

    @Test
    fun computeUnreadBlockedMessageCount_includesUnreadBlockedConversationEvenIfOnlyReactionIsUnread() {
        val blockedStates = mapOf(42L to true)
        val unreadMessages = listOf(42L to true)

        assertEquals(
            1,
            ConversationRepositoryImpl.computeUnreadBlockedMessageCount(
                blockedConversationUnreadStates = blockedStates,
                unreadMessages = unreadMessages
            )
        )
    }

    @Test
    fun computeUnreadBlockedMessageCount_returnsZeroWhenAllBlockedConversationsAreReadOrNoneBlocked() {
        assertEquals(
            0,
            ConversationRepositoryImpl.computeUnreadBlockedMessageCount(
                blockedConversationUnreadStates = mapOf(10L to false, 20L to false),
                unreadMessages = listOf(99L to false)
            )
        )
        assertEquals(
            0,
            ConversationRepositoryImpl.computeUnreadBlockedMessageCount(
                blockedConversationUnreadStates = emptyMap(),
                unreadMessages = listOf(10L to false)
            )
        )
    }
}
