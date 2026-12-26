package com.mediasaver.core.domain.usecase

import com.mediasaver.core.domain.search.MediaSearcher
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.SearchResultItem
import com.mediasaver.core.model.error.AppError
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchMediaUseCaseTest {

    @Test
    fun `rejects blank and control-only queries without calling searcher`() = runBlocking {
        var calls = 0
        val useCase = SearchMediaUseCase(
            object : MediaSearcher {
                override suspend fun search(query: String, limit: Int): Result<List<SearchResultItem>> {
                    calls++
                    return Result.success(emptyList())
                }
            }
        )

        assertTrue(useCase("").isFailure)
        assertTrue(useCase("   \t\n  ").isFailure)
        assertTrue(useCase("\u0000\u0007\u001B").isFailure)
        assertEquals(0, calls)
    }

    @Test
    fun `normalizes whitespace and control chars and truncates over 200 chars`() = runBlocking {
        var capturedQuery: String? = null
        var capturedLimit: Int? = null
        val useCase = SearchMediaUseCase(
            object : MediaSearcher {
                override suspend fun search(query: String, limit: Int): Result<List<SearchResultItem>> {
                    capturedQuery = query
                    capturedLimit = limit
                    return Result.success(emptyList())
                }
            }
        )

        useCase("  Surah\tAl-Kahf\n\u0000 Mishary   ", limit = 15)
        assertEquals("Surah Al-Kahf Mishary", capturedQuery)
        assertEquals(15, capturedLimit)

        val longQuery = "a".repeat(250)
        useCase(longQuery, limit = 99)
        assertEquals(SearchMediaUseCase.MAX_QUERY_LENGTH, capturedQuery?.length)
        assertEquals(SearchMediaUseCase.MAX_LIMIT, capturedLimit)

        useCase("qaswida", limit = 0)
        assertEquals(1, capturedLimit)
    }

    @Test
    fun `propagates results and AppError failures cleanly`() = runBlocking {
        val sample = SearchResultItem(
            id = "jNQXAC9IVRw",
            platform = PlatformId.YOUTUBE,
            title = "Me at the zoo",
            author = "jawed",
            thumbnailUrl = "https://img.youtube.com/vi/jNQXAC9IVRw/hqdefault.jpg",
            durationSeconds = 19,
            url = "https://www.youtube.com/watch?v=jNQXAC9IVRw"
        )
        val successUseCase = SearchMediaUseCase(
            object : MediaSearcher {
                override suspend fun search(query: String, limit: Int) = Result.success(listOf(sample))
            }
        )
        assertEquals(listOf(sample), successUseCase("Me at the zoo").getOrNull())

        val error = AppError.NetworkError()
        val failUseCase = SearchMediaUseCase(
            object : MediaSearcher {
                override suspend fun search(query: String, limit: Int) = Result.failure<List<SearchResultItem>>(error)
            }
        )
        assertEquals(error, failUseCase("offline query").exceptionOrNull())
        assertNull(failUseCase("offline query").getOrNull())
    }
}
