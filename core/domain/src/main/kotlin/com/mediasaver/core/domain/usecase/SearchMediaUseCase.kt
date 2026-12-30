package com.mediasaver.core.domain.usecase

import com.mediasaver.core.domain.search.MediaSearcher
import com.mediasaver.core.model.SearchFilter
import com.mediasaver.core.model.SearchPage
import com.mediasaver.core.model.SearchResultItem
import com.mediasaver.core.model.error.AppError
import javax.inject.Inject

/**
 * Pure domain use case that sanitizes keyword search queries and delegates lookup to [MediaSearcher].
 */
class SearchMediaUseCase @Inject constructor(
    private val mediaSearcher: MediaSearcher
) {
    suspend operator fun invoke(
        rawQuery: String,
        limit: Int = DEFAULT_LIMIT
    ): Result<List<SearchResultItem>> {
        val sanitized = sanitizeQuery(rawQuery)
        if (sanitized.isBlank()) {
            return Result.failure(
                AppError.InvalidUrl(
                    url = rawQuery,
                    userMessage = "Please enter a search query or media link."
                )
            )
        }
        val clampedLimit = limit.coerceIn(1, MAX_LIMIT)
        return mediaSearcher.search(sanitized, clampedLimit)
    }

    suspend fun searchPage(
        rawQuery: String,
        filter: SearchFilter = SearchFilter.ALL,
        pageToken: String? = null,
        limit: Int = DEFAULT_LIMIT
    ): Result<SearchPage> {
        val sanitized = sanitizeQuery(rawQuery)
        if (sanitized.isBlank()) {
            return Result.failure(
                AppError.InvalidUrl(
                    url = rawQuery,
                    userMessage = "Please enter a search query or media link."
                )
            )
        }
        val clampedLimit = limit.coerceIn(1, MAX_LIMIT)
        return mediaSearcher.searchPage(sanitized, filter, pageToken, clampedLimit)
    }

    companion object {
        const val MAX_QUERY_LENGTH = 200
        const val DEFAULT_LIMIT = 20
        const val MAX_LIMIT = 30

        fun sanitizeQuery(raw: String): String {
            val cleaned = raw
                .map { ch -> if (ch.isISOControl()) ' ' else ch }
                .joinToString("")
                .replace(WHITESPACE_REGEX, " ")
                .trim()
            return if (cleaned.length > MAX_QUERY_LENGTH) {
                cleaned.take(MAX_QUERY_LENGTH).trimEnd()
            } else {
                cleaned
            }
        }

        private val WHITESPACE_REGEX = Regex("\\s+")
    }
}
