package com.mediasaver.core.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchHistoryRepositoryImplTest {

    @Test
    fun `sanitizeEntry removes control characters and delimiter and collapses spaces`() {
        val cleaned = SearchHistoryRepositoryImpl.sanitizeEntry("  surah\u001F\tbaqarah \n  tafsir  ")
        assertEquals("surah baqarah tafsir", cleaned)
    }

    @Test
    fun `encode and decode preserve order and cap at max entries`() {
        val entries = (1..15).map { "query $it" }
        val encoded = SearchHistoryRepositoryImpl.encodeEntries(entries)
        val decoded = SearchHistoryRepositoryImpl.decodeEntries(encoded)

        assertEquals(SearchHistoryRepositoryImpl.MAX_HISTORY_ENTRIES, decoded.size)
        assertEquals("query 1", decoded.first())
        assertEquals("query 12", decoded.last())
    }
}
