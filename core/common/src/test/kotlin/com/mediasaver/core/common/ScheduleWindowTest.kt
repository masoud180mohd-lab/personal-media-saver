package com.mediasaver.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleWindowTest {

    @Test
    fun `isInsideScheduleWindow handles normal and midnight-wrapping windows`() {
        // 00:00 - 06:00
        assertTrue(ScheduleWindow.isInsideScheduleWindow(0, 0, 6))
        assertTrue(ScheduleWindow.isInsideScheduleWindow(5, 0, 6))
        assertFalse(ScheduleWindow.isInsideScheduleWindow(6, 0, 6))
        assertFalse(ScheduleWindow.isInsideScheduleWindow(23, 0, 6))

        // 23:00 - 05:00 (wraps past midnight)
        assertTrue(ScheduleWindow.isInsideScheduleWindow(23, 23, 5))
        assertTrue(ScheduleWindow.isInsideScheduleWindow(0, 23, 5))
        assertTrue(ScheduleWindow.isInsideScheduleWindow(4, 23, 5))
        assertFalse(ScheduleWindow.isInsideScheduleWindow(5, 23, 5))
        assertFalse(ScheduleWindow.isInsideScheduleWindow(14, 23, 5))

        // start == end => always allowed
        assertTrue(ScheduleWindow.isInsideScheduleWindow(12, 3, 3))
    }

    @Test
    fun `millisUntilWindowStart returns zero inside window and accurate delay outside`() {
        assertEquals(0L, ScheduleWindow.millisUntilWindowStart(2, 30, 0, 0, 6))
        assertEquals(0L, ScheduleWindow.millisUntilWindowStart(23, 15, 0, 23, 5))

        // 22:00:00 waiting for 23:00:00 => 1 hour
        assertEquals(
            3_600_000L,
            ScheduleWindow.millisUntilWindowStart(22, 0, 0, 23, 5)
        )
        // 22:30:00 waiting for 00:00:00 => 90 minutes
        assertEquals(
            5_400_000L,
            ScheduleWindow.millisUntilWindowStart(22, 30, 0, 0, 6)
        )
    }

    @Test
    fun `formatWindow pads single-digit hours cleanly`() {
        assertEquals("00:00–06:00", ScheduleWindow.formatWindow(0, 6))
        assertEquals("23:00–05:00", ScheduleWindow.formatWindow(23, 5))
    }
}
