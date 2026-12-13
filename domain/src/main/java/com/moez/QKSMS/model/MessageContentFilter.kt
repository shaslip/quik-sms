package dev.octoshrimpy.quik.model

import io.realm.RealmObject
import io.realm.annotations.PrimaryKey

open class MessageContentFilter(
        @PrimaryKey var id: Long = 0,

        var value: String = "",
        var caseSensitive: Boolean = false,
        var isRegex: Boolean = false,
        var includeContacts: Boolean = false
) : RealmObject() {
    companion object {
        const val REASON_PREFIX_KEYWORD = "Keyword: "
        const val REASON_PREFIX_REGEX = "Regex: "
        private const val DEFAULT_MAX_MATCHED_LENGTH = 80

        data class ParsedBlockReason(
            val isRegex: Boolean,
            val ruleValue: String
        )

        private fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_'

        fun formatBlockReason(isRegex: Boolean, value: String): String {
            return if (isRegex) "$REASON_PREFIX_REGEX$value" else "$REASON_PREFIX_KEYWORD$value"
        }

        fun isContentFilterReason(reason: String?): Boolean {
            return reason?.startsWith(REASON_PREFIX_KEYWORD) == true ||
                    reason?.startsWith(REASON_PREFIX_REGEX) == true
        }

        fun parseBlockReason(reason: String?): ParsedBlockReason? {
            if (reason == null) return null
            return when {
                reason.startsWith(REASON_PREFIX_REGEX) -> {
                    val value = reason.removePrefix(REASON_PREFIX_REGEX)
                    if (value.isNotEmpty()) ParsedBlockReason(isRegex = true, ruleValue = value) else null
                }
                reason.startsWith(REASON_PREFIX_KEYWORD) -> {
                    val value = reason.removePrefix(REASON_PREFIX_KEYWORD)
                    if (value.isNotEmpty()) ParsedBlockReason(isRegex = false, ruleValue = value) else null
                }
                else -> null
            }
        }

        fun extractMatchedText(
            isRegex: Boolean,
            filterValue: String,
            caseSensitive: Boolean = false,
            messageBody: String,
            maxLength: Int = DEFAULT_MAX_MATCHED_LENGTH
        ): String? {
            if (filterValue.isEmpty() || messageBody.isEmpty()) return null

            val rawMatch = if (isRegex) {
                try {
                    Regex(filterValue).find(messageBody)?.value
                } catch (_: java.util.regex.PatternSyntaxException) {
                    null
                }
            } else {
                val prefix = if (isWordChar(filterValue.first())) "\\b" else ""
                val suffix = if (isWordChar(filterValue.last())) "\\b" else ""
                val options = if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
                val directMatch = Regex(prefix + Regex.escape(filterValue) + suffix, options)
                    .find(messageBody)
                    ?.value

                if (directMatch != null || caseSensitive) {
                    directMatch
                } else {
                    val target = filterValue.lowercase()
                    val loweredBody = messageBody.lowercase()
                    val tPrefix = if (isWordChar(target.first())) "\\b" else ""
                    val tSuffix = if (isWordChar(target.last())) "\\b" else ""
                    val fallback = Regex(tPrefix + Regex.escape(target) + tSuffix).find(loweredBody)
                    when {
                        fallback == null -> null
                        loweredBody.length == messageBody.length -> messageBody.substring(fallback.range)
                        else -> fallback.value
                    }
                }
            } ?: return null

            val normalized = rawMatch.replace(Regex("\\s+"), " ").trim()
            if (normalized.isEmpty()) return null

            return truncateCodePointSafe(normalized, maxLength)
        }

        fun findMatchedText(
            parsedReason: ParsedBlockReason,
            messageBodies: Iterable<String>,
            maxLength: Int = DEFAULT_MAX_MATCHED_LENGTH
        ): String? {
            for (body in messageBodies) {
                if (body.isEmpty()) continue
                val matched = if (parsedReason.isRegex) {
                    extractMatchedText(
                        isRegex = true,
                        filterValue = parsedReason.ruleValue,
                        messageBody = body,
                        maxLength = maxLength
                    )
                } else {
                    extractMatchedText(
                        isRegex = false,
                        filterValue = parsedReason.ruleValue,
                        caseSensitive = true,
                        messageBody = body,
                        maxLength = maxLength
                    ) ?: extractMatchedText(
                        isRegex = false,
                        filterValue = parsedReason.ruleValue,
                        caseSensitive = false,
                        messageBody = body,
                        maxLength = maxLength
                    )
                }
                if (matched != null) return matched
            }
            return null
        }

        private fun truncateCodePointSafe(text: String, maxLength: Int): String {
            if (maxLength <= 0 || text.length <= maxLength) return text
            var end = maxLength
            if (Character.isHighSurrogate(text[end - 1])) {
                end--
            }
            return if (end <= 0) text else text.substring(0, end).trimEnd() + "…"
        }
    }

    fun toBlockReason(): String = formatBlockReason(isRegex, value)
}

data class MessageContentFilterData(
        var value: String = "",
        var caseSensitive: Boolean = false,
        var isRegex: Boolean = false,
        var includeContacts: Boolean = false
)

data class MessageContentFilterExportPayload(
        val version: Int = 1,
        val filters: List<MessageContentFilterData> = emptyList()
)

data class MessageContentFilterImportResult(
        val added: Int = 0,
        val skippedDuplicates: Int = 0,
        val skippedInvalid: Int = 0
)
