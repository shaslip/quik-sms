/*
 * Copyright (C) 2017 Moez Bhatti <moez.bhatti@gmail.com>
 *
 * This file is part of QKSMS.
 *
 * QKSMS is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * QKSMS is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with QKSMS.  If not, see <http://www.gnu.org/licenses/>.
 */
package dev.octoshrimpy.quik.repository

import android.content.Context
import android.net.Uri
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import dev.octoshrimpy.quik.model.MessageContentFilter
import dev.octoshrimpy.quik.model.MessageContentFilterData
import dev.octoshrimpy.quik.model.MessageContentFilterExportPayload
import dev.octoshrimpy.quik.model.MessageContentFilterImportResult
import io.realm.Realm
import io.realm.RealmResults
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.regex.PatternSyntaxException
import javax.inject.Inject

class MessageContentFilterRepositoryImpl @Inject constructor(
    private val context: Context,
    private val moshi: Moshi
) : MessageContentFilterRepository {

    companion object {
        private fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_'

        fun matchesFilter(
            filterValue: String,
            isRegex: Boolean,
            caseSensitive: Boolean,
            includeContacts: Boolean,
            messageBody: String,
            isContact: Boolean
        ): Boolean {
            if (isContact && !includeContacts) return false
            if (filterValue.isEmpty()) return false

            return if (isRegex) {
                try {
                    Regex(filterValue).containsMatchIn(messageBody)
                } catch (e: PatternSyntaxException) {
                    Timber.w(e, "Invalid regex in MessageContentFilter: $filterValue")
                    false
                }
            } else {
                val target = if (caseSensitive) filterValue else filterValue.lowercase()
                val body = if (caseSensitive) messageBody else messageBody.lowercase()
                if (target.isEmpty()) return false
                val prefix = if (isWordChar(target.first())) "\\b" else ""
                val suffix = if (isWordChar(target.last())) "\\b" else ""
                Regex(prefix + Regex.escape(target) + suffix).containsMatchIn(body)
            }
        }

        fun normalizeGitHubRawUrl(url: String): String {
            val trimmed = url.trim()
            val blobOrRawRegex = Regex("^https?://github\\.com/([^/]+)/([^/]+)/(blob|raw)/([^?#]+).*$")
            val match = blobOrRawRegex.matchEntire(trimmed)
            return if (match != null) {
                val (owner, repo, _, refAndPath) = match.destructured
                val normalizedRefAndPath = if (refAndPath.startsWith("refs/")) {
                    refAndPath
                } else {
                    "refs/heads/$refAndPath"
                }
                "https://raw.githubusercontent.com/$owner/$repo/$normalizedRefAndPath"
            } else {
                trimmed
            }
        }

        fun parseFiltersJson(moshi: Moshi, rawJson: String): List<MessageContentFilterData> {
            val trimmed = rawJson.trimStart('\uFEFF').trim()
            if (trimmed.isEmpty()) throw IllegalArgumentException("Filter file is empty")

            return if (trimmed.startsWith("[")) {
                val listType = Types.newParameterizedType(List::class.java, MessageContentFilterData::class.java)
                moshi.adapter<List<MessageContentFilterData>>(listType).fromJson(trimmed)
            } else {
                moshi.adapter(MessageContentFilterExportPayload::class.java).fromJson(trimmed)?.filters
            } ?: throw IllegalArgumentException("Could not parse filters JSON")
        }

        fun sanitizeAndDeduplicate(
            incoming: List<MessageContentFilterData>,
            existing: List<MessageContentFilterData>
        ): Pair<List<MessageContentFilterData>, MessageContentFilterImportResult> {
            data class FilterKey(
                val value: String,
                val caseSensitive: Boolean,
                val isRegex: Boolean,
                val includeContacts: Boolean
            )

            val seen = existing.map {
                FilterKey(it.value, it.caseSensitive && !it.isRegex, it.isRegex, it.includeContacts)
            }.toMutableSet()

            val toAdd = mutableListOf<MessageContentFilterData>()
            var duplicates = 0
            var invalid = 0

            for (item in incoming) {
                val value = if (item.isRegex) item.value else item.value.trim()
                if (value.isBlank()) {
                    invalid++
                    continue
                }
                if (item.isRegex) {
                    val validRegex = try {
                        Regex(value)
                        true
                    } catch (_: PatternSyntaxException) {
                        false
                    }
                    if (!validRegex) {
                        invalid++
                        continue
                    }
                }
                val effectiveCase = item.caseSensitive && !item.isRegex
                val key = FilterKey(value, effectiveCase, item.isRegex, item.includeContacts)
                if (!seen.add(key)) {
                    duplicates++
                } else {
                    toAdd += MessageContentFilterData(
                        value = value,
                        caseSensitive = effectiveCase,
                        isRegex = item.isRegex,
                        includeContacts = item.includeContacts
                    )
                }
            }

            return Pair(
                toAdd,
                MessageContentFilterImportResult(
                    added = toAdd.size,
                    skippedDuplicates = duplicates,
                    skippedInvalid = invalid
                )
            )
        }
    }

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }
    override fun createFilter(data: MessageContentFilterData) {
        Realm.getDefaultInstance().use { realm ->
            realm.refresh()
            val maxId = realm.where(MessageContentFilter::class.java)
                .max("id")?.toLong() ?: -1

            realm.executeTransaction {
                realm.insert(MessageContentFilter(maxId + 1, data.value, data.caseSensitive, data.isRegex, data.includeContacts))
            }
        }
    }

    override fun getMessageContentFilters(): RealmResults<MessageContentFilter> {
        return Realm.getDefaultInstance()
            .where(MessageContentFilter::class.java)
            .findAllAsync()
    }

    override fun getMessageContentFilter(id: Long): MessageContentFilter? {
        return Realm.getDefaultInstance()
            .where(MessageContentFilter::class.java)
            .equalTo("id", id)
            .findFirst()
    }

    override fun findMatchingFilter(
        messageBody: String,
        address: String,
        contactsRepo: ContactRepository
    ): MessageContentFilter? {
        val isContact = contactsRepo.isContact(address)

        return Realm.getDefaultInstance().use { realm ->
            realm.refresh()
            realm.where(MessageContentFilter::class.java)
                .findAll()
                .firstOrNull { filter ->
                    matchesFilter(
                        filterValue = filter.value,
                        isRegex = filter.isRegex,
                        caseSensitive = filter.caseSensitive,
                        includeContacts = filter.includeContacts,
                        messageBody = messageBody,
                        isContact = isContact
                    )
                }
                ?.let(realm::copyFromRealm)
        }
    }

    override fun isBlocked(messageBody: String, address: String, contactsRepo: ContactRepository): Boolean {
        return findMatchingFilter(messageBody, address, contactsRepo) != null
    }

    override fun removeFilter(id: Long) {
        Realm.getDefaultInstance().use { realm ->
            realm.executeTransaction {
                realm.where(MessageContentFilter::class.java)
                    .equalTo("id", id)
                    .findAll()
                    .deleteAllFromRealm()
            }
        }
    }

    override fun exportFiltersToUri(uri: Uri): Int {
        val filters = Realm.getDefaultInstance().use { realm ->
            realm.refresh()
            realm.where(MessageContentFilter::class.java)
                .sort("id")
                .findAll()
                .map {
                    MessageContentFilterData(
                        value = it.value,
                        caseSensitive = it.caseSensitive && !it.isRegex,
                        isRegex = it.isRegex,
                        includeContacts = it.includeContacts
                    )
                }
        }

        val payload = MessageContentFilterExportPayload(version = 1, filters = filters)
        val json = moshi.adapter(MessageContentFilterExportPayload::class.java)
            .indent("  ")
            .toJson(payload)

        val stream = context.contentResolver.openOutputStream(uri, "wt")
            ?: context.contentResolver.openOutputStream(uri)
            ?: throw IOException("Unable to open output stream for export")

        stream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
        return filters.size
    }

    override fun importFiltersFromUri(uri: Uri): MessageContentFilterImportResult {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to open selected file")
        val rawJson = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        return importFiltersFromJsonString(rawJson)
    }

    override fun importFiltersFromUrl(url: String): MessageContentFilterImportResult {
        val normalizedUrl = normalizeGitHubRawUrl(url)
        if (!normalizedUrl.startsWith("https://") && !normalizedUrl.startsWith("http://")) {
            throw IllegalArgumentException("URL must start with https://")
        }

        val request = Request.Builder()
            .url(normalizedUrl)
            .header("Accept", "application/json")
            .build()

        val rawJson = httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}: ${response.message}")
            }
            response.body?.string() ?: throw IOException("Empty response from server")
        }

        return importFiltersFromJsonString(rawJson)
    }

    private fun importFiltersFromJsonString(rawJson: String): MessageContentFilterImportResult {
        val parsed = parseFiltersJson(moshi, rawJson)

        return Realm.getDefaultInstance().use { realm ->
            realm.refresh()
            val existing = realm.where(MessageContentFilter::class.java)
                .findAll()
                .map {
                    MessageContentFilterData(
                        value = it.value,
                        caseSensitive = it.caseSensitive,
                        isRegex = it.isRegex,
                        includeContacts = it.includeContacts
                    )
                }

            val (toInsert, result) = sanitizeAndDeduplicate(parsed, existing)
            if (toInsert.isNotEmpty()) {
                val maxId = realm.where(MessageContentFilter::class.java)
                    .max("id")?.toLong() ?: -1L
                realm.executeTransaction {
                    toInsert.forEachIndexed { index, data ->
                        realm.insert(
                            MessageContentFilter(
                                id = maxId + 1 + index,
                                value = data.value,
                                caseSensitive = data.caseSensitive,
                                isRegex = data.isRegex,
                                includeContacts = data.includeContacts
                            )
                        )
                    }
                }
            }
            result
        }
    }

}
