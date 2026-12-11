package dev.octoshrimpy.quik.repository

import dev.octoshrimpy.quik.repository.MessageRepositoryImpl.Companion.SmsDedupCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageDeduplicationTest {

    @Test
    fun findDuplicateSmsIds_removesRestoredIncomingAndOutgoingDuplicates_keepsFirstOriginal() {
        val candidates = listOf(
            // Original incoming SMS (lower contentId -> appears first)
            SmsDedupCandidate(
                id = 10L,
                threadId = 1L,
                address = "+15551234567",
                boxId = 1,
                body = "Hey there!",
                date = 1_710_000_000_100L,
                dateSent = 1_710_000_000_000L
            ),
            // Restored duplicate incoming SMS (even with 5ms Realm vs Telephony date offset)
            SmsDedupCandidate(
                id = 210L,
                threadId = 1L,
                address = "+15551234567",
                boxId = 1,
                body = "Hey there!",
                date = 1_710_000_000_105L,
                dateSent = 1_710_000_000_000L
            ),
            // Original outgoing sent SMS (dateSent == 0, exact date)
            SmsDedupCandidate(
                id = 11L,
                threadId = 1L,
                address = "+15551234567",
                boxId = 2,
                body = "Ok",
                date = 1_710_000_060_000L,
                dateSent = 0L
            ),
            // Restored duplicate outgoing sent SMS
            SmsDedupCandidate(
                id = 211L,
                threadId = 1L,
                address = "+15551234567",
                boxId = 2,
                body = "Ok",
                date = 1_710_000_060_000L,
                dateSent = 0L
            )
        )

        val (duplicateIds, affectedThreads) = MessageRepositoryImpl.findDuplicateSmsIds(candidates)

        assertEquals(listOf(210L, 211L), duplicateIds)
        assertEquals(setOf(1L), affectedThreads)
    }

    @Test
    fun findDuplicateSmsIds_preservesIdenticalShortRepliesSentOnDifferentDays() {
        val dayOne = 1_710_000_000_000L
        val dayTwo = dayOne + 86_400_000L

        val candidates = listOf(
            SmsDedupCandidate(
                id = 1L,
                threadId = 5L,
                address = "+15559876543",
                boxId = 2,
                body = "Ok",
                date = dayOne,
                dateSent = 0L
            ),
            SmsDedupCandidate(
                id = 2L,
                threadId = 5L,
                address = "+15559876543",
                boxId = 2,
                body = "Ok",
                date = dayTwo,
                dateSent = 0L
            )
        )

        val (duplicateIds, affectedThreads) = MessageRepositoryImpl.findDuplicateSmsIds(candidates)

        assertTrue(duplicateIds.isEmpty())
        assertTrue(affectedThreads.isEmpty())
    }

    @Test
    fun areTimestampsDuplicate_handlesDeliveredSmsMillisecondDriftWithoutCollidingMinutesApart() {
        assertTrue(
            MessageRepositoryImpl.areTimestampsDuplicate(
                dateA = 1_710_000_000_000L,
                dateSentA = 1_710_000_002_001L,
                dateB = 1_710_000_000_000L,
                dateSentB = 1_710_000_002_005L
            )
        )
        assertFalse(
            MessageRepositoryImpl.areTimestampsDuplicate(
                dateA = 1_710_000_000_000L,
                dateSentA = 0L,
                dateB = 1_710_000_060_000L,
                dateSentB = 0L
            )
        )
    }
}
