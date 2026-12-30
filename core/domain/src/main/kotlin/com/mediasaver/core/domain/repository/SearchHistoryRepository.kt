package com.mediasaver.core.domain.repository

import kotlinx.coroutines.flow.Flow

/**
 * Local-only storage for recent keyword search queries (never transmitted over the network).
 */
interface SearchHistoryRepository {
    val recentQueries: Flow<List<String>>
    suspend fun recordQuery(query: String)
    suspend fun removeQuery(query: String)
    suspend fun clearHistory()
}
