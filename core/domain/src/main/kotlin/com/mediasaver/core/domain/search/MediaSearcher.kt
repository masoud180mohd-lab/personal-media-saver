package com.mediasaver.core.domain.search

import com.mediasaver.core.model.SearchFilter
import com.mediasaver.core.model.SearchPage
import com.mediasaver.core.model.SearchResultItem

/**
 * Abstraction for searching public media items by keyword query.
 */
interface MediaSearcher {
    suspend fun search(query: String, limit: Int = 20): Result<List<SearchResultItem>>

    suspend fun searchPage(
        query: String,
        filter: SearchFilter = SearchFilter.ALL,
        pageToken: String? = null,
        limit: Int = 20
    ): Result<SearchPage> = search(query, limit).map { SearchPage(it, null) }
}
