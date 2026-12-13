package dev.octoshrimpy.quik.repository

import dev.octoshrimpy.quik.migration.QkRealmMigration
import dev.octoshrimpy.quik.model.Conversation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class ConversationTrashTest {

    @Test
    fun trashRetentionDefault_isThirtyDaysAndSchemaVersionIs16() {
        assertEquals(30, Conversation.TRASH_RETENTION_DAYS)
        assertEquals(16L, QkRealmMigration.SCHEMA_VERSION)
    }

    @Test
    fun isConversationTrashExpired_respectsThirtyDayBoundary() {
        val now = 1_750_000_000_000L
        val thirtyDaysMs = TimeUnit.DAYS.toMillis(30)

        // Trashed 5 minutes ago -> keep in Trash
        assertFalse(
            ConversationRepositoryImpl.isConversationTrashExpired(
                trashed = true,
                trashedAt = now - TimeUnit.MINUTES.toMillis(5),
                nowMillis = now
            )
        )

        // Trashed 29 days, 23 hours, 59 minutes ago -> keep in Trash
        assertFalse(
            ConversationRepositoryImpl.isConversationTrashExpired(
                trashed = true,
                trashedAt = now - thirtyDaysMs + TimeUnit.MINUTES.toMillis(1),
                nowMillis = now
            )
        )

        // Trashed exactly 30 days ago -> expired
        assertTrue(
            ConversationRepositoryImpl.isConversationTrashExpired(
                trashed = true,
                trashedAt = now - thirtyDaysMs,
                nowMillis = now
            )
        )

        // Trashed 45 days ago -> expired
        assertTrue(
            ConversationRepositoryImpl.isConversationTrashExpired(
                trashed = true,
                trashedAt = now - TimeUnit.DAYS.toMillis(45),
                nowMillis = now
            )
        )
    }

    @Test
    fun isConversationTrashExpired_ignoresUntrashedOrUnsetTimestamps() {
        val now = 1_750_000_000_000L
        val oldTimestamp = now - TimeUnit.DAYS.toMillis(60)

        assertFalse(
            ConversationRepositoryImpl.isConversationTrashExpired(
                trashed = false,
                trashedAt = oldTimestamp,
                nowMillis = now
            )
        )

        assertFalse(
            ConversationRepositoryImpl.isConversationTrashExpired(
                trashed = true,
                trashedAt = 0L,
                nowMillis = now
            )
        )

        assertFalse(
            ConversationRepositoryImpl.isConversationTrashExpired(
                trashed = true,
                trashedAt = oldTimestamp,
                nowMillis = now,
                maxAgeDays = 0
            )
        )
    }
}
