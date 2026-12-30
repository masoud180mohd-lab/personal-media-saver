package com.mediasaver.core.common

import com.mediasaver.core.model.SubtitleCue

/**
 * Pure Kotlin parser for WebVTT and SRT closed captions.
 * Strips inline timing/HTML tags while preserving logical Unicode/RTL text order.
 */
object WebVttSrtParser {

    private val TIMING_LINE_REGEX = Regex(
        """^\s*((?:\d{1,2}:)?\d{2}:\d{2}[.,]\d{3})\s*-->\s*((?:\d{1,2}:)?\d{2}:\d{2}[.,]\d{3})(?:\s.*)?$"""
    )
    private val TAG_REGEX = Regex("""<[^>]+>""")
    private val NOTE_BLOCK_PREFIX = "NOTE"
    private val STYLE_BLOCK_PREFIX = "STYLE"
    private val REGION_BLOCK_PREFIX = "REGION"

    fun parse(rawContent: String): List<SubtitleCue> {
        if (rawContent.isBlank()) return emptyList()
        val normalized = rawContent
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')

        val cues = ArrayList<SubtitleCue>()
        val blocks = normalized.split(Regex("\n{2,}"))

        for (rawBlock in blocks) {
            val lines = rawBlock.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) continue

            val firstTrimmed = lines.first().trim()
            if (firstTrimmed.startsWith("WEBVTT") ||
                firstTrimmed.startsWith(NOTE_BLOCK_PREFIX) ||
                firstTrimmed.startsWith(STYLE_BLOCK_PREFIX) ||
                firstTrimmed.startsWith(REGION_BLOCK_PREFIX)
            ) {
                continue
            }

            val timingIndex = lines.indexOfFirst { TIMING_LINE_REGEX.matches(it) }
            if (timingIndex == -1) continue

            val match = TIMING_LINE_REGEX.matchEntire(lines[timingIndex]) ?: continue
            val startMs = parseTimestampMs(match.groupValues[1]) ?: continue
            val endMs = parseTimestampMs(match.groupValues[2]) ?: continue
            if (endMs <= startMs) continue

            val textLines = lines.drop(timingIndex + 1)
                .map(::cleanCueLine)
                .filter { it.isNotEmpty() }
            if (textLines.isEmpty()) continue

            cues.add(
                SubtitleCue(
                    startMs = startMs,
                    endMs = endMs,
                    text = textLines.joinToString("\n")
                )
            )
        }

        return cues.sortedBy { it.startMs }
    }

    /**
     * Binary-searches a start-sorted cue list for the active cue at [positionMs].
     */
    fun findActiveCue(cues: List<SubtitleCue>, positionMs: Long): SubtitleCue? {
        if (cues.isEmpty() || positionMs < 0L) return null
        var low = 0
        var high = cues.lastIndex
        var candidateIndex = -1

        while (low <= high) {
            val mid = (low + high) ushr 1
            val midStart = cues[mid].startMs
            if (midStart <= positionMs) {
                candidateIndex = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }

        if (candidateIndex == -1) return null
        var index = candidateIndex
        while (index >= 0) {
            val cue = cues[index]
            if (positionMs in cue.startMs until cue.endMs) {
                return cue
            }
            if (positionMs - cue.startMs > MAX_BACKTRACK_MS) break
            index--
        }
        return null
    }

    internal fun parseTimestampMs(raw: String): Long? {
        val parts = raw.trim().replace(',', '.').split(':')
        val (hours, minutes, secPart) = when (parts.size) {
            3 -> Triple(parts[0].toLongOrNull(), parts[1].toLongOrNull(), parts[2])
            2 -> Triple(0L, parts[0].toLongOrNull(), parts[1])
            else -> return null
        }
        val secPieces = secPart.split('.')
        if (secPieces.size != 2) return null
        val seconds = secPieces[0].toLongOrNull() ?: return null
        val millis = secPieces[1].padEnd(3, '0').take(3).toLongOrNull() ?: return null
        if (hours == null || minutes == null || hours < 0L || minutes !in 0..59 || seconds !in 0..59) {
            return null
        }
        return ((hours * 3600L) + (minutes * 60L) + seconds) * 1000L + millis
    }

    private fun cleanCueLine(line: String): String =
        line.replace(TAG_REGEX, "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
            .trim()

    private const val MAX_BACKTRACK_MS = 60_000L
}
