package com.mediasaver.core.domain.usecase

import com.mediasaver.core.domain.platform.PlatformResolver
import com.mediasaver.core.model.AdapterStatus
import com.mediasaver.core.model.PlatformHealthReport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * Checks operational health across all registered platform adapters concurrently
 * with a strict per-adapter timeout.
 */
class CheckPlatformHealthUseCase @Inject constructor(
    private val platformResolver: PlatformResolver
) {
    suspend operator fun invoke(timeoutMs: Long = DEFAULT_TIMEOUT_MS): List<PlatformHealthReport> =
        coroutineScope {
            platformResolver.getAllAdapters().map { adapter ->
                async {
                    val startNs = System.nanoTime()
                    val status = try {
                        withTimeoutOrNull(timeoutMs) {
                            adapter.healthCheck()
                        } ?: AdapterStatus.DEGRADED
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        AdapterStatus.BROKEN
                    }
                    val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
                    PlatformHealthReport(
                        platformId = adapter.platformId,
                        platformName = adapter.platformName,
                        status = status,
                        latencyMs = elapsedMs
                    )
                }
            }.awaitAll()
        }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 8_000L
    }
}
