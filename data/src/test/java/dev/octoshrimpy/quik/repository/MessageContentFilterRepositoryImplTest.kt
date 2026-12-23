package dev.octoshrimpy.quik.repository

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dev.octoshrimpy.quik.model.MessageContentFilter
import dev.octoshrimpy.quik.model.MessageContentFilterData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MessageContentFilterRepositoryImplTest {

    private val moshi: Moshi = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()

    @Test
    fun matchesFilter_plainKeywordCaseInsensitive_matchesWordInMultilineBody() {
        val body = "Security Alert:\nYour TSP.gov one-time verification code is 849201.\nDo not share."
        assertTrue(
            MessageContentFilterRepositoryImpl.matchesFilter(
                filterValue = "tsp",
                isRegex = false,
                caseSensitive = false,
                includeContacts = false,
                messageBody = body,
                isContact = false
            )
        )
        assertFalse(
            MessageContentFilterRepositoryImpl.matchesFilter(
                filterValue = "tsp",
                isRegex = false,
                caseSensitive = false,
                includeContacts = false,
                messageBody = "Add 2 tspns of sugar to the bowl",
                isContact = false
            )
        )
    }

    @Test
    fun matchesFilter_plainKeywordCaseSensitive_respectsCase() {
        assertTrue(
            MessageContentFilterRepositoryImpl.matchesFilter(
                filterValue = "TSP",
                isRegex = false,
                caseSensitive = true,
                includeContacts = false,
                messageBody = "Your TSP code is 111222",
                isContact = false
            )
        )
        assertFalse(
            MessageContentFilterRepositoryImpl.matchesFilter(
                filterValue = "TSP",
                isRegex = false,
                caseSensitive = true,
                includeContacts = false,
                messageBody = "Your tsp code is 111222",
                isContact = false
            )
        )
    }

    @Test
    fun matchesFilter_keywordWithLeadingOrTrailingPunctuation_matchesCleanly() {
        assertTrue(
            MessageContentFilterRepositoryImpl.matchesFilter(
                filterValue = "$100",
                isRegex = false,
                caseSensitive = false,
                includeContacts = false,
                messageBody = "Claim your $100 reward now!",
                isContact = false
            )
        )
        assertFalse(
            MessageContentFilterRepositoryImpl.matchesFilter(
                filterValue = "$100",
                isRegex = false,
                caseSensitive = false,
                includeContacts = false,
                messageBody = "Balance is $1000 today",
                isContact = false
            )
        )
    }

    @Test
    fun matchesFilter_regex_matchesSubstringAcrossMultipleLinesAndHandlesInlineCaseFlag() {
        val pattern = "(?i)\\bcar\\s+loan\\b"
        val spam = "Hi there!\nYou are pre-approved for a CAR LOAN with 0% down.\nReply STOP"
        assertTrue(
            MessageContentFilterRepositoryImpl.matchesFilter(
                filterValue = pattern,
                isRegex = true,
                caseSensitive = false,
                includeContacts = false,
                messageBody = spam,
                isContact = false
            )
        )
    }

    @Test
    fun matchesFilter_invalidRegex_returnsFalseWithoutCrashing() {
        assertFalse(
            MessageContentFilterRepositoryImpl.matchesFilter(
                filterValue = "[unclosed(regex",
                isRegex = true,
                caseSensitive = false,
                includeContacts = false,
                messageBody = "Any text message",
                isContact = false
            )
        )
    }

    @Test
    fun matchesFilter_contactExclusion_respectsIncludeContactsFlag() {
        assertFalse(
            MessageContentFilterRepositoryImpl.matchesFilter(
                filterValue = "tsp",
                isRegex = false,
                caseSensitive = false,
                includeContacts = false,
                messageBody = "Did you check your tsp account?",
                isContact = true
            )
        )
        assertTrue(
            MessageContentFilterRepositoryImpl.matchesFilter(
                filterValue = "tsp",
                isRegex = false,
                caseSensitive = false,
                includeContacts = true,
                messageBody = "Did you check your tsp account?",
                isContact = true
            )
        )
    }

    @Test
    fun normalizeGitHubRawUrl_convertsBlobWebUrlToRawContentUrl() {
        val blobUrl = "https://github.com/example/spam-rules/blob/main/filters.json"
        val githubRawRedirectUrl = "https://github.com/example/spam-rules/raw/refs/heads/main/filters.json"
        val expectedRaw = "https://raw.githubusercontent.com/example/spam-rules/refs/heads/main/filters.json"
        assertEquals(expectedRaw, MessageContentFilterRepositoryImpl.normalizeGitHubRawUrl(blobUrl))
        assertEquals(expectedRaw, MessageContentFilterRepositoryImpl.normalizeGitHubRawUrl(githubRawRedirectUrl))
        assertEquals(expectedRaw, MessageContentFilterRepositoryImpl.normalizeGitHubRawUrl(expectedRaw))
    }

    @Test
    fun parseAndSanitizeFilters_supportsWrapperAndArrayFormats_deduplicatesAndSkipsInvalid() {
        val wrappedJson = """
            {
              "version": 1,
              "filters": [
                { "value": "  car loan  ", "caseSensitive": false, "isRegex": false, "includeContacts": false },
                { "value": "car loan", "caseSensitive": false, "isRegex": false, "includeContacts": false },
                { "value": "(?i)\\bwarranty\\b", "caseSensitive": true, "isRegex": true, "includeContacts": false },
                { "value": "[invalid-regex", "caseSensitive": false, "isRegex": true, "includeContacts": false },
                { "value": "   ", "caseSensitive": false, "isRegex": false, "includeContacts": false }
              ]
            }
        """.trimIndent()

        val parsed = MessageContentFilterRepositoryImpl.parseFiltersJson(moshi, wrappedJson)
        assertEquals(5, parsed.size)

        val existing = listOf(
            MessageContentFilterData(value = "existing", caseSensitive = false, isRegex = false, includeContacts = false)
        )
        val (toAdd, result) = MessageContentFilterRepositoryImpl.sanitizeAndDeduplicate(parsed, existing)

        assertEquals(2, result.added)
        assertEquals(1, result.skippedDuplicates)
        assertEquals(2, result.skippedInvalid)
        assertEquals("car loan", toAdd[0].value)
        // Regex rules must force caseSensitive = false because regex controls its own flags
        assertFalse(toAdd[1].caseSensitive)
        assertTrue(toAdd[1].isRegex)

        val arrayJson = """[{"value":"tsp","isRegex":false}]"""
        val parsedArray = MessageContentFilterRepositoryImpl.parseFiltersJson(moshi, arrayJson)
        assertEquals(1, parsedArray.size)
        assertEquals("tsp", parsedArray[0].value)
    }

    @Test
    fun blockReasonHelpers_distinguishFilterReasonsFromSenderBlockReasons() {
        val keywordReason = MessageContentFilter.formatBlockReason(isRegex = false, value = "tsp")
        val regexReason = MessageContentFilter.formatBlockReason(isRegex = true, value = "(?i)loan")

        assertEquals("Keyword: tsp", keywordReason)
        assertEquals("Regex: (?i)loan", regexReason)
        assertTrue(MessageContentFilter.isContentFilterReason(keywordReason))
        assertTrue(MessageContentFilter.isContentFilterReason(regexReason))
        assertFalse(MessageContentFilter.isContentFilterReason("Blocked number"))
        assertFalse(MessageContentFilter.isContentFilterReason(null))

        assertEquals(
            MessageContentFilter.Companion.ParsedBlockReason(isRegex = false, ruleValue = "tsp"),
            MessageContentFilter.parseBlockReason(keywordReason)
        )
        assertEquals(
            MessageContentFilter.Companion.ParsedBlockReason(isRegex = true, ruleValue = "(?i)loan"),
            MessageContentFilter.parseBlockReason(regexReason)
        )
        assertEquals(null, MessageContentFilter.parseBlockReason("Blocked number"))
        assertEquals(null, MessageContentFilter.parseBlockReason(null))
    }

    @Test
    fun findMatchedText_extractsExactPhraseForMultiBranchRegexAndKeywords() {
        val politicalRegexReason = MessageContentFilter.parseBlockReason(
            MessageContentFilter.formatBlockReason(
                isRegex = true,
                value = "(?is)(paid for by|vote (yes|no) on|prop \\d+|chip in \\$\\d+|upcoming election)"
            )
        )!!
        assertEquals(
            "Paid for by",
            MessageContentFilter.findMatchedText(
                politicalRegexReason,
                listOf("Paid for by WinRed. Chip in $25 before the FEC deadline! STOP=END")
            )
        )

        val keywordReason = MessageContentFilter.parseBlockReason(
            MessageContentFilter.formatBlockReason(isRegex = false, value = "tsp")
        )!!
        // Preserves original message casing ("TSP") and scans bodies in provided (newest-first) order
        assertEquals(
            "TSP",
            MessageContentFilter.findMatchedText(
                keywordReason,
                listOf(
                    "Security Alert:\nYour TSP.gov one-time verification code is 849201.",
                    "Older message with tsp in lowercase"
                )
            )
        )

        val punctuationKeyword = MessageContentFilter.parseBlockReason(
            MessageContentFilter.formatBlockReason(isRegex = false, value = "$100")
        )!!
        assertEquals(
            "$100",
            MessageContentFilter.findMatchedText(
                punctuationKeyword,
                listOf("Balance is $1000 today", "Claim your $100 reward now!")
            )
        )

        // Multiline regex matches collapse internal newlines cleanly
        val multilineLoanReason = MessageContentFilter.parseBlockReason(
            MessageContentFilter.formatBlockReason(
                isRegex = true,
                value = "(?is)\\bpre-?approved\\b.{0,30}\\bauto\\s+loan"
            )
        )!!
        assertEquals(
            "pre-approved for a low-rate auto loan",
            MessageContentFilter.findMatchedText(
                multilineLoanReason,
                listOf("Congrats!\nYou are pre-approved\nfor a low-rate auto loan today.")
            )
        )

        // Unicode surrogate pairs (mathematical bold characters) never split mid-surrogate on truncation
        val unicodeBoldReason = MessageContentFilter.parseBlockReason(
            MessageContentFilter.formatBlockReason(isRegex = true, value = "[\\x{1D400}-\\x{1D7FF}]+")
        )!!
        val truncatedUnicode = MessageContentFilter.findMatchedText(
            unicodeBoldReason,
            listOf("𝐅𝐫𝐞𝐞"),
            maxLength = 3 // index 2..3 splits a UTF-16 surrogate pair unless handled safely
        )
        assertEquals("𝐅…", truncatedUnicode)
    }

    @Test
    fun defaultSpamFiltersJson_parsesCleanlyAndMatchesKnownSpamWithoutCatchingNormalOtps() {
        val file = sequenceOf(
            File("../filters/default-spam-filters.json"),
            File("filters/default-spam-filters.json")
        ).first { it.exists() }

        val parsed = MessageContentFilterRepositoryImpl.parseFiltersJson(moshi, file.readText())
        val (clean, result) = MessageContentFilterRepositoryImpl.sanitizeAndDeduplicate(parsed, emptyList())

        assertTrue(clean.isNotEmpty())
        assertEquals(parsed.size, result.added)
        assertEquals(0, result.skippedDuplicates)
        assertEquals(0, result.skippedInvalid)

        fun isMatchedByStarterPack(body: String, isContact: Boolean = false): Boolean = clean.any {
            MessageContentFilterRepositoryImpl.matchesFilter(
                filterValue = it.value,
                isRegex = it.isRegex,
                caseSensitive = it.caseSensitive,
                includeContacts = it.includeContacts,
                messageBody = body,
                isContact = isContact
            )
        }

        assertTrue(isMatchedByStarterPack("Congrats! You are pre-approved for an auto loan at low rates."))
        assertTrue(isMatchedByStarterPack("FINAL NOTICE: Your vehicle's extended auto warranty is expiring."))
        assertTrue(isMatchedByStarterPack("E-ZPass Reminder: Unpaid toll invoice. Avoid late fees now."))
        assertTrue(isMatchedByStarterPack("USPS: Your package cannot be delivered due to an incomplete address."))
        assertTrue(isMatchedByStarterPack("Paid for by WinRed. Chip in $25 before the FEC deadline! STOP=END"))
        assertTrue(isMatchedByStarterPack("𝐅𝐫𝐞𝐞 𝐫𝐞𝐰𝐚𝐫𝐝")) // U+1D400..U+1D7FF mathematical bold spam
        assertTrue(isMatchedByStarterPack("Hey, are we still on for dinner at 7pm?", isContact = false))
        assertFalse(isMatchedByStarterPack("Hey, are we still on for dinner at 7pm?", isContact = true))

        // Legitimate OTPs and everyday messages must NOT match the starter pack
        assertFalse(isMatchedByStarterPack("Your TSP.gov one-time verification code is 492018. Do not share."))
        assertFalse(isMatchedByStarterPack("USPS: Your package 940011189922 was delivered to your front porch."))
        assertFalse(isMatchedByStarterPack("Your appointment with Dr. Smith is confirmed for Tuesday at 2:30 PM."))
    }

    @Test
    fun sanitizeAndDeduplicate_repeatedDefaultImportAndIncludeContactsEditsKeepSingleCopy() {
        val file = sequenceOf(
            File("../filters/default-spam-filters.json"),
            File("filters/default-spam-filters.json")
        ).first { it.exists() }

        val parsed = MessageContentFilterRepositoryImpl.parseFiltersJson(moshi, file.readText())

        // First import adds all default rules
        val (firstBatch, firstResult) = MessageContentFilterRepositoryImpl.sanitizeAndDeduplicate(parsed, emptyList())
        assertEquals(parsed.size, firstResult.added)
        assertEquals(0, firstResult.skippedDuplicates)

        // Simulate user editing includeContacts on the first imported rule, then importing again
        val existingAfterEdit = firstBatch.mapIndexed { index, item ->
            if (index == 0) item.copy(includeContacts = true) else item
        }
        val (secondBatch, secondResult) = MessageContentFilterRepositoryImpl.sanitizeAndDeduplicate(parsed, existingAfterEdit)
        assertTrue(secondBatch.isEmpty())
        assertEquals(0, secondResult.added)
        assertEquals(parsed.size, secondResult.skippedDuplicates)
        assertEquals(0, secondResult.skippedInvalid)

        // Case-insensitive keyword dedup ignores casing and surrounding whitespace,
        // while case-sensitive keywords preserve case distinctions
        val existingKeywords = listOf(
            MessageContentFilterData(value = "  TSP  ", caseSensitive = false, isRegex = false, includeContacts = true),
            MessageContentFilterData(value = "VIP", caseSensitive = true, isRegex = false, includeContacts = false)
        )
        val incomingKeywords = listOf(
            MessageContentFilterData(value = "tsp", caseSensitive = false, isRegex = false, includeContacts = false),
            MessageContentFilterData(value = "vip", caseSensitive = true, isRegex = false, includeContacts = false),
            MessageContentFilterData(value = "VIP", caseSensitive = true, isRegex = false, includeContacts = true)
        )
        val (addedKeywords, keywordResult) = MessageContentFilterRepositoryImpl.sanitizeAndDeduplicate(
            incomingKeywords,
            existingKeywords
        )
        assertEquals(1, keywordResult.added)
        assertEquals(2, keywordResult.skippedDuplicates)
        assertEquals("vip", addedKeywords[0].value)
        assertTrue(addedKeywords[0].caseSensitive)

        assertEquals(
            MessageContentFilterRepositoryImpl.DEFAULT_SPAM_FILTERS_URL,
            MessageContentFilterRepositoryImpl.normalizeGitHubRawUrl(
                "https://github.com/shaslip/quik-sms/blob/master/filters/default-spam-filters.json"
            )
        )
    }
}
