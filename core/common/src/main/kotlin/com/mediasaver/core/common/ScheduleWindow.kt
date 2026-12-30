package com.mediasaver.core.common

/**
 * Pure Kotlin helper for evaluating nightly download schedule windows,
 * including windows that wrap past midnight (e.g., 23:00 to 05:00).
 */
object ScheduleWindow {

    fun isInsideScheduleWindow(nowHour: Int, startHour: Int, endHour: Int): Boolean {
        val now = nowHour.mod(24)
        val start = startHour.mod(24)
        val end = endHour.mod(24)
        return when {
            start == end -> true
            start < end -> now in start until end
            else -> now >= start || now < end
        }
    }

    /**
     * Computes milliseconds until the next start of `[startHour]:00` from `[nowHour]:[nowMinute]`.
     * Returns `0L` if already inside the active window.
     */
    fun millisUntilWindowStart(
        nowHour: Int,
        nowMinute: Int,
        nowSecond: Int,
        startHour: Int,
        endHour: Int
    ): Long {
        if (isInsideScheduleWindow(nowHour, startHour, endHour)) return 0L
        val nowTotalSeconds = nowHour.mod(24) * 3600L + nowMinute.coerceIn(0, 59) * 60L + nowSecond.coerceIn(0, 59)
        val startTotalSeconds = startHour.mod(24) * 3600L
        val deltaSeconds = if (startTotalSeconds > nowTotalSeconds) {
            startTotalSeconds - nowTotalSeconds
        } else {
            (24 * 3600L - nowTotalSeconds) + startTotalSeconds
        }
        return (deltaSeconds * 1000L).coerceAtLeast(1_000L)
    }

    fun formatWindow(startHour: Int, endHour: Int): String =
        String.format("%02d:00–%02d:00", startHour.mod(24), endHour.mod(24))
}
