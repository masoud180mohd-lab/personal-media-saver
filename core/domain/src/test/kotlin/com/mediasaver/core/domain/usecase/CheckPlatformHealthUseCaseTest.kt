package com.mediasaver.core.domain.usecase

import com.mediasaver.core.domain.platform.PlatformAdapter
import com.mediasaver.core.domain.platform.PlatformResolver
import com.mediasaver.core.model.AdapterStatus
import com.mediasaver.core.model.MediaInfo
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.StreamInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class CheckPlatformHealthUseCaseTest {

    private fun stubAdapter(
        id: PlatformId,
        name: String,
        check: suspend () -> AdapterStatus
    ) = object : PlatformAdapter {
        override val platformId = id
        override val platformName = name
        override fun canHandle(url: String) = false
        override suspend fun extractMediaInfo(url: String): Result<MediaInfo> = error("unused")
        override suspend fun resolveStreams(mediaId: String): Result<List<StreamInfo>> = error("unused")
        override suspend fun healthCheck(): AdapterStatus = check()
    }

    @Test
    fun `invoke reports operational, broken on exception, and degraded on timeout`() = runBlocking {
        val resolver = PlatformResolver(
            listOf(
                stubAdapter(PlatformId.YOUTUBE, "YouTube") { AdapterStatus.OPERATIONAL },
                stubAdapter(PlatformId.TIKTOK, "TikTok") { throw IllegalStateException("blocked") },
                stubAdapter(PlatformId.REDDIT, "Reddit") {
                    delay(500L)
                    AdapterStatus.OPERATIONAL
                }
            )
        )

        val reports = CheckPlatformHealthUseCase(resolver)(timeoutMs = 100L)
        assertEquals(3, reports.size)
        assertEquals(AdapterStatus.OPERATIONAL, reports[0].status)
        assertEquals(AdapterStatus.BROKEN, reports[1].status)
        assertEquals(AdapterStatus.DEGRADED, reports[2].status)
    }
}
