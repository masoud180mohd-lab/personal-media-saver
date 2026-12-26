package com.mediasaver.core.domain.search

import com.mediasaver.core.model.SearchResultItem

/**
 * Abstraction for searching public media items by keyword query.
 */
interface MediaSearcher {
    suspend fun search(query: String, limit: Int = 20): Result<List<SearchResultItem>>
}
