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

        fun formatBlockReason(isRegex: Boolean, value: String): String {
            return if (isRegex) "$REASON_PREFIX_REGEX$value" else "$REASON_PREFIX_KEYWORD$value"
        }

        fun isContentFilterReason(reason: String?): Boolean {
            return reason?.startsWith(REASON_PREFIX_KEYWORD) == true ||
                    reason?.startsWith(REASON_PREFIX_REGEX) == true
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
